// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class ContentKind(val limit:Long) {
    PAGE(256*1024L), FRAME(128*1024L), ART(2097152L), MODEL(96*1024*1024L)
}

internal val digestPattern=Regex("[0-9a-f]{64}")
internal val contentId=Regex("[a-z0-9][a-z0-9_-]{2,62}")
internal fun File.sha256():String {
    val hash=MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val buffer=ByteArray(32768)
        while(true) {
            val count=input.read(buffer)
            if(count<0) break
            hash.update(buffer,0,count)
        }
    }
    return hash.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT,it) }
}

internal data class ContentFile(val kind:ContentKind,val path:String,val bytes:Long,val hash:String) {
    init {
        require(bytes in 1..kind.limit && digestPattern.matches(hash))
        val pattern=when(kind) {
            ContentKind.ART -> "themes/v[12]/[a-z0-9_-]{3,63}\\.webp"
            ContentKind.FRAME -> "themes/frames/[a-z0-9_-]{3,63}\\.webp"
            ContentKind.PAGE -> "themes/pages/[a-f0-9]{64}\\.tsv"
            ContentKind.MODEL -> "main-workspace/translations-models/[0-9a-f-]{36}\\.(bin|spm)"
        }
        require(Regex(pattern).matches(path))
    }
    fun url()=URL((if(kind==ContentKind.MODEL) "https://firefox-settings-attachments.cdn.mozilla.net/"
        else CATALOG.substringBefore("themes/v1/")) +path)
    fun acceptsRange(start:Long, header:String?, old:String?, current:String?) =
        start in 1 until bytes && header=="bytes $start-${bytes-1}/$bytes" &&
            old!=null && old.length in 2..256 && old.startsWith('"') && old.endsWith('"') && old==current
}

internal object ContentTransfer {
    private val gate=Mutex()
    private fun directory(ctx:Context)=File(ctx.noBackupFilesDir,"transfer-v2").apply { mkdirs() }
    fun partial(ctx:Context,hash:String):File {
        require(digestPattern.matches(hash))
        return File(directory(ctx),"$hash.part")
    }
    fun discard(ctx:Context,hash:String) {
        partial(ctx,hash).delete()
        File(directory(ctx),"$hash.etag").delete()
    }
    fun wifi(ctx:Context):Boolean {
        val manager=ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return if(android.os.Build.VERSION.SDK_INT>=23)
            manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
        else manager.activeNetworkInfo?.let { it.isConnected && it.type==ConnectivityManager.TYPE_WIFI }==true
    }

    // Only called on IO. Keep partial data private and unaddressable by the renderer.
    suspend fun fetch(ctx:Context, asset:ContentFile, dest:File, wifiOnly:Boolean=false,
                      progress:(Long)->Unit={},
                      connect:(URL)->java.net.HttpURLConnection={ it.openConnection() as HttpsURLConnection }) = gate.withLock {
        val part=partial(ctx,asset.hash)
        val dir=directory(ctx)
        dir.listFiles()?.forEach { if (it.lastModified()<System.currentTimeMillis()-7*86400000L) it.delete() }
        val tag=File(dir,asset.hash+".etag")
        if(dest.length()==asset.bytes && dest.sha256()==asset.hash) {
            progress(asset.bytes)
            return@withLock
        }
        val job=currentCoroutineContext()
        fun checkNetwork() {
            job.ensureActive()
            if(wifiOnly && !wifi(ctx)) throw IOException("Wi-Fi required")
        }
        for(attempt in 0..2) {
            checkNetwork()
            try {
                if(part.length()>asset.bytes || (part.length() in 1 until asset.bytes && !tag.isFile))
                    discard(ctx,asset.hash)
                if(part.length()<asset.bytes) {
                    val offset=part.length()
                    val old=if(tag.length() in 1L..256L) tag.readText() else null
                    if(dir.usableSpace<=asset.bytes-offset+8388608) throw IOException("Storage")
                    if(dir.listFiles().orEmpty().sumOf { it.length() }+asset.bytes-offset>=192L*1024*1024) throw IOException("Storage")
                    var conn=connect(asset.url())
                    if (asset.kind==ContentKind.MODEL) {
                        // Only same-authority HTTPS redirects. No user text or credentials are sent.
                        var hops=0
                        while (true) {
                            conn.connectTimeout=15000
                            conn.readTimeout=30000
                            conn.instanceFollowRedirects=false
                            conn.setRequestProperty("Accept-Encoding","identity")
                            if(offset>0 && old!=null) {
                                conn.setRequestProperty("Range","bytes=$offset-")
                                conn.setRequestProperty("If-Range",old)
                            }
                            val code=try { conn.responseCode } catch(e:Exception) { conn.disconnect();throw e }
                            if(code !in listOf(301,302,303,307,308)) break
                            val location=conn.getHeaderField("Location")
                            val from=conn.url
                            conn.disconnect()
                            if(++hops>3 || location==null) throw IOException("HTTP $code")
                            val next=URL(from,location)
                            if(next.protocol!="https" || !next.host.equals(asset.url().host,true) ||
                                next.port !in listOf(-1,443) || next.userInfo!=null) throw IOException("HTTP $code")
                            conn=connect(next)
                        }
                    }
                    try {
                        if(asset.kind!=ContentKind.MODEL) {
                        conn.connectTimeout=15000
                        conn.readTimeout=30000
                        conn.instanceFollowRedirects=false
                        conn.setRequestProperty("Accept-Encoding","identity")
                        if(offset>0 && old!=null) {
                            conn.setRequestProperty("Range","bytes=$offset-")
                            conn.setRequestProperty("If-Range",old)
                        }
                        }
                        val code=conn.responseCode
                        if(asset.kind==ContentKind.MODEL && code==200 && conn.contentLength>0 && conn.contentLength.toLong()!=asset.bytes)
                            throw IOException("Short download")
                        val etag=conn.getHeaderField("ETag")
                        val append=code==206 && asset.acceptsRange(offset,conn.getHeaderField("Content-Range"),old,etag)
                        if(!append && code!=200) {
                            if(code==206 || code==416) discard(ctx,asset.hash)
                            throw IOException("HTTP $code")
                        }
                        if(!append) {
                            discard(ctx,asset.hash)
                            if(etag!=null && etag.length in 2..256 && etag.startsWith('"') && etag.endsWith('"'))
                                tag.writeText(etag)
                        }
                        var written=if(append)offset else 0L
                        progress(written)
                        conn.inputStream.use { input ->
                            java.io.FileOutputStream(part,append).use { sink ->
                                val block=ByteArray(32768)
                                var last=0L
                                while(true) {
                                    job.ensureActive()
                                    val n=input.read(block)
                                    if(n<0)break
                                    if(n==0 || written+n>asset.bytes) throw IOException("Invalid digest")
                                    sink.write(block,0,n)
                                    written+=n
                                    val now=android.os.SystemClock.elapsedRealtime()
                                    if(now-last>150) { checkNetwork(); progress(written);last=now }
                                }
                                sink.fd.sync()
                            }
                        }
                        if(written!=asset.bytes) throw IOException("Short download")
                    } finally { conn.disconnect() }
                }
                if(part.length()!=asset.bytes || part.sha256()!=asset.hash) {
                    discard(ctx,asset.hash)
                    throw IOException("Invalid digest")
                }
                job.ensureActive()
                dest.parentFile?.mkdirs()
                check(part.renameTo(dest))
                tag.delete()
                progress(asset.bytes)
                return@withLock
            } catch(e:IOException) {
                if(attempt==2 || e.message in setOf("Storage","Wi-Fi required","HTTP 403","HTTP 404") ||
                    e is javax.net.ssl.SSLHandshakeException) throw e
                delay(500L shl attempt)
            }
        }
    }
}

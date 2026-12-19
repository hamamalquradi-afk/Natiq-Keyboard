// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.net.URL
import java.security.Signature
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection

/** Bundled pages inherit APK authentication. A published edition may only append a signed page. */
internal object PlateCatalog {
    private const val owner="493606e11b2ded557fa7ee878f932ef20e6852d7a7501acdc4923ed41f512856"
    private fun root(ctx:Context)=File(ctx.noBackupFilesDir,"plates-v2").apply { mkdirs() }
    private fun record(ctx:Context,sequence:Int)=AtomicFile(File(root(ctx),"edition-$sequence"))
    private val text=Regex("[\\p{L}\\p{N} .-]{1,36}")
    private val color=Regex("[0-9a-f]{6}")

    fun validate(rows:List<String>, prior:List<String>) {
        require(rows.size in 1..128)
        val ids=prior.mapTo(hashSetOf()) { it.substringBefore('|') }
        val hashes=prior.mapTo(hashSetOf()) { it.split('|')[7] }
        rows.forEach { line ->
            val f=line.split('|')
            require(f.size==27 && f[25]=="1" && f[26].toInt() in 1..4206)
            require(contentId.matches(f[0]) && f[0].startsWith("d11-") && ids.add(f[0]))
            require(f.subList(1,5).all { text.matches(it) })
            require(f[5].toInt() in 0..7 && f[6].toInt() in 1..2097152)
            require(digestPattern.matches(f[7]) && hashes.add(f[7]))
            require(f.subList(8,12).all { color.matches(it) } && color.matches(f[21]))
            require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(f[12]) && f[13]=="GPL-3.0-only")
            require(f[14].toInt() in 1..131072 && digestPattern.matches(f[15]))
            require(f[16].toInt() in 0..32 && f[17].toInt() in 0..3 && f[18].toInt() in 0..3)
            require(f[19].toInt() in 35..100 && f[20].toInt() in 0..8 && f[22].toInt() in 1..100)
            require(f[23].toInt() in 1..32 && f[24].toInt()>=0)
        }
    }

    fun signedPage(bytes:ByteArray,sequence:Int,previous:String):ContentFile {
        require(bytes.size in 1..16384)
        val parts=bytes.decodeToString(throwOnInvalidSequence=true).trimEnd().lines()
        require(parts.size==3)
        val info=parts[0].split('|')
        require(info.size==6 && info[0]=="NATIQ-PLATES-2" && info[1]==sequence.toString() &&
            info[2]==previous && info[3]=="4206" && digestPattern.matches(previous))
        val cert=Base64.decode(parts[1],Base64.NO_WRAP)
        require(cert.artHash()==owner)
        val key=CertificateFactory.getInstance("X.509").generateCertificate(cert.inputStream()).publicKey
        require(Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update(parts[0].toByteArray())
            verify(Base64.decode(parts[2],Base64.NO_WRAP))
        })
        return ContentFile(ContentKind.PAGE,"themes/pages/"+info[5]+".tsv",info[4].toLong(),info[5])
    }

    private fun parse(bytes:ByteArray)=bytes.decodeToString(throwOnInvalidSequence=true).trimEnd().lines()

    suspend fun load(ctx:Context,legacy:List<String>,refresh:Boolean=false,wifiOnly:Boolean=false,bundledOnly:Boolean=false):List<String> {
        val rows=legacy.toMutableList()
        val index=ctx.assets.open("plates/index").use { it.readBytes() }
        val header=parse(index)
        require(header.first()=="2|1|4206")
        header.drop(1).forEach { descriptor ->
            try {
            val (name,count,hash)=descriptor.split('|')
            require(name.matches(Regex("[A-Za-z]+")))
            val page=ctx.assets.open("plates/$name.tsv").use { it.readBytes() }
            require(page.artHash()==hash)
            val lines=parse(page)
            require(lines.size==count.toInt())
            validate(lines,rows)
            rows.addAll(lines)
            } catch (bad:Exception) {
                if(refresh) throw bad
                android.util.Log.w("NATIQ", "Invalid bundled theme page")
            }
        }
        if(bundledOnly)return rows
        var previous=index.artHash()
        var sequence=2
        var appended=false
        while(true) {
            val receipt=record(ctx,sequence)
            val cached=receipt.baseFile.isFile || File(receipt.baseFile.path+".bak").exists()
            if (!cached && (!refresh || appended)) break
            val raw=if(cached) receipt.readFully() else {
                if(wifiOnly)check(ContentTransfer.wifi(ctx))
                val conn=URL(CATALOG.substringBefore("themes/v1/")+"themes/pages/$sequence.signed").openConnection() as HttpsURLConnection
                try {
                    conn.connectTimeout=10000
                    conn.readTimeout=15000
                    conn.instanceFollowRedirects=false
                    if(conn.responseCode==404) return rows
                    check(conn.responseCode==200)
                    conn.inputStream.use { input ->
                        val buffer=ByteArray(16385)
                        var length=0
                        while(length<buffer.size) {
                            val n=input.read(buffer,length,buffer.size-length)
                            if(n<0)break
                            require(n>0)
                            length+=n
                        }
                        buffer.copyOf(length)
                    }
                } finally { conn.disconnect() }
            }
            val file=signedPage(raw,sequence,previous)
            val page=File(root(ctx),file.hash)
            if(!cached)ContentTransfer.fetch(ctx,file,page,wifiOnly)
            check(page.length()==file.bytes && page.sha256()==file.hash)
            val lines=parse(page.readBytes())
            validate(lines,rows)
            if(!cached) {
                val stream=receipt.startWrite()
                try { stream.write(raw);receipt.finishWrite(stream) }
                catch(e:Exception) { receipt.failWrite(stream);throw e }
                appended=true
            }
            rows.addAll(lines)
            previous=file.hash
            sequence++
        }
        return rows
    }
}

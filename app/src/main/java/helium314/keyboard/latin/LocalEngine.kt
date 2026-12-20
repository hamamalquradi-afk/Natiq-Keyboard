// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.ActivityManager
import android.app.Service
import android.content.Context
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.Intent
import android.os.*
import androidx.annotation.Keep
import helium314.keyboard.keyboard.*
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Keep
internal object LocalEngine {
    init { System.loadLibrary("natiq_mt") }
    external fun translate(dir:ByteArray,text:ByteArray):ByteArray?
    external fun release()
}

internal data class LanguagePack(val direction:String,val files:Map<String,ContentFile>) {
    val bytes=files.values.sumOf { it.bytes }
    fun folder(ctx:Context)=File(ctx.noBackupFilesDir,"mt-2.2-$direction")
    fun stage(ctx:Context)=File(ctx.noBackupFilesDir,"mt-2.2-$direction.tmp")
    fun verified(dir:File) = files.all { (name,file) ->
        val path=File(dir,name)
        path.isFile && path.length()==file.bytes && path.sha256()==file.hash
    }
    fun downloaded(ctx:Context)=files.entries.sumOf { (name,file) ->
        val staged=File(stage(ctx),name)
        if(staged.length()==file.bytes && staged.sha256()==file.hash) file.bytes
        else ContentTransfer.partial(ctx,file.hash).length().coerceAtMost(file.bytes)
    }
    private fun recover(ctx:Context):File {
        val dest=folder(ctx)
        val old=File(ctx.noBackupFilesDir,dest.name+".previous")
        if(!dest.exists() && old.isDirectory) check(old.renameTo(dest))
        return old
    }
    // Probe only pinned paths in the private worker. No user input or downloaded code.
    private suspend fun probe(ctx:Context,staged:Boolean) {
        val reply=CompletableDeferred<Boolean>()
        val listener=Messenger(Handler(Looper.getMainLooper()) {
            val expected=if(direction=="aren") "hospital" else "مستشفى"
            reply.complete(it.data.getString("output").orEmpty().contains(expected,true))
            true
        })
        val connection=object:ServiceConnection {
            override fun onServiceConnected(name:ComponentName,service:IBinder) {
                try {
                    Messenger(service).send(Message.obtain().apply {
                        what=1
                        replyTo=listener
                        data=Bundle().apply {
                            putString("pair",direction)
                            putBoolean("staged",staged)
                            putString("draft",if(direction=="aren") "أين أقرب مستشفى؟" else "Where is the nearest hospital?")
                        }
                    })
                } catch (_:RemoteException) { reply.complete(false) }
            }
            override fun onServiceDisconnected(name:ComponentName) { reply.complete(false) }
        }
        if(!ctx.bindService(Intent(ctx,TranslationService::class.java),connection,Context.BIND_AUTO_CREATE)) throw java.io.IOException("Engine")
        try {
            if(withTimeoutOrNull(45000L) { reply.await() }!=true) throw java.io.IOException("Engine")
        } finally { ctx.unbindService(connection) }
    }
    suspend fun installed(ctx:Context)=lock.withLock {
        recover(ctx)
        verified(folder(ctx)) && run { probe(ctx,false);true }
    }
    // Use opaque document streams. Never trust an external filename or extract archives.
    // A fixed, app-derived header and exactly three raw payloads. No archive paths or compression.
    internal fun header() = buildString {
        append("NATIQ-MT/1\nMozilla Firefox Translations 2.2\n")
        append(direction.take(2)+" -> "+direction.takeLast(2)+"\n")
        append("MPL-2.0 https://mozilla.org/MPL/2.0/ https://github.com/mozilla/translations\n")
        files.toSortedMap().forEach { (key,f) ->
            append("$key "+f.bytes+" "+f.hash+" "+f.url()+"\n")
        }
        append("\n")
    }.toByteArray()

    internal suspend fun unpack(ctx: Context, stream: java.io.InputStream, progress:(Long)->Unit) = lock.withLock {
        val expected=header()
        val input=java.io.DataInputStream(stream.buffered())
        val actual=ByteArray(expected.size)
        input.readFully(actual)
        require(actual.contentEquals(expected))
        val dir=File(ctx.noBackupFilesDir, "incoming-$direction")
        if(dir.exists()) check(dir.deleteRecursively())
        if(!dir.mkdirs() || dir.usableSpace<bytes+8388608L) throw java.io.IOException("Storage")
        try {
            val block=ByteArray(65536)
            var done=0L
            for((key,f) in files.toSortedMap()) {
                var left=f.bytes
                File(dir,key).outputStream().use { sink ->
                    while(left>0) {
                        currentCoroutineContext().ensureActive()
                        val n=minOf(left,block.size.toLong()).toInt()
                        input.readFully(block,0,n)
                        sink.write(block,0,n)
                        left-=n
                        done+=n
                        progress(done)
                    }
                    sink.fd.sync()
                }
            }
            require(input.read()==-1)
            if(!verified(dir)) throw java.io.IOException("Invalid digest")
            currentCoroutineContext().ensureActive()
            stage(ctx).mkdirs()
            for(key in files.keys) check(File(dir,key).renameTo(File(stage(ctx),key)))
        } finally { dir.deleteRecursively() }
    }

    suspend fun importFiles(ctx:Context, documents:List<android.net.Uri>, progress:(Long)->Unit) {
        if(documents.size==1) {
            val uri=documents.single()
            require(uri.scheme=="content")
            requireNotNull(ctx.contentResolver.openInputStream(uri)).use { unpack(ctx,it,progress) }
            return
        }
        lock.withLock {
            require(documents.size == files.size && documents.all { it.scheme=="content" })
            val dir=stage(ctx)
            dir.mkdirs()
            if(dir.usableSpace < bytes+8388608L) throw java.io.IOException("Storage")
            val scratch=File(dir,"import.part")
            val remaining=files.toMutableMap()
            var total=0L
            try {
                for(uri in documents) {
                    val limit=remaining.values.maxOf { it.bytes }
                    var size=0L
                    checkNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
                        scratch.outputStream().use { out ->
                            val buffer=ByteArray(65536)
                            while(true) {
                                currentCoroutineContext().ensureActive()
                                val n=input.read(buffer)
                                if(n<0) break
                                size+=n
                                if(n==0 || size>limit) throw java.io.IOException("Invalid digest")
                                out.write(buffer,0,n)
                                progress(total+size)
                            }
                        }
                    }
                    val digest=scratch.sha256()
                    val name=remaining.entries.singleOrNull { it.value.hash==digest && it.value.bytes==size }?.key
                        ?: throw java.io.IOException("Invalid digest")
                    check(scratch.renameTo(File(dir,name)))
                    remaining.remove(name)
                    total+=size
                }
            } finally { scratch.delete() }
        }
    }

    suspend fun install(ctx:Context,wifi:Boolean,phase:(Int)->Unit={},progress:(Long)->Unit)=lock.withLock {
        val dir=stage(ctx)
        val dest=folder(ctx)
        val old=recover(ctx)
        if(verified(dest)) {
            probe(ctx,false)
            return@withLock
        }
        if(ctx.noBackupFilesDir.usableSpace < bytes-downloaded(ctx)+8388608L) throw java.io.IOException("Storage")
        dir.mkdirs()
        var done=0L
        for((name,file) in files) {
            ContentTransfer.fetch(ctx,file,File(dir,name),wifi,{ progress(done+it) })
            done+=file.bytes
        }
        phase(R.string.nr_verify)
        ensureValid(dir)
        probe(ctx,true)
        phase(R.string.nr_install)
        currentCoroutineContext().ensureActive()
        if(old.exists())check(old.deleteRecursively())
        if(dest.exists())check(dest.renameTo(old))
        if(!dir.renameTo(dest)) {
            recover(ctx)
            throw java.io.IOException("Storage")
        }
        if(old.exists())old.deleteRecursively()
    }
    private fun ensureValid(dir:File) { check(verified(dir)) }
    suspend fun erase(ctx:Context)=lock.withLock {
        for(dir in listOf(folder(ctx),stage(ctx),File(ctx.noBackupFilesDir,folder(ctx).name+".previous"))) if(dir.exists())check(dir.deleteRecursively())
        files.values.forEach { ContentTransfer.discard(ctx,it.hash) }
    }
    companion object {
        private val lock=Mutex()

        // Accept the existing Actions artifact directly. Never use an archive entry as a path.
        // Each payload is bounded by the app manifest, not by ZIP metadata.
        internal suspend fun importBundle(ctx:Context, input:java.io.InputStream, progress:(Long)->Unit) {
            val seen = mutableSetOf<String>()
            if (ctx.noBackupFilesDir.usableSpace < packs.sumOf { it.bytes } + 8388608L)
                throw java.io.IOException("Storage")
            java.util.zip.ZipInputStream(input.buffered()).use { zip ->
                var done = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && seen.add(entry.name))
                    if (entry.name == "SHA256SUMS") {
                        // Informational only. Trust pinned digests exclusively.
                        var n=0
                        while (zip.read()!=-1) require(++n<=1024)
                    } else {
                        val pack = requireNotNull(packs.singleOrNull { entry.name == it.direction+".natiq" })
                        pack.unpack(ctx,zip) { progress(done+it) }
                        done += pack.bytes
                    }
                    zip.closeEntry()
                }
            }
            require(packs.all { it.direction+".natiq" in seen })
            for (pack in packs) pack.install(ctx,false) {}
        }
        fun supported(ctx:Context) = Build.VERSION.SDK_INT>=26 && android.os.Process.is64Bit() &&
            Build.SUPPORTED_ABIS.any { it=="arm64-v8a" || it=="x86_64" } &&
            !(ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        val packs=listOf(
            LanguagePack("aren",mapOf(
                "vocab" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/2dc6ab68-1f3e-4149-9c7c-d3dc1e6f70c3.spm",860035L,"51b4ee3f828d10015464523d0b4f5a6c086b0b2a9bde716a581001cf6c260366"),
                "weights" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/d66f948a-452f-45d4-adc1-e9cb9acb8766.bin",31561787L,"7b7af0282dc5f4d8805b9a298c2fa828967e3f09ca10f1942ebeea0b2cfc12fa"),
                "shortlist" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/856e509e-56c6-4b05-ab20-acd66650eaf0.bin",4627200L,"4b45f14dbea40d368093a13563fc1ca48457ee70c1291c82b206f3baff210081"),
            )),
            LanguagePack("enar",mapOf(
                "vocab" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/793d9667-7929-4375-855d-96bbed2f113d.spm",863591L,"8d93c54aa5e2044c416ec680b5ff9af0227bd698521666e8b1a1ea1b041fbae8"),
                "shortlist" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/d821aec4-485b-4747-b643-6e63cda5117d.bin",3139692L,"2b7194817c5dd9225ca90c0d908cc92e1d6d1f45625781a5feb037ac568d6a61"),
                "weights" to ContentFile(ContentKind.MODEL,"main-workspace/translations-models/e282aa49-a77e-466e-b1b7-f98f34a9ea58.bin",31561787L,"ae659d7045fc2e5d6ba50583586a5d94ee4358d92c019847e37b57a0e627faa8"),
            )),
        )
    }
}

/** Bound only while translation is active. No service restart, logging or persisted drafts. */
class TranslationService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO.limitedParallelism(1))
    private var pending:Job?=null
    private var loaded:LanguagePack?=null
    // Ruy caches packed weights by address in thread-local storage. A new model can
    // reuse those addresses. End the worker (including its arena) before switching.
    private var worker:ExecutorService?=null
    private fun unload() {
        loaded=null
        val old=worker ?: return
        worker=null
        try {
            old.submit { LocalEngine.release() }.get()
        } catch (_:java.util.concurrent.ExecutionException) {
            // A failed native library load also makes release unavailable.
        } finally {
            old.shutdown()
            old.awaitTermination(5,TimeUnit.SECONDS)
        }
    }
    private val receiver=Messenger(Handler(Looper.getMainLooper()) { msg ->
        val id=msg.what
        val target=msg.replyTo
        val pair=msg.data.getString("pair")
        val staged=msg.data.getBoolean("staged")
        val input=msg.data.getString("draft").orEmpty()
        pending?.cancel()
        if(target!=null && input.length in 1..512)pending=scope.launch {
            val output=try {
                val pack=LanguagePack.packs.single { it.direction==pair }
                val dir=if(staged)pack.stage(this@TranslationService) else pack.folder(this@TranslationService)
                if(staged || loaded!=pack) {
                    unload()
                    check(pack.verified(dir))
                    worker=Executors.newSingleThreadExecutor()
                    loaded=pack
                }
                ensureActive()
                val data=input.toByteArray()
                try {
                    checkNotNull(worker).submit<ByteArray?> {
                        LocalEngine.translate(dir.path.toByteArray(),data)
                    }.get()?.decodeToString(throwOnInvalidSequence=true)
                }
                finally { data.fill(0); if(staged)unload() }
            } catch(e:CancellationException) { throw e }
              catch(_:Exception) { unload();null }
              catch(_:LinkageError) { unload();null }
              catch(_:OutOfMemoryError) { unload();null }
            ensureActive()
            try {
                target.send(Message.obtain().apply {
                    what=id
                    data=Bundle().apply { putString("output",output) }
                })
            } catch(_:RemoteException) { }
        }
        true
    })
    override fun onBind(intent:Intent):IBinder = receiver.binder
    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            pending?.cancel()
            scope.launch { unload() }
        }
    }
    override fun onDestroy() {
        pending?.cancel()
        scope.launch { unload(); scope.cancel() }
        super.onDestroy()
    }
}

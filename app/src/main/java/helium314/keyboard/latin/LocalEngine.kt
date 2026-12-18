// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.ActivityManager
import android.app.Service
import android.content.Context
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
    suspend fun install(ctx:Context,wifi:Boolean,progress:(Long)->Unit)=lock.withLock {
        val dir=stage(ctx)
        val dest=folder(ctx)
        if(verified(dest))return@withLock
        dir.mkdirs()
        var done=0L
        for((name,file) in files) {
            ContentTransfer.fetch(ctx,file,File(dir,name),wifi,{ progress(done+it) })
            done+=file.bytes
        }
        ensureValid(dir)
        currentCoroutineContext().ensureActive()
        if(dest.exists())check(dest.deleteRecursively())
        check(dir.renameTo(dest))
    }
    private fun ensureValid(dir:File) { check(verified(dir)) }
    suspend fun erase(ctx:Context)=lock.withLock {
        for(dir in listOf(folder(ctx),stage(ctx))) if(dir.exists())check(dir.deleteRecursively())
        files.values.forEach { ContentTransfer.discard(ctx,it.hash) }
    }
    companion object {
        private val lock=Mutex()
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
        val input=msg.data.getString("draft").orEmpty()
        pending?.cancel()
        if(target!=null && input.length in 1..512)pending=scope.launch {
            val output=try {
                val pack=LanguagePack.packs.single { it.direction==pair }
                val dir=pack.folder(this@TranslationService)
                if(loaded!=pack) {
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
                finally { data.fill(0) }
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

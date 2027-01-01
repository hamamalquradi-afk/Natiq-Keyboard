// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.*
import android.os.*
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

class NatiqTranslationPlatformTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val ctx=inst.targetContext

    @Test fun verifyOfflineInferenceThroughBoundWorker() {
        val binder=ArrayBlockingQueue<IBinder>(1)
        val service=object:ServiceConnection {
            override fun onServiceConnected(name:ComponentName,remote:IBinder) { binder.offer(remote) }
            override fun onServiceDisconnected(name:ComponentName) {}
        }
        val results=ArrayBlockingQueue<Pair<Int,String>>(4)
        val inbox=Messenger(Handler(Looper.getMainLooper()) { message ->
            results.offer(message.what to message.data.getString("output").orEmpty())
            true
        })
        assertTrue(ctx.bindService(Intent(ctx,TranslationService::class.java),service,Context.BIND_AUTO_CREATE))
        try {
            val worker=Messenger(checkNotNull(binder.poll(30,TimeUnit.SECONDS)))
            // Repeated swaps exercise allocator address reuse across both directions.
            for(id in 0 until 6) {
                val pack=LanguagePack.packs[id % LanguagePack.packs.size]
                val stage=pack.stage(ctx)
                assertFalse(pack.folder(ctx).exists())
                assertTrue(stage.mkdirs())
                try {
                    assertFalse(pack.verified(stage))
                    prepareMtFixture(inst,pack,stage)
                    assertTrue(pack.verified(stage))
                    runBlocking { pack.install(ctx,false) {} }
                    assertTrue(pack.verified(pack.folder(ctx)))
                    val arabic=pack.direction=="aren"
                    val source=if(arabic)"أين أقرب مستشفى؟" else "Where is the nearest hospital?"
                    val t=SystemClock.elapsedRealtime()
                    worker.send(Message.obtain().apply {
                        what=id+1
                        replyTo=inbox
                        data=Bundle().apply { putString("pair",pack.direction);putString("draft",source) }
                    })
                    val response=checkNotNull(results.poll(45,TimeUnit.SECONDS))
                    android.util.Log.i("NATIQ-MT-QA","direction=${pack.direction} firstMs=${SystemClock.elapsedRealtime()-t}")
                    assertEquals(id+1,response.first)
                    assertNotEquals(source,response.second)
                    assertTrue("Incorrect synthetic translation on swap $id for ${pack.direction}", response.second.contains(if(arabic)"hospital" else "مستشفى",true))
                    if (id<4) {
                        val sample=listOf("السلام عليكم ورحمة الله وبركاته","Good evening. How are you today?",
                            "أريد الذهاب إلى المستشفى غدا.","I am studying medicine and developing an Android keyboard.")[id]
                        worker.send(Message.obtain().apply {
                            what=100+id
                            replyTo=inbox
                            data=Bundle().apply { putString("pair",pack.direction);putString("draft",sample) }
                        })
                        val answer=checkNotNull(results.poll(45,TimeUnit.SECONDS))
                        assertEquals(100+id,answer.first)
                        assertNotEquals(sample,answer.second)
                        assertTrue(answer.second.any { if (arabic) it.lowercaseChar() in 'a'..'z' else it in 'ء'..'ي' })
                        // Fixed synthetic contract samples only, never log editor input.
                        println("Synthetic inference $id = " + answer.second)
                    }
                    if(id==0 && arabic) {
                        val sentence="أريد الذهاب إلى المستشفى اليوم".split(" ")
                        for ((index,sample) in (listOf("مساء الخير")+(1..sentence.size).map { sentence.take(it).joinToString(" ") }).withIndex()) {
                            val warm=SystemClock.elapsedRealtime()
                            worker.send(Message.obtain().apply {
                                what=200+index
                                replyTo=inbox
                                data=Bundle().apply { putString("pair",pack.direction);putString("draft",sample) }
                            })
                            val answer=checkNotNull(results.poll(45,TimeUnit.SECONDS))
                            assertEquals(200+index,answer.first)
                            assertTrue(answer.second.any { it.lowercaseChar() in 'a'..'z' })
                            if(index==0) assertTrue(answer.second.contains("evening",true))
                            if(index==sentence.size) assertTrue(answer.second.contains("hospital",true))
                            android.util.Log.i("NATIQ-MT-QA","step=$index warmMs=${SystemClock.elapsedRealtime()-warm}")
                        }
                    }
                    val vocab=File(pack.folder(ctx),"vocab")
                    vocab.appendBytes(byteArrayOf(1))
                    assertFalse(pack.verified(pack.folder(ctx)))
                } finally {
                    runBlocking { pack.erase(ctx) }
                    assertFalse(pack.folder(ctx).exists())
                }
            }
        } finally { ctx.unbindService(service) }
    }
}

internal fun prepareMtFixture(inst:android.app.Instrumentation,pack:LanguagePack,stage:File) {
    for((name,file) in pack.files) {
        val filename=when(name) {
            "weights" -> "model.${pack.direction}.intgemm.alphas.bin"
            "vocab" -> "vocab.${pack.direction}.spm"
            else -> "lex.50.50.${pack.direction}.s2t.bin"
        }
        val part=File(stage,name)
        inst.context.assets.open("local-test/$filename").use { input ->
            part.outputStream().use { out -> input.copyTo(out) }
        }
        assertEquals(file.bytes,part.length())
    }
}

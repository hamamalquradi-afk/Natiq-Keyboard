// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.*
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.keyboard.*
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Runs only on the disposable CI emulator. Never export personal settings or host text. */
class NatiqRecoveryTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val ctx=inst.targetContext
    private val ui=inst.uiAutomation
    private val prefs=ctx.prefs()
    private fun plates()=runBlocking {
        val old=ctx.assets.open("natiq-gallery.tsv").bufferedReader().use { it.readLines() }
        PlateCatalog.load(ctx,old).map(::GalleryItem)
    }
    private val examples=listOf("00-00","d11-00-000","d11-11-000")

    @Test fun downloadProductionPacks() {
        assertTrue(LanguagePack.supported(ctx))
        runBlocking {
            for(pack in LanguagePack.packs) {
                assertFalse(pack.folder(ctx).exists())
                var stopped=false
                try {
                    pack.install(ctx,false) {
                        if(it>3500000 && it<pack.bytes) throw kotlinx.coroutines.CancellationException("fixture pause")
                    }
                } catch(e:kotlinx.coroutines.CancellationException) { stopped=true }
                assertTrue(stopped)
                assertTrue(pack.downloaded(ctx) in 1 until pack.bytes)
                assertFalse(pack.folder(ctx).exists())
                if(pack==LanguagePack.packs.first()) {
                    val manager=inst.startActivitySync(Intent(ctx,TranslationModels::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    try {
                        val label=manager.getString(R.string.nx_resume)
                        SystemClock.sleep(1100)
                        node("scroll to interrupted transfer") { it.isScrollable }.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        SystemClock.sleep(700)
                        shot("resume-model")
                        click(label)
                        shot("transfer")
                        val deadline=SystemClock.elapsedRealtime()+180000L
                        while(!pack.folder(ctx).exists() && SystemClock.elapsedRealtime()<deadline) SystemClock.sleep(300)
                        assertTrue("Resume must publish a verified model",pack.folder(ctx).exists())
                        node("model ready") { it.text?.toString()==manager.getString(R.string.mt_ready) }
                        shot("ready")
                    } finally { inst.runOnMainSync { manager.finish() } }
                } else pack.install(ctx,false) {}
                assertTrue(pack.verified(pack.folder(ctx)))
                println("Verified Mozilla ${pack.direction} ${pack.bytes}")
            }
        }
    }

    @Test fun downloadProductionArt() {
        val all=plates()
        assertEquals(988,all.size)
        assertEquals(1010,all.size+KeyboardTheme.natiqBundledPaletteIds.size+StudioCollection.names.size)
        val drawings=FieldPlates.en.indices.map { i ->
            val style=FieldPlates.style(i,false)
            assertTrue(FieldPlates.style(i,true).name.isNotBlank())
            val path=FieldPlates.draw(style.motif)
            assertFalse(path.isEmpty)
            val bitmap=Bitmap.createBitmap(400,200,Bitmap.Config.ARGB_8888)
            try {
                val canvas=android.graphics.Canvas(bitmap)
                canvas.scale(2f,2f)
                canvas.drawPath(path,android.graphics.Paint().apply { this.style=android.graphics.Paint.Style.STROKE })
                val pixels=java.nio.ByteBuffer.allocate(bitmap.byteCount)
                bitmap.copyPixelsToBuffer(pixels)
                pixels.array().artHash()
            } finally { bitmap.recycle() }
        }
        assertEquals(16,drawings.distinct().size)
        assertEquals(1026,all.size+KeyboardTheme.natiqBundledPaletteIds.size+StudioCollection.names.size+drawings.size)
        for(item in all) {
            item.style(true).checked()
            item.style(false).checked()
        }
        for(id in examples) {
            val item=all.single { it.id==id }
            runBlocking { item.download(ctx,false) {} }
            assertEquals(item.hash,File(artDir(ctx),item.hash).sha256())
            assertNotNull(readArt(ctx,item.hash))
        }
    }

    @Test fun offlineBothDirections() {
        val network=ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        assertNull(network.activeNetwork)
        runBlocking {
            repeat(2) {
                for(pack in LanguagePack.packs) {
                    assertTrue(pack.installed(ctx))
                    if(it!=0)continue
                    val archive=java.io.File(ctx.cacheDir,pack.direction+".natiq")
                    archive.outputStream().use { out ->
                        out.write(pack.header())
                        for(key in pack.files.keys.sorted()) java.io.File(pack.folder(ctx),key).inputStream().use { it.copyTo(out) }
                    }
                    assertEquals(pack.bytes+pack.header().size,archive.length())
                    assertTrue(runCatching { pack.unpack(ctx,byteArrayOf(1).inputStream()) {} }.isFailure)
                    assertTrue(pack.installed(ctx))
                    pack.erase(ctx)
                    archive.inputStream().use { pack.unpack(ctx,it) {} }
                    pack.install(ctx,true) {}
                    assertTrue(pack.installed(ctx))
                }
            }
        }
        runBlocking {
            val bundle=File(ctx.cacheDir,"offline-both.zip")
            try {
                java.util.zip.ZipOutputStream(bundle.outputStream().buffered()).use { zip ->
                    zip.setLevel(0)
                    for (pack in LanguagePack.packs) {
                        val name=pack.direction+".natiq"
                        zip.putNextEntry(java.util.zip.ZipEntry(name))
                        File(ctx.cacheDir,name).inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                for (pack in LanguagePack.packs) pack.erase(ctx)
                bundle.inputStream().use { LanguagePack.importBundle(ctx,it) {} }
                for (pack in LanguagePack.packs) assertTrue(pack.installed(ctx))
            } finally { bundle.delete() }
        }
    }

    private fun shot(name:String) {
        inst.waitForIdleSync()
        SystemClock.sleep(650)
        val bitmap=checkNotNull(ui.takeScreenshot())
        try {
            File(ctx.cacheDir,"nr-$name.jpg").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG,88,it))
            }
        } finally { bitmap.recycle() }
    }

    private fun node(label:String,match:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo {
        fun visit(n:AccessibilityNodeInfo):AccessibilityNodeInfo? {
            if(n.isVisibleToUser && match(n))return n
            for(i in 0 until n.childCount) n.getChild(i)?.let { visit(it)?.let { result->return result } }
            return null
        }
        val until=SystemClock.uptimeMillis()+16000
        while(SystemClock.uptimeMillis()<until) {
            ui.setServiceInfo(ui.serviceInfo)
            ui.rootInActiveWindow?.let { visit(it) }?.let { return it }
            SystemClock.sleep(150)
        }
        throw AssertionError("Missing $label")
    }
    private fun click(label:String) {
        val target=node(label) { it.text?.toString()?.contains(label)==true || it.contentDescription?.toString()==label }
        var current:AccessibilityNodeInfo?=target
        while(current!=null) {
            if(current.isEnabled && current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK))return
            current=current.parent
        }
        fail("No action for $label")
    }
    private fun search(value:String) {
        val field=node("search") { it.isEditable }
        assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)
        }))
        SystemClock.sleep(550)
    }
    private fun launch(home:Boolean):Activity {
        SettingsDestination.navTarget.value=SettingsDestination.Settings
        val activity=inst.startActivitySync(Intent(ctx,SettingsActivity::class.java).apply {
            if(home)action=Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        })
        inst.waitForIdleSync()
        SystemClock.sleep(800)
        return activity
    }
    private fun route(path:String) {
        SettingsDestination.navTarget.value=path
        SystemClock.sleep(750)
        inst.waitForIdleSync()
        SettingsDestination.navTarget.value=SettingsDestination.Settings
    }
    @Test fun repeatedGallery() {
        val main=launch(true)
        try {
            repeat(3) {
                click(main.getString(R.string.nx_themes))
                node("gallery import") { it.text?.toString()==main.getString(R.string.natiq_ui_import) }
                node("complete catalog") { it.isEditable && prefs.getInt("nr_catalog",0)==1010 && prefs.getInt("n6_total",0)==1026 }
                if(it==0)shot("gallery")
                ui.waitForIdle(350,5000)
                val close=main.getString(R.string.natiq_ui_close)
                if(Build.VERSION.SDK_INT==26) {
                    // Oreo can acknowledge an accessibility click on an outgoing focus node.
                    val target=node("visible gallery close") { it.packageName==ctx.packageName && it.text?.toString()==close }
                    val rect=android.graphics.Rect().also(target::getBoundsInScreen)
                    assertFalse(rect.isEmpty)
                    val down=SystemClock.uptimeMillis()
                    for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                        val event=android.view.MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,rect.exactCenterX(),rect.exactCenterY(),0)
                        event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                        try { assertTrue(ui.injectInputEvent(event,true)) } finally { event.recycle() }
                        SystemClock.sleep(65)
                    }
                } else click(close)
                ui.waitForIdle(400,5000)
                // Oreo may restore the IME over both dashboard labels after the test field regains focus.
                if(Build.VERSION.SDK_INT==26) {
                    inst.runOnMainSync {
                        val imm=main.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                        imm.hideSoftInputFromWindow(main.window.decorView.windowToken,0)
                    }
                    ui.waitForIdle(350,5000)
                }
                if(it==0)shot("gallery-return")
                node("return to dashboard") { it.text?.toString()==main.getString(R.string.nx_shortcuts) || it.text?.toString()==main.getString(R.string.nx_welcome) }
                SystemClock.sleep(400)
            }
        } finally { inst.runOnMainSync { main.finish() } }
    }
    @Test fun applyWhileOffline() {
        val all=plates()
        val activity=launch(true)
        try {
            for(id in examples.drop(1)) {
                val item=all.single { it.id==id }
                assertNotNull(readArt(ctx,item.hash))
                route("gallery")
                node("gallery search") { it.isEditable && it.packageName==ctx.packageName }
                ui.waitForIdle(300,5000)
                search(id)
                click(item.title(activity.resources.configuration.locale.language=="ar"))
                shot("preview-$id")
                click(activity.getString(R.string.natiq_ui_apply))
                SystemClock.sleep(800)
                val key=STUDIO+"gallery_"+item.id
                assertEquals(key,prefs.getString(Settings.PREF_THEME_COLORS,null))
                assertEquals(item.hash,studioStyle(ctx,key)?.art)
                shot("applied-$id")
            }
        } finally { inst.runOnMainSync { activity.finish() } }
    }

    @Suppress("DEPRECATION")
    @Test fun renderedPages() {
        val original=Locale.getDefault()
        val mode=prefs.getInt("nx_mode",0)
        val resources=ctx.resources
        val saved=android.content.res.Configuration(resources.configuration)
        try {
            for(language in listOf("en","ar")) {
                val locale=Locale(language)
                Locale.setDefault(locale)
                val config=android.content.res.Configuration(saved).apply { setLocale(locale);setLayoutDirection(locale) }
                inst.runOnMainSync { resources.updateConfiguration(config,resources.displayMetrics) }
                prefs.edit().putInt("nx_mode",if(language=="ar")2 else 1).commit()
                val home=launch(true)
                inst.runOnMainSync {
                    home.resources.updateConfiguration(config,home.resources.displayMetrics)
                    home.window.decorView.layoutDirection=config.layoutDirection
                    home.window.decorView.dispatchConfigurationChanged(config)
                }
                shot("$language-home")
                val activity=launch(false)
                inst.runOnMainSync {
                    activity.resources.updateConfiguration(config,resources.displayMetrics)
                    activity.window.decorView.layoutDirection=config.layoutDirection
                    activity.window.decorView.dispatchConfigurationChanged(config)
                }
                shot("$language-settings")
                search(if(language=="ar")"صوت" else "voice")
                shot("$language-search")
                search("")
                for(path in listOf("languages","dimensions","appearance","voice","vault","toolbar","text_correction",
                    "sound","gestures","security","advanced","diagnostics","developer","about","gallery","personal")) {
                    route(path)
                    shot("$language-$path")
                }
                val models=inst.startActivitySync(Intent(ctx,TranslationModels::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                SystemClock.sleep(2200)
                shot("$language-translation")
                val scroll=node("scrollable model manager") { it.isScrollable }
                scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                shot("$language-installed")
                inst.runOnMainSync { models.finish();activity.finish() }
            }
            prefs.edit().putInt("nx_mode",3).commit()
            val black=launch(true)
            shot("amoled")
            inst.runOnMainSync { black.finish() }
        } finally {
            prefs.edit().putInt("nx_mode",mode).commit()
            Locale.setDefault(original)
            inst.runOnMainSync { resources.updateConfiguration(saved,resources.displayMetrics) }
        }
    }
}

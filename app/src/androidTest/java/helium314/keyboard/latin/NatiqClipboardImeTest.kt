// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.mainLayoutNameOrQwerty
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.NatiqClipboardTestEditor.CAPTURE_CONTROL
import helium314.keyboard.latin.NatiqClipboardTestEditor.CAPTURE_MARKED
import helium314.keyboard.latin.NatiqClipboardTestEditor.CAPTURE_PRIVATE
import helium314.keyboard.latin.NatiqClipboardTestEditor.CAPTURE_RESUMED
import helium314.keyboard.latin.NatiqClipboardTestEditor.COPY_CASE
import helium314.keyboard.latin.NatiqClipboardTestEditor.COPY_OK
import helium314.keyboard.latin.NatiqClipboardTestEditor.NO_LEARNING_MODE
import helium314.keyboard.latin.NatiqClipboardTestEditor.ARABIC_PREFIX
import helium314.keyboard.latin.NatiqClipboardTestEditor.GESTURE_MODE
import helium314.keyboard.latin.NatiqClipboardTestEditor.GESTURE_PREFIX
import helium314.keyboard.latin.NatiqClipboardTestEditor.MARKED_LETTER
import helium314.keyboard.latin.NatiqClipboardTestEditor.MARKS_MODE
import helium314.keyboard.latin.NatiqClipboardTestEditor.EDITOR
import helium314.keyboard.latin.NatiqClipboardTestEditor.IMAGE_MODE
import helium314.keyboard.latin.NatiqClipboardTestEditor.PLAIN
import helium314.keyboard.latin.NatiqClipboardTestEditor.PREFIX
import helium314.keyboard.latin.NatiqClipboardTestEditor.SUFFIX
import helium314.keyboard.latin.NatiqClipboardTestEditor.WAITING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.FixMethodOrder
import org.junit.runners.MethodSorters
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale

private const val CLIP = "NATIQ clipboard sample — مرحبًا"

private fun sha256(bytes: ByteArray) = NatiqClipboardTestEditor.toHex(
    MessageDigest.getInstance("SHA-256").digest(bytes))

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class NatiqClipboardImeTest {
    private fun systemClipboardService(): ClipboardManager {
        // Android 8 creates the manager's Handler on the calling thread.
        lateinit var manager: ClipboardManager
        instrumentation.runOnMainSync { manager = checkNotNull(app.getSystemService(ClipboardManager::class.java)) }
        return manager
    }

    private fun fixtureState(node: AccessibilityNodeInfo) =
        if (android.os.Build.VERSION.SDK_INT >= 30) node.stateDescription
        else node.extras.getCharSequence(NatiqClipboardTestEditor.STATE_KEY)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation
    private fun evidence(name:String) {
        if(android.os.Build.VERSION.SDK_INT!=31) return
        SystemClock.sleep(350)
        val bmp=checkNotNull(automation.takeScreenshot())
        try {
            java.io.File(app.cacheDir,"nr-$name.jpg").outputStream().use {
                assertTrue(bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it))
            }
        } finally { bmp.recycle() }
    }
    private var readingSearchPanel = false

    // Switching between the AndroidView grid and Compose results replaces virtual
    // descendants without changing the window ID. Read a fresh accessibility tree.
    private fun fixtureWindows(): List<AccessibilityWindowInfo> {
        if (readingSearchPanel && android.os.Build.VERSION.SDK_INT > 26) {
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            else automation.setServiceInfo(automation.serviceInfo)
        }
        return automation.currentFixtureWindows()
    }

    // Keep this last in NAME_ASCENDING order: an incomplete clear could leave
    // the keyboard panel open, but must not alter the results of other cases.
    @Test fun zzClearingClipboardHistoryKeepsPinnedTextAndAndroidClipboard() {
        val dao = prepareClipboard()
        assertTrue("Clear history fixture must start with a fresh disposable vault", dao.getAll().isEmpty())
        val pinned = "NATIQ pinned • مثبت"
        val unpinned = "NATIQ unpinned • غير مثبت"
        val syntheticTexts = setOf(pinned, unpinned, CAPTURE_CONTROL)
        val systemClipboard = systemClipboardService()
        fun systemText() = systemClipboard.primaryClip?.getItemAt(0)?.text?.toString()
        try {
            val host = openHost()
            val now = System.currentTimeMillis()
            dao.addClip(now, true, pinned)
            dao.addClip(now + 1, false, unpinned)
            startFixture(host, "--es $COPY_CASE ordinary")
            waitFor("native editor verified its synthetic Android clipboard") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    fixtureState(it)?.toString() == COPY_OK + "ordinary"
            }
            assertEquals(CAPTURE_CONTROL, systemText())

            openClipboard()
            fun tile(text: String) = visibleImeBounds {
                it.packageName == app.packageName && it.text?.toString() == text
            }
            fun awaitTile(text: String) = waitFor("synthetic clipboard history row") {
                it.packageName == app.packageName && it.text?.toString() == text
            }
            awaitTile(pinned)
            awaitTile(unpinned)
            evidence("clipboard-pins")
            val clear = revealClipboardToolbarButton(R.string.clear_clipboard, towardStart = true)
            assertTrue("The visible Clear history control did not accept its Android click action",
                clear.first.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            val end = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < end &&
                (dao.getAll().any { !it.isPinned } || tile(unpinned) != null)) {
                SystemClock.sleep(50)
            }
            val remainingUnpinned = dao.getAll().filterNot { it.isPinned }
            assertTrue("History clear must remove every unpinned fixture record; " +
                "count=${remainingUnpinned.size}; originalStillPresent=${remainingUnpinned.any { it.text == unpinned }}; " +
                "systemCopyPresent=${remainingUnpinned.any { it.text == CAPTURE_CONTROL }}", remainingUnpinned.isEmpty())
            assertEquals(pinned, dao.getAll().single().text)
            assertTrue("The unpinned tile must disappear from the visible history", tile(unpinned) == null)
            awaitTile(pinned)
            assertEquals(CAPTURE_CONTROL, systemText())
            tap(revealClipboardToolbarButton(R.string.close_history, towardStart = false).second)
            assertMainKeyboard()
        } finally {
            dao.getAll().filter { it.text in syntheticTexts }.forEach {
                if (it.isPinned) dao.togglePinned(it)
                dao.deleteUnpinnedEntry(it)
            }
        }
    }

    @Test fun clipboardTileInsertsIntoAnotherPackageAndReturnsToAlphabet() {
        val dao = prepareClipboard()
        dao.addClip(System.currentTimeMillis(), false, CLIP)
        val seeded = dao.getAll().single { it.text == CLIP }

        try {
            if (android.os.Build.VERSION.SDK_INT==31) {
                val times=mutableListOf<Long>()
                val startMemory=android.os.Debug.getPss()
                repeat(100) { cycle ->
                    // Changing the prefix proves that this is the new fixture, not a cached window.
                    openHost(marksCase=cycle%2==0)
                    val begin=SystemClock.elapsedRealtime()
                    openClipboard()
                    waitFor("authorized tile on cycle $cycle") {
                        it.packageName==app.packageName && it.text?.toString()==CLIP
                    }
                    times.add(SystemClock.elapsedRealtime()-begin)
                    assertEquals(listOf(CLIP),dao.getAll().map { it.text })
                    if(cycle==99) evidence("clipboard-100")
                    // The first reveal scrolls the toolbar. An immediate touch during
                    // the fling can stop scrolling without activating the close key.
                    val (close, bounds) = revealClipboardToolbarButton(R.string.close_history, towardStart=false)
                    if (!close.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(bounds)
                    automation.waitForIdle(150, 5000)
                    automation.setServiceInfo(automation.serviceInfo)
                    assertMainKeyboard()
                    instrumentation.runOnMainSync {
                        assertFalse(KeyboardSwitcher.getInstance().isShowingClipboardHistory)
                    }
                }
                android.util.Log.i("NatiqImeFixture","cycles=100 medianMsIncludingIdle="+times.sorted()[50]+
                    " firstMs="+times.first()+" startPssKiB="+startMemory+" endPssKiB="+android.os.Debug.getPss())
            }
            val host = openHost()
            openClipboard()
            tap(waitFor("saved clipboard tile") { it.packageName == app.packageName && it.text?.toString() == CLIP })
            waitFor("exact inserted text in the separate app") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + CLIP + SUFFIX
            }
            assertMainKeyboard()
        } finally {
            dao.deleteUnpinnedEntry(seeded)
        }
    }

    @Test fun editedClipboardTilePastesTheNewMultilingualTextWithoutOldContent() {
        val dao = prepareClipboard()
        val original = "Old clip fixture • نص سابق"
        val updated = "سطر مُعدّل ✓\n    val answer = 42"
        dao.addClip(System.currentTimeMillis(), false, original)
        val initial = dao.textHistorySnapshot().single { it.text == original }

        try {
            // Use the same encrypted implementation invoked by the settings editor.
            // The paste below is an actual touch on NATIQ, into a separate app.
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(initial, updated))
            val row = dao.textHistorySnapshot().single { it.entry.id == initial.entry.id }
            assertEquals(updated, row.text)
            assertEquals(initial.copiedAt, row.copiedAt)
            assertTrue(dao.textHistorySnapshot().none { it.text == original })

            assertEditedTextPastesIntoSeparateEditor(updated)
        } finally {
            dao.deleteUnpinnedEntry(initial.entry)
        }
    }

    internal fun assertEditedTextPastesIntoSeparateEditor(updated: String) {
        prepareClipboard()
        val host = openHost()
        openClipboard()
        tap(waitFor("updated clipboard tile") {
            it.packageName == app.packageName && it.text?.toString() == updated
        })
        waitFor("exact updated multiline content and caret in the separate app") {
            it.packageName == host && it.contentDescription == EDITOR &&
                it.text?.toString() == PREFIX + updated + SUFFIX &&
                it.textSelectionStart == PREFIX.length + updated.length &&
                it.textSelectionEnd == it.textSelectionStart
        }
        assertMainKeyboard()
    }

    @Test fun protectedImageTileGrantsTheNativeReceiverTheOriginalPng() {
        val dao = prepareClipboard()
        val pixels = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val png = try {
            pixels.eraseColor(Color.MAGENTA)
            ByteArrayOutputStream().use {
                assertTrue(pixels.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally {
            pixels.recycle()
        }
        val expectedDigest = sha256(png)
        val seeded = dao.saveProtectedMedia(System.currentTimeMillis(), null, listOf("image/png"),
            png.inputStream(), app.prefs()) { true }
        try {
            val imported=saveScreenshot(app,dao,System.currentTimeMillis(),png.inputStream()) { true }
            assertEquals(seeded.id,imported.id)
            assertTrue(app.clipIndex().getBoolean("shot"+imported.id,false))
            val host = openHost(imageCase = true)
            openClipboard()
            val imageLabel = app.getString(R.string.natiq_saved_clipboard_image)
            // The thumbnail replaces the placeholder asynchronously and can change a
            // wrap-content tile's height. Touch the settled, visible part of the card.
            if(android.os.Build.VERSION.SDK_INT==31) {
                val labels=app.resources.getStringArray(R.array.n4_filters)
                val switcher=KeyboardSwitcher.getInstance()
                val expected=dao.getAll().map { it.id }.toSet()
                waitForStableImageTile(imageLabel)
                lateinit var list: androidx.recyclerview.widget.RecyclerView
                instrumentation.runOnMainSync {
                    list = checkNotNull(switcher.visibleKeyboardView.findViewById(R.id.clipboard_list))
                    assertTrue(list.isAttachedToWindow && list.isShown)
                }
                val adapter=list.adapter as helium314.keyboard.keyboard.clipboard.ClipboardAdapter
                repeat(20) { cycle ->
                    for(index in listOf(0,1,2,3,4,5,0)) {
                        instrumentation.runOnMainSync {
                            val tabs=ArrayList<android.view.View>()
                            switcher.visibleKeyboardView.findViewsWithText(tabs,labels[index],android.view.View.FIND_VIEWS_WITH_TEXT)
                            val tab=tabs.filterIsInstance<android.widget.TextView>().single { it.text.toString()==labels[index] }
                            assertTrue(tab.performClick())
                            assertTrue(tab.isSelected)
                            assertEquals(index,adapter.category)
                            if(index==0) {
                                assertEquals(expected.size,adapter.itemCount)
                                assertEquals(expected,adapter.visibleEntries.map { it.id }.toSet())
                                assertTrue(list.visibility==android.view.View.VISIBLE)
                            }
                        }
                        instrumentation.waitForIdleSync()
                    }
                    assertEquals(expectedDigest,sha256(dao.readProtectedMedia(checkNotNull(
                        helium314.keyboard.latin.database.parseProtectedClipboardFilename(seeded.filename))) { true }))
                    android.util.Log.i("NatiqImeFixture","category-cycle=$cycle verified")
                }
                for(which in listOf(2,3,0)) {
                    tap(waitFor("clipboard category",windowFilter={it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}) {
                        it.packageName==app.packageName && it.text?.toString()==labels[which]
                    })
                    waitForStableImageTile(imageLabel)
                    evidence("category-$which")
                }
            }
            val settled=waitForStableImageTile(imageLabel)
            evidence("clipboard-image")
            tap(settled)
            waitFor("identical PNG received through native EditText") {
                it.packageName == host && it.contentDescription == EDITOR && fixtureState(it)?.toString() == expectedDigest
            }
            waitFor("host text unchanged after image receipt") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + SUFFIX
            }
            assertMainKeyboard()
        } finally {
            app.clipIndex().edit().remove("shot"+seeded.id).apply()
            dao.deleteUnpinnedEntry(seeded)
        }
    }

    @Test fun translationReplacesOnlyItsOwnHostRange() {
        prepareClipboard()
        val prefs=app.prefs()
        val old=prefs.getString("mt_pair",null)
        val live=prefs.all["n7_live_insert"] as? Boolean
        val pack=LanguagePack.packs.single { it.direction=="enar" }
        val stage=pack.stage(app)
        assertTrue("Use a fresh disposable model store",!pack.folder(app).exists() && stage.mkdirs())
        try {
            prepareMtFixture(instrumentation,pack,stage)
            kotlinx.coroutines.runBlocking { pack.install(app,false) {} }
            assertTrue(prefs.edit().putBoolean("n7_live_insert",true).putString("mt_pair","enar").commit())
            val host=openHost()
            assertTrue(prefs.edit().putBoolean("n7_live_insert",false).commit())
            // Keep the layout-menu check, then verify the separate expanded toolbar entry.
            selectMode(R.string.nx_translation)
            fun expectDraft(value: String) {
                waitFor("translation source length ${value.length}", windowFilter = {
                    it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                }) {
                    it.packageName == app.packageName &&
                        it.viewIdResourceName?.endsWith(":id/natiq_translation_source") == true &&
                        it.text?.toString() == value
                }
            }
            for ((index, letter) in "hell".withIndex()) {
                tapKey(letter.toString())
                expectDraft("hell".take(index + 1))
            }
            // Earlier prefixes can already offer hello in a different position.
            instrumentation.waitForIdleSync()
            automation.waitForIdle(200, 5000)
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            else if (android.os.Build.VERSION.SDK_INT > 26) automation.setServiceInfo(automation.serviceInfo)
            evidence("translation-candidates")
            tap(waitFor("completion from translation source",windowFilter={it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}) {
                it.packageName==app.packageName && it.text?.toString()=="hello" && it.isClickable
            })
            expectDraft("hello")
            waitFor("draft suggestion isolated from host") {
                it.packageName==app.packageName && it.text?.toString()?.trim()=="hello" && !it.isClickable
            }
            waitFor("manual translation output") {
                it.packageName==app.packageName && it.text?.toString()?.contains("مرحبا")==true
            }
            waitFor("no automatic host write") {
                it.packageName==host && it.contentDescription==EDITOR && it.text?.toString()==PREFIX+SUFFIX
            }
            evidence("draft-only")
            repeat(5) { tapKey(app.getString(R.string.spoken_description_delete)) }
            assertTrue(prefs.edit().putBoolean("n7_live_insert",true).commit())
            tap(waitFor("close the first translation panel",windowFilter={it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}) {
                it.packageName==app.packageName && it.text?.toString()==app.getString(R.string.mt_close)
            })
            automation.waitForIdle(300,6000)
            val translate=app.getString(R.string.nx_translation)
            if (visibleImeBounds { it.text?.toString()==translate }==null) {
                tap(waitFor("show tools for translation") {
                    it.viewIdResourceName?.endsWith(":id/suggestions_strip_toolbar_key")==true
                })
            }
            val target=waitFor("translation in tools",windowFilter={it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}) {
                it.packageName==app.packageName && it.text?.toString()==translate && it.isVisibleToUser
            }
            evidence("toolbar-translation")
            tap(target)
            waitFor("installed model available in translation panel") {
                it.packageName==app.packageName && it.text?.toString()==app.getString(R.string.mt_ready)
            }
            fun expect(value:String) {
                waitFor("only the translated composition between intact prefix and suffix") {
                    it.packageName==host && it.contentDescription==EDITOR &&
                        it.text?.toString()==PREFIX+value+SUFFIX &&
                        it.textSelectionStart==PREFIX.length+value.length && it.textSelectionEnd==it.textSelectionStart
                }
            }
            tapKey("h")
            tapKey("e")
            expect("هو")
            tapKey("l")
            tapKey("l")
            tapKey("o")
            expect("مرحبا")
            evidence("translation-output")
            tap(waitFor("close the translation panel",windowFilter={it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}) {
                it.packageName==app.packageName && it.text?.toString()==app.getString(R.string.mt_close)
            })
            assertMainKeyboard()
            expect("مرحبا")
        } finally {
            prefs.edit().putString("mt_pair",old).apply {
                if(live==null) remove("n7_live_insert") else putBoolean("n7_live_insert",live)
            }.commit()
            kotlinx.coroutines.runBlocking { pack.erase(app) }
        }
    }

    @Test fun typingModesKeepTheEditorTextAndCaret() {
        prepareClipboard()
        val host = openHost()
        fun enterMode(label: Int) {
            selectMode(label)
            // ListView dispatch can return before the popup is dismissed and the keys reflow.
            instrumentation.waitForIdleSync()
            automation.waitForIdle(350, 6000)
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            else automation.setServiceInfo(automation.serviceInfo)
        }
        fun assertEditor(inserted: String, suffix: String = SUFFIX) {
            waitFor("host text and selection preserved across keyboard modes") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + inserted + suffix &&
                    it.textSelectionStart == PREFIX.length + inserted.length &&
                    it.textSelectionEnd == it.textSelectionStart
            }
        }
        assertEditor("")
        enterMode(R.string.natiq_layout_programming)
        evidence("programming")
        tapKey("{")
        assertEditor("{")
        enterMode(R.string.natiq_layout_math)
        evidence("math")
        tapKey("π")
        assertEditor("{π")
        enterMode(R.string.natiq_layout_computer)
        tapKey(app.getString(R.string.natiq_layout_forward_delete))
        assertEditor("{π", SUFFIX.drop(1))
        // Use the disclosed ABC shortcut, not a test helper, to return to alphabet.
        tapKey(app.getString(R.string.spoken_description_to_alpha))
        val toSymbols = app.getString(R.string.spoken_description_to_symbol)
        waitFor("ordinary typing page restored") {
            it.packageName == app.packageName && it.contentDescription?.toString() == toSymbols
        }
        assertEditor("{π", SUFFIX.drop(1))
    }

    @Test fun writingDiacriticsInsertCombiningMarksWithoutTheDisplayCircle() {
        prepareClipboard()
        val host = openHost(marksCase = true)
        fun assertArabicEditor(marks: String) {
            waitFor("exact combining marks and caret in the separate app") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == ARABIC_PREFIX + marks + SUFFIX &&
                    it.textSelectionStart == ARABIC_PREFIX.length + marks.length &&
                    it.textSelectionEnd == it.textSelectionStart
            }
        }

        assertArabicEditor("")
        selectMode(R.string.natiq_layout_diacritics)
        evidence("marks-layout")
        tapKey("\u064e") // Fatha. The dotted circle is a key label, not inserted.
        assertArabicEditor("\u064e")
        tapKey("\u0651") // Shadda, after the existing combining mark.
        assertArabicEditor("\u064e\u0651")
        tapKey(app.getString(R.string.spoken_description_to_alpha))
        val toSymbols = app.getString(R.string.spoken_description_to_symbol)
        waitFor("ordinary typing page restored after diacritics") {
            it.packageName == app.packageName && it.contentDescription?.toString() == toSymbols
        }
        assertArabicEditor("\u064e\u0651")
    }

    @Test fun fieldCtrlActionsOperateOnMixedHostText() {
        val dao = prepareClipboard()
        val host = openHost(marksCase = true)
        val original = ARABIC_PREFIX + SUFFIX
        val ctrl = keyBounds("Ctrl ⋯")
        assertTrue(ctrl.bottom <= keyBounds(app.getString(R.string.spoken_description_to_symbol)).top)
        fun shortcut(letter: String, label: Int) {
            tapKey("Ctrl ⋯")
            val ar = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag("ar"))
            })
            val descriptions = listOf(app,ar).map { it.getString(R.string.natiq_shortcut, letter, it.getString(label)) }
            tap(waitFor("Ctrl choice $letter") {
                it.packageName == app.packageName && it.text?.toString().orEmpty() in descriptions
            })
        }
        fun selectAll() {
            shortcut("A", R.string.natiq_all)
            waitFor("full mixed selection") {
                it.packageName == host && it.contentDescription == EDITOR && it.textSelectionStart == 0 &&
                    it.textSelectionEnd == original.length && it.text?.toString() == original
            }
        }
        val clipboard = systemClipboardService()
        try {
            selectAll()
            shortcut("C", R.string.natiq_copy)
            val deadline = android.os.SystemClock.uptimeMillis() + 4000
            while (clipboard.primaryClip?.getItemAt(0)?.text?.toString() != original &&
                android.os.SystemClock.uptimeMillis() < deadline) android.os.SystemClock.sleep(50)
            assertEquals(original,clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            selectAll()
            shortcut("X", R.string.natiq_cut)
            waitFor("cut removed exactly selection") {
                it.packageName == host && it.contentDescription == EDITOR && it.text.isNullOrEmpty()
            }
            shortcut("V", R.string.natiq_paste)
            waitFor("paste restored mixed text once") {
                it.packageName == host && it.contentDescription == EDITOR && it.text?.toString() == original
            }
        } finally {
            instrumentation.waitForIdleSync()
            if (clipboard.primaryClip?.getItemAt(0)?.text?.toString() == original)
                helium314.keyboard.compat.ClipboardManagerCompat.clearPrimaryClip(clipboard)
            dao.getAll().filter { it.text == original }.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    @Test fun writingShortcutsSelectAllInTheHostWithoutLeakingCtrl() {
        prepareClipboard()
        val host = openHost()
        selectMode(R.string.natiq_layout_computer)
        // Both pages expose Ctrl. Wait for a Computer-only node before looking
        // up its bounds so accessibility cannot return the alphabet's bottom row.
        val top = keyBounds(app.getString(R.string.natiq_layout_forward_delete))
        assertTrue("Computer Ctrl must share the top row with Del", keyBounds("Ctrl").centerY() in top.top until top.bottom)
        tapKey("Ctrl")
        tapKey("a")
        waitFor("Ctrl+A selected all original text in the separate app") {
            it.packageName == host && it.contentDescription == EDITOR &&
                it.text?.toString() == PREFIX + SUFFIX &&
                it.textSelectionStart == 0 && it.textSelectionEnd == (PREFIX + SUFFIX).length
        }

        // A one-shot modifier must have cleared: z must replace the selection, not undo.
        tapKey("z")
        waitFor("unmodified z replaced the selection in the separate app") {
            it.packageName == host && it.contentDescription == EDITOR &&
                it.text?.toString() == "z" && it.textSelectionStart == 1 && it.textSelectionEnd == 1
        }
        tapKey(app.getString(R.string.spoken_description_to_alpha))
        val toSymbols = app.getString(R.string.spoken_description_to_symbol)
        waitFor("ordinary typing page restored after the shortcut") {
            it.packageName == app.packageName && it.contentDescription?.toString() == toSymbols
        }
        waitFor("shortcut result and caret preserved after returning to Letters") {
            it.packageName == host && it.contentDescription == EDITOR &&
                it.text?.toString() == "z" && it.textSelectionStart == 1 && it.textSelectionEnd == 1
        }
    }

    @Test fun decorationPreviewReplacesOnlyTheSelectedTextInTheHost() {
        val dao = prepareClipboard()
        val clipboard = systemClipboardService()
        val original = ARABIC_PREFIX + SUFFIX
        val start = PREFIX.length
        val end = ARABIC_PREFIX.length
        val decorated = "✦ " + original.substring(start, end) + " ✦"
        val result = original.substring(0, start) + decorated + original.substring(end)

        fun selectRange(host: String) {
            fun focusedEditor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                if (node.packageName == host && node.contentDescription == EDITOR && node.isFocused) return node
                return (0 until node.childCount).firstNotNullOfOrNull { index ->
                    node.getChild(index)?.let(::focusedEditor)
                }
            }
            val editor = checkNotNull(automation.currentFixtureWindows().firstNotNullOfOrNull { it.root?.let(::focusedEditor) })
            val selection = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
            }
            assertTrue(editor.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection))
            waitFor("unmodified selected Arabic range before decoration") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == original && it.textSelectionStart == start && it.textSelectionEnd == end
            }
        }

        fun tapPanel(label: Int) = tap(waitFor("text decoration action") {
            it.packageName == app.packageName && it.text?.toString() == app.getString(label)
        })
        fun preview(host: String) {
            selectMode(R.string.natiq_decorate_selection)
            tapPanel(R.string.natiq_decorate_sparkle)
            waitFor("exact Arabic preview in NATIQ") {
                it.packageName == app.packageName && it.text?.toString() == decorated
            }
            waitFor("the host remains unchanged during preview") {
                it.packageName == host && it.contentDescription == EDITOR && it.text?.toString() == original
            }
        }

        try {
            val host = openHost(marksCase = true)
            selectRange(host)
            preview(host)
            tapPanel(R.string.natiq_decorate_copy)
            val deadline = SystemClock.uptimeMillis() + 4_000
            while (SystemClock.uptimeMillis() < deadline &&
                clipboard.primaryClip?.getItemAt(0)?.text?.toString() != decorated) SystemClock.sleep(75)
            val copied = checkNotNull(clipboard.primaryClip)
            assertEquals(decorated, copied.getItemAt(0).text.toString())
            assertTrue(copied.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
            val captureDeadline = SystemClock.uptimeMillis() + 600
            do {
                assertTrue("Explicit decoration copies must not enter NATIQ clipboard history",
                    dao.getAll().none { it.text == decorated })
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < captureDeadline)
            waitFor("copy preserves the full text and selection in the host") {
                it.packageName == host && it.contentDescription == EDITOR && it.text?.toString() == original &&
                    it.textSelectionStart == start && it.textSelectionEnd == end
            }
            preview(host)
            tapPanel(R.string.natiq_decorate_replace)
            waitFor("the chosen decoration and final caret in the separate host") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == result &&
                    it.textSelectionStart == start + decorated.length && it.textSelectionEnd == start + decorated.length
            }
            val privateHost = openHost(marksCase = true, noLearning = true)
            selectRange(privateHost)
            tapKey(app.getString(R.string.natiq_layout_menu))
            val typing = waitFor("visible mode list for the protected editor") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_layout_typing)
            }
            val decoration = app.getString(R.string.natiq_decorate_selection)
            assertTrue("A no-learning field must not expose the decoration action",
                visibleImeBounds { it.text?.toString() == decoration } == null)
            tap(typing)
        } finally {
            if (clipboard.primaryClip?.getItemAt(0)?.text?.toString() == decorated) helium314.keyboard.compat.ClipboardManagerCompat.clearPrimaryClip(clipboard)
            dao.getAll().filter { it.text == decorated }.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    @Test fun emojiFavoritesAddReopenInsertAndRemoveThroughSearch() {
        prepareClipboard()
        val prefs = app.prefs()
        val previous = helium314.keyboard.keyboard.emoji.NatiqEmojiFavorites.load(prefs)
        val emoji = "😂"
        helium314.keyboard.keyboard.emoji.NatiqEmojiFavorites.save(prefs, emptyList())
        val host = openHost()
        fun activateSearchControl(label: Int) {
            val control = app.getString(label)
            val title = app.getString(R.string.emoji_search_title)
            val deadline = SystemClock.uptimeMillis() + 12_000
            var previousBounds: Rect? = null
            var stableSince = 0L
            while (SystemClock.uptimeMillis() < deadline) {
                val now = SystemClock.uptimeMillis()
                val button = fixtureWindows().firstNotNullOfOrNull { window ->
                    if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) null
                    else window.root?.takeIf { root ->
                        findNode(root) { it.packageName == app.packageName && it.text?.toString() == title } != null
                    }?.let { root ->
                        findNode(root) {
                            it.packageName == app.packageName && it.text?.toString() == control
                        }
                    }
                }
                val bounds = button?.let { Rect().also(it::getBoundsInScreen) }?.takeUnless { it.isEmpty }
                if (bounds != previousBounds) {
                    previousBounds = bounds
                    stableSince = now
                }
                if (button != null && bounds != null && now - stableSince >= 250) {
                    android.util.Log.i("NatiqImeFixture", "activate visible emoji search control resource=$label")
                    // Compose can expose the label separately from the button action.
                    // Stay inside the rendered control, never dispatch to the whole panel.
                    var target: AccessibilityNodeInfo? = button
                    while (target != null && target.isVisibleToUser && target.packageName == app.packageName) {
                        val rect = Rect().also(target::getBoundsInScreen)
                        if (!rect.contains(bounds.centerX(), bounds.centerY()) ||
                            rect.height() > bounds.height() * 4) break
                        if (target.isEnabled && AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK in target.actionList &&
                            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                        target = target.parent
                    }
                    // The button may expose only text. Confirm the label is still in the
                    // same location before sending a real touch to its visible centre.
                    if (button.refresh() && button.isVisibleToUser && button.text?.toString() == control &&
                        Rect().also(button::getBoundsInScreen) == bounds) {
                        tap(bounds)
                        return
                    }
                    previousBounds = null
                }
                SystemClock.sleep(75)
            }
            throw AssertionError("No stable visible control in the emoji search activity: $control")
        }
        fun awaitSearchFocus() {
            // The title and tabs are published before the new Search IME takes focus.
            waitFor("focused emoji search editor before selecting favorites", windowFilter = {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
            }) { it.packageName == app.packageName && it.isEditable && it.isFocused }
            automation.waitForIdle(300, 8_000)
        }
        fun openFavorites() {
            awaitSearchFocus()
            activateSearchControl(R.string.natiq_emoji_favorites)
            waitFor("favorites selected in the emoji search activity") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_search)
            }
        }
        fun openSearch() {
            selectMode(R.string.emoji_search_title)
            waitFor("emoji search screen") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.emoji_search_title)
                    && it.className?.toString() != "android.widget.ListView"
            }
            waitFor("favorites action in emoji search") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_favorites)
            }
        }
        fun inputQuery(query: String) {
            awaitSearchFocus()
            val field = checkNotNull(fixtureWindows().firstNotNullOfOrNull { window ->
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused) null
                else window.root?.let { root ->
                    findNode(root) { it.packageName == app.packageName && it.isEditable && it.isFocused }
                }
            })
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
            assertTrue("Query entered in local emoji search", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        }
        fun tapEmoji() = tap(waitFor("matching exact emoji", windowFilter = {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION
        }) {
            it.packageName == app.packageName && it.text?.toString() == emoji
        })
        fun hostText(expected: String) {
            waitFor("exact emoji result in the separate host editor", windowFilter = {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive && it.isFocused
            }) {
                it.packageName == host && it.contentDescription == EDITOR && it.isFocused &&
                    it.text?.toString() == expected
            }
            // The editor can appear behind a closing Search activity before the IME accepts taps.
            automation.waitForIdle(300, 8_000)
        }
        try {
            readingSearchPanel = true
            openSearch()
            inputQuery("ضَحِك")
            waitFor("emoji search query applied before editing favorites") {
                it.packageName == app.packageName && it.isEditable && it.text?.toString() == "ضَحِك"
            }
            automation.waitForIdle(300, 8_000)
            activateSearchControl(R.string.natiq_emoji_manage)
            waitFor("add-to-favorites edit state") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_add_hint)
            }
            tapEmoji()
            waitFor("explicit saved confirmation") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_added)
            }
            assertEquals(listOf(emoji), helium314.keyboard.keyboard.emoji.NatiqEmojiFavorites.load(prefs))
            tap(waitFor("return from emoji search") {
                it.packageName == app.packageName &&
                    it.contentDescription?.toString() == app.getString(R.string.spoken_description_action_previous)
            })
            hostText(PREFIX + SUFFIX)
            // Returning from search leaves the emoji keyboard open.
            tapKey(app.getString(R.string.spoken_description_search))
            openFavorites()
            tapEmoji()
            hostText(PREFIX + emoji + SUFFIX)
            tapKey(app.getString(R.string.spoken_description_search))
            openFavorites()
            activateSearchControl(R.string.natiq_emoji_manage)
            waitFor("remove-from-favorites edit state") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_remove_hint)
            }
            tapEmoji()
            waitFor("empty favorites after removing the exact emoji") {
                it.packageName == app.packageName && it.text?.toString() == app.getString(R.string.natiq_emoji_empty)
            }
            assertTrue(helium314.keyboard.keyboard.emoji.NatiqEmojiFavorites.load(prefs).isEmpty())
            tap(waitFor("return from emoji search after removal") {
                it.packageName == app.packageName &&
                    it.contentDescription?.toString() == app.getString(R.string.spoken_description_action_previous)
            })
            hostText(PREFIX + emoji + SUFFIX)
            tapKey(app.getString(R.string.spoken_description_to_alpha))
            keyBounds(app.getString(R.string.natiq_layout_menu))
            hostText(PREFIX + emoji + SUFFIX)
        } finally {
            readingSearchPanel = false
            helium314.keyboard.keyboard.emoji.NatiqEmojiFavorites.save(prefs, previous)
        }
    }

    @Test fun writingUndoAndRedoButtonsRestoreSupportedHostText() {
        prepareClipboard()
        val host = openHost()
        selectMode(R.string.natiq_layout_computer)

        // The selector closes asynchronously. The first matching "z" may
        // still belong to the alphabet row, not the new computer keyboard.
        val undo = app.getString(R.string.undo)
        val redo = app.getString(R.string.redo)
        keyBounds(undo)
        keyBounds(redo)

        fun awaitText(label: String, middle: String) = waitFor(label) {
            it.packageName == host && it.contentDescription == EDITOR &&
                it.text?.toString() == PREFIX + middle + SUFFIX
        }

        awaitText("the original text in the separate editor", "")
        tapKey("z")
        awaitText("an actual edit in the separate app", "z")
        tapKey(undo)
        awaitText("computer Undo restores the original host text", "")
        tapKey(redo)
        awaitText("computer Redo restores the edited host text", "z")
    }

    @Test fun writingUsesChosenNumeralsWithoutLeavingArabic() {
        prepareClipboard()
        val host = openHost()
        val prefs = app.prefs()
        val original = prefs.all
        val switcher = KeyboardSwitcher.getInstance()
        val richImm = RichInputMethodManager.getInstance()
        val originalSubtype = richImm.currentSubtype.rawSubtype

        fun changeDigits(localized: Boolean) {
            instrumentation.runOnMainSync {
                check(prefs.edit().putBoolean(Settings.PREF_LOCALIZED_NUMBER_ROW, localized).commit())
                // Exercise the same refresh as the Localize number row settings control.
                KeyboardLayoutSet.onSystemLocaleChanged()
                switcher.reloadKeyboard()
            }
            automation.waitForIdle(200, 5000)
        }
        fun assertArabicText(inserted: String) {
            waitFor("literal numeral and caret in the separate app") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + inserted + SUFFIX &&
                    it.textSelectionStart == PREFIX.length + inserted.length &&
                    it.textSelectionEnd == it.textSelectionStart
            }
        }
        fun tapBoth(digit: String, initial: String) {
            instrumentation.runOnMainSync {
                val row = checkNotNull(switcher.keyboard).sortedKeys.filter { it.code == '1'.code || it.code == '١'.code }
                assertEquals(listOf(digit.single().code),row.map { it.code })
            }
            // API 34+ caches the previous numeral row under the same virtual ids.
            if(android.os.Build.VERSION.SDK_INT>=34) automation.clearCache()
            tapKey(digit)
            assertArabicText(initial + digit)
            val symbols = keyBounds(app.getString(R.string.spoken_description_to_symbol))
            tap(symbols)
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertEquals(helium314.keyboard.keyboard.KeyboardElement.NUMPAD, switcher.keyboard?.mId?.element)
            }
            automation.waitForIdle(200, 5000)
            // Android 14+ can cache the previous alphabet descendants under
            // these same virtual IDs even after the live NUMPAD assertion.
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val letters = keyBounds(app.getString(R.string.spoken_description_to_alpha))
            instrumentation.runOnMainSync {
                assertEquals(helium314.keyboard.keyboard.KeyboardElement.NUMPAD, switcher.keyboard?.mId?.element)
                assertEquals("ar", richImm.currentSubtypeLocale.language)
            }
            evidence(if (digit=="1") "numeric-latin" else "numeric-arabic")
            assertTrue("The symbol switch changed touch target", letters.contains(symbols.centerX(), symbols.centerY()))
            tapKey(digit)
            assertArabicText(initial + digit + digit)
            tapKey(app.getString(R.string.spoken_description_to_alpha))
            keyBounds(app.getString(R.string.spoken_description_to_symbol))
            automation.waitForIdle(200, 5000)
        }

        try {
            instrumentation.runOnMainSync {
                check(prefs.edit().putBoolean(Settings.PREF_SHOW_NUMBER_ROW, true)
                    .putBoolean(Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS, true).commit())
                val arabic = SubtypeSettings.getAllAvailableSubtypes().single {
                    it.locale().toLanguageTag() == "ar" && it.mainLayoutNameOrQwerty() == "arabic"
                }
                SubtypeSettings.addEnabledSubtype(prefs, originalSubtype)
                SubtypeSettings.addEnabledSubtype(prefs, arabic)
                switcher.switchToSubtype(arabic)
            }
            changeDigits(true)
            assertTrue("Arabic subtype must be active", richImm.currentSubtypeLocale.language == "ar")
            tapBoth("\u0661", "")
            changeDigits(false)
            assertTrue("Numeral preference must not switch language", richImm.currentSubtypeLocale.language == "ar")
            tapBoth("1", "\u0661\u0661")
            assertTrue("Returning from Symbols must restore Arabic", richImm.currentSubtypeLocale.language == "ar")
            if(android.os.Build.VERSION.SDK_INT==31) {
                evidence("r2-arabic")
                tapKey(app.getString(R.string.spoken_description_to_symbol))
                tapKey("١٢٣٤")
                keyBounds("1234")
                evidence("r2-eastern")
                tapKey("1234")
                keyBounds("١٢٣٤")
                // The alphabet 123 and keypad @?! both announce "Symbols", at
                // different positions. Match the current virtual key to its live hit box.
                val expected = Rect()
                instrumentation.runOnMainSync {
                    val keypad = checkNotNull(switcher.keyboard)
                    assertEquals(KeyboardElement.NUMPAD, keypad.mId.element)
                    val view = checkNotNull(switcher.mainKeyboardView)
                    val location = IntArray(2)
                    view.getLocationOnScreen(location)
                    expected.set(checkNotNull(keypad.getKey(KeyCode.SYMBOL)).hitBox)
                    expected.offset(location[0] + view.paddingLeft, location[1] + view.paddingTop)
                }
                val symbols = keyBounds(app.getString(R.string.spoken_description_to_symbol))
                assertTrue("Wrong symbols target: $symbols vs $expected", expected.contains(symbols.centerX(), symbols.centerY()))
                tap(symbols)
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync { assertEquals(KeyboardElement.SYMBOLS, switcher.keyboard?.mId?.element) }
                keyBounds(app.getString(R.string.spoken_description_to_alpha))
                evidence("r2-symbols")
                tapKey(app.getString(R.string.spoken_description_to_alpha))
                assertEquals("ar",richImm.currentSubtypeLocale.language)
                keyBounds("@?!")
                for((name,letter) in listOf("alif" to 'ا',"dad" to 'ض',"jim" to 'ج',"marks" to '.')) {
                    val view=checkNotNull(switcher.mainKeyboardView)
                    val key=checkNotNull(switcher.keyboard?.getKey(letter.code))
                    val point=IntArray(2)
                    instrumentation.runOnMainSync { view.getLocationOnScreen(point) }
                    val down=SystemClock.uptimeMillis()
                    fun inject(action:Int) {
                        val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,
                            point[0]+view.paddingLeft+key.x+key.width/2f,
                            point[1]+view.paddingTop+key.y+key.height/2f,0)
                        event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                        try { assertTrue(automation.injectInputEvent(event,true)) } finally { event.recycle() }
                    }
                    inject(MotionEvent.ACTION_DOWN)
                    try {
                        SystemClock.sleep(800)
                        evidence("popup-$name")
                        instrumentation.runOnMainSync { assertTrue(view.isShowingPopupKeysPanel) }
                    } finally { inject(MotionEvent.ACTION_CANCEL) }
                    instrumentation.waitForIdleSync()
                    instrumentation.runOnMainSync { assertFalse(view.isShowingPopupKeysPanel) }
                    assertArabicText("١١11")
                }
                assertArabicText("١١11")
                val spaceName=app.getString(R.string.spoken_description_space)
                val distance=56f*app.resources.displayMetrics.density
                swipeOneStep(keyBounds(spaceName),distance)
                automation.waitForIdle(250,5000)
                assertEquals(originalSubtype,richImm.currentSubtype.rawSubtype)
                assertArabicText("١١11")
                evidence("r2-language")
                swipeOneStep(keyBounds(spaceName),-distance)
                automation.waitForIdle(250,5000)
                assertEquals("ar",richImm.currentSubtypeLocale.language)
                assertArabicText("١١11")
            }
        } finally {
            instrumentation.runOnMainSync {
                switcher.switchToSubtype(originalSubtype)
                val editor = prefs.edit()
                for (key in listOf(Settings.PREF_SHOW_NUMBER_ROW, Settings.PREF_SHOW_NUMBER_ROW_IN_SYMBOLS,
                    "n7_digits", Settings.PREF_LOCALIZED_NUMBER_ROW, Settings.PREF_ENABLED_SUBTYPES, Settings.PREF_SELECTED_SUBTYPE)) {
                    when (val old = original[key]) {
                        is Boolean -> editor.putBoolean(key, old)
                        is String -> editor.putString(key, old)
                        else -> editor.remove(key)
                    }
                }
                check(editor.commit())
                SubtypeSettings.reloadEnabledSubtypes(app)
                KeyboardLayoutSet.onSystemLocaleChanged()
                switcher.reloadKeyboard()
            }
        }
    }

    @Test fun writingUsesSingleGraphemeStepsDuringTouchSwipes() {
        prepareClipboard()
        val prefs = app.prefs()
        val original = prefs.all
        val spaceSwipe = Settings.PREF_SPACE_HORIZONTAL_SWIPE
        val deleteSwipe = Settings.PREF_DELETE_SWIPE

        try {
            instrumentation.runOnMainSync {
                check(prefs.edit().putString(spaceSwipe, KeyboardActionListener.SwipeAction.MOVE_CURSOR.name)
                    .putBoolean(deleteSwipe, true).commit())
            }
            val host = openHost(gestureCase = true)
            val rtl = RichInputMethodManager.getInstance().currentSubtype.isRtlSubtype
            val step = 12f * Resources.getSystem().displayMetrics.density
            val back = if (rtl) step else -step
            val withoutFamily = PREFIX + MARKED_LETTER
            val originalText = GESTURE_PREFIX + SUFFIX

            fun assertHost(label: String, text: String, start: Int, end: Int = start) {
                waitFor(label) {
                    it.packageName == host && it.contentDescription == EDITOR &&
                        it.text?.toString() == text && it.textSelectionStart == start && it.textSelectionEnd == end
                }
            }

            val space = keyBounds(app.getString(R.string.spoken_description_space))
            // This is an intentional cursor gesture, not a swipe while typing rapidly.
            // Let the normal typing guard expire before DOWN, not while holding Space
            // (a held Space legitimately opens the Android language picker).
            val typingGuard = app.resources.getInteger(R.integer.config_gesture_static_time_threshold_after_fast_typing)
            SystemClock.sleep(typingGuard.toLong() + 150)
            swipeOneStep(space, back)
            assertHost("space swipe crosses the whole family emoji", originalText, withoutFamily.length)
            swipeOneStep(space, -back)
            assertHost("reverse space swipe restores the caret", originalText, GESTURE_PREFIX.length)
            val delete = keyBounds(app.getString(R.string.spoken_description_delete))
            swipeOneStep(delete, -step) {
                assertHost("held delete selects exactly the family emoji", originalText,
                    withoutFamily.length, GESTURE_PREFIX.length)
            }
            assertHost("release deletes only the family emoji", withoutFamily + SUFFIX, withoutFamily.length)
            swipeOneStep(delete, -step) {
                assertHost("held delete selects the Arabic letter and its mark", withoutFamily + SUFFIX,
                    PREFIX.length, withoutFamily.length)
            }
            assertHost("release deletes the full marked letter and preserves the suffix",
                PREFIX + SUFFIX, PREFIX.length)
        } finally {
            instrumentation.runOnMainSync {
                val editor = prefs.edit()
                (original[spaceSwipe] as? String)?.let { editor.putString(spaceSwipe, it) }
                    ?: editor.remove(spaceSwipe)
                (original[deleteSwipe] as? Boolean)?.let { editor.putBoolean(deleteSwipe, it) }
                    ?: editor.remove(deleteSwipe)
                check(editor.commit())
            }
        }
    }

    private fun swipeOneStep(bounds: Rect, dx: Float, whileHeld: (() -> Unit)? = null) {
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val down = SystemClock.uptimeMillis()
        fun emit(action: Int, offset: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x + offset, y, 0)
            try {
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                assertTrue("IME swipe touch event must be injected", automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        android.util.Log.i("NatiqImeFixture", "swipe dx=$dx bounds=${bounds.toShortString()}")
        emit(MotionEvent.ACTION_DOWN, 0f)
        var release = false
        try {
            SystemClock.sleep(45)
            emit(MotionEvent.ACTION_MOVE, dx)
            whileHeld?.invoke()
            release = true
        } finally {
            emit(if (release) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL, dx)
        }
    }

    @Test fun writingWithPrivateInputKeepsMarkedAndProtectedCopiesOutOfHistory() {
        val dao = prepareClipboard()
        val samples = setOf(CAPTURE_CONTROL, CAPTURE_MARKED, CAPTURE_PRIVATE, CAPTURE_RESUMED)
        fun history() = dao.getAll().mapNotNull { it.text }.toSet()
        fun publish(host: String, kind: String) {
            startFixture(host, "--es $COPY_CASE $kind")
            waitFor("separate editor verified its synthetic system copy") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    fixtureState(it)?.toString() == COPY_OK + kind
            }
        }
        fun awaitCapture(expected: String) {
            val end = SystemClock.uptimeMillis() + 5000
            while (SystemClock.uptimeMillis() < end && expected !in history()) SystemClock.sleep(50)
            assertTrue("Normal system clipboard event must reach NATIQ history", expected in history())
        }
        fun requireNotCaptured(sample: String, label: String) {
            // Hold the actual editor context while the asynchronous Android event is delivered.
            val end = SystemClock.uptimeMillis() + 600
            do {
                assertTrue(label, sample !in history())
                SystemClock.sleep(50)
            } while (SystemClock.uptimeMillis() < end)
        }
        try {
            assertTrue("No disposable test samples should be present at the start", history().intersect(samples).isEmpty())
            val normalHost = openHost()
            publish(normalHost, "ordinary")
            awaitCapture(CAPTURE_CONTROL)
            publish(normalHost, "marked")
            requireNotCaptured(CAPTURE_MARKED, "Sensitive-marked plain text must not enter history")
            val protectedHost = openHost(noLearning = true)
            publish(protectedHost, "private")
            requireNotCaptured(CAPTURE_PRIVATE, "No-personalized-learning editor must not capture text")

            val resumedHost = openHost()
            publish(resumedHost, "resumed")
            awaitCapture(CAPTURE_RESUMED)
            // The actual clipboard listener and history are active before and after both negative events.
            assertTrue("Sensitive-marked plain text must not enter history", CAPTURE_MARKED !in history())
            assertTrue("Copy while no-personalized-learning is active must not enter history", CAPTURE_PRIVATE !in history())
        } finally {
            // Stop the last synthetic source before draining queued primary-clip callbacks.
            // Keep unexpected rows visible to the next test's fresh-vault assertion.
            val system = systemClipboardService()
            val normal = setOf(CAPTURE_CONTROL, CAPTURE_RESUMED)
            instrumentation.runOnMainSync {
                val clip = system.primaryClip
                if (clip != null && clip.itemCount == 1 &&
                    clip.description.label?.toString() == "NATIQ disposable test copy" &&
                    clip.getItemAt(0).text?.toString() in normal)
                    helium314.keyboard.compat.ClipboardManagerCompat.clearPrimaryClip(system)
            }
            instrumentation.waitForIdleSync()
            assertTrue("Late private clipboard event entered history",
                CAPTURE_MARKED !in history() && CAPTURE_PRIVATE !in history())
            dao.getAll().filter { it.text in normal }.forEach {
                assertTrue("Could not remove disposable copy", dao.deleteUnpinnedEntry(it))
            }
            assertTrue("Synthetic copies remain after cleanup", history().intersect(samples).isEmpty())
        }
    }

    private fun tapKey(description: String) = tap(keyBounds(description))

    private fun keyBounds(description: String): Rect {
        val refreshPage = android.os.Build.VERSION.SDK_INT < 34 && (
            description.firstOrNull()?.isDigit() == true || description == "@?!" ||
            description == app.getString(R.string.spoken_description_to_symbol) ||
            description == app.getString(R.string.spoken_description_to_alpha))
        val bounds = waitFor("keyboard key $description", windowFilter = {
            it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
        }) {
            // Earlier releases lack UiAutomation.clearCache. Refresh reused virtual
            // page and number keys before matching their current label and bounds.
            if (refreshPage && (it.className == "helium314.keyboard.keyboard.Key" ||
                it.viewIdResourceName == app.resources.getResourceName(R.id.keyboard_view)) &&
                (!it.refresh() || !it.isVisibleToUser)) false
            else it.packageName == app.packageName && it.contentDescription?.toString() == description
        }
        val windowBounds = automation.currentFixtureWindows().filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            .map { Rect().also(it::getBoundsInScreen) }
        assertTrue("Key $description at $bounds must land inside the on-screen keyboard: $windowBounds",
            windowBounds.any { it.contains(bounds.centerX(), bounds.centerY()) })
        android.util.Log.i("NatiqImeFixture", "touch key=$description bounds=${bounds.toShortString()}")
        return bounds
    }
    private fun selectMode(label: Int) {
        val menuKey = app.getString(R.string.natiq_layout_menu)
        val menuLabel = app.getString(label)
        val listId = app.resources.getResourceName(R.id.natiq_mode_choices)
        fun menu(): AccessibilityNodeInfo? = automation.currentFixtureWindows().firstNotNullOfOrNull { window ->
            if (window.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) null
            else window.root?.let { root ->
                findNode(root) { it.packageName == app.packageName && it.viewIdResourceName == listId }
            }
        }
        fun mode(node: AccessibilityNodeInfo) =
            node.packageName == app.packageName && node.text?.toString() == menuLabel

        tapKey(menuKey)
        val firstOpen = SystemClock.uptimeMillis() + 1_000
        var menuWasVisible = false
        var retriedOpen = false
        var scrolls = 0
        var nextScroll = firstOpen
        val deadline = SystemClock.uptimeMillis() + 9_000
        while (SystemClock.uptimeMillis() < deadline) {
            val now = SystemClock.uptimeMillis()
            val list = menu()
            if (list != null) {
                menuWasVisible = true
                findNode(list, ::mode)?.let { row ->
                    // Dispatch the Android ListView row's accessibility click when exposed.
                    // Older versions without the action still use a real touch inside the list.
                    if (AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK in row.actionList &&
                        row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
                    val rowBounds = Rect().also(row::getBoundsInScreen)
                    val listBounds = Rect().also(list::getBoundsInScreen)
                    if (rowBounds.intersect(listBounds)) {
                        tap(rowBounds)
                        return
                    }
                }
                if (now >= nextScroll && scrolls < 3 && list.isScrollable &&
                    list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    scrolls++
                    nextScroll = now + 350
                }
            } else if (!menuWasVisible && !retriedOpen && now >= firstOpen) {
                // Retry opening only if it never appeared and the keyboard's same menu key is still visible.
                visibleImeBounds { it.contentDescription?.toString() == menuKey }?.let { bounds ->
                    retriedOpen = true
                    tap(bounds)
                }
            }
            SystemClock.sleep(100)
        }
        // Keep the original failure diagnostics, without accepting a row from a different panel.
        tap(waitFor("keyboard mode $menuLabel", diagnoseModes = true) { node ->
            mode(node) && generateSequence(node.parent) { it.parent }.any { it.viewIdResourceName == listId }
        })
    }

    private fun prepareClipboard(): ClipboardDao {
        val prefs = app.prefs()
        // Only the disposable emulator is altered. Seed saved records without the system clipboard.
        assertTrue(prefs.edit().putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            .putBoolean(Settings.PREF_ABC_AFTER_CLIP, true).commit())
        addPinnedKey(prefs, ToolbarKey.CLIPBOARD)
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo = service
        return checkNotNull(ClipboardDao.getInstance(app))
    }

    private fun startFixture(host: String, extras: String) {
        val target = host + "/" + NatiqClipboardTestEditor::class.java.name
        // API 31's am parser does not implement a named --activity-new-task switch.
        // Oreo can keep the old active IME accessibility window on a singleTop rebind.
        // Recreate only for a new editor, never between copy events in the same case.
        val fresh = android.os.Build.VERSION.SDK_INT == 26 && extras.startsWith("--ez $IMAGE_MODE ")
        val flags = (Intent.FLAG_ACTIVITY_NEW_TASK or
            if (fresh) Intent.FLAG_ACTIVITY_CLEAR_TASK else Intent.FLAG_ACTIVITY_SINGLE_TOP).toString(16)
        val command = automation.executeShellCommand("am start -W -f 0x$flags -n $target $extras")
        val launch = ParcelFileDescriptor.AutoCloseInputStream(command).bufferedReader().use { it.readText() }
        assertTrue("Fixture launch failed: $launch", launch.lineSequence().any {
            it.trim() == "Status: ok" || it.contains("intent has been delivered to currently running")
        })
    }

    private fun openHost(
        imageCase: Boolean = false, marksCase: Boolean = false, gestureCase: Boolean = false,
        noLearning: Boolean = false,
    ): String {
        val host = instrumentation.context.packageName
        check(host != app.packageName)
        val power = checkNotNull(app.getSystemService(PowerManager::class.java))
        val keyguard = checkNotNull(app.getSystemService(KeyguardManager::class.java))
        assertTrue("Touch fixture needs an awake screen", power.isInteractive)
        // Check the real Android lockscreen state; never fake an unlocked editor.
        assertTrue("Touch fixture is obstructed by Keyguard (deviceLocked=${keyguard.isDeviceLocked})",
            !keyguard.isKeyguardLocked)
        val prefix = if (gestureCase) GESTURE_PREFIX else if (marksCase) ARABIC_PREFIX else PREFIX
        startFixture(host, "--ez $IMAGE_MODE $imageCase --ez $MARKS_MODE $marksCase " +
            "--ez $GESTURE_MODE $gestureCase --ez $NO_LEARNING_MODE $noLearning")
        val editorBounds = waitFor("active fixture window and focused host editor", windowFilter = {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive
        }) {
            it.packageName == host && it.contentDescription == EDITOR && it.isFocused &&
                fixtureState(it)?.toString() == (if (imageCase) WAITING else PLAIN) &&
                it.text?.toString() == prefix + SUFFIX &&
                it.textSelectionStart == prefix.length && it.textSelectionEnd == prefix.length
        }
        // Touch the real editor when the emulator has not opened the keyboard automatically.
        // The fixture resets its synthetic caret after that touch.
        if (!automation.currentFixtureWindows().any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
            tap(editorBounds)
        }
        waitFor("NATIQ input window", windowFilter = { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) {
            it.packageName == app.packageName && it.viewIdResourceName?.endsWith(":id/keyboard_view") == true
        }
        // Start each editor case from the normal keyboard, even if a previous
        // assertion failed while history was open; do not reset the previous verdict.
        val closeLabel = app.getString(R.string.close_history)
        visibleImeBounds { it.contentDescription == closeLabel }?.let {
            tap(it)
            assertMainKeyboard()
        }
        if (visibleImeBounds { it.viewIdResourceName?.endsWith(":id/emoji_tab_strip") == true } != null) {
            // Recover the normal keyboard if a previous assertion left the emoji palette open.
            tapKey(app.getString(R.string.spoken_description_to_alpha))
            keyBounds(app.getString(R.string.natiq_layout_menu))
        }
        return host
    }

    private fun openClipboard() {
        automation.waitForIdle(250, 8_000)
        val clipboardLabel = app.getString(R.string.clipboard)
        tap(waitFor("keyboard clipboard toolbar button") {
            it.packageName == app.packageName && it.contentDescription == clipboardLabel
        })
    }

    private fun revealClipboardToolbarButton(
        label: Int, towardStart: Boolean
    ): Pair<AccessibilityNodeInfo, Rect> {
        val description = app.getString(label)
        val viewport = waitFor("clipboard toolbar viewport", windowFilter = {
            it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
        }) { it.viewIdResourceName?.endsWith(":id/clipboard_strip_scroll_view") == true }
        repeat(5) {
            val button = automation.currentFixtureWindows().asSequence()
                .filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                .mapNotNull { it.root }
                .mapNotNull { root ->
                    findNode(root) { node ->
                        node.packageName == app.packageName && node.className == "android.widget.ImageButton" &&
                            node.contentDescription?.toString() == description && node.isVisibleToUser &&
                            node.isClickable && node.isEnabled
                    }
                }
                .firstOrNull()
            val bounds = button?.let { Rect().also(it::getBoundsInScreen) }
            if (button != null && bounds != null && bounds.intersect(viewport) && bounds.width() >= 24)
                return button to bounds
            val left = viewport.left + viewport.width() / 6
            val right = viewport.right - viewport.width() / 6
            val start = if (towardStart) left else right
            val end = if (towardStart) right else left
            val y = viewport.centerY()
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(
                "input swipe $start $y $end $y 240"
            )).use { it.readBytes() }
            SystemClock.sleep(250)
        }
        throw AssertionError("Clipboard toolbar did not reveal $description")
    }

    private fun visibleImeBounds(matches: (AccessibilityNodeInfo) -> Boolean): Rect? =
        automation.currentFixtureWindows().asSequence().filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            .mapNotNull { window ->
                window.root?.let { root -> find(root) { it.packageName == app.packageName && matches(it) } }
            }.firstOrNull()

    private fun waitForStableImageTile(label: String): Rect {
        val end = SystemClock.uptimeMillis() + 12_000
        var last: Rect? = null
        var unchangedSince = 0L
        while (SystemClock.uptimeMillis() < end) {
            val now = SystemClock.uptimeMillis()
            val viewport = visibleImeBounds { it.viewIdResourceName?.endsWith(":id/clipboard_list") == true }
            val card = visibleImeBounds { it.contentDescription == label && it.isClickable }
                ?.takeIf { viewport != null && it.intersect(viewport) }
            if (card != last) {
                last = card
                unchangedSince = now
            }
            if (card != null && now - unchangedSince >= 300) {
                android.util.Log.i("NatiqImeFixture", "touch saved image card bounds=${card.toShortString()}")
                return card
            }
            SystemClock.sleep(75)
        }
        throw AssertionError("Saved image tile never reached stable visible bounds in clipboard history")
    }

    private fun assertMainKeyboard() {
        val end = SystemClock.uptimeMillis() + 12_000
        val closeLabel = app.getString(R.string.close_history)
        while (SystemClock.uptimeMillis() < end) {
            val panelOpen = visibleImeBounds { it.contentDescription == closeLabel } != null
            val keyboard = visibleImeBounds { it.viewIdResourceName?.endsWith(":id/keyboard_view") == true }
            if (!panelOpen && keyboard != null) return
            SystemClock.sleep(75)
        }
        throw AssertionError("Keyboard did not return from clipboard history")
    }

    private fun waitFor(
        label: String,
        diagnoseModes: Boolean = false,
        windowFilter: (AccessibilityWindowInfo) -> Boolean = { true },
        matches: (AccessibilityNodeInfo) -> Boolean
    ): Rect {
        val end = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < end) {
            for (window in fixtureWindows()) {
                if (!windowFilter(window)) continue
                val root = window.root ?: continue
                find(root, matches)?.let { return it }
            }
            SystemClock.sleep(100)
        }
        val visible = ArrayList<String>()
        for (window in fixtureWindows()) {
            if (readingSearchPanel && window.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                val editor = window.root?.let { root -> findNode(root) { it.isEditable && it.packageName == app.packageName } }
                visible.add(0, "search editor visible=${editor != null}, focused=${editor?.isFocused}, length=${editor?.text?.length}")
            }
            window.root?.let { summarizeFixture(it, visible) }
        }
        if (diagnoseModes) {
            logModesWindows()
            // Capture while the synthetic editor and keyboard are still active.
            runCatching {
                ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(
                    "screencap -p /data/local/tmp/natiq-modes-failure.png"
                )).use { it.readBytes() }
            }
        }
        throw AssertionError("No visible $label; windows=" + automation.currentFixtureWindows().map { it.type } +
            "; fixture nodes=" + visible.joinToString())
    }

    private fun logModesWindows() {
        val titleAndChoices = listOf(
            R.string.natiq_layout_menu, R.string.natiq_layout_typing, R.string.layout_symbols,
            R.string.natiq_layout_computer, R.string.natiq_layout_programming,
            R.string.natiq_layout_math, R.string.natiq_layout_diacritics, R.string.natiq_decorate_selection,
            R.string.emoji_search_title
        )
        // Log text only when it exactly equals a public, shipped mode label. The
        // window tree can also contain the host editor and never emits its text.
        val labels = buildSet {
            for (language in listOf("en", "ar")) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag(language))
                }
                val localized = app.createConfigurationContext(config)
                titleAndChoices.forEach { add(localized.getString(it)) }
            }
            titleAndChoices.forEach { add(app.getString(it)) }
        }
        val nodes = mutableListOf<String>()
        var visited = 0
        fun collect(node: AccessibilityNodeInfo, windowId: Int) {
            if (++visited > 300 || nodes.size >= 25) return
            val id = node.viewIdResourceName.orEmpty()
            val tag = node.text?.toString()?.takeIf(labels::contains)
            if (tag != null || id.contains("Panel") || id == "android:id/select_dialog_listview" ||
                node.className == "android.widget.ListView") {
                val bounds = Rect().also(node::getBoundsInScreen)
                nodes.add("window=$windowId view=${id.ifEmpty { node.className.toString() }} " +
                    "package=${node.packageName} label=${tag.orEmpty()} visible=${node.isVisibleToUser} " +
                    "clickable=${node.isClickable} children=${node.childCount} bounds=${bounds.toShortString()}")
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let { collect(it, windowId) }
        }
        for (window in automation.currentFixtureWindows()) {
            val bounds = Rect().also(window::getBoundsInScreen)
            android.util.Log.i("NatiqImeFixture",
                "modes window=${window.id} type=${window.type} layer=${window.layer} " +
                    "focused=${window.isFocused} bounds=${bounds.toShortString()}")
            window.root?.let { collect(it, window.id) }
        }
        nodes.forEach { android.util.Log.i("NatiqImeFixture", it) }
    }

    private fun summarizeFixture(node: AccessibilityNodeInfo, visible: MutableList<String>) {
        if (visible.size >= 32) return
        if (node.isVisibleToUser && (node.packageName == app.packageName ||
                node.packageName == instrumentation.context.packageName)) {
            // This host contains synthetic data only; never emit raw content in the fixture log.
            visible.add("${node.viewIdResourceName ?: node.className}:${node.contentDescription?.toString().orEmpty()}")
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { summarizeFixture(it, visible) }
        }
    }

    private fun find(node: AccessibilityNodeInfo, matches: (AccessibilityNodeInfo) -> Boolean): Rect? =
        findNode(node, matches)?.let { Rect().also(it::getBoundsInScreen).takeUnless { rect -> rect.isEmpty } }

    private fun findNode(
        node: AccessibilityNodeInfo, matches: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && matches(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNode(child, matches)?.let { return it }
        }
        return null
    }

    private fun tap(rect: Rect) {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                rect.exactCenterX(), rect.exactCenterY(), 0)
            try {
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }
    @Test fun inlineEditorProtectsHostAndPastesOnlySelection() {
        val dao=prepareClipboard()
        val sample="NATIQ segment اختيار"
        dao.addClip(System.currentTimeMillis(),false,sample)
        val saved=dao.getAll().single { it.text==sample }
        try {
            val host=openHost()
            openClipboard()
            val tile=waitFor("synthetic saved entry") { it.packageName==app.packageName && it.text?.toString()==sample }
            val down=SystemClock.uptimeMillis()
            for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,tile.exactCenterX(),tile.exactCenterY(),0)
                try {
                    event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    assertTrue(automation.injectInputEvent(event,true))
                } finally { event.recycle() }
                if(action==MotionEvent.ACTION_DOWN)SystemClock.sleep(850)
            }
            tap(waitFor("edit command") { it.text?.toString()==app.getString(R.string.natiq_clipboard_edit) })
            waitFor("inline text field") { it.isEditable && it.text?.toString()==sample }
            evidence("inline-editor")
            val node=fixtureWindows().firstNotNullOfOrNull { w ->
                w.root?.let { root->findNode(root) { it.isEditable && it.text?.toString()==sample } }
            }
            assertTrue(checkNotNull(node).performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION,android.os.Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,6)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,13)
            }))
            waitFor("selected substring") { it.isEditable && it.text?.toString()==sample && it.textSelectionStart==6 && it.textSelectionEnd==13 }
            evidence("inline-selection")
            tap(waitFor("insert selected part") { it.text?.toString()==app.getString(android.R.string.paste) && it.packageName==app.packageName })
            waitFor("only selected segment in host") { it.packageName==host && it.contentDescription==EDITOR &&
                it.text?.toString()==PREFIX+"segment"+SUFFIX }
            assertEquals(sample,saved.text)
        } finally { dao.deleteUnpinnedEntry(saved) }
    }

    @Test fun writingSelectsCompletionsAndPredictsAcrossSpace() {
        prepareClipboard()
        val host=openHost()
        val switcher=KeyboardSwitcher.getInstance()
        fun refresh() {
            if(android.os.Build.VERSION.SDK_INT>=34) automation.clearCache()
            else automation.setServiceInfo(automation.serviceInfo)
        }
        // Space and Arabic keys can have localized spoken names. Hit the live key rectangle,
        // as in the long-press test, and keep all host and candidate assertions.
        fun type(point:Char) {
            val deadline=SystemClock.uptimeMillis()+8000
            var rect:Rect?=null
            while(rect==null && SystemClock.uptimeMillis()<deadline) {
                instrumentation.runOnMainSync {
                    val view=switcher.mainKeyboardView ?: return@runOnMainSync
                    val key=switcher.keyboard?.getKey(point.code) ?: return@runOnMainSync
                    if(!view.isShown || view.isLayoutRequested)return@runOnMainSync
                    val xy=IntArray(2)
                    view.getLocationOnScreen(xy)
                    val x=xy[0]+view.paddingLeft+key.x
                    val y=xy[1]+view.paddingTop+key.y
                    rect=Rect(x,y,x+key.width,y+key.height)
                }
                if(rect==null)SystemClock.sleep(100)
            }
            tap(checkNotNull(rect) { "Missing physical key $point" })
            SystemClock.sleep(150)
            refresh()
        }
        fun expect(value:String) {
            SystemClock.sleep(250)
            refresh()
            waitFor("exact host text after candidate selection: "+value) {
                it.packageName==host && it.contentDescription==EDITOR && it.text?.toString()==PREFIX+value+SUFFIX
            }
        }
        fun candidate(value:String):Rect {
            automation.waitForIdle(350,6000)
            refresh()
            return waitFor("visible candidate "+value,windowFilter={
            it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD
        }) { it.packageName==app.packageName && it.text?.toString()==value && it.isVisibleToUser }
        }
        "mornin".forEach { type(it) }
        expect("mornin")
        candidate("morning")
        evidence("completion-en")
        tap(candidate("morning"))
        expect("morning")
        type(' ')
        "thank".forEach { type(it) }
        type(' ')
        expect("morning thank ")
        candidate("you")
        evidence("prediction-en")
        tap(candidate("you"))
        expect("morning thank you")
        type(' ')
        val prefs=app.prefs()
        val original=prefs.all
        val old=RichInputMethodManager.getInstance().currentSubtype.rawSubtype
        try {
            instrumentation.runOnMainSync {
                val ar=SubtypeSettings.getAllAvailableSubtypes().single {
                    it.locale().toLanguageTag()=="ar" && it.mainLayoutNameOrQwerty()=="arabic"
                }
                SubtypeSettings.addEnabledSubtype(prefs,ar)
                switcher.switchToSubtype(ar)
                KeyboardLayoutSet.onSystemLocaleChanged()
                switcher.reloadKeyboard()
            }
            assertEquals("ar",RichInputMethodManager.getInstance().currentSubtypeLocale.language)
            "صبا".forEach { type(it) }
            expect("morning thank you صبا")
            instrumentation.runOnMainSync {
                val row = switcher.mainKeyboardView?.rootView?.findViewById<android.widget.LinearLayout>(R.id.suggestions_strip)
                if (row != null) {
                    val visible = (0 until row.childCount).filter { row.getChildAt(it).getGlobalVisibleRect(Rect()) }
                    android.util.Log.i("NatiqImeFixture", "Arabic prefix count=${row.childCount} visible=$visible")
                }
            }
            evidence("arabic-prefix")
            candidate("صباح")
            evidence("completion-ar")
            tap(candidate("صباح"))
            expect("morning thank you صباح")
            type(' ')
            candidate("الخير")
            evidence("prediction-ar")
            tap(candidate("الخير"))
            expect("morning thank you صباح الخير")
            if (android.os.Build.VERSION.SDK_INT == 31) {
                type(' ')
                "مساء".forEach { type(it) }
                type(' ')
                candidate("الخير")
                evidence("evening")
                "كيف".forEach { type(it) }
                type(' ')
                candidate("حالك")
                evidence("how")
            }
        } finally {
            instrumentation.runOnMainSync {
                switcher.switchToSubtype(old)
                val edit=prefs.edit()
                for(k in listOf(Settings.PREF_ENABLED_SUBTYPES,Settings.PREF_SELECTED_SUBTYPE)) edit.putString(k,original[k] as? String)
                check(edit.commit())
                SubtypeSettings.reloadEnabledSubtypes(app)
                KeyboardLayoutSet.onSystemLocaleChanged()
                switcher.reloadKeyboard()
            }
        }
    }
}

// Oreo retains stale child nodes after replacing a keyboard or Compose panel.
// UiAutomation.setServiceInfo on API 26 clears AccessibilityInteractionClient's
// cache. Reapply identical flags so every assertion reads the live window.
internal fun android.app.UiAutomation.currentFixtureWindows(): List<AccessibilityWindowInfo> {
    if (android.os.Build.VERSION.SDK_INT == 26) setServiceInfo(serviceInfo)
    return windows
}

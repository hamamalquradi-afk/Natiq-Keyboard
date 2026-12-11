// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.assertTrue
import org.junit.Test

private const val EDITOR = "NATIQ disposable test editor"
private const val PREFIX = "Keep this prefix "
private const val CLIP = "NATIQ clipboard sample — مرحبًا"
private const val SUFFIX = " keep this suffix"

class NatiqClipboardTestEditor : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editor = EditText(this).apply {
            contentDescription = EDITOR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(PREFIX + SUFFIX)
            setSelection(PREFIX.length)
        }
        setContentView(editor)
        editor.requestFocus()
    }
}

class NatiqClipboardImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation

    @Test fun clipboardTileInsertsIntoAnotherPackageAndReturnsToAlphabet() {
        val prefs = app.prefs()
        // Only the disposable emulator is altered; seed a saved row without relying on system clipboard capture.
        assertTrue(prefs.edit().putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            .putBoolean(Settings.PREF_ABC_AFTER_CLIP, true).commit())
        addPinnedKey(prefs, ToolbarKey.CLIPBOARD)
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        dao.addClip(System.currentTimeMillis(), false, CLIP)
        val seeded = dao.getAll().single { it.text == CLIP }
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo = service

        val host = instrumentation.context
        check(host.packageName != app.packageName)
        try {
            val target = host.packageName + "/" + NatiqClipboardTestEditor::class.java.name
            val command = automation.executeShellCommand("am start -W -n $target")
            val launch = ParcelFileDescriptor.AutoCloseInputStream(command).bufferedReader().use { it.readText() }
            assertTrue("Fixture launch failed: $launch", launch.lineSequence().any { it.trim() == "Status: ok" })
            waitFor("host editor") { it.packageName == host.packageName && it.contentDescription == EDITOR }
            val clipboardLabel = app.getString(R.string.clipboard)
            tap(waitFor("keyboard clipboard toolbar button") {
                it.packageName == app.packageName && it.contentDescription == clipboardLabel
            })
            tap(waitFor("saved clipboard tile") { it.packageName == app.packageName && it.text?.toString() == CLIP })
            waitFor("exact inserted text in the separate app") {
                it.packageName == host.packageName && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + CLIP + SUFFIX
            }
            // The history panel uses a separate bottom_row_keyboard view.
            waitFor("main keyboard view after paste") {
                it.packageName == app.packageName && it.viewIdResourceName?.endsWith(":id/keyboard_view") == true
            }
        } finally {
            dao.deleteUnpinnedEntry(seeded)
        }
    }

    private fun waitFor(label: String, matches: (AccessibilityNodeInfo) -> Boolean): Rect {
        val end = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < end) {
            for (window in automation.windows) {
                val root = window.root ?: continue
                find(root, matches)?.let { return it }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("No visible $label")
    }

    private fun find(node: AccessibilityNodeInfo, matches: (AccessibilityNodeInfo) -> Boolean): Rect? {
        if (node.isVisibleToUser && matches(node)) {
            return Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            find(child, matches)?.let { return it }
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
}

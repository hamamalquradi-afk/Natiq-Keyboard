// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.settings.SettingsActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises the production settings UI with disposable bilingual fixtures. */
class NatiqClipboardSettingsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation

    @Test fun settingsSearchShowsOnlyMatchingArabicAndEnglishClipboardRows() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val arabic = "مشروع الحَافِـظَة اختبار"
        val english = "Clipboard verification orchard"
        val now = System.currentTimeMillis()
        dao.addClip(now, false, arabic)
        dao.addClip(now + 1, false, english)
        val seeded = dao.getAll().filter { it.text == arabic || it.text == english }
        assertTrue(seeded.size == 2)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        val settings = instrumentation.startActivitySync(
            Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        try {
            val manage = app.getString(R.string.natiq_clipboard_manage)
            // Both APIs exposed the Compose global search text action without
            // consistently applying the input. Navigate the real Preferences list
            // with gestures instead, keeping the native clipboard query assertions.
            awaitNode("settings home") { label(it, app.getString(R.string.ime_settings)) }
            val preferences = app.getString(R.string.settings_screen_preferences)
            tap(awaitNode("Preferences menu") { label(it, preferences) })
            awaitNode("Preferences input category") {
                label(it, app.getString(R.string.settings_category_input))
            }
            tap(scrollToPreference(manage))
            val searchId = app.resources.getResourceName(R.id.natiq_clipboard_search_field)
            fun isClipboardSearch(node: AccessibilityNodeInfo): Boolean =
                canSetText(node) && (node.viewIdResourceName == searchId ||
                    node.hintText?.toString() == app.getString(R.string.natiq_clipboard_search))
            fun setQuery(query: String) {
                val field = awaitNode("clipboard search edit field") { isClipboardSearch(it) }
                enterText(field, query)
                awaitNode("search field reflects entered query") {
                    isClipboardSearch(it) && it.text?.toString() == query
                }
            }
            awaitSettled("both synthetic rows before searching") { visible ->
                visible.any { label(it, arabic) } && visible.any { label(it, english) }
            }
            setQuery("الحافظة")
            awaitSettled("Arabic match only after filtering") { visible ->
                visible.any { label(it, arabic) } && visible.none { label(it, english) }
            }
            setQuery("OrChArD")
            awaitSettled("English match only after filtering") { visible ->
                visible.any { label(it, english) } && visible.none { label(it, arabic) }
            }
            setQuery("unmatched-clipboard-fixture")
            val noResults = app.getString(R.string.natiq_clipboard_no_results)
            awaitSettled("confirmed empty result without stale rows") { visible ->
                visible.any { label(it, noResults) } && visible.none { label(it, arabic) || label(it, english) }
            }
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            seeded.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    private fun label(node: AccessibilityNodeInfo, text: String): Boolean =
        node.text?.toString()?.split('\n', ',')?.any { it.trim() == text } == true ||
            node.contentDescription?.toString() == text

    private fun enterText(field: AccessibilityNodeInfo, value: String) {
        val input = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("Android did not accept text entry in the app's settings field",
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
    }

    private fun canSetText(node: AccessibilityNodeInfo): Boolean =
        AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT in node.actionList

    private fun scrollToPreference(title: String): AccessibilityNodeInfo {
        repeat(8) {
            nodes().firstOrNull { label(it, title) }?.let { return it }
            val root = checkNotNull(automation.rootInActiveWindow)
            assertTrue("Swipe only the foreground NATIQ Preferences window", root.packageName == app.packageName)
            val bounds = Rect().also(root::getBoundsInScreen)
            assertFalse("Preferences window has empty bounds", bounds.isEmpty)
            val x = bounds.exactCenterX()
            val from = bounds.top + bounds.height() * 0.81f
            val to = bounds.top + bounds.height() * 0.32f
            val started = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, x, from, started)
            for (step in 1..16) {
                SystemClock.sleep(21)
                touch(MotionEvent.ACTION_MOVE, x, from + (to - from) * step / 16, started)
            }
            SystemClock.sleep(55) // Release without a fling skipping over the target row.
            touch(MotionEvent.ACTION_UP, x, to, started)
            SystemClock.sleep(350)
        }
        return awaitNode("manage clipboard row after scrolling Preferences") { label(it, title) }
    }

    private fun tap(node: AccessibilityNodeInfo) {
        assertTrue("Only tap controls from NATIQ settings", node.packageName == app.packageName)
        val bounds = Rect().also(node::getBoundsInScreen)
        assertFalse("Settings control has empty bounds", bounds.isEmpty)
        val started = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, bounds.exactCenterX(), bounds.exactCenterY(), started)
        touch(MotionEvent.ACTION_UP, bounds.exactCenterX(), bounds.exactCenterY(), started)
    }

    private fun touch(action: Int, x: Float, y: Float, started: Long) {
        val event = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, x, y, 0)
            .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertTrue("Settings touch must be delivered", automation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }

    private fun awaitNode(reason: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < deadline) {
            nodes().firstOrNull(predicate)?.let { return it }
            SystemClock.sleep(100)
        }
        val visible = nodes()
        // Diagnostics contain only control classes/counts, not query or history text.
        throw AssertionError("Timed out: $reason; appNodes=${visible.size}; " +
            "editableActions=${visible.count(::canSetText)}; clickable=${visible.count { it.isClickable }}")
    }

    private fun awaitSettled(reason: String, predicate: (List<AccessibilityNodeInfo>) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 12_000
        var consecutive = 0
        while (SystemClock.uptimeMillis() < deadline) {
            // A native field can reflect text before Compose draws the filtered
            // rows; check both positive and negative evidence from one snapshot.
            consecutive = if (predicate(nodes())) consecutive + 1 else 0
            if (consecutive == 3) return
            SystemClock.sleep(120)
        }
        throw AssertionError("Timed out: $reason")
    }

    private fun nodes(): List<AccessibilityNodeInfo> = buildList {
        fun visit(node: AccessibilityNodeInfo) {
            if (node.packageName != app.packageName) return
            if (node.isVisibleToUser) add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        automation.windows.filter { window ->
            window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
        }.forEach { it.root?.let(::visit) }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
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
        val arabic = "مشروع الحافظة اختبار"
        val english = "Clipboard verification orchard"
        val now = System.currentTimeMillis()
        dao.addClip(now, false, arabic)
        dao.addClip(now + 1, false, english)
        val seeded = dao.getAll().filter { it.text == arabic || it.text == english }
        assertTrue(seeded.size == 2)
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val settings = instrumentation.startActivitySync(
            Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        try {
            click(awaitNode("preferences menu") { label(it, app.getString(R.string.settings_screen_preferences)) })
            val manage = app.getString(R.string.natiq_clipboard_manage)
            var target: AccessibilityNodeInfo? = null
            for (step in 0 until 18) {
                target = nodes().firstOrNull { label(it, manage) }
                if (target != null) break
                val scroll = nodes().firstOrNull { node ->
                    node.isScrollable && node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }
                }
                if (scroll != null) scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                SystemClock.sleep(220)
            }
            click(checkNotNull(target) { "Manage clipboard preference not visible after scrolling" })
            val search = app.getString(R.string.natiq_clipboard_search)
            fun setQuery(query: String) {
                val field = awaitNode("clipboard search edit field") { it.isEditable && it.contentDescription == search }
                val input = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
                }
                assertTrue("Android did not accept editing clipboard search", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
                awaitNode("search field reflects entered query") {
                    it.isEditable && it.contentDescription == search && it.text?.toString() == query
                }
            }
            setQuery("الحافظة")
            awaitNode("Arabic matching row visible") { label(it, arabic) }
            assertFalse("English nonmatching row remains visible", nodes().any { label(it, english) })
            setQuery("OrChArD")
            awaitNode("English matching row visible") { label(it, english) }
            assertFalse("Stale Arabic match remains visible", nodes().any { label(it, arabic) })
            setQuery("unmatched-clipboard-fixture")
            awaitNode("no-results message visible") { label(it, app.getString(R.string.natiq_clipboard_no_results)) }
            assertFalse("An old match remains after an empty result", nodes().any { label(it, arabic) || label(it, english) })
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            seeded.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    private fun label(node: AccessibilityNodeInfo, text: String): Boolean =
        node.text?.toString()?.lines()?.any { it == text } == true || node.contentDescription?.toString() == text

    private fun click(node: AccessibilityNodeInfo) {
        var candidate: AccessibilityNodeInfo? = node
        while (candidate?.packageName == app.packageName) {
            val current = checkNotNull(candidate)
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            candidate = current.parent
        }
        throw AssertionError("Could not activate clipboard settings control")
    }

    private fun awaitNode(reason: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < deadline) {
            nodes().firstOrNull(predicate)?.let { return it }
            SystemClock.sleep(100)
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

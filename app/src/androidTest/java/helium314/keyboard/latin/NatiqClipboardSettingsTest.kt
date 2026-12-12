// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowInsets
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
            // Use the shipped Settings search rather than assuming a fixed
            // scroll height or which Compose node owns the scroll action.
            click(awaitNode("preferences search button") { label(it, app.getString(R.string.label_search_key)) })
            enterText(awaitNode("preferences search field") { it.isEditable }, manage)
            val preference = awaitNode("manage clipboard search result") { label(it, manage) }
            instrumentation.runOnMainSync { settings.window.insetsController?.hide(WindowInsets.Type.ime()) }
            click(preference)
            val search = app.getString(R.string.natiq_clipboard_search)
            fun setQuery(query: String) {
                val field = awaitNode("clipboard search edit field") { it.isEditable && it.contentDescription == search }
                enterText(field, query)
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
        node.text?.toString()?.split('\n', ',')?.any { it.trim() == text } == true ||
            node.contentDescription?.toString() == text

    private fun enterText(field: AccessibilityNodeInfo, value: String) {
        val input = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("Android did not accept text entry in the app's settings field",
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
    }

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
        val visible = nodes()
        // Diagnostics contain only control classes/counts, not query or history text.
        throw AssertionError("Timed out: $reason; appNodes=${visible.size}; " +
            "editors=${visible.count { it.isEditable }}; clickable=${visible.count { it.isClickable }}")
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

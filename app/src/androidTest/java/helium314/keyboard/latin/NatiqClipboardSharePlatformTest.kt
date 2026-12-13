// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.settings.screens.ClipboardShareResult
import helium314.keyboard.settings.screens.openNatiqClipboardShare
import org.junit.Assert.assertEquals
import org.junit.Test

class NatiqClipboardSharePlatformTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation
    private val fixturePackage = instrumentation.context.packageName

    @Test fun systemSharesheetDeliversOnlyTheSelectedSyntheticClipboardText() {
        val selected = NatiqClipboardTestShareReceiver.PREFIX + " نَاطِق\nline 2 👋"
        val another = "NATIQ-SHARE-UNSELECTED-SYNTHETIC"
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        dao.addClip(501, false, selected)
        dao.addClip(502, false, another)
        val row = dao.textHistorySnapshot().single { it.text == selected }
        val unrelated = dao.textHistorySnapshot().single { it.text == another }
        val bytes = selected.toByteArray(Charsets.UTF_8)
        val receipt = NatiqClipboardTestShareReceiver.RECEIPT + bytes.size + ":" +
            NatiqClipboardTestShareReceiver.digest(bytes)
        var launched = false
        try {
            assertEquals(ClipboardShareResult.LOCKED, openNatiqClipboardShare(dao, row, { true }) {
                throw AssertionError("Locked clipboard must not launch Android's chooser")
            })
            assertEquals(ClipboardShareResult.OPENED, openNatiqClipboardShare(dao, row, { false }) {
                assertEquals(Intent.ACTION_CHOOSER, it.action)
                @Suppress("DEPRECATION")
                val outgoing = checkNotNull(it.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                assertEquals(Intent.ACTION_SEND, outgoing.action)
                assertEquals("text/plain", outgoing.type)
                assertEquals(null, outgoing.component)
                assertEquals(null, outgoing.`package`)
                assertEquals(selected, outgoing.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
                // Contain the real chooser dispatch in the disposable package. No change to
                // production sharing, and no possibility of selecting an installed real app.
                it.putExtra(Intent.EXTRA_INTENT, Intent(outgoing).setPackage(fixturePackage))
                app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                launched = true
            })
            // Android 12 may replace the chooser grid after publishing the first label.
            // Resolve the same target again after the window stops emitting layout events.
            fun targetInChooser() = await("actionable fixture target in Android Sharesheet", ::shareTarget) { node ->
                node.packageName?.toString() in SYSTEM_CHOOSERS &&
                    (node.text?.toString() == NatiqClipboardTestShareReceiver.LABEL ||
                        node.contentDescription?.toString() == NatiqClipboardTestShareReceiver.LABEL)
            }
            targetInChooser()
            automation.waitForIdle(350, 10_000)
            val target = targetInChooser()
            // Activate the system's target control, not the coordinates of its potentially moving label.
            // The chooser still dispatches the real intent to the dedicated disposable receiver.
            check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                "Android Sharesheet rejected activation of the fixture target"
            }
            await("exact selected-text digest in the fixture app") { node ->
                node.packageName?.toString() == fixturePackage && node.text?.toString() == receipt
            }
        } finally {
            if (launched) {
                val foreground = automation.rootInActiveWindow?.packageName?.toString()
                if (foreground == fixturePackage || foreground in SYSTEM_CHOOSERS) {
                    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                        automation.injectInputEvent(KeyEvent(action, KeyEvent.KEYCODE_BACK), true)
                }
            }
            dao.deleteUnpinnedEntry(row.entry)
            dao.deleteUnpinnedEntry(unrelated.entry)
        }
    }

    private fun await(
        reason: String,
        actionableNode: (AccessibilityNodeInfo) -> AccessibilityNodeInfo? = { it },
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo {
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && predicate(node)) actionableNode(node)?.let { return it }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { find(it) }?.let { return it }
            }
            return null
        }
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            automation.rootInActiveWindow?.let(::find)?.let { return it }
            SystemClock.sleep(120)
        }
        val root = automation.rootInActiveWindow
        throw AssertionError("Timed out: $reason; foreground=${root?.packageName}/${root?.className}")
    }

    private fun shareTarget(label: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        // Resolve only the exact, already-matched fixture label or its immediate target wrappers.
        // Do not click a list/tab or leave the system chooser window.
        var node: AccessibilityNodeInfo? = label
        repeat(4) {
            val current = node ?: return null
            if (current.windowId != label.windowId || current.packageName?.toString() !in SYSTEM_CHOOSERS)
                return null
            if (current.isScrollable || current.collectionInfo != null) return null
            if (current.isVisibleToUser && current.isEnabled && current.isClickable &&
                current.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
                return current
            node = current.parent
        }
        return null
    }

    companion object {
        private val SYSTEM_CHOOSERS = setOf("android", "com.android.intentresolver", "com.google.android.intentresolver")
    }
}

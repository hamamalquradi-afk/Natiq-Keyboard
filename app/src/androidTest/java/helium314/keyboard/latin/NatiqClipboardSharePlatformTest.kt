// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.settings.screens.ClipboardShareResult
import helium314.keyboard.settings.screens.openNatiqClipboardShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
                app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                launched = true
            })
            val chooser = await("visible fixture target in Android Sharesheet") { node ->
                node.packageName?.toString() in SYSTEM_CHOOSERS &&
                    (node.text?.toString() == NatiqClipboardTestShareReceiver.LABEL ||
                        node.contentDescription?.toString() == NatiqClipboardTestShareReceiver.LABEL)
            }
            // Pick only the dedicated disposable target; no real app or recipient is used.
            tap(chooser)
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

    private fun await(reason: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && predicate(node)) return node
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
        throw AssertionError("Timed out: $reason")
    }

    private fun tap(node: AccessibilityNodeInfo) {
        val bounds = Rect().also(node::getBoundsInScreen)
        assertTrue("Sharesheet target must be visible", !bounds.isEmpty)
        val started = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action,
                bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                assertTrue("Sharesheet touch was not delivered", automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }

    companion object {
        private val SYSTEM_CHOOSERS = setOf("android", "com.android.intentresolver", "com.google.android.intentresolver")
    }
}

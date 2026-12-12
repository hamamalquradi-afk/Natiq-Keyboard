// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs last on disposable emulators provisioned with a synthetic screen-lock PIN. */
class NatiqClipboardCredentialTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation

    @Test fun systemCredentialCancelsRejectsAndUnlocksClipboard() {
        val keyguard = checkNotNull(app.getSystemService(KeyguardManager::class.java))
        assertTrue("Disposable device credential was not provisioned", keyguard.isDeviceSecure)
        assertFalse("Device must start unlocked", keyguard.isKeyguardLocked)
        assertFalse("Fresh vault must start with clipboard locking disabled", NatiqClipboardLock.enabled(app))
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }

        instrumentation.runOnMainSync { NatiqClipboardLock.requestToggle(app) }
        await("system credential dialog for enabling clipboard lock") { field() != null }
        submit(FIXTURE_PIN)
        await("successful enable leaves saved history locked") {
            field() == null && NatiqClipboardLock.enabled(app) && NatiqClipboardLock.isLocked(app)
        }

        instrumentation.runOnMainSync { NatiqClipboardLock.requestUnlock(app) }
        await("system credential dialog for cancellation") { field() != null }
        shell("input keyevent KEYCODE_BACK")
        if (field() != null) shell("input keyevent KEYCODE_BACK")
        await("system credential dialog closes on cancel") { field() == null }
        assertTrue("Cancelling must leave clipboard locked", NatiqClipboardLock.isLocked(app))

        instrumentation.runOnMainSync { NatiqClipboardLock.requestUnlock(app) }
        await("system credential dialog for wrong PIN") { field() != null }
        val initialError = settingsNode("errorText")?.text?.toString().orEmpty()
        submit(WRONG_FIXTURE_PIN)
        await("Android rejects one intentionally wrong synthetic PIN") {
            val error = settingsNode("errorText")?.text?.toString().orEmpty()
            field() != null && error.isNotBlank() && error != initialError
        }
        assertTrue("A rejected credential must leave clipboard locked", NatiqClipboardLock.isLocked(app))

        submit(FIXTURE_PIN)
        await("correct credential opens a temporary clipboard access window") {
            field() == null && NatiqClipboardLock.enabled(app) && !NatiqClipboardLock.isLocked(app)
        }
    }

    private fun field(): AccessibilityNodeInfo? = settingsNode("password_entry")?.takeIf {
        it.isPassword && it.isEditable && it.isVisibleToUser
    }

    private fun settingsNode(id: String): AccessibilityNodeInfo? =
        automation.rootInActiveWindow?.takeIf { it.packageName == SETTINGS }
            ?.findAccessibilityNodeInfosByViewId("$SETTINGS:id/$id")
            ?.firstOrNull { it.isVisibleToUser }

    private fun submit(syntheticPin: String) {
        val entry = checkNotNull(field())
        if (!entry.isFocused) {
            assertTrue(entry.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("PIN entry receives focus") { field()?.isFocused == true }
        }
        shell("input text $syntheticPin")
        val next = settingsNode("next_button")
        if (next == null || !next.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            shell("input keyevent KEYCODE_ENTER")
        }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun await(label: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < end) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Timed out: $label")
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
        // Synthetic CI fixtures, never a user's credential.
        const val FIXTURE_PIN = "735190"
        const val WRONG_FIXTURE_PIN = "735191"
    }
}

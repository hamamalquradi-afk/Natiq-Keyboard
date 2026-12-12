// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.settings.SettingsActivity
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
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }

        // Match the settings button's normal foreground Activity context. Starting
        // from an application context in a background test process is not equivalent.
        val settings = instrumentation.startActivitySync(
            Intent(app, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        fun awaitSettings() {
            await("NATIQ settings return to foreground") {
                automation.rootInActiveWindow?.packageName == app.packageName &&
                    automation.windows.any { window ->
                        window.isFocused && window.root?.packageName == app.packageName
                    }
            }
        }
        try {
            awaitSettings()
            instrumentation.runOnMainSync { NatiqClipboardLock.requestToggle(settings) }
            await("system credential dialog for enabling clipboard lock") { field() != null }
            submit(FIXTURE_PIN)
            await("successful enable leaves saved history locked") {
                field() == null && NatiqClipboardLock.enabled(app) && NatiqClipboardLock.isLocked(app)
            }

            awaitSettings()
            instrumentation.runOnMainSync { NatiqClipboardLock.requestUnlock(settings) }
            await("system credential dialog for cancellation") { field() != null }
            val cancel = credentialNode(SETTINGS, "cancel_button")
            if (cancel == null || !cancel.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                shell("input keyevent KEYCODE_BACK")
                SystemClock.sleep(350) // The first Back may dismiss only the soft keyboard.
                if (field() != null) shell("input keyevent KEYCODE_BACK")
            }
            awaitSettings()
            assertTrue("Cancelling must leave clipboard locked", NatiqClipboardLock.isLocked(app))

            instrumentation.runOnMainSync { NatiqClipboardLock.requestUnlock(settings) }
            await("system credential dialog for wrong PIN") { field() != null }
            val initialError = errorText()
            submit(WRONG_FIXTURE_PIN)
            await("Android rejects one intentionally wrong synthetic PIN") {
                val error = errorText()
                field() != null && error.isNotBlank() && error != initialError
            }
            assertTrue("A rejected credential must leave clipboard locked", NatiqClipboardLock.isLocked(app))

            submit(FIXTURE_PIN)
            await("correct credential opens a temporary clipboard access window") {
                field() == null && NatiqClipboardLock.enabled(app) && !NatiqClipboardLock.isLocked(app)
            }
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
        }
    }

    private fun field(): AccessibilityNodeInfo? =
        (credentialNode(SYSTEM_UI, "lockPassword") ?: credentialNode(SETTINGS, "password_entry"))
            ?.takeIf { it.isPassword && it.isEditable }

    private fun errorText(): String =
        (credentialNode(SYSTEM_UI, "error") ?: credentialNode(SETTINGS, "errorText"))
            ?.text?.toString().orEmpty()

    // Settings owns the credential Intent, but it can present a SystemUI biometric
    // credential sheet. The soft keyboard may itself be the active window.
    private fun credentialNode(owner: String, id: String): AccessibilityNodeInfo? =
        sequenceOf(automation.rootInActiveWindow)
            .plus(automation.windows.asSequence().map { it.root })
            .filterNotNull()
            .filter { it.packageName == owner }
            .mapNotNull { root ->
                root.findAccessibilityNodeInfosByViewId("$owner:id/$id")
                    .firstOrNull { it.isVisibleToUser }
            }.firstOrNull()

    private fun submit(syntheticPin: String) {
        val entry = checkNotNull(field())
        if (!entry.isFocused) {
            assertTrue(entry.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            await("PIN entry receives focus") { field()?.isFocused == true }
        }
        shell("input text $syntheticPin")
        val next = credentialNode(SETTINGS, "next_button")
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
        val foreground = automation.rootInActiveWindow?.let { "${it.packageName}/${it.className}" }
        val windowTypes = automation.windows.map { it.type }
        throw AssertionError("Timed out: $label; foreground=$foreground; windowTypes=$windowTypes")
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
        const val SYSTEM_UI = "com.android.systemui"
        // Synthetic CI fixtures, never a user's credential.
        const val FIXTURE_PIN = "735190"
        const val WRONG_FIXTURE_PIN = "735191"
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A transient UI gate; at-rest protection is a separate requirement. */
object NatiqClipboardLock {
    private const val PREF = "natiq_clipboard_device_lock"
    internal const val ACTION_UNLOCK = 1
    internal const val ACTION_ENABLE = 2
    internal const val ACTION_DISABLE = 3
    private const val ACTION = "natiq_clipboard_action"
    private const val WINDOW_MS = 60_000L
    @Volatile private var grantedUntil: Long? = null
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val clock = MutableStateFlow(0)
    val changes = clock.asStateFlow()
    private val expiry = Runnable { relock() }
    private var listening = false

    @JvmStatic fun enabled(context: Context): Boolean =
        BuildConfig.BUILD_TYPE == "preview" && context.prefs().getBoolean(PREF, false)

    @JvmStatic fun isLocked(context: Context): Boolean {
        if (!enabled(context)) return false
        val interactive = ContextCompat.getSystemService(context, PowerManager::class.java)?.isInteractive == true
        val keyguard = ContextCompat.getSystemService(context, KeyguardManager::class.java)
        return shouldLock(true, grantedUntil, SystemClock.elapsedRealtime(), interactive,
            keyguard != null && hasCredentials(keyguard) && !keyguard.isKeyguardLocked)
    }

    @JvmStatic fun requestUnlock(context: Context) = request(context, ACTION_UNLOCK)

    internal fun requestToggle(context: Context) =
        request(context, if (enabled(context)) ACTION_DISABLE else ACTION_ENABLE)

    private fun request(context: Context, action: Int) {
        try {
            context.startActivity(Intent(context, NatiqClipboardUnlockActivity::class.java)
                .putExtra(ACTION, action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            Toast.makeText(context, R.string.natiq_clipboard_lock_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    internal fun action(intent: Intent): Int = intent.getIntExtra(ACTION, 0)

    internal fun hasCredentials(manager: KeyguardManager): Boolean =
        Build.VERSION.SDK_INT >= 23 && manager.isDeviceSecure

    internal fun authenticated(context: Context, action: Int) {
        val manager = ContextCompat.getSystemService(context, KeyguardManager::class.java) ?: return
        val canChange = hasCredentials(manager) && !manager.isKeyguardLocked &&
            ContextCompat.getSystemService(context, PowerManager::class.java)?.isInteractive == true
        if (!canChange) return
        when (action) {
            ACTION_ENABLE, ACTION_DISABLE -> {
                context.prefs().edit().putBoolean(PREF, action == ACTION_ENABLE).apply()
                relock()
            }
            ACTION_UNLOCK -> if (enabled(context)) {
                if (!listenForScreenOff(context.applicationContext)) return
                grantedUntil = SystemClock.elapsedRealtime() + WINDOW_MS
                handler.removeCallbacks(expiry)
                handler.postDelayed(expiry, WINDOW_MS)
                clock.value++
            }
        }
    }

    private fun listenForScreenOff(context: Context): Boolean {
        if (listening) return true
        return try {
            ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_SCREEN_OFF) relock()
                }
            }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun relock() {
        grantedUntil = null
        handler.removeCallbacks(expiry)
        clock.value++
    }
}

internal fun shouldLock(
    enabled: Boolean, grantedUntil: Long?, elapsed: Long, interactive: Boolean, deviceUnlocked: Boolean,
): Boolean = enabled && (!interactive || !deviceUnlocked || grantedUntil == null || elapsed >= grantedUntil)

/** Receives only a system activity result; external apps cannot launch this component. */
class NatiqClipboardUnlockActivity : Activity() {
    private var initiated = false

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        val action = NatiqClipboardLock.action(intent)
        if (BuildConfig.BUILD_TYPE != "preview" || action !in 1..3 ||
            (action == NatiqClipboardLock.ACTION_UNLOCK && !NatiqClipboardLock.enabled(this))) {
            finish()
            return
        }
        initiated = savedInstanceState?.getBoolean("initiated") == true
        if (initiated) return
        val keyguard = ContextCompat.getSystemService(this, KeyguardManager::class.java)
        val confirm = if (keyguard != null && NatiqClipboardLock.hasCredentials(keyguard))
            keyguard.createConfirmDeviceCredentialIntent(getString(R.string.natiq_clipboard_lock_option),
                getString(R.string.natiq_clipboard_lock_prompt)) else null
        if (confirm == null) {
            unavailable()
            return
        }
        try {
            initiated = true
            startActivityForResult(confirm, REQUEST)
        } catch (_: RuntimeException) {
            unavailable()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("initiated", initiated)
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST || !initiated) return
        initiated = false
        if (resultCode == RESULT_OK) NatiqClipboardLock.authenticated(this, NatiqClipboardLock.action(intent))
        finish()
    }

    private fun unavailable() {
        Toast.makeText(this, R.string.natiq_clipboard_lock_unavailable, Toast.LENGTH_LONG).show()
        finish()
    }

    private companion object { const val REQUEST = 512 }
}

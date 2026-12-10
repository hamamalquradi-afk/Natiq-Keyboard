// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.inputmethod.InputConnection
import androidx.core.content.ContextCompat
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.utils.prefs
import java.util.Locale

/** Owns only the provisional region in the current editor; no speech data is persisted. */
internal class NatiqVoice @JvmOverloads constructor(
    private val ime: LatinIME,
    private val feedback: (started: Boolean, haptic: Boolean, sound: Boolean) -> Unit = ime::showNatiqVoiceFeedback,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val text = NatiqVoiceText()
    private var recognizer: SpeechRecognizer? = null
    private var editor: InputConnection? = null
    private var locale = Locale.ENGLISH
    private var start = -1
    private var expected = -1
    private var generation = 0L
    private var receiverRegistered = false
    private var preferLocal = false
    private var retries = 0
    private var segments = 0
    private var editing = false
    private var announcedStart = false
    private val inactivity = Runnable { stop(true, R.string.natiq_voice_stopped) }
    private val expiry = Runnable { stop(true, R.string.natiq_voice_stopped) }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) stop(true)
        }
    }

    val active: Boolean get() = editor != null

    fun start(language: Locale) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (active) {
            val notify = announcedStart
            stop(true, R.string.natiq_voice_stopped)
            if (notify) notifyRecordingFeedback(started = false)
            return
        }
        if (language.language !in setOf("ar", "en") || !ime.natiqVoiceEditorAllowed()) return
        if (ContextCompat.checkSelfPermission(ime, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ime.showNatiqVoiceStatus(false, R.string.natiq_voice_permission)
            ime.openNatiqVoiceSettings()
            return
        }
        preferLocal = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ime)
        if (!preferLocal && !remoteAllowed()) {
            ime.showNatiqVoiceStatus(false, R.string.natiq_voice_permission)
            ime.openNatiqVoiceSettings()
            return
        }
        if (!preferLocal && !SpeechRecognizer.isRecognitionAvailable(ime)) {
            ime.showNatiqVoiceStatus(false, R.string.natiq_voice_unavailable)
            return
        }
        val connection = ime.currentInputConnection ?: return
        val position = ime.prepareNatiqVoiceEditor()
        if (position < 0 || ime.currentInputConnection !== connection) return
        editor = connection
        start = position
        expected = position
        locale = language
        retries = 0
        segments = 0
        text.reset()
        ContextCompat.registerReceiver(ime, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        handler.postDelayed(expiry, 60_000)
        beginSegment(false)
    }

    /**
     * A printable soft key or Backspace pauses capture without losing what is already on screen.
     * Cancel the previous provider before the ordinary IME event modifies the editor, then re-anchor
     * only after typing settles. A field change or explicit stop cancels this continuation.
     */
    fun pauseForManualEdit(event: Event): Boolean {
        if (!active || !isNatiqVoiceManualEdit(event)) return false
        if (!eligible()) { stop(false); return false }
        val id = ++generation
        if (!editing) {
            editing = true
            handler.removeCallbacks(inactivity)
            destroyRecognizer()
            if (text.hasPartial) ime.finishNatiqVoiceComposition()
            text.clearPartial()
            ime.showNatiqVoiceStatus(true, R.string.natiq_voice_reconnecting)
        }
        handler.removeCallbacks(resumeManualEdit)
        resumeManualEditGeneration = id
        handler.postDelayed(resumeManualEdit, 420L)
        return true
    }

    private var resumeManualEditGeneration = -1L
    private val resumeManualEdit = Runnable {
        if (!editing || resumeManualEditGeneration != generation) return@Runnable
        if (!eligible()) { stop(false); return@Runnable }
        val connection = editor ?: return@Runnable
        val position = ime.prepareNatiqVoiceEditor()
        if (position < 0 || !eligible() || ime.currentInputConnection !== connection) {
            stop(false)
            return@Runnable
        }
        val previous = try { connection.getTextBeforeCursor(2, 0) }
        catch (_: RuntimeException) { stop(false); return@Runnable }
        start = position
        expected = position
        text.rebaseAfterManualEdit(previous)
        editing = false
        beginSegment(true)
    }

    private fun notifyRecordingFeedback(started: Boolean) {
        val prefs = ime.prefs()
        val haptic = prefs.getBoolean(FEEDBACK_HAPTIC, false)
        val sound = prefs.getBoolean(FEEDBACK_SOUND, false)
        if (haptic || sound) feedback(started, haptic, sound)
    }

    private fun remoteAllowed() = ime.prefs().getBoolean(REMOTE_CONSENT, false)

    private fun eligible(): Boolean =
        editor != null && ime.currentInputConnection === editor && ime.natiqVoiceEditorAllowed() &&
            ContextCompat.checkSelfPermission(ime, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.getSystemService(ime, KeyguardManager::class.java)?.isKeyguardLocked != true

    private fun touchActivity() {
        handler.removeCallbacks(inactivity)
        handler.postDelayed(inactivity, 12_000)
    }

    private fun beginSegment(restarting: Boolean) {
        if (!eligible()) { stop(true); return }
        if (!preferLocal && !remoteAllowed()) { stop(true, R.string.natiq_voice_unavailable); return }
        if (segments >= 12) { stop(true, R.string.natiq_voice_stopped); return }
        destroyRecognizer()
        val id = ++generation
        touchActivity()
        ime.showNatiqVoiceStatus(true, if (restarting) R.string.natiq_voice_reconnecting else R.string.natiq_voice_preparing)
        try {
            val provider = if (preferLocal && Build.VERSION.SDK_INT >= 31)
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
            else SpeechRecognizer.createSpeechRecognizer(ime)
            recognizer = provider
            provider.setRecognitionListener(Callbacks(id))
            provider.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (preferLocal) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            })
        } catch (_: RuntimeException) {
            stop(true, R.string.natiq_voice_unavailable)
        }
    }

    private fun callbackAllowed(id: Long): Boolean {
        if (id != generation || !active) return false
        if (!eligible()) { stop(true); return false }
        return true
    }

    private inner class Callbacks(private val id: Long) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!callbackAllowed(id)) return
            touchActivity()
            ime.showNatiqVoiceStatus(true, R.string.natiq_voice_speak)
            // Announce readiness once per user-started session, not on each provider reconnect.
            if (!announcedStart) {
                announcedStart = true
                notifyRecordingFeedback(started = true)
            }
        }
        override fun onBeginningOfSpeech() {
            if (callbackAllowed(id)) { touchActivity(); ime.showNatiqVoiceStatus(true, R.string.natiq_voice_listening) }
        }
        override fun onEndOfSpeech() {
            if (callbackAllowed(id)) ime.showNatiqVoiceStatus(true, R.string.natiq_voice_processing)
        }
        override fun onPartialResults(results: Bundle?) {
            if (!callbackAllowed(id)) return
            val value = candidate(results)
            val provisional = text.partial(value) ?: return
            touchActivity()
            expected = start + provisional.length
            if (!ime.setNatiqVoiceProvisional(provisional)) stop(false, R.string.natiq_voice_unavailable)
        }
        override fun onResults(results: Bundle?) {
            if (!callbackAllowed(id)) return
            val value = candidate(results)
            if (value.isEmpty()) {
                onError(SpeechRecognizer.ERROR_NO_MATCH)
                return
            }
            val final = text.final(value)
            expected = start + final.length
            ime.commitNatiqVoiceText(final)
            start = expected
            segments++
            retries = 0
            restart(550)
        }
        override fun onError(error: Int) {
            if (!callbackAllowed(id)) return
            val unavailableLanguage = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (preferLocal && unavailableLanguage && remoteAllowed() && SpeechRecognizer.isRecognitionAvailable(ime)) {
                preferLocal = false
            } else if (error !in retryErrors) {
                stop(true, R.string.natiq_voice_unavailable)
                return
            }
            clearProvisional()
            if (++retries <= 3) restart(450L * retries)
            else stop(true, R.string.natiq_voice_stopped)
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun candidate(bundle: Bundle?): String =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            ?.trim()?.take(2048).orEmpty()

    private fun restart(delay: Long) {
        val id = ++generation
        destroyRecognizer()
        ime.showNatiqVoiceStatus(true, R.string.natiq_voice_reconnecting)
        handler.postDelayed({ if (active && id == generation) beginSegment(true) }, delay)
    }

    /** The first non-matching selection change relinquishes this editor, without changing selection. */
    fun selectionChanged(cursorStart: Int, cursorEnd: Int, spanStart: Int, spanEnd: Int): Boolean {
        if (!active) return false
        if (editing) {
            // Let the regular keyboard process the edit's selection notifications.
            if (!eligible() || cursorStart != cursorEnd) stop(false)
            return false
        }
        val ownedSpan = !text.hasPartial || (spanStart == start && spanEnd == expected)
        if (cursorStart == expected && cursorEnd == expected && ownedSpan) return true
        // Do not overwrite the user's new selection or a different application's editor.
        if (editor === ime.currentInputConnection && text.hasPartial) ime.finishNatiqVoiceComposition()
        stop(false)
        return false
    }

    private fun clearProvisional() {
        if (text.hasPartial && editor != null && editor === ime.currentInputConnection) {
            expected = start
            ime.setNatiqVoiceProvisional("")
            ime.finishNatiqVoiceComposition()
        }
        text.clearPartial()
    }

    fun stop(clearEditor: Boolean, message: Int = 0) {
        if (!active && recognizer == null) return
        ++generation
        handler.removeCallbacksAndMessages(null)
        if (clearEditor) clearProvisional()
        editing = false
        announcedStart = false
        editor = null
        start = -1
        expected = -1
        text.reset()
        destroyRecognizer()
        if (receiverRegistered) {
            ime.unregisterReceiver(screenOff)
            receiverRegistered = false
        }
        ime.showNatiqVoiceStatus(false, message)
    }

    private fun destroyRecognizer() {
        val old = recognizer ?: return
        recognizer = null
        try { old.cancel() } catch (_: RuntimeException) { /* provider disconnected */ }
        try { old.destroy() } catch (_: RuntimeException) { /* provider disconnected */ }
    }

    companion object {
        const val FEEDBACK_HAPTIC = "natiq_voice_feedback_haptic"
        const val FEEDBACK_SOUND = "natiq_voice_feedback_sound"
        const val REMOTE_CONSENT = "natiq_voice_remote_consent"
        const val SETTINGS_EXTRA = "natiq_preview_voice_settings"
        private val retryErrors = setOf(
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        )
    }
}

internal fun isNatiqVoiceManualEdit(event: Event): Boolean =
    event.metaState == 0 && !event.isConsumed &&
        (event.keyCode == KeyCode.DELETE || (!event.isFunctionalKeyEvent &&
            !event.isGesture && !event.isSuggestionStripPress && Character.isValidCodePoint(event.codePoint) &&
            !Character.isISOControl(event.codePoint)))

/** Pure state used by the IME bridge and exercised without a microphone. */
internal class NatiqVoiceText {
    private var provisional = ""
    private var committed = false
    val hasPartial get() = provisional.isNotEmpty()
    fun partial(value: String): String? {
        if (value.isEmpty()) return null
        val replacement = prefix(value)
        if (replacement == provisional) return null
        provisional = replacement
        return replacement
    }
    fun final(value: String): String {
        provisional = ""
        return prefix(value).also { committed = true }
    }
    fun clearPartial() { provisional = "" }
    fun reset() { provisional = ""; committed = false }
    fun rebaseAfterManualEdit(previous: CharSequence?) {
        provisional = ""
        val end = previous?.lastOrNull()
        // Avoid joining manual text to recognition, without doubling typed whitespace or
        // inserting a space after opening punctuation. Further speech segments use the same rule as before.
        committed = end != null && !end.isWhitespace() && end !in "([{«“"
    }
    private fun prefix(value: String) = if (committed) " $value" else value
}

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
    private var mode = 1
    private var silenceMs = 10000L
    private var retries = 0
    private var segmentedSupported = false
    private var probingSegments = false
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
        mode = ime.prefs().getInt("n4_voice_mode",1).coerceIn(0,2)
        silenceMs = silenceTarget(ime.prefs().getInt("n4_silence",10))
        editor = connection
        start = position
        expected = position
        locale = language
        retries = 0
        segmentedSupported = false
        probingSegments = false
        text.reset()
        ContextCompat.registerReceiver(ime, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        handler.postDelayed(expiry, 600_000)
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
            ime.showNatiqVoiceStatus(true, R.string.natiq_voice_paused)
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
        touchActivity()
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
        handler.postDelayed(inactivity, if(mode==2) 120_000L else maxOf(30_000L, silenceMs+8000L))
    }

    private fun beginSegment(restarting: Boolean) {
        if (!eligible()) { stop(true); return }
        if (!preferLocal && !remoteAllowed()) { stop(true, R.string.natiq_voice_unavailable); return }
        val id = ++generation
        if (!restarting) touchActivity()
        ime.showNatiqVoiceStatus(true, if (restarting) R.string.natiq_voice_reconnecting else R.string.natiq_voice_preparing)
        try {
            val provider = if (preferLocal && Build.VERSION.SDK_INT >= 31)
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
            else SpeechRecognizer.createSpeechRecognizer(ime)
            recognizer = provider
            val callbacks = Callbacks(id)
            provider.setRecognitionListener(callbacks)
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (preferLocal) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs*3/4)
            }
            // Do not delay microphone start for an asynchronous capability query. Use its
            // result only for the next request to this provider. Actual segment callbacks
            // are the only evidence that the service honours segmented sessions.
            if (Build.VERSION.SDK_INT >= 33 && segmentedSupported) {
                callbacks.requestedSegments = true
                request.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
            }
            provider.startListening(request)
            if (Build.VERSION.SDK_INT >= 33 && !probingSegments) {
                probingSegments = true
                val segmented = Intent(request).putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                try {
                    provider.checkRecognitionSupport(segmented, ime.mainExecutor,
                        object : android.speech.RecognitionSupportCallback {
                            override fun onSupportResult(support: android.speech.RecognitionSupport) {
                                if (generation == id && active) segmentedSupported = true
                            }
                            override fun onError(error: Int) = Unit
                        })
                } catch (_: RuntimeException) { /* standard recognition remains active */ }
            }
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
        private var lastSegment = ""
        private var lastSegmentAt = 0L
        override fun onReadyForSpeech(params: Bundle?) {
            if (!callbackAllowed(id)) return
            ime.showNatiqVoiceStatus(true, R.string.natiq_voice_speak)
            ime.showNatiqLevel(locale.language,0)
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
            // A real speech hypothesis starts a new silence budget.
            retries=0
            touchActivity()
            expected = start + provisional.length
            if (!ime.setNatiqVoiceProvisional(provisional)) stop(false, R.string.natiq_voice_unavailable)
        }
        var requestedSegments = false
        private var segmented = false

        override fun onSegmentResults(results: Bundle) {
            if (!callbackAllowed(id)) return
            val value = candidate(results)
            if (value.isEmpty()) return
            val now = android.os.SystemClock.elapsedRealtime()
            if (value == lastSegment && !text.hasPartial && now-lastSegmentAt < 300L) return
            lastSegment = value
            lastSegmentAt = now
            segmented = true
            commit(value)
            if (!active) return
            ime.showNatiqVoiceStatus(true, R.string.natiq_voice_listening)
        }

        override fun onEndOfSegmentedSession() {
            if (!callbackAllowed(id)) return
            retainPartial()
            if(mode==0) stop(true,R.string.natiq_voice_stopped) else restart(150)
        }

        override fun onResults(results: Bundle?) {
            if (!callbackAllowed(id)) return
            if (segmented) return onEndOfSegmentedSession()
            if (requestedSegments) segmentedSupported = false
            val value = candidate(results)
            if (value.isEmpty()) return onError(SpeechRecognizer.ERROR_NO_MATCH)
            commit(value)
            if (!active) return
            if(mode==0) stop(true,R.string.natiq_voice_stopped) else restart(150)
        }

        private fun commit(value: String) {
            touchActivity()
            val final = text.final(value)
            expected = start + final.length
            if (!ime.commitNatiqVoiceText(final)) {
                stop(false,R.string.natiq_voice_unavailable)
                return
            }
            start = expected
            retries = 0
        }
        override fun onError(error: Int) {
            if (!callbackAllowed(id)) return
            if (requestedSegments) {
                segmentedSupported = false
                if (error == SpeechRecognizer.ERROR_CLIENT && retries == 0) {
                    retries++
                    retainPartial()
                    restart(100)
                    return
                }
            }
            val unavailableLanguage = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (preferLocal && unavailableLanguage && remoteAllowed() && SpeechRecognizer.isRecognitionAvailable(ime)) {
                preferLocal = false
                segmentedSupported = false
                probingSegments = false
            } else if (error !in retryErrors) {
                stop(true, R.string.natiq_voice_unavailable)
                return
            }
            retainPartial()
            val silent=error==SpeechRecognizer.ERROR_NO_MATCH || error==SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (++retries <= retryBudget(mode,silent)) restart(natiqRetryDelay(retries,silent))
            else stop(true, R.string.natiq_voice_stopped)
        }
        private var lastMeter = 0L
        override fun onRmsChanged(rmsdB: Float) {
            val now=android.os.SystemClock.uptimeMillis()
            if (!rmsdB.isFinite() || now-lastMeter<100 || id!=generation || !active) return
            lastMeter=now
            ime.showNatiqLevel(locale.language,((rmsdB+2)*5).toInt().coerceIn(0,100))
        }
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

    private fun retainPartial() {
        if (!text.hasPartial || editor == null || editor !== ime.currentInputConnection) return
        ime.finishNatiqVoiceComposition()
        start = expected
        text.retain()
    }

    fun stop(clearEditor: Boolean, message: Int = 0) {
        if (!active && recognizer == null) return
        ++generation
        handler.removeCallbacksAndMessages(null)
        if (clearEditor) retainPartial()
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
        // Some recognizers truncate a stable end word at the pause boundary.
        // Only retain a strict token-prefix match, never merge competing hypotheses.
        val last=provisional.trim()
        val resolved=if(last.startsWith("$value ") && value.contains(' ') &&
            !last.substring(value.length+1).contains(' ')) last else value
        provisional = ""
        return prefix(resolved).also { committed = true }
    }
    fun retain() { if (hasPartial) committed = true; clearPartial() }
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

internal fun natiqRetryDelay(attempt: Int, silence: Boolean) =
    if (silence) 100L * attempt else 450L * attempt

internal fun silenceTarget(seconds:Int)=if(seconds in setOf(3,5,10,15,30)) seconds*1000L else 10000L
internal fun retryBudget(mode:Int,silent:Boolean)=when {
    !silent -> 3
    mode==0 -> 0
    mode==2 -> 12
    else -> 6
}

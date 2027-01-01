// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.view.inputmethod.*
import androidx.core.content.edit
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowInputMethodService
import helium314.keyboard.ShadowInputMethodService.Companion.composingEnd
import helium314.keyboard.ShadowInputMethodService.Companion.composingStart
import helium314.keyboard.ShadowInputMethodService.Companion.selectedText
import helium314.keyboard.ShadowInputMethodService.Companion.selectionEnd
import helium314.keyboard.ShadowInputMethodService.Companion.selectionStart
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.ShadowFacilitator2.Companion.lastAddedWord
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.LocaleUtils.constructLocale
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.inputlogic.InputLogic
import helium314.keyboard.latin.inputlogic.SpaceState
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.NATIQ_CANDIDATE_LIMIT
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getTimestampFormatter
import helium314.keyboard.latin.utils.prefs
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLog
import java.util.*
import kotlin.math.min
import kotlin.streams.asSequence
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowKeyboardSwitcher::class,
    ShadowHandler::class,
    ShadowFacilitator2::class,
])
class InputLogicTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val settingsValues get() = Settings.getValues()
    private val inputLogic get() = latinIME.mInputLogic
    private val connection: RichInputConnection get() = inputLogic.mConnection
    private val composerReader = InputLogic::class.java.getDeclaredField("mWordComposer").apply { isAccessible = true }
    private val composer get() = composerReader.get(inputLogic) as WordComposer
    private val spaceStateReader = InputLogic::class.java.getDeclaredField("mSpaceState").apply { isAccessible = true }
    private val spaceState get() = spaceStateReader.get(inputLogic) as Int
    private val beforeComposingReader = RichInputConnection::class.java.getDeclaredField("mCommittedTextBeforeComposingText").apply { isAccessible = true }
    private val connectionTextBeforeComposingText get() = (beforeComposingReader.get(connection) as CharSequence).toString()
    private val composingReader = RichInputConnection::class.java.getDeclaredField("mComposingText").apply { isAccessible = true }
    private val connectionComposingText get() = (composingReader.get(connection) as CharSequence).toString()

    private val textBeforeCursor get() = ShadowInputMethodService.textBeforeCursor
    private val textAfterCursor get() = ShadowInputMethodService.textAfterCursor
    private val composingText get() = ShadowInputMethodService.composingText
    private val text get() = ShadowInputMethodService.text
    private val cursor get() = ShadowInputMethodService.cursor
    private var currentInputType get() = ShadowInputMethodService.currentInputType
        set(value) { ShadowInputMethodService.currentInputType = value }

    init {
        ShadowLog.setupLogging()
        ShadowLog.stream = System.out
    }

    @Test fun inputCode() {
        input('c')
        assertEquals("c", textBeforeCursor)
        assertEquals("c", getTextFromConnection())
        assertEquals("", textAfterCursor)
        assertEquals("c", composingText)
        latinIME.mHandler.onFinishInput()
        assertEquals("", composingText)
    }

    @Test fun contextualEnterCommitsCompositionAndDispatchesExactlyOnce() {
        val editor = ShadowInputMethodService
        val actions = listOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_PREVIOUS)
        for (action in actions) {
            setText("")
            editor.deliveredActions.clear()
            editor.currentImeOptions = action
            input('n')
            pressEnter()
            pressEnter(repeat = true)
            assertEquals(listOf(action), editor.deliveredActions)
            assertEquals(0, editor.enterKeyDowns)
            assertEquals("n", text)
            assertEquals("", composingText)
        }
    }

    @Test fun customActionDoesNotFallBackToEnterWhenHostReturnsFalse() {
        val editor = ShadowInputMethodService
        editor.currentImeOptions = EditorInfo.IME_ACTION_SEND
        editor.currentActionLabel = "Confirm"
        editor.currentActionId = 2468
        editor.editorActionAccepted = false
        pressEnter()
        assertEquals(listOf(2468), editor.deliveredActions)
        assertEquals(0, editor.enterKeyDowns)
        assertEquals("", text)
    }

    @Test fun unspecifiedSingleLineSendsOnlyAnEnterKeyPair() {
        pressEnter()
        assertEquals(emptyList(), ShadowInputMethodService.deliveredActions)
        assertEquals(1, ShadowInputMethodService.enterKeyDowns)
    }

    @Test fun noEnterActionAndMultilineUseNewlinesWithoutSubmitting() {
        val editor = ShadowInputMethodService
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        pressEnter()
        editor.currentImeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION
        pressEnter()
        editor.currentImeOptions = EditorInfo.IME_ACTION_SEND
        functionalKeyPress(KeyCode.SHIFT_ENTER)
        assertEquals("\n\n\n", text)
        assertEquals(emptyList(), editor.deliveredActions)
        assertEquals(0, editor.enterKeyDowns)
    }

    private fun pressEnter(repeat: Boolean = false) {
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Constants.CODE_ENTER, Constants.CODE_ENTER,
            0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, repeat))
        handleMessages()
    }

    @Test fun previewToolbarToolsFollowDirectionAndToggleWithoutMovingTheMicShell() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_VARIABLE_TOOLBAR_DIRECTION, true) }
        val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH,
            InputAttributes(editor, false, latinIME.packageName))
        val ctx = ContextThemeWrapper(latinIME, R.style.KeyboardTheme_Rounded_Base)
        val strip = SuggestionStripView(ctx, null)
        val shell = strip.findViewById<LinearLayout>(R.id.suggestions_strip_wrapper)
        val toolbar = strip.findViewById<LinearLayout>(R.id.toolbar)
        val scroller = strip.findViewById<HorizontalScrollView>(R.id.toolbar_container)
        val pinned = strip.findViewById<LinearLayout>(R.id.pinned_keys)
        val candidates = strip.findViewById<LinearLayout>(R.id.suggestions_strip)
        for (rtl in listOf(false, true)) {
            val direction = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            strip.setRtl(rtl)
            assertEquals(View.LAYOUT_DIRECTION_LTR, shell.layoutDirection)
            assertEquals(direction, scroller.layoutDirection)
            assertEquals(direction, toolbar.layoutDirection)
            assertEquals(direction, pinned.layoutDirection)
            strip.setToolbarVisibility(true)
            assertEquals(View.VISIBLE, scroller.visibility)
            assertEquals(View.GONE, pinned.visibility)
            assertEquals(View.GONE, candidates.visibility)
            strip.setToolbarVisibility(false)
            assertEquals(View.GONE, scroller.visibility)
            assertEquals(View.VISIBLE, pinned.visibility)
            assertEquals(View.VISIBLE, candidates.visibility)
        }
    }

    @Test fun fieldHeaderReservesOnlyFixedMicWidthAndRefreshesPinnedAndNormalOrder() {
        val prefs = latinIME.prefs()
        val normal = Settings.PREF_TOOLBAR_KEYS
        val pins = Settings.PREF_PINNED_TOOLBAR_KEYS
        val previous = listOf(normal, pins).associateWith { prefs.getString(it, null) }
        val ctx = ContextThemeWrapper(latinIME, R.style.KeyboardTheme_Rounded_Base)
        val strip = SuggestionStripView(ctx, null)
        val shell = strip.findViewById<LinearLayout>(R.id.suggestions_strip_wrapper)
        val mic = shell.getChildAt(0)
        assertEquals("VOICE", mic.tag.toString())
        assertEquals(0f, (mic.layoutParams as LinearLayout.LayoutParams).weight)
        fun tags(id: Int): List<String> {
            val row = strip.findViewById<LinearLayout>(id)
            return (0 until row.childCount).map { row.getChildAt(it).tag.toString() }
        }
        try {
            prefs.edit {
                putString(normal, "PASTE:true|COPY:false|VOICE:true|CUT:true")
                putString(pins, "REDO:true|VOICE:true|UNDO:true|CUT:true|PASTE:true")
            }
            strip.onSharedPreferenceChanged(prefs, normal)
            assertEquals(listOf("PASTE", "CUT"), tags(R.id.toolbar))
            assertEquals(listOf("REDO","UNDO","CUT","PASTE"), tags(R.id.pinned_keys))
            for (rtl in listOf(true,false)) {
                strip.setRtl(rtl)
                strip.setToolbarVisibility(false)
                mic.visibility = View.VISIBLE
                strip.measure(MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(56, MeasureSpec.EXACTLY))
                strip.layout(0, 0, 600, 56)
                assertEquals(0, mic.left)
                assertEquals(mic.layoutParams.width, mic.width)
                val scroll = strip.findViewById<LinearLayout>(R.id.suggestions_strip).parent as HorizontalScrollView
                assertEquals(mic.right, scroll.left)
                assertTrue(scroll.width > 0)
            }
        } finally {
            prefs.edit { previous.forEach { (k,v) -> putString(k,v) } }
        }
    }

    @Test fun previewSuggestionStripRendersAndReachesCandidateFiftyInBothDirections() {
        latinIME.prefs().edit { putInt(NATIQ_CANDIDATE_LIMIT, 50) }
        val themeContext = ContextThemeWrapper(latinIME, R.style.KeyboardTheme_Rounded_Base)
        val strip = SuggestionStripView(themeContext, null)
        val keyboardHost = FrameLayout(themeContext).apply {
            addView(MainKeyboardView(themeContext, null).apply { id = R.id.keyboard_view })
        }
        var selected: SuggestedWordInfo? = null
        strip.setListener(object : SuggestionStripView.Listener {
            override fun pickSuggestionManually(word: SuggestedWordInfo?) { selected = word }
            override fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean) = Unit
            override fun removeSuggestion(word: String?) = Unit
            override fun removeExternalSuggestions() = Unit
            override fun onSwipeDownOnToolbar() = Unit
        }, keyboardHost)
        val row = strip.findViewById<LinearLayout>(R.id.suggestions_strip)
        val scroll = row.parent as HorizontalScrollView
        for (rtl in listOf(false, true)) {
            val word = if (rtl) "مقترح" else "candidate"
            val words = ArrayList((1..50).map {
                SuggestedWordInfo("$word$it", "", 500 - it, SuggestedWordInfo.KIND_PREDICTION,
                    Dictionary.DICTIONARY_APPLICATION_DEFINED, -1, -1)
            })
            strip.setSuggestions(SuggestedWords(words, null, null, false, false, false,
                SuggestedWords.INPUT_STYLE_PREDICTION, SuggestedWords.NOT_A_SEQUENCE_NUMBER), rtl)
            strip.setToolbarVisibility(false)
            strip.measure(MeasureSpec.makeMeasureSpec(360, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(54, MeasureSpec.EXACTLY))
            strip.layout(0, 0, 360, 54)
            assertEquals(if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR, row.layoutDirection)
            assertEquals(50, row.childCount)
            val finalCandidate = row.getChildAt(49) as TextView
            assertEquals("${word}50", finalCandidate.text.toString())
            assertEquals(49, finalCandidate.tag)
            val maxScroll = row.width - scroll.width
            assertTrue(maxScroll > 0)
            assertEquals(if (rtl) maxScroll else 0, scroll.scrollX)
            if (rtl) assertTrue(row.getChildAt(0).left > finalCandidate.left)
            else assertTrue(row.getChildAt(0).left < finalCandidate.left)
            scroll.scrollTo(if (rtl) 0 else maxScroll, 0)
            assertTrue(finalCandidate.left >= scroll.scrollX)
            assertTrue(finalCandidate.right <= scroll.scrollX + scroll.width)
            assertTrue(finalCandidate.performClick())
            assertEquals(words.last(), selected)
        }
    }

    @Test fun delete() {
        setText("hello there ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello there", text)
        assertEquals("there", composingText)
    }

    @Test fun deleteMultiCodepointText() {
        setText("hello there \uD83E\uDF00")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello there ", text)
    }

    @Test fun deleteCombinedText() {
        setText("hello there э́")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello there ", text)

        setText("hello there H̵̛͕̞̦̰̜͍̰̥̟͆̏͂̌͑́ͅ")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello there ", text)
    }

    @Test fun deleteInsideWord() {
        setText("hello you there")
        setCursorPosition(8) // after o in you
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello yu there", text)
        assertEquals("yu", composingText)
    }

    @Test fun insertLetterIntoWord() {
        setText("hello")
        setCursorPosition(3) // after first l
        input('i')
        assertEquals("helilo", getWordAtCursor())
        assertEquals("helilo", getTextFromConnection())
        assertEquals(4, getCursorPosition())
        assertEquals(4, cursor)
        assertEquals("", composingText)
    }

    @Test fun insertLetterIntoWordWithWeirdEditor() {
        currentInputType = 180225 // should not change much, but just to be sure
        setText("hello")
        setCursorPosition(3, weirdTextField = true) // after first l
        input('i')
        assertEquals("helilo", getWordAtCursor())
        assertEquals("helilo", getTextFromConnection())
        assertEquals(4, getCursorPosition())
        assertEquals(4, cursor)
    }

    @Test fun insertLetterIntoOneOfSeveralWords() {
        setText("hello my friend")
        setCursorPosition(7) // between m and y
        input('a')
        assertEquals("may", getWordAtCursor())
        assertEquals("hello may friend", getTextFromConnection())
        assertEquals(8, getCursorPosition())
        assertEquals(8, cursor)
    }

    @Test fun combineHangul() {
        val ko = SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first()
        latinIME.switchToSubtype(ko)
        chainInput("ㅂㄱㅑ")
        assertEquals("ㅂ갸", text)
    }

    @Test fun emojiHangul() {
        val ko = SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first()
        latinIME.switchToSubtype(ko)
        input(0x1F970)
        assertEquals("\uD83E\uDD70", text)
    }

    @Test fun insertLetterIntoWordHangulAtCaret() {
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        currentScript = ScriptUtils.SCRIPT_HANGUL
        chainInput("ㅛㅎㄹㅎㅕㅛ")
        setCursorPosition(3)
        // The new Hangul span starts at this caret; the earlier whole-word span is finished.
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('ㄲ'.code))
        handleMessages()
        assertEquals("ㅛㅎㄹㄲ혀ㅛ", getWordAtCursor())
        assertEquals("ㅛㅎㄹㄲ혀ㅛ", getTextFromConnection())
        assertEquals("ㅛㅎㄹㄲ혀ㅛ", textBeforeCursor + textAfterCursor)
        assertEquals(4, getCursorPosition())
        assertEquals(4, cursor)

        assertEquals("혀ㅛ", textAfterCursor)
        assertEquals("ㄲ", composingText)
        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource('ㅏ'.code))
        handleMessages()
        assertEquals("ㅛㅎㄹ까혀ㅛ", text)
        assertEquals("혀ㅛ", textAfterCursor)
        assertEquals("까", composingText)
        assertEquals(4, cursor)
    }

    // see issue 1447
    @Test fun separatorAfterHangul() {
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        chainInput("ㅛ.")
        assertEquals("ㅛ.", text)
    }

    @Test fun deleteHangulInDebugMode() { // issue 1551, later only happened on phone
        latinIME.switchToSubtype(SubtypeSettings.getResourceSubtypesForLocale("ko".constructLocale()).first())
        setText("ㅛㅛ ")
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
    }

    @Test fun separatorUnselectsWord() {
        setText("hello")
        assertEquals("hello", composingText)
        input('.')
        assertEquals("", composingText)
    }

    @Test fun autospace() {
        setText("hello")
        input('.')
        input('a')
        assertEquals("hello.a", textBeforeCursor)
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setText("hello")
        input('.')
        input('a')
        assertEquals("hello. a", textBeforeCursor)
    }

    @Test fun autospaceButWithTextAfter() {
        setText("hello there")
        setCursorPosition(5) // after hello
        input('.')
        input('a')
        assertEquals("hello.a", textBeforeCursor)
        assertEquals("hello.a there", text)
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setText("hello there")
        setCursorPosition(5) // after hello
        input('.')
        input('a')
        assertEquals("hello. a", textBeforeCursor)
        assertEquals("hello. a there", text)
    }

    @Test fun noAutospaceInUrlField() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("example.net")
        assertEquals("example. net", text)
        lastAddedWord = ""
        setText("")
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("example.net")
        assertEquals("", lastAddedWord)
        assertEquals("example.net", text)
        assertEquals("example.net", composingText)
    }

    @Test fun noAutospaceInUrlFieldWhenPickingSuggestion() {
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("exam")
        pickSuggestion("example")
        assertEquals("example", text)
        input('.')
        assertEquals("example.", text)
    }

    @Test fun noAutospaceForDetectedUrl() { // "light" version, should work without url detection
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("http://example.net")
        assertEquals("http://example.net", text)
        assertEquals("http", lastAddedWord)
        assertEquals("example.net", composingText)
    }

    @Test fun noAutospaceForDetectedEmail() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("mail@example.com")
        assertEquals("mail@example.com", text)
        assertEquals("mail@example", lastAddedWord) // todo: do we want this? not really nice, but don't want to be too aggressive with URL detection disabled
        assertEquals("com", composingText) // todo: maybe this should still see the whole address as a single word? or don't be too aggressive?
        setText("")
        lastAddedWord = ""
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("mail@example.com")
        assertEquals("", lastAddedWord)
        assertEquals("mail@example.com", composingText)
    }

    @Test fun urlDetectionThings() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("...h")
        assertEquals("...h", text)
        assertEquals("h", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla..")
        assertEquals("bla..", text)
        assertEquals("", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla.c")
        assertEquals("bla.c", text)
        assertEquals("bla.c", composingText)
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        latinIME.prefs().edit { putBoolean(Settings.PREF_SHIFT_REMOVES_AUTOSPACE, true) }
        input("bla")
        input('.')
        functionalKeyPress(KeyCode.SHIFT) // should remove the phantom space (in addition to normal effect)
        input('c')
        assertEquals("bla.c", text)
        assertEquals("bla.c", composingText)
    }

    @Test fun stripSeparatorsBeforeAddingToHistoryWithURLDetection() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("example.com.")
        assertEquals("example.com.", composingText)
        input(' ')
        assertEquals("example.com", lastAddedWord)
    }

    @Test fun dontSelectConsecutiveSeparatorsWithURLDetection() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla..")
        assertEquals("", composingText)
        assertEquals("bla..", text)
    }

    @Test fun selectDoesSelect() {
        setText("this is some text")
        setCursorPosition(3, 8)
        assertEquals("s is ", text.substring(3, 8))
    }

    @Test fun sensitiveEditorsBlockVoiceAndPersonalLearningButKeepTypingAvailable() {
        assertTrue(latinIME.natiqVoiceEditorAllowed())
        chainInput("control ")
        assertEquals("control", lastAddedWord)

        val editor = ShadowInputMethodService
        editor.currentImeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        setText("")
        Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH,
            InputAttributes(latinIME.currentInputEditorInfo, false, latinIME.packageName))
        assertTrue(settingsValues.mIncognitoModeEnabled)
        assertFalse(latinIME.natiqVoiceEditorAllowed())
        lastAddedWord = ""
        chainInput("fixture ")
        assertEquals("fixture ", text)
        assertEquals("", lastAddedWord)

        editor.currentImeOptions = EditorInfo.IME_ACTION_NONE
        currentInputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        setText("")
        assertTrue(settingsValues.mIncognitoModeEnabled)
        assertFalse(latinIME.natiqVoiceEditorAllowed())
        lastAddedWord = ""
        chainInput("fixture ")
        assertEquals("fixture ", text)
        assertEquals("", lastAddedWord)
    }

    private fun newVoiceSession(
        feedback: ((Boolean, Boolean, Boolean) -> Unit)? = null,
    ): Pair<NatiqVoice, ShadowSpeechRecognizer> {
        shadowOf(latinIME.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val voice = if (feedback == null) NatiqVoice(latinIME) else NatiqVoice(latinIME, feedback)
        voice.start(Locale.ENGLISH)
        assertTrue(voice.active)
        shadowOf(Looper.getMainLooper()).idle()
        val provider = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals("en", provider.lastRecognizerIntent.getStringExtra(
            RecognizerIntent.EXTRA_LANGUAGE))
        return voice to provider
    }

    private fun speechResult(word: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(word))
    }

    @Test fun configuredSilenceIsPassedToEachNewSession() {
        val prefs=latinIME.prefs()
        val previous=prefs.all["n4_silence"] as? Int
        try {
            for(seconds in listOf(3,5,10,15,30)) {
                prefs.edit { putInt("n4_silence",seconds) }
                val (voice,provider)=newVoiceSession()
                try {
                    val intent=provider.lastRecognizerIntent
                    assertEquals(seconds*1000L,intent.getLongExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,0L))
                    assertEquals(seconds*750L,intent.getLongExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,0L))
                } finally { voice.stop(true) }
                assertFalse(voice.active)
            }
        } finally {
            prefs.edit { if(previous==null) remove("n4_silence") else putInt("n4_silence",previous) }
        }
    }

    @Test fun fieldVoiceRequestsLongerPausesAndRetainsPartialOnNetworkLoss() {
        val (voice, provider) = newVoiceSession()
        try {
            assertEquals(10000L,provider.lastRecognizerIntent.getLongExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,0L))
            assertEquals(7500L,provider.lastRecognizerIntent.getLongExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,0L))
            provider.triggerOnPartialResults(speechResult("مرحبا"))
            val retry = voiceTimerScheduledBy { provider.triggerOnError(SpeechRecognizer.ERROR_NETWORK) }
            assertEquals("مرحبا",text)
            retry.run()
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(speechResult("world"))
            assertEquals("مرحبا world",text)
        } finally { voice.stop(true) }
    }

    @Test fun voiceProviderPartialsReplaceAndFinalCommitsOnlyOnce() {
        setText("keep ")
        val (voice, provider) = newVoiceSession()
        try {
            provider.triggerOnPartialResults(speechResult("par"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("keep par", text)
            provider.triggerOnPartialResults(speechResult("partial"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("keep partial", text)
            provider.triggerOnResults(speechResult("final"))
            provider.triggerOnResults(speechResult("duplicate"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("keep final", text)
            assertTrue(provider.isDestroyed)
        } finally {
            voice.stop(true)
        }
    }

    // This fixture intercepts Handler messages so the IME's internal message IDs can be
    // handled synchronously. Capture the voice Runnable separately; those messages do not
    // belong to LatinIME.UIHandler and must not be consumed by handleMessages().
    private fun voiceTimerScheduledBy(action: () -> Unit): Runnable {
        val before = delayedMessages.toList()
        action()
        val message = delayedMessages.single { it !in before && it.callback != null }
        delayedMessages.remove(message)
        return message.callback
    }

    @Test fun voiceManualTypingPreservesTextAndRejectsTheOldProvider() {
        val (voice, provider) = newVoiceSession()
        val previous = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        try {
            provider.triggerOnPartialResults(speechResult("hello"))
            assertEquals("hello", text)
            val resume = voiceTimerScheduledBy {
                assertTrue(voice.pauseForManualEdit(Event.createSoftwareKeypressEvent(
                    'x'.code, 'x'.code, 0, 0, 0, false)))
            }
            input('x')
            provider.triggerOnResults(speechResult("stale"))
            assertEquals("hellox", text)
            resume.run()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(voice.active)
            val current = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
            assertNotSame(previous, current)
            shadowOf(current).triggerOnResults(speechResult("world"))
            assertEquals("hellox world", text)
        } finally {
            voice.stop(true)
        }
    }

    @Test fun voiceScreenOffDestroysProviderAndCancelsPendingRestart() {
        val (voice, provider) = newVoiceSession()
        val instance = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        try {
            val pendingRestart = voiceTimerScheduledBy {
                provider.triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            }
            assertTrue(voice.active)
            assertTrue(provider.isDestroyed)
            // SCREEN_OFF is a protected system broadcast. Invoke the actually registered
            // receiver rather than pretending the test app is the system broadcaster.
            val event = Intent(Intent.ACTION_SCREEN_OFF)
            val application = shadowOf(latinIME.application)
            val registration = application.registeredReceivers.single {
                it.intentFilter.hasAction(event.action)
            }
            assertTrue(registration.flags and Context.RECEIVER_NOT_EXPORTED != 0)
            val receiver = registration.broadcastReceiver
            receiver.onReceive(latinIME, event)
            pendingRestart.run()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(voice.active)
            assertFalse(application.registeredReceivers.any { it.broadcastReceiver === receiver })
            assertTrue(ShadowSpeechRecognizer.getLatestSpeechRecognizer() === instance)
            provider.triggerOnResults(speechResult("outdated"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("", text)
        } finally {
            voice.stop(true)
        }
    }

    @Test fun voiceRecordingFeedbackIsOffByDefault() {
        val feedback = mutableListOf<Boolean>()
        val (voice, provider) = newVoiceSession { started, _, _ -> feedback += started }
        try {
            provider.triggerOnReadyForSpeech(Bundle())
            voice.start(Locale.ENGLISH) // second press stops, it does not open another session
            assertFalse(voice.active)
            assertTrue(feedback.isEmpty())
        } finally {
            voice.stop(true)
        }
    }

    @Test fun voiceRecordingFeedbackHonorsOptInAndIgnoresReconnects() {
        latinIME.prefs().edit { putBoolean(NatiqVoice.FEEDBACK_HAPTIC, true) }
        val feedback = mutableListOf<Triple<Boolean, Boolean, Boolean>>()
        val (voice, provider) = newVoiceSession { started, haptic, sound ->
            feedback += Triple(started, haptic, sound)
        }
        try {
            provider.triggerOnReadyForSpeech(Bundle())
            provider.triggerOnReadyForSpeech(Bundle())
            val restart = voiceTimerScheduledBy {
                provider.triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            }
            restart.run()
            shadowOf(Looper.getMainLooper()).idle()
            val restarted = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            restarted.triggerOnReadyForSpeech(Bundle())
            assertEquals(listOf(Triple(true, true, false)), feedback)
            latinIME.prefs().edit {
                putBoolean(NatiqVoice.FEEDBACK_HAPTIC, false)
                putBoolean(NatiqVoice.FEEDBACK_SOUND, true)
            }
            voice.start(Locale.ENGLISH)
            assertFalse(voice.active)
            assertEquals(listOf(Triple(true, true, false), Triple(false, false, true)), feedback)
        } finally {
            voice.stop(true)
        }
    }

    @Test fun voiceKeyguardBlocksLateResultsEvenBeforeScreenOffNotification() {
        val (voice, provider) = newVoiceSession()
        val keyguard = shadowOf(latinIME.getSystemService(KeyguardManager::class.java))
        try {
            keyguard.setKeyguardLocked(true)
            provider.triggerOnResults(speechResult("private"))
            assertFalse(voice.active)
            assertTrue(provider.isDestroyed)
            assertEquals("", text)
        } finally {
            keyguard.setKeyguardLocked(false)
            voice.stop(true)
        }
    }

    @Test fun natiqModifiersClearOnEditorExitAndCanBeRearmedOnFirstTap() {
        val listener = latinIME.mKeyboardActionListener
        val combinations = listOf(
            KeyCode.CTRL to KeyEvent.META_CTRL_ON,
            KeyCode.ALT to KeyEvent.META_ALT_ON,
            KeyCode.NATIQ_SHORTCUT_SHIFT to KeyEvent.META_SHIFT_ON,
        )
        fun tapModifier(code: Int) {
            listener.onPressKey(code, 0, 1, HapticEvent.GESTURE_MOVE)
            latinIME.onCodeInput(code, 0, 0, false)
            listener.onReleaseKey(code, false)
        }
        fun arrowMetaState(): Int {
            val keys = ShadowInputMethodService.deliveredKeyDowns
            val before = keys.size
            latinIME.onCodeInput(KeyCode.ARROW_RIGHT, 0, 0, false)
            return keys.drop(before).single { it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT }.metaState
        }

        for ((code, mask) in combinations) {
            tapModifier(code)
            latinIME.onFinishInputViewInternal(false)
            tapModifier(code)
            assertEquals(mask, arrowMetaState() and mask)
            assertEquals(0, arrowMetaState() and mask)
        }
    }

    @Test fun natiqHiddenKeyboardDoesNotCarryShortcutModifiersIntoTheNextKey() {
        val code = KeyCode.CTRL
        val listener = latinIME.mKeyboardActionListener
        listener.onPressKey(code, 0, 1, HapticEvent.GESTURE_MOVE)
        latinIME.onCodeInput(code, 0, 0, false)
        listener.onReleaseKey(code, false)
        latinIME.onWindowHidden()

        val keys = ShadowInputMethodService.deliveredKeyDowns
        val before = keys.size
        latinIME.onCodeInput(KeyCode.ARROW_RIGHT, 0, 0, false)
        val arrow = keys.drop(before).single { it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT }
        assertEquals(0, arrow.metaState and KeyEvent.META_CTRL_ON)
    }

    @Test fun natiqLiteralInputPreservesSpacingAndExistingEditorText() {
        setText("x_tail")
        setCursorPosition(1)
        for (c in "{}\\|≤π  ") inputLogic.commitNatiqLiteral(c.code)
        assertEquals("x{}\\|≤π  _tail", text)
        assertEquals(text.indexOf("_tail"), getCursorPosition())
    }

    @Test fun noComposingForPasswordFields() {
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        input('a')
        input('b')
        assertEquals("", composingText)
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        input('.')
        input('c')
        assertEquals("", composingText)
    }

    @Test fun `don't select whole thing as composing word if URL detection disabled`() {
        setText("http://example.com")
        setCursorPosition(13) // between l and e
        assertEquals("example", composingText)
    }

    @Test fun `select whole thing except http(s) as composing word if URL detection enabled and selecting`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http://example.com")
        setCursorPosition(13) // between l and e
        assertEquals("example.com", composingText)
        setText("http://bla.com http://example.com ")
        setCursorPosition(29) // between l and e
        assertEquals("example.com", composingText)
    }

    @Test fun `select whole thing except http(s) as composing word if URL detection enabled and typing`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("http://example.com")
        assertEquals("example.com", composingText)
    }

    @Test fun `don't add partial URL to history`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http:/") // just so lastAddedWord isn't set to http
        chainInput("/bla.com")
        assertEquals("", lastAddedWord)
    }

    @Test fun urlProperlySelected() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        setText("http://example.com/here")
        setCursorPosition(18) // after .com
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // delete com
        // todo: do we really want no composing text?
        //  probably not... try not to break composing
        assertEquals("", composingText)
        chainInput("net")
        assertEquals("example.net", composingText)
    }

    @Test fun urlProperlySelectedWhenNotDeletingFullTld() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setText("http://example.com/here")
        setCursorPosition(18) // after .com
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE) // delete om
        // todo: this is a weird difference to deleting the full TLD (see urlProperlySelected)
        //  what do we want here? (probably consistency)
        assertEquals("example.c/here", composingText)
        chainInput("z")
        assertEquals("", composingText) // todo: this is a weird difference to deleting the full TLD
//        assertEquals("example.cz", composingText) // fails, but probably would be better than above
    }

    @Test fun dontCommitPartialUrlBeforeFirstPeriod() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        // type http://bla. -> bla not selected, but clearly url, also means http://bla is committed which we probably don't want
        chainInput("http://bla.")
        assertEquals("bla.", composingText)
    }

    @Test fun `intermediate commits in text field without protocol`() {
        chainInput("bla.")
        assertEquals("bla", lastAddedWord)
        chainInput("com/")
        assertEquals("com", lastAddedWord)
        chainInput("img.jpg")
        assertEquals("img", lastAddedWord)
        assertEquals("jpg", composingText)
    }

    @Test fun `intermediate commit in text field without protocol and with URL detection`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("bla.com/img.jpg")
        assertEquals("bla", lastAddedWord)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `only protocol commit in text field with protocol and URL detection`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field with protocol`() {
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord) // todo: somehow avoid?
        assertEquals("http://bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field with protocol and URL detection`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("http://bla.com/img.jpg")
        assertEquals("http", lastAddedWord) // todo: somehow avoid?
        assertEquals("http://bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field without protocol`() {
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("bla.com/img.jpg")
        assertEquals("", lastAddedWord)
        assertEquals("bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `no intermediate commit in URL field without protocol and with URL detection`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        chainInput("bla.com/img.jpg")
        assertEquals("", lastAddedWord)
        assertEquals("bla.com/img.jpg", text)
        assertEquals("bla.com/img.jpg", composingText)
    }

    @Test fun `don't accidentally detect some other text fields as URI`() {
        // see comment in InputLogic.textBeforeCursorMayBeUrlOrSimilar
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE)
        chainInput("Hey,why")
        assertEquals("Hey, why", text)
    }

    @Test fun `URL detection does not trigger on non-words`() {
        // first make sure it works without URL detection
        chainInput("15:50-17")
        assertEquals("15:50-17", text)
        assertEquals("", composingText)
        // then with URL detection
        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        chainInput("15:50-17")
        assertEquals("15:50-17", text)
        assertEquals("", composingText)
    }

    @Test fun `autospace after selecting a suggestion`() {
        pickSuggestion("this")
        input('b')
        assertEquals("this b", text)
        assertEquals("b", composingText)
    }

    @Test fun `autospace works in URL field when input isn't URL`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        pickSuggestion("this")
        input('b')
        assertEquals("this b", text)
        assertEquals("b", composingText)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/215
    // https://github.com/HeliBorg/HeliBoard/issues/229
    @Test fun `autospace works in URL field when input isn't URL, also for multiple suggestions`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        pickSuggestion("this")
        pickSuggestion("is")
        assertEquals("this is", text)
        pickSuggestion("not")
        assertEquals("this is not", text)
        input('c')
        assertEquals("this is not c", text)
        assertEquals("c", composingText)
    }

    @Test fun `emoji is added to dictionary`() {
        // check both text and codepoint input
        chainInput("hello ")
        input(0x1F36D)
        assertEquals(StringUtils.newSingleCodePointString(0x1F36D), lastAddedWord)
        reset()
        chainInput("hello ")
        input("🤗")
        assertEquals("\uD83E\uDD17", lastAddedWord)

        reset()
        chainInput("hello ")
        input("why 🤗 ") // not added because it's not only emoji (input can come from pasting)
        assertEquals("hello", lastAddedWord)
    }

    @Test fun `emoji uses phantom space`() {
        // check both text and codepoint input
        pickSuggestion("hi")
        input("🤗")
        assertEquals("\uD83E\uDD17", lastAddedWord)
        assertEquals("hi \uD83E\uDD17", text)
        reset()
        pickSuggestion("hi")
        input(0x1F36D)
        assertEquals(StringUtils.newSingleCodePointString(0x1F36D), lastAddedWord)
        assertEquals("hi ${StringUtils.newSingleCodePointString(0x1F36D)}", text)
    }

    // https://github.com/HeliBorg/HeliBoard/issues/230
    @Test fun `no autospace after opening quotes`() {
        chainInput("\"Hi\" \"h")
        assertEquals("\"Hi\" \"h", text)
        assertEquals("h", composingText)
        reset()
        chainInput("\"Hi\", \"h")
        assertEquals("\"Hi\", \"h", text)
        assertEquals("h", composingText)
    }

    @Test fun `autospace works in URL field when starting with quotes`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_URL_DETECTION, true) }
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        input("\"")
        pickSuggestion("this")
        input("i")
        assertEquals("\"this i", text)
    }

    @Test fun `double space results in period and space, and delete removes the period`() {
        chainInput("hello")
        input(' ')
        input(' ')
        assertEquals("hello. ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello ", text)
    }

    @Test fun `no weird space inside multi-"`() {
        chainInput("\"\"\"")
        assertEquals("\"\"\"", text)

        reset()
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"\"\"")
        assertEquals("\"\"\"", text)
    }

    @Test fun `autospace still happens after "`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\"you")
        assertEquals("\"hello\" you", text)
    }

    @Test fun `autospace still happens after " if next word is in quotes`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\"\"you\"")
        assertEquals("\"hello\" \"you\"", text)
    }

    @Test fun `autospace propagates over "`() {
        input('"')
        pickSuggestion("hello")
        assertEquals(spaceState, SpaceState.PHANTOM) // picking a suggestion sets phantom space state
        chainInput("\"you")
        assertEquals("\"hello\" you", text)
    }

    @Test fun `autospace still happens after " if nex word is in " and after comma`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("\"hello\",\"you\"")
        assertEquals("\"hello\", \"you\"", text)
    }

    @Test fun `autospace in json editor`() {
        latinIME.prefs().edit { putBoolean(Settings.PREF_AUTOSPACE_AFTER_PUNCTUATION, true) }
        chainInput("{\"label\":\"")
        assertEquals("{\"label\": \"", text)
        input('c')
        assertEquals("{\"label\": \"c", text)
    }

    @Test fun natiqLiteralDiacriticsPreserveArabicLettersAndFollowingText() {
        val marks = listOf(0x64e, 0x64f, 0x64b)
        for (mark in marks) {
            setText("كتب!")
            setCursorPosition("كتب".length)
            spaceStateReader.set(inputLogic, SpaceState.PHANTOM)
            inputLogic.commitNatiqLiteral(mark)
            handleMessages()
            assertEquals("كتب" + mark.toChar(), textBeforeCursor)
            assertEquals("!", textAfterCursor)
            assertEquals("كتب" + mark.toChar() + "!", getTextFromConnection())
            assertEquals(SpaceState.NONE, spaceState)
            checkConnectionConsistency()
        }
    }

    @Test fun natiqShortcutExpandsOnceWithoutRewritingSuffix() {
        val prefs=latinIME.prefs()
        try {
            prefs.edit().putString("n5_text_xyz","xyz\nReply").putBoolean("n5_auto_xyz",true).apply()
            setText("now  later")
            setCursorPosition(4)
            "xyz".forEach { input(it) }
            assertEquals("now xyz",textBeforeCursor)
            latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(32))
            handleMessages()
            assertEquals("now xyz\nReply  later",getTextFromConnection())
        } finally { prefs.edit().remove("n5_text_xyz").remove("n5_auto_xyz").apply() }
    }

    @Test fun natiqSavedClipboardInsertionKeepsPunctuationWhitespaceAndSuffix() {
        val phrase = ".مرحبا\n  Test ✅ "
        setText("prefix.tail")
        setCursorPosition("prefix.".length)
        spaceStateReader.set(inputLogic, SpaceState.PHANTOM)
        latinIME.onNatiqClipboardText(phrase)
        handleMessages()
        assertEquals("prefix." + phrase, textBeforeCursor)
        assertEquals("tail", textAfterCursor)
        assertEquals("prefix." + phrase + "tail", getTextFromConnection())
        assertEquals(SpaceState.NONE, spaceState)
        checkConnectionConsistency()

        setText("prefix")
        spaceStateReader.set(inputLogic, SpaceState.PHANTOM)
        latinIME.onNatiqClipboardText("word")
        handleMessages()
        assertEquals("prefixword", text)
        checkConnectionConsistency()
    }

    @Test fun `text input and delete`() {
        input("hello")
        assertEquals("hello", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hell", text)

        reset()
        input("hello ")
        assertEquals("hello ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello", text)
    }

    @Test fun `emoji text input and delete`() {
        input("🕵🏼")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)

        reset()
        input("\uD83D\uDD75\uD83C\uDFFC")
        input(' ')
        assertEquals("🕵🏼 ", text)
        functionalKeyPress(KeyCode.DELETE)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)
    }

    // emoRegex update to unicode 16.0 was required, https://github.com/HeliBorg/HeliBoard/issues/1760
    @Test fun `emojis deleted one by one`() {
        chainInput("\uD83E\uDEC6\uD83E\uDEC6\uD83E\uDEC6")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("\uD83E\uDEC6\uD83E\uDEC6", text)
    }

    @Test fun `revert autocorrect on delete`() {
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        chainInput("hullo")
        getAutocorrectedWithSpaceAfter("hello", "hullo")
        assertEquals("hello ", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hullo", text)

        reset()
        setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
        latinIME.prefs().edit { putBoolean(Settings.PREF_BACKSPACE_REVERTS_AUTOCORRECT, false) }
        chainInput("hullo")
        getAutocorrectedWithSpaceAfter("hello", "hullo")
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("hello", text)
    }

    @Test fun `remove glide typing word on delete`() {
        glideTypingInput("hello")
        assertEquals("hello", text)
        functionalKeyPress(KeyCode.DELETE)
        assertEquals("", text)

        // todo: now we want some way to disable delete-all on backspace, either per setting or something else
        //  need to avoid getting into the mWordComposer.isBatchMode() part of handleBackspaceEvent
    }

    @Test fun timestamp() {
        chainInput("hello")
        functionalKeyPress(KeyCode.TIMESTAMP)
        assertEquals(Calendar.getInstance().time.time.toDouble(),
            getTimestampFormatter(latinIME).parse(text.substring(5))!!.time.toDouble(), 1000.0)
    }

    @Test fun inlineEmojiSearchStart() {
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, ' '.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch(' '.code, ':'.code, ' '.code, settingsValues))
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, '.'.code, settingsValues))
        assertEquals(true, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, "🌍".codePoints().asSequence().last(), settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, 't'.code, settingsValues))
        assertEquals(false, InputLogic.isStartOfInlineEmojiSearch('t'.code, ':'.code, '3'.code, settingsValues))
    }

    @Test fun inlineEmojiSearchString() {
        assertEquals("test", InputLogic.getInlineEmojiSearchString(":test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString(" :test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("t:test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString("6:test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString("🌍:test"))
        assertEquals("test", InputLogic.getInlineEmojiSearchString(",:test"))
        assertEquals(null, InputLogic.getInlineEmojiSearchString(":test\nt"))
        assertEquals("/48", InputLogic.getInlineEmojiSearchString("2606:127.0.0.1::/48")) // do we want this?
    }

    private fun selectHorizontalCursorMode() {
        val cursorMode=helium314.keyboard.keyboard.KeyboardActionListener.SwipeAction.MOVE_CURSOR
        latinIME.prefs().edit { putString(Settings.PREF_SPACE_HORIZONTAL_SWIPE,cursorMode.name) }
        Settings.getInstance().loadSettings(latinIME, Locale.ENGLISH,
            InputAttributes(latinIME.currentInputEditorInfo, false, latinIME.packageName))
        assertEquals(cursorMode,settingsValues.mSpaceSwipeHorizontal)
    }

    @Test fun moveCursorHorizontally() {
        selectHorizontalCursorMode()
        chainInput("hello")
        assertEquals(5, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(-2)
        assertEquals(3, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(-5)
        assertEquals(0, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(-1)
        assertEquals(0, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(3)
        assertEquals(3, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(3)
        assertEquals(5, cursor)
        latinIME.mKeyboardActionListener.onHorizontalSpaceSwipe(1)
        assertEquals(5, cursor)
    }

    @Test fun natiqSwipeCursorMovesAcrossWholeEmojiAndArabicCombiningMarks() {
        selectHorizontalCursorMode()
        val family = "👨‍👩‍👧‍👦"
        val vowelized = "ب" + "\u0651\u064E\u0652\u0654\u0670"
        setText("L" + family + vowelized + "R")
        setCursorPosition(1)
        val listener = latinIME.mKeyboardActionListener
        assertTrue(listener.onHorizontalSpaceSwipe(1))
        assertEquals(1 + family.length, cursor)
        assertTrue(listener.onHorizontalSpaceSwipe(1))
        assertEquals(1 + family.length + vowelized.length, cursor)
        assertTrue(listener.onHorizontalSpaceSwipe(-1))
        assertEquals(1 + family.length, cursor)
        assertTrue(listener.onHorizontalSpaceSwipe(-1))
        assertEquals(1, cursor)
        assertEquals("L" + family + vowelized + "R", text)
    }

    @Test fun deleteLinePreviewCanReverseAndCancel() {
        val prefix="abc\nمرحبا\nlast"
        setText(prefix+"tail")
        setCursorPosition(prefix.length)
        val listener=latinIME.mKeyboardActionListener
        listener.onDeleteLines(2)
        assertEquals("مرحبا\nlast",selectedText)
        listener.onDeleteLines(1)
        assertEquals("last",selectedText)
        listener.cancelDeleteSelection()
        assertEquals("",selectedText)
        assertEquals(prefix+"tail",text)
        listener.onMoveDeletePointer(-20)
        assertEquals("last",selectedText)
        listener.onUpWithDeletePointerActive()
        assertEquals("abc\nمرحبا\ntail",text)
    }

    @Test fun natiqSwipeDeleteSelectsAndDeletesWholeEmojiWithoutChangingTheSuffix() {
        val family = "👨‍👩‍👧‍👦"
        setText("أ" + family + "suffix")
        setCursorPosition(1 + family.length)
        val listener = latinIME.mKeyboardActionListener
        listener.onMoveDeletePointer(-1)
        assertEquals(family, selectedText)
        assertEquals("أ" + family + "suffix", text)
        listener.onMoveDeletePointer(1)
        assertEquals("", selectedText)
        listener.onMoveDeletePointer(-1)
        listener.onUpWithDeletePointerActive()
        assertEquals("أ" + "suffix", text)
        assertEquals(1, cursor)
    }

    // ------- helper functions ---------

    // should be called before every test, so the same state is guaranteed
    @BeforeTest
    fun reset() {
        // reset input connection & facilitator
        currentScript = ScriptUtils.SCRIPT_LATIN
        ShadowInputMethodService.reset()
        lastAddedWord = ""

        // reset settings
        latinIME.prefs().edit { clear() }

        setText("") // (re)sets selection and composing word
    }

    private fun chainInput(text: String) = text.forEach { input(it.code) }

    private fun input(char: Char) = input(char.code)

    private fun input(codePoint: Int) {
        require(codePoint > 0) { "not a codePoint: $codePoint" }
        val oldBefore = textBeforeCursor
        val oldAfter = textAfterCursor
        val insert = StringUtils.newSingleCodePointString(codePoint)
        val phantomSpaceToInsert = if (spaceState == SpaceState.PHANTOM) " " else ""
        val oldIsAtEnd = !composer.isCursorFrontOrMiddleOfComposingWord

        latinIME.onEvent(Event.createEventForCodePointFromUnknownSource(codePoint))
        handleMessages()

        if (!latinIME.prefs().getString(Settings.PREF_SELECTED_SUBTYPE, "")!!.contains("CombiningRules") // check fails if combiner merges symbols
            && !(codePoint == Constants.CODE_SPACE && oldBefore.lastOrNull() == ' ') // check fails when 2 spaces are converted into a period
            && !latinIME.mInputLogic.mSuggestedWords.mWillAutoCorrect // autocorrect obviously creates inconsistencies
            ) {
            if (phantomSpaceToInsert.isEmpty())
                assertEquals(oldBefore + insert, textBeforeCursor)
            else // in some cases autospace might be suppressed
                assert(oldBefore + phantomSpaceToInsert + insert == textBeforeCursor || oldBefore + insert == textBeforeCursor)
        }
        assertEquals(oldAfter, textAfterCursor)
        assertEquals(textBeforeCursor + textAfterCursor, getTextFromConnection())
        if (composer.isComposingWord) // if we're not composing any more cursor is always at the end
            assertEquals(oldIsAtEnd, !composer.isCursorFrontOrMiddleOfComposingWord)
        checkConnectionConsistency()
    }

    private fun functionalKeyPress(keyCode: Int) {
        require(keyCode < 0) { "not a functional key code: $keyCode" }
        latinIME.onEvent(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, keyCode, 0, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        handleMessages()
        checkConnectionConsistency()
    }

    // almost the same as codePoint input, but calls different latinIME function
    private fun input(insert: String) {
        val oldBefore = textBeforeCursor
        val oldAfter = textAfterCursor
        val phantomSpaceToInsert = if (spaceState == SpaceState.PHANTOM) " " else ""

        latinIME.onTextInput(insert)
        handleMessages()

        if (phantomSpaceToInsert.isEmpty())
            assertEquals(oldBefore + insert, textBeforeCursor)
        else // in some cases autospace might be suppressed
            assert(oldBefore + phantomSpaceToInsert + insert == textBeforeCursor || oldBefore + insert == textBeforeCursor)
        assert(oldBefore + insert == textBeforeCursor || "$oldBefore $insert" == textBeforeCursor)
        assertEquals(oldAfter, textAfterCursor)
        assertEquals(textBeforeCursor + textAfterCursor, getTextFromConnection())
        checkConnectionConsistency()
    }

    private fun getWordAtCursor() = connection.getWordRangeAtCursor(settingsValues.mSpacingAndPunctuations, currentScript)?.mWord

    private fun setCursorPosition(start: Int, end: Int = start, weirdTextField: Boolean = false) {
        val ei = EditorInfo()
        ei.inputType = currentInputType
        ei.initialSelStart = start
        ei.initialSelEnd = end
        // imeOptions should not matter

        // adjust text in inputConnection first, otherwise fixLyingCursorPosition will move cursor
        // to the end of the text
        val fullText = textBeforeCursor + selectedText + textAfterCursor
        assertEquals(fullText, getTextFromConnection())

        // need to update ic before, otherwise when reloading text cache from ic, ric will load wrong text before cursor
        val oldStart = selectionStart
        val oldEnd = selectionEnd
        selectionStart = start
        selectionEnd = end
        assertEquals(fullText, textBeforeCursor + selectedText + textAfterCursor)

        latinIME.onUpdateSelection(oldStart, oldEnd, start, end, composingStart, composingEnd)
        handleMessages()

        if (weirdTextField) {
            latinIME.mHandler.onStartInput(ei, true) // essentially does nothing
            latinIME.mHandler.onStartInputView(ei, true) // does the thing
            handleMessages()
        }

        assertEquals(fullText, getTextFromConnection())
        assertEquals(start, selectionStart)
        assertEquals(end, selectionEnd)
        checkConnectionConsistency()
    }

    // assumes we have nothing selected
    private fun getCursorPosition(): Int {
        assertEquals(cursor, connection.expectedSelectionStart)
        assertEquals(cursor, connection.expectedSelectionEnd)
        return cursor
    }

    // just sets the text and starts input so connection it set up correctly
    private fun setText(newText: String) {
        ShadowInputMethodService.text = newText
        selectionStart = newText.length
        selectionEnd = selectionStart
        composingStart = -1
        composingStart = -1

        // we need to start input to notify that something changed
        // restarting is false, so this is seen as a new text field
        val ei = EditorInfo()
        ei.inputType = currentInputType
        latinIME.mHandler.onStartInput(ei, false)
        latinIME.mHandler.onStartInputView(ei, false)
        handleMessages() // this is important so the composing span is set correctly
        checkConnectionConsistency()
    }

    // like selecting a suggestion from strip
    private fun pickSuggestion(suggestion: String) {
        val info = SuggestedWordInfo(suggestion, "", 0, 0, null, 0, 0)
        latinIME.pickSuggestionManually(info)
        checkConnectionConsistency()
    }

    // only works when autocorrect is on, separator after word is required
    private fun getAutocorrectedWithSpaceAfter(suggestion: String, typedWord: String?) {
        val info = SuggestedWordInfo(suggestion, "", 0, 0, null, 0, 0)
        val typedInfo = SuggestedWordInfo(typedWord, "", 0, 0, null, 0, 0)
        val sw = SuggestedWords(ArrayList(listOf(typedInfo, info)), null, typedInfo, false, true, false, 0, 0)
        latinIME.mInputLogic.setSuggestedWords(sw) // this prepares for autocorrect
        input(' ')
        checkConnectionConsistency()
    }

    private fun glideTypingInput(word: String) {
        val info = SuggestedWordInfo(word, "", 0, 0, null, 0, 0)
        val sw = SuggestedWords(ArrayList(listOf(info)), null, info, true, false, false, 0, 0)
        latinIME.mInputLogic.onUpdateTailBatchInputCompleted(settingsValues, sw, KeyboardSwitcher.getInstance())
    }

    private fun checkConnectionConsistency() {
        // RichInputConnection only has composing text up to cursor, but InputConnection has full composing text
        val expectedConnectionComposingText = if (composingStart == -1 || composingEnd == -1) ""
        else text.substring(composingStart, min(composingEnd, selectionEnd))
        assert(composingText.startsWith(expectedConnectionComposingText))
        // RichInputConnection only returns text up to cursor
        val textBeforeComposingText = if (composingStart == -1) textBeforeCursor else text.substring(0, composingStart)

        println("consistency: $selectionStart, ${connection.expectedSelectionStart}, $selectionEnd, ${connection.expectedSelectionEnd}, $textBeforeComposingText, " +
                "$connectionTextBeforeComposingText, $composingText, $connectionComposingText, $textBeforeCursor, ${connection.getTextBeforeCursor(textBeforeCursor.length, 0)}" +
                ", $textAfterCursor, ${connection.getTextAfterCursor(textAfterCursor.length, 0)}")
        assertEquals(selectionStart, connection.expectedSelectionStart)
        assertEquals(selectionEnd, connection.expectedSelectionEnd)
        assertEquals(textBeforeComposingText, connectionTextBeforeComposingText)
        assertEquals(expectedConnectionComposingText, connectionComposingText)
        assertEquals(textBeforeCursor, connection.getTextBeforeCursor(textBeforeCursor.length, 0).toString())
        assertEquals(textAfterCursor, connection.getTextAfterCursor(textAfterCursor.length, 0).toString())
    }

    private fun getTextFromConnection() =
        connection.getTextBeforeCursor(100, 0).toString() + (connection.getSelectedText(0) ?: "") + connection.getTextAfterCursor(100, 0)

    private fun setInputType(inputType: Int) {
        // set text to actually apply input type
        currentInputType = inputType
        setText(text)
    }

    // always need to handle messages for proper simulation
    private fun handleMessages() {
        while (messages.isNotEmpty()) {
            latinIME.mHandler.handleMessage(messages.first())
            messages.removeAt(0)
        }
        while (delayedMessages.isNotEmpty()) {
            val msg = delayedMessages.first()
            if (msg.what != 2) // MSG_UPDATE_SUGGESTION_STRIP, we want to ignore it because it's irrelevant and has a 500 ms timeout
                latinIME.mHandler.handleMessage(delayedMessages.first())
            delayedMessages.removeAt(0)
            // delayed messages may post further messages, handle before next delayed message
            while (messages.isNotEmpty()) {
                latinIME.mHandler.handleMessage(messages.first())
                messages.removeAt(0)
            }
        }
        assertEquals(0, messages.size)
        assertEquals(0, delayedMessages.size)
    }

}

private var currentScript = ScriptUtils.SCRIPT_LATIN
private val messages = mutableListOf<Message>() // for latinIME / ShadowInputMethodService
private val delayedMessages = mutableListOf<Message>() // for latinIME / ShadowInputMethodService

// Shadows are handled by Robolectric. @Implementation overrides built-in functionality.
// This is used for avoiding crashes (LocaleManagerCompat, InputMethodManager, KeyboardSwitcher)
// and for simulating system stuff (InputMethodService for controlling the InputConnection, which
// more or less is the contents of the text field), and for setting the current script in
// KeyboardSwitcher without having to care about InputMethodSubtypes

@Implements(Handler::class)
class ShadowHandler {
    @Implementation
    fun sendMessage(message: Message) {
        messages.add(message)
    }
    @Implementation
    fun sendMessageDelayed(message: Message, delay: Long) {
        delayedMessages.add(message)
    }
}

@Implements(KeyboardSwitcher::class)
class ShadowKeyboardSwitcher {
    @Implementation
    // basically only needed for null check
    fun getMainKeyboardView(): MainKeyboardView = Mockito.mock(MainKeyboardView::class.java)
    @Implementation
    // only affects view
    fun setKeyboard(keyboardId: Int, toggleState: KeyboardSwitcher.KeyboardSwitchState) = Unit
    @Implementation
    // only affects view
    fun setOneHandedModeEnabled(enabled: Boolean, force: Boolean) = Unit
    @Implementation
    fun getCurrentKeyboardScript() = currentScript
}

@Implements(DictionaryFacilitatorImpl::class)
class ShadowFacilitator2 {
    @Implementation
    fun addToUserHistory(suggestion: String, wasAutoCapitalized: Boolean,
                         ngramContext: NgramContext, timeStampInSeconds: Long,
                         blockPotentiallyOffensive: Boolean) {
        lastAddedWord = suggestion
    }
    companion object {
        var lastAddedWord = ""
    }
}

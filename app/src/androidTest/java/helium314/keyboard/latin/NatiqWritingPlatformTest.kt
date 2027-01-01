// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardElement
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class NatiqWritingPlatformTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun installedAssetsBuildIndependentPagesForEnglishAndArabic() = withMainThread {
        for ((tag, layout, letter) in listOf(Triple("en-US", "qwerty", 'q'), Triple("ar", "arabic", 'ق'))) {
            val set = layouts(Locale.forLanguageTag(tag), layout)
            fun codes(page: KeyboardElement): Set<Int> {
                val keyboard = set.getKeyboard(page)
                assertEquals(page, keyboard.mId.element)
                assertEquals(Locale.forLanguageTag(tag).language, keyboard.mId.subtype.locale.language)
                val codes = keyboard.sortedKeys.map { it.code }.toSet()
                if (page==KeyboardElement.ALPHABET) {
                    // R2 moved these actions to the fixed tool strip. Check the actual
                    // inflated controls alongside the keyboard and exercise taps in the IME suite.
                    val ctx=android.view.ContextThemeWrapper(instrumentation.targetContext,R.style.KeyboardTheme_Rounded_Base)
                    val strip=helium314.keyboard.latin.suggestions.SuggestionStripView(ctx,null)
                    for(code in listOf(KeyCode.NATIQ_LAYOUTS,KeyCode.NATIQ_CTRL)) {
                        val action=checkNotNull(strip.findViewWithTag<android.view.View>(code))
                        assertTrue(action.isClickable && action.visibility==android.view.View.VISIBLE)
                        assertTrue(!action.contentDescription.isNullOrBlank())
                    }
                    assertTrue(codes.containsAll(listOf(KeyCode.SYMBOL,KeyCode.NUMPAD)))
                    assertTrue(KeyCode.LANGUAGE_SWITCH !in codes)
                } else assertTrue("No layout selector on $tag/$page", KeyCode.NATIQ_LAYOUTS in codes)
                return codes
            }
            val alphabet = codes(KeyboardElement.ALPHABET)
            assertTrue(letter.code in alphabet)
            assertTrue(codes(KeyboardElement.NATIQ_COMPUTER).containsAll(listOf(
                KeyCode.CTRL, KeyCode.ALT, KeyCode.NATIQ_SHORTCUT_SHIFT, KeyCode.NATIQ_FORWARD_DELETE,
                KeyCode.ARROW_LEFT, KeyCode.ARROW_RIGHT, KeyCode.TAB, KeyCode.UNDO, KeyCode.REDO,
            )))
            assertTrue(codes(KeyboardElement.NATIQ_PROGRAMMING).containsAll("{}[]<>=\\|\"'01".map { it.code }))
            assertTrue(codes(KeyboardElement.NATIQ_MATH).containsAll("−×÷≠√∛π∑∏∫∂θΔ".map { it.code }))
            assertTrue(codes(KeyboardElement.NATIQ_DIACRITICS).containsAll((0x64b..0x656).toList() + 0x670))
            assertEquals(alphabet, codes(KeyboardElement.ALPHABET))
        }
    }

    @Test fun packagedLiteralKeysRoundTripThroughNativeEditTextConnection() = withMainThread {
        val context = instrumentation.targetContext
        val set = layouts(Locale.forLanguageTag("ar"), "arabic")
        val field = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText("أب|suffix")
            setSelection(2, 3)
        }
        val connection = checkNotNull(field.onCreateInputConnection(EditorInfo()))
        fun insert(keyboard: Keyboard, symbols: String) {
            for (symbol in symbols) {
                val key = keyboard.sortedKeys.first { it.code == symbol.code }
                assertTrue(connection.commitText(String(Character.toChars(key.code)), 1))
            }
        }
        insert(set.getKeyboard(KeyboardElement.NATIQ_DIACRITICS), "\u064e")
        insert(set.getKeyboard(KeyboardElement.NATIQ_PROGRAMMING), "{\\|}")
        insert(set.getKeyboard(KeyboardElement.NATIQ_MATH), "√π≤")
        val expected = "أبَ{\\|}√π≤"
        assertEquals(expected + "suffix", field.text.toString())
        assertEquals(expected.length, field.selectionStart)
        assertEquals(expected.length, field.selectionEnd)

        val computer = set.getKeyboard(KeyboardElement.NATIQ_COMPUTER)
        val forwardDelete = computer.sortedKeys.first { it.code == KeyCode.NATIQ_FORWARD_DELETE }
        val androidCode = KeyCode.keyCodeToKeyEventCode(forwardDelete.code)
        assertEquals(KeyEvent.KEYCODE_FORWARD_DEL, androidCode)
        assertTrue(field.onKeyDown(androidCode, KeyEvent(KeyEvent.ACTION_DOWN, androidCode)))
        assertEquals(expected + "uffix", field.text.toString())
        assertEquals(expected.length, field.selectionStart)
    }

    private fun withMainThread(block: () -> Unit) {
        var result: Result<Unit>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        checkNotNull(result).getOrThrow()
    }

    private fun layouts(locale: Locale, name: String): KeyboardLayoutSet {
        val context = instrumentation.targetContext
        val editor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            packageName = context.packageName
        }
        val settings = Settings.getInstance()
        settings.loadSettings(context, locale, InputAttributes(editor, false, context.packageName))
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(locale, name, true)
        return KeyboardLayoutSet.Builder(context, editor, Settings.getValues())
            .setSubtype(RichInputMethodSubtype.get(subtype))
            .setKeyboardGeometry(480, 270)
            .build()
    }
}

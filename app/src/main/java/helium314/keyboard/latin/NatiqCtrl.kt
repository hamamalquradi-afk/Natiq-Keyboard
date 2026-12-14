// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.LinearLayout
import android.view.ViewGroup
import android.widget.TextView
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.settings.Settings

internal fun shortcutId(code: Int): Int? = when (code) {
    65, 97 -> android.R.id.selectAll
    88, 120 -> android.R.id.cut
    67, 99 -> android.R.id.copy
    86, 118 -> android.R.id.paste
    else -> null
}

/** Non-focusable so the host retains its selection and the next keyboard tap still reaches us. */
internal class NatiqCtrl(private val ime: LatinIME) {
    private var panel: LinearLayout? = null
    private var connection: android.view.inputmethod.InputConnection? = null

    fun clear() {
        panel?.let { (it.parent as? ViewGroup)?.removeView(it) }
        panel = null
        connection = null
    }

    private fun allowed(): Boolean {
        val values = Settings.getValues() ?: return false
        return ime.isInputViewShown && !values.mIsLocked && !NatiqClipboardLock.isLocked(ime) &&
            canCaptureNatiqClipboard(ime.currentInputEditorInfo, values.mIncognitoModeEnabled,
                values.mInputAttributes.mIsPasswordField)
    }

    private fun execute(action: Int) {
        val target = connection
        clear()
        if (target == null || target !== ime.currentInputConnection || !allowed()) return
        try {
            ime.finishShortcutComposition()
            target.performContextMenuAction(action)
        } catch (_: RuntimeException) { /* host disconnected; never replay a destructive action */ }
    }

    fun handle(code: Int, anchor: View?): Boolean {
        if (panel != null) {
            val id = shortcutId(code)
            if (id != null) execute(id) else clear()
            return id != null || code == KeyCode.NATIQ_CTRL
        }
        if (code != KeyCode.NATIQ_CTRL) return false
        if (anchor == null || !anchor.isAttachedToWindow || !allowed()) return true
        val header = anchor.findViewById<ViewGroup>(R.id.suggestion_strip_view)
        val host = if (header != null && header.isShown) header
            else anchor.findViewById<ViewGroup>(R.id.main_keyboard_frame) ?: return true
        connection = ime.currentInputConnection ?: return true
        val row = LinearLayout(anchor.context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(0xff272132.toInt())
        }
        val locale = ime.shortcutLocale()
        val strings = if (locale?.language == "ar") ime.createConfigurationContext(
            android.content.res.Configuration(ime.resources.configuration).apply { setLocale(locale) }
        ) else ime
        val labels = listOf(R.string.natiq_all, R.string.natiq_cut, R.string.natiq_copy, R.string.natiq_paste)
        "AXCV".forEachIndexed { i, letter ->
            row.addView(TextView(anchor.context).apply {
                text = strings.getString(R.string.natiq_shortcut, letter.toString(), strings.getString(labels[i]))
                textSize = 12f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setTextColor(android.graphics.Color.WHITE)
                setOnClickListener { execute(checkNotNull(shortcutId(letter.code))) }
            }, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        val height = if (host === header) LayoutParams.MATCH_PARENT
            else (44 * ime.resources.displayMetrics.density).toInt()
        host.addView(row, LayoutParams.MATCH_PARENT, height)
        panel = row
        return true
    }
}

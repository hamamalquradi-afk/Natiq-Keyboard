// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.view.View
import android.widget.*
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

object SymbolShelf {
    private val math="+−×÷=≠≈±≤≥√∞%∑∫∂π∏∈∉∩∪∅∇≡∝°¹²³⁴⁵⁶⁷⁸⁹⁰".map(Char::toString)
    private val currency="$€£¥₹﷼¢₽₩₺₿".map(Char::toString)+listOf("ر.ي","YER","ر.س","د.إ")
    private val symbols=(math+currency+"،؛؟…!@#&*/:(){}[]«»".map(Char::toString)).toSet()
    private fun allowed(ime:LatinIME)=ime.translationAllowed() && Settings.getValues().mUsePersonalizedDicts
    @JvmStatic fun record(ime:LatinIME,value:String) {
        if(value !in symbols || !allowed(ime)) return
        val p=ime.getSharedPreferences("natiq-symbols",0)
        val recent=(listOf(value)+p.getString("recent","").orEmpty().split(' ')).distinct().take(12)
        p.edit().putString("recent",recent.joinToString(" ")).putInt(value,p.getInt(value,0).coerceAtMost(999999)+1).apply()
    }
    @JvmStatic fun show(ime:LatinIME) {
        val switcher=KeyboardSwitcher.getInstance()
        val connection=ime.currentInputConnection ?: return
        val colors=Settings.getValues().mColors
        val body=LinearLayout(ime).apply { orientation=LinearLayout.VERTICAL }
        val p=ime.getSharedPreferences("natiq-symbols",0)
        fun row(label:String,items:List<String>) {
            if(items.isEmpty())return
            body.addView(TextView(ime).apply { text=label;setTextColor(colors.get(ColorType.KEY_TEXT)) })
            val line=LinearLayout(ime)
            items.forEach { value ->
                line.addView(Button(ime).apply {
                    text=value
                    isAllCaps=false
                    minWidth=0
                    minimumWidth=(48*resources.displayMetrics.density).toInt()
                    setOnClickListener {
                        switcher.dismissNatiqLayoutSelector()
                        if(connection===ime.currentInputConnection && ime.isInputViewShown && ime.onNatiqClipboardText(value)) record(ime,value)
                    }
                })
            }
            body.addView(HorizontalScrollView(ime).apply { addView(line) })
        }
        val controls=LinearLayout(ime)
        controls.addView(Button(ime).apply {
            setText(R.string.mt_close)
            setOnClickListener { switcher.dismissNatiqLayoutSelector() }
        })
        body.addView(controls)
        if(allowed(ime)) {
            controls.addView(Button(ime).apply {
                setText(R.string.n5_clear)
                setOnClickListener { p.edit().clear().apply();switcher.dismissNatiqLayoutSelector() }
            })
            row(ime.getString(R.string.n5_recent),p.getString("recent","").orEmpty().split(' ').filter { it in symbols })
            row("★",symbols.filter { p.contains(it) }.sortedByDescending { p.getInt(it,0) }.take(12))
        }
        row(ime.getString(R.string.natiq_layout_math),math)
        row("YER · EUR · USD",currency)
        switcher.showNatiqEditorPanel(ScrollView(ime).apply {
            setBackgroundColor(colors.get(ColorType.MAIN_BACKGROUND) or 0xff000000.toInt())
            addView(body)
        })
    }
}

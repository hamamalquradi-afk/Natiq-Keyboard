// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.*
import android.view.View
import android.widget.*
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.database.*
import helium314.keyboard.latin.settings.Settings
import kotlinx.coroutines.*

/** The IME owns these fields. No editor connection, history or completion is delegated to the host. */
class ClipEditor(private val ime:LatinIME, private val slot:LinearLayout,
                 private val entry:ClipboardHistoryEntry, private val rows:List<ClipboardHistoryEntry>) {
    private val dao=ClipboardDao.getInstance(ime)
    private val host=ime.currentInputConnection
    private val row=ClipboardTextRow(entry,entry.text.orEmpty(),entry.folderId)
    private val strip=(slot.parent as View).findViewById<View>(R.id.strip_container)
    private val old=strip.visibility
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val colors=Settings.getValues().mColors
    private val text=EditText(ime)
    private val title=EditText(ime)
    private var field=text
    private val parts=mutableListOf(row)
    private var divider=0
    private var saving=false
    private var closed=false
    private val guard=object:Runnable {
        override fun run() {
            if(!valid()) ime.closeClipEditor() else slot.postDelayed(this,500)
        }
    }
    private fun valid()= !closed && ime.translationAllowed() && host!=null && host===ime.currentInputConnection &&
        !NatiqClipboardLock.isLocked(ime) && dao?.findCurrentEntry(entry)===entry
    private fun error() { Toast.makeText(ime,R.string.n5_conflict,Toast.LENGTH_SHORT).show() }
    private fun preview() {
        val sep=listOf("\n","\n\n"," "," · ")[divider]
        text.setText(parts.joinToString(sep) { it.text })
        text.setSelection(0)
        title.isEnabled=parts.size==1
        field=text
    }
    fun open() {
        strip.visibility=View.GONE
        slot.visibility=View.VISIBLE
        colors.setBackground(slot,ColorType.STRIP_BACKGROUND)
        val actions=LinearLayout(ime)
        slot.addView(HorizontalScrollView(ime).apply { addView(actions) })
        fun action(label:Int,block:()->Unit) {
            actions.addView(Button(ime).apply {
                setText(label)
                isFocusable=false
                isAllCaps=false
                setOnClickListener { if(!valid()) ime.closeClipEditor() else if(!saving) block() }
            })
        }
        action(android.R.string.cancel) { ime.closeClipEditor() }
        action(R.string.n5_save) {
            val value=text.text.toString()
            val name=title.text.toString().trim()
            val merged=parts.size>1
            saving=true
            scope.launch {
                val ok=withContext(Dispatchers.IO) {
                    runCatching {
                        if(dao==null || NatiqClipboardLock.isLocked(ime)) false
                        else if(merged) dao.getAll().none { it.matches(value) } &&
                            dao.savePinnedPhrase(value,System.currentTimeMillis()) { NatiqClipboardLock.isLocked(ime) }==ClipboardPhraseResult.SAVED
                        else dao.editText(row,value,row.folderId,name)==ClipboardTextEdit.SAVED
                    }.getOrDefault(false)
                }
                saving=false
                if(ok) ime.closeClipEditor() else error()
            }
        }
        action(android.R.string.paste) {
            val a=text.selectionStart
            val b=text.selectionEnd
            val value=if(a>=0 && b>=0 && a!=b) text.text.substring(minOf(a,b),maxOf(a,b)) else text.text.toString()
            if(value.isNotEmpty()) {
                ime.closeClipEditor()
                if(host===ime.currentInputConnection && ime.onNatiqClipboardText(value) && value==row.text)
                    ime.clipboardHistoryManager.recordTextHistorySelection(entry)
            }
        }
        action(android.R.string.selectAll) { field.selectAll() }
        action(android.R.string.copy) { field.onTextContextMenuItem(android.R.id.copy) }
        action(R.string.nx_translation) {
            val from=text.selectionStart.coerceAtLeast(0)
            val to=text.selectionEnd.coerceAtLeast(0)
            val value=if(from==to) text.text.toString() else text.text.substring(minOf(from,to),maxOf(from,to))
            if (value.isBlank() || value.length>512) Toast.makeText(ime,R.string.mt_draft,Toast.LENGTH_SHORT).show()
            else if (valid() && !NatiqClipboardLock.isLocked(ime)) {
                ime.closeClipEditor()
                ime.openTranslation(value)
            }
        }
        action(R.string.mt_clipboard) { field.onTextContextMenuItem(android.R.id.paste) }
        action(R.string.n5_merge) {
            PopupMenu(ime,text).apply {
                rows.filter { it.filename==null && it!==entry }.take(64).forEach { item ->
                    val selected=parts.firstOrNull { it.entry===item }
                    menu.add((if(selected!=null)"✓ " else "")+item.text.orEmpty().take(45)).setOnMenuItemClickListener {
                        if(valid() && dao?.findCurrentEntry(item)===item) {
                            if(selected!=null) parts.remove(selected)
                            else if(parts.sumOf { it.text.length }+item.text.orEmpty().length<=250000)
                                parts.add(ClipboardTextRow(item,item.text.orEmpty(),item.folderId))
                            else error()
                            preview()
                        }
                        true
                    }
                }
                show()
            }
        }
        action(R.string.n5_sep) { if(parts.size>1) { divider=(divider+1)%4;preview() } }
        action(R.string.n5_order) { if(parts.size>1) { parts.add(parts.removeAt(0));preview() } }
        action(R.string.n6_expand) {
            val full = title.visibility == View.VISIBLE
            title.visibility = if (full) View.GONE else View.VISIBLE
            text.setLines(if (full) 8 else 4)
            text.requestFocus()
            field = text
        }
        text.isVerticalScrollBarEnabled = true
        text.setHorizontallyScrolling(false)
        title.hint=ime.getString(R.string.n5_title)
        title.setText(entry.title)
        text.setText(row.text)
        for(edit in listOf(title,text)) {
            edit.isSaveEnabled=false
            if(android.os.Build.VERSION.SDK_INT>=26)edit.importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            edit.showSoftInputOnFocus=false
            edit.textDirection=View.TEXT_DIRECTION_FIRST_STRONG
            edit.setTextColor(colors.get(ColorType.KEY_TEXT))
            edit.setHintTextColor(colors.get(ColorType.KEY_TEXT))
            edit.setLines(if(edit===title) 1 else 4)
            edit.setOnFocusChangeListener { _,focused -> if(focused) field=edit }
            edit.setOnClickListener { field=edit }
            slot.addView(edit)
        }
        text.requestFocus()
        text.setSelection(0)
        slot.post(guard)
    }
    fun insert(value:String?) {
        if(value==null || !valid() || saving)return
        val a=field.selectionStart.coerceAtLeast(0)
        val b=field.selectionEnd.coerceAtLeast(0)
        field.text.replace(minOf(a,b),maxOf(a,b),value)
    }
    fun key(e:Event):Boolean {
        if(!valid()) { ime.closeClipEditor();return true }
        when(e.keyCode) {
            KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA, KeyCode.SYMBOL, KeyCode.NUMPAD, KeyCode.LANGUAGE_SWITCH -> return false
            KeyCode.DELETE -> {
                val pos=field.selectionStart
                if(pos>0 && pos==field.selectionEnd) field.setSelection(Character.offsetByCodePoints(field.text,pos,-1),pos)
                insert("")
            }
            KeyCode.SHIFT_ENTER -> insert("\n")
            else -> if(!e.isFunctionalKeyEvent && Character.isValidCodePoint(e.codePoint)) insert(String(Character.toChars(e.codePoint)))
        }
        return true
    }
    fun close() {
        closed=true
        scope.cancel()
        slot.removeCallbacks(guard)
        slot.removeAllViews()
        slot.visibility=View.GONE
        strip.visibility=old
    }
}

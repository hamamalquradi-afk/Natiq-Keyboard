// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.KeyguardManager
import android.content.*
import android.graphics.Color
import android.os.*
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.view.View
import android.view.inputmethod.ExtractedTextRequest
import android.widget.*
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.utils.prefs

internal object TranslationRules {
    fun direction(text:String):String? {
        val ar=text.count { it.isLetter() && it.code in 0x0600..0x06ff }
        val en=text.count { it in 'a'..'z' || it in 'A'..'Z' }
        return when { ar>en -> "aren";en>ar -> "enar";else -> null }
    }
    private fun protected(text:String)=text.filter { it.isSurrogate() || it in '☀'..'➿' || it=='\n' || it in "?!؟،,.؛;:" }
        .replace('؟','?').replace('،',',').replace('؛',';')
    fun numbers(text:String)=Regex("\\p{Nd}+").findAll(text).map { match ->
        match.value.map { Character.digit(it,10) }
    }.toList()
    fun safe(source:String,result:String)=result.isNotBlank() && result.length<=2048 &&
        numbers(source)==numbers(result) && protected(source)==protected(result) && result.none { it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
    fun edit(text:String,point:Int):String = when {
        point==KeyCode.DELETE -> if(text.isEmpty())text else text.substring(0,text.offsetByCodePoints(text.length,-1))
        !Character.isValidCodePoint(point) || (Character.isISOControl(point) && point!=10) || point in 0xd800..0xdfff -> text
        text.length+Character.charCount(point)>512 -> text
        else -> text+String(Character.toChars(point))
    }
}

/** A session owns at most one verified composing span, tied to one connection and editor. */
class TranslationPanel(private val ime:LatinIME,private val panel:LinearLayout):ServiceConnection {
    // RAM only. Reopening never replays the previous output into the host.
    companion object {
        private var lastEditor=java.lang.ref.WeakReference<android.view.inputmethod.EditorInfo>(null)
        private var until=0L
        private var saved=""
        @JvmStatic fun expireUnless(target:android.view.inputmethod.EditorInfo?) {
            if(target==null || lastEditor.get()!==target || SystemClock.elapsedRealtime()>until) {
                lastEditor.clear()
                saved=""
            }
        }
    }
    private val editor=ime.currentInputEditorInfo
    private val connection=ime.currentInputConnection
    private val handler=Handler(Looper.getMainLooper())
    private val originalStrip=(panel.parent as? View)?.findViewById<View>(R.id.strip_container)
    private val oldVisibility=originalStrip?.visibility
    private val strip=ime.translationStrip()
    private var attached=false
    private var caret=0
    private var pickedAt=-1
    private var draft=""
        set(value) { field=value; caret=value.length; pickedAt=-1 }
    private val choices=LinearLayout(ime).apply { id = R.id.natiq_translation_candidates }
    private fun replaceDraft(from:Int,to:Int,insert:String,chosen:Boolean=false) {
        if(from !in 0..to || to>draft.length || draft.length+insert.length-(to-from)>512) return
        draft=draft.replaceRange(from,to,insert)
        caret=from+insert.length
        if(chosen) pickedAt=caret
        schedule()
    }
    private fun suggestDraft() {
        choices.removeAllViews()
        (choices.parent as? HorizontalScrollView)?.scrollTo(0, 0)
        choices.layoutDirection=if(pair=="aren") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        if (choosing!=0 || draft.isBlank()) return
        val before=draft.take(caret)
        val next=pickedAt==caret && caret==draft.length
        val prefix=if(next) "" else before.takeLastWhile { it.isLetter() || it.category==CharCategory.NON_SPACING_MARK }
        val start=caret-prefix.length
        val end=caret+draft.drop(caret).takeWhile(Char::isLetter).length
        val lang=if(pair=="aren") "ar" else "en"
        val tokens=before.take(start).split(' ','،',',','\n').filter(String::isNotBlank).takeLast(3)
        val context=NgramContext(*tokens.asReversed().map { NgramContext.WordInfo(it) }.toTypedArray())
        val muted=ime.prefs().getStringSet("n5_muted",emptySet()).orEmpty()
        val options=NatiqContinuations.candidates(context,lang,prefix)+NatiqContinuations.fallback(lang,prefix)
        val snapshot = draft
        val position = caret
        options.distinctBy { it.lowercase() }.filterNot { it.lowercase() in muted }.take(50).forEach { word ->
            choices.addView(Button(ime).apply {
                isAllCaps=false
                text=word
                minWidth=0
                minimumWidth=0
                minHeight=0
                setPadding(12,0,12,0)
                isFocusable=false
                setOnClickListener {
                    if(valid() && draft == snapshot && caret == position && choosing==0 && isAttachedToWindow)
                        replaceDraft(start,end,if(next)" $word" else word,chosen=true)
                }
            })
        }
    }
    private var result=""
    private var auto=ime.prefs().getBoolean("mt_detect",false)
    private var pair=if(ime.prefs().getString("mt_pair","aren")=="enar")"enar" else "aren"
    private val pack get()=LanguagePack.packs.first { it.direction==pair }
    private var serial=0
    private var bound=false
    private var remote:Messenger?=null
    private var closed=false
    private var speech:SpeechRecognizer?=null
    private val screenOff=object:BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) { ime.endTranslation() }
    }
    private var registered=false
    private var start=-1
    private var owned=""
    private var confirmed=false
    private var manual=false
    private var choosing=0
    private var filter=""
    private var queryPending=false
    private val controls=LinearLayout(ime)
    private val source = object : TextView(ime) {
        override fun onDraw(canvas:android.graphics.Canvas) {
            super.onDraw(canvas)
            val lines=layout ?: return
            if (choosing!=0 || draft.isEmpty() || caret>text.length) return
            val x=totalPaddingLeft+lines.getPrimaryHorizontal(caret)
            val line=lines.getLineForOffset(caret)
            canvas.drawRect(x,(totalPaddingTop+lines.getLineTop(line)).toFloat(),
                x+resources.displayMetrics.density*2,(totalPaddingTop+lines.getLineBottom(line)).toFloat(),paint)
        }
        private var tappedOffset: Int? = null

        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_UP -> {
                    tappedOffset = getOffsetForPosition(event.x, event.y)
                    performClick()
                }
                android.view.MotionEvent.ACTION_CANCEL -> tappedOffset = null
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            val offset = tappedOffset ?: draft.length
            tappedOffset = null
            return moveTo(offset)
        }

        private fun moveTo(offset: Int): Boolean {
            if (!valid() || draft.isEmpty() || choosing != 0 || offset !in 0..draft.length) return false
            caret = if (offset in 1 until draft.length && draft[offset].isLowSurrogate()) offset - 1 else offset
            schedule()
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            if (draft.isNotEmpty() && choosing == 0) {
                info.setTextSelection(caret, caret)
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_SELECTION)
            }
        }

        override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
            if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_SELECTION) {
                val start = arguments?.getInt(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, -1) ?: -1
                val end = arguments?.getInt(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, -1) ?: -1
                return start == end && moveTo(start)
            }
            return super.performAccessibilityAction(action, arguments)
        }
    }.apply {
        id = R.id.natiq_translation_source
        configureLine()
        ellipsize=null
        background=android.graphics.drawable.GradientDrawable().apply {
            cornerRadius=16*resources.displayMetrics.density
            setStroke(3,Color.rgb(215,188,245))
            setColor(Color.rgb(23,19,29))
        }
        setPadding(24,10,24,10)
    }
    private val answer=TextView(ime).apply { configureLine();setTextColor(Color.rgb(160,245,218)) }
    private val status=TextView(ime).apply { configureLine();textSize=12f }
    private fun TextView.configureLine() {
        textSize=16f
        setTextColor(Color.WHITE)
        setPadding(14,4,14,6)
        maxLines=2
        ellipsize=android.text.TextUtils.TruncateAt.START
    }
    private fun action(id:Int,callback:()->Unit) {
        controls.addView(Button(ime).apply {
            setText(id)
            isAllCaps=false
            isFocusable=false
            minWidth=0
            minimumWidth=0
            setPadding(16,0,16,0)
            setOnClickListener { if(valid())callback() else ime.endTranslation() }
        })
    }
    private fun unlocked(): Boolean {
        val lock = ime.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return if (android.os.Build.VERSION.SDK_INT >= 22) !lock.isDeviceLocked else !lock.isKeyguardLocked
    }
    private fun valid() = !closed && ime.isInputViewShown && editor!=null &&
        ime.currentInputEditorInfo===editor && connection!=null && ime.currentInputConnection===connection &&
        ime.translationAllowed() && unlocked()
    private fun cursor():Int {
        val e=connection?.getExtractedText(ExtractedTextRequest().apply { hintMaxChars=4096;hintMaxLines=12 },0) ?: return -1
        if(e.selectionStart<0 || e.selectionStart!=e.selectionEnd)return -1
        return e.startOffset+e.selectionStart
    }
    fun open(excerpt:String?=null) {
        if(!valid() || !LanguagePack.supported(ime)) {
            Toast.makeText(ime,if(!valid()) R.string.mt_sensitive else R.string.nx_blocked,Toast.LENGTH_LONG).show()
            ime.endTranslation()
            return
        }
        androidx.core.content.ContextCompat.registerReceiver(ime,screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        registered=true
        expireUnless(editor)
        if(excerpt!=null) draft=excerpt else if(saved.isNotEmpty()) draft=saved
        saved=""
        start=cursor()
        manual=start<0 || draft.isNotEmpty() || !ime.prefs().getBoolean("n7_live_insert",true)
        attached=strip?.bindDraft(choices)==true
        originalStrip?.visibility=if(attached) View.VISIBLE else View.GONE
        panel.setBackgroundColor(Color.rgb(40,32,45))
        val bar=LinearLayout(ime)
        bar.addView(Button(ime).apply {
            setText(R.string.mt_close)
            isAllCaps=false
            isFocusable=false
            setOnClickListener { ime.endTranslation() }
        })
        bar.addView(HorizontalScrollView(ime).apply { addView(controls) },
            LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f))
        panel.addView(bar)
        panel.addView(source)
        panel.addView(answer)
        panel.addView(status)
        // Host suggestions carry a host InputConnection. Use a separate source-only strip.
        if(!attached) panel.addView(HorizontalScrollView(ime).apply { addView(choices) })
        panel.visibility=View.VISIBLE
        if(draft.isEmpty()) render() else schedule()
    }
    private fun render() {
        answer.text=""
        answer.visibility=View.GONE
        status.visibility=View.VISIBLE
        controls.removeAllViews()
        suggestDraft()
        if(choosing!=0) {
            action(R.string.mt_cancel) { choosing=0;render();schedule() }
            for(id in listOf(R.string.mt_ar,R.string.mt_en)) {
                val ar=id==R.string.mt_ar
                if((ime.getString(id)+if(ar)" Arabic العربية" else " English الإنجليزية").contains(filter,true))
                    action(id) { change(if(ar==(choosing==1))"aren" else "enar") }
            }
            source.text=filter.ifEmpty { ime.getString(R.string.mt_find) }
            return
        }
        val ar=pair=="aren"
        action(if(ar)R.string.mt_ar else R.string.mt_en) { choose(1) }
        action(R.string.mt_swap) { change(if(ar)"enar" else "aren") }
        action(if(ar)R.string.mt_en else R.string.mt_ar) { choose(2) }
        if(!pack.folder(ime).isDirectory)action(R.string.mt_download) { settings() }
        action(R.string.mt_models) { settings() }
        action(R.string.nr_copy) {
            if(result.isNotBlank()) {
                val clip=ClipData.newPlainText("NATIQ",result)
                if(Build.VERSION.SDK_INT>=24) clip.description.extras=PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE",true)
                }
                (ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
            }
        }
        action(R.string.mt_clear) { draft="";schedule() }
        action(R.string.mt_selected) {
            connection?.getSelectedText(0)?.takeIf { it.length in 1..512 }?.let {
                draft=it.toString();manual=true;schedule()
            }
        }
        action(R.string.mt_clipboard) {
            status.visibility=View.VISIBLE
            if(NatiqClipboardLock.isLocked(ime)) status.setText(R.string.n7_locked)
            else {
                val clip=try { (ime.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip }
                    catch (_:SecurityException) { null }
                when {
                    clip==null || clip.itemCount==0 -> status.setText(R.string.natiq_clipboard_empty)
                    ClipboardManagerCompat.getClipSensitivity(clip.description)==true -> status.setText(R.string.mt_sensitive)
                    else -> {
                        val value=clip.getItemAt(0).text
                        if(value.isNullOrBlank() || value.length>512) status.setText(R.string.mt_draft)
                        else { draft=value.toString(); schedule() }
                    }
                }
            }
        }
        if(Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ime))
            action(R.string.mt_voice) { dictate() }
        action(if(manual) R.string.n7_live else R.string.mt_manual) {
            manual=!manual
            ime.prefs().edit().putBoolean("n7_live_insert",!manual).apply()
            schedule()
        }
        renderSource()
        status.setText(if(pack.folder(ime).isDirectory)R.string.mt_ready else R.string.mt_download)
    }
    private fun renderSource() {
        source.textDirection=if(pair=="aren") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        source.text=if (draft.isEmpty()) ime.getString(R.string.mt_draft) else
            android.text.SpannableStringBuilder(draft).apply {
                if(caret<length) setSpan(android.text.style.UnderlineSpan(),caret,
                    draft.offsetByCodePoints(caret,1),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        source.post { if(!closed && choosing==0) source.bringPointIntoView(caret.coerceAtMost(source.length())) }
    }
    private fun stopSpeech() {
        val engine=speech ?: return
        speech=null
        runCatching { engine.cancel() }
        runCatching { engine.destroy() }
    }
    @androidx.annotation.RequiresApi(31)
    private fun dictate() {
        if(speech!=null) { stopSpeech();render();return }
        if(ime.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            ime.endTranslation()
            ime.openNatiqVoiceSettings()
            return
        }
        invalidate()
        try {
            val engine=SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
            speech=engine
            val request=serial
            fun current()=speech===engine && request==serial && valid()
            engine.setRecognitionListener(object:RecognitionListener {
                override fun onReadyForSpeech(params:Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB:Float) {}
                override fun onBufferReceived(buffer:ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error:Int) {
                    if(current()) { stopSpeech();status.setText(R.string.natiq_voice_unavailable) }
                }
                override fun onPartialResults(partialResults:Bundle?) {}
                override fun onEvent(eventType:Int,params:Bundle?) {}
                override fun onResults(results:Bundle?) {
                    if(!current())return
                    val phrase=results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    stopSpeech()
                    if(!phrase.isNullOrBlank()) {
                        draft=(draft+" "+phrase).trim().take(512)
                        schedule()
                    } else status.setText(R.string.natiq_voice_unavailable)
                }
            })
            status.setText(R.string.natiq_voice_listening)
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,if(pair=="aren")"ar" else "en")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        } catch(_:RuntimeException) { stopSpeech();status.setText(R.string.natiq_voice_unavailable) }
    }
    private fun settings() {
        ime.endTranslation()
        ime.startActivity(Intent(ime,TranslationModels::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private fun choose(which:Int) {
        invalidate()
        choosing=which
        filter=""
        render()
    }
    private fun change(direction:String) {
        auto=false
        pair=direction
        ime.prefs().edit().putString("mt_pair",pair).apply()
        choosing=0
        render()
        schedule()
    }
    fun back() {
        if(choosing!=0) { choosing=0; schedule() } else ime.endTranslation()
    }
    fun key(event:Event):Boolean {
        val code=event.keyCode
        if(code==KeyCode.NATIQ_LAYOUTS) { ime.endTranslation();return true }
        if(code==KeyCode.VOICE_INPUT && Build.VERSION.SDK_INT>=31 && valid() && SpeechRecognizer.isOnDeviceRecognitionAvailable(ime)) { dictate();return true }
        if(code in intArrayOf(KeyCode.SHIFT,KeyCode.CAPS_LOCK,KeyCode.SYMBOL_ALPHA,KeyCode.ALPHA,KeyCode.SYMBOL,KeyCode.NUMPAD,KeyCode.LANGUAGE_SWITCH))return false
        if(!valid()) { ime.endTranslation();return true }
        if (code==KeyCode.ARROW_UP || code==KeyCode.ARROW_DOWN) {
            val layout=source.layout ?: return true
            if (draft.isNotEmpty() && choosing==0) {
                val line=layout.getLineForOffset(caret)
                val next=(line+if(code==KeyCode.ARROW_UP) -1 else 1).coerceIn(0,layout.lineCount-1)
                if(next!=line) {
                    caret=layout.getOffsetForHorizontal(next,layout.getPrimaryHorizontal(caret))
                    renderSource()
                }
            }
            return true
        }
        val point=if(code==KeyCode.SHIFT_ENTER)10 else if(code==KeyCode.DELETE)code else if(!event.isFunctionalKeyEvent)event.codePoint else return true
        if(choosing!=0) { filter=TranslationRules.edit(filter,point);render() }
        else if (point==KeyCode.DELETE) {
            if(caret>0) replaceDraft(draft.offsetByCodePoints(caret,-1),caret,"")
        } else TranslationRules.edit("",point).takeIf { it.isNotEmpty() }?.let { replaceDraft(caret,caret,it) }
        return true
    }
    fun text(value:String?) {
        if(!valid() || choosing!=0 || value.isNullOrEmpty() || value.length+draft.length>512)return
        replaceDraft(caret,caret,value)
    }
    private fun invalidate() {
        serial++
        stopSpeech()
        handler.removeCallbacksAndMessages(null)
        queryPending=false
        result=""
    }
    private fun schedule() {
        invalidate()
        if(auto && draft.count(Char::isLetter)>=2) {
            val ar=draft.count { it.isLetter() && it.code in 0x0600..0x06ff }
            val en=draft.count { it in 'a'..'z' || it in 'A'..'Z' }
            if(kotlin.math.abs(ar-en)>=2) TranslationRules.direction(draft)?.let { pair=it }
        }
        render()
        if(draft.isBlank()) {
            if(owned.isNotEmpty() && ownsRange()) {
                connection?.setComposingText("",1)
                connection?.finishComposingText()
                owned="";confirmed=false
            }
            return
        }
        if(!pack.folder(ime).isDirectory)return
        status.setText(R.string.mt_loading)
        handler.postDelayed({
            if(valid()) {
                queryPending=true
                handler.postDelayed(timeout,45000L)
                if(remote!=null) dispatch()
                else if(!bound) {
                    bound=runCatching { ime.bindService(Intent(ime,TranslationService::class.java),this,Context.BIND_AUTO_CREATE) }.getOrDefault(false)
                    if(!bound)status.setText(R.string.mt_failed)
                }
            }
        },if(draft.last() in ".!?؟。")100L else if(draft.last().isWhitespace())165L else 340L)
    }
    private fun dispatch() {
        if(!queryPending || !valid())return
        queryPending=false
        try {
            remote?.send(Message.obtain().apply {
                what=serial
                replyTo=responses
                data=Bundle().apply { putString("pair",pair);putString("draft",draft) }
            })
        } catch(_:RemoteException) { status.setText(R.string.mt_failed) }
    }
    override fun onServiceConnected(name:ComponentName,binder:IBinder) { remote=Messenger(binder);dispatch() }
    override fun onServiceDisconnected(name:ComponentName) { remote=null;invalidate();status.setText(R.string.mt_failed) }
    private val timeout=Runnable {
        if(valid()) { invalidate();status.setText(R.string.mt_failed) }
    }
    private val responses=Messenger(Handler(Looper.getMainLooper()) { msg ->
        if(valid() && msg.what==serial) { handler.removeCallbacks(timeout);receive(msg.data.getString("output").orEmpty()) }
        true
    })
    private fun ownsRange()=confirmed && owned.isNotEmpty() && cursor()==start+owned.length &&
        connection?.getTextBeforeCursor(owned.length,0)?.toString()==owned
    private fun receive(output:String) {
        if(output.isBlank() || output.length>2048) { status.setText(R.string.mt_failed);return }
        result=output
        answer.text=output
        answer.visibility=View.VISIBLE
        val safe=TranslationRules.safe(draft,output)
        val canCompose=!manual && safe && (if(owned.isEmpty())cursor()==start else ownsRange())
        if(canCompose) {
            confirmed=false
            val prior=owned
            owned=output
            if(connection?.setComposingText(output,1)==true) {
                status.visibility=View.GONE
                return
            }
            owned=prior
        }
        manual=true
        status.text=ime.getString(if(safe)R.string.mt_manual else R.string.mt_guard)
        val button=Button(ime).apply {
            setText(R.string.mt_insert)
            setOnClickListener {
                if(!valid() || result!=output)return@setOnClickListener
                if(owned.isNotEmpty() && !ownsRange()) { ime.endTranslation();return@setOnClickListener }
                if(connection?.commitText(output,1)==true) {
                    owned=""
                    draft=""
                    ime.endTranslation()
                }
            }
        }
        controls.addView(button,1)
    }
    fun moved(a:Int,b:Int,left:Int,right:Int):Boolean {
        if(closed)return false
        if(owned.isNotEmpty() && a==b && a==start+owned.length && left==start && right==a) {
            confirmed=true
            return true
        }
        if(owned.isNotEmpty() || (start>=0 && (a!=start || b!=start))) {
            manual=true
            confirmed=false
            owned=""
            invalidate()
            status.setText(R.string.mt_manual)
            if(draft.isNotBlank() && choosing==0)schedule()
        }
        return false
    }
    fun trim() {
        if(closed || !bound)return
        invalidate()
        ime.unbindService(this)
        bound=false
        remote=null
        status.setText(R.string.mt_ready)
    }
    fun close() {
        if(closed)return
        invalidate()
        if(valid() && ownsRange())connection?.finishComposingText()
        if(editor!=null && editor===ime.currentInputEditorInfo && ime.translationAllowed() &&
            unlocked()) {
            saved=draft
            lastEditor=java.lang.ref.WeakReference(editor)
            until=SystemClock.elapsedRealtime()+90000L
        } else expireUnless(null)
        closed=true
        if(registered)ime.unregisterReceiver(screenOff)
        if(bound)ime.unbindService(this)
        remote=null
        draft=""
        owned=""
        source.text=""
        status.text=""
        panel.removeAllViews()
        panel.visibility=View.GONE
        if(attached) strip?.bindDraft(null)
        if(oldVisibility!=null)originalStrip?.visibility=oldVisibility
    }
}

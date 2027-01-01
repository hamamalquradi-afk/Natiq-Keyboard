/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.widget.HorizontalScrollView
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.view.Gravity
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.SymbolShelf
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import androidx.core.view.isGone
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private val natiqPreview = BuildConfig.NATIQ
    private var natiqScroll: HorizontalScrollView? = null
    private var pinViewport: HorizontalScrollView? = null
    private var natiqMic: ImageButton? = null
    private var natiqStatus: LinearLayout? = null
    private var natiqStatusLabel: TextView? = null
    private var meter: TextView? = null
    private var natiqStop: TextView? = null
    private var natiqRecording = false
    private var natiqStatusSequence = 0
    private var direction = 1 // 1 if LTR, -1 if RTL

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    init {
        val colors = Settings.getValues().mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = min(toolbarExpandKey.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
        toolbarExpandKey.layoutParams.height = toolbarHeight
        toolbarExpandKey.layoutParams.width = toolbarHeight // we want it square
        colors.setBackground(toolbarExpandKey, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        val mToolbarMode = if (isGone) ToolbarMode.HIDDEN else Settings.getValues().mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true)
        }

        refreshTools()
        if (!natiqPreview) toolbarContainer.doOnNextLayout {
            // set min with of the toolbar so the weight of the toolbar keys actually does something
            // todo: results in requestLayout() improperly called by android.widget.LinearLayout during layout: running second layout pass
            toolbar.minimumWidth = toolbarContainer.width
        }

        if (natiqPreview) installNatiqStrip()
        updateKeys()
    }


    private fun refreshTools() {
        val colors = Settings.getValues().mColors
        toolbar.removeAllViews()
        pinnedKeys.removeAllViews()
        // toolbar keys setup (no need to hide them any more when locked, because then suggestion strip is gone anyway
        for (key in getEnabledToolbarKeys(context.prefs())) {
            if (natiqPreview && key == ToolbarKey.VOICE) continue
            val labels = natiqPreview && context.prefs().getBoolean("nx_labels",false)
            val button = createToolbarKey(context, key, labels)
            button.layoutParams = if(labels) LinearLayout.LayoutParams(78.dpToPx(resources),LayoutParams.MATCH_PARENT)
                else toolbarKeyLayoutParams
            setupKey(button, colors)
            toolbar.addView(button)
        }
        for (pinnedKey in getPinnedToolbarKeys(context.prefs())) {
            if (natiqPreview && pinnedKey == ToolbarKey.VOICE) continue
            val button = createToolbarKey(context, pinnedKey)
            button.layoutParams = toolbarKeyLayoutParams
            setupKey(button, colors)
            pinnedKeys.addView(button)
            val pinnedKeyInToolbar = toolbar.findViewWithTag<View>(pinnedKey)
            if (pinnedKeyInToolbar != null && Settings.getValues().mQuickPinToolbarKeys)
                pinnedKeyInToolbar.background = enabledToolKeyBackground
        }
    }

    private fun installNatiqStrip() {
        val parent = suggestionsStrip.parent as LinearLayout
        parent.layoutDirection = LAYOUT_DIRECTION_LTR
        layoutDirection = LAYOUT_DIRECTION_LTR
        setPadding(0, 0, 0, 0)
        parent.setPadding(0, 0, 0, 0)
        parent.layoutTransition = null
        parent.removeView(suggestionsStrip)
        val scroll = object : HorizontalScrollView(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) natiqScrollGesture = true
                val handled = super.dispatchTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
                    natiqScrollGesture = false
                return handled
            }
        }.apply {
            isFillViewport = true
            addView(suggestionsStrip.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        // Reparent the original row; toolbar, candidate objects and callbacks remain shared.
        natiqScroll = scroll
        parent.addView(scroll, 2, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        toolbarContainer.layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        scroll.visibility = if (toolbarContainer.isVisible) GONE else VISIBLE
        parent.removeView(pinnedKeys)
        val pins = object : HorizontalScrollView(context) {
            override fun onMeasure(w: Int, h: Int) {
                val limit = min(MeasureSpec.getSize(w) / 4, 96.dpToPx(resources))
                super.onMeasure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST), h)
            }
        }
        pinViewport = pins
        pins.visibility = pinnedKeys.visibility
        pins.addView(pinnedKeys, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        parent.addView(pins, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        for (viewport in listOf(pins, toolbarContainer as HorizontalScrollView, scroll)) {
            viewport.isHorizontalScrollBarEnabled = true
            viewport.isScrollbarFadingEnabled = false
            viewport.isHorizontalFadingEdgeEnabled = true
            viewport.setFadingEdgeLength(10.dpToPx(resources))
            viewport.isSmoothScrollingEnabled = true
            viewport.setPadding(0, 0, 0, 0)
        }
        // Keep saved tools (and their tags and order) independent of system actions.
        val container = toolbarContainer as HorizontalScrollView
        container.removeView(toolbar)
        val systemRow=LinearLayout(context)
        fun tool(label:String, action:(LatinIME)->Unit) {
            systemRow.addView(TextView(context,null,R.attr.suggestionWordStyle).apply {
                text=label
                contentDescription=label
                isSingleLine=true
                gravity=Gravity.CENTER
                setTextColor(Settings.getValues().mColors.get(ColorType.KEY_TEXT))
                setPadding(10.dpToPx(resources),0,10.dpToPx(resources),0)
                minimumWidth=42.dpToPx(resources)
                setOnClickListener { (listener as? LatinIME)?.let(action) }
            },LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.MATCH_PARENT))
        }
        val symbols = context.prefs().getString("n7_toolbar_symbols","last")
        if (symbols=="first") tool(resources.getString(R.string.layout_symbols)) { SymbolShelf.show(it) }
        tool(resources.getString(R.string.nx_translation)) { it.openTranslation() }
        systemRow.addView(toolbar,LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.MATCH_PARENT))
        tool(resources.getString(R.string.n6_select)+" +") { it.adjustSelection(true) }
        tool(resources.getString(R.string.n6_select)+" −") { it.adjustSelection(false) }
        tool("W+") { it.adjustWord(true) }
        systemRow.getChildAt(systemRow.childCount-1).contentDescription=resources.getString(R.string.n7_word_expand)
        tool("W−") { it.adjustWord(false) }
        systemRow.getChildAt(systemRow.childCount-1).contentDescription=resources.getString(R.string.n7_word_reduce)
        if (symbols=="last") tool(resources.getString(R.string.layout_symbols)) { SymbolShelf.show(it) }
        tool("🌐") { (it.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showInputMethodPicker() }
        tool("⌄") { it.requestHideSelf(0) }.also { systemRow.getChildAt(systemRow.childCount-1).contentDescription=resources.getString(R.string.n7_dismiss) }
        container.addView(systemRow,FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.MATCH_PARENT))
        toolbar.minimumWidth = 0
        (toolbarExpandKey.layoutParams as LinearLayout.LayoutParams).marginStart = 0
        parent.removeView(toolbarExpandKey)
        parent.addView(toolbarExpandKey)
        val microphone = createToolbarKey(context, ToolbarKey.VOICE)
        microphone.layoutParams = LinearLayout.LayoutParams(42.dpToPx(resources), LayoutParams.MATCH_PARENT)
        setupKey(microphone, Settings.getValues().mColors)
        // Normal toolbar buttons share spare width. Only the scrolling row should
        // receive that weight when the mic is installed directly on the shell.
        (microphone.layoutParams as LinearLayout.LayoutParams).weight = 0f
        microphone.setOnLongClickListener {
            var host: Context? = context
            while (host is android.content.ContextWrapper && host !is LatinIME) {
                val next = host.baseContext
                if (host === next) break
                host = next
            }
            (host as? LatinIME)?.openNatiqVoiceSettings()
            true
        }
        microphone.minimumWidth = 0
        microphone.scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
        microphone.setPadding(0, 0, 0, 0)
        parent.addView(microphone, 0)
        natiqMic = microphone
        val tone = Settings.getValues().mColors.get(ColorType.KEY_TEXT)
        // Fixed shell actions stay reachable when the configurable toolbar is collapsed.
        fun shortcut(label:String, name:String, code:Int, position:Int) {
            parent.addView(TextView(context).apply {
                text=label
                contentDescription=name
                tag=code
                gravity=Gravity.CENTER
                setTextColor(tone)
                textSize=14f
                setOnClickListener { (listener as? LatinIME)?.onCodeInput(code,-1,-1,false) }
            },position,LinearLayout.LayoutParams(40.dpToPx(resources),LayoutParams.MATCH_PARENT))
        }
        shortcut("Ctrl","Ctrl ⋯",KeyCode.NATIQ_CTRL,parent.childCount-1)
        shortcut("☷",resources.getString(R.string.natiq_layout_menu),KeyCode.NATIQ_LAYOUTS,parent.childCount-1)
        val voiceLine = LinearLayout(context).apply {
            setPaddingRelative(10.dpToPx(resources),0,4.dpToPx(resources),0)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius=18.dpToPx(resources).toFloat()
                setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(tone,22))
            }
            gravity = Gravity.CENTER_VERTICAL
            visibility = GONE
        }
        val label = TextView(context, null, R.attr.suggestionWordStyle).apply {
            gravity = Gravity.CENTER_VERTICAL
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
            setTextColor(Settings.getValues().mColors.get(ColorType.KEY_TEXT))
        }
        val stop = TextView(context, null, R.attr.suggestionWordStyle).apply {
            setText(R.string.natiq_voice_stop)
            setTypeface(typeface,android.graphics.Typeface.BOLD)
            background=android.graphics.drawable.GradientDrawable().apply {
                cornerRadius=16.dpToPx(resources).toFloat()
                setStroke(1.dpToPx(resources),tone)
            }
            gravity = Gravity.CENTER
            minWidth = 48.dpToPx(resources)
            setTextColor(Settings.getValues().mColors.get(ColorType.KEY_TEXT))
            setOnClickListener {
                if (::listener.isInitialized) listener.onCodeInput(
                    KeyCode.VOICE_INPUT, Constants.SUGGESTION_STRIP_COORDINATE,
                    Constants.SUGGESTION_STRIP_COORDINATE, false
                )
            }
        }
        meter = TextView(context).apply {
            setTextColor(tone)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            gravity=Gravity.CENTER
            isSingleLine=true
        }
        voiceLine.addView(meter,LinearLayout.LayoutParams(54.dpToPx(resources),LayoutParams.MATCH_PARENT))
        voiceLine.addView(label, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        voiceLine.addView(stop, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        parent.addView(voiceLine, 1, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        natiqStatus = voiceLine
        natiqStatusLabel = label
        natiqStop = stop
        toolbarExpandKey.setOnLongClickListener {
            if (!natiqRecording) showNatiqCandidateLimit()
            true
        }
    }

    private var natiqVisibleWordCount = 0
    private var natiqRowRevision = 0L
    private var natiqScrollGesture = false
    private val natiqLowMemory by lazy {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    }

    private fun showNatiqCandidateLimit() {
        val popup = PopupMenu(context, toolbarExpandKey)
        val selected = context.prefs().getInt(NATIQ_CANDIDATE_LIMIT, 0)
        popup.menu.add(1, 1000, 0, resources.getString(R.string.natiq_candidates_shown, natiqVisibleWordCount))
            .isEnabled = false
        NATIQ_EXTENDED_CHOICES.forEach { limit ->
            popup.menu.add(0, limit + 1, 0,
                if (limit == 0) resources.getString(R.string.natiq_candidates_auto) else
                    resources.getString(R.string.natiq_candidates_count, limit)).isChecked = selected == limit
        }
        popup.menu.setGroupCheckable(0, true, true)
        popup.menu.findItem(selected + 1)?.isChecked = true
        popup.setOnMenuItemClickListener {
            context.prefs().edit().putInt(NATIQ_CANDIDATE_LIMIT, it.itemId - 1).apply()
            if (!isExternalSuggestionVisible) rebuildNatiqCandidates(natiqDistanceFromStart())
            true
        }
        popup.show()
    }

    fun setNatiqLevel(language: String, level: Int) {
        if (!natiqRecording || !isShown) return
        val bars = if (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())
            "▂▄▆█".take(level/25) else ""
        val label = language.uppercase(java.util.Locale.ROOT)+" "+bars
        if (meter?.text != label) meter?.text=label
    }

    fun setNatiqVoiceStatus(active: Boolean, message: Int) {
        if (!natiqPreview) return
        val sequence = ++natiqStatusSequence
        natiqRecording = active
        meter?.text=""
        meter?.isVisible=active
        natiqMic?.isActivated = active
        natiqMic?.setColorFilter(if (active) Settings.getValues().mColors.get(ColorType.KEY_TEXT)
            else Settings.getValues().mColors.get(ColorType.TOOL_BAR_KEY))
        if (message != 0) natiqStatusLabel?.setText(message)
        val showMessage = active || message != 0
        natiqStatus?.isVisible = showMessage
        natiqStop?.isVisible = active
        if (showMessage) {
            toolbarContainer.isVisible = false
            pinViewport?.isVisible = false
            pinnedKeys.isVisible = false
            natiqScroll?.isVisible = false
        } else {
            setToolbarVisibility(false)
        }
        if (!active && message != 0) {
            postDelayed({ if (sequence == natiqStatusSequence) setNatiqVoiceStatus(false, 0) }, 1800)
        }
    }

    private fun natiqDistanceFromStart(): Int {
        val scroll = natiqScroll ?: return 0
        val max = (suggestionsStrip.width - scroll.width).coerceAtLeast(0)
        return (if (suggestionsStrip.layoutDirection == LAYOUT_DIRECTION_RTL)
            max - scroll.scrollX else scroll.scrollX).coerceIn(0, max)
    }

    private fun rebuildNatiqCandidates(distanceFromStart: Int) {
        suggestionsStrip.removeAllViews()
        val cap = natiqCandidateLimit(context.prefs().getInt(NATIQ_CANDIDATE_LIMIT, 0),
            SuggestedWords.MAX_SUGGESTIONS, natiqLowMemory)
        val unique = hashSetOf<String>()
        val pad = 6.dpToPx(resources)
        val colors = Settings.getValues().mColors
        var visible = 0
        for (i in 0 until suggestedWords.size()) {
            if (visible >= cap || visible >= wordViews.size) break
            val label = suggestedWords.getLabel(i)
            if (label.isEmpty() || !unique.add(label.toString())) continue
            val word = wordViews[visible++]
            word.paint.isFakeBoldText = suggestedWords.getInfo(i).isKindOf(SuggestedWordInfo.KIND_TYPED)
            word.maxWidth = Int.MAX_VALUE
            word.minWidth = 0
            word.text = label
            word.contentDescription = label
            word.tag = i
            word.isSingleLine = true
            word.setPadding(pad, 0, pad, 0)
            word.gravity = Gravity.CENTER
            word.setTextColor(colors.get(if (suggestedWords.mWillAutoCorrect &&
                i == SuggestedWords.INDEX_OF_AUTO_CORRECTION) ColorType.SUGGESTION_AUTO_CORRECT
                else ColorType.SUGGESTED_WORD))
            suggestionsStrip.addView(word, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        natiqVisibleWordCount = visible
        val revision = ++natiqRowRevision
        natiqScroll?.doOnNextLayout { view ->
            if (natiqRowRevision == revision && !natiqScrollGesture && !isExternalSuggestionVisible) {
                view.scrollTo(natiqCandidateScrollX(suggestionsStrip.width - view.width,
                    distanceFromStart, suggestionsStrip.layoutDirection == LAYOUT_DIRECTION_RTL), 0)
            }
        }
    }

    private lateinit var listener: Listener
    private var suggestedWords = SuggestedWords.getEmptyInstance()
    private var startIndexOfMoreSuggestions = 0
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val dx = me.x - down.x

                if (Settings.getValues().mToolbarSwipeDownToHide && dy > 50.dpToPx(resources) && abs(dy) > abs(dx)) {
                    listener.onSwipeDownOnToolbar()
                    return true
                }

                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = if (natiqPreview) LAYOUT_DIRECTION_LTR else newLayoutDirection
        if (natiqPreview) {
            // The outer Preview row stays LTR to anchor its microphone and expand controls.
            // Keep the actual tools and pins aligned with the configured toolbar direction.
            toolbarContainer.layoutDirection = newLayoutDirection
            toolbar.layoutDirection = newLayoutDirection
            pinViewport?.layoutDirection = newLayoutDirection
            pinnedKeys.layoutDirection = newLayoutDirection
        }
        // The toolbar follows its preference; prediction order follows the typing language.
        val candidateDirection = if (natiqPreview) {
            if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
        } else newLayoutDirection
        suggestionsStrip.layoutDirection = candidateDirection
        // Keep a single physical scroll origin. The row mirrors its children and
        // natiqCandidateScrollX already maps the logical start to the right edge.
        natiqScroll?.layoutDirection = LAYOUT_DIRECTION_LTR
    }

    private var draftRow: LinearLayout? = null
    private var restoreMic=false
    fun bindDraft(row:LinearLayout?):Boolean {
        val scroll=natiqScroll ?: return false
        if (row===draftRow) return true
        if (row!=null) {
            restoreMic=natiqMic?.isVisible==true
            setToolbarVisibility(false)
            scroll.removeView(suggestionsStrip)
            scroll.addView(row,FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            draftRow=row
            natiqMic?.isVisible=android.os.Build.VERSION.SDK_INT>=31 && android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            pinViewport?.isVisible=false
            toolbarExpandKey.isVisible=false
            scroll.isVisible=true
        } else {
            scroll.removeView(draftRow)
            draftRow=null
            scroll.addView(suggestionsStrip,FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            natiqMic?.isVisible=restoreMic
            toolbarExpandKey.isVisible=Settings.getValues().mToolbarMode==ToolbarMode.EXPANDABLE
            setToolbarVisibility(false)
        }
        scroll.scrollTo(0,0)
        return true
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        if (draftRow!=null) return
        if (natiqPreview && natiqStatus?.isVisible == true) return
        natiqScroll?.isVisible = !toolbarVisible
        pinViewport?.isVisible = !toolbarVisible
        pinnedKeys.isVisible = !toolbarVisible
        suggestionsStrip.isVisible = !toolbarVisible
        toolbarContainer.isVisible = toolbarVisible

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = suggestionsStrip.visibility
            }
        }

        toolbarExpandKey.scaleX = (if (toolbarVisible) -1f else 1f) * direction
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        if (draftRow!=null) return
        val previousTyped = suggestedWords.typedWordInfoOrNull?.mWord
        val keepScroll = natiqPreview && !isExternalSuggestionVisible && !previousTyped.isNullOrEmpty() &&
            previousTyped == suggestions.typedWordInfoOrNull?.mWord &&
            suggestedWords.mInputStyle == suggestions.mInputStyle &&
            isRtlLanguage == (suggestionsStrip.layoutDirection == LAYOUT_DIRECTION_RTL)
        val distanceFromStart = if (keepScroll) natiqDistanceFromStart() else 0
        clear()
        setRtl(isRtlLanguage)
        suggestedWords = suggestions
        if (natiqPreview) {
            rebuildNatiqCandidates(distanceFromStart)
            startIndexOfMoreSuggestions = suggestions.size()
        } else {
            startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
                context, suggestedWords, suggestionsStrip, this
            )
        }
        isExternalSuggestionVisible = false
        updateKeys()
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        clear()
        isExternalSuggestionVisible = true

        if (addCloseButton) {
            val wrapper = LinearLayout(context)
            suggestionsStrip.doOnNextLayout {
                wrapper.layoutParams = LinearLayout.LayoutParams(suggestionsStrip.width - 30.dpToPx(resources), LayoutParams.MATCH_PARENT)
            }
            wrapper.addView(view)
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.addView(view)
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // overrides: necessarily public, but not used from outside

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (natiqPreview && (key == "nx_labels" || key == Settings.PREF_PINNED_TOOLBAR_KEYS || key == Settings.PREF_TOOLBAR_KEYS)) {
            // A quick-pin click already updates the current row. Reconcile only after
            // its listener finishes, including when a settings screen wrote the order.
            if (isAttachedToWindow) post { refreshTools(); updateKeys() }
            else { refreshTools(); updateKeys() }
        }
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE)
            GlobalScope.launch { delay(10); withContext(Dispatchers.Main) { updateKeys() } }
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            suggestionsStrip.visibility = visibility
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dismissMoreSuggestionsPanel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        if (natiqPreview) return super.onInterceptTouchEvent(motionEvent)
        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        if (natiqPreview) return super.onTouchEvent(motionEvent)
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        val tag = view.tag
        if (tag is ToolbarKey) {
            onClickToolbarKey(view) { listener.onCodeInput(it, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false) }
            return
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view === toolbarExpandKey) {
            setToolbarVisibility(toolbarContainer.visibility != VISIBLE)
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size()) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    private fun onLongClickToolbarKey(view: View) {
        val tag = view.tag as? ToolbarKey ?: return
        if (!Settings.getValues().mQuickPinToolbarKeys || view.parent === pinnedKeys) {
            onLongClickToolbarKey(view) { code, isRepeat -> listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, isRepeat) }
        } else if (view.parent === toolbar) {
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val pinnedKeyView = pinnedKeys.findViewWithTag<View>(tag)
            if (pinnedKeyView == null) {
                addKeyToPinnedKeys(tag)
                toolbar.findViewWithTag<View>(tag).background = enabledToolKeyBackground
                addPinnedKey(context.prefs(), tag)
            } else {
                removePinnedKey(context.prefs(), tag)
                toolbar.findViewWithTag<View>(tag).background = defaultToolbarBackground.constantState?.newDrawable(resources)
                pinnedKeys.removeView(pinnedKeyView)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        if (natiqPreview) {
            val index = wordView.tag as? Int ?: return false
            if (index !in 0 until suggestedWords.size() ||
                suggestedWords.getInfo(index).isKindOf(SuggestedWordInfo.KIND_TYPED)) return false
            return android.widget.PopupMenu(context, wordView).apply {
                menu.add(context.getString(android.R.string.cancel))
                val original = wordView.text.toString()
                menu.add(context.getString(R.string.n6_mute) + " · " + original).setOnMenuItemClickListener {
                    if (wordView.tag == index && index < suggestedWords.size() &&
                        suggestedWords.getLabel(index).toString() == original && wordView.text.toString() == original) removeSuggestion(wordView)
                    true
                }
                show()
            }.let { true }
        }
        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            val type = suggestedWords.getInfo(index).mSourceDict
            if (type == Dictionary.DICTIONARY_USER_TYPED || type == Dictionary.DICTIONARY_HARDCODED)
                showIcon = false
        }
        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)!!
            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            val w = icon.intrinsicWidth
            val h = icon.intrinsicHeight
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END
            val downOk = AtomicBoolean(false)
            wordView.setOnTouchListener { _, motionEvent ->
                if (motionEvent.action == MotionEvent.ACTION_UP && downOk.get()) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        removeSuggestion(wordView)
                        wordView.cancelLongPress()
                        wordView.isPressed = false
                        return@setOnTouchListener true
                    }
                } else if (motionEvent.action == MotionEvent.ACTION_DOWN) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        downOk.set(true)
                    }
                }
                false
            }
        }
        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(): Boolean {
        if (natiqPreview) return false
        if (suggestedWords.size() <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        if (index >= suggestedWords.size()) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        val text = info.mSourceDict.mDictType + ":" + info.mSourceDict.mLocale
        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val word = wordView.text.toString()
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val suggestedWordInfos = ArrayList<SuggestedWordInfo>()
        for (i in 0..<suggestedWords.size()) {
            val info = suggestedWords.getInfo(i)
            if (info.word != word) suggestedWordInfos.add(info)
        }
        suggestedWords.mRawSuggestions?.removeFirst { it.word == word }

        val newSuggestedWords = SuggestedWords(
            suggestedWordInfos, suggestedWords.mRawSuggestions, suggestedWords.typedWordInfo, suggestedWords.mTypedWordValid,
            suggestedWords.mWillAutoCorrect, suggestedWords.mIsObsoleteSuggestions, suggestedWords.mInputStyle, suggestedWords.mSequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

    private fun clear() {
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            suggestionsStrip.isVisible = true
        dismissMoreSuggestionsPanel()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        val show = Settings.getValues().mShowsVoiceInputKey
        if (natiqPreview) {
            natiqMic?.isVisible = show && !Settings.getValues().mIncognitoModeEnabled
            toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = false
            pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = false
            return
        }
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
    }

    private fun updateKeys() {
        if (draftRow!=null) return
        updateVoiceKey()
        val settingsValues = Settings.getValues()

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        if (settingsValues.mIncognitoModeEnabled) {
            toolbarExpandKey.setImageDrawable(incognitoIcon)
            toolbarExpandKey.isVisible = true
        } else {
            toolbarExpandKey.setImageDrawable(toolbarArrowIcon)
            toolbarExpandKey.isVisible = toolbarIsExpandable
        }

        toolbarExpandKey.setOnClickListener(if (!toolbarIsExpandable) null else this)
        pinnedKeys.visibility = if (natiqStatus?.isVisible == true) GONE else suggestionsStrip.visibility
        pinViewport?.visibility = pinnedKeys.visibility
        isExternalSuggestionVisible = false
    }

    private fun addKeyToPinnedKeys(pinnedKey: ToolbarKey) {
        val original = toolbar.findViewWithTag<ImageButton>(pinnedKey) ?: return
        // copy the original key to a new ImageButton
        val copy = ImageButton(context, null, R.attr.suggestionWordStyle)
        copy.tag = pinnedKey
        copy.scaleType = original.scaleType
        copy.scaleX = original.scaleX
        copy.scaleY = original.scaleY
        copy.contentDescription = original.contentDescription
        copy.setImageDrawable(original.drawable)
        copy.layoutParams = original.layoutParams
        copy.isActivated = original.isActivated
        setupKey(copy, Settings.getValues().mColors)
        pinnedKeys.addView(copy)
    }

    private fun setupKey(view: ImageButton, colors: Colors) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        (view.layoutParams as LinearLayout.LayoutParams).weight = 1f
        colors.setColor(view, ColorType.TOOL_BAR_KEY)
        colors.setBackground(view, ColorType.STRIP_BACKGROUND)
    }

    companion object {
        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}

internal const val NATIQ_CANDIDATE_LIMIT = "natiq_preview_candidate_limit"
// Keep the Preview's saved 30 option while adding all required compact counts.
internal val NATIQ_CANDIDATE_CHOICES = listOf(0) + (3..10) + listOf(20, 30, 50)
internal val NATIQ_EXTENDED_CHOICES = (NATIQ_CANDIDATE_CHOICES + listOf(15,40)).sorted()

internal fun natiqCandidateLimit(setting: Int, available: Int, lowMemory: Boolean = false): Int =
    min(available.coerceIn(0, 50), when (setting) {
        in 3..10, 15, 20, 30, 40, 50 -> setting
        else -> if (lowMemory) 30 else 50
    })


internal fun natiqCandidateScrollX(maxScroll: Int, distanceFromStart: Int, rtl: Boolean): Int {
    val max = maxScroll.coerceAtLeast(0)
    val distance = distanceFromStart.coerceIn(0, max)
    return if (rtl) max - distance else distance
}

// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.database.parseProtectedClipboardFilename
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import helium314.keyboard.latin.settings.Settings

class ClipboardAdapter(
       val clipboardLayoutParams: ClipboardLayoutParams,
       val keyEventListener: OnKeyEventListener
) : RecyclerView.Adapter<ClipboardAdapter.ViewHolder>() {

    private val thumbnailScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val thumbnailSlots = Semaphore(1)
    private val attachedHolders = mutableSetOf<ViewHolder>()
    private var showProtectedThumbnails = true

    internal fun setThumbnailWindowVisible(visible: Boolean) {
        if (!visible) preview?.dismiss()
        showProtectedThumbnails = visible
        if (visible) attachedHolders.forEach { it.startProtectedThumbnail() }
        else attachedHolders.forEach { it.clearProtectedThumbnail() }
    }

    var clipboardHistoryManager: ClipboardHistoryManager? = null
    internal var category=0
    private var preview: android.widget.PopupWindow?=null
    private fun previewImage(anchor:View, entry:ClipboardHistoryEntry) {
        val manager=clipboardHistoryManager ?: return
        val image=ImageView(anchor.context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            contentDescription=context.getString(R.string.n4_expand)
            scaleType=ImageView.ScaleType.FIT_CENTER
        }
        val root=anchor.rootView
        preview?.dismiss()
        val window=android.widget.PopupWindow(image,root.width,root.height,true)
        window.isOutsideTouchable=true
        image.setOnClickListener { window.dismiss() }
        preview=window
        window.showAtLocation(root,android.view.Gravity.CENTER,0,0)
        val job=thumbnailScope.launch {
            val bitmap=withContext(Dispatchers.IO) {
                manager.loadProtectedThumbnail(entry,1024,{ isActive },full=true)
            }
            if (bitmap!=null && window.isShowing && showProtectedThumbnails && manager.canShowProtectedThumbnail(entry))
                image.setImageBitmap(bitmap)
            else window.dismiss()
        }
        window.setOnDismissListener {
            job.cancel()
            image.setImageDrawable(null)
            if (preview===window) preview=null
        }
    }

    internal var visibleEntries = emptyList<ClipboardHistoryEntry>()
        private set

    // Item count and binding must read the same main-thread generation, even
    // when a background database change has not reached its UI callback yet.
    @SuppressLint("NotifyDataSetChanged")
    internal fun refreshPreviewHistory() {
        val manager=clipboardHistoryManager
        visibleEntries = manager?.visibleHistorySnapshot().orEmpty().filter { entry ->
            when(category) {
                1 -> entry.filename==null
                2 -> entry.mimeTypes?.any { it.startsWith("image/") }==true
                3 -> entry.filename!=null && manager?.isShot(entry.id)==true
                4 -> entry.isPinned
                5 -> manager?.favorite(entry.id)==true
                else -> true
            }
        }
        notifyDataSetChanged()
    }

    internal fun clearPreviewHistory() {
        preview?.dismiss()
        visibleEntries = emptyList()
    }

    var pinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.clipboard_entry_key, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.setContent(getItem(position))
    }

    override fun onViewAttachedToWindow(holder: ViewHolder) {
        super.onViewAttachedToWindow(holder)
        attachedHolders.add(holder)
        holder.startProtectedThumbnail()
    }

    override fun onViewDetachedFromWindow(holder: ViewHolder) {
        attachedHolders.remove(holder)
        holder.clearProtectedThumbnail()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        attachedHolders.remove(holder)
        holder.setContent(null)
        super.onViewRecycled(holder)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        setThumbnailWindowVisible(false)
        attachedHolders.clear()
        thumbnailScope.coroutineContext.cancelChildren()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    private fun getItem(position: Int) = if (BuildConfig.NATIQ) {
        visibleEntries.getOrNull(position)?.let { clipboardHistoryManager?.getHistoryEntryContent(it) }
    } else clipboardHistoryManager?.getHistoryEntry(position)

    override fun getItemCount() = if (BuildConfig.NATIQ) visibleEntries.size
        else clipboardHistoryManager?.getHistorySize() ?: 0

    inner class ViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val star=TextView(view.context).apply {
            text="★"
            setTextColor(itemTextColor)
            visibility=View.GONE
            contentDescription=context.getString(R.string.natiq_ui_favorites)
            (view as ViewGroup).addView(this,0,ViewGroup.LayoutParams(-2,-2))
        }
        private val pinnedIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView

        init {
            view.apply {
                setOnClickListener(this@ViewHolder)
                setOnTouchListener(this@ViewHolder)
                setOnLongClickListener(this@ViewHolder)
                setBackgroundResource(itemBackgroundId)
                isHapticFeedbackEnabled = false
            }
            Settings.getValues().mColors.setBackground(view, ColorType.KEY_BACKGROUND)
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.GONE
                setImageResource(pinnedIconResId)
            }
            contentTextView = view.findViewById<TextView>(R.id.clipboard_entry_text_content).apply {
                typeface = itemTypeFace
                setTextColor(itemTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize)
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            clipboardLayoutParams.setItemProperties(view)
            val colors = Settings.getValues().mColors
            colors.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
        }

        var boundEntry: ClipboardHistoryEntry? = null
            private set

        private var thumbnailJob: Job? = null

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            clearProtectedThumbnail()
            val isProtected = parseProtectedClipboardFilename(historyEntry?.filename) != null
            val next = historyEntry?.takeUnless {
                isProtected && clipboardHistoryManager?.canShowProtectedThumbnail(it) != true
            }
            if (next !== boundEntry) {
                contentTextView.maxLines=4
                // Discard a queued click or long press if this view was rebound.
                itemView.cancelPendingInputEvents()
                itemView.isPressed = false
            }
            boundEntry = next
            // An on-screen thumbnail replaces its text label; keep the image tile named for TalkBack.
            itemView.contentDescription = if (next?.filename != null &&
                next.mimeTypes?.any { it.startsWith("image/") } == true)
                itemView.context.getString(R.string.natiq_saved_clipboard_image) else null
            if (boundEntry == null || historyEntry == null) {
                contentTextView.text = null
                contentImageView.setImageDrawable(null)
                return
            }
            if (historyEntry.filename != null) {
                historyEntry.setImageAndDescription(contentImageView, contentTextView)
            } else {
                contentTextView.maxLines=4
                contentTextView.text = historyEntry.title.let { if(it.isEmpty()) "" else it+"\n" }+historyEntry.text.orEmpty().take(1000) // truncate displayed text for performance reasons
            }
            star.visibility=if(clipboardHistoryManager?.favorite(historyEntry.id)==true) View.VISIBLE else View.GONE
            contentTextView.textDirection=View.TEXT_DIRECTION_FIRST_STRONG
            contentImageView.maxHeight=(104*itemView.resources.displayMetrics.density).toInt()
            pinnedIconView.visibility = if (historyEntry.isPinned) View.VISIBLE else View.GONE
            contentImageView.visibility = if (historyEntry.filename != null) View.VISIBLE else View.GONE
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            if (itemView.isAttachedToWindow) startProtectedThumbnail()
        }

        fun startProtectedThumbnail() {
            val entry = boundEntry ?: return
            if (!showProtectedThumbnails || thumbnailJob != null || !itemView.isShown ||
                itemView.windowVisibility != View.VISIBLE || parseProtectedClipboardFilename(entry.filename) == null) return
            val manager = clipboardHistoryManager ?: return
            if (!manager.canShowProtectedThumbnail(entry)) {
                clearProtectedThumbnail()
                return
            }
            entry.setImageAndDescription(contentImageView, contentTextView)
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            val target = minOf(320, itemView.resources.displayMetrics.widthPixels / 2)
            thumbnailJob = thumbnailScope.launch {
                var undisplayed: Bitmap? = null
                try {
                    withContext(Dispatchers.IO) {
                        thumbnailSlots.withPermit {
                            undisplayed = manager.loadProtectedThumbnail(entry, target, { isActive })
                        }
                    }
                    val bitmap = undisplayed ?: return@launch
                    if (!isActive || !showProtectedThumbnails || boundEntry !== entry || clipboardHistoryManager !== manager ||
                        !itemView.isAttachedToWindow || !itemView.isShown ||
                        itemView.windowVisibility != View.VISIBLE || !manager.canShowProtectedThumbnail(entry)) return@launch
                    contentImageView.clearColorFilter()
                    contentImageView.setImageBitmap(bitmap)
                    undisplayed = null // View owns this bitmap; never recycle it while it can be drawn.
                    contentTextView.text = null
                    contentTextView.visibility = View.GONE
                } finally {
                    undisplayed?.recycle()
                }
            }
        }

        fun clearProtectedThumbnail() {
            thumbnailJob?.cancel()
            thumbnailJob = null
            if (parseProtectedClipboardFilename(boundEntry?.filename) != null) {
                contentImageView.setImageDrawable(null)
                contentTextView.text = null
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (boundEntry != null) keyEventListener.onKeyDown()
            }
            return false
        }

        override fun onClick(view: View) {
            boundEntry?.let(keyEventListener::onKeyUp)
        }

        override fun onLongClick(view: View): Boolean {
            val entry=boundEntry ?: return false
            if (!BuildConfig.NATIQ) {
                clipboardHistoryManager?.toggleClipPinned(entry)
            } else android.widget.PopupMenu(view.context,view).apply {
                if(parseProtectedClipboardFilename(entry.filename)!=null) menu.add(0,7,0,R.string.n4_expand)
                menu.add(0,1,0,if(entry.isPinned) R.string.nx_unpin else R.string.nx_pin)
                if(parseProtectedClipboardFilename(entry.filename)!=null) menu.add(0,2,1,R.string.nx_share_image)
                menu.add(0,3,2,if(clipboardHistoryManager?.favorite(entry.id)==true) R.string.n4_unstar else R.string.n4_star)
                if(!entry.isPinned)menu.add(0,4,3,R.string.mt_delete)
                if(entry.filename==null) menu.add(0,5,4,R.string.n4_expand)
                if(entry.filename==null) menu.add(0,6,5,R.string.natiq_clipboard_edit)
                setOnMenuItemClickListener { action ->
                    if(boundEntry!==entry || clipboardHistoryManager?.getHistoryEntryContent(entry)==null) return@setOnMenuItemClickListener false
                    when(action.itemId) {
                        1 -> clipboardHistoryManager?.toggleClipPinned(entry)
                        7 -> previewImage(view,entry)
                        2 -> clipboardHistoryManager?.shareImage(entry)
                        3 -> clipboardHistoryManager?.toggleStar(entry)
                        4 -> clipboardHistoryManager?.removeEntry(entry)
                        6 -> clipboardHistoryManager?.openEditor(entry,visibleEntries)
                        5 -> {
                            if (contentTextView.maxLines==4) {
                                contentTextView.text=entry.title.let { if(it.isEmpty()) "" else it+"\n" }+entry.text.orEmpty()
                                contentTextView.maxLines=Int.MAX_VALUE
                            } else setContent(entry)
                        }
                    }
                    true
                }
                show()
            }
            return true
        }
    }
}

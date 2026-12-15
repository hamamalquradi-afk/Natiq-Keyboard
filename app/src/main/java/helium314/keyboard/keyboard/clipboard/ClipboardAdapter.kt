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
        showProtectedThumbnails = visible
        if (visible) attachedHolders.forEach { it.startProtectedThumbnail() }
        else attachedHolders.forEach { it.clearProtectedThumbnail() }
    }

    var clipboardHistoryManager: ClipboardHistoryManager? = null
    private var visibleEntries = emptyList<ClipboardHistoryEntry>()

    // Item count and binding must read the same main-thread generation, even
    // when a background database change has not reached its UI callback yet.
    @SuppressLint("NotifyDataSetChanged")
    internal fun refreshPreviewHistory() {
        visibleEntries = clipboardHistoryManager?.visibleHistorySnapshot().orEmpty()
        notifyDataSetChanged()
    }

    internal fun clearPreviewHistory() {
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
                contentTextView.text = historyEntry.text?.take(1000) // truncate displayed text for performance reasons
            }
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
                            undisplayed = manager.loadProtectedThumbnail(entry, target) { isActive }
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
            if (parseProtectedClipboardFilename(entry.filename)==null) {
                clipboardHistoryManager?.toggleClipPinned(entry)
            } else android.widget.PopupMenu(view.context,view).apply {
                menu.add(0,1,0,if(entry.isPinned) R.string.nx_unpin else R.string.nx_pin)
                menu.add(0,2,1,R.string.nx_share_image)
                setOnMenuItemClickListener { action ->
                    if (action.itemId==2) clipboardHistoryManager?.shareImage(entry)
                    else clipboardHistoryManager?.toggleClipPinned(entry)
                    true
                }
                show()
            }
            return true
        }
    }
}

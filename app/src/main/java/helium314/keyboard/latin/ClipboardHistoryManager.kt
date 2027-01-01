// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.clipboard.decodeProtectedClipboardThumbnail
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isValidNumber
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.isClipboardImageMime
import helium314.keyboard.latin.database.protectedClipboardUriId
import helium314.keyboard.latin.database.parseProtectedClipboardFilename
import helium314.keyboard.latin.databinding.ClipboardSuggestionBinding
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ClipboardHistoryManager(
        private val latinIME: LatinIME
) : ClipboardManager.OnPrimaryClipChangedListener {

    private lateinit var clipboardManager: ClipboardManager
    private var clipboardSuggestionView: View? = null
    private val clipboardDao: ClipboardDao? get() = ClipboardDao.getInstance(latinIME)
    private var historyListener: ClipboardDao.Listener? = null
    private var tempPrimaryClip = false
    private val captureSlots = java.util.concurrent.Semaphore(8)
    private val captures = Dispatchers.IO.limitedParallelism(2)
    private val persistence = kotlinx.coroutines.sync.Mutex()
    private var mediaMigration: Job? = null
    private val accessScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    internal enum class HistoryState { LOADING, READY, EMPTY, LOCKED, UNAVAILABLE, RETRY }
    internal fun historyState(): HistoryState {
        if (locked()) return HistoryState.LOCKED
        if (Build.VERSION.SDK_INT >= 24 && latinIME.getSystemService(android.os.UserManager::class.java)?.isUserUnlocked != true)
            return HistoryState.UNAVAILABLE
        val dao = clipboardDao ?: return if (ClipboardDao.waitingForRetry()) HistoryState.RETRY else HistoryState.LOADING
        return if (dao.count() == 0) HistoryState.EMPTY else HistoryState.READY
    }

    private fun locked() = NatiqClipboardLock.isLocked(latinIME)

    fun onCreate() {
        clipboardManager = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(this)
        ClipboardDao.getInstance(latinIME)
        if (BuildConfig.NATIQ) accessScope.launch {
            ClipboardDao.availability.collect { ready ->
                if (ready != null) {
                    ready.listener = historyListener
                    historyListener?.onClipsReset()
                    migrateProtectedHistory(ready)
                }
            }
        }
        if (BuildConfig.NATIQ) accessScope.launch {
            NatiqClipboardLock.changes.collect {
                if (locked()) {
                    pendingCopy++
                    removeClipboardSuggestion()
                    val switcher = KeyboardSwitcher.getInstance()
                    if (switcher.isShowingClipboardHistory) switcher.resetKeyboardStateToAlphabet()
                } else {
                    clipboardDao?.let(::migrateProtectedHistory)
                }
            }
        }
        // In Preview, capture new copy events, not a stale clip after restart or a history clear.
        if (!BuildConfig.NATIQ && latinIME.mSettings.current.mClipboardHistoryEnabled)
            fetchPrimaryClip()
    }

    private fun migrateProtectedHistory(dao: ClipboardDao) {
        if (Build.VERSION.SDK_INT < 26 || locked() || mediaMigration?.isActive == true) return
        mediaMigration = accessScope.launch(Dispatchers.IO) {
            try {
                dao.migrateLegacyImages(ClipboardDao.clipFilesDir) { isActive && !locked() }
            } catch (_: Exception) {
                Log.w(TAG, "Legacy clipboard migration unavailable")
            }
        }
    }

    fun onDestroy() {
        historyListener?.let(::detachHistoryListener)
        accessScope.cancel()
        clipboardManager.removePrimaryClipChangedListener(this)
    }

    private var pendingCopy=0L
    override fun onPrimaryClipChanged() {
        pendingCopy++
        // Make sure we read clipboard content only if history settings is set
        if (latinIME.mSettings.current.mClipboardHistoryEnabled) {
            fetchPrimaryClip()
            dontShowCurrentSuggestion = false
        }
    }

    // todo for later
    //  setting whether to store sensitive clip data?
    //  care about other clip items than first?
    private fun fetchPrimaryClip() {
        if (tempPrimaryClip || locked()) return // avoid updating protected history
        if (BuildConfig.NATIQ
            && !canCaptureNatiqClipboard(latinIME.currentInputEditorInfo, latinIME.mSettings.current.mIncognitoModeEnabled,
                latinIME.mSettings.current.mInputAttributes.mIsPasswordField)) return
        val clipData = clipboardManager.primaryClip ?: return
        if (clipData.itemCount == 0) return
        val clipItem = clipData.getItemAt(0) ?: return
        val description = clipData.description ?: return
        if (BuildConfig.NATIQ &&
            ClipboardManagerCompat.getClipSensitivity(description) == true) return
        val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)

        if (BuildConfig.NATIQ && description.hasMimeType("image/*")) {
            val sources = imageSources(clipData)
            if (Build.VERSION.SDK_INT >= 26) sources.forEach { captureProtectedImage(it,timeStamp,description) }
            if (sources.isNotEmpty() && clipItem.text.isNullOrEmpty()) return
        }
        if (description.hasMimeType("text/*")) {
            val content = clipItem.coerceToText(latinIME)
            if (TextUtils.isEmpty(content)) return
            try {
                val ready=clipboardDao
                if (ready!=null) ready.addClip(timeStamp, false, content.toString())
                else if (BuildConfig.NATIQ) {
                    // Wait only for the current editor and copy. Never replay an old
                    // clipboard across a lock, a new session or a newer primary clip.
                    val info=latinIME.currentInputEditorInfo
                    val ticket=++pendingCopy
                    accessScope.launch {
                        repeat(32) {
                            kotlinx.coroutines.delay(400)
                            if (ticket!=pendingCopy || locked() || info!==latinIME.currentInputEditorInfo ||
                                !latinIME.mSettings.current.mClipboardHistoryEnabled) return@launch
                            if (clipboardDao!=null) {
                                val current=clipboardManager.primaryClip ?: return@launch
                                if (ClipboardManagerCompat.getClipTimestamp(current)==timeStamp) fetchPrimaryClip()
                                return@launch
                            }
                        }
                    }
                }
            } catch (_: android.database.sqlite.SQLiteFullException) {
                android.widget.Toast.makeText(latinIME, R.string.natiq_store_full, android.widget.Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Log.w(TAG, "Clipboard capture unavailable")
            }
        } else if (!BuildConfig.NATIQ && maySaveFromUri(clipItem.uri, latinIME)) {
            clipboardDao?.addClipUri(timeStamp, false, clipItem.uri, description, latinIME)
        }
    }

    private fun captureProtectedImage(uri: Uri, timestamp: Long, description: ClipDescription) {
        if (uri.scheme != "content" ||
            uri.authority == latinIME.packageName + ".clipprovider") return
        val prefs = latinIME.prefs()
        if (!prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)) return
        val editor = latinIME.currentInputEditorInfo ?: return
        val caption = description.label?.take(512)?.toString()
        if (!captureSlots.tryAcquire()) return imageError()
        accessScope.launch(captures) {
            val canAccess = {
                isActive && !locked() && latinIME.currentInputEditorInfo === editor &&
                    canCaptureNatiqClipboard(editor, latinIME.mSettings.current.mIncognitoModeEnabled,
                        latinIME.mSettings.current.mInputAttributes.mIsPasswordField) &&
                    prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY) &&
                    prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)
            }
            if (!canAccess()) return@launch
            try {
                // Open while the source grant is fresh. Serialize memory-intensive validation and encryption.
                checkNotNull(latinIME.contentResolver.openInputStream(uri)).use { input ->
                    var attempts=0
                    while (clipboardDao==null && attempts++<20 && canAccess()) kotlinx.coroutines.delay(100)
                    val dao=checkNotNull(clipboardDao)
                    persistence.lock()
                    try {
                        val data=ByteArray(helium314.keyboard.latin.database.ClipboardMediaCrypto.MAX_CONTENT_BYTES)
                        try {
                            var used=0
                            while (used<data.size && canAccess()) {
                                val n=input.read(data,used,data.size-used)
                                if (n<0) break
                                require(n>0)
                                used+=n
                            }
                            if(!canAccess()) return@launch
                            require(used<data.size || input.read()==-1)
                            val mime=imageType(data,used)
                            val saved=dao.saveProtectedMedia(timestamp,caption,listOf(mime),
                                java.io.ByteArrayInputStream(data,0,used),prefs,canAccess=canAccess)
                            if(screenshotName(uri.lastPathSegment.orEmpty()) || caption?.contains("screenshot",true)==true)
                                latinIME.clipIndex().edit().putBoolean("shot"+saved.id,true).apply()
                        } finally { data.fill(0) }
                    } finally { persistence.unlock() }
                }
            } catch (_: Exception) {
                if(canAccess()) accessScope.launch { if(!locked()) imageError() }
            }
        }.invokeOnCompletion { captureSlots.release() }
    }

    private fun imageError() {
        Toast.makeText(latinIME,R.string.nx_image_error,Toast.LENGTH_LONG).show()
    }

    internal fun shareImage(entry: ClipboardHistoryEntry) {
        if (getHistoryEntryContent(entry)==null || !canCaptureNatiqClipboard(latinIME.currentInputEditorInfo,
                latinIME.mSettings.current.mIncognitoModeEnabled,latinIME.mSettings.current.mInputAttributes.mIsPasswordField)) return
        try {
            val uri=checkNotNull(entry.getContentUri(latinIME))
            val type=checkNotNull(entry.mimeTypes?.firstOrNull(::isClipboardImageMime))
            val intent=imageShare(latinIME,uri,type)
            if(!locked()) latinIME.startActivity(android.content.Intent.createChooser(intent,null)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_:Exception) { imageError() }
    }

    fun getPrimaryClipIfText(): String? {
        if (tempPrimaryClip) return null // avoid updating history
        val clipData = clipboardManager.primaryClip ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        if (BuildConfig.NATIQ && imageSources(clipData).isNotEmpty()) return clipItem.text?.toString()
        return if (clipData.description?.hasMimeType("text/*") == true)
            clipItem.coerceToText(latinIME).toString().takeIf { it.isNotEmpty() }
        else null
    }

    // fallback method because in some apps there is no supported mime type and commitContend does nothing,
    // but KeyEvent.KEYCODE_PASTE for pasting from primary clip works fine
    // (actually we do change the primary clip, but (try to) revert immediately)
    fun pasteWithoutChangingClips(content: InputContentInfoCompat) {
        // Protected saved images are delivered only to the current editor through its read grant.
        if (protectedClipboardUriId(latinIME, content.contentUri) != null) return
        Log.d(TAG, "trying fallback pasting with system clipboard")
        val primaryClip = clipboardManager.primaryClip
        val tempClip = ClipData(content.description, ClipData.Item(content.contentUri))
        tempPrimaryClip = true
        clipboardManager.setPrimaryClip(tempClip)
        latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        tempPrimaryClip = false
        if (primaryClip == null)
            return
        // we need to wait a little before switching back to the original primary clip
        // a. it can happen that we switch back before the pasting has started, in that case we only past the primary clip
        // b. if we switch while the clip is pasted, it might crash the app (tested with joplin and logseq)
        // todo: replacing the current primary clip is far from ideal, try finding a different way
        GlobalScope.launch {
            delay(500)
            try {
                clipboardManager.setPrimaryClip(primaryClip)
            } catch (e: Exception) {
                Log.i(TAG, "could not go back to old primary clip", e)
                // happens wen the clip was a file
                // try to find it in out clipboard entries
                val clip = if (locked()) null else clipboardDao?.getAll()?.firstOrNull { it.timeStamp == ClipboardManagerCompat.getClipTimestamp(primaryClip) &&
                    parseProtectedClipboardFilename(it.filename) == null }
                if (clip?.filename != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription(clip.text, clip.mimeTypes?.toTypedArray()),
                        ClipData.Item(clip.getContentUri(latinIME))
                    ))
                else if (clip != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription("", arrayOf("text/*")),
                        ClipData.Item(clip.text)
                    ))
            }
        }
    }

    fun toggleClipPinned(entry: ClipboardHistoryEntry) {
        if (!locked()) clipboardDao?.togglePinned(entry)
    }

    fun clearHistory() {
        if (locked()) return
        val cleared = clipboardDao?.clearNonPinned() == true
        if (BuildConfig.NATIQ && !cleared) {
            Toast.makeText(latinIME, R.string.natiq_clipboard_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        // Preview's action clears the app's unpinned history, not Android's independent clipboard.
        if (!BuildConfig.NATIQ) ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
        removeClipboardSuggestion()
    }

    fun canRemove(entry: ClipboardHistoryEntry) = !locked() && clipboardDao?.canDeleteEntry(entry) == true

    fun removeEntry(entry: ClipboardHistoryEntry) = !locked() && clipboardDao?.deleteUnpinnedEntry(entry) == true

    fun sortHistoryEntries() {
        clipboardDao?.sort()
    }

    // We do not want to update history while user is visualizing it, so we check retention only
    // when history is about to be shown
    fun prepareClipboardHistory() {
        clipboardDao?.clearOldClips(true)
        scanScreenshots()
    }

    private var scan:Job?=null
    // Only the explicitly selected directory, never a device-wide media scan.
    fun scanScreenshots() {
        if(!BuildConfig.NATIQ || Build.VERSION.SDK_INT<26 || scan?.isActive==true || locked()) return
        val index=latinIME.clipIndex()
        val tree=index.getString("tree",null) ?: return
        val info=latinIME.currentInputEditorInfo ?: return
        val settings=latinIME.prefs()
        scan=accessScope.launch(Dispatchers.IO) {
            val allowed={
                isActive && !locked() && latinIME.currentInputEditorInfo===info &&
                    index.getString("tree",null)==tree &&
                    settings.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY,Defaults.PREF_ENABLE_CLIPBOARD_HISTORY) &&
                    settings.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES,Defaults.PREF_CLIPBOARD_USE_FILES) &&
                    canCaptureNatiqClipboard(info,latinIME.mSettings.current.mIncognitoModeEnabled,
                        latinIME.mSettings.current.mInputAttributes.mIsPasswordField)
            }
            val dao=clipboardDao ?: return@launch
            if(!allowed()) {
                if(isActive && index.getString("tree",null)==tree)
                    index.edit().putLong("after",System.currentTimeMillis()).apply()
                return@launch
            }
            try {
                val uri=Uri.parse(tree)
                val children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(uri,
                    android.provider.DocumentsContract.getTreeDocumentId(uri))
                val since=index.getLong("after",Long.MAX_VALUE)
                var incomplete=Long.MAX_VALUE
                val found=mutableListOf<Pair<Long,String>>()
                latinIME.contentResolver.query(children,arrayOf("document_id","_display_name","last_modified","_size"),null,null,null)?.use { c ->
                    while(isActive && c.moveToNext()) {
                        val t=c.getLong(2)
                        if(t<=since || t>System.currentTimeMillis() || !screenshotName(c.getString(1).orEmpty())) continue
                        if (!c.isNull(3) && c.getLong(3)==0L && System.currentTimeMillis()-t<60000L)
                            incomplete=minOf(incomplete,t)
                        else if(c.isNull(3) || c.getLong(3) in 1L..helium314.keyboard.latin.database.ClipboardMediaCrypto.MAX_CONTENT_BYTES.toLong())
                            found.add(t to c.getString(0))
                    }
                }
                    ?: error("Screenshot tree unavailable")
                for(group in found.groupBy { it.first }.toSortedMap().entries.take(12)) {
                    for((time,id) in group.value) {
                        if(!allowed()) return@launch
                        val image=android.provider.DocumentsContract.buildDocumentUriUsingTree(uri,id)
                        persistence.lock()
                        try {
                            checkNotNull(latinIME.contentResolver.openInputStream(image)).use { input ->
                                saveScreenshot(latinIME,dao,time,input,allowed)
                            }
                            accessScope.launch { historyListener?.onClipsReset() }
                        } finally { persistence.unlock() }
                    }
                    if(allowed() && group.key<incomplete) index.edit().putLong("after",group.key).apply()
                }
            } catch(e:kotlinx.coroutines.CancellationException) { throw e }
            catch(_:Exception) { if(allowed()) accessScope.launch { if(!locked()) imageError() } }
        }
    }

    fun isShot(id:Long)=latinIME.clipIndex().getBoolean("shot"+id,false)
    fun favorite(id:Long)=latinIME.clipIndex().getBoolean("star"+id,false)
    fun toggleStar(entry:ClipboardHistoryEntry) {
        if(getHistoryEntryContent(entry)==null) return
        latinIME.clipIndex().edit().putBoolean("star"+entry.id,!favorite(entry.id)).apply()
        historyListener?.onClipsReset()
    }

    fun getHistorySize() = if (locked()) 0 else clipboardDao?.count() ?: 0

    internal fun visibleHistorySnapshot(): List<ClipboardHistoryEntry> =
        if (locked()) emptyList() else clipboardDao?.getAll().orEmpty().sortedWith(
            compareByDescending<ClipboardHistoryEntry> { it.isPinned == latinIME.mSettings.current.mClipboardHistoryPinnedFirst }
                .thenByDescending { maxOf(it.lastUsedAt ?: 0L,it.timeStamp) }.thenByDescending { it.id })

    internal fun openEditor(entry:ClipboardHistoryEntry, others:List<ClipboardHistoryEntry>) {
        if(!locked() && latinIME.translationAllowed() && getHistoryEntryContent(entry)!=null)
            latinIME.openClipEditor(entry,others)
    }

    internal fun canShowProtectedThumbnail(entry: ClipboardHistoryEntry): Boolean =
        !locked() && clipboardDao?.findById(entry.id) === entry

    // The caller bounds concurrency and runs this off the IME thread.
    internal fun loadProtectedThumbnail(entry: ClipboardHistoryEntry, edge: Int, isActive: () -> Boolean, full:Boolean=false): Bitmap? {
        val id = parseProtectedClipboardFilename(entry.filename) ?: return null
        val dao = clipboardDao ?: return null
        val allowed = { isActive() && !locked() }
        if (!allowed() || dao.findById(entry.id) !== entry) return null
        return try {
            val bytes = dao.readProtectedMedia(id, allowed)
            try {
                if (allowed()) decodeProtectedClipboardThumbnail(bytes, edge,full) else null
            } finally {
                bytes.fill(0)
            }
        } catch (_: Exception) {
            // Keep the existing type icon on unavailable/invalid/locked image.
            null
        }
    }

    fun getHistoryEntry(position: Int) = if (locked()) null else clipboardDao?.findAt(position)

    fun getHistoryEntryContent(entry: ClipboardHistoryEntry) =
        if (locked()) null else clipboardDao?.findCurrentEntry(entry)

    internal fun insertPreviewSavedText(entry: ClipboardHistoryEntry): Boolean {
        if (!BuildConfig.NATIQ) return false
        if (latinIME.currentInputConnection == null || entry.filename != null ||
            getHistoryEntryContent(entry) == null) return true
        val text = entry.text ?: return true
        if (!locked() && latinIME.onNatiqClipboardText(text)) recordTextHistorySelection(entry)
        return true
    }

    internal fun recordTextHistorySelection(entry: ClipboardHistoryEntry) {
        if (!BuildConfig.NATIQ || locked() ||
            !canCaptureNatiqClipboard(latinIME.currentInputEditorInfo, latinIME.mSettings.current.mIncognitoModeEnabled,
                latinIME.mSettings.current.mInputAttributes.mIsPasswordField)) return
        val dao = clipboardDao ?: return
        val selectedAt = System.currentTimeMillis()
        accessScope.launch(Dispatchers.IO) {
            // Only a local timestamp; no source app, editor details or text are logged.
            if (!locked()) try {
                dao.recordTextSelection(entry, selectedAt)
            } catch (_: Exception) {
                Log.w(TAG, "Clipboard selection time could not be saved")
            }
        }
    }

    // The old keyboard view may detach after its replacement has already subscribed.
    fun detachHistoryListener(owner: ClipboardDao.Listener) {
        if (historyListener === owner) historyListener = null
        clipboardDao?.let { if (it.listener === owner) it.listener = null }
    }

    fun setHistoryChangeListener(listener: ClipboardDao.Listener?) {
        historyListener = listener
        clipboardDao?.listener = listener
    }

    private fun isClipSensitive(inputType: Int): Boolean {
        ClipboardManagerCompat.getClipSensitivity(clipboardManager.primaryClip?.description)?.let { return it }
        return InputTypeUtils.isPasswordInputType(inputType)
    }

    fun getClipboardSuggestionView(editorInfo: EditorInfo?, parent: ViewGroup?): View? {
        // maybe no need to create a new view
        // but a cache has to consider a few possible changes, so better don't implement without need
        clipboardSuggestionView = null

        // get the content, or return null
        if (locked() || !latinIME.mSettings.current.mSuggestClipboardContent) return null
        if (BuildConfig.NATIQ &&
            !canCaptureNatiqClipboard(editorInfo, latinIME.mSettings.current.mIncognitoModeEnabled,
                latinIME.mSettings.current.mInputAttributes.mIsPasswordField)) return null
        if (dontShowCurrentSuggestion) return null
        if (parent == null) return null
        val clipData = clipboardManager.primaryClip ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        if (BuildConfig.NATIQ &&
            ClipboardManagerCompat.getClipSensitivity(clipData.description) == true) return null
        if (BuildConfig.NATIQ && imageSources(clipData).isNotEmpty()) return null
        val hasText = clipData.description?.hasMimeType("text/*") == true
        val hasImage = clipData.description?.hasMimeType("image/*") == true && clipItem.uri != null
        if (!hasText && !hasImage) return null
        val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)
        if (System.currentTimeMillis() - timeStamp > RECENT_TIME_MILLIS) return null
        val content = clipItem.coerceToText(latinIME)

        // create the view
        val binding = ClipboardSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false)
        val textView = binding.clipboardSuggestionText
        val clipIcon = KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.PASTE.name.lowercase())
        clipIcon?.setBounds(0, 0, textView.lineHeight, textView.lineHeight) // scale the icon to the text
        textView.setCompoundDrawablesRelative(clipIcon, null, null, null)
        val inputType = editorInfo?.inputType ?: InputType.TYPE_NULL
        if (hasText) {
            if (TextUtils.isEmpty(content)) return null
            if (InputTypeUtils.isNumberInputType(inputType) && !content.isValidNumber()) return null
            val shortenedContent = content.take(200) // for display only
            KeyboardTypeface.applyToTextView(textView)
            textView.text = (if (isClipSensitive(inputType)) "*".repeat(shortenedContent.length) else shortenedContent)
        }
        val onClickListener = View.OnClickListener {
            if (locked()) return@OnClickListener
            dontShowCurrentSuggestion = true
            if (hasText) latinIME.onTextInput(content.toString())
            else latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
        }
        textView.setOnClickListener(onClickListener)

        if (hasImage) {
            if (InputTypeUtils.isNumberInputType(inputType)) return null
            val imageView = binding.clipboardSuggestionImage
            imageView.isVisible = true
            try {
                imageView.setImageURI(clipItem.uri)
            } catch (e: Exception) {
                Log.w(TAG, "error setting clipboard image", e) // happens with SecurityException: Permission Denial
                return null
            }
            imageView.setOnClickListener(onClickListener)
        }

        val closeButton = binding.clipboardSuggestionClose
        closeButton.setImageDrawable(KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        closeButton.layoutParams.width = textView.lineHeight // scale the icon to the text
        closeButton.layoutParams.height = textView.lineHeight
        closeButton.setOnClickListener { removeClipboardSuggestion() }

        val colors = latinIME.mSettings.current.mColors
        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        clipIcon?.let { colors.setColor(it, ColorType.CLIPBOARD_SUGGESTION_ICON) }
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)
        colors.setBackground(binding.root, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)

        clipboardSuggestionView = binding.root
        return clipboardSuggestionView
    }

    private fun removeClipboardSuggestion() {
        dontShowCurrentSuggestion = true
        val csv = clipboardSuggestionView ?: return
        if (csv.parent != null && !csv.isGone) {
            // clipboard view is shown ->
            latinIME.setNeutralSuggestionStrip()
            latinIME.mHandler.postResumeSuggestions(false)
        }
        csv.isGone = true
    }

    companion object {
        private val TAG = "ClipboardHistoryManager"

        // avoid showing the current suggestion because it has been dismissed or pasted
        private var dontShowCurrentSuggestion: Boolean = false

        const val RECENT_TIME_MILLIS = 3 * 60 * 1000L // 3 minutes (for clipboard suggestions)

        private fun maySaveFromUri(uri: Uri?, context: Context): Boolean {
            val maxSize = context.prefs().getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
            val saveUriData = context.prefs().getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)
            if (uri == null || !saveUriData) return false
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null).use {
                    if (it?.moveToFirst() != true) return false
                    val size = it.getLong(0)
                    return size <= maxSize * 1000000 // maxSize is megabytes
                }
            } catch (e: Exception) {
                Log.w(TAG, "error checking clip size", e) // happens with SecurityException: Permission Denial
                return false
            }
        }
    }
}


/** Fail closed without a current editor; also honor fresh metadata before cached settings catch up. */
internal fun canCaptureNatiqClipboard(editor: EditorInfo?, incognito: Boolean, cachedPassword: Boolean): Boolean =
    editor != null && !incognito && !cachedPassword &&
        (editor.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0 &&
        !InputTypeUtils.isAnyPasswordInputType(editor.inputType)

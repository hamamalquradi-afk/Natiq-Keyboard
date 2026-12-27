// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.ClipDescription
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.SystemClock
import android.os.Build
import android.os.Looper
import android.os.Handler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean
import android.os.UserManager
import androidx.core.database.sqlite.transaction
import android.webkit.MimeTypeMap
import androidx.core.database.getStringOrNull
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.collections.joinToString

/** Class providing cached access to the clipboard table */
// currently we should not need to worry about synchronizing access (though maybe we could addClip in a coroutine, then it might be relevant)
class ClipboardDao internal constructor(
    private val db: Database,
    keyProvider: ClipboardKeyProvider? = null,
    mediaContext: Context? = null,
    fingerprintKeyProvider: ClipboardKeyProvider? = null,
) {
    interface Listener {
        fun onClipInserted(position: Int)
        fun onClipsRemoved(position: Int, count: Int)
        fun onClipsReset()
        fun onClipMoved(oldPosition: Int, newPosition: Int)
    }

    @Volatile var listener: Listener? = null

    // Settings can observe successful mutations without replacing the keyboard's listener.
    private val historyRevision = MutableStateFlow(0L)
    internal val textHistoryChanges = historyRevision.asStateFlow()

    private val callbacks by lazy { Handler(Looper.getMainLooper()) }
    private fun notifyUi(event: (Listener) -> Unit) {
        historyRevision.update { it + 1 }
        val current = listener ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) event(current)
        else callbacks.post { if (listener === current) current.onClipsReset() }
    }

    // we clean up old clips when a new clip is added, but not too frequently
    private var lastClearOldClips = 0L

    private val storageKey = keyProvider?.let { provider ->
        val containsCiphertext = db.writableDatabase.rawQuery(
            "SELECT 1 FROM $TABLE WHERE $COLUMN_CIPHER IS NOT NULL OR $COLUMN_FILE LIKE 'natiq-media:%' UNION ALL " +
                "SELECT 1 FROM $FOLDER_TABLE WHERE $COLUMN_FOLDER_CIPHER IS NOT NULL LIMIT 1", null,
        ).use { it.moveToFirst() }
        provider.key(allowCreate = !containsCiphertext)
    }
    private val media = if (storageKey != null && mediaContext != null)
        ClipboardMediaStore(mediaContext, ClipboardMediaCrypto(storageKey)) else null
    private val mediaFingerprint by lazy {
        if (media == null || fingerprintKeyProvider == null) null
        else try {
            val indexed = db.readableDatabase.rawQuery(
                "SELECT 1 FROM $TABLE WHERE $COLUMN_MEDIA_FINGERPRINT IS NOT NULL LIMIT 1", null,
            ).use { it.moveToFirst() }
            ClipboardMediaFingerprint(fingerprintKeyProvider.key(allowCreate = !indexed))
        } catch (_: Exception) {
            // Encryption still works. Never fall back to storing a clear content hash.
            Log.w(TAG, "Protected image matching unavailable")
            null
        }
    }
    private val titleKey = storageKey?.let { ClipboardTextCrypto(it, ClipboardTextCrypto.Purpose.TITLE) }
    private val crypto = storageKey?.let { ClipboardTextCrypto(it) }
    private val folderCrypto = storageKey?.let { ClipboardTextCrypto(it, ClipboardTextCrypto.Purpose.FOLDER) }

    init {
        if (crypto != null && folderCrypto != null) prepareEncryptedClipboard(crypto, folderCrypto)
    }

    private fun prepareEncryptedClipboard(textCrypto: ClipboardTextCrypto, labelCrypto: ClipboardTextCrypto) {
        val sql = db.writableDatabase
        val mixed = sql.rawQuery(
            "SELECT 1 FROM $TABLE WHERE $COLUMN_TEXT IS NOT NULL UNION ALL " +
                "SELECT 1 FROM $FOLDER_TABLE WHERE $COLUMN_FOLDER_CIPHER IS NULL LIMIT 1", null,
        ).use { it.moveToFirst() }
        if (!mixed) return
        sql.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
        sql.transaction {
            // Validate both authenticated domains before changing anything in a mixed database.
            rawQuery("SELECT $COLUMN_ID,$COLUMN_CIPHER FROM $TABLE WHERE $COLUMN_CIPHER IS NOT NULL", null).use {
                while (it.moveToNext()) textCrypto.open(it.getLong(0), it.getBlob(1))
            }
            rawQuery("SELECT $COLUMN_ID,$COLUMN_FOLDER_CIPHER FROM $FOLDER_TABLE WHERE $COLUMN_FOLDER_CIPHER IS NOT NULL", null).use {
                while (it.moveToNext()) labelCrypto.open(it.getLong(0), it.getBlob(1))
            }

            val legacyIds = rawQuery("SELECT $COLUMN_ID FROM $TABLE WHERE $COLUMN_TEXT IS NOT NULL", null).use {
                buildList { while (it.moveToNext()) add(it.getLong(0)) }
            }
            for (id in legacyIds) {
                val plain = rawQuery("SELECT $COLUMN_TEXT FROM $TABLE WHERE $COLUMN_ID = ?",
                    arrayOf(id.toString())).use { cursor ->
                    check(cursor.moveToFirst())
                    cursor.getString(0)
                }
                val values = ContentValues(2).apply {
                    put(COLUMN_CIPHER, textCrypto.seal(id, plain))
                    putNull(COLUMN_TEXT)
                }
                check(update(TABLE, values, "$COLUMN_ID = ?", arrayOf(id.toString())) == 1)
            }

            val oldNames = rawQuery("SELECT $COLUMN_ID, NAME FROM $FOLDER_TABLE WHERE $COLUMN_FOLDER_CIPHER IS NULL", null).use {
                buildList { while (it.moveToNext()) add(ClipboardFolder(it.getLong(0), it.getString(1))) }
            }
            for (folder in oldNames) {
                val values = ContentValues(3).apply {
                    put("NAME", "")
                    put("NAME_KEY", opaqueFolderSlot())
                    put(COLUMN_FOLDER_CIPHER, labelCrypto.seal(folder.id, folder.name))
                }
                check(update(FOLDER_TABLE, values, "$COLUMN_ID = ?", arrayOf(folder.id.toString())) == 1)
            }
        }
    }

    private fun opaqueFolderSlot() = "natiq-encrypted:" + UUID.randomUUID()

    private fun readProtectedFolders(labelCrypto: ClipboardTextCrypto): MutableList<ClipboardFolder> =
        db.readableDatabase.query(FOLDER_TABLE, arrayOf(COLUMN_ID, COLUMN_FOLDER_CIPHER),
            null, null, null, null, null).use { cursor ->
            mutableListOf<ClipboardFolder>().apply {
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    check(!cursor.isNull(1)) { "Unmigrated clipboard folder" }
                    add(ClipboardFolder(id, labelCrypto.open(id, cursor.getBlob(1))))
                }
            }
        }

    private val protectedFolders = folderCrypto?.let(::readProtectedFolders)

    private val retentionPrefs = mediaContext?.prefs()
    private val recentText = object : android.util.LruCache<Long, String>(512 * 1024) {
        override fun sizeOf(key: Long, value: String) = 64 + 2 * value.length
    }

    private fun loadText(id: Long): String? = synchronized(this) {
        recentText.get(id) ?: db.readableDatabase.query(TABLE, arrayOf(COLUMN_CIPHER),
            "$COLUMN_ID = ?", arrayOf(id.toString()), null, null, null).use { cursor ->
            if (!cursor.moveToFirst()) null
            else checkNotNull(crypto).open(id, cursor.getBlob(0)).also { recentText.put(id, it) }
        }
    }

    private fun boundText(entry: ClipboardHistoryEntry, value: String?) {
        if (crypto == null || value == null || entry.filename != null) return
        recentText.put(entry.id, value)
        entry.deferText(::loadText)
    }

    private val cache = loadCache()

    private fun loadCache() = mutableListOf<ClipboardHistoryEntry>().apply {
        db.readableDatabase.query(
            TABLE,
            arrayOf(COLUMN_ID, COLUMN_TIMESTAMP, COLUMN_PINNED, COLUMN_TEXT, COLUMN_FILE, COLUMN_MIME_TYPE, COLUMN_FOLDER, COLUMN_CIPHER, COLUMN_LAST_USED, "TITLE_CIPHER"),
            null,
            null,
            null,
            null,
            "$COLUMN_PINNED, $COLUMN_TIMESTAMP DESC" // was only relevant in the initial approach of using a cursor instead of a cache
        ).use {
            while (it.moveToNext()) {
                add(ClipboardHistoryEntry(
                    it.getLong(0),
                    it.getLong(1),
                    it.getInt(2) != 0,
                    if (it.isNull(7)) {
                        it.getStringOrNull(3).also { text ->
                            check(crypto == null || text == null) { "Unmigrated clipboard text" }
                        }
                    } else {
                        checkNotNull(crypto) { "Protected clipboard is unavailable" }.open(it.getLong(0), it.getBlob(7))
                    },
                    it.getStringOrNull(4),
                    it.getStringOrNull(5)?.split('§')?.filter { it.isNotEmpty() },
                    if (it.isNull(6)) null else it.getLong(6),
                    if (it.isNull(8)) null else it.getLong(8),
                ).also { entry ->
                    boundText(entry, entry.text)
                    if(!it.isNull(9)) entry.title=checkNotNull(titleKey).open(entry.id,it.getBlob(9))
                })
            }
        }
        sort()
    }

    fun addClip(timestamp: Long, pinned: Boolean, text: String) = synchronized(this) {
        clearOldClips()
        val existingIndex = cache.indexOfFirst { it.matches(text) }
        if (existingIndex >= 0 && cache[existingIndex].timeStamp == timestamp)
            return@synchronized // nothing to do
        if (existingIndex >= 0) {
            updateTimestampAt(existingIndex, timestamp)
            return@synchronized
        }
        insertNewEntry(timestamp, pinned, text, null, null, null)
    }

    fun addClipUri(timestamp: Long, pinned: Boolean, uri: Uri, description: ClipDescription, context: Context) = synchronized(this) {
        // Protected Preview images must never fall back to the legacy plaintext path.
        if (BuildConfig.NATIQ) return@synchronized
        clearOldClips()
        val extension = if (description.mimeTypeCount == 0) ""
            else ".${MimeTypeMap.getSingleton().getExtensionFromMimeType(description.getMimeType(0))}"
        val tempFile = File(context.filesDir, "temp_clip")
        tempFile.delete()
        runCatching { FileUtils.copyContentUriToNewFile(uri, context, tempFile) }.onFailure { return@synchronized }

        // we set the file name to the sha256 of the content to have virtually unique names and an easy way to find duplicates
        val sha256 = ChecksumCalculator.checksum(tempFile)
        val file = File(clipFilesDir, sha256 + extension)

        val existingIndex = cache.indexOfFirst { it.filename == file.name }
        if (existingIndex >= 0) {
            if (cache[existingIndex].timeStamp != timestamp)
                updateTimestampAt(existingIndex, timestamp)
            tempFile.delete()
            return@synchronized
        }
        if (!tempFile.renameTo(file)) {
            tempFile.delete()
            return@synchronized
        }
        // we could try getting a thumbnail using context.contentResolver.loadThumbnail(uri, Size(a, b), null)
        // but currently we don't cache them anyway, so no use for that
        try {
            insertNewEntry(timestamp, pinned, description.label?.toString(), file.name, description.getMimeTypes(), context)
        } catch (_: Exception) {
            file.delete()
            Log.w(TAG, "Clipboard capture unavailable")
        }
    }

    internal fun saveProtectedMedia(
        timestamp: Long, caption: String?, mimeTypes: List<String>, input: InputStream,
        prefs: SharedPreferences, restoring:Boolean=false, canAccess: () -> Boolean,
    ): ClipboardHistoryEntry {
        val store = media ?: throw FileNotFoundException("Protected clipboard media unavailable")
        val types = mimeTypes.filter(::isClipboardImageMime).distinct()
        if (types.isEmpty() || !canAccess()) throw FileNotFoundException("Clipboard media unavailable")
        val key = mediaFingerprint
        val watched = try { key?.watch(input, types.first()) } catch (_: Exception) { null }
        val token = store.put(watched ?: input, canAccess)
        val filename = CLIPBOARD_MEDIA_PREFIX + token
        var retained = false
        try {
            val fingerprint = try { watched?.finish() } catch (_: Exception) { null }
            // Verify the candidate's authenticated bytes off the DAO lock, never discard a
            // valid new image merely because an older file is missing or corrupted.
            val duplicate = if (fingerprint != null && key != null)
                verifiedImageMatch(fingerprint, types.first(), key, canAccess) else null
            return synchronized(this) {
                if (!canAccess()) throw FileNotFoundException("Clipboard media unavailable")
                if (duplicate != null && cache.any { it === duplicate }) {
                    if(!restoring) touchProtectedCopy(duplicate, timestamp, canAccess)
                    return@synchronized duplicate
                }
                val row = db.writableDatabase.transaction {
                    val values = ContentValues(5).apply {
                        put(COLUMN_TIMESTAMP, timestamp)
                        put(COLUMN_PINNED, false)
                        put(COLUMN_FILE, filename)
                        put(COLUMN_MIME_TYPE, types.joinToString("§"))
                        put(COLUMN_MEDIA_FINGERPRINT, fingerprint)
                    }
                    val id = insertOrThrow(TABLE, null, values)
                    if (caption != null) {
                        val textCrypto = checkNotNull(crypto)
                        val encrypted = ContentValues(1).apply { put(COLUMN_CIPHER, textCrypto.seal(id, caption)) }
                        check(update(TABLE, encrypted, "$COLUMN_ID = ?", arrayOf(id.toString())) == 1)
                    }
                    if (!canAccess()) throw FileNotFoundException("Clipboard media unavailable")
                    ClipboardHistoryEntry(id, timestamp, false, caption, filename, types)
                }
                retained = true
                cache.add(row)
                cache.sort()
                if(!restoring) deleteIfSizeExceeded(prefs)
                notifyUi { it.onClipsReset() }
                row
            }
        } finally {
            if (!retained) store.delete(token)
        }
    }

    private fun verifiedImageMatch(
        fingerprint: String, mime: String, key: ClipboardMediaFingerprint, canAccess: () -> Boolean,
    ): ClipboardHistoryEntry? {
        val candidates = synchronized(this) {
            db.readableDatabase.query(TABLE, arrayOf(COLUMN_ID), "$COLUMN_MEDIA_FINGERPRINT = ?",
                arrayOf(fingerprint), null, null, "$COLUMN_PINNED DESC,$COLUMN_ID ASC", "8").use { rows ->
                buildList {
                    while (rows.moveToNext()) findById(rows.getLong(0))?.let { add(it) }
                }
            }
        }
        for (row in candidates) {
            if (!canAccess()) return null
            val id = parseProtectedClipboardFilename(row.filename) ?: continue
            val bytes = try { readProtectedMedia(id, canAccess) } catch (_: Exception) { continue }
            val matched = try { key.matches(bytes, mime, fingerprint) } catch (_: Exception) { false } finally { bytes.fill(0) }
            if (matched) return row
        }
        return null
    }

    private fun touchProtectedCopy(row: ClipboardHistoryEntry, timestamp: Long, canAccess: () -> Boolean) {
        if (timestamp <= row.timeStamp) return
        db.writableDatabase.transaction {
            val values = ContentValues(1).apply { put(COLUMN_TIMESTAMP, timestamp) }
            check(update(TABLE, values, "$COLUMN_ID = ?", arrayOf(row.id.toString())) == 1)
            if (!canAccess()) throw FileNotFoundException("Clipboard media unavailable")
        }
        row.timeStamp = timestamp
        cache.sort()
        notifyUi { it.onClipsReset() }
    }

    /**
     * Runs on the I/O worker. A legacy object is removed only after a fresh authenticated read
     * matches the old content address and every surviving reference commits to the new object.
     * Unknown, damaged and oversized legacy files remain untouched.
     */
    internal fun migrateLegacyImages(legacyRoot: File, canAccess: () -> Boolean): Int {
        val store = media ?: return 0
        if (!canAccess() || !migratingMedia.compareAndSet(false, true)) return 0
        try {
            val directory = legacyRoot.canonicalFile
            val candidates = synchronized(this) {
                cache.mapNotNull { it.filename }.distinct().filter(legacyImageName::matches)
            }
            var migrated = 0
            for (name in candidates) {
                if (!canAccess()) break
                val expected = synchronized(this) { legacyImageRows(name) } ?: continue
                try {
                    if (migrateLegacyImage(directory, name, expected, store, canAccess)) migrated++
                } catch (_: Exception) {
                    Log.w(TAG, "Clipboard image migration deferred")
                }
            }
            if (migrated > 0) notifyUi { it.onClipsReset() }
            return migrated
        } finally {
            migratingMedia.set(false)
        }
    }

    private val migratingMedia = AtomicBoolean(false)

    private fun legacyImageRows(name: String): List<ClipboardHistoryEntry>? =
        cache.filter { it.filename == name }.takeIf { items ->
            items.isNotEmpty() && items.all { it.mimeTypes?.firstOrNull()?.let(::isClipboardImageMime) == true }
        }

    private fun migrateLegacyImage(
        directory: File, name: String, expected: List<ClipboardHistoryEntry>, store: ClipboardMediaStore,
        canAccess: () -> Boolean,
    ): Boolean {
        val source = File(directory, name)
        // Refuse links and unexpected paths rather than reading files imported by arbitrary names.
        if (source.canonicalFile != source || !source.isFile) return false
        val length = source.length()
        val modified = source.lastModified()
        if (length !in 1L..ClipboardMediaCrypto.MAX_CONTENT_BYTES.toLong()) return false
        val sha = MessageDigest.getInstance("SHA-256")
        val token = DigestInputStream(source.inputStream(), sha).use { store.put(it, canAccess) }
        var committed = false
        try {
            val sourceHash = sha.digest()
            val originalAddress = name.substringBefore('.')
            if (sourceHash.joinToString("") { "%02x".format(it.toInt() and 0xff) } != originalAddress) return false
            val decoded = store.read(token, canAccess)
            try {
                if (decoded.size.toLong() != length || !MessageDigest.isEqual(sourceHash, sha.digest(decoded)))
                    return false
            } finally {
                decoded.fill(0)
            }
            val filename = CLIPBOARD_MEDIA_PREFIX + token
            return synchronized(this) {
                val current = legacyImageRows(name)
                if (!canAccess() || current != expected || source.canonicalFile != source ||
                    source.length() != length || source.lastModified() != modified) return@synchronized false
                val replacements = checkNotNull(current).map {
                    ClipboardHistoryEntry(it.id, it.timeStamp, it.isPinned, it.text, filename, it.mimeTypes, it.folderId, it.lastUsedAt)
                }
                db.writableDatabase.transaction {
                    val update = ContentValues(1).apply { put(COLUMN_FILE, filename) }
                    for (row in replacements) {
                        check(update(TABLE, update, "$COLUMN_ID = ? AND $COLUMN_FILE = ?",
                            arrayOf(row.id.toString(), name)) == 1)
                    }
                    if (!canAccess()) throw FileNotFoundException("Clipboard media unavailable")
                }
                committed = true
                for ((i, old) in current.withIndex()) cache[cache.indexOf(old)] = replacements[i]
                if (!source.delete()) Log.w(TAG, "Legacy clipboard image cleanup deferred")
                true
            }
        } finally {
            if (!committed) store.delete(token)
        }
    }

    internal fun protectedMediaInfo(id: UUID): ClipboardHistoryEntry? = synchronized(this) {
        cache.firstOrNull { it.filename == CLIPBOARD_MEDIA_PREFIX + id }
    }

    internal fun protectedMediaLength(id: UUID): Long? = synchronized(this) {
        if (protectedMediaInfo(id) == null) return@synchronized null
        media?.length(id)?.let { if (it > ClipboardMediaCrypto.ENVELOPE_OVERHEAD) it - ClipboardMediaCrypto.ENVELOPE_OVERHEAD else null }
    }

    internal fun readProtectedMedia(id: UUID, canAccess: () -> Boolean): ByteArray {
        if (protectedMediaInfo(id) == null) throw FileNotFoundException("Clipboard media unavailable")
        val bytes = (media ?: throw FileNotFoundException("Clipboard media unavailable")).read(id, canAccess)
        if (protectedMediaInfo(id) == null) {
            bytes.fill(0)
            throw FileNotFoundException("Clipboard media unavailable")
        }
        return bytes
    }

    private fun removeStoredAsset(filename: String?) {
        if (filename == null || cache.any { it.filename == filename }) return
        if (filename.startsWith(CLIPBOARD_MEDIA_PREFIX)) {
            parseProtectedClipboardFilename(filename)?.let { media?.delete(it) }
        } else File(clipFilesDir, filename).delete()
    }

    // keep pinned and the first non-pinned, others can be deleted
    private fun deleteIfSizeExceeded(prefs: SharedPreferences) {
        val sizeLimit = prefs.getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT) * 1000000L
        var size = 0L
        var keepMin = 1
        val accountedFiles = mutableSetOf<String>()
        val toRemove = mutableListOf<ClipboardHistoryEntry>()
        cache.forEach {
            if (it.filename == null) return@forEach
            if (accountedFiles.add(it.filename)) size += if (it.filename.startsWith(CLIPBOARD_MEDIA_PREFIX))
                parseProtectedClipboardFilename(it.filename)?.let { id -> media?.length(id) } ?: 0L
            else File(clipFilesDir, it.filename).length()
            if (it.isPinned)
                return@forEach
            if (size > sizeLimit) {
                if (keepMin > 0) --keepMin
                else toRemove.add(it)
            }
        }
        delete(toRemove)
    }

    /** only public for restoring backups */
    fun insertNewEntry(
        timestamp: Long, pinned: Boolean, text: String?, filename: String?,
        mimeTypes: List<String>?, context: Context?, folderId: Long? = null, lastUsedAt: Long? = null,
        restoring: Boolean = false,
    ) {
        val cv = ContentValues(6)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        cv.put(COLUMN_PINNED, pinned)
        if (crypto == null) cv.put(COLUMN_TEXT, text)
        cv.put(COLUMN_FILE, filename)
        // § should be a safe separator, not allowed in mime types: https://datatracker.ietf.org/doc/html/rfc6838#section-4.2
        cv.put(COLUMN_MIME_TYPE, mimeTypes?.joinToString("§"))
        cv.put(COLUMN_FOLDER, folderId)
        cv.put(COLUMN_LAST_USED, lastUsedAt)
        val rowId = if (crypto != null && text != null) {
            db.writableDatabase.transactionPreservingFailure {
                val id = insertOrThrow(TABLE, null, cv)
                val cipherValue = ContentValues(1).apply { put(COLUMN_CIPHER, crypto.seal(id, text)) }
                check(update(TABLE, cipherValue, "$COLUMN_ID = ?", arrayOf(id.toString())) == 1)
                id
            }
        } else db.writableDatabase.insertOrThrow(TABLE, null, cv)

        val entry = ClipboardHistoryEntry(rowId, timestamp, pinned, text, filename, mimeTypes, folderId, lastUsedAt)
        if (filename != null && context != null)
            deleteIfSizeExceeded(context.prefs())
        boundText(entry, text)
        cache.add(entry)
        // A restore transaction replaces the whole cache once at commit or rollback.
        if (restoring) return
        cache.sort()
        notifyUi { it.onClipInserted(cache.indexOf(entry)) }
    }

    // SQLite can roll back a whole transaction on SQLITE_FULL. Android may then
    // fail while ending its transaction wrapper; retain the original write error.
    private inline fun <T> SQLiteDatabase.transactionPreservingFailure(write: SQLiteDatabase.() -> T): T {
        beginTransaction()
        var primaryFailure: Throwable? = null
        try {
            val result = write()
            setTransactionSuccessful()
            return result
        } catch (error: Throwable) {
            primaryFailure = error
            throw error
        } finally {
            try {
                endTransaction()
            } catch (cleanup: Throwable) {
                val original = primaryFailure ?: throw cleanup
                if (original !== cleanup) original.addSuppressed(cleanup)
            }
        }
    }

    private fun updateTimestampAt(index: Int, timestamp: Long) {
        val entry = cache[index]
        val cv = ContentValues(1).apply { put(COLUMN_TIMESTAMP, timestamp) }
        // A rejected write must not reorder or retimestamp the visible history.
        check(db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ?", arrayOf(entry.id.toString())) == 1)
        entry.timeStamp = timestamp
        cache.sort()
        notifyUi { it.onClipMoved(index, cache.indexOf(entry)) }
    }

    fun canDeleteEntry(entry: ClipboardHistoryEntry) = synchronized(this) { cache.any { it === entry && !it.isPinned } }

    fun getAt(index: Int) = cache[index]

    fun get(id: Long) = cache.first { it.id == id }

    fun findAt(index: Int) = synchronized(this) { cache.getOrNull(index) }

    fun findById(id: Long) = synchronized(this) { cache.firstOrNull { it.id == id } }

    fun findCurrentEntry(entry: ClipboardHistoryEntry): ClipboardHistoryEntry? =
        synchronized(this) { cache.firstOrNull { it === entry } }

    fun getAll(): List<ClipboardHistoryEntry> = synchronized(this) { cache.toList() }

    // Never expose the backing collection to search/filter work.
    internal fun textPage(query: String, folder: Long?, links: Boolean, order: ClipboardTextOrder,
                          page: Int): List<ClipboardTextRow> {
        val copied = compareByDescending<ClipboardHistoryEntry> { it.timeStamp }.thenByDescending { it.id }
        val byUse = compareByDescending<ClipboardHistoryEntry> { it.lastUsedAt ?: Long.MIN_VALUE }.then(copied)
        return getAll().sortedWith(if (order == ClipboardTextOrder.USED) byUse else copied)
            .asSequence().filter { it.filename == null && (folder == null || it.folderId == folder) }
            .mapNotNull { entry -> entry.text?.let { ClipboardTextRow(entry, it, entry.folderId) } }
            .filter { filterClipboardText(listOf(it), query, folder, links).isNotEmpty() || (!links && it.entry.title.contains(query.trim(),true)) }
            .drop(64 * page).take(65).toList()
    }

    internal fun textHistorySnapshot(): List<ClipboardTextRow> = synchronized(this) {
        cache.mapNotNull { entry ->
            val text = entry.text ?: return@mapNotNull null
            if (entry.filename != null) null else ClipboardTextRow(entry, text, entry.folderId)
        }
    }

    internal fun textForExplicitShare(row: ClipboardTextRow): String? = synchronized(this) {
        cache.firstOrNull { it === row.entry && it.filename == null && it.text == row.text }
            ?.text?.takeIf { it.isNotEmpty() }
    }

    // User-authored reusable phrases are ordinary pinned history rows; do not use Android's system clipboard.
    internal fun savePinnedPhrase(
        text: String, timestamp: Long, isLocked: () -> Boolean,
    ): ClipboardPhraseResult = synchronized(this) {
        if (isLocked()) return@synchronized ClipboardPhraseResult.LOCKED
        if (text.isBlank()) return@synchronized ClipboardPhraseResult.EMPTY
        // No plaintext fallback for this Preview-only action.
        if (crypto == null) return@synchronized ClipboardPhraseResult.UNAVAILABLE
        val existing = cache.firstOrNull { it.filename == null && it.matches(text) }
        if (isLocked()) return@synchronized ClipboardPhraseResult.LOCKED
        try {
            if (existing == null) {
                insertNewEntry(timestamp, true, text, null, null, null)
            } else if (!existing.isPinned) {
                val pinned = ContentValues(1).apply { put(COLUMN_PINNED, true) }
                if (db.writableDatabase.update(TABLE, pinned, "$COLUMN_ID = ? AND $COLUMN_FILE IS NULL",
                        arrayOf(existing.id.toString())) != 1) return@synchronized ClipboardPhraseResult.UNAVAILABLE
                existing.isPinned = true
                cache.sort()
                notifyUi { it.onClipsReset() }
            }
            ClipboardPhraseResult.SAVED
        } catch (_: Exception) {
            ClipboardPhraseResult.UNAVAILABLE
        }
    }

    private fun validatedTextSelection(rows: List<ClipboardTextRow>): Map<Long, ClipboardHistoryEntry>? {
        if (rows.isEmpty()) return null
        val requested = rows.associateBy { it.entry.id }
        if (requested.size != rows.size) return null
        val entries = cache.filter { it.id in requested }.associateBy { it.id }
        if (entries.size != requested.size) return null
        return entries.takeIf {
            rows.all { row ->
                val entry = entries[row.entry.id]
                entry != null && entry === row.entry && entry.filename == null && entry.text == row.text &&
                    entry.folderId == row.folderId && entry.timeStamp == row.copiedAt
            }
        }
    }

    internal fun copyTextSelection(
        rows: List<ClipboardTextRow>, limit: Int, isLocked: () -> Boolean, publish: (String) -> Unit,
    ): ClipboardBulkResult = synchronized(this) {
        if (isLocked()) return@synchronized ClipboardBulkResult.LOCKED
        if (validatedTextSelection(rows) == null) return@synchronized ClipboardBulkResult.STALE
        val size = rows.sumOf { it.text.length.toLong() } + rows.size - 1
        if (size > limit) return@synchronized ClipboardBulkResult.TOO_LARGE
        val contents = rows.joinToString("\n") { it.text }
        if (isLocked()) return@synchronized ClipboardBulkResult.LOCKED
        try {
            publish(contents)
            ClipboardBulkResult.DONE
        } catch (_: RuntimeException) {
            ClipboardBulkResult.UNAVAILABLE
        }
    }

    internal fun deleteTextSelection(
        rows: List<ClipboardTextRow>, isLocked: () -> Boolean,
    ): ClipboardBulkResult = synchronized(this) {
        if (isLocked()) return@synchronized ClipboardBulkResult.LOCKED
        val entries = validatedTextSelection(rows) ?: return@synchronized ClipboardBulkResult.STALE
        if (entries.values.any { it.isPinned }) return@synchronized ClipboardBulkResult.PINNED
        try {
            val sql = db.writableDatabase
            sql.beginTransaction()
            try {
                for (ids in entries.keys.chunked(500)) {
                    val placeholders = ids.joinToString(",") { "?" }
                    if (sql.delete(TABLE, "$COLUMN_FILE IS NULL AND $COLUMN_PINNED = 0 AND $COLUMN_ID IN ($placeholders)",
                            ids.map(Long::toString).toTypedArray()) != ids.size)
                        return@synchronized ClipboardBulkResult.STALE
                }
                if (isLocked()) return@synchronized ClipboardBulkResult.LOCKED
                sql.setTransactionSuccessful()
            } finally {
                sql.endTransaction()
            }
        } catch (_: RuntimeException) {
            return@synchronized ClipboardBulkResult.UNAVAILABLE
        }
        entries.keys.forEach { recentText.remove(it) }
        cache.removeAll { it.id in entries }
        notifyUi { it.onClipsReset() }
        ClipboardBulkResult.DONE
    }

    // Records an explicit selection, not a guarantee that an external editor accepted the paste.
    // A delayed action must not mark a different clip if SQLite reuses an ID.
    internal fun recordTextSelection(entry: ClipboardHistoryEntry, whenSelected: Long): Boolean = synchronized(this) {
        if (entry.filename != null || entry.text.isNullOrEmpty() || cache.none { it === entry } ||
            whenSelected <= (entry.lastUsedAt ?: 0L)) return@synchronized false
        val values = ContentValues(1).apply { put(COLUMN_LAST_USED, whenSelected) }
        if (db.writableDatabase.update(TABLE, values, "$COLUMN_ID = ?", arrayOf(entry.id.toString())) != 1)
            return@synchronized false
        entry.lastUsedAt = whenSelected
        notifyUi { it.onClipsReset() }
        historyRevision.update { it + 1 }
        true
    }

    internal fun folders(): List<ClipboardFolder> = synchronized(this) {
        protectedFolders?.let { return@synchronized it.sortedBy { item -> folderNameKey(item.name) } }
        db.readableDatabase.query(FOLDER_TABLE, arrayOf(COLUMN_ID, "NAME"),
            null, null, null, null, "NAME_KEY", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(ClipboardFolder(cursor.getLong(0), cursor.getString(1)))
            }
        }
    }

    private fun folderNameKey(name: String) = Normalizer.normalize(name.lowercase(Locale.ROOT), Normalizer.Form.NFC)

    // Existing folders are reused on duplicate names and when a backup is restored.
    internal fun ensureFolder(rawName: String): ClipboardFolder? = synchronized(this) {
        val name = rawName.trim()
        if (name.isBlank() || name.codePointCount(0, name.length) > 80 ||
            name.any { Character.isISOControl(it) }) return@synchronized null
        val key = folderNameKey(name)
        val sql = db.writableDatabase
        if (folderCrypto != null && protectedFolders != null) {
            protectedFolders.firstOrNull { folderNameKey(it.name) == key }?.let { return@synchronized it }
            return@synchronized sql.transaction {
                val placeholder = ContentValues(2).apply {
                    put("NAME", "")
                    put("NAME_KEY", opaqueFolderSlot())
                }
                val id = insertOrThrow(FOLDER_TABLE, null, placeholder)
                val values = ContentValues(1).apply { put(COLUMN_FOLDER_CIPHER, folderCrypto.seal(id, name)) }
                check(update(FOLDER_TABLE, values, "$COLUMN_ID = ?", arrayOf(id.toString())) == 1)
                ClipboardFolder(id, name)
            }.also { protectedFolders.add(it) }
        }
        val values = ContentValues(2).apply {
            put("NAME", name)
            put("NAME_KEY", key)
        }
        sql.insertWithOnConflict(FOLDER_TABLE, null, values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE)
        sql.query(FOLDER_TABLE, arrayOf(COLUMN_ID, "NAME"), "NAME_KEY = ?",
            arrayOf(key), null, null, null).use {
            if (it.moveToFirst()) ClipboardFolder(it.getLong(0), it.getString(1)) else null
        }
    }

    internal fun changeFolder(id:Long, newName:String?):Boolean = synchronized(this) {
        val key=folderCrypto ?: return@synchronized false
        val list=protectedFolders ?: return@synchronized false
        val item=list.firstOrNull { it.id==id } ?: return@synchronized false
        val name=newName?.trim()
        val args=arrayOf(id.toString())
        if(name!=null) {
            if(name.isBlank() || name.length>80 || name.any { Character.isISOControl(it) } ||
                list.any { it.id!=id && folderNameKey(it.name)==folderNameKey(name) }) return@synchronized false
            val v=ContentValues().apply { put(COLUMN_FOLDER_CIPHER,key.seal(id,name)) }
            if(db.writableDatabase.update(FOLDER_TABLE,v,"ID=?",args)!=1) return@synchronized false
            list[list.indexOf(item)]=ClipboardFolder(id,name)
        } else {
            db.writableDatabase.transaction {
                update(TABLE,ContentValues().apply { putNull(COLUMN_FOLDER) },"FOLDER_ID=?",args)
                check(delete(FOLDER_TABLE,"ID=?",args)==1)
            }
            list.remove(item)
            cache.filter { it.folderId==id }.forEach { it.folderId=null }
        }
        notifyUi { it.onClipsReset() }
        true
    }

    internal fun editText(
        row: ClipboardTextRow, newText: String, destination: Long? = row.folderId, title:String=row.entry.title,
    ): ClipboardTextEdit = synchronized(this) {
        if (newText.isBlank() && newText != row.text) return@synchronized ClipboardTextEdit.EMPTY
        val entry = cache.firstOrNull { it === row.entry }
        if (entry == null || entry.filename != null || entry.text != row.text || entry.folderId != row.folderId)
            return@synchronized ClipboardTextEdit.STALE
        val textChanged = newText != row.text
        if(title.length>120 || title.any { Character.isISOControl(it) }) return@synchronized ClipboardTextEdit.UNAVAILABLE
        if (!textChanged && destination == row.folderId && title==entry.title) return@synchronized ClipboardTextEdit.SAVED
        if (textChanged && cache.any { it !== entry && it.filename == null && it.matches(newText) })
            return@synchronized ClipboardTextEdit.DUPLICATE
        val changed = try {
            val values = ContentValues(3).apply {
                if (crypto == null) put(COLUMN_TEXT, newText)
                else if (textChanged) {
                    put(COLUMN_CIPHER, crypto.seal(entry.id, newText))
                    putNull(COLUMN_TEXT)
                }
                if(title!=entry.title) {
                    if(title.isEmpty()) putNull("TITLE_CIPHER")
                    else put("TITLE_CIPHER",checkNotNull(titleKey).seal(entry.id,title))
                }
                put(COLUMN_FOLDER, destination)
            }
            val sql = db.writableDatabase
            if (destination != null && !sql.query(FOLDER_TABLE, arrayOf(COLUMN_ID), "$COLUMN_ID = ?",
                    arrayOf(destination.toString()), null, null, null).use { it.moveToFirst() })
                return@synchronized ClipboardTextEdit.STALE
            if (crypto == null)
                sql.update(TABLE, values, "$COLUMN_ID = ? AND $COLUMN_TEXT = ?", arrayOf(entry.id.toString(), row.text))
            else sql.update(TABLE, values, "$COLUMN_ID = ? AND $COLUMN_CIPHER IS NOT NULL", arrayOf(entry.id.toString()))
        } catch (_: Exception) {
            return@synchronized ClipboardTextEdit.UNAVAILABLE
        }
        if (changed != 1) return@synchronized ClipboardTextEdit.STALE
        entry.text = newText
        boundText(entry, newText)
        entry.title=title
        entry.folderId = destination
        notifyUi { it.onClipsReset() }
        ClipboardTextEdit.SAVED
    }

    // Merge only new text. Existing clips and media are never overwritten by a backup.
    internal fun mergeBackup(rows: List<SavedClip>, locked: () -> Boolean) = synchronized(this) {
        check(crypto != null && folderCrypto != null && !locked())
        val seen = cache.mapNotNull { it.text }.toMutableSet()
        try {
            db.writableDatabase.transaction {
                for (clip in rows) {
                    if (!seen.add(clip.text)) continue
                    check(!locked())
                    val folder = clip.folder?.let { checkNotNull(ensureFolder(it)).id }
                    insertNewEntry(clip.time, clip.pinned, clip.text, null, null, null, folder,clip.used,restoring=true)
                    if(clip.title.isNotBlank()) {
                        val row=cache.last()
                        val values=ContentValues().apply { put("TITLE_CIPHER",checkNotNull(titleKey).seal(row.id,clip.title)) }
                        check(update(TABLE,values,"ID=?",arrayOf(row.id.toString()))==1)
                    }
                }
                check(!locked())
            }
        } finally { reloadAfterRestore() }
    }

    @Synchronized fun count() = cache.size

    internal fun reloadAfterRestore() = synchronized(this) {
        if (folderCrypto != null && protectedFolders != null) {
            val current = readProtectedFolders(folderCrypto)
            protectedFolders.clear()
            protectedFolders.addAll(current)
        }
        val replacement = loadCache()
        recentText.evictAll()
        cache.clear()
        cache.addAll(replacement)
        notifyUi { it.onClipsReset() }
    }

    fun sort() = cache.sort()

    fun togglePinned(entry: ClipboardHistoryEntry): Boolean = synchronized(this) {
        val oldPos = cache.indexOfFirst { it === entry }
        if (oldPos < 0) return@synchronized false
        val newPinned = !entry.isPinned
        val newTime = if (!BuildConfig.NATIQ) System.currentTimeMillis() else entry.timeStamp
        val cv = ContentValues(2).apply {
            put(COLUMN_PINNED, newPinned)
            if (!BuildConfig.NATIQ) put(COLUMN_TIMESTAMP, newTime)
        }
        if (db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ?", arrayOf(entry.id.toString())) != 1)
            return@synchronized false
        entry.isPinned = newPinned
        entry.timeStamp = newTime
        cache.sort()
        val newPos = cache.indexOf(entry)
        notifyUi { it.onClipMoved(oldPos, newPos) }
        true
    }

    fun deleteUnpinnedEntry(entry: ClipboardHistoryEntry): Boolean = synchronized(this) {
        val index = cache.indexOfFirst { it === entry && !it.isPinned }
        if (index < 0) return@synchronized false
        delete(listOf(cache[index]))
        notifyUi { it.onClipsRemoved(index, 1) }
        true
    }

    private fun delete(entries: List<ClipboardHistoryEntry>) = synchronized(this) {
        if (entries.isEmpty()) return@synchronized
        db.writableDatabase.delete(TABLE, "$COLUMN_ID IN (${entries.joinToString(",") { it.id.toString() }})", null)
        entries.forEach { recentText.remove(it.id) }
        cache.removeAll(entries)
        entries.forEach { removeStoredAsset(it.filename) }
    }

    @Synchronized fun clearOldClips(now: Boolean = false) {
        if (listener != null)
            return // never clear when clipboard is visible
        if (!now && lastClearOldClips > SystemClock.elapsedRealtime() - 5 * 1000)
            return

        lastClearOldClips = SystemClock.elapsedRealtime()
        val retentionTime = if (BuildConfig.NATIQ) {
            val minutes = retentionPrefs?.getInt(NATIQ_RETENTION, 0) ?: 0
            if (!finiteRetention(minutes) && !finiteRetention(retentionPrefs?.getInt("n5_media",0) ?: 0)) return
            minutes.toLong()
        } else Settings.getValues()?.mClipboardHistoryRetentionTime ?: 121L
        if (!BuildConfig.NATIQ && retentionTime > 120) return
        val minTime = System.currentTimeMillis() - retentionTime * 60 * 1000L
        val media=retentionPrefs?.getInt("n5_media",0) ?: 0
        val nowAt=System.currentTimeMillis()
        val toRemove = cache.filter {
            val policy=if(it.filename==null) retentionTime.toInt() else media
            !it.isPinned && if(BuildConfig.NATIQ) finiteRetention(policy) && it.timeStamp<nowAt-policy*60000L
                else it.timeStamp<minTime
        }
        delete(toRemove)
        if (toRemove.isNotEmpty()) notifyUi { it.onClipsReset() }
    }

    fun clearNonPinned(): Boolean = synchronized(this) {
        val unpinned = cache.filterNot { it.isPinned }
        if (unpinned.isEmpty()) return@synchronized true
        try {
            db.writableDatabase.transactionPreservingFailure {
                for (batch in unpinned.chunked(500)) {
                    val placeholders = batch.joinToString(",") { "?" }
                    // Require the durable pin state as well as the cached selection.
                    if (delete(TABLE, "$COLUMN_PINNED = 0 AND $COLUMN_ID IN ($placeholders)",
                            batch.map { it.id.toString() }.toTypedArray()) != batch.size) {
                        return@synchronized false
                    }
                }
            }
        } catch (_: RuntimeException) {
            return@synchronized false
        }
        unpinned.forEach { recentText.remove(it.id) }
        cache.removeAll(unpinned.toSet())
        unpinned.forEach { removeStoredAsset(it.filename) }
        notifyUi { it.onClipsReset() }
        true
    }

    fun clear() = synchronized(this) {
        val previousCount = count()
        if (previousCount == 0) return@synchronized
        db.writableDatabase.delete(TABLE, null, null)
        recentText.evictAll()
        cache.clear()
        notifyUi { it.onClipsRemoved(0, previousCount) }
    }

    fun cleanupFiles(prefs: SharedPreferences, pruneProtectedOrphans: Boolean = false): Unit = synchronized(this) {
        if (pruneProtectedOrphans) media?.removeOrphans(cache.mapNotNull { parseProtectedClipboardFilename(it.filename) }.toSet())
        if (!prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)) {
            delete(cache.filter { it.filename != null && !it.isPinned })
            return
        }

        val files = clipFilesDir.listFiles()?.toMutableList() ?: return
        val fnames = files.mapTo(HashSet()) { it.name }
        val entries = cache.filter { it.filename != null && !it.filename.startsWith(CLIPBOARD_MEDIA_PREFIX) }
        val enames = entries.mapTo(HashSet()) { it.filename }

        val filesToRemove = files.filter { it.name !in enames }
        val entriesToRemove = entries.filter { it.filename!! !in fnames }
        if (filesToRemove.isEmpty() && entriesToRemove.isEmpty()) {
            deleteIfSizeExceeded(prefs)
            return
        }

        Log.w(TAG, "deleting ${filesToRemove.size} files and ${entriesToRemove.size} clipboard entries")
        filesToRemove.forEach { it.delete() }
        delete(entriesToRemove)

        deleteIfSizeExceeded(prefs)
    }

    companion object {
        private const val TAG = "ClipboardDao"
        private val legacyImageName = Regex("[0-9a-f]{64}(?:[.][A-Za-z0-9]{1,16})?")

        private const val TABLE = "CLIPBOARD"
        private const val FOLDER_TABLE = "CLIPBOARD_FOLDER"
        private const val COLUMN_FOLDER_CIPHER = "NAME_CIPHER"
        private const val COLUMN_FOLDER = "FOLDER_ID"
        private const val COLUMN_CIPHER = "TEXT_CIPHER"
        // it's possible timestamp is not unique, so we use a separate ID
        // ID is generated and returned on insert, see https://sqlite.org/rowidtable.html
        private const val COLUMN_ID = "ID"
        private const val COLUMN_TIMESTAMP = "TIMESTAMP"
        private const val COLUMN_LAST_USED = "LAST_USED"
        private const val COLUMN_PINNED = "PINNED"
        private const val COLUMN_TEXT = "TEXT" // we could enforce unique text, but that's only necessary if we can drop the cache (later)
        private const val COLUMN_MEDIA_FINGERPRINT = "MEDIA_FINGERPRINT"
        private const val COLUMN_FILE = "FILE" // path relative to files dir
        private const val COLUMN_MIME_TYPE = "MIME_TYPE" // for files, actually a list of mime types according to clipboard description
        const val CREATE_TABLE = """
            CREATE TABLE $TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_PINNED TINYINT NOT NULL,
                $COLUMN_TEXT TEXT
            )
        """

        const val ADD_MEDIA_FINGERPRINT_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_MEDIA_FINGERPRINT TEXT"
        const val CREATE_MEDIA_FINGERPRINT_INDEX = "CREATE INDEX CLIPBOARD_MEDIA_MATCH ON $TABLE ($COLUMN_MEDIA_FINGERPRINT) WHERE $COLUMN_MEDIA_FINGERPRINT IS NOT NULL"
        const val ADD_FILE_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_FILE TEXT"
        const val ADD_MIME_TYPE_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_MIME_TYPE TEXT"
        const val CREATE_FOLDERS = """
            CREATE TABLE $FOLDER_TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                NAME TEXT NOT NULL,
                NAME_KEY TEXT NOT NULL UNIQUE
            )
        """
        const val ADD_FOLDER_CIPHER_COLUMN = "ALTER TABLE $FOLDER_TABLE ADD COLUMN $COLUMN_FOLDER_CIPHER BLOB"
        const val ADD_LAST_USED_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_LAST_USED INTEGER"
        const val ADD_CIPHER_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_CIPHER BLOB"
        const val ADD_FOLDER_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_FOLDER INTEGER REFERENCES $FOLDER_TABLE($COLUMN_ID)"


        @Volatile private var instance: ClipboardDao? = null
        @Volatile private var retryNotBefore = 0L
        private val initializing = AtomicBoolean(false)
        private val initialized = MutableStateFlow<ClipboardDao?>(null)
        val availability = initialized.asStateFlow()
        lateinit var clipFilesDir: File
            private set

        /** Returns the instance or creates a new one. Returns null if instance can't be created (e.g. no access to db due to device being locked) */
        internal fun waitingForRetry() = instance == null && SystemClock.elapsedRealtime() < retryNotBefore

        fun getInstance(context: Context): ClipboardDao? {
            instance?.let { return it }
            if (BuildConfig.NATIQ && Build.VERSION.SDK_INT >= 24 &&
                context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return null
            if (SystemClock.elapsedRealtime() < retryNotBefore) return null
            val app = context.applicationContext
            if (BuildConfig.NATIQ && Looper.myLooper() == Looper.getMainLooper()) {
                if (initializing.compareAndSet(false, true)) {
                    CoroutineScope(Dispatchers.IO).launch {
                        try { loadInstance(app) } finally { initializing.set(false) }
                    }
                }
                return instance
            }
            return loadInstance(app)
        }

        @Synchronized private fun loadInstance(context: Context): ClipboardDao? {
            instance?.let { return it }
            if (SystemClock.elapsedRealtime() < retryNotBefore) return null
            try {
                val keyProvider = if (BuildConfig.NATIQ) AndroidClipboardKeyProvider else null
                val fingerprintProvider = if (BuildConfig.NATIQ) AndroidClipboardMediaFingerprintKey else null
                val created = ClipboardDao(Database.getInstance(context), keyProvider, context, fingerprintProvider)
                clipFilesDir = File(context.filesDir, "clipboard")
                clipFilesDir.mkdirs()
                if (BuildConfig.NATIQ) created.clearOldClips(now = true)
                created.cleanupFiles(context.prefs(), pruneProtectedOrphans = true)
                instance = created
                initialized.value = created
            } catch (_: Exception) {
                retryNotBefore = SystemClock.elapsedRealtime() + 10_000
                Log.w(TAG, "Clipboard history unavailable")
            }
            return instance
        }

        private fun ClipDescription.getMimeTypes(): List<String> {
            val types = mutableListOf<String>()
            for (i in 0..<mimeTypeCount) {
                types.add(getMimeType(i))
            }
            if (types.isEmpty())
                types.add("*/*")
            return types
        }
    }
}

// Legacy NATIQ ignored the shared slider. Only a new explicit choice may enable expiry.
internal const val NATIQ_RETENTION = "natiq_text_retention_minutes"
internal fun finiteRetention(minutes: Int) = minutes in listOf(60, 360, 1440, 10080, 43200)

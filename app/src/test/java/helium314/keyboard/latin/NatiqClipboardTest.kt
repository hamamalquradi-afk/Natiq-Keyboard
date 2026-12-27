// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Color
import android.os.PowerManager
import android.system.ErrnoException
import android.system.OsConstants
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import androidx.core.content.IntentCompat
import helium314.keyboard.settings.screens.ClipboardShareResult
import helium314.keyboard.settings.screens.copyNatiqClipboardSelection
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.keyboard.clipboard.decodeProtectedClipboardThumbnail
import helium314.keyboard.keyboard.clipboard.protectedThumbnailSample
import helium314.keyboard.latin.database.ClipboardBulkResult
import helium314.keyboard.latin.database.ClipboardPhraseResult
import helium314.keyboard.settings.screens.MAX_INLINE_SHARE_LENGTH
import helium314.keyboard.settings.screens.openNatiqClipboardShare
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardTextOrder
import helium314.keyboard.latin.database.sortedClipboardText
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.database.ClipboardTextCrypto
import helium314.keyboard.latin.database.ClipboardKeyProvider
import helium314.keyboard.latin.database.ClipboardMediaCrypto
import helium314.keyboard.latin.database.ClipboardMediaStore
import helium314.keyboard.latin.database.ProtectedClipboardMediaReader
import helium314.keyboard.latin.database.parseProtectedClipboardFilename
import helium314.keyboard.latin.database.protectedClipboardUriId
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.database.clipboardCopyTime
import helium314.keyboard.latin.database.filterClipboardText
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import javax.crypto.spec.SecretKeySpec
import java.security.GeneralSecurityException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NatiqClipboardTest {
    @Test fun clearHistoryCannotDeleteAClipWhoseDurablePinChanged() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clear-persisted-pin-fixture.db"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 49 }, "AES") }
        try {
            Database(context, name).use { db ->
                val vault = ClipboardDao(db, key)
                vault.addClip(10, false, "Keep after persisted pin")
                vault.addClip(20, false, "Ordinary unpinned")
                vault.addClip(30, true, "Already pinned")
                val stale = vault.getAll().single { it.timeStamp == 10L }
                db.writableDatabase.execSQL("UPDATE CLIPBOARD SET PINNED = 1 WHERE ID = ?",
                    arrayOf(stale.id))
                assertFalse(stale.isPinned)

                vault.clearNonPinned()
                assertEquals(3, vault.getAll().size, "A stale clear must not partially modify the cache")
                val live = ClipboardDao(db, key)
                assertEquals(3, live.getAll().size, "A stale clear must not partially delete durable rows")
                assertTrue(live.getAll().single { it.id == stale.id }.isPinned)
                live.clearNonPinned()
                assertEquals(setOf("Keep after persisted pin", "Already pinned"),
                    live.textHistorySnapshot().map { it.text }.toSet())
                assertTrue(live.getAll().all { it.isPinned })
            }
            Database(context, name).use { db ->
                val retained = ClipboardDao(db, key).textHistorySnapshot()
                assertEquals(setOf("Keep after persisted pin", "Already pinned"), retained.map { it.text }.toSet())
                assertTrue(retained.all { it.entry.isPinned })
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun failedDuplicateTimestampWriteKeepsCachedOrderAndPinnedRowConsistent() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-duplicate-write-fixture.db"
        val provider = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 47 }, "AES") }
        val text = "Pinned duplicate • ناطق"
        try {
            val originalId = Database(context, name).use { db ->
                val vault = ClipboardDao(db, provider)
                vault.addClip(10, true, text)
                vault.addClip(20, true, "Other pinned")
                val original = vault.getAll().single { it.text == text }
                val connection = db.writableDatabase
                connection.execSQL("""
                    CREATE TRIGGER deny_duplicate_timestamp BEFORE UPDATE OF TIMESTAMP ON CLIPBOARD
                    BEGIN SELECT RAISE(ABORT, 'fixture rejects timestamp write'); END
                """.trimIndent())
                assertFailsWith<SQLiteConstraintException> { vault.addClip(30, false, text) }
                assertEquals(listOf(20L, 10L), vault.getAll().map { it.timeStamp })
                assertTrue(original.isPinned)
                connection.rawQuery("SELECT TIMESTAMP FROM CLIPBOARD WHERE ID = ?",
                    arrayOf(original.id.toString())).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(10L, cursor.getLong(0))
                }

                connection.execSQL("DROP TRIGGER deny_duplicate_timestamp")
                vault.addClip(30, false, text)
                val updated = vault.getAll()
                assertEquals(listOf(30L, 20L), updated.map { it.timeStamp })
                assertEquals(original.id, updated.first().id)
                assertTrue(updated.first().isPinned)
                original.id
            }
            Database(context, name).use { db ->
                val restored = ClipboardDao(db, provider).getAll()
                assertEquals(2, restored.size)
                assertEquals(originalId, restored.first().id)
                assertEquals(30L, restored.first().timeStamp)
                assertEquals(text, restored.first().text)
                assertTrue(restored.first().isPinned)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun pinnedPhraseIsEncryptedPreservesInputAndReusesExistingRows() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-phrase-vault.db"
        val provider = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 33 }, "AES") }
        val phrase = "  مرحبًا\nTest ✅  "
        try {
            Database(context, name).use { db ->
                val vault = ClipboardDao(db, provider)
                assertEquals(ClipboardPhraseResult.SAVED, vault.savePinnedPhrase(phrase, 11) { false })
                assertEquals(ClipboardPhraseResult.SAVED, vault.savePinnedPhrase(phrase, 12) { false })
                val folder = assertNotNull(vault.ensureFolder("Replies"))
                vault.insertNewEntry(21, false, "Already exists", null, null, null, folder.id)
                val existing = vault.textHistorySnapshot().single { it.text == "Already exists" }
                assertEquals(ClipboardPhraseResult.SAVED, vault.savePinnedPhrase("Already exists", 22) { false })
                assertTrue(existing.entry.isPinned)
                assertEquals(21L, existing.entry.timeStamp)
                assertEquals(folder.id, existing.entry.folderId)
                vault.clearNonPinned()
                db.readableDatabase.rawQuery("SELECT TEXT,TEXT_CIPHER FROM CLIPBOARD", null).use { rows ->
                    assertEquals(2, rows.count)
                    while (rows.moveToNext()) {
                        assertTrue(rows.isNull(0))
                        assertTrue(rows.getBlob(1).isNotEmpty())
                    }
                }
            }
            Database(context, name).use { db ->
                val rows = ClipboardDao(db, provider).getAll()
                assertEquals(2, rows.size)
                assertTrue(rows.all { it.isPinned })
                assertEquals(11L, rows.single { it.text == phrase }.timeStamp)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun pinnedPhraseRejectsBlankRelockAndMissingEncryption() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-phrase-locked.db"
        try {
            Database(context, name).use { db ->
                val unprotected = ClipboardDao(db)
                assertEquals(ClipboardPhraseResult.UNAVAILABLE, unprotected.savePinnedPhrase("private", 1) { false })
                val provider = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 34 }, "AES") }
                val vault = ClipboardDao(db, provider)
                assertEquals(ClipboardPhraseResult.EMPTY, vault.savePinnedPhrase(" \n", 2) { false })
                var checks = 0
                assertEquals(ClipboardPhraseResult.LOCKED, vault.savePinnedPhrase("private", 3) { ++checks == 2 })
                assertEquals(emptyList(), vault.getAll())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun bulkCopyPublishesOnlySelectedTextInSelectionOrderAndMarksItSensitive() {
        val context = RuntimeEnvironment.getApplication()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val dao = ClipboardDao(Database.getInstance(context))
        dao.clear()
        try {
            dao.insertNewEntry(1, true, "النص الأول", null, null, null)
            dao.insertNewEntry(2, false, "not selected", null, null, null)
            dao.insertNewEntry(3, false, "last ✅", null, null, null)
            val rows = dao.textHistorySnapshot().associateBy { it.text }
            val chosen = listOf(rows.getValue("last ✅"), rows.getValue("النص الأول"))
            assertEquals(ClipboardBulkResult.DONE, copyNatiqClipboardSelection(context, dao, chosen) { false })
            val clip = assertNotNull(clipboard.primaryClip)
            assertEquals(1, clip.itemCount)
            assertEquals("last ✅\nالنص الأول", clip.getItemAt(0).text.toString())
            assertEquals(true, ClipboardManagerCompat.getClipSensitivity(clip.description))
            assertEquals(3, dao.count())
            assertEquals(ClipboardBulkResult.TOO_LARGE, dao.copyTextSelection(chosen, 3, { false }) {
                error("must not publish")
            })
            var checks = 0
            assertEquals(ClipboardBulkResult.LOCKED, dao.copyTextSelection(chosen, 100, { ++checks == 2 }) {
                error("must not publish after relock")
            })
        } finally {
            ClipboardManagerCompat.clearPrimaryClip(clipboard)
            dao.clear()
        }
    }

    @Test fun bulkDeleteIsAtomicProtectsPinnedRowsAndLeavesUnselectedRows() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            dao.insertNewEntry(1, false, "first", null, null, null)
            dao.insertNewEntry(2, true, "pinned", null, null, null)
            dao.insertNewEntry(3, false, "third", null, null, null)
            dao.insertNewEntry(4, false, "untouched", null, null, null)
            val rows = dao.textHistorySnapshot().associateBy { it.text }
            val chosen = listOf(rows.getValue("first"), rows.getValue("third"))
            assertEquals(ClipboardBulkResult.PINNED,
                dao.deleteTextSelection(chosen + rows.getValue("pinned")) { false })
            var calls = 0
            assertEquals(ClipboardBulkResult.LOCKED, dao.deleteTextSelection(chosen) { ++calls == 2 })
            assertEquals(rows.keys, dao.textHistorySnapshot().map { it.text }.toSet())
            assertEquals(ClipboardBulkResult.DONE, dao.deleteTextSelection(chosen) { false })
            dao.reloadAfterRestore()
            assertEquals(setOf("pinned", "untouched"), dao.textHistorySnapshot().map { it.text }.toSet())
        } finally {
            dao.clear()
        }
    }

    @Test fun staleOrDuplicateBulkSelectionCannotPartiallyDeleteOrCopy() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            dao.insertNewEntry(1, false, "old", null, null, null)
            dao.insertNewEntry(2, false, "keep", null, null, null)
            val rows = dao.textHistorySnapshot().associateBy { it.text }
            val old = rows.getValue("old")
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(old, "updated"))
            val chosen = listOf(rows.getValue("keep"), old)
            assertEquals(ClipboardBulkResult.STALE, dao.deleteTextSelection(chosen) { false })
            assertEquals(ClipboardBulkResult.STALE, dao.copyTextSelection(chosen, 500, { false }) {
                error("stale row")
            })
            val keep = rows.getValue("keep")
            assertEquals(ClipboardBulkResult.STALE, dao.deleteTextSelection(listOf(keep, keep)) { false })
            assertEquals(setOf("updated", "keep"), dao.textHistorySnapshot().map { it.text }.toSet())
        } finally {
            dao.clear()
        }
    }

    @Test fun mediaCryptoRoundTripsBinaryPayloadAndRandomizesCiphertext() {
        val crypto = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 1 }, "AES"))
        val id = UUID(1L, 2L)
        val payload = ByteArray(4096) { it.toByte() }
        val first = crypto.seal(id, payload)
        val second = crypto.seal(id, payload)
        assertFalse(first.contentEquals(second))
        assertContentEquals(payload, crypto.open(id, first))
        assertContentEquals(payload, crypto.open(id, second))
    }

    @Test fun clipboardCryptoPreservesChunkBoundariesAndRejectsMiddleCorruption() {
        val crypto = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 1 }, "AES"))
        val id = UUID(31L, 26L)
        for (size in listOf(32767, 32768, 32769, 131072, 200001)) {
            val payload = ByteArray(size) { (it xor (it shr 13)).toByte() }
            val sealed = crypto.seal(id, payload)
            assertEquals(size + ClipboardMediaCrypto.ENVELOPE_OVERHEAD, sealed.size)
            assertContentEquals(payload, crypto.open(id, sealed))
            sealed[size / 2] = (sealed[size / 2].toInt() xor 1).toByte()
            assertFailsWith<GeneralSecurityException> { crypto.open(id, sealed) }
        }
    }

    @Test fun mediaCryptoRejectsWrongAssetWrongKeyTamperingAndTrailingBytes() {
        val crypto = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 1 }, "AES"))
        val wrongKey = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 2 }, "AES"))
        val id = UUID(1L, 2L)
        val original = crypto.seal(id, ByteArray(1024) { it.toByte() })
        assertFailsWith<GeneralSecurityException> { crypto.open(UUID(1L, 3L), original) }
        assertFailsWith<GeneralSecurityException> { wrongKey.open(id, original) }
        for (offset in listOf(0, 1, 13, original.lastIndex)) {
            val tampered = original.clone().apply { this[offset] = (this[offset].toInt() xor 1).toByte() }
            assertFailsWith<GeneralSecurityException> { crypto.open(id, tampered) }
        }
        assertFailsWith<GeneralSecurityException> { crypto.open(id, original.copyOf(original.lastIndex)) }
        assertFailsWith<GeneralSecurityException> { crypto.open(id, original + 0.toByte()) }
    }

    @Test fun mediaCryptoRejectsEmptyAndOverLimitBuffers() {
        val crypto = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 1 }, "AES"))
        val id = UUID(1L, 2L)
        assertFailsWith<GeneralSecurityException> { crypto.seal(id, byteArrayOf()) }
        assertFailsWith<GeneralSecurityException> { crypto.open(id, byteArrayOf()) }
        val payload = ByteArray(ClipboardMediaCrypto.MAX_CONTENT_BYTES + 1)
        assertFailsWith<GeneralSecurityException> { crypto.seal(id, payload) }
        val atLimit = payload.copyOf(payload.lastIndex)
        val sealed = crypto.seal(id, atLimit)
        assertContentEquals(atLimit, crypto.open(id, sealed))
        assertFailsWith<GeneralSecurityException> { crypto.open(id, sealed + 0.toByte()) }
    }

    @Test fun mediaStoreCommitsOnlyOpaqueEncryptedFilesAndReadsAfterReopen() {
        val context = RuntimeEnvironment.getApplication()
        val crypto = ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 71 }, "AES"))
        val store = ClipboardMediaStore(context, crypto)
        val payload = ByteArray(20_000) { (it % 19).toByte() }
        val first = store.put(payload.inputStream()) { true }
        val second = store.put(payload.inputStream()) { true }
        val directory = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        val file = File(directory, "$first.ncm")
        val other = File(directory, "$second.ncm")
        try {
            assertFalse(first == second)
            assertEquals(setOf(file.name, other.name), directory.list().orEmpty().toSet())
            val encoded = file.readBytes()
            assertFalse(encoded.contentEquals(payload))
            assertFalse(encoded.contentEquals(other.readBytes()))
            assertEquals(payload.size + 29, encoded.size)
            assertContentEquals(payload, ClipboardMediaStore(context, crypto).read(first) { true })
            assertFalse(File(context.filesDir, "clipboard/${file.name}").exists())
            assertFailsWith<GeneralSecurityException> {
                ClipboardMediaStore(context, ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 8 }, "AES")))
                    .read(first) { true }
            }
            other.writeBytes(encoded)
            assertFailsWith<GeneralSecurityException> { store.read(second) { true } }
            encoded[encoded.lastIndex] = (encoded.last().toInt() xor 1).toByte()
            file.writeBytes(encoded)
            assertFailsWith<GeneralSecurityException> { store.read(first) { true } }
        } finally {
            store.delete(first)
            store.delete(second)
        }
        assertTrue(directory.list().orEmpty().isEmpty())
        assertFailsWith<FileNotFoundException> { store.read(first) { true } }
    }

    @Test fun mediaStoreRejectsLockedInterruptedAndOversizedWritesWithoutLeftovers() {
        val context = RuntimeEnvironment.getApplication()
        val store = ClipboardMediaStore(context, ClipboardMediaCrypto(SecretKeySpec(ByteArray(32) { 8 }, "AES")))
        val payload = byteArrayOf(12, 34)
        val directory = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        val keep = store.put(payload.inputStream()) { true }
        val retained = setOf("$keep.ncm")
        try {
            assertFailsWith<FileNotFoundException> { store.put(payload.inputStream()) { false } }
            for (closeOn in 2..4) {
                var checks = 0
                assertFailsWith<FileNotFoundException> { store.put(payload.inputStream()) { ++checks < closeOn } }
                assertEquals(retained, directory.list().orEmpty().toSet())
            }
            var checks = 0
            assertFailsWith<FileNotFoundException> { store.read(keep) { ++checks == 1 } }
            assertFailsWith<IOException> {
                store.put(object : InputStream() {
                    override fun read(): Int = throw IOException("interrupted")
                }) { true }
            }
            assertFailsWith<GeneralSecurityException> { store.put(byteArrayOf().inputStream()) { true } }
            assertFailsWith<IOException> {
                store.put(ByteArray(ClipboardMediaCrypto.MAX_CONTENT_BYTES + 1).inputStream()) { true }
            }
            assertEquals(retained, directory.list().orEmpty().toSet())
            assertContentEquals(payload, store.read(keep) { true })
        } finally {
            store.delete(keep)
        }
    }

    @Test fun protectedImageHistoryUsesOnlyEncryptedFilesAndGatedUriAfterReopen() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-media-flow.db"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 61 }, "AES") }
        val payload = byteArrayOf(17, 3, 45, 9)
        val caption = "Synthetic private image"
        lateinit var token: UUID
        var rowId = 0L
        val directory = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key, context)
                val row = dao.saveProtectedMedia(31, caption, listOf("image/png", "text/plain"),
                    payload.inputStream(), context.prefs()) { true }
                rowId = row.id
                token = assertNotNull(parseProtectedClipboardFilename(row.filename))
                val uri = assertNotNull(row.getContentInfo(context)).contentUri
                assertEquals(token, protectedClipboardUriId(context, uri))
                assertEquals(null, protectedClipboardUriId(context, uri.buildUpon().appendQueryParameter("x", "1").build()))
                assertEquals(null, protectedClipboardUriId(context, uri.buildUpon().appendPath("extra").build()))
                assertEquals(null, protectedClipboardUriId(context, uri.buildUpon().authority("foreign.clipprovider").build()))
                assertEquals(null, protectedClipboardUriId(context, uri.buildUpon().fragment("fake").build()))
                assertEquals(listOf("image/png"), row.mimeTypes)
                assertEquals(payload.size.toLong(), dao.protectedMediaLength(token))
                assertEquals(setOf("$token.ncm"), directory.list().orEmpty().toSet())
                assertFalse(File(directory, "$token.ncm").readBytes().contentEquals(payload))
                assertFalse(File(context.filesDir, "temp_clip").exists())
                db.readableDatabase.rawQuery("SELECT TEXT,TEXT_CIPHER,FILE FROM CLIPBOARD", null).use {
                    assertTrue(it.moveToFirst())
                    assertTrue(it.isNull(0))
                    assertTrue(it.getBlob(1).isNotEmpty())
                    assertEquals(row.filename, it.getString(2))
                }
                var reads = 0
                assertFailsWith<FileNotFoundException> {
                    dao.saveProtectedMedia(32, null, listOf("image/png"), payload.inputStream(), context.prefs()) { ++reads < 7 }
                }
                assertEquals(setOf("$token.ncm"), directory.list().orEmpty().toSet())
                assertEquals(1, dao.count())
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key, context)
                assertEquals(caption, dao.findById(rowId)?.text)
                assertContentEquals(payload, dao.readProtectedMedia(token) { true })
                assertFailsWith<FileNotFoundException> { dao.readProtectedMedia(token) { false } }
                assertTrue(dao.deleteUnpinnedEntry(assertNotNull(dao.findById(rowId))))
                assertFailsWith<FileNotFoundException> { dao.readProtectedMedia(token) { true } }
                assertEquals(0, dao.count())
            }
            assertTrue(directory.list().orEmpty().isEmpty())
        } finally {
            context.deleteDatabase(name)
            directory.deleteRecursively()
        }
    }

    @Test fun protectedImageReaderSeeksAndRevokesBeforeCopyingMoreBytesOnRelock() {
        var unlocked = true
        var releases = 0
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val destination = ByteArray(4)
        val reader = ProtectedClipboardMediaReader(bytes, { unlocked }) { releases++ }
        assertEquals(5L, reader.onGetSize())
        assertEquals(2, reader.onRead(3, 4, destination))
        assertContentEquals(byteArrayOf(4, 5, 0, 0), destination)
        assertEquals(0, reader.onRead(99L, 4, destination))
        assertEquals(OsConstants.EINVAL, assertFailsWith<ErrnoException> { reader.onRead(-1, 4, destination) }.errno)
        unlocked = false
        destination.fill(0)
        assertEquals(OsConstants.EACCES, assertFailsWith<ErrnoException> { reader.onRead(0, 4, destination) }.errno)
        assertContentEquals(ByteArray(bytes.size), bytes)
        assertContentEquals(ByteArray(destination.size), destination)
        reader.onRelease()
        assertEquals(1, releases)
    }

    @Test fun protectedThumbnailSamplerBoundsLongEdgesAndRejectsVeryLargeSources() {
        assertEquals(1, protectedThumbnailSample(200, 99, 320))
        assertEquals(4, protectedThumbnailSample(1024, 512, 320))
        assertEquals(8, protectedThumbnailSample(65, 1025, 256))
        assertEquals(2, protectedThumbnailSample(640, 200, 999))
        assertEquals(1, protectedThumbnailSample(1, 1, 0))
        assertEquals(null, protectedThumbnailSample(0, 512, 320))
        assertEquals(null, protectedThumbnailSample(16_385, 1, 320))
        assertEquals(null, protectedThumbnailSample(12_000, 12_000, 320))
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun protectedThumbnailDecodesSyntheticPixelsWithinTileAndRejectsCorruption() {
        val original = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream()
        try {
            original.eraseColor(Color.GREEN)
            assertTrue(original.compress(Bitmap.CompressFormat.PNG, 100, png))
            val tile = assertNotNull(decodeProtectedClipboardThumbnail(png.toByteArray(), 320))
            try {
                assertEquals(256, tile.width)
                assertEquals(128, tile.height)
                assertEquals(Color.GREEN, tile.getPixel(10, 10))
            } finally {
                tile.recycle()
            }
            assertEquals(null, decodeProtectedClipboardThumbnail(byteArrayOf(22, 9, 5, 1), 320))
        } finally {
            original.recycle()
        }
    }

    @Test fun legacyImagesMigrateOncePreservingIdentitiesAndSharedFileLifetime() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-legacy-images.db"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 21 }, "AES") }
        val root = File(context.cacheDir, "legacy-clipboard-fixture").apply { mkdirs() }
        val payload = byteArrayOf(14, 5, 71, 32, 99)
        val filename = ChecksumCalculator.checksum(payload.inputStream()) + ".png"
        val source = File(root, filename).apply { writeBytes(payload) }
        val unrelated = File(root, "legacy-note.txt").apply { writeText("leave intact") }
        val encrypted = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key, context)
                val folder = assertNotNull(dao.ensureFolder("Images"))
                dao.insertNewEntry(9, true, "Pinned caption", filename, listOf("image/png"), null, folder.id, 13)
                dao.insertNewEntry(17, false, "Other caption", filename, listOf("image/png"), null)
                val pinnedId = dao.getAll().single { it.isPinned }.id
                val otherId = dao.getAll().single { !it.isPinned }.id
                assertEquals(0, dao.migrateLegacyImages(root) { false })
                assertContentEquals(payload, source.readBytes())
                assertEquals(1, dao.migrateLegacyImages(root) { true })
                assertFalse(source.exists())
                assertEquals("leave intact", unrelated.readText())
                assertEquals(0, dao.migrateLegacyImages(root) { true })
                val pinned = assertNotNull(dao.findById(pinnedId))
                val other = assertNotNull(dao.findById(otherId))
                assertTrue(pinned.isPinned)
                assertEquals(9L, pinned.timeStamp)
                assertEquals(13L, pinned.lastUsedAt)
                assertEquals(folder.id, pinned.folderId)
                assertEquals("Pinned caption", pinned.text)
                assertEquals("Other caption", other.text)
                assertEquals(17L, other.timeStamp)
                assertEquals(listOf("image/png"), pinned.mimeTypes)
                assertEquals(pinned.filename, other.filename)
                val token = assertNotNull(parseProtectedClipboardFilename(pinned.filename))
                assertEquals(setOf("$token.ncm"), encrypted.list().orEmpty().toSet())
                assertContentEquals(payload, dao.readProtectedMedia(token) { true })
                assertTrue(dao.deleteUnpinnedEntry(other))
                assertContentEquals(payload, dao.readProtectedMedia(token) { true })
                Database(context, name).use { reopened ->
                    val reopenedDao = ClipboardDao(reopened, key, context)
                    assertEquals(pinned.id, reopenedDao.protectedMediaInfo(token)?.id)
                    assertContentEquals(payload, reopenedDao.readProtectedMedia(token) { true })
                    assertTrue(reopenedDao.togglePinned(assertNotNull(reopenedDao.findById(pinned.id))))
                    assertTrue(reopenedDao.deleteUnpinnedEntry(assertNotNull(reopenedDao.findById(pinned.id))))
                }
                assertTrue(encrypted.list().orEmpty().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
            root.deleteRecursively()
            encrypted.deleteRecursively()
        }
    }

    @Test fun legacyImageMigrationLeavesCorruptOversizeAndRelockedSourcesIntact() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-legacy-images-refuse.db"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 19 }, "AES") }
        val root = File(context.cacheDir, "legacy-refusal-fixture").apply { mkdirs() }
        val valid = byteArrayOf(5, 9, 1)
        val filename = ChecksumCalculator.checksum(valid.inputStream()) + ".png"
        val source = File(root, filename).apply { writeBytes(valid) }
        val corrupt = File(root, "${"0".repeat(64)}.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val huge = File(root, "${"2".repeat(64)}.png")
        RandomAccessFile(huge, "rw").use { it.setLength(ClipboardMediaCrypto.MAX_CONTENT_BYTES + 1L) }
        val unknown = File(root, "unrecognized.png").apply { writeBytes(byteArrayOf(22)) }
        val encrypted = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key, context)
                listOf(source, corrupt, huge, unknown).forEachIndexed { index, file ->
                    dao.insertNewEntry(index.toLong(), true, null, file.name, listOf("image/png"), null)
                }
                // Latest captured source is tried first; flip the gate in the SQLite update.
                val original = dao.getAll().single { it.filename == source.name }
                dao.insertNewEntry(100, true, null, source.name, listOf("image/png"), null)
                assertNotNull(dao.findById(original.id))
                var checks = 0
                assertEquals(0, dao.migrateLegacyImages(root) { ++checks < 10 })
                assertTrue(checks >= 10)
                assertContentEquals(valid, source.readBytes())
                assertEquals(filename, dao.findById(original.id)?.filename)
                assertTrue(encrypted.list().orEmpty().isEmpty())
                assertEquals(1, dao.migrateLegacyImages(root) { true })
                assertFalse(source.exists())
                assertTrue(corrupt.exists() && huge.exists() && unknown.exists())
                assertEquals(5, dao.count())
                assertEquals(1, encrypted.list().orEmpty().size)
            }
        } finally {
            context.deleteDatabase(name)
            root.deleteRecursively()
            encrypted.deleteRecursively()
        }
    }

    @Test fun duplicateProtectedCapturesReuseTheAuthenticatedRowAcrossReopenAndPreservePins() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-secure-matches.db"
        val encryption = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 41 }, "AES") }
        val matching = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 23 }, "HmacSHA256") }
        val payload = byteArrayOf(3, 5, 2, 7)
        val encrypted = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        var rowId = 0L
        lateinit var firstName: String
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, encryption, context, matching)
                val first = dao.saveProtectedMedia(15, "Original", listOf("image/png"),
                    payload.inputStream(), context.prefs()) { true }
                rowId = first.id
                firstName = checkNotNull(first.filename)
                assertTrue(dao.togglePinned(first))
                assertEquals(1, encrypted.list().orEmpty().size)
                val rawHash = ChecksumCalculator.checksum(payload.inputStream())
                db.readableDatabase.rawQuery("SELECT MEDIA_FINGERPRINT FROM CLIPBOARD", null).use {
                    assertTrue(it.moveToFirst())
                    assertEquals(64, it.getString(0).length)
                    assertFalse(rawHash == it.getString(0))
                }
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, encryption, context, matching)
                val existing = dao.saveProtectedMedia(21, "Duplicate caption", listOf("image/png"),
                    payload.inputStream(), context.prefs()) { true }
                assertEquals(rowId, existing.id)
                assertEquals(firstName, existing.filename)
                assertEquals("Original", existing.text)
                assertEquals(21L, existing.timeStamp)
                assertTrue(existing.isPinned)
                assertEquals(1, dao.count())
                assertEquals(1, encrypted.list().orEmpty().size)
                val variant = dao.saveProtectedMedia(22, null, listOf("image/jpeg"),
                    payload.inputStream(), context.prefs()) { true }
                assertFalse(variant.id == existing.id)
                assertEquals(2, dao.count())
            }
        } finally {
            context.deleteDatabase(name)
            encrypted.deleteRecursively()
        }
    }

    @Test fun corruptProtectedMatchDoesNotDiscardNewBytesAndMissingIndexKeyDoesNotRotate() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-secure-invalid-match.db"
        val encryption = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 13 }, "AES") }
        val matching = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 21 }, "HmacSHA256") }
        val payload = byteArrayOf(9, 8, 3, 5)
        val encrypted = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, encryption, context, matching)
                val old = dao.saveProtectedMedia(10, null, listOf("image/png"),
                    payload.inputStream(), context.prefs()) { true }
                val broken = File(encrypted, "${parseProtectedClipboardFilename(old.filename)}.ncm")
                broken.writeBytes(byteArrayOf(0, 0, 0))
                val fresh = dao.saveProtectedMedia(11, null, listOf("image/png"),
                    payload.inputStream(), context.prefs()) { true }
                assertFalse(fresh.id == old.id)
                val id = assertNotNull(parseProtectedClipboardFilename(fresh.filename))
                assertContentEquals(payload, dao.readProtectedMedia(id) { true })
                assertEquals(2, dao.count())
            }
            Database(context, name).use { db ->
                val missing = ClipboardKeyProvider { allowCreate ->
                    assertFalse(allowCreate)
                    throw GeneralSecurityException("Synthetic index key unavailable")
                }
                val dao = ClipboardDao(db, encryption, context, missing)
                val captured = dao.saveProtectedMedia(12, null, listOf("image/png"),
                    payload.inputStream(), context.prefs()) { true }
                assertEquals(3, dao.count())
                val id = assertNotNull(parseProtectedClipboardFilename(captured.filename))
                assertContentEquals(payload, dao.readProtectedMedia(id) { true })
                db.readableDatabase.rawQuery("SELECT MEDIA_FINGERPRINT FROM CLIPBOARD WHERE ID = ?",
                    arrayOf(captured.id.toString())).use {
                    assertTrue(it.moveToFirst())
                    assertTrue(it.isNull(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
            encrypted.deleteRecursively()
        }
    }

    @Test fun noCaptureWithoutEditorOrForProtectedFields() {
        val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        assertTrue(canCaptureNatiqClipboard(editor, incognito = false, cachedPassword = false))
        assertFalse(canCaptureNatiqClipboard(null, incognito = false, cachedPassword = false))
        assertFalse(canCaptureNatiqClipboard(editor, incognito = true, cachedPassword = false))
        assertFalse(canCaptureNatiqClipboard(editor, incognito = false, cachedPassword = true))
        editor.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        assertFalse(canCaptureNatiqClipboard(editor, incognito = false, cachedPassword = false))
        editor.imeOptions = 0
        for (type in listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )) {
            editor.inputType = type
            assertFalse(canCaptureNatiqClipboard(editor, incognito = false, cachedPassword = false))
        }
    }

    @Test fun encryptedTenThousandRowsSurviveRetryAndReopen() {
        val ctx=RuntimeEnvironment.getApplication()
        val name="natiq-107-bulk.db"
        val key=ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 9 }, "AES") }
        val rows=(1..10001).map { helium314.keyboard.latin.database.SavedClip("سجل $it",it%100==0,it.toLong(),null) }
        try {
            Database(ctx,name).use { db ->
                val dao=ClipboardDao(db,key,ctx)
                dao.mergeBackup(rows.take(1)) { false }
                var checks=0
                val failure=runCatching { dao.mergeBackup(rows) { ++checks>20 } }
                assertTrue(failure.isFailure)
                assertEquals(1,dao.count())
                dao.mergeBackup(rows) { false }
                dao.mergeBackup(rows) { false }
                assertEquals(10001,dao.count())
            }
            Database(ctx,name).use { db ->
                val dao=ClipboardDao(db,key,ctx)
                assertEquals(rows.map { it.text }.toSet(),dao.textHistorySnapshot().map { it.text }.toSet())
                assertEquals(100,dao.getAll().count { it.isPinned })
            }
        } finally { ctx.deleteDatabase(name) }
    }

    @Test fun fieldRetentionIsOptInAndPreservesPinnedCiphertextAcrossReopen() {
        val context = RuntimeEnvironment.getApplication()
        val pref = helium314.keyboard.latin.database.NATIQ_RETENTION
        assertTrue(helium314.keyboard.settings.screens.createPreferencesSettings(context).any { it.key == pref })
        val name = "natiq-field-expiry.db"
        val provider = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 7 }, "AES") }
        try {
            context.prefs().edit { putInt(pref, 0) }
            Database(context,name).use { db ->
                val dao = ClipboardDao(db,provider,context)
                dao.addClip(1,true,"مثبت")
                dao.addClip(2,false,"old")
                dao.addClip(System.currentTimeMillis(),false,"new")
                dao.clearOldClips(true)
                assertEquals(3,dao.count())
            }
            Database(context,name).use { db ->
                val dao = ClipboardDao(db,provider,context)
                assertEquals(3,dao.count())
                context.prefs().edit { putInt(pref,60) }
                dao.clearOldClips(true)
                assertEquals(setOf("مثبت","new"),dao.textHistorySnapshot().map { it.text }.toSet())
            }
        } finally {
            context.prefs().edit { remove(pref) }
            context.deleteDatabase(name)
        }
    }

    @Test fun previewDoesNotExpireHistoryWithALegacyTimeLimit() {
        val context = RuntimeEnvironment.getApplication()
        Settings.init(context)
        SubtypeSettings.init(context)
        context.prefs().edit { putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 1) }
        Settings.getInstance().loadSettings(context)
        assertEquals(1L, Settings.getValues().mClipboardHistoryRetentionTime)
        val dao = ClipboardDao(Database.getInstance(context))
        dao.clear()
        try {
            dao.insertNewEntry(1, false, "old but intentionally kept", null, null, null)
            dao.clearOldClips(now = true)
            assertEquals("old but intentionally kept", dao.getAll().single().text)
        } finally {
            dao.clear()
            context.prefs().edit { remove(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME) }
        }
    }

    @Test fun searchesArabicEnglishAndCanonicalUnicodeWithoutChangingText() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            val original = "Cafe\u0301 — موعد المدرسة"
            dao.insertNewEntry(1, false, original, null, null, null)
            dao.insertNewEntry(2, false, "other", null, null, null)
            val rows = dao.textHistorySnapshot()
            assertEquals(listOf(original), filterClipboardText(rows, " CAFÉ ").map { it.text })
            assertEquals(listOf(original), filterClipboardText(rows, "المدرس").map { it.text })
            assertTrue(filterClipboardText(rows, "unmatched").isEmpty())
            assertEquals(2, filterClipboardText(rows, "").size)
        } finally {
            dao.clear()
        }
    }

    @Test fun clipboardArabicSearchIgnoresOptionalVowelsAndStretchButPreservesSpellingAndText() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-search-arabic-marks-fixture.db"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 50 }, "AES") }
        val school = "مَـوْعِد المَدْرَسَة — Café"
        val mother = "أُمّ"
        val plain = "امتحان"
        try {
            Database(context, name).use { db ->
                val vault = ClipboardDao(db, key)
                vault.addClip(10, false, school)
                vault.addClip(20, false, mother)
                vault.addClip(30, false, plain)
            }
            Database(context, name).use { db ->
                val rows = ClipboardDao(db, key).textHistorySnapshot()
                assertEquals(listOf(school), filterClipboardText(rows, "موعد المدرسة").map { it.text })
                assertEquals(listOf(school), filterClipboardText(rows, "مَوْعِد").map { it.text })
                assertEquals(listOf(school), filterClipboardText(rows, "CAFÉ").map { it.text })
                assertEquals(listOf(mother), filterClipboardText(rows, "أم").map { it.text })
                assertTrue(filterClipboardText(rows, "ام").none { it.text == mother })
                assertTrue(filterClipboardText(rows, "المدرسه").isEmpty())
                assertTrue(filterClipboardText(rows, "ِـ").size < rows.size)
                assertEquals(setOf(school, mother, plain), rows.map { it.text }.toSet())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun filtersLinksByFolderWithoutRewritingLongOrMixedText() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            val original = "  HTTPS://example.com/path?key=value%20one#fragment  "
            val folder = assertNotNull(dao.ensureFolder("روابط"))
            dao.insertNewEntry(1, false, original, null, null, null)
            for (value in listOf("https://other.example.org/", "prefix https://example.com",
                "https://user:pass@example.com/", "javascript:alert(0)", "https://", "نص مختلط")) {
                dao.addClip(2, false, value)
            }
            val row = dao.textHistorySnapshot().single { it.text == original }
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, original, folder.id))
            val snapshots = dao.textHistorySnapshot()
            assertEquals(listOf(original), filterClipboardText(snapshots, "value", folder.id, linksOnly = true)
                .map { it.text })
            assertEquals(2, filterClipboardText(snapshots, "", linksOnly = true).size)
            assertEquals(7, filterClipboardText(snapshots, "").size)
        } finally {
            dao.clear()
        }
    }

    @Test fun pinDoesNotRewriteCopyTimeAndFormatterUsesLocalZone() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            val timestamp = 1_704_146_400_000L // 2024-01-01 at 22:00 UTC.
            dao.insertNewEntry(timestamp, false, "synthetic", null, null, null)
            val snapshot = dao.textHistorySnapshot().single()
            val id = snapshot.entry.id
            assertTrue(dao.togglePinned(snapshot.entry))
            dao.reloadAfterRestore()
            assertTrue(dao.get(id).isPinned)
            assertEquals(timestamp, dao.textHistorySnapshot().single().copiedAt)
            assertEquals(timestamp, snapshot.copiedAt)
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("GMT+03:00") }
            val time = SimpleDateFormat("HH:mm", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("GMT+03:00") }
            assertEquals("2024-01-02 · 01:00", clipboardCopyTime(timestamp, date, time))
            assertEquals(null, clipboardCopyTime(0L, date, time))
        } finally {
            dao.clear()
        }
    }

    @Test fun copyOrderAndSelectionOrderRemainIndependentAcrossReopening() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-sort.db"
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db)
                dao.addClip(10L, false, "older copied")
                dao.addClip(20L, true, "newer copied")
                dao.addClip(30L, false, "never selected")
                val original = dao.textHistorySnapshot().single { it.text == "older copied" }
                assertTrue(dao.recordTextSelection(original.entry, 60L))
                assertFalse(dao.recordTextSelection(original.entry, 40L))
                assertEquals(null, original.lastUsedAt)
                val second = dao.textHistorySnapshot().single { it.text == "newer copied" }
                assertTrue(dao.recordTextSelection(second.entry, 50L))
                dao.addClip(35L, false, "older copied") // Copies do not advance the use timestamp.
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db)
                val rows = dao.textHistorySnapshot()
                assertEquals(listOf("older copied", "never selected", "newer copied"),
                    sortedClipboardText(rows, ClipboardTextOrder.COPIED).map { it.text })
                assertEquals(listOf("older copied", "newer copied", "never selected"),
                    sortedClipboardText(rows, ClipboardTextOrder.USED).map { it.text })
                assertEquals(35L, rows.single { it.text == "older copied" }.copiedAt)
                val stale = rows.single { it.text == "older copied" }.entry
                dao.clear()
                dao.addClip(80L, false, "replacement")
                assertFalse(dao.recordTextSelection(stale, 90L))
                assertEquals(null, dao.textHistorySnapshot().single().lastUsedAt)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun buildsChooserWithOnlyTheSelectedSavedTextAndNoImplicitRecipient() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            val original = "  سطر أول 🌿\nhttps://example.org/?value=42\n final line  "
            dao.addClip(20, true, original)
            dao.addClip(21, false, "unrelated")
            var launched: Intent? = null
            assertEquals(ClipboardShareResult.OPENED,
                openNatiqClipboardShare(dao, dao.textHistorySnapshot().single { it.text == original },
                    { false }) { launched = it })
            val chooser = assertNotNull(launched)
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            assertFalse(chooser.hasExtra(Intent.EXTRA_INITIAL_INTENTS))
            val send = assertNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("text/plain", send.type)
            assertEquals(original, send.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals(setOf(Intent.EXTRA_TEXT), send.extras?.keySet())
            assertEquals(null, send.component)
            assertEquals(null, send.`package`)
            assertEquals(null, send.clipData)
            assertEquals(0, send.flags)
        } finally {
            dao.clear()
        }
    }

    @Test fun doesNotDispatchStaleLockedOrOversizedSavedText() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        try {
            dao.addClip(29, false, "original")
            val row = dao.textHistorySnapshot().single()
            var dispatched = 0
            val launch: (Intent) -> Unit = { dispatched++ }
            assertEquals(ClipboardShareResult.LOCKED, openNatiqClipboardShare(dao, row, { true }, launch))
            var lockChecks = 0
            assertEquals(ClipboardShareResult.LOCKED,
                openNatiqClipboardShare(dao, row, { ++lockChecks > 1 }, launch))
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, "edited"))
            assertEquals(ClipboardShareResult.STALE, openNatiqClipboardShare(dao, row, { false }, launch))
            val oversized = "ي".repeat(MAX_INLINE_SHARE_LENGTH + 1)
            dao.addClip(30, false, oversized)
            val large = dao.textHistorySnapshot().single { it.text == oversized }
            assertEquals(ClipboardShareResult.TOO_LARGE, openNatiqClipboardShare(dao, large, { false }, launch))
            assertEquals(oversized, dao.get(large.entry.id).text)
            assertEquals(0, dispatched)
            val edited = dao.textHistorySnapshot().single { it.text == "edited" }
            assertEquals(ClipboardShareResult.UNAVAILABLE, openNatiqClipboardShare(dao, edited, { false }) {
                throw ActivityNotFoundException()
            })
        } finally {
            dao.clear()
        }
    }

    @Test fun updatesOnlyTheSelectedTextAndPreservesMetadataAndLength() {
        val app = RuntimeEnvironment.getApplication()
        val dao = ClipboardDao(Database.getInstance(app))
        dao.clear()
        try {
            dao.insertNewEntry(100, true, "original", null, null, null)
            dao.insertNewEntry(70, false, "existing", null, null, null)
            val row = dao.textHistorySnapshot().single { it.text == "original" }
            assertEquals(ClipboardTextEdit.DUPLICATE, dao.editText(row, "existing"))
            assertEquals(ClipboardTextEdit.EMPTY, dao.editText(row, "   "))
            val full = " نص عربي مع Python \n" + "_".repeat(100_000) + "؛"
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, full))
            assertEquals(ClipboardTextEdit.STALE, dao.editText(row, "reject stale draft"))
            assertEquals("original", row.text, "Editor snapshot must not mutate")
            val pasteValue = dao.get(row.entry.id)
            assertEquals(full, pasteValue.text)
            assertTrue(pasteValue.isPinned)
            assertEquals(100L, pasteValue.timeStamp)
            Database.getInstance(app).readableDatabase.rawQuery(
                "SELECT TEXT, PINNED, TIMESTAMP FROM CLIPBOARD WHERE ID = ?",
                arrayOf(row.entry.id.toString()),
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals(full, it.getString(0))
                assertEquals(1, it.getInt(1))
                assertEquals(100L, it.getLong(2))
            }
        } finally {
            dao.clear()
        }
    }

    @Test fun migratesVersionThreeWithoutLosingPinnedTextOrMediaMetadata() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-folders-legacy.db"
        val file = context.getDatabasePath(name)
        assertTrue(file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            old.execSQL(ClipboardDao.CREATE_TABLE)
            old.execSQL(ClipboardDao.ADD_FILE_COLUMN)
            old.execSQL(ClipboardDao.ADD_MIME_TYPE_COLUMN)
            old.execSQL("INSERT INTO CLIPBOARD(ID,TIMESTAMP,PINNED,TEXT) VALUES(7,42,1,'محفوظ')")
            old.execSQL("INSERT INTO CLIPBOARD(ID,TIMESTAMP,PINNED,TEXT,FILE,MIME_TYPE) VALUES(8,43,1,'img','test.png','image/png')")
            old.version = 3
        }
        try {
            Database(context, name).use { upgraded ->
                assertEquals(9, upgraded.readableDatabase.version)
                val dao = ClipboardDao(upgraded)
                val row = dao.get(7)
                assertEquals("محفوظ", row.text)
                assertEquals(42L, row.timeStamp)
                assertTrue(row.isPinned)
                assertEquals(null, row.folderId)
                assertEquals("test.png", dao.get(8).filename)
                assertEquals(listOf("image/png"), dao.get(8).mimeTypes)
                assertTrue(dao.folders().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun versionSevenUpgradeAddsOptionalMatchingIndexWithoutRewritingRows() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-v7-index.db"
        val file = context.getDatabasePath(name)
        assertTrue(file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true)
        val key = SecretKeySpec(ByteArray(32) { 58 }, "AES")
        val envelope = ClipboardTextCrypto(key).seal(7, "Pinned old caption")
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use {
                listOf(ClipboardDao.CREATE_TABLE, ClipboardDao.ADD_FILE_COLUMN,
                    ClipboardDao.ADD_MIME_TYPE_COLUMN, ClipboardDao.CREATE_FOLDERS,
                    ClipboardDao.ADD_FOLDER_COLUMN, ClipboardDao.ADD_CIPHER_COLUMN,
                    ClipboardDao.ADD_LAST_USED_COLUMN, ClipboardDao.ADD_FOLDER_CIPHER_COLUMN).forEach(it::execSQL)
                it.execSQL("INSERT INTO CLIPBOARD(ID,TIMESTAMP,PINNED,TEXT_CIPHER,FILE,MIME_TYPE) VALUES(7,42,1,?,'old.png','image/png')",
                    arrayOf(envelope))
                it.version = 7
            }
            Database(context, name).use {
                val dao = ClipboardDao(it, ClipboardKeyProvider { key })
                assertEquals(9, it.readableDatabase.version)
                assertEquals("Pinned old caption", dao.get(7).text)
                assertTrue(dao.get(7).isPinned)
                assertEquals("old.png", dao.get(7).filename)
                it.readableDatabase.rawQuery("SELECT MEDIA_FINGERPRINT,TEXT_CIPHER FROM CLIPBOARD WHERE ID=7", null).use { row ->
                    assertTrue(row.moveToFirst())
                    assertTrue(row.isNull(0))
                    assertContentEquals(envelope, row.getBlob(1))
                }
                it.readableDatabase.rawQuery("PRAGMA index_list(CLIPBOARD)", null).use { indexes ->
                    assertTrue(indexes.moveToFirst())
                    assertEquals("CLIPBOARD_MEDIA_MATCH", indexes.getString(indexes.getColumnIndexOrThrow("name")))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun upgradingEncryptedVersionFiveKeepsCiphertextPinnedAndUnselected() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-encrypted-v5.db"
        val file = context.getDatabasePath(name)
        assertTrue(file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true)
        val key = SecretKeySpec(ByteArray(32) { 12 }, "AES")
        val ciphertext = ClipboardTextCrypto(key).seal(7L, "نص تجريبي مشفر")
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
                old.execSQL(ClipboardDao.CREATE_TABLE)
                old.execSQL(ClipboardDao.ADD_FILE_COLUMN)
                old.execSQL(ClipboardDao.ADD_MIME_TYPE_COLUMN)
                old.execSQL(ClipboardDao.CREATE_FOLDERS)
                old.execSQL(ClipboardDao.ADD_FOLDER_COLUMN)
                old.execSQL(ClipboardDao.ADD_CIPHER_COLUMN)
                old.execSQL("INSERT INTO CLIPBOARD(ID,TIMESTAMP,PINNED,TEXT_CIPHER) VALUES(7,42,1,?)",
                    arrayOf(ciphertext))
                old.version = 5
            }
            Database(context, name).use { upgraded ->
                val dao = ClipboardDao(upgraded, ClipboardKeyProvider { key })
                val row = dao.textHistorySnapshot().single()
                assertTrue(row.entry.isPinned)
                assertEquals("نص تجريبي مشفر", row.text)
                assertEquals(42L, row.copiedAt)
                assertEquals(null, row.lastUsedAt)
                upgraded.readableDatabase.rawQuery("SELECT TEXT, TEXT_CIPHER FROM CLIPBOARD", null).use {
                    assertTrue(it.moveToFirst())
                    assertTrue(it.isNull(0))
                    assertContentEquals(ciphertext, it.getBlob(1))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun encryptsFolderLabelsPreservingIdsMembershipAndCanonicalDuplicates() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-private-folders.db"
        val label = "ملاحظات Cafe\u0301"
        val key = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 31 }, "AES") }
        try {
            val id = Database(context, name).use { db ->
                val legacy = ClipboardDao(db)
                val folder = assertNotNull(legacy.ensureFolder(label))
                legacy.insertNewEntry(20, true, "synthetic clip", null, null, null, folder.id)
                folder.id
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key)
                val previous = dao.folders().single()
                assertEquals(id, previous.id)
                assertEquals(label, previous.name)
                assertEquals(previous, dao.ensureFolder("  ملاحظات CAFÉ "))
                val entry = dao.textHistorySnapshot().single()
                assertEquals(id, entry.folderId)
                assertTrue(entry.entry.isPinned)
                val created = assertNotNull(dao.ensureFolder("مجلد جديد"))
                assertEquals(created, dao.ensureFolder("مجلد جديد"))
                db.readableDatabase.rawQuery("SELECT NAME, NAME_KEY, NAME_CIPHER FROM CLIPBOARD_FOLDER", null).use {
                    assertEquals(2, it.count)
                    while (it.moveToNext()) {
                        assertEquals("", it.getString(0))
                        assertTrue(it.getString(1).startsWith("natiq-encrypted:"))
                        assertTrue(it.getBlob(2).isNotEmpty())
                    }
                }
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, key)
                assertEquals(setOf(label, "مجلد جديد"), dao.folders().map { it.name }.toSet())
                assertEquals(id, dao.textHistorySnapshot().single().folderId)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun missingFolderOnlyKeyDoesNotReplaceKeyOrMigrateLegacyLabels() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-folder-only-key.db"
        val original = SecretKeySpec(ByteArray(32) { 19 }, "AES")
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, ClipboardKeyProvider { original })
                val folder = assertNotNull(dao.ensureFolder("Private"))
                db.writableDatabase.execSQL("INSERT INTO CLIPBOARD_FOLDER(NAME, NAME_KEY) VALUES('Legacy', 'legacy')")
                assertFailsWith<GeneralSecurityException> {
                    ClipboardDao(db, ClipboardKeyProvider { mayCreate ->
                        assertFalse(mayCreate)
                        throw GeneralSecurityException("Synthetic missing key")
                    })
                }
                assertFailsWith<GeneralSecurityException> {
                    ClipboardDao(db, ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 20 }, "AES") })
                }
                db.readableDatabase.rawQuery("SELECT NAME, NAME_CIPHER FROM CLIPBOARD_FOLDER WHERE NAME_KEY='legacy'", null).use {
                    assertTrue(it.moveToFirst())
                    assertEquals("Legacy", it.getString(0))
                    assertTrue(it.isNull(1))
                }
                val restored = ClipboardDao(db, ClipboardKeyProvider { original })
                assertEquals(folder, restored.ensureFolder("private"))
                assertEquals(2, restored.folders().size)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun folderAndTextCiphertextsCannotBeExchangedEvenWithSameIdAndKey() {
        val key = SecretKeySpec(ByteArray(32) { 8 }, "AES")
        val label = ClipboardTextCrypto(key, ClipboardTextCrypto.Purpose.FOLDER)
        val text = ClipboardTextCrypto(key)
        val seal = label.seal(7L, "folder")
        assertEquals("folder", label.open(7L, seal))
        assertFailsWith<GeneralSecurityException> { text.open(7L, seal) }
        assertFailsWith<GeneralSecurityException> { label.open(8L, seal) }
    }

    @Test fun clipboardSettingsRevisionTracksCommittedChangesWithoutAnImeListener() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-clipboard-revision-fixture.db"
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db)
                val original = dao.textHistoryChanges.value
                dao.addClip(31L, false, "Old synthetic text")
                val inserted = dao.textHistoryChanges.value
                assertTrue(inserted > original)
                val selected = dao.textHistorySnapshot().single()

                assertEquals(ClipboardTextEdit.EMPTY, dao.editText(selected, " "))
                assertEquals(inserted, dao.textHistoryChanges.value)
                assertEquals(ClipboardTextEdit.SAVED, dao.editText(selected, "New synthetic text"))
                val edited = dao.textHistoryChanges.value
                assertTrue(edited > inserted)
                assertEquals(listOf("New synthetic text"),
                    filterClipboardText(dao.textHistorySnapshot(), "New").map { it.text })
                assertTrue(filterClipboardText(dao.textHistorySnapshot(), "Old").isEmpty())

                assertTrue(dao.recordTextSelection(selected.entry, 98L))
                val used = dao.textHistoryChanges.value
                assertTrue(used > edited)
                assertEquals(98L, dao.textHistorySnapshot().single().lastUsedAt)
                assertFalse(dao.recordTextSelection(selected.entry, 96L))
                assertEquals(used, dao.textHistoryChanges.value)

                dao.deleteUnpinnedEntry(selected.entry)
                assertTrue(dao.textHistoryChanges.value > used)
                assertTrue(dao.textHistorySnapshot().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun folderAssignmentAndArabicSearchSurviveDatabaseReopening() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-folders-persistence.db"
        try {
            val folderId = Database(context, name).use { db ->
                val dao = ClipboardDao(db)
                val empty = assertNotNull(dao.ensureFolder("Empty"))
                val folder = assertNotNull(dao.ensureFolder("  المفضلة  "))
                assertEquals(folder, dao.ensureFolder("المفضلة"))
                assertEquals(empty, dao.ensureFolder("EMPTY"))
                assertEquals(null, dao.ensureFolder("   "))
                dao.insertNewEntry(50, true, "نص يمني", null, null, null)
                dao.insertNewEntry(41, false, "نص آخر", null, null, null)
                val row = dao.textHistorySnapshot().single { it.text == "نص يمني" }
                assertEquals(ClipboardTextEdit.STALE, dao.editText(row, row.text, Long.MAX_VALUE))
                assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, "نص يمني جديد", folder.id))
                assertEquals(ClipboardTextEdit.STALE, dao.editText(row, row.text, empty.id))
                folder.id
            }
            Database(context, name).use { db ->
                val dao = ClipboardDao(db)
                assertEquals(2, dao.folders().size)
                val row = filterClipboardText(dao.textHistorySnapshot(), "نص", folderId).single()
                assertEquals("نص يمني جديد", row.text)
                assertTrue(row.entry.isPinned)
                assertEquals(50L, row.entry.timeStamp)
                assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, row.text, null))
                assertTrue(filterClipboardText(dao.textHistorySnapshot(), "", folderId).isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun backupRestoreRemapsFolderIdsAndPreservesEmptyFolders() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-folders-backup.db"
        val dao = ClipboardDao(Database.getInstance(context))
        dao.clear()
        try {
            val existing = assertNotNull(dao.ensureFolder("same"))
            Database(context, name).use { db ->
                val source = ClipboardDao(db)
                source.ensureFolder("empty from backup")
                val folder = assertNotNull(source.ensureFolder("same"))
                source.insertNewEntry(56, true, "backup saved text", null, null, null, folder.id)
            }
            Database.copyFromDb(context.getDatabasePath(name), context, dao)
            assertTrue(dao.folders().any { it.name == "empty from backup" })
            assertEquals(existing.id, dao.textHistorySnapshot().single().folderId)
            assertTrue(dao.getAll().single().isPinned)
        } finally {
            dao.clear()
            context.deleteDatabase(name)
        }
    }

    @Test fun previewClipboardTextMigrationAndNewWritesKeepPlaintextOutOfRows() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-text-vault.db"
        val key = SecretKeySpec(ByteArray(32) { 3 }, "AES")
        val provider = ClipboardKeyProvider { key }
        val legacyText = "نص قديم للاختبار"
        val updated = "مرحبا \n" + "_".repeat(100_000) + " Unicode ✓"
        var rowId = 0L
        try {
            Database(context, name).use { db ->
                val old = ClipboardDao(db)
                val folder = assertNotNull(old.ensureFolder("Example"))
                old.insertNewEntry(24, true, legacyText, null, null, null, folder.id)
                val vault = ClipboardDao(db, provider)
                val legacy = vault.textHistorySnapshot().single()
                rowId = legacy.entry.id
                assertEquals(legacyText, legacy.text)
                assertEquals(ClipboardTextEdit.SAVED, vault.editText(legacy, updated))
                vault.addClip(25, false, "new stored sample")
                db.readableDatabase.rawQuery("SELECT TEXT,TEXT_CIPHER FROM CLIPBOARD", null).use { rows ->
                    assertEquals(2, rows.count)
                    while (rows.moveToNext()) {
                        assertTrue(rows.isNull(0))
                        assertTrue(rows.getBlob(1).size > 29)
                        assertFalse(rows.getBlob(1).decodeToString().contains("new stored sample"))
                    }
                }
            }
            Database(context, name).use { reopened ->
                val row = ClipboardDao(reopened, provider).get(rowId)
                assertEquals(updated, row.text)
                assertTrue(row.isPinned)
                assertEquals(24L, row.timeStamp)
                assertNotNull(row.folderId)
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun missingOrWrongKeyCannotReplaceOrPartiallyMigrateOldData() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-text-vault-failure.db"
        val correct = ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 7 }, "AES") }
        try {
            Database(context, name).use { db ->
                val vault = ClipboardDao(db, correct)
                vault.insertNewEntry(24, true, "encrypted retained", null, null, null)
                db.writableDatabase.execSQL("INSERT INTO CLIPBOARD(ID,TIMESTAMP,PINNED,TEXT) VALUES (9,25,0,'legacy retained')")
                val before = db.readableDatabase.rawQuery("SELECT TEXT_CIPHER FROM CLIPBOARD WHERE ID=1", null).use {
                    assertTrue(it.moveToFirst())
                    it.getBlob(0)
                }
                assertFailsWith<GeneralSecurityException> {
                    ClipboardDao(db, ClipboardKeyProvider { mayCreate ->
                        assertFalse(mayCreate)
                        throw GeneralSecurityException("fixture key unavailable")
                    })
                }
                assertFailsWith<GeneralSecurityException> {
                    ClipboardDao(db, ClipboardKeyProvider { mayCreate ->
                        assertFalse(mayCreate)
                        SecretKeySpec(ByteArray(32) { 8 }, "AES")
                    })
                }
                db.readableDatabase.rawQuery("SELECT ID,TEXT,TEXT_CIPHER FROM CLIPBOARD ORDER BY ID", null).use {
                    assertTrue(it.moveToNext())
                    assertTrue(it.isNull(1))
                    assertContentEquals(before, it.getBlob(2))
                    assertTrue(it.moveToNext())
                    assertEquals("legacy retained", it.getString(1))
                    assertTrue(it.isNull(2))
                }
                assertEquals(setOf("encrypted retained", "legacy retained"),
                    ClipboardDao(db, correct).textHistorySnapshot().map { it.text }.toSet())
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun encryptedRawBackupIsRejectedBeforeClearingTheLiveVault() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-nonportable.db"
        val file = context.getDatabasePath(name)
        val local = ClipboardDao(Database.getInstance(context), ClipboardKeyProvider {
            SecretKeySpec(ByteArray(32) { 2 }, "AES")
        })
        local.clear()
        try {
            local.insertNewEntry(50, true, "keep local history", null, null, null)
            Database(context, name).use { db ->
                val foreign = ClipboardDao(db, ClipboardKeyProvider {
                    SecretKeySpec(ByteArray(32) { 4 }, "AES")
                })
                foreign.insertNewEntry(51, true, "device-bound backup", null, null, null)
            }
            assertFailsWith<IllegalStateException> { Database.copyFromDb(file, context, local) }
            assertEquals("keep local history", local.textHistorySnapshot().single().text)
            assertTrue(local.getAll().single().isPinned)
        } finally {
            local.clear()
            context.deleteDatabase(name)
        }
    }

    @Test fun encryptedEmptyFolderAlsoMakesRawBackupNonportable() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-raw-folders-only.db"
        val local = ClipboardDao(Database.getInstance(context))
        local.clear()
        try {
            local.addClip(11L, true, "still present")
            Database(context, name).use { db ->
                val foreign = ClipboardDao(db, ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 5 }, "AES") })
                assertNotNull(foreign.ensureFolder("protected but empty"))
                assertTrue(foreign.getAll().isEmpty())
            }
            assertFailsWith<IllegalStateException> { Database.copyFromDb(context.getDatabasePath(name), context, local) }
            assertEquals("still present", local.getAll().single().text)
        } finally {
            local.clear()
            context.deleteDatabase(name)
        }
    }

    @Test fun clipboardEnvelopesRejectTamperingOrAnotherRecord() {
        val codec = ClipboardTextCrypto(SecretKeySpec(ByteArray(32) { 6 }, "AES"))
        val plain = "قصاصة اختبار"
        val first = codec.seal(13, plain)
        val second = codec.seal(13, plain)
        assertFalse(first.contentEquals(second))
        assertEquals(plain, codec.open(13, first))
        assertFailsWith<GeneralSecurityException> { codec.open(14, first) }
        first[first.lastIndex] = (first.last().toInt() xor 1).toByte()
        assertFailsWith<GeneralSecurityException> { codec.open(13, first) }
    }

    @Test fun clipboardAccessWindowFailsClosedWithoutCredentialsOrAfterExpiry() {
        assertFalse(shouldLock(false, null, 0, interactive = false, deviceUnlocked = false))
        assertTrue(shouldLock(true, null, 0, interactive = true, deviceUnlocked = true))
        assertFalse(shouldLock(true, 101, 100, interactive = true, deviceUnlocked = true))
        assertTrue(shouldLock(true, 101, 101, interactive = true, deviceUnlocked = true))
        assertTrue(shouldLock(true, 101, 100, interactive = false, deviceUnlocked = true))
        assertTrue(shouldLock(true, 101, 100, interactive = true, deviceUnlocked = false))
    }

    @Test fun clipboardLockUsesPrivateActivityAndRevokesAccessOnScreenOff() {
        val app = RuntimeEnvironment.getApplication()
        val manager = shadowOf(app.getSystemService(KeyguardManager::class.java))
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        manager.setIsDeviceSecure(true)
        manager.setKeyguardLocked(false)
        power.setIsInteractive(true)
        val component = ComponentName(app, NatiqClipboardUnlockActivity::class.java)
        val info = app.packageManager.getActivityInfo(component, 0)
        assertFalse(info.exported)
        assertFalse(info.directBootAware)
        try {
            NatiqClipboardLock.authenticated(app, NatiqClipboardLock.ACTION_ENABLE)
            assertTrue(NatiqClipboardLock.enabled(app))
            assertTrue(NatiqClipboardLock.isLocked(app))
            NatiqClipboardLock.authenticated(app, NatiqClipboardLock.ACTION_UNLOCK)
            assertFalse(NatiqClipboardLock.isLocked(app))
            power.setIsInteractive(false)
            assertTrue(NatiqClipboardLock.isLocked(app))
            val event = Intent(Intent.ACTION_SCREEN_OFF)
            shadowOf(app).registeredReceivers.filter { it.intentFilter.hasAction(event.action) }
                .forEach { it.broadcastReceiver.onReceive(app, event) }
            power.setIsInteractive(true)
            assertTrue(NatiqClipboardLock.isLocked(app), "Waking the phone must not revive access")
            manager.setIsDeviceSecure(false)
            NatiqClipboardLock.authenticated(app, NatiqClipboardLock.ACTION_DISABLE)
            assertTrue(NatiqClipboardLock.enabled(app))
        } finally {
            manager.setIsDeviceSecure(true)
            power.setIsInteractive(true)
            NatiqClipboardLock.authenticated(app, NatiqClipboardLock.ACTION_DISABLE)
        }
        assertFalse(NatiqClipboardLock.enabled(app))
    }

    @Test fun clipboardTileCannotPasteOrPinAReplacementThatReusesItsId() {
        val context = RuntimeEnvironment.getApplication()
        val name = "natiq-stale-tile.db"
        try {
            Database(context, name).use { db ->
                val dao = ClipboardDao(db, ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 13 }, "AES") })
                dao.addClip(1, false, "first visible tile")
                val displayed = dao.getAll().single()
                assertTrue(dao.findCurrentEntry(displayed) === displayed)
                assertTrue(dao.deleteUnpinnedEntry(displayed))
                assertNull(dao.findCurrentEntry(displayed))
                assertFalse(dao.togglePinned(displayed))

                dao.addClip(2, false, "different clipboard content")
                val replacement = dao.getAll().single()
                assertEquals(displayed.id, replacement.id)
                assertNull(dao.findCurrentEntry(displayed))
                assertFalse(dao.togglePinned(displayed))
                assertFalse(replacement.isPinned)
                assertTrue(dao.findCurrentEntry(replacement) === replacement)
                assertTrue(dao.togglePinned(replacement))
                dao.reloadAfterRestore()
                assertTrue(dao.get(replacement.id).isPinned)
                assertNull(dao.findCurrentEntry(replacement))
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun staleRowsAndBulkClearProtectPinnedRows() {
        val dao = ClipboardDao(Database.getInstance(RuntimeEnvironment.getApplication()))
        dao.clear()
        val changes = mutableListOf<String>()
        try {
            dao.insertNewEntry(1, false, "delete by id", null, null, null)
            val selected = dao.getAll().single()
            dao.insertNewEntry(2, false, "other", null, null, null)
            dao.insertNewEntry(3, true, "pinned", null, null, null)
            val pinned = dao.getAll().single { it.isPinned }
            dao.listener = object : ClipboardDao.Listener {
                override fun onClipInserted(position: Int) = Unit
                override fun onClipsRemoved(position: Int, count: Int) { changes += "remove:$position:$count" }
                override fun onClipsReset() { changes += "reset" }
                override fun onClipMoved(oldPosition: Int, newPosition: Int) = Unit
            }
            assertFalse(dao.canDeleteEntry(pinned))
            assertFalse(dao.deleteUnpinnedEntry(pinned))
            val selectionIndex = dao.getAll().indexOfFirst { it === selected }
            assertTrue(dao.deleteUnpinnedEntry(selected))
            assertFalse(dao.deleteUnpinnedEntry(selected))
            assertEquals(listOf("remove:$selectionIndex:1"), changes)
            assertEquals(setOf("other", "pinned"), dao.getAll().map { it.text }.toSet())
            dao.clearNonPinned()
            assertEquals(listOf("pinned"), dao.getAll().map { it.text })
            assertEquals(listOf("remove:$selectionIndex:1", "reset"), changes)
            dao.clearNonPinned()
            assertEquals(2, changes.size)
            // SQLite can reuse an ID after its highest row is removed.
            dao.insertNewEntry(4, false, "old highest", null, null, null)
            val stale = dao.getAll().single { !it.isPinned }
            assertTrue(dao.deleteUnpinnedEntry(stale))
            dao.insertNewEntry(5, false, "new highest", null, null, null)
            assertEquals(stale.id, dao.getAll().single { !it.isPinned }.id)
            assertFalse(dao.deleteUnpinnedEntry(stale))
            assertEquals(setOf("pinned", "new highest"), dao.getAll().map { it.text }.toSet())
        } finally {
            dao.listener = null
            dao.clear()
        }
    }

    @Test fun editedTitleAndFolderSurviveReopeningAndRemoval() {
        val context=RuntimeEnvironment.getApplication()
        val provider=ClipboardKeyProvider { SecretKeySpec(ByteArray(32) { 85 }, "AES") }
        val name="n5-title.db"
        try {
            Database(context,name).use {
                val dao=ClipboardDao(it,provider)
                val folder=assertNotNull(dao.ensureFolder("Responses"))
                dao.insertNewEntry(101,true,"old",null,null,null,folder.id)
                val row=dao.textHistorySnapshot().single()
                assertTrue(dao.recordTextSelection(row.entry,500))
                assertEquals(ClipboardTextEdit.SAVED,dao.editText(row,"body",folder.id,"عنوان"))
                assertTrue(dao.changeFolder(folder.id,"Replies"))
            }
            Database(context,name).use {
                val dao=ClipboardDao(it,provider)
                val folder=dao.folders().single()
                assertEquals("Replies",folder.name)
                val row=dao.textPage("عنوان",folder.id,false,ClipboardTextOrder.USED,0).single()
                assertEquals("body",row.text)
                assertTrue(row.entry.isPinned)
                assertEquals(101L,row.copiedAt)
                assertEquals(500L,row.lastUsedAt)
                assertTrue(dao.changeFolder(folder.id,null))
                assertEquals(null,dao.textHistorySnapshot().single().folderId)
                assertEquals("عنوان",row.entry.title)
            }
        } finally { context.deleteDatabase(name) }
    }
}

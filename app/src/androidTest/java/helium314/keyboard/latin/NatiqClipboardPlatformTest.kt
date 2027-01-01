// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Intent
import android.database.sqlite.SQLiteFullException
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.OpenableColumns
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.AndroidClipboardKeyProvider
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.database.filterClipboardText
import helium314.keyboard.latin.database.parseProtectedClipboardFilename
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import helium314.keyboard.settings.preferences.ArchiveCipher
import helium314.keyboard.settings.preferences.snapshot
import helium314.keyboard.settings.preferences.merge

/** Runs only against a disposable Preview installation on Android 8 or newer. */
class NatiqClipboardPlatformTest {

    @Test fun selectedClipboardAndImageArchiveRecoversAfterInterruption() {
        val dao=checkNotNull(ClipboardDao.getInstance(app))
        val prefs=app.prefs()
        val sample="R2 archive fixture · استعادة"
        val key="n5_text_r2fixture"
        val secret="disposable-r2-archive".toCharArray()
        val payload=image()
        val now=System.currentTimeMillis()
        val before=dao.getAll().map { it.id }.toSet()
        assertFalse(prefs.contains(key))
        assertTrue(dao.getAll().none { it.text==sample })
        try {
            assertTrue(prefs.edit().putString(key,sample).commit())
            dao.addClip(now,false,sample)
            val photo=dao.saveProtectedMedia(now+1,null,listOf("image/png"),payload.inputStream(),prefs) { true }
            assertFalse(photo.id in before)
            val data=snapshot(app,false,true,true,setOf(4))
            assertTrue(runCatching { ArchiveCipher.seal(charArrayOf(),data) }.isFailure)
            val bytes=ArchiveCipher.seal(secret,data)
            assertTrue(prefs.edit().remove(key).commit())
            assertTrue(dao.deleteUnpinnedEntry(photo))
            assertTrue(dao.deleteUnpinnedEntry(dao.getAll().single { it.text==sample }))
            assertTrue(runCatching { ArchiveCipher.open(secret,bytes.copyOf(bytes.size-1)) }.isFailure)
            assertFalse(prefs.contains(key))
            val opened=ArchiveCipher.open(secret,bytes)
            merge(app,opened,false,true,false,emptySet())
            assertFalse(prefs.contains(key))
            assertEquals(1,dao.getAll().count { it.text==sample })
            merge(app,opened,false,true,true,setOf(4))
            assertEquals(sample,prefs.getString(key,null))
            assertEquals(1,dao.getAll().count { it.text==sample })
            val restored=dao.getAll().single { it.id !in before && it.filename!=null }
            assertArrayEquals(payload,checkNotNull(app.contentResolver.openInputStream(checkNotNull(restored.getContentUri(app)))).use { it.readBytes() })
        } finally {
            secret.fill('\u0000')
            prefs.edit().remove(key).commit()
            dao.getAll().filter { it.id !in before && (it.text==sample || it.timeStamp==now+1) }
                .forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    @Test fun mixedImageDelayedReadAndScopedSharing() {
        val dao=checkNotNull(ClipboardDao.getInstance(app))
        val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        val formats=listOf(Bitmap.CompressFormat.PNG to "image/png",
            Bitmap.CompressFormat.JPEG to "image/jpeg",Bitmap.CompressFormat.WEBP to "image/webp")
        try {
            for((format,mime) in formats) {
                val out=ByteArrayOutputStream()
                assertTrue(bitmap.compress(format,90,out))
                val bytes=out.toByteArray()
                assertEquals(mime,imageType(bytes,bytes.size))
                assertTrue(runCatching { imageType(bytes,2) }.isFailure)
                val entry=dao.saveProtectedMedia(208,null,listOf(mime),bytes.inputStream(),app.prefs()) { true }
                try {
                    val uri=checkNotNull(entry.getContentUri(app))
                    val clip=android.content.ClipData("mixed",arrayOf("text/plain","image/*"),android.content.ClipData.Item("caption"))
                    clip.addItem(android.content.ClipData.Item(uri))
                    assertEquals(listOf(uri),imageSources(clip))
                    val intent=imageShare(app,uri,mime)
                    assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,intent.flags)
                    assertEquals(uri,intent.clipData?.getItemAt(0)?.uri)
                    Thread.sleep(120)
                    assertEquals(mime,app.contentResolver.getType(uri))
                    assertArrayEquals(bytes,checkNotNull(app.contentResolver.openInputStream(uri)).use { it.readBytes() })
                } finally { dao.deleteUnpinnedEntry(entry) }
            }
        } finally { bitmap.recycle() }
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext

    @Test fun androidKeystoreAndPlatformDescriptorRoundTripSyntheticImage() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val payload = image()
        val entry = dao.saveProtectedMedia(201, "Synthetic preview fixture", listOf("image/png"),
            payload.inputStream(), app.prefs()) { true }
        val uri = checkNotNull(entry.getContentUri(app))
        val id = checkNotNull(parseProtectedClipboardFilename(entry.filename))
        val bytesOnDisk = File(app.noBackupFilesDir, "natiq-clipboard-media-v1/$id.ncm")
        try {
            assertTrue("The encrypted asset was not persisted", bytesOnDisk.isFile)
            assertFalse("Plaintext image unexpectedly found at rest", bytesOnDisk.readBytes().contentEquals(payload))
            assertFalse(File(app.filesDir, "temp_clip").exists())
            assertEquals("image/png", app.contentResolver.getType(uri))
            checkNotNull(app.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)).use {
                assertTrue(it.moveToFirst())
                assertEquals(payload.size.toLong(), it.getLong(0))
            }
            ParcelFileDescriptor.AutoCloseInputStream(
                checkNotNull(app.contentResolver.openFileDescriptor(uri, "r")),
            ).use {
                assertEquals(payload.size.toLong(), it.channel.size())
                it.channel.position(3L)
                assertArrayEquals(payload.copyOfRange(3, payload.size), it.readBytes())
                it.channel.position(0L)
                assertArrayEquals(payload, it.readBytes())
            }
            try {
                app.contentResolver.openFileDescriptor(uri, "w")?.close()
                fail("The protected provider accepted write mode")
            } catch (_: FileNotFoundException) {
                // A protected descriptor must be opened read-only.
            }
        } finally {
            dao.deleteUnpinnedEntry(entry)
        }
        assertFalse("Removing the last row did not remove its encrypted asset", bytesOnDisk.exists())
        try {
            app.contentResolver.openFileDescriptor(uri, "r")?.close()
            fail("The provider opened a deleted asset")
        } catch (_: FileNotFoundException) {
            // Stale URI must not reveal bytes.
        }
    }

    @Test fun separateShellUidNeedsExplicitGrantAndLosesItWhenRevokedOrLocked() {
        val shellUid = executeShell("id -u").first.toString(Charsets.UTF_8).trim().toInt()
        assertEquals(2000, shellUid)
        assertNotEquals("This assertion must use a different process UID", Process.myUid(), shellUid)
        val prefs = app.prefs()
        val previous = if (prefs.contains(LOCK_PREF_FIXTURE)) prefs.getBoolean(LOCK_PREF_FIXTURE, false) else null
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val payload = image()
        val entry = dao.saveProtectedMedia(202, null, listOf("image/png"), payload.inputStream(), prefs) { true }
        val uri = checkNotNull(entry.getContentUri(app))
        val readGrant = Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            assertNoShellImage(uri, payload)
            app.grantUriPermission("com.android.shell", uri, readGrant)
            val (output, error) = executeShell("content read --uri $uri")
            assertTrue("Granted shell read wrote an error: ${error.toString(Charsets.UTF_8)}", error.isEmpty())
            assertArrayEquals("Granted caller did not read the original synthetic bytes", payload, output)

            // Exercise the production locked state without creating or bypassing a device credential.
            assertTrue(prefs.edit().putBoolean(LOCK_PREF_FIXTURE, true).commit())
            assertTrue(NatiqClipboardLock.isLocked(app))
            assertNoShellImage(uri, payload)
            assertTrue(prefs.edit().putBoolean(LOCK_PREF_FIXTURE, false).commit())
            assertArrayEquals(payload, executeShell("content read --uri $uri").first)

            app.revokeUriPermission(uri, readGrant)
            assertNoShellImage(uri, payload)
        } finally {
            app.revokeUriPermission(uri, readGrant)
            val restore = prefs.edit()
            if (previous == null) restore.remove(LOCK_PREF_FIXTURE) else restore.putBoolean(LOCK_PREF_FIXTURE, previous)
            restore.commit()
            dao.deleteUnpinnedEntry(entry)
        }
    }

    @Test fun legacyImageMigratesWithDeviceKeystoreAndRemainsReadableThroughProvider() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val payload = image()
        val filename = checkNotNull(ChecksumCalculator.checksum(payload.inputStream())) + ".png"
        val legacy = File(ClipboardDao.clipFilesDir, filename)
        check(!legacy.exists())
        legacy.writeBytes(payload)
        dao.insertNewEntry(203, false, "Migration fixture", filename, listOf("image/png"), null)
        val id = dao.getAll().single { it.filename == filename }.id
        try {
            assertEquals(1, dao.migrateLegacyImages(ClipboardDao.clipFilesDir) { true })
            assertFalse(legacy.exists())
            val migrated = checkNotNull(dao.findById(id))
            assertEquals(203L, migrated.timeStamp)
            assertEquals("Migration fixture", migrated.text)
            assertNotNull(parseProtectedClipboardFilename(migrated.filename))
            val uri = checkNotNull(migrated.getContentUri(app))
            val readBack = checkNotNull(app.contentResolver.openInputStream(uri)).use { it.readBytes() }
            assertArrayEquals(payload, readBack)
        } finally {
            dao.findById(id)?.let(dao::deleteUnpinnedEntry)
            if (legacy.exists()) legacy.delete()
        }
    }

    @Test fun repeatImageUsesTheDeviceKeystoreMatchingKey() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val payload = image()
        val first = dao.saveProtectedMedia(204, "Original", listOf("image/png"),
            payload.inputStream(), app.prefs()) { true }
        var second: ClipboardHistoryEntry? = null
        try {
            second = dao.saveProtectedMedia(205, "Repeat", listOf("image/png"),
                payload.inputStream(), app.prefs()) { true }
            assertEquals(first.id, second.id)
            assertEquals(first.filename, second.filename)
            assertEquals("Original", second.text)
            assertEquals(205L, second.timeStamp)
        } finally {
            second?.takeIf { it.id != first.id }?.let(dao::deleteUnpinnedEntry)
            dao.deleteUnpinnedEntry(first)
        }
    }

    @Test fun androidKeystoreReopensFolderAssignmentWithoutChangingTextOrPin() {
        val name = "natiq-clipboard-folder-fixture.db"
        val label = "مجلد الاختبار / PrivateFolderFixture"
        val moved = "نَصّ اصطناعي يمني / selected"
        val untouched = "نص اصطناعي آخر / unselected"
        check(!app.getDatabasePath(name).exists())
        try {
            val folder = Database(app, name).withDatabase { db ->
                val dao = ClipboardDao(db, AndroidClipboardKeyProvider)
                dao.addClip(206, true, moved)
                dao.addClip(207, false, untouched)
                val folder = checkNotNull(dao.ensureFolder("  $label  "))
                assertEquals(folder, dao.ensureFolder(label))
                val selected = dao.textHistorySnapshot().single { it.text == moved }
                assertEquals(ClipboardTextEdit.SAVED, dao.editText(selected, moved, folder.id))
                db.readableDatabase.rawQuery(
                    "SELECT NAME, NAME_KEY, NAME_CIPHER FROM CLIPBOARD_FOLDER WHERE ID = ?",
                    arrayOf(folder.id.toString()),
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("", cursor.getString(0))
                    assertFalse(cursor.getString(1).contains("PrivateFolderFixture", ignoreCase = true))
                    assertTrue(cursor.getBlob(2).isNotEmpty())
                }
                folder
            }
            Database(app, name).withDatabase { db ->
                val dao = ClipboardDao(db, AndroidClipboardKeyProvider)
                assertEquals(listOf(folder), dao.folders())
                val rows = dao.textHistorySnapshot()
                val selected = filterClipboardText(rows, "نص", folder.id).single()
                assertEquals(moved, selected.text)
                assertTrue(selected.entry.isPinned)
                assertEquals(206L, selected.copiedAt)
                assertNull(rows.single { it.text == untouched }.folderId)
            }
        } finally {
            app.deleteDatabase(name)
        }
    }

    @Test fun longMultilingualTextReopensExactlyFromTheAndroidClipboardVault() {
        val unit = " NatiqVaultFixture — نَاطِق 👨‍👩‍👧‍👦\nprivate val n = 42\t"
        val limit = 100_000
        val suffix = "\nتَمّ / end ✓ "
        val repeated = unit.repeat(limit / unit.codePointCount(0, unit.length) + 1)
        val text = repeated.substring(0, repeated.offsetByCodePoints(0, limit - suffix.codePointCount(0, suffix.length))) + suffix
        assertEquals(limit, text.codePointCount(0, text.length))
        val name = "natiq-clipboard-long-fixture.db"
        check(!app.getDatabasePath(name).exists())
        try {
            val rowId = Database(app, name).withDatabase { db ->
                val dao = ClipboardDao(db, AndroidClipboardKeyProvider)
                dao.addClip(206, true, text)
                val row = dao.textHistorySnapshot().single()
                assertTrue("New clipboard row changed the text", text == row.text)
                db.readableDatabase.rawQuery("SELECT TEXT, TEXT_CIPHER FROM CLIPBOARD WHERE ID = ?",
                    arrayOf(row.entry.id.toString())).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertTrue("Clipboard storage retained a plaintext value", cursor.isNull(0))
                    val encrypted = cursor.getBlob(1)
                    assertTrue("Encrypted record is incomplete", encrypted.size > text.toByteArray(Charsets.UTF_8).size)
                    assertEquals(text.toByteArray(Charsets.UTF_8).size + 29, encrypted.size)
                    assertFalse(encrypted.toString(Charsets.ISO_8859_1).contains("NatiqVaultFixture"))
                }
                row.entry.id
            }
            Database(app, name).withDatabase { reopened ->
                val row = checkNotNull(ClipboardDao(reopened, AndroidClipboardKeyProvider).findById(rowId))
                assertTrue("Clipboard text changed after SQLite reopen", row.text == text)
                assertTrue(row.isPinned)
                assertEquals(206L, row.timeStamp)
            }
        } finally {
            app.deleteDatabase(name)
        }
    }

    @Test fun tenThousandAndOneUnpinnedTextRowsSurviveEncryptedReopen() {
        val name = "natiq-clipboard-capacity-fixture.db"
        val started = android.os.SystemClock.elapsedRealtime()
        val total = 10_001
        val firstTimestamp = 1_000_000L
        fun fixture(number: Int) = "NATIQ capacity $number • ناطق"
        check(!app.getDatabasePath(name).exists())
        try {
            Database(app, name).withDatabase { db ->
                val dao = ClipboardDao(db, AndroidClipboardKeyProvider)
                for (i in 0 until total) dao.addClip(firstTimestamp + i, false, fixture(i))
                assertEquals(total, dao.getAll().size)
                db.readableDatabase.rawQuery(
                    "SELECT COUNT(*), COUNT(TEXT_CIPHER), COUNT(TEXT), COUNT(DISTINCT ID) FROM CLIPBOARD", null,
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(total, cursor.getInt(0))
                    assertEquals(total, cursor.getInt(1))
                    assertEquals(0, cursor.getInt(2))
                    assertEquals(total, cursor.getInt(3))
                }
            }
            Database(app, name).withDatabase { db ->
                val reopened = ClipboardDao(db, AndroidClipboardKeyProvider)
                val rows = reopened.textHistorySnapshot()
                assertEquals(total, rows.size)
                val page = reopened.textPage("", null, false, helium314.keyboard.latin.database.ClipboardTextOrder.COPIED, 1)
                assertEquals(65,page.size)
                assertEquals(fixture(total-65),page.first().text)
                android.util.Log.i("NATIQ-DICT-QA","vaultRows=$total insertReopenPageMs=${android.os.SystemClock.elapsedRealtime()-started}")
                rows.forEachIndexed { index, row ->
                    val expected = total - 1 - index
                    assertEquals(fixture(expected), row.text)
                    assertEquals(firstTimestamp + expected, row.entry.timeStamp)
                    assertFalse(row.entry.isPinned)
                }
            }
        } finally {
            app.deleteDatabase(name)
        }
    }

    @Test fun sqliteFullRollsBackTheEncryptedInsertWithoutLosingHistory() {
        val name = "natiq-clipboard-full-fixture.db"
        check(!app.getDatabasePath(name).exists())
        try {
            Database(app, name).withDatabase { db ->
                val dao = ClipboardDao(db, AndroidClipboardKeyProvider)
                dao.addClip(1, true, "Pinned control")
                dao.addClip(2, false, "Recent control")
                val sqlite = db.writableDatabase
                val pages = sqlite.rawQuery("PRAGMA page_count", null).use {
                    assertTrue(it.moveToFirst())
                    it.getLong(0)
                }
                // Restrict only this scratch database. Do not fill the filesystem.
                val originalLimit = sqlite.maximumSize
                assertEquals(pages * sqlite.pageSize, sqlite.setMaximumSize(pages * sqlite.pageSize))
                try {
                    assertThrows(SQLiteFullException::class.java) {
                        dao.addClip(3, false, "Oversize fixture ".repeat(16_384))
                    }
                    assertEquals(listOf("Pinned control", "Recent control"),
                        dao.textHistorySnapshot().map { it.text }.sorted())
                    sqlite.rawQuery("SELECT COUNT(*), COUNT(TEXT_CIPHER), COUNT(TEXT) FROM CLIPBOARD", null)
                        .use { cursor ->
                            assertTrue(cursor.moveToFirst())
                            assertEquals(2, cursor.getInt(0))
                            assertEquals(2, cursor.getInt(1))
                            assertEquals(0, cursor.getInt(2))
                        }
                } finally {
                    sqlite.setMaximumSize(originalLimit)
                }
                dao.addClip(4, false, "Recovered")
            }
            Database(app, name).withDatabase { db ->
                val restored = ClipboardDao(db, AndroidClipboardKeyProvider).textHistorySnapshot()
                assertEquals(listOf("Pinned control", "Recent control", "Recovered"),
                    restored.map { it.text }.sorted())
                assertTrue(restored.single { it.text == "Pinned control" }.entry.isPinned)
                assertFalse(restored.any { it.text.startsWith("Oversize fixture ") })
            }
        } finally {
            app.deleteDatabase(name)
        }
    }

    private fun assertNoShellImage(uri: Uri, expected: ByteArray) {
        val (bytes, error) = executeShell("content read --uri $uri")
        assertFalse("A caller without access received the image", expected.contentEquals(bytes))
        assertTrue("Denial should have an error and no image bytes", error.isNotEmpty() && bytes.isEmpty())
    }

    // SQLiteOpenHelper did not implement AutoCloseable on Android 8.
    private inline fun <T> Database.withDatabase(block: (Database) -> T): T =
        try { block(this) } finally { close() }

    private fun executeShell(command: String): Pair<ByteArray, ByteArray> {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            fun stdout(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(cmd)
            ).use { it.readBytes() }
            // Runtime.exec splits on whitespace. Pass the fixed test command as positional
            // arguments, keeping the script one token and synthetic binary output intact.
            val err = "/data/local/tmp/natiq-${java.util.UUID.randomUUID()}.err"
            return try {
                stdout("sh -c (\"\$@\")2>$err sh $command") to stdout("cat $err")
            } finally {
                stdout("rm -f $err")
            }
        }
        val pipes = instrumentation.uiAutomation.executeShellCommandRwe(command)
        pipes[1].close()
        val output = ParcelFileDescriptor.AutoCloseInputStream(pipes[0]).use { it.readBytes() }
        val error = ParcelFileDescriptor.AutoCloseInputStream(pipes[2]).use { it.readBytes() }
        return output to error
    }

    private fun image(): ByteArray {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.eraseColor(Color.BLUE)
            ByteArrayOutputStream().use {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val LOCK_PREF_FIXTURE = "natiq_clipboard_device_lock"
    }
}

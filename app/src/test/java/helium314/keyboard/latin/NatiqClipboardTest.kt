// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.PowerManager
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.database.filterClipboardText
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NatiqClipboardTest {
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

    @Test fun previewDoesNotExpireHistoryWithALegacyTimeLimit() {
        val context = RuntimeEnvironment.getApplication()
        Settings.init(context)
        SubtypeSettings.init(context)
        context.prefs().edit { putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 1) }
        Settings.getInstance().loadSettings(context)
        assertEquals(1L, Settings.getValues().mClipboardHistoryRetentionTime)
        val dao = assertNotNull(ClipboardDao.getInstance(context))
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
        val dao = assertNotNull(ClipboardDao.getInstance(RuntimeEnvironment.getApplication()))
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

    @Test fun updatesOnlyTheSelectedTextAndPreservesMetadataAndLength() {
        val app = RuntimeEnvironment.getApplication()
        val dao = assertNotNull(ClipboardDao.getInstance(app))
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
                assertEquals(4, upgraded.readableDatabase.version)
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
        val dao = assertNotNull(ClipboardDao.getInstance(context))
        dao.clear()
        try {
            val existing = assertNotNull(dao.ensureFolder("same"))
            Database(context, name).use { db ->
                val source = ClipboardDao(db)
                source.ensureFolder("empty from backup")
                val folder = assertNotNull(source.ensureFolder("same"))
                source.insertNewEntry(56, true, "backup saved text", null, null, null, folder.id)
            }
            Database.copyFromDb(context.getDatabasePath(name), context)
            assertTrue(dao.folders().any { it.name == "empty from backup" })
            assertEquals(existing.id, dao.textHistorySnapshot().single().folderId)
            assertTrue(dao.getAll().single().isPinned)
        } finally {
            dao.clear()
            context.deleteDatabase(name)
        }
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

    @Test fun staleRowsAndBulkClearProtectPinnedRows() {
        val dao = assertNotNull(ClipboardDao.getInstance(RuntimeEnvironment.getApplication()))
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
}

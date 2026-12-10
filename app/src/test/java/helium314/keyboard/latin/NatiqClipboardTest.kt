// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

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

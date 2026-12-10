// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import android.provider.UserDictionary.Words
import helium314.keyboard.settings.screens.Word
import helium314.keyboard.settings.screens.deletePersonalWord
import helium314.keyboard.settings.screens.savePersonalWord
import helium314.keyboard.settings.screens.readPersonalVocabulary
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowContentResolver
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NatiqPersonalDictionaryTest {
    @Test fun emptyOrMissingVocabularyIsSafeAndClosesCursor() {
        val empty = newCursor()
        assertEquals(emptyList(), readPersonalVocabulary(empty))
        assertTrue(empty.isClosed)
        assertEquals(emptyList(), readPersonalVocabulary(null))
    }

    @Test fun existingArabicAndEnglishShortcutsAndWeightsSurviveReading() {
        val records = newCursor().apply {
            addRow(arrayOf<Any?>(41L, "صباح الخير", "صخ", 250))
            addRow(arrayOf<Any?>(42L, "hello", null, 180))
        }
        assertEquals(listOf(Word("صباح الخير", "صخ", 250, 41L), Word("hello", null, 180, 42L)),
            readPersonalVocabulary(records))
        assertTrue(records.isClosed)
    }

    @Test fun addEditAndDeletePreserveRowIdentityShortcutWeightAndLocale() {
        val (context, provider) = testProvider()
        val arabic = Locale.forLanguageTag("ar-YE")
        assertTrue(savePersonalWord(context, Word("صباح الخير", "صخ", 180), arabic))
        assertTrue(savePersonalWord(context, Word("hello", null, null), null))
        val old = provider.rows.getValue(1)
        assertEquals("ar_YE", old.getAsString(Words.LOCALE))
        assertEquals("صخ", old.getAsString(Words.SHORTCUT))
        assertEquals(180, old.getAsInteger(Words.FREQUENCY))
        assertEquals(250, provider.rows.getValue(2).getAsInteger(Words.FREQUENCY))
        assertNull(provider.rows.getValue(2).getAsString(Words.LOCALE))

        val edit = Word("مرحبًا", "مر", 205, 1)
        assertTrue(savePersonalWord(context, edit, null))
        assertEquals(2, provider.rows.size)
        val updated = provider.rows.getValue(1)
        assertEquals("مرحبًا", updated.getAsString(Words.WORD))
        assertEquals("مر", updated.getAsString(Words.SHORTCUT))
        assertEquals(205, updated.getAsInteger(Words.FREQUENCY))
        assertNull(updated.getAsString(Words.LOCALE))
        assertEquals(0, provider.deletes)

        assertTrue(deletePersonalWord(context.contentResolver, edit))
        assertEquals(setOf(2L), provider.rows.keys)
        assertEquals("hello", provider.rows.getValue(2).getAsString(Words.WORD))
    }

    @Test fun rejectedEditNeverDeletesOrReinsertsThePreviousWord() {
        val (context, provider) = testProvider()
        assertTrue(savePersonalWord(context, Word("original", "orig", 200), Locale.ENGLISH))
        provider.rejectUpdates = true
        assertFalse(savePersonalWord(context, Word("changed", "chg", 210, 1), Locale.ENGLISH))
        assertFalse(deletePersonalWord(context.contentResolver, Word("new", null, null)))
        assertFalse(savePersonalWord(context, Word(" ", null, null), null))
        assertEquals(1, provider.inserts)
        assertEquals(0, provider.deletes)
        assertEquals("original", provider.rows.getValue(1).getAsString(Words.WORD))
        assertEquals("orig", provider.rows.getValue(1).getAsString(Words.SHORTCUT))
    }

    private fun testProvider(): Pair<Context, DictionaryProvider> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = DictionaryProvider()
        ShadowContentResolver.registerProviderInternal(requireNotNull(Words.CONTENT_URI.authority), provider)
        return context to provider
    }

    private fun newCursor() = MatrixCursor(arrayOf(Words._ID, Words.WORD, Words.SHORTCUT, Words.FREQUENCY))

    private class DictionaryProvider : ContentProvider() {
        val rows = mutableMapOf<Long, ContentValues>()
        var inserts = 0
        var deletes = 0
        var rejectUpdates = false
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri {
            assertEquals(Words.CONTENT_URI, uri)
            val id = (++inserts).toLong()
            rows[id] = ContentValues(values)
            return ContentUris.withAppendedId(uri, id)
        }
        override fun update(uri: Uri, values: ContentValues?, selection: String?,
            selectionArgs: Array<out String>?): Int {
            val row = rows[ContentUris.parseId(uri)] ?: return 0
            assertNull(selection)
            if (rejectUpdates) return 0
            row.putAll(values)
            return 1
        }
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            assertNull(selection)
            val removed = rows.remove(ContentUris.parseId(uri)) ?: return 0
            assertTrue(removed.containsKey(Words.WORD))
            deletes++
            return 1
        }
    }
}

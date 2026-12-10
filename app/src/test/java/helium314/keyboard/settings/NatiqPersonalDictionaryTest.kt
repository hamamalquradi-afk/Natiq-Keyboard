// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.database.MatrixCursor
import android.provider.UserDictionary.Words
import helium314.keyboard.settings.screens.Word
import helium314.keyboard.settings.screens.readPersonalVocabulary
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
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
            addRow(arrayOf<Any?>("صباح الخير", "صخ", 250))
            addRow(arrayOf<Any?>("hello", null, 180))
        }
        assertEquals(listOf(Word("صباح الخير", "صخ", 250), Word("hello", null, 180)),
            readPersonalVocabulary(records))
        assertTrue(records.isClosed)
    }

    private fun newCursor() = MatrixCursor(arrayOf(Words.WORD, Words.SHORTCUT, Words.FREQUENCY))
}

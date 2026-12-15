// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.dialogs.NatiqThemeSearch
import helium314.keyboard.settings.dialogs.NatiqThemeImport
import java.nio.charset.CharacterCodingException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NatiqThemeSearchTest {

    @Test fun rangeRequiresExactLengthAndSameStrongValidator() {
        val digest="a".repeat(64)
        val file=helium314.keyboard.keyboard.ContentFile(helium314.keyboard.keyboard.ContentKind.PAGE,
            "themes/pages/$digest.tsv",100L,digest)
        val tag="\"edition\""
        assertTrue(file.acceptsRange(17,"bytes 17-99/100",tag,tag))
        assertTrue(!file.acceptsRange(17,"bytes 17-99/100",tag,"\"changed\""))
        assertTrue(!file.acceptsRange(17,"bytes 17-99/100","W/$tag","W/$tag"))
        assertTrue(!file.acceptsRange(17,"bytes 18-99/100",tag,tag))
        assertTrue(!file.acceptsRange(17,"bytes 17-99/101",tag,tag))
        assertTrue(runCatching { file.copy(path="themes/pages/../escape.tsv") }.isFailure)
        assertTrue(runCatching { file.copy(bytes=262145L) }.isFailure)
        assertTrue(runCatching { file.copy(hash=digest.drop(1)) }.isFailure)
    }

    @Test fun collectionNamesAndIdsRemainIndependentOfLocale() {
        val collection = helium314.keyboard.keyboard.StudioCollection
        assertEquals(10,collection.arabic.distinct().size)
        assertEquals(collection.names.size,collection.arabic.size)
        assertTrue(NatiqThemeSearch.matches("مشربية",collection.arabic[8],"plate_8"))
        assertTrue(NatiqThemeSearch.matches("vinyl",collection.names[9],"plate_9"))
        assertEquals(setOf("plate_8","gallery_00-00"),
            NatiqThemeSearch.toggleFavorite(setOf("gallery_00-00"),"plate_8"))
    }

    @Test fun themeImportBoundsAndUnicode() {
        assertEquals("ناطق", NatiqThemeImport.readUtf8("\ufeffناطق".byteInputStream()))
        assertEquals(NatiqThemeImport.MAX_BYTES,
            NatiqThemeImport.readUtf8(ByteArray(NatiqThemeImport.MAX_BYTES) { 65 }.inputStream())?.length)
        assertNull(NatiqThemeImport.readUtf8(ByteArray(NatiqThemeImport.MAX_BYTES + 1).inputStream()))
        assertNull(NatiqThemeImport.fromClipboard("ع".repeat(NatiqThemeImport.MAX_BYTES)))
        assertEquals("ناطق", NatiqThemeImport.fromClipboard("ناطق"))
    }

    @Test(expected = CharacterCodingException::class) fun themeImportRejectsMalformedUtf8() {
        NatiqThemeImport.readUtf8(byteArrayOf(0xC3.toByte(), 0x28).inputStream())
    }

    @Test fun favoritesKeepExactStableIdsAndToggleIndependently() {
        val initial = setOf("local_dark", "نَاطق")
        val added = NatiqThemeSearch.toggleFavorite(initial, "ناطق")
        assertTrue(added == setOf("local_dark", "نَاطق", "ناطق"))
        assertTrue(NatiqThemeSearch.toggleFavorite(added, "ناطق") == initial)
        assertTrue(NatiqThemeSearch.toggleFavorite(initial, " ") == initial)
    }

    @Test fun matchesLocalizedNameWithHarakatOrTatweel() {
        assertTrue(NatiqThemeSearch.matches("بنفسجي داكن", "بَنَفْسَجِيّ دَاكِن", "muted_purple"))
        assertTrue(NatiqThemeSearch.matches("بنـفسجي", "بنفسجي", "muted_purple"))
        assertFalse(NatiqThemeSearch.matches("بنفسجي فاتح", "بنفسجي داكن", "muted_purple"))
    }

    @Test fun matchesAsciiIdOrAccentedLabelWithoutChangingCaseOrIdentifiers() {
        assertTrue(NatiqThemeSearch.matches("MUTED PURPLE", "Velours", "muted_purple"))
        assertTrue(NatiqThemeSearch.matches("Cafe", "Café", "coffee_theme"))
        assertTrue(NatiqThemeSearch.matches("cafe coffee", "Café", "coffee_theme"))
        assertFalse(NatiqThemeSearch.matches("lime", "Café", "coffee_theme"))
    }
}

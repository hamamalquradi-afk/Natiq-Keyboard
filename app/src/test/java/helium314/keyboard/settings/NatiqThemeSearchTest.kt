// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.settings.dialogs.NatiqThemeSearch
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NatiqThemeSearchTest {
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

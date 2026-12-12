// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NatiqEmojiFavoritesTest {
    @Test fun keepsExactVariantOrderAcrossPreferenceReads() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("natiq-test-emoji-favorites", Context.MODE_PRIVATE)
        val emoji = listOf("👍", "👍🏽", "👨‍👩‍👧‍👦")
        var favorites = NatiqEmojiFavorites.load(prefs)
        assertEquals(emptyList<String>(), favorites)
        emoji.forEach { favorites = NatiqEmojiFavorites.toggle(favorites, it) }
        NatiqEmojiFavorites.save(prefs, favorites)
        assertEquals(emoji, NatiqEmojiFavorites.load(
            context.getSharedPreferences("natiq-test-emoji-favorites", Context.MODE_PRIVATE)))
        NatiqEmojiFavorites.save(prefs, NatiqEmojiFavorites.toggle(NatiqEmojiFavorites.load(prefs), "👍🏽"))
        assertEquals(listOf("👍", "👨‍👩‍👧‍👦"), NatiqEmojiFavorites.load(prefs))
    }

    @Test fun offlineBilingualSearchMatchesCommonAliasesWithoutChangingTheEmoji() {
        assertEquals(listOf("😂"), NatiqEmojiFallback.search("ضَحِك"))
        assertEquals(listOf("❤️"), NatiqEmojiFallback.search("أحمر  قلب"))
        assertEquals(listOf("👨‍👩‍👧‍👦"), NatiqEmojiFallback.search("family"))
        assertEquals(listOf("☕"), NatiqEmojiFallback.search("COFF"))
        assertEquals(emptyList<String>(), NatiqEmojiFallback.search("nonexistent-phrase"))
    }

    @Test fun fullListKeepsExistingFavoritesButAllowsRemoval() {
        val favorites = List(128) { "⭐$it" }
        assertEquals(favorites, NatiqEmojiFavorites.toggle(favorites, "🐱"))
        assertEquals(127, NatiqEmojiFavorites.toggle(favorites, favorites.first()).size)
        assertEquals(favorites, NatiqEmojiFavorites.toggle(favorites, ""))
    }
}

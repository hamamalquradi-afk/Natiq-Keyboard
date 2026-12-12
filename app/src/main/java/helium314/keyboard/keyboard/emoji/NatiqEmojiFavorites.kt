// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.json.Json

internal object NatiqEmojiFavorites {
    private const val PREF = "natiq_emoji_favorites_v1"
    private const val MAX_SIZE = 128

    fun load(prefs: SharedPreferences): List<String> {
        val saved = prefs.getString(PREF, null) ?: return emptyList()
        return runCatching { Json.decodeFromString<List<String>>(saved) }
            .getOrNull().orEmpty().filter { it.isNotEmpty() }.distinct().take(MAX_SIZE)
    }

    fun save(prefs: SharedPreferences, favorites: List<String>) {
        prefs.edit { putString(PREF, Json.encodeToString(favorites)) }
    }

    fun toggle(current: List<String>, emoji: String): List<String> = when {
        emoji.isEmpty() -> current
        emoji in current -> current - emoji
        current.size >= MAX_SIZE -> current
        else -> current + emoji
    }
}

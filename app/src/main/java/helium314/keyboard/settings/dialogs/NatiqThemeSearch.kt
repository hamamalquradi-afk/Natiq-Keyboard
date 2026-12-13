// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.content.SharedPreferences
import java.text.Normalizer
import java.util.Locale

/** Filter locally without changing theme identifiers or displayed names. */
internal object NatiqThemeSearch {
    enum class Category { ALL, NATURE, HERITAGE, MINIMAL, CUSTOM }

    private val categories = mapOf(
        "natiq_aden_coast" to Category.NATURE,
        "natiq_palm_oasis" to Category.NATURE,
        "natiq_arctic_glass" to Category.NATURE,
        "natiq_sanaa_indigo" to Category.HERITAGE,
        "natiq_shibam_clay" to Category.HERITAGE,
        "natiq_coffee_dawn" to Category.HERITAGE,
        "natiq_sandstone" to Category.HERITAGE,
        "natiq_copper_workshop" to Category.HERITAGE,
        "natiq_preview" to Category.MINIMAL,
        "natiq_obsidian" to Category.MINIMAL,
        "natiq_rose_ink" to Category.MINIMAL,
        "natiq_mint_paper" to Category.MINIMAL,
    )

    fun inCategory(category: Category, id: String, isCustom: Boolean): Boolean = when (category) {
        Category.ALL -> true
        Category.CUSTOM -> isCustom
        else -> !isCustom && categories[id] == category
    }

    private const val PREF_FAVORITE_THEMES = "natiq_favorite_color_themes"

    fun loadFavorites(prefs: SharedPreferences): Set<String> =
        prefs.getStringSet(PREF_FAVORITE_THEMES, emptySet()).orEmpty().toSet()

    fun toggleFavorite(favorites: Set<String>, id: String): Set<String> = when {
        id.isBlank() -> favorites
        id in favorites -> favorites - id
        else -> favorites + id
    }

    fun saveFavorites(prefs: SharedPreferences, favorites: Set<String>) {
        prefs.edit().putStringSet(PREF_FAVORITE_THEMES, favorites.toSet()).apply()
    }

    fun matches(query: String, name: String, id: String): Boolean {
        val terms = searchKey(query).split(' ').filter(String::isNotEmpty)
        val candidates = listOf(searchKey(name), searchKey(id))
        return terms.all { term -> candidates.any { term in it } }
    }

    private fun searchKey(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .lowercase(Locale.ROOT)
        .filterNot { it == '\u0640' || Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        .map { if (it == '_' || it == '-' || it.isWhitespace()) ' ' else it }
        .joinToString("")
}

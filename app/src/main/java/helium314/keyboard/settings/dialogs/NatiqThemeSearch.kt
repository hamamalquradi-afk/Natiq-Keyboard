// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import java.text.Normalizer
import java.util.Locale

/** Filter locally without changing theme identifiers or displayed names. */
internal object NatiqThemeSearch {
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

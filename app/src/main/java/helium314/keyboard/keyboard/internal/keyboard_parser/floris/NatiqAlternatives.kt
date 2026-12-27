// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal.keyboard_parser.floris

// Leave delimiters interpreted by KeySpecParser to the original layout.
private val variants = mapOf(
    "=" to "≠≈≡", "<" to "≤≪⟨", ">" to "≥≫⟩", "≤" to "≪⊂⊆", "≥" to "≫⊃⊇",
    "+" to "±∓", "±" to "∓", "-" to "−–—_", "−" to "–—∓", "_" to "–—ـ",
    "×" to "⋅∏", "÷" to "∕∶", "*" to "×⋅∗", "/" to "÷∕", "^" to "ⁿ⁰¹²³",
    "√" to "∛∜", "∛" to "√∜", "∑" to "∏∪∩", "∏" to "∑∝", "∂" to "∇∆",
    "∫" to "∬∭∮", "∞" to "∀∃∴∝", "≠" to "≈≡∈∉∅", "π" to "φψω",
    "α" to "βεθλ", "β" to "αγδ", "γ" to "δελ", "θ" to "μσφψω",
    "∈" to "∉∅⊂⊆⊃⊇", "∪" to "∩⊂⊆⊃⊇", "%" to "‰٪", "°" to "′″",
    "$" to "€£¥₹﷼¢", "€" to "$£¥₹﷼¢", "#" to "№§¶", "@" to "©®™",
    "&" to "∧∩", "~" to "≈≃", "`" to "‘’", "." to "…•·", "," to "،؛",
    "،" to "؛…", "?" to "؟¿", "؟" to "?¿", "!" to "¡‼", ":" to "؛∴",
    ";" to "؛:", "(" to "[{⟨", ")" to "]}⟩", "[" to "({⟨", "]" to ")}⟩",
    "{" to "([⟨", "}" to ")]⟩", "ا" to "أإآٱءٰ", "ي" to "ىئ", "و" to "ؤ",
    "ه" to "ة", "ء" to "أإؤئ", "ت" to "ة", "ى" to "يئ", "ك" to "گک", "ق" to "ڨ", "ف" to "ڤ", "ب" to "پ", "ج" to "چ", "ة" to "ه",
    "a" to "áàâäæ", "e" to "éèêë", "i" to "íìîï", "o" to "óòôöø", "u" to "úùûü",
    "n" to "ñń", "s" to "ßš", "c" to "çć©", "r" to "®ř", "t" to "™†"
)

internal fun natiqAlternatives(label: String): List<String> {
    val key = label.singleOrNull() ?: return emptyList()
    val digit = key.digitToIntOrNull()
    if (digit != null) return listOf("⁰¹²³⁴⁵⁶⁷⁸⁹"[digit].toString(), "₀₁₂₃₄₅₆₇₈₉"[digit].toString())
    val marks = if (key in 'ء'..'ي' && key.isLetter()) "ًٌٍَُِّْٰـ" else ""
    return (variants[label].orEmpty() + marks).toList().filter { it != key }.distinct().map { it.toString() }
}

// The full inventory remains available on the diacritics page. Limit the live
// hold menu to the related letter family and a short set of frequent marks.
internal fun natiqPopup(label:String):List<String> {
    if (label=="ل") return listOf("لا","لأ","لإ","لآ")
    val candidates=natiqAlternatives(label.lowercase())
    if (label.singleOrNull()?.let { it in 'ء'..'ي' } == true)
        return candidates.filterNot { it in listOf("ً","ٌ","ٍ","ٰ","ـ","ْ") }
    return if (label.firstOrNull()?.isUpperCase()==true)
        candidates.map { it.uppercase() }.distinct() else candidates
}

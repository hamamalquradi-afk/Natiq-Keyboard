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
    return variants[label].orEmpty().filter { it != key }.map { it.toString() }.distinct()
}

private val primary = buildMap {
    fun row(keys:String, hints:String) {
        val values=hints.split(" ")
        require(keys.length==values.size)
        keys.forEachIndexed { i,c -> put(c.toString(),values[i]) }
    }
    row("ضصثقفغعهخحج","١ ٢ ٣ ٤ ٥ ٦ ٧ ٨ ٩ ٠ @")
    row("شسيبلاتنمكط","ڜ $ ى پ لا أ # ( ) گ /")
    row("ذءؤرىةوزظد","* آ \" ' ئ : ؛ ژ ! ؟")
    row("qwertyuiop","1 2 3 4 5 6 7 8 9 0")
    row("asdfghjkl","á ß $ _ & - + ( )")
    row("zxcvbnm","* \" ç : ; ñ ?")
}
private val families = mapOf(
    "د" to "?", "ظ" to "‼", "ن" to "[{", "م" to "]}", "ط" to "\\",
    "ر" to "ڕ", "ء" to "ؤئأإ", "y" to "ý", "r" to "ř", "f" to "ƒ", "l" to "ł",
    "d" to "ďđ", "g" to "ğ", "z" to "žźż", "a" to "ãåā", "o" to "õœ", "s" to "ś"
)
internal val marksGrid = listOf(
    "ِ","ٰ","ٓ","َ","ُ","ٔ","ٕ","ـ",
    "ً","ٌ","ٍ","ْ","ّ","ًّ","َّ","-",
    "/","؛","…","*",":","!","؟","@"
)

internal fun natiqPopup(label:String):List<String> {
    val key=label.lowercase()
    if (key=="ل") return listOf("لا","لأ","لإ","لآ")
    val items=listOfNotNull(primary[key])+natiqAlternatives(key)+families[key].orEmpty().map { it.toString() }
    return items.filterNot { it=="ٰ" }.map {
        if (label.firstOrNull()?.isUpperCase()==true && it.length==1) it.first().uppercaseChar().toString() else it
    }.distinct()
}

fun fieldPopup(language:String,label:String?):Array<String>? {
    val key=label?.lowercase() ?: return null
    val arabic=language=="ar"
    if (!arabic && language!="en") return null
    if (key=="." && arabic) {
        // The popup builder enumerates rows from the bottom.
        return (listOf(helium314.keyboard.keyboard.Key.POPUP_KEYS_FIXED_COLUMN_ORDER+"8")+
            marksGrid.chunked(8).asReversed().flatten().map { if(it.length==2) "◌$it|$it" else it }).toTypedArray()
    }
    if (key==".") return listOf("…","!","?",":",";","\"","'","“","”","‘","’").toTypedArray()
    if (key=="," || key=="،") return (if(arabic) ",؛:؟!«»…" else ";:'\"“”‘’،").map { it.toString() }.toTypedArray()
    if (key !in primary || arabic != (key.first() in 'ء'..'ي')) return null
    return natiqPopup(label).map { if(it=="\\") "\\\\" else it }.toTypedArray()
}

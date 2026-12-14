// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.dictionary.Dictionary

/** Original hand-written phrase continuations. No corpus counts or learned text. */
internal object NatiqContinuations {
    private val en = mapOf(
        "good" to "morning evening night", "good morning" to "everyone",
        "thank" to "you", "thank you" to "for very", "thank you very" to "much",
        "how" to "are can do", "how are" to "you", "how can" to "i we",
        "how can i" to "help", "can you" to "please help", "could you" to "please send",
        "see" to "you", "see you" to "soon tomorrow later", "see you next" to "week",
        "on my" to "way", "on the" to "way other", "in the" to "morning afternoon evening",
        "at the" to "end moment", "as soon" to "as", "as soon as" to "possible",
        "i am" to "going looking happy", "i have" to "a been", "i will" to "be call send",
        "i would" to "like", "would like" to "to", "i need" to "to a", "i want" to "to",
        "looking forward" to "to", "forward to" to "seeing hearing", "let me" to "know",
        "please let me" to "know", "please" to "send check let", "have a" to "great nice",
        "have a nice" to "day", "have a great" to "day weekend", "happy" to "birthday new",
        "happy new" to "year", "what time" to "is", "where are" to "you", "we are" to "going ready",
        "best" to "regards wishes", "a lot" to "of", "one of" to "the", "for the" to "first next"
    )
    private val ar = mapOf(
        "السلام" to "عليكم", "السلام عليكم" to "ورحمة", "عليكم ورحمة" to "الله",
        "ورحمة الله" to "وبركاته", "وعليكم" to "السلام", "صباح" to "الخير النور الورد",
        "مساء" to "الخير النور", "صباح الخير" to "يا للجميع", "مساء الخير" to "يا للجميع",
        "كيف" to "حالك الحال حالكم", "كيف يمكن" to "أن", "كيف يمكنني" to "مساعدتك",
        "إن شاء" to "الله", "ان شاء" to "الله", "ما شاء" to "الله", "بسم" to "الله",
        "بسم الله" to "الرحمن", "الله الرحمن" to "الرحيم", "الحمد" to "لله", "الحمد لله" to "على",
        "شكرا" to "لك لكم جزيلا", "شكرًا" to "لك لكم", "شكرا جزيلا" to "لك",
        "من" to "فضلك أجل خلال", "من فضلك" to "أرسل تأكد", "من أجل" to "ذلك",
        "في" to "هذا هذه الوقت", "في هذا" to "الوقت اليوم", "في هذه" to "الحالة اللحظة",
        "في الوقت" to "الحالي المناسب", "على سبيل" to "المثال", "بالنسبة" to "إلى لي",
        "إلى" to "اللقاء المنزل", "إلى اللقاء" to "غدا", "كل عام" to "وأنتم وأنت",
        "كل عام وأنتم" to "بخير", "كل عام وانت" to "بخير", "أريد" to "أن معرفة",
        "هل" to "يمكن لديك أنت", "هل يمكن" to "أن معرفة", "هل يمكن أن" to "تساعدني",
        "أنا" to "في بخير على", "أنا في" to "الطريق البيت", "انا في" to "الطريق البيت",
        "ايش" to "الأخبار رأيك", "كيفك" to "يا اليوم", "وين" to "أنت انت", "ما في" to "مشكلة",
        "تصبح" to "على", "تصبح على" to "خير", "مع" to "السلامة خالص", "مع خالص" to "الشكر التحية"
    )

    fun candidates(context: NgramContext, language: String, prefix: String): List<String> {
        val rules = when (language) { "ar" -> ar; "en" -> en; else -> return emptyList() }
        var phrase = ""
        var result = ""
        for (distance in 1..3) {
            val word = context.getNthPrevWord(distance)?.toString() ?: break
            if (word.isBlank() || word.length > 32) break
            phrase = (word.lowercase() + " " + phrase).trimEnd()
            rules[phrase]?.let { result = it }
        }
        return result.split(' ').filter { it.length > prefix.length && it.startsWith(prefix,true) }
            .map { if (it == "i" || prefix.firstOrNull()?.isUpperCase() == true) it.replaceFirstChar { c -> c.uppercase() } else it }
    }

    fun rank(rows: MutableList<SuggestedWordInfo>, context: NgramContext, language: String, prefix: String) {
        if (language != "en" && language != "ar") return
        val preferred = candidates(context,language,prefix)
        // An ordinary prefix match alone must not displace higher-confidence
        // spelling/case candidates. Only re-rank completions with contextual evidence.
        if (prefix.isNotEmpty() && preferred.isEmpty()) return
        val known = rows.mapTo(hashSetOf()) { it.mWord.lowercase() }
        for (word in preferred) {
            if (known.add(word.lowercase())) rows.add(SuggestedWordInfo(word, "", 0,
                if (prefix.isEmpty()) SuggestedWordInfo.KIND_PREDICTION else SuggestedWordInfo.KIND_COMPLETION,
                Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        // Stable sorting preserves native frequency and contextual ranking within each tier.
        rows.sortBy { item ->
            val completion = item.mWord.startsWith(prefix,true)
            when {
                completion && item.mSourceDict.mDictType in personal -> 0
                preferred.any { it.equals(item.mWord,true) } -> 1
                completion -> 2
                else -> 3
            }
        }
        if (rows.size > SuggestedWords.MAX_SUGGESTIONS) rows.subList(SuggestedWords.MAX_SUGGESTIONS, rows.size).clear()
    }
    private val personal = setOf(Dictionary.TYPE_USER, Dictionary.TYPE_USER_SHORTCUT, Dictionary.TYPE_USER_HISTORY)
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import java.util.Locale

/** Small bilingual fallback when the optional full emoji dictionary has no results. */
internal object NatiqEmojiFallback {
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val arabicMarks = Regex("[\\u0640\\u064B-\\u065F\\u0670]")
    private val catalogue = listOf(
        "😀" to "smile grinning happy ابتسامة سعيد فرح",
        "😂" to "laugh tears funny ضحك دموع مضحك",
        "❤️" to "heart love red قلب أحمر حب",
        "👍" to "thumbs up approve like إعجاب ممتاز موافق",
        "👋" to "wave hello goodbye مرحبا أهلا وداع",
        "🙏" to "thanks prayer please شكرا دعاء رجاء",
        "🔥" to "fire flame hot نار لهب حريق",
        "🎉" to "celebration party congrats حفلة احتفال مبروك",
        "✨" to "sparkles stars shine نجوم لمعان بريق",
        "😊" to "blush smile happy ابتسامة خجل سعادة",
        "😍" to "love eyes hearts عشق عيون حب",
        "😢" to "sad cry tear حزن بكاء دمعة",
        "😡" to "angry mad غضب غاضب",
        "🤔" to "think hmm thinking تفكير أفكر حيرة",
        "😴" to "sleep tired نوم نعاس تعب",
        "✅" to "check correct yes صح صحيح تم",
        "❌" to "wrong no cross خطأ لا رفض",
        "🐱" to "cat kitten قطة قط بس",
        "🐶" to "dog puppy كلب جرو",
        "🌹" to "rose flower وردة ورد زهور",
        "☕" to "coffee tea drink قهوة شاي كوب",
        "🍎" to "apple fruit تفاح فاكهة",
        "🚗" to "car vehicle سيارة مركبة",
        "🏠" to "house home بيت منزل",
        "🎂" to "cake birthday كعكة عيد ميلاد",
        "🎁" to "gift present هدية",
        "👨‍👩‍👧‍👦" to "family parents children عائلة أسرة أطفال",
        "🤝" to "handshake agreement مصافحة اتفاق",
        "💯" to "hundred perfect 100 مئة ممتاز",
        "☀️" to "sun sunny شمس مشمس",
        "🌙" to "moon night قمر ليل",
    ).map { (emoji, keywords) -> emoji to tokens(keywords) }

    private fun tokens(text: String): List<String> = text.lowercase(Locale.ROOT)
        .replace(arabicMarks, "").replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').split(separators).filter { it.isNotEmpty() }

    fun search(input: String): List<String> {
        val query = tokens(input.take(96))
        if (query.isEmpty()) return if (input.isBlank()) catalogue.take(12).map { it.first } else emptyList()
        return catalogue.asSequence()
            .filter { (_, terms) -> query.all { term -> terms.any { it.startsWith(term) } } }
            .map { it.first }.take(18).toList()
    }
}

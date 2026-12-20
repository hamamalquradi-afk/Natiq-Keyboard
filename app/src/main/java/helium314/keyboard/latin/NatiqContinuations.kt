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

    // Original short utterances. Derive counts for every suffix, not just sentence starts.
    private val samples=mapOf(
        "en" to """
            i would like to know more about the meeting
            i would like to send the report today
            i would like to book an appointment tomorrow
            please send me the address when you can
            please send me the file before the meeting
            please call me when you arrive home
            call me when you have time
            let me know when you are ready
            let me know if you need help
            i will be there in ten minutes
            i will be back in a few minutes
            i am on my way home now
            we can meet at the office tomorrow morning
            can we meet at the station today
            what is the best time to call
            what is your phone number
            where is the nearest hospital
            where is the nearest pharmacy
            looking forward to seeing you soon
            thanks for your time and help
            i hope you are doing well
            i hope you have a good day
            i need to check the schedule
            i need to make a reservation
            are you free this evening
            have you received my message
            see you tomorrow morning at the office
            the school computer library opens early
            the new computer program is ready
            my colleague will review the document tomorrow
            can you share the meeting location
            would you like to come with us
            please let us know your decision
            we will send you the details
            send me a message when you arrive
            i need your help with this project
            what are you doing tonight
            i am waiting for your reply
            thanks for your quick response
            see you at the weekend
            how was your day
            we should talk about this later
            have a safe trip home
            can i have your email address
            sorry for the late reply
            happy birthday to you
            do you want to join us
        """,
        "ar" to """
            كيف حالك اليوم يا صديقي
            كيف حالك يا أخي
            أريد أن أعرف موعد الاجتماع
            أريد أن أرسل لك رسالة
            أريد أن أحجز موعدا اليوم
            أريد أن أذهب إلى البيت
            سوف أذهب إلى المدرسة صباحا
            سوف أذهب إلى السوق اليوم
            سوف أذهب إلى العمل غدا
            أنا ذاهب إلى المنزل الآن
            من فضلك أرسل لي العنوان
            هل يمكنك إرسال رقم الهاتف
            هل يمكنك إرسال الملف اليوم
            هل لديك وقت للحديث
            هل أنت بخير اليوم
            أين يقع أقرب مستشفى
            أين تقع أقرب صيدلية
            متى يبدأ الاجتماع القادم
            ما هو الوقت المناسب للاتصال
            أشكرك على حسن التعاون
            بارك الله فيك يا أخي
            جزاك الله خيرا على مساعدتك
            الله يعطيك العافية يا غالي
            كل سنة وأنت طيب
            عيد مبارك وكل عام وأنتم بخير
            صباح النور والسرور
            مساء النور يا غالي
            في أمان الله وحفظه
            أشوفك على خير
            كيف أخبارك يا طيب
            كيف حالكم يا جماعة
            أيش أخبارك اليوم
            وين با تروح اليوم
            صباح الخير يا أهل اليمن
            عساك بخير يا غالي
            فين قدك يا صاحبي
            قدنا في الطريق عند السوق
            باجي بعد شوية إن شاء الله
            أيش تشتي من البقالة
            ايش تشتي نجيب لك
            ما بش حاجة يا أخي
            ما بش مشكلة خالص
            تمام يا عزيزي تسلم
            الله يسلمك ويحفظك
            هلا والله منور يا طيب
            حياك الله يا صاحبي
            كيف أصبحت يا حبيب
            بشرك الله بالخير والعافية
            عادني في الدوام اليوم
            دحين باروح عند الأهل
            اشتي أروح للبيت بدري
            بكرة با نلتقي في عدن
            با نروح صنعاء يوم الخميس
            عاده ما وصل للبيت
            عادك في البيت أو خرجت
            في المدرسة طلاب ومعلمون
            مدرسة الحي قريبة من البيت
            نحتاج إلى مدرس لغة عربية
            أريد أن أعرف موعد الاجتماع
            أريد أن أذهب إلى المدرسة
            أريد أن أرسل رسالة جديدة
            يرجى إرسال التفاصيل في أقرب وقت
            نرجو من الجميع الحضور في الموعد
            هل تريد أن نلتقي غدا
            هل لديك وقت للحديث
            متى يمكنني الاتصال بك
            أرسل لي العنوان من فضلك
            أتمنى لك يوما سعيدا
            شكرا على سرعة الرد
            نلتقي في الصباح إن شاء الله
            أنا في صنعاء اليوم
            متى با ترجع البيت
            تمام الحمد لله بخير
            على خير إن شاء الله
            ممكن ترسل لي الموقع
            اتصل بي عندما تصل
        """
    )
    private val transitions by lazy {
        samples.mapValues { (_,lines) ->
            val counts=mutableMapOf<String,MutableMap<String,Int>>()
            for(line in lines.trimIndent().lines()) {
                val words=line.split(' ')
                for(i in 1 until words.size) for(n in 1..minOf(i,3)) {
                    val row=counts.getOrPut(words.subList(i-n,i).joinToString(" ")) { linkedMapOf() }
                    row[words[i]]=(row[words[i]] ?: 0)+1
                }
            }
            counts.mapValues { (_,row) -> row.keys.sortedByDescending { row[it] }.take(SuggestedWords.MAX_SUGGESTIONS) }
        }
    }
    private val marks=Regex("[ًٌٍَُِّْٰـ]")
    fun candidates(context: NgramContext, language: String, prefix: String): List<String> {
        val rules = when (language) { "ar" -> ar; "en" -> en; else -> return emptyList() }
        var phrase = ""
        val common = if (language == "ar") NatiqCommonWords.arabic else NatiqCommonWords.english
        val result = linkedMapOf<String,String>()
        val contexts = mutableListOf<String>()
        for (distance in 1..3) {
            val word = context.getNthPrevWord(distance)?.toString() ?: break
            if (word.isBlank() || word.length > 32) break
            val token = if (language == "ar") marks.replace(word, "") else word.lowercase()
            phrase = (token + " " + phrase).trimEnd()
            contexts.add(phrase)
        }
        // Keep precise continuations first, then fill from progressively shorter contexts.
        for (key in contexts.asReversed()) {
            val broad = common[key] ?: if (language == "ar") aliases[folded(key)] else null
            val options = broad.orEmpty() + rules[key]?.split(' ').orEmpty() + transitions[language]?.get(key).orEmpty()
            for (item in options) {
                if (matches(item, prefix)) result.putIfAbsent(folded(item), item)
            }
            if (language == "en" && result.isNotEmpty()) break
        }
        return result.values.take(SuggestedWords.MAX_SUGGESTIONS)
            .map { if (it == "i" || prefix.firstOrNull()?.isUpperCase() == true) it.replaceFirstChar { c -> c.uppercase() } else it }
    }

    private val aliases by lazy { NatiqCommonWords.arabic.mapKeys { folded(it.key) } }

    private fun folded(word:String)=marks.replace(word.lowercase(),"").replace('أ','ا').replace('إ','ا')
        .replace('آ','ا').replace('ى','ي').replace('ة','ه')
    private fun matches(word:String,prefix:String)=prefix.isEmpty() || (folded(word).length > folded(prefix).length && folded(word).startsWith(folded(prefix)))

    private val lexicons by lazy {
        samples.mapValues { (_,lines) -> lines.trimIndent().split(' ','\n').groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key to folded(it.key) } }
    }
    internal fun fallback(language:String,prefix:String):List<String> {
        if(prefix.length !in 2..32 || prefix.drop(1).any { it.isUpperCase() }) return emptyList()
        val token=folded(prefix)
        if(token.length<2) return emptyList()
        return lexicons[language].orEmpty().asSequence().filter { it.second.length>token.length && it.second.startsWith(token) }
            .map { if(prefix.first().isUpperCase()) it.first.replaceFirstChar { c->c.uppercase() } else it.first }
            .take(4).toList()
    }
    internal fun phrase(context:NgramContext,language:String):String? {
        val a=context.getNthPrevWord(1)?.toString()?.lowercase() ?: return null
        val b=context.getNthPrevWord(2)?.toString()?.lowercase()
        val next=candidates(context,language,"").firstOrNull() ?: return null
        val table=transitions[language] ?: return null
        val tail=(table["$b $a $next"] ?: table["$a $next"])?.singleOrNull() ?: return null
        return "$next $tail"
    }

    /** Supply only selectable completions when the dictionary returned just the composing text.
     * Preserve the original candidate and all correction metadata. */
    @JvmStatic fun fillTypedOnly(words:SuggestedWords,language:String,muted:Set<String>):SuggestedWords {
        if(words.size()!=1 || words.mWillAutoCorrect || words.isPrediction || words.isPunctuationSuggestions) return words
        val typed=words.getInfo(0)
        if(!typed.isKindOf(SuggestedWordInfo.KIND_TYPED)) return words
        val rows=arrayListOf(typed)
        for(value in fallback(language,typed.mWord)) {
            if(value.lowercase() !in muted) rows.add(SuggestedWordInfo(value,"",0,
                SuggestedWordInfo.KIND_COMPLETION,Dictionary.DICTIONARY_HARDCODED,
                SuggestedWordInfo.NOT_AN_INDEX,SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        if(rows.size==1)return words
        return SuggestedWords(rows,words.mRawSuggestions,words.mTypedWordInfo,words.mTypedWordValid,
            false,words.mIsObsoleteSuggestions,words.mInputStyle,words.mSequenceNumber)
    }

    fun rank(rows: MutableList<SuggestedWordInfo>, context: NgramContext, language: String, prefix: String) {
        if (language != "en" && language != "ar") return
        val preferred = candidates(context,language,prefix)
        // An ordinary prefix match alone must not displace higher-confidence
        // spelling/case candidates. Only re-rank completions with contextual evidence.
        val extra=fallback(language,prefix)
        if (prefix.isNotEmpty() && preferred.isEmpty() && extra.isEmpty()) return
        val known = rows.mapTo(hashSetOf()) { it.mWord.lowercase() }
        for (word in preferred + extra + listOfNotNull(if (language == "en" && prefix.isEmpty()) phrase(context,language) else null)) {
            if (known.add(word.lowercase())) rows.add(SuggestedWordInfo(word, "", 0,
                if (prefix.isEmpty()) SuggestedWordInfo.KIND_PREDICTION else SuggestedWordInfo.KIND_COMPLETION,
                Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        // Stable sorting preserves native frequency and contextual ranking within each tier.
        val order = preferred.mapIndexed { i, word -> word.lowercase() to i }.toMap()
        if(preferred.isNotEmpty() || rows.none { it.mWord.equals(prefix,true) }) rows.sortBy { item ->
            val completion = item.mWord.startsWith(prefix,true)
            when {
                completion && item.mSourceDict.mDictType in personal -> 0
                item.mWord.lowercase() in order -> 1 + order.getValue(item.mWord.lowercase())
                completion -> 1 + order.size
                else -> 2 + order.size
            }
        }
        if (prefix.isEmpty() && rows.isNotEmpty()) {
            val weights = NatiqPairRank.scores(helium314.keyboard.latin.settings.Settings.getValues(),
                context, rows.map { it.mWord })
            if (weights.isNotEmpty()) rows.sortByDescending { weights[it.mWord] ?: 0 }
        }
        if (rows.size > SuggestedWords.MAX_SUGGESTIONS) rows.subList(SuggestedWords.MAX_SUGGESTIONS, rows.size).clear()
    }
    private val personal = setOf(Dictionary.TYPE_USER, Dictionary.TYPE_USER_SHORTCUT, Dictionary.TYPE_USER_HISTORY)
}

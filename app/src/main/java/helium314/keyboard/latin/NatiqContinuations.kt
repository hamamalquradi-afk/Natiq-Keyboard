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
        "مساء" to "الخير الورد النور الفل العسل الجمال السعادة الحب الخيرات الهنا العوافي الشوق", "صباح الخير" to "يا للجميع", "مساء الخير" to "يا للجميع",
        "كيف" to "حالك الحال حالكم صحتك الوضع أمورك أخبارك الجو كانت يعني أحوالك",
        "إيش" to "معك تريد الأخبار رأيك", "إيش معك" to "اليوم من جديد",
        "إيش تريد" to "مني تقول", "معك اليوم" to "من وقت", "معك اليوم من" to "جديد",
        "عادك" to "في هنا معي صاحي", "تشتي" to "تروح تأكل مني", "وينك" to "يا الحين",
        "معك" to "وقت اليوم خبر", "كيف حالك" to "اليوم يا", "الورد" to "والياسمين", "كيف يمكن" to "أن", "كيف يمكنني" to "مساعدتك",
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
            كيف حالك يا صاحبي من زمان ما شفناك
            ما عليك إلا العافية الله يحفظك
            الله يبارك فيك يا أخي
            الله يرضى عليك يا ولدي
            الله يوفقك في دراستك
            الله يعينك على شغلك
            فين أنت الحين أنا قد وصلت
            وين أنت يا رجال قد أنا عند الباب
            من وين أنت يا أخي
            ايش معك من أخبار اليوم
            ما في شي جديد إلى الآن
            ما في أحد في البيت
            ما معي إلا حق الطريق
            ما معي شي يا أخي
            لا ما زلت في البيت
            ما عاد في وقت كثير
            ما عاد بش وقت
            ما عاد باقدر أجي اليوم
            هل قد رجعت من المدرسة
            أنا باجي لك بعد ما أخلص
            باجي عندك بعد المغرب إن شاء الله
            قد أنا عند الباب افتح لي
            قد أنا في البيت من أمس
            قد هو في الطريق
            قد هو جاهز من أمس
            على خير يا غالي
            ما شاء الله تبارك الله
            الحمد لله على السلامة يا غالي
            الحمد لله رب العالمين
            الحمد لله على كل حال
            أيوه يا أخي أنا معك
            كيف الحال يا أهل اليمن
            تمام الحمد لله كيف أنت
            إيش معك اليوم من جديد
            إيش تريد مني أسوي لك
            وين تشتي تروح بعد الغداء
            وين عادك في السوق ولا قد رجعت
            عادك في البيت ولا قد خرجت
            عادك معي على الخط
            قد وصلت البيت الحمد لله
            قد أنا في الطريق إليك
            ما عاد معي وقت اليوم
            ما بش مشكلة باجي بعد المغرب
            باجي لك بعد صلاة العصر
            كيف حالكم يا أهل البيت
            كيف أمورك يا طيب
            من فين أجيب لك الخبر
            الله يسلمك ويحفظك من كل شر
            الله يعطيك العافية يا غالي
            متى باترجع من الدوام
            تمام يا صاحبي نشوفك بكرة
            أريد الذهاب إلى المستشفى اليوم
            أريد الذهاب إلى المدرسة غدا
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
            counts.mapValues { (_,row) -> row.keys.sortedByDescending { row[it] }.take(5) }
        }
    }
    private val connectors=setOf("في","إلى","الى","على","عن","من")
    private val marks=Regex("[ًٌٍَُِّْٰـ]")
    fun candidates(context: NgramContext, language: String, prefix: String): List<String> {
        val rules = when (language) { "ar" -> ar; "en" -> en; else -> return emptyList() }
        var phrase = ""
        var result = ""
        var alternatives = emptyList<String>()
        var contextual = emptyList<String>()
        var corpus = emptyList<String>()
        var specific = false
        for (distance in 1..4) {
            val word = context.getNthPrevWord(distance)?.toString()?.trimEnd('،',',',':','؛') ?: break
            if (word.isBlank() || word.length > 32) break
            if ((language=="ar") != (word.first() in '؀'..'ۿ')) break
            val token=if(language=="ar") marks.replace(word,"") else word.lowercase()
            phrase = (token + " " + phrase).trimEnd()
            // Bare prepositions are ambiguous. Require the previous word
            // before promoting a corpus or suffix continuation for them.
            val ambiguous = distance == 1 && token in connectors
            if (!ambiguous && language=="ar") ArabicRelations.rows[phrase]?.let {
                corpus=it
                specific=distance>=2
            }
            if (!ambiguous) ContextBank.chains[phrase]?.let { contextual=it }
            ContextBank.index[phrase]?.let { values ->
                if (values.any { matches(it,prefix) }) alternatives = values
            }
            val learned=transitions[language]?.get(phrase)
            if (learned!=null && learned.any { matches(it,prefix) }) result=learned.joinToString(" ")
            rules[phrase]?.takeIf { words -> words.split(' ').any { matches(it,prefix) } }?.let { result = it }
        }
        val ranked=if (specific) corpus + alternatives + contextual else alternatives + contextual + corpus
        return (result.split(' ') + ranked).distinct().filter { matches(it,prefix) }
            .map { if (it == "i" || prefix.firstOrNull()?.isUpperCase() == true) it.replaceFirstChar { c -> c.uppercase() } else it }.distinctBy { it.lowercase() }
    }

    private fun folded(word:String)=marks.replace(word.lowercase(),"").replace('أ','ا').replace('إ','ا')
        .replace('آ','ا').replace('ى','ي').replace('ة','ه')
    private fun matches(word:String,prefix:String)=word.length>prefix.length && folded(word).startsWith(folded(prefix))

    private val lexicons by lazy {
        samples.mapValues { (_,lines) -> lines.trimIndent().split(' ','\n').groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key to folded(it.key) } }
    }
    internal fun fallback(language:String,prefix:String):List<String> {
        if(prefix.length !in 2..32 || prefix.drop(1).any { it.isUpperCase() }) return emptyList()
        val token=folded(prefix)
        if(token.length<2) return emptyList()
        val bank = ContextBank.vocabulary[prefix.first().lowercaseChar()].orEmpty()
            .asSequence().filter { (language == "ar" && it.first() in '؀'..'ۿ') ||
                (language == "en" && it.first().lowercaseChar() in 'a'..'z') }
            .map { it to folded(it) }
        return (lexicons[language].orEmpty().asSequence()+bank).distinctBy { it.first }.filter { it.second.length>token.length && it.second.startsWith(token) }
            .map { if(prefix.first().isUpperCase()) it.first.replaceFirstChar { c->c.uppercase() } else it.first }
            .take(16).toList()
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
        for (word in preferred+extra+listOfNotNull(if(prefix.isEmpty()) phrase(context,language) else null)) {
            if (known.add(word.lowercase())) rows.add(SuggestedWordInfo(word, "", 0,
                if (prefix.isEmpty()) SuggestedWordInfo.KIND_PREDICTION else SuggestedWordInfo.KIND_COMPLETION,
                Dictionary.DICTIONARY_HARDCODED, SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
        }
        // Stable sorting preserves native frequency and contextual ranking within each tier.
        if(preferred.isNotEmpty() || rows.none { it.mWord.equals(prefix,true) }) rows.sortBy { item ->
            val completion = item.mWord.startsWith(prefix,true)
            when {
                completion && item.mSourceDict.mDictType in personal -> 0
                preferred.any { it.equals(item.mWord,true) } -> 1
                completion -> 2
                else -> 3
            }
        }
        if (prefix.isEmpty() && preferred.isNotEmpty()) {
            val order = preferred.mapIndexed { i, word -> word.lowercase() to i }.toMap()
            rows.sortBy { order[it.mWord.lowercase()] ?: Int.MAX_VALUE }
        }
        if (rows.size > SuggestedWords.MAX_SUGGESTIONS) rows.subList(SuggestedWords.MAX_SUGGESTIONS, rows.size).clear()
    }
    private val personal = setOf(Dictionary.TYPE_USER, Dictionary.TYPE_USER_SHORTCUT, Dictionary.TYPE_USER_HISTORY)
}

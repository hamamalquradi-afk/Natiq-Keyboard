// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.natiqAlternatives
import helium314.keyboard.latin.database.finiteRetention
import helium314.keyboard.keyboard.MainKeyboardView.DismissGesture
import kotlin.test.*
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.marksGrid

class NatiqFieldTest {
    @Test fun consecutiveChoices() {
        for (line in listOf("إيش معك اليوم من جديد","إيش تريد مني","How are you","Good morning","thank you",
            "أريد الذهاب إلى المستشفى اليوم")) {
            val words=line.split(" ")
            for(i in 1..words.lastIndex) {
                val ctx=context(*words.take(i).takeLast(3).toTypedArray())
                val result=NatiqContinuations.candidates(ctx,if(line.first()>'z')"ar" else "en","")
                assertTrue(words[i] in result,"$line $i $result")
            }
        }
        assertEquals(24,marksGrid.distinct().size)
        assertTrue(marksGrid.none { '◌' in it })
        val voice=NatiqVoiceText()
        voice.partial("هذه تجربتك أنت")
        assertEquals("هذه تجربتك أنت",voice.final("هذه تجربتك"))
        assertEquals(" وليست نسخة من تجارب الآخرين",voice.final("وليست نسخة من تجارب الآخرين"))
    }

    @Test fun downwardIntent() {
        assertFalse(DismissGesture.deliberate(2f, 15f, 64f, 70))
        assertFalse(DismissGesture.deliberate(60f, 68f, 64f, 90))
        assertFalse(DismissGesture.deliberate(0f, -92f, 64f, 180))
        assertFalse(DismissGesture.deliberate(0f, 92f, 64f, 500))
        assertTrue(DismissGesture.deliberate(-7f, 72f, 64f, 180))
        assertTrue("hello" in NatiqContinuations.fallback("en", "hell"))
    }

    private fun context(vararg words: String) = NgramContext(*words.reversed().map { NgramContext.WordInfo(it) }.toTypedArray())

    @Test fun fieldLexiconAndMultilingualPhrases() {
        assertTrue(ContextBank.index.size>=300)
        assertTrue(ContextBank.index.values.sumOf { it.size }>=5500)
        for ((prefix, targets) in mapOf("مستشف" to listOf("مستشفى","مستشفيات"),
            "جامع" to listOf("جامعة","جامعات"),"beautif" to listOf("beautiful","beautifully"),
            "comput" to listOf("computer","computing"))) {
            val locale=if(prefix.first().code>127)"ar" else "en"
            assertTrue(NatiqContinuations.fallback(locale,prefix).containsAll(targets),prefix)
        }
        val evening=NatiqContinuations.candidates(context("مساء"),"ar","")
        assertTrue(evening.size>=40 && "الورد والياسمين" in evening)
        assertEquals(evening.distinct(),evening)
        assertTrue("you very much" in NatiqContinuations.candidates(context("thank"),"en",""))
    }

    @Test fun field107SuffixesAndSymbols() {
        for((key,value) in mapOf("مساء" to "الورد والياسمين","كيف" to "حالك اليوم",
            "السلام" to "عليكم ورحمة الله وبركاته","الحمد" to "لله رب العالمين")) {
            val options=NatiqContinuations.candidates(context(key),"ar","")
            assertTrue(value in options)
            assertEquals(options.distinct(),options)
            assertFalse(options.any { it.startsWith("$key ") })
        }
        for((prefix,target) in mapOf("صبا" to "صباح","المستش" to "المستشفى","الجام" to "الجامعة",
            "translat" to "translation","applic" to "application","keybo" to "keyboard"))
            assertTrue(target in NatiqContinuations.fallback(if(prefix.first() in 'a'..'z')"en" else "ar",prefix))
        val shelf=SymbolShelf.groups.values.flatten()
        assertTrue(listOf("??","/*","*/","<!--","-->","/=","*=","٪","٫","٬").all { it in shelf })
    }

    @Test fun symbolInventoryAndLogicalLines() {
        val inventory=SymbolShelf.groups.values.flatten()
        assertEquals(inventory.distinct(), inventory)
        for (v in (33..126).map { it.toChar() }.filterNot { it.isLetterOrDigit() })
            assertTrue(v.toString() in inventory)
        SymbolShelf.groups.values.forEach { assertEquals(it.distinct(),it) }
        assertTrue(inventory.none { '◌' in it })
        assertTrue("∆θµΩ∠⊥∥ٕٓٔ".all { it.toString() in inventory })
        val popup=helium314.keyboard.keyboard.internal.keyboard_parser.floris.natiqPopup("ل")
        assertEquals(listOf("لا","لأ","لإ","لآ"),popup)
        val text="abc\r\nمرحبا\n😊"
        assertEquals(text.length,helium314.keyboard.keyboard.deletionLineStart(text,0,text.length))
        assertEquals(5,helium314.keyboard.keyboard.deletionLineStart(text,2,text.length))
        assertEquals(0,helium314.keyboard.keyboard.deletionLineStart(text,3,text.length))
        assertNull(helium314.keyboard.keyboard.deletionLineStart("partial",1,2048))
    }

    @Test fun retentionRequiresExplicitDuration() {
        assertFalse(finiteRetention(0))
        assertFalse(finiteRetention(121))
        assertTrue(listOf(60,360,1440,10080,43200).all(::finiteRetention))
    }

    @Test fun naturalPausesAndInterruptedComposition() {
        val state = NatiqVoiceText()
        assertEquals("سلام", state.partial("سلام"))
        assertNull(state.partial("سلام"))
        state.retain()
        assertFalse(state.hasPartial)
        assertEquals(" world", state.final("world"))
        assertEquals(100L, natiqRetryDelay(1,true))
        assertEquals(1350L, natiqRetryDelay(3,false))
    }

    @Test fun keyboardShortcutsMapOnlyToRealOperations() {
        assertEquals(listOf(android.R.id.selectAll,android.R.id.cut,android.R.id.copy,android.R.id.paste),
            "aXcV".map { checkNotNull(shortcutId(it.code)) })
        assertNull(shortcutId('ب'.code))
    }

    @Test fun relatedAlternativesCoverBothNumeralRows() {
        for (digit in 0..9) {
            val choices = natiqAlternatives(digit.toString())
            assertEquals(2, choices.size)
            assertEquals(choices, natiqAlternatives(('٠'+digit).toString()))
        }
        assertEquals(listOf("≠","≈","≡"), natiqAlternatives("="))
        assertTrue("أإآ".all { it.toString() in natiqAlternatives("ا") } && "ًٌٍَُِّْٰـ".all { it.toString() in marksGrid })
        assertTrue(natiqAlternatives("Ctrl").isEmpty())
    }

    @Test fun multiwordContextAndLanguageBoundaries() {
        assertEquals(listOf("much"),NatiqContinuations.candidates(context("thank","you","very"),"en",""))
        assertEquals(listOf("الطريق"),NatiqContinuations.candidates(context("أنا","في"),"ar","الط"))
        assertFalse("الطريق" in NatiqContinuations.candidates(context("في"),"ar",""))
        assertTrue(NatiqContinuations.candidates(context("أنا","في"),"en","").isEmpty())
        assertTrue(NatiqContinuations.candidates(context("thank","you."),"en","").isEmpty())
    }

    @Test fun configuredSilenceAndProviderBounds() {
        for(seconds in listOf(3,5,10,15,30)) assertEquals(seconds*1000L,silenceTarget(seconds))
        assertEquals(10000L,silenceTarget(-1))
        assertEquals(0,retryBudget(0,true))
        assertEquals(3,retryBudget(2,false))
        assertTrue(retryBudget(1,true) in 4 until retryBudget(2,true))
        val state=NatiqVoiceText()
        repeat(60) {
            val word="word$it"
            val expected=if(it==0)word else " $word"
            assertEquals(expected,state.partial(word))
            assertNull(state.partial(word))
            assertEquals(expected,state.final(word))
            assertFalse(state.hasPartial)
        }
    }

    @Test fun limitedScreenshotFilter() {
        for(name in listOf("Screenshot_2026.png","Screenshot 21.JPEG","لقطة شاشة ٧.webp")) assertTrue(screenshotName(name))
        for(name in listOf("photo.png","screenshot.mp4","Screenshot.jpg.exe")) assertFalse(screenshotName(name))
    }

    @Test fun contextualPredictionBenchmark() {
        val cases=mapOf(
            "ar" to listOf("السَّلَام عليكم","كيف حالك اليوم","أريد أن أرسل","سوف أذهب إلى العمل","متى يبدأ الاجتماع","بارك الله فيك","في أمان الله","كيف أخبارك يا","هل يمكنك إرسال","أنا في الطريق","كل عام وأنتم بخير","على سبيل المثال"),
            "en" to listOf("how are you","thank you very much","would like to book","please send me the","i hope you are","i will be there","we can meet at","where is the nearest","what is your phone","are you free this","see you next week","as soon as possible"))
        for((lang,items) in cases) {
            val ranks=items.map { sample ->
                val words=sample.split(" ")
                val ctx=context(*words.dropLast(1).takeLast(3).toTypedArray())
                NatiqContinuations.candidates(ctx,lang,"").indexOf(words.last())
            }
            println("benchmark $lang "+listOf(1,3,5).map { k -> ranks.count { it in 0 until k } })
            assertTrue(ranks.all { it in 0..2 }, "$lang: $ranks")
        }
    }

    @Test fun lexicalBackoffAndMarkInventory() {
        assertTrue("صباح" in NatiqContinuations.fallback("ar","صبا"))
        assertTrue("computer" in NatiqContinuations.fallback("en","comput"))
        assertTrue("مدرسة" in NatiqContinuations.fallback("ar","مَدْر"))
        assertTrue("باجي" in NatiqContinuations.fallback("ar","با"))
        assertTrue(NatiqContinuations.fallback("en","مد").isEmpty())
        assertEquals("me when",NatiqContinuations.phrase(context("please","call"),"en"))
        for(letter in "ابتثجحخدذرزسشصضطظعغفقكلمنهوي") {
            val items=natiqAlternatives(letter.toString())
            assertEquals(items.distinct(),items)
            assertTrue("ًٌٍَُِّْـ".all { it.toString() !in items && it.toString() in marksGrid })
            assertTrue(items.none { '◌' in it })
        }
    }

    @Test fun heldOutContinuationProbe() {
        val probes=listOf(
            "en" to "glad you received my message", "en" to "later we can meet at",
            "en" to "we must check the schedule","en" to "maybe it is the best",
            "en" to "who can share the meeting", "en" to "they will send you the",
            "en" to "did he enjoy the concert","en" to "when is the train",
            "ar" to "صديقي متى يمكنني الاتصال", "ar" to "حاول إرسال التفاصيل في",
            "ar" to "هل تعرف موعد الاجتماع", "ar" to "أتمنى لك يوما مباركا",
            "ar" to "يا أحمد عاده ما وصل","ar" to "يا خوي حياك الله",
            "ar" to "عادني في الدوام وبعدين","ar" to "قول لي فين قدك")
        for((lang,items) in probes.groupBy({it.first},{it.second})) {
            val ranks=items.map {
                val tokens=it.split(' ')
                val history=context(*tokens.dropLast(1).takeLast(3).toTypedArray())
                NatiqContinuations.candidates(history,lang,"").indexOf(tokens.last())
            }
            println("held-out $lang "+listOf(1,3,5).map { k -> ranks.count { it in 0 until k } })
            assertEquals(8,ranks.size)
        }
    }
}

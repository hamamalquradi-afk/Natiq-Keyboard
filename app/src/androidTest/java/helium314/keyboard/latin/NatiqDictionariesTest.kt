// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.android.inputmethod.keyboard.ProximityInfo
import helium314.keyboard.keyboard.internal.TouchPositionCorrection
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class NatiqDictionariesTest {
    @Test fun replacingOrClosingAPendingDictionaryCannotRepublishTheOldLanguage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = DictionaryFacilitatorImpl()
        fun load(locale: Locale) {
            manager.resetDictionaries(context, locale, false, false, false, true, "natiq_qa_", null)
        }
        try {
            load(Locale.US)
            val arabic = Locale.forLanguageTag("ar-YE")
            load(arabic)
            manager.waitForLoadingMainDictionaries(15, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(arabic, manager.getMainLocale())
            assertTrue(manager.hasAtLeastOneInitializedMainDictionary())
            load(Locale.UK)
        } finally {
            manager.closeDictionaries()
        }
        manager.waitForLoadingMainDictionaries(15, java.util.concurrent.TimeUnit.SECONDS)
        assertFalse(manager.isActive())
        assertFalse(manager.hasAtLeastOneInitializedMainDictionary())
    }

    @Test fun bundledDictionariesLoadAndReturnRealSuggestionsOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val proximity = ProximityInfo(1, 1, 100, 100, 10, 10, emptyList(), TouchPositionCorrection())
        assertNotEquals(0L, proximity.nativeProximityInfo)
        val queries = mapOf(
            "ar-YE" to listOf("م", "الم", "است", "كتب"),
            "en-US" to listOf("com", "pro", "inter", "trans"),
            "en-GB" to listOf("com", "pro", "inter", "trans")
        )
        val settings = SettingsValuesForSuggestion(true, false)
        for ((tag, prefixes) in queries) {
            val locale = Locale.forLanguageTag(tag)
            val startOpen = SystemClock.elapsedRealtimeNanos()
            val dictionaries = DictionaryFactory.getMainDictsForLocale(context, locale, false)
            val durationOpen = (SystemClock.elapsedRealtimeNanos() - startOpen) / 1_000_000.0
            try {
                val inventory = DictionaryFactory.getAvailableDictsForLocale(locale, context, false)
                assertEquals("Main dictionary for $tag; types=${dictionaries.map { it.mDictType }}; " +
                    "asset candidates=${inventory.second}; cache sizes=${inventory.first.map { it.length() }}",
                    1, dictionaries.count { it.mDictType == "main" })
                val main = dictionaries.single { it.mDictType == "main" }
                val supplement = dictionaries.singleOrNull { it.mDictType == "natiqlex" }
                if (locale.language == "ar") {
                    assertTrue(main.isInDictionary("مستشفى"))
                    assertTrue(main.isInDictionary("الكتاب"))
                    assertNull(supplement)
                } else {
                    assertTrue(main.isInDictionary("computer"))
                    assertNotNull(supplement)
                }
                // No personal data. Include both covered phrases and unseen controls.
                val corpus = if (locale.language=="ar") listOf("السلام عليكم ورحمة", "كيف حالك",
                    "من فضلك أرسل", "شكرا جزيلا لك", "أنا في البيت", "كل عام وأنتم بخير",
                    "في هذه اللحظة", "هل يمكن أن تساعدني", "تفتح المكتبة صباحا", "تأخر القطار اليوم",
                    "ذهب الأطفال للحديقة", "وصلت رسالة جديدة")
                else listOf("thank you very much", "see you tomorrow", "how are you", "i would like",
                    "on my way", "have a nice day", "as soon as possible", "in the evening",
                    "the garden is quiet", "clouds cover the sky", "a train arrived", "she reads books")
                val ranks = Array(2) { mutableListOf<Int>() }
                var nativeNs=0L
                var rankingNs=0L
                for (line in corpus) {
                    val words=line.split(' ')
                    val previous=NgramContext(*words.dropLast(1).reversed().map { NgramContext.WordInfo(it) }.toTypedArray())
                    val empty=ComposedData(InputPointers(1),false,"")
                    val before=SystemClock.elapsedRealtimeNanos()
                    val rows=dictionaries.flatMap {
                        it.getSuggestions(empty,previous,proximity.nativeProximityInfo,settings,1,1.0f,null).orEmpty()
                    }.sortedByDescending { it.mScore }.distinctBy { it.mWord }.toMutableList()
                    nativeNs+=SystemClock.elapsedRealtimeNanos()-before
                    fun record(i:Int) {
                        val position=rows.indexOfFirst { it.mWord.equals(words.last(),true) }
                        ranks[i].add(if(rows.isEmpty()) -1 else position+1)
                    }
                    record(0)
                    val startRank=SystemClock.elapsedRealtimeNanos()
                    NatiqContinuations.rank(rows,previous,locale.language,"")
                    rankingNs+=SystemClock.elapsedRealtimeNanos()-startRank
                    record(1)
                }
                ranks.forEachIndexed { stage,r ->
                    val mrr=r.map { if(it>0) 1.0/it else 0.0 }.average()
                    Log.i("NATIQ-DICT-QA","prediction=$tag stage=$stage n=${r.size} top1=${r.count { it==1 }} top3=${r.count { it in 1..3 }} available=${r.count { it>=0 }} mrr=$mrr nativeNs=$nativeNs rankingNs=$rankingNs")
                }
                assertTrue(ranks[1].count { it in 1..3 } >= 8)
                for (prefix in prefixes) {
                    val pointers = InputPointers(prefix.length)
                    // Intentionally reuse coordinates, timestamps and session across independent
                    // prefixes, as non-touch input can. Cached words must not leak between queries.
                    prefix.forEachIndexed { i, _ -> pointers.addPointer(-1, -1, 0, i) }
                    val data = ComposedData(pointers, false, prefix)
                    val start = SystemClock.elapsedRealtimeNanos()
                    val nativeCounts = dictionaries.map {
                        it.getSuggestions(data, NgramContext.EMPTY_PREV_WORDS_INFO,
                            proximity.nativeProximityInfo, settings, 1, 1.0f, null).orEmpty()
                    }
                    val elapsed = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                    val unique = nativeCounts.flatten().map { it.mWord }.distinct()
                    val completions = unique.count { it.startsWith(prefix, ignoreCase = true) && it.length > prefix.length }
                    Log.i("NATIQ-DICT-QA", "locale=$tag prefix=$prefix assets=${dictionaries.size} native=${nativeCounts.map { it.size }} unique=${unique.size} prefixMatches=$completions elapsedMs=$elapsed openMs=$durationOpen")
                    assertTrue("Expected useful completions for $tag/$prefix", completions > 0)
                    assertTrue(nativeCounts.all { it.size <= SuggestedWords.MAX_SUGGESTIONS })
                }
            } finally {
                dictionaries.forEach { it.close() }
            }
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.settings.SettingsValues

object QuickText {
    private fun allowed(s:SettingsValues)=BuildConfig.NATIQ && !s.mIncognitoModeEnabled &&
        !s.mInputAttributes.mIsPasswordField && !s.mInputAttributes.mNoLearning && s.mSuggestionsEnabled

    @JvmStatic fun lookup(s:SettingsValues,word:String,automatic:Boolean):String? {
        if(!allowed(s) || word.length !in 1..32 || word.any { !it.isLetter() }) return null
        val key=word.lowercase()
        val prefs=s.natiqPreferences
        if(automatic && !prefs.getBoolean("n5_auto_"+key,false)) return null
        return prefs.getString("n5_text_"+key,null)?.takeIf { it.length in 1..1024 && it.isNotBlank() }
    }

    private fun learns(s:SettingsValues) = allowed(s) && s.mUsePersonalizedDicts &&
        s.natiqPreferences.getBoolean("n6_pairs",false)

    // Delay learning by a complete word. Only retain a bounded pair of plain words
    // when the user explicitly enables local association learning.
    @JvmStatic fun observe(s:SettingsValues, context:NgramContext) {
        if (!learns(s)) return
        val pair = (3 downTo 2).map { context.getNthPrevWord(it)?.toString()?.lowercase() ?: return }
        if (pair.any { it.length !in 2..28 || !it.all(Char::isLetter) }) return
        val p = s.natiqPreferences
        val third=context.getNthPrevWord(1)?.toString()?.lowercase()
        if (third != null && third.length in 2..28 && third.all(Char::isLetter)) {
            val recent=p.getString("n7_triples","").orEmpty().lineSequence().filter { it.isNotBlank() }.take(191)
            p.edit().putString("n7_triples",(sequenceOf((pair+third).joinToString(" "))+recent).joinToString("\n")).apply()
        }
        val history = p.getString("n6_history","").orEmpty().lineSequence().filter { it.isNotBlank() }.take(255)
        p.edit().putString("n6_history", (sequenceOf(pair.joinToString(" ")) + history).joinToString("\n")).apply()
    }

    fun adaptive(s:SettingsValues, context:NgramContext, prefix:String):List<String> {
        if (!learns(s)) return emptyList()
        val prev = context.getNthPrevWord(1)?.toString()?.lowercase() ?: return emptyList()
        val prior=context.getNthPrevWord(2)?.toString()?.lowercase()
        val phrases=s.natiqPreferences.getString("n7_triples","").orEmpty().lineSequence()
            .mapNotNull { line -> when {
                prior!=null && line.startsWith("$prior $prev ") -> line.substringAfterLast(' ')
                line.startsWith("$prev ") -> line.substringAfter(' ')
                else -> null
            } }.filter { it.length>prefix.length && it.startsWith(prefix,true) }
            .groupingBy { it }.eachCount().filterValues { it>=2 }.entries.sortedByDescending { it.value }.map { it.key }
        val pairs=s.natiqPreferences.getString("n6_history","").orEmpty().lineSequence()
            .filter { it.startsWith("$prev ") }.map { it.substringAfter(' ') }
            .filter { it.length > prefix.length && it.startsWith(prefix,true) }
            .groupingBy { it }.eachCount().filterValues { it >= 2 }.entries.sortedByDescending { it.value }
            .map { it.key }.take(5)
        return (phrases+pairs).distinct().take(8)
    }

    // Store only explicitly selected words. Limit the set and never save the surrounding text.
    @JvmStatic fun accepted(s:SettingsValues,word:String) {
        if(!allowed(s) || !s.mUsePersonalizedDicts || word.length !in 3..32 || !word.all(Char::isLetter))return
        val prefs=s.natiqPreferences
        val list=prefs.getString("n5_chosen","").orEmpty().split(' ').filter { it.isNotEmpty() }
        prefs.edit().putString("n5_chosen",(listOf(word)+list.take(95)).joinToString(" ")).apply()
    }

    fun prioritize(s:SettingsValues,rows:MutableList<SuggestedWords.SuggestedWordInfo>,prefix:String) {
        if(!allowed(s) || !s.mUsePersonalizedDicts || prefix.length<2)return
        val choices=s.natiqPreferences.getString("n5_chosen","").orEmpty()
        if(choices.isBlank())return
        val counts=choices.split(' ').groupingBy { it }.eachCount()
        val preferred=rows.filter { it.mWord.startsWith(prefix,true) && (counts[it.mWord] ?: 0)>=2 }
            .maxByOrNull { counts[it.mWord] ?: 0 } ?: return
        if(rows.remove(preferred))rows.add(0,preferred)
    }

    @JvmStatic fun suppress(s:SettingsValues,word:String) {
        if(!allowed(s) || word.length !in 1..1024)return
        val prefs=s.natiqPreferences
        val muted=prefs.getStringSet("n5_muted",emptySet()).orEmpty()
        prefs.edit().putString("n5_chosen",prefs.getString("n5_chosen","").orEmpty().split(' ')
            .filterNot { it.equals(word,true) }.joinToString(" ")).putStringSet("n5_muted",muted.take(511).toSet()+word.lowercase()).apply()
    }
}

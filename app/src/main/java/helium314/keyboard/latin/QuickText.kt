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
        if(!allowed(s) || !s.mUsePersonalizedDicts || word.length !in 1..80)return
        val prefs=s.natiqPreferences
        val muted=prefs.getStringSet("n5_muted",emptySet()).orEmpty()
        prefs.edit().putString("n5_chosen",prefs.getString("n5_chosen","").orEmpty().split(' ')
            .filterNot { it.equals(word,true) }.joinToString(" ")).putStringSet("n5_muted",muted.take(511).toSet()+word.lowercase()).apply()
    }
}

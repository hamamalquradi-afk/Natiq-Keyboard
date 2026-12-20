// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.settings.SettingsValues

/** Bounded, process-only pair counts. Only reorders candidates already supplied
 * by the dictionaries. Persistent learning stays in the native history dictionary. */
internal object NatiqPairRank {
    private val counts = LinkedHashMap<Pair<String,String>,Int>(128, 0.75f, true)

    private fun allowed(s: SettingsValues) = BuildConfig.NATIQ && s.mUsePersonalizedDicts &&
        s.mSuggestionsEnabled && !s.mIncognitoModeEnabled && !s.mInputAttributes.mNoLearning &&
        !s.mInputAttributes.mIsPasswordField

    private fun previous(context: NgramContext) = context.getNthPrevWord(1)?.toString()?.lowercase()

    @JvmStatic fun observe(s: SettingsValues, context: NgramContext, word: String) {
        if (allowed(s)) update(previous(context) ?: return, word, 1)
    }

    @Synchronized internal fun update(before: String, word: String, delta: Int) {
        if (before.length !in 1..32 || word.length !in 1..32 ||
            !before.all { it.isLetter() } || !word.all { it.isLetter() }) return
        val key = before.lowercase() to word.lowercase()
        val next = ((counts[key] ?: 0) + delta).coerceIn(0, 64)
        if (next == 0) counts.remove(key) else counts[key] = next
        if (counts.size > 2048) counts.remove(counts.keys.first())
    }

    @Synchronized internal fun scores(before: String, words: List<String>): Map<String,Int> {
        if (counts.isEmpty()) return emptyMap()
        val result = mutableMapOf<String,Int>()
        for (word in words) {
            val count = counts[before.lowercase() to word.lowercase()] ?: continue
            if (count >= 2) result[word] = count
        }
        return result
    }

    fun scores(s: SettingsValues, context: NgramContext, words: List<String>): Map<String,Int> {
        if (!allowed(s)) return emptyMap()
        return scores(previous(context) ?: return emptyMap(), words)
    }

    @Synchronized fun forget(word: String) {
        counts.keys.removeAll { it.first.equals(word, true) || it.second.equals(word, true) }
    }

    @Synchronized fun clear() = counts.clear()
}

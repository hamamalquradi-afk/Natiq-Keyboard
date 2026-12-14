// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.natiqAlternatives
import helium314.keyboard.latin.database.finiteRetention
import kotlin.test.*

class NatiqFieldTest {
    private fun context(vararg words: String) = NgramContext(*words.reversed().map { NgramContext.WordInfo(it) }.toTypedArray())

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
        assertTrue("أإآًٌٍَُِّْٰـ".all { it.toString() in natiqAlternatives("ا") })
        assertTrue(natiqAlternatives("Ctrl").isEmpty())
    }

    @Test fun multiwordContextAndLanguageBoundaries() {
        assertEquals(listOf("much"),NatiqContinuations.candidates(context("thank","you","very"),"en",""))
        assertEquals(listOf("الطريق"),NatiqContinuations.candidates(context("أنا","في"),"ar","الط"))
        assertFalse("الطريق" in NatiqContinuations.candidates(context("في"),"ar",""))
        assertTrue(NatiqContinuations.candidates(context("أنا","في"),"en","").isEmpty())
        assertTrue(NatiqContinuations.candidates(context("thank","you."),"en","").isEmpty())
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.suggestions.NATIQ_CANDIDATE_CHOICES
import helium314.keyboard.latin.suggestions.natiqCandidateLimit
import helium314.keyboard.latin.suggestions.natiqCandidateScrollX
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NatiqVoiceTextTest {
    @Test fun revisedHypothesesReplaceOneSegment() {
        val voice = NatiqVoiceText()
        assertEquals("مر", voice.partial("مر"))
        assertEquals("مرحبا", voice.partial("مرحبا"))
        assertNull(voice.partial("مرحبا"))
        assertEquals("مرحبا", voice.final("مرحبا"))
        assertFalse(voice.hasPartial)
        assertEquals(" hello", voice.partial("hello"))
        assertEquals(" hello", voice.final("hello"))
    }
    @Test fun cancelAndResetDoNotCarryProvisionalText() {
        val voice = NatiqVoiceText()
        voice.partial("first")
        assertTrue(voice.hasPartial)
        voice.clearPartial()
        assertFalse(voice.hasPartial)
        voice.final("first")
        voice.reset()
        assertEquals("second", voice.partial("second"))
    }
    @Test fun manualEditRebasesSpacingAndDiscardsTheOldPartial() {
        val voice = NatiqVoiceText()
        assertEquals("مرح", voice.partial("مرح"))
        voice.rebaseAfterManualEdit("حب")
        assertFalse(voice.hasPartial)
        assertEquals(" كيف", voice.partial("كيف"))
        voice.rebaseAfterManualEdit("ب ")
        assertEquals("كيف", voice.final("كيف"))
        voice.rebaseAfterManualEdit("(")
        assertEquals("مرحبا", voice.partial("مرحبا"))
        voice.rebaseAfterManualEdit(null)
        assertEquals("hello", voice.final("hello"))
    }

    @Test fun onlyPlainTextOrDeleteMayResumeAnExistingSession() {
        fun event(cp: Int, key: Int = cp, meta: Int = 0) =
            Event.createSoftwareKeypressEvent(cp, key, meta, 0, 0, false)
        assertTrue(isNatiqVoiceManualEdit(event('م'.code)))
        assertTrue(isNatiqVoiceManualEdit(event(0x1F600)))
        assertTrue(isNatiqVoiceManualEdit(event(' '.code)))
        assertTrue(isNatiqVoiceManualEdit(event(Event.NOT_A_CODE_POINT, KeyCode.DELETE)))
        assertFalse(isNatiqVoiceManualEdit(event(10)))
        assertFalse(isNatiqVoiceManualEdit(event(Event.NOT_A_CODE_POINT, KeyCode.VOICE_INPUT)))
        assertFalse(isNatiqVoiceManualEdit(event('a'.code, meta = 1)))
    }

    @Test fun compactCandidateOptionsAndExistingThirtyRemainAvailable() {
        assertEquals(listOf(0, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 50), NATIQ_CANDIDATE_CHOICES)
        for (limit in 3..10) {
            assertEquals(limit, natiqCandidateLimit(limit, 50))
            assertEquals(2, natiqCandidateLimit(limit, 2))
        }
        assertEquals(30, natiqCandidateLimit(30, 50))
        assertEquals(30, natiqCandidateLimit(1234, 50, lowMemory = true))
    }
    @Test fun candidateScrollUsesLogicalDirectionAndClampsForShorterLists() {
        assertEquals(0, natiqCandidateScrollX(500, 0, rtl = false))
        assertEquals(500, natiqCandidateScrollX(500, 0, rtl = true))
        assertEquals(140, natiqCandidateScrollX(500, 140, rtl = false))
        assertEquals(360, natiqCandidateScrollX(500, 140, rtl = true))
        assertEquals(80, natiqCandidateScrollX(80, 140, rtl = false))
        assertEquals(0, natiqCandidateScrollX(80, 140, rtl = true))
        assertEquals(0, natiqCandidateScrollX(-5, 10, rtl = true))
    }
    @Test fun candidateLimitsCannotFabricateOrOverflowCapacity() {
        assertEquals(4, natiqCandidateLimit(50, 4))
        assertEquals(10, natiqCandidateLimit(10, 50))
        assertEquals(20, natiqCandidateLimit(20, 50))
        assertEquals(30, natiqCandidateLimit(30, 50))
        assertEquals(30, natiqCandidateLimit(0, 50, lowMemory = true))
        assertEquals(50, natiqCandidateLimit(50, 50, lowMemory = true))
        assertEquals(50, natiqCandidateLimit(50, 100))
        assertEquals(33, natiqCandidateLimit(0, 33))
        assertEquals(0, natiqCandidateLimit(0, -2))
    }
}

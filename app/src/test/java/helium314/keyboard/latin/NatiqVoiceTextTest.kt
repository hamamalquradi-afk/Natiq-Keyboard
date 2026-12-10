// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.suggestions.natiqCandidateLimit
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

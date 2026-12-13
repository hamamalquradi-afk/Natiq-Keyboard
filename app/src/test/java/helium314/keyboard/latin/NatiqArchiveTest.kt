// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.settings.preferences.ArchiveCipher
import helium314.keyboard.keyboard.StudioStyle
import org.junit.Assert.*
import org.junit.Test

class NatiqArchiveTest {
    @Test fun authenticatedVersionedEnvelope() {
        val password = "synthetic archive".toCharArray()
        val data = "نَاطِق\nkeyboard 👋".toByteArray()
        val sealed = ArchiveCipher.seal(password,data)
        assertFalse(ArchiveCipher.seal(password,data).contentEquals(sealed))
        assertArrayEquals(data,ArchiveCipher.open(password,sealed))
        assertTrue(runCatching { ArchiveCipher.open("other password".toCharArray(),sealed) }.isFailure)
        for (index in listOf(6,7,23,35,sealed.lastIndex)) {
            val corrupt = sealed.clone()
            corrupt[index] = (corrupt[index].toInt() xor 1).toByte()
            assertTrue(runCatching { ArchiveCipher.open(password,corrupt) }.isFailure)
        }
    }
    @Test fun rejectUnsafeStyles() {
        assertTrue(runCatching { StudioStyle(art="../private").checked() }.isFailure)
        assertTrue(runCatching { StudioStyle(density=Int.MAX_VALUE).checked() }.isFailure)
        assertTrue(runCatching { StudioStyle(blur=-1).checked() }.isFailure)
    }
}

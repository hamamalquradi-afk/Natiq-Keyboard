// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.*
import org.junit.Test

/** Runs across two processes on a clean CI emulator, before other clipboard fixtures. */
class NatiqUpgradeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val marker = "NATIQ synthetic 106 → 107"
    private val samples = mapOf("n5_text_nupgrade" to marker, "n5_chosen" to "مرحبا keyboard", "mt_pair" to "aren")

    @Test fun populatedUpgrade() {
        val stage = InstrumentationRegistry.getArguments().getString("upgrade")
        require(stage == "seed" || stage == "verify")
        val dao = checkNotNull(ClipboardDao.getInstance(ctx))
        val prefs = ctx.prefs()
        if (stage == "seed") {
            assertTrue(dao.getAll().isEmpty())
            assertFalse(dao.folders().any { it.name == marker })
            val edit = prefs.edit()
            samples.forEach { (key, value) -> edit.putString(key, value) }
            assertTrue(edit.commit())
            assertNotNull(dao.ensureFolder(marker))
            dao.addClip(System.currentTimeMillis(), true, marker)
        }
        samples.forEach { (key, value) -> assertEquals(value, prefs.getString(key, null)) }
        val folder = dao.folders().single { it.name == marker }
        val clip = dao.getAll().single()
        assertTrue(clip.isPinned)
        assertEquals(marker, clip.text)
        if (stage == "verify") {
            assertTrue(dao.togglePinned(clip))
            assertTrue(dao.deleteUnpinnedEntry(clip))
            assertTrue(dao.changeFolder(folder.id, null))
            val edit = prefs.edit()
            samples.keys.forEach { edit.remove(it) }
            assertTrue(edit.commit())
        }
    }
}

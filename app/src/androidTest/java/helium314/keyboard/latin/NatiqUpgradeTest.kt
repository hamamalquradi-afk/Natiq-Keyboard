// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.*
import org.junit.Test
import android.graphics.Bitmap
import android.provider.UserDictionary.Words
import helium314.keyboard.keyboard.*
import helium314.keyboard.latin.database.*
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.defaultToolbarPref
import helium314.keyboard.settings.dialogs.NatiqThemeSearch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.ByteArrayOutputStream

/** Runs across two processes on a clean CI emulator, before other clipboard fixtures. */
class NatiqUpgradeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val marker = "NATIQ synthetic 106 → 107 → 108"
    private val samples = mapOf("n5_text_nupgrade" to marker, "n5_chosen" to "مرحبا keyboard", "mt_pair" to "aren")

    private val theme = STUDIO + "user_upgrade"
    private val style = StudioStyle(name = "Upgrade", radius = 17)
    private val term = "natiqsyntheticupgrade"

    private fun png(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.eraseColor(color)
            ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally { bitmap.recycle() }
    }

    @Test fun populatedUpgrade() {
        val stage = InstrumentationRegistry.getArguments().getString("upgrade")
        require(stage in setOf("seed","checkpoint","verify"))
        val dao = checkNotNull(ClipboardDao.getInstance(ctx))
        val prefs = ctx.prefs()
        val item = GalleryItem(ctx.assets.open("natiq-gallery.tsv").bufferedReader().use { it.readLine() })
        val photo = png(android.graphics.Color.GREEN)
        val shot = png(android.graphics.Color.BLUE)
        val toolbar = defaultToolbarPref
        val hasDictionary = ctx.packageManager.resolveContentProvider(Words.CONTENT_URI.authority!!, 0) != null
        val selection = "${Words.WORD}=?"
        val args = arrayOf(term)
        if (stage == "seed") {
            assertTrue(dao.getAll().isEmpty())
            assertFalse(dao.folders().any { it.name == marker })
            val edit = prefs.edit()
            samples.forEach { (key, value) -> edit.putString(key, value) }
            edit.putString(theme, Json.encodeToString(style))
                .putString(Settings.PREF_TOOLBAR_KEYS, toolbar)
                .putBoolean(Settings.PREF_SHOW_NUMBER_ROW, false)
                .putBoolean(NatiqVoice.FEEDBACK_HAPTIC, true)
                .putInt(NATIQ_RETENTION, 10080)
            assertTrue(edit.commit())
            NatiqThemeSearch.saveFavorites(prefs, setOf(item.id, theme))
            runBlocking {
                item.download(ctx, false) {}
                for (pack in LanguagePack.packs) {
                    check(pack.stage(ctx).mkdirs())
                    prepareMtFixture(InstrumentationRegistry.getInstrumentation(), pack, pack.stage(ctx))
                    pack.install(ctx, false) {}
                }
            }
            if (hasDictionary) {
                Words.addWord(ctx, term, 180, null, java.util.Locale.ENGLISH)
            }
            assertNotNull(dao.ensureFolder(marker))
            val now = System.currentTimeMillis()
            dao.addClip(now, true, marker)
            val row = dao.textHistorySnapshot().single()
            assertEquals(ClipboardTextEdit.SAVED, dao.editText(row, marker, dao.folders().single().id, "Title"))
            assertTrue(ctx.clipIndex().edit().putBoolean("star" + row.entry.id, true).commit())
            dao.saveProtectedMedia(now + 1, null, listOf("image/png"), photo.inputStream(), prefs) { true }
            saveScreenshot(ctx, dao, now + 2, shot.inputStream()) { true }
        }
        samples.forEach { (key, value) -> assertEquals(value, prefs.getString(key, null)) }
        val folder = dao.folders().single { it.name == marker }
        assertEquals(style, studioStyle(ctx, theme))
        assertEquals(setOf(item.id, theme), NatiqThemeSearch.loadFavorites(prefs))
        assertEquals(item.hash, File(artDir(ctx), item.hash).sha256())
        assertNotNull(readArt(ctx, item.hash))
        for (pack in LanguagePack.packs) assertTrue(pack.verified(pack.folder(ctx)))
        assertTrue(prefs.getBoolean(NatiqVoice.FEEDBACK_HAPTIC, false))
        assertFalse(prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW, true))
        assertEquals(toolbar, prefs.getString(Settings.PREF_TOOLBAR_KEYS, null))
        assertEquals(10080, prefs.getInt(NATIQ_RETENTION, -1))
        if (hasDictionary) {
            checkNotNull(ctx.contentResolver.query(Words.CONTENT_URI, arrayOf(Words.WORD), selection, args, null))
                .use { assertTrue(it.moveToFirst()) }
        }
        android.util.Log.i("NatiqUpgradeFixture", "upgrade=$stage userDictionary=$hasDictionary")
        assertEquals(3, dao.getAll().size)
        val media = dao.getAll().filter { it.filename != null }
        assertEquals(2, media.size)
        val screenshot = media.single { ctx.clipIndex().getBoolean("shot" + it.id, false) }
        for (entry in media) {
            val id = checkNotNull(parseProtectedClipboardFilename(entry.filename))
            assertArrayEquals(if (entry === screenshot) shot else photo, dao.readProtectedMedia(id) { true })
        }
        val text = dao.textHistorySnapshot().single()
        assertEquals(folder.id, text.folderId)
        val clip = text.entry
        assertTrue(ctx.clipIndex().getBoolean("star" + clip.id, false))
        assertEquals("Title", clip.title)
        assertTrue(clip.isPinned)
        assertEquals(marker, clip.text)
        if (stage == "verify") {
            assertTrue(ctx.clipIndex().edit().remove("shot" + screenshot.id).remove("star" + clip.id).commit())
            media.forEach { assertTrue(dao.deleteUnpinnedEntry(it)) }
            if (hasDictionary) ctx.contentResolver.delete(Words.CONTENT_URI, selection, args)
            runBlocking { LanguagePack.packs.forEach { it.erase(ctx) } }
            NatiqThemeSearch.saveFavorites(prefs, emptySet())
            assertTrue(File(artDir(ctx), item.hash).delete())
            assertTrue(dao.togglePinned(clip))
            assertTrue(dao.deleteUnpinnedEntry(clip))
            assertTrue(dao.changeFolder(folder.id, null))
            val edit = prefs.edit()
            (samples.keys + listOf(theme, Settings.PREF_TOOLBAR_KEYS, Settings.PREF_SHOW_NUMBER_ROW,
                NatiqVoice.FEEDBACK_HAPTIC, NATIQ_RETENTION)).forEach { edit.remove(it) }
            assertTrue(edit.commit())
        }
    }
}

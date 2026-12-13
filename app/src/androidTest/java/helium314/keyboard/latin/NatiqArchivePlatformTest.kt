// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.keyboard.*
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class NatiqArchivePlatformTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun catalogHasAllApprovedCollectionsAndDistinctDigests() {
        val items = ctx.assets.open("natiq-gallery.tsv").bufferedReader().useLines { lines ->
            lines.map { GalleryItem(it) }.toList()
        }
        assertEquals(488, items.distinctBy { it.hash }.size)
        assertEquals(30, items.distinctBy { it.fields[1] }.size)
        assertEquals(150, items.count { it.motion != 0 })
        assertEquals(338, items.count { it.motion == 0 })
        items.forEach { assertEquals(it.hash, it.style(true).checked().art) }
    }

    @Test fun savedThemeKeepsPixelsAcrossExportAndRejectsCorruption() {
        val pixel = android.graphics.Bitmap.createBitmap(80,40,android.graphics.Bitmap.Config.ARGB_8888)
        pixel.eraseColor(android.graphics.Color.MAGENTA)
        val out = java.io.ByteArrayOutputStream()
        assertTrue(pixel.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))
        val hash = saveArt(ctx,out.toByteArray())
        val style = StudioStyle("Fixture",art=hash)
        val file = java.io.File(artDir(ctx),hash)
        try {
            val payload = java.io.ByteArrayOutputStream().apply { exportTheme(ctx,style,this) }.toByteArray()
            assertTrue(file.delete())
            val damaged = payload.clone()
            damaged[damaged.lastIndex] = 0
            damaged[damaged.lastIndex-1] = (damaged[damaged.lastIndex-1].toInt() xor 1).toByte()
            assertTrue(runCatching { importTheme(ctx,damaged.inputStream()) }.isFailure)
            assertFalse(file.exists())
            val restored = importTheme(ctx,payload.inputStream())
            assertEquals(style,restored)
            val background = StudioDrawable(ctx,restored,readArt(ctx,hash))
            background.setBounds(0,0,80,40)
            val rendered = android.graphics.Bitmap.createBitmap(80,40,android.graphics.Bitmap.Config.ARGB_8888)
            background.draw(android.graphics.Canvas(rendered))
            assertEquals(android.graphics.Color.MAGENTA,rendered.getPixel(40,20))
        } finally { file.delete() }
    }

    @Test fun authenticatedArchiveRestoresPersonalPaletteAndFavoriteWithoutClipboardAccess() {
        val key = STUDIO+"user_fixture"
        val fav = "natiq_favorite_color_themes"
        val prefs = ctx.prefs()
        val original = prefs.getStringSet(fav,null)
        val palette = StudioStyle("اختبار", effect=3, x=24)
        val secret = "synthetic-passphrase".toCharArray()
        assertFalse(prefs.contains(key))
        try {
            prefs.edit().putString(key, Json.encodeToString(palette)).putStringSet(fav,setOf(key)).commit()
            val data = ArchiveCipher.seal(secret,snapshot(ctx,false,false))
            prefs.edit().remove(key).remove(fav).commit()
            assertTrue(runCatching { merge(ctx, ArchiveCipher.open(secret,data.copyOf(data.size-1)),false,false) }.isFailure)
            assertFalse(prefs.contains(key))
            merge(ctx,ArchiveCipher.open(secret,data),false,false)
            assertEquals(palette,studioStyle(ctx,key))
            assertEquals(setOf(key),prefs.getStringSet(fav,null))
        } finally { prefs.edit().remove(key).putStringSet(fav,original).commit() }
    }
}

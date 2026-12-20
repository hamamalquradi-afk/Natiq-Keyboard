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

    @Test fun resumeValidatedPartialAndAtomicallyReplace() {
        val body="NATIQ test page".toByteArray()
        val hash=body.artHash()
        val asset=ContentFile(ContentKind.PAGE,"themes/pages/$hash.tsv",body.size.toLong(),hash)
        val dest=java.io.File(ctx.cacheDir,"test-$hash")
        val part=ContentTransfer.partial(ctx,hash)
        val tag="\"fixture\""
        val progress=mutableListOf<Long>()
        try {
            dest.writeText("last working edition")
            part.writeBytes(body.copyOf(4))
            java.io.File(part.parentFile,"$hash.etag").writeText(tag)
            val fixture=object:java.net.HttpURLConnection(asset.url()) {
                override fun connect() {}
                override fun disconnect() {}
                override fun usingProxy()=false
                override fun getResponseCode():Int {
                    assertEquals("bytes=4-",getRequestProperty("Range"))
                    assertEquals(tag,getRequestProperty("If-Range"))
                    return 206
                }
                override fun getHeaderField(name:String?):String?=when(name) {
                    "ETag" -> tag
                    "Content-Range" -> "bytes 4-${body.lastIndex}/${body.size}"
                    else -> null
                }
                override fun getInputStream():java.io.InputStream {
                    assertEquals("last working edition",dest.readText())
                    return body.copyOfRange(4,body.size).inputStream()
                }
            }
            kotlinx.coroutines.runBlocking {
                ContentTransfer.fetch(ctx,asset,dest,progress={ progress.add(it) },connect={fixture})
                ContentTransfer.fetch(ctx,asset,dest,connect={error("cache miss")})
            }
            assertEquals(4L,progress.first().toLong())
            assertEquals(asset.bytes,progress.last().toLong())
            assertArrayEquals(body,dest.readBytes())
            assertFalse(part.exists())
        } finally {
            dest.delete()
            ContentTransfer.discard(ctx,hash)
        }
    }

    @Test fun verifiedPagesAndFrames() {
        val legacy=ctx.assets.open("natiq-gallery.tsv").bufferedReader().use { it.readLines() }
        val rows=kotlinx.coroutines.runBlocking { PlateCatalog.load(ctx,legacy,bundledOnly=true) }
        assertEquals(legacy,rows.take(488))
        val plates=rows.drop(488).map(::GalleryItem)
        assertEquals(500,plates.size)
        assertEquals(50,plates.count { it.motion!=0 })
        assertEquals(500,plates.distinctBy { it.fields[15] }.size)
        assertEquals(12,plates.distinctBy { it.fields[1] }.size)
        assertTrue(runCatching { PlateCatalog.validate(listOf(rows.last()),rows) }.isFailure)
        val h=rows.last().split('|')[7]
        val untrusted="NATIQ-PLATES-2|2|$h|4206|25|$h\nAA==\nAA==".toByteArray()
        assertTrue(runCatching { PlateCatalog.signedPage(untrusted,2,h) }.isFailure)
        kotlinx.coroutines.runBlocking {
            for(item in plates) {
                item.style(false).checked()
                item.style(true).checked()
                val bmp=checkNotNull(item.thumbnail(ctx,false,false))
                assertEquals(192,bmp.width)
                assertEquals(96,bmp.height)
                bmp.recycle()
            }
        }
    }

    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun vectorPlatesRenderDistinctAndSurviveExchange() {
        val digests = mutableSetOf<String>()
        assertEquals(10, StudioCollection.names.distinct().size)
        for (i in StudioCollection.names.indices) {
            val style = StudioCollection.style(i,false).checked()
            assertNotEquals(style.name, StudioCollection.style(i,true).checked().name)
            val output = java.io.ByteArrayOutputStream()
            exportTheme(ctx,style,output)
            assertEquals(style,importTheme(ctx,output.toByteArray().inputStream()))
            val bitmap=android.graphics.Bitmap.createBitmap(320,160,android.graphics.Bitmap.Config.ARGB_8888)
            val plate = StudioDrawable(ctx,style.copy(bg=android.graphics.Color.BLACK,
                tools=android.graphics.Color.WHITE,effect=0),null)
            plate.setBounds(0,0,320,160)
            plate.draw(android.graphics.Canvas(bitmap))
            val bytes=java.nio.ByteBuffer.allocate(bitmap.byteCount)
            bitmap.copyPixelsToBuffer(bytes)
            assertTrue(digests.add(bytes.array().artHash()))
            bitmap.recycle()
        }
        val legacy = Json.decodeFromString<StudioStyle>("{}").checked()
        assertEquals(-1,legacy.radius)
        assertTrue(runCatching { legacy.copy(motif=11).checked() }.isFailure)
        assertTrue(runCatching { legacy.copy(outline=4).checked() }.isFailure)
    }

    @Test fun productResourcesMatchApprovedIdentity() {
        fun name(language:String):String {
            val config=android.content.res.Configuration(ctx.resources.configuration)
            config.setLocale(java.util.Locale(language))
            return ctx.createConfigurationContext(config).getString(R.string.nx_bio_0)
        }
        assertEquals("همام القراضي",name("ar"))
        assertEquals("Hammam Al-Qaradhi",name("en"))
        assertEquals("com.natiq.keyboard",ctx.packageName)
    }

    @Test fun catalogHasAllApprovedCollectionsAndDistinctDigests() {
        val items = ctx.assets.open("natiq-gallery.tsv").bufferedReader().useLines { lines ->
            lines.map { GalleryItem(it) }.toList()
        }
        val index=items.map { it.fields.joinToString("|") }
        fun encoded(rows:List<String>)=rows.joinToString("\n").toByteArray()
        assertEquals(index,NatiqIndex.validate(index,encoded(index)))
        assertTrue(runCatching { NatiqIndex.validate(index,encoded(index.reversed())) }.isFailure)
        assertTrue(runCatching { NatiqIndex.validate(index,encoded(index+index.first())) }.isFailure)
        // Simulate a dated append using an existing, real asset outside the smaller test prefix.
        val prefix=index.dropLast(1)
        val next=index.last()+"|2026-12-13|GPL-3.0-only"
        assertEquals(next,NatiqIndex.validate(prefix,encoded(prefix+next)).last())
        assertTrue(runCatching { NatiqIndex.validate(prefix,encoded(prefix+("../"+next))) }.isFailure)
        assertTrue(runCatching { NatiqIndex.validate(prefix,encoded(prefix+next.replace("GPL-3.0-only","unknown"))) }.isFailure)
        assertEquals(488, items.distinctBy { it.hash }.size)
        assertEquals(30, items.distinctBy { it.fields[1] }.size)
        assertEquals(150, items.count { it.motion != 0 })
        assertEquals(338, items.count { it.motion == 0 })
        items.forEach { assertEquals(it.hash, it.style(true).checked().art) }
        val start = android.os.SystemClock.elapsedRealtime()
        assertEquals(12, KeyboardTheme.natiqBundledPaletteIds.distinct().size)
        var maxBytes = 0
        for (item in items) {
            val frame = ctx.assets.open("natiq-frames/${item.hash}.webp").use {
                checkNotNull(android.graphics.BitmapFactory.decodeStream(it))
            }
            assertEquals(160, frame.width)
            assertEquals(80, frame.height)
            maxBytes = maxOf(maxBytes,frame.allocationByteCount)
            frame.recycle()
        }
        android.util.Log.i("NATIQ-DICT-QA", "frames=${items.size} maxBytes=$maxBytes decodeMs=${android.os.SystemClock.elapsedRealtime()-start}")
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
            val key = STUDIO+"user_archive_photo"
            val prefs = ctx.prefs()
            assertFalse(prefs.contains(key))
            try {
                assertTrue(prefs.edit().putString(key,Json.encodeToString(restored)).commit())
                val snapshotBytes = snapshot(ctx,false,false)
                file.writeBytes(byteArrayOf(0))
                assertTrue(runCatching { snapshot(ctx,false,false) }.isFailure)
                assertTrue(file.delete())
                assertTrue(prefs.edit().remove(key).commit())
                merge(ctx,snapshotBytes,false,false)
                assertEquals(style,studioStyle(ctx,key))
                assertArrayEquals(out.toByteArray(),file.readBytes())
            } finally { prefs.edit().remove(key).commit() }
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
            prefs.edit().putString("n5_text_reply","Line\nسطر").commit()
            val data = ArchiveCipher.seal(secret,snapshot(ctx,false,false))
            prefs.edit().remove("n5_text_reply").commit()
            assertTrue(runCatching { ArchiveCipher.open("wrong-password".toCharArray(),data) }.isFailure)
            assertFalse(prefs.contains("n5_text_reply"))
            prefs.edit().remove(key).remove(fav).commit()
            assertTrue(runCatching { merge(ctx, ArchiveCipher.open(secret,data.copyOf(data.size-1)),false,false) }.isFailure)
            assertFalse(prefs.contains(key))
            merge(ctx,ArchiveCipher.open(secret,data),false,false)
            assertEquals("Line\nسطر",prefs.getString("n5_text_reply",null))
            assertEquals(palette,studioStyle(ctx,key))
            assertEquals(setOf(key),prefs.getStringSet(fav,null))
        } finally { prefs.edit().remove("n5_text_reply").remove(key).putStringSet(fav,original).commit() }
    }
}

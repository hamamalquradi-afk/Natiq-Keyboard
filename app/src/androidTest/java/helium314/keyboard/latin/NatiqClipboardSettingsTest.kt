// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.common.AllColors
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.NatiqThemeSearch
import helium314.keyboard.settings.dialogs.NatiqThemeSearch.Category
import helium314.keyboard.settings.preferences.replaceBackgroundImage
import helium314.keyboard.settings.preferences.installStagedBackground
import helium314.keyboard.settings.preferences.stageBackgroundImage
import helium314.keyboard.settings.preferences.renderSavedBackgroundPreview
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.EnumMap
import java.util.UUID

/** Exercises the production settings UI with disposable bilingual fixtures. */
class NatiqClipboardSettingsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation

    @Test fun twelveBundledNatiqPalettesAreDistinctReadableAndAvailableOffline() {
        val ids = KeyboardTheme.natiqBundledPaletteIds
        assertEquals(12, ids.size)
        assertEquals(12, ids.toSet().size)
        assertTrue(ids.first() == KeyboardTheme.THEME_NATIQ)
        val arabic = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply {
            setLocale(java.util.Locale.forLanguageTag("ar"))
        })
        val english = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply {
            setLocale(java.util.Locale.ENGLISH)
        })
        val colors = listOf(ColorType.MAIN_BACKGROUND, ColorType.KEY_BACKGROUND,
            ColorType.FUNCTIONAL_KEY_BACKGROUND, ColorType.KEY_TEXT, ColorType.KEY_HINT_TEXT)
        val combinations = hashSetOf<List<Int>>()
        val day = KeyboardTheme.getAvailableDefaultColors(app.prefs(), false)
        val night = KeyboardTheme.getAvailableDefaultColors(app.prefs(), true)
        assertTrue(day.containsAll(ids) && night.containsAll(ids))
        val grouped = mapOf(Category.NATURE to 3, Category.HERITAGE to 5, Category.MINIMAL to 4)
        assertEquals(12, grouped.entries.sumOf { (category, size) ->
            val matches = ids.count { NatiqThemeSearch.inCategory(category, it, isCustom = false) }
            assertEquals(size, matches)
            matches
        })
        assertTrue(ids.all { id -> grouped.keys.count { NatiqThemeSearch.inCategory(it, id, false) } == 1 })
        assertTrue(NatiqThemeSearch.inCategory(Category.ALL, KeyboardTheme.THEME_DARK, false))
        assertFalse(NatiqThemeSearch.inCategory(Category.NATURE, KeyboardTheme.THEME_DARK, false))
        assertTrue(NatiqThemeSearch.inCategory(Category.CUSTOM, "saved user palette", true))
        assertFalse(NatiqThemeSearch.inCategory(Category.CUSTOM, "natiq_aden_coast", false))
        assertTrue(NatiqThemeSearch.matches("ساحل", "ساحل عدن", "natiq_aden_coast") &&
            NatiqThemeSearch.inCategory(Category.NATURE, "natiq_aden_coast", false))
        for (id in ids) {
            val englishName = id.getStringResourceOrName("theme_name_", english)
            val arabicName = id.getStringResourceOrName("theme_name_", arabic)
            assertTrue("Localized name for $id", englishName != id && arabicName != id)
            assertTrue("Arabic label for $id", arabicName.any { it in '\u0600'..'\u06ff' })
            val daytime = KeyboardTheme.getPalettePreview(english, id, false)
            val nighttime = KeyboardTheme.getPalettePreview(arabic, id, true)
            assertTrue("Duplicate role colors for $id", combinations.add(colors.map(daytime::get)))
            assertEquals(colors.map(daytime::get), colors.map(nighttime::get))
            for (background in listOf(ColorType.KEY_BACKGROUND, ColorType.FUNCTIONAL_KEY_BACKGROUND)) {
                assertTrue("$id key label contrast",
                    ColorUtils.calculateContrast(daytime.get(ColorType.KEY_TEXT), daytime.get(background)) >= 4.5)
                assertTrue("$id key hint contrast",
                    ColorUtils.calculateContrast(daytime.get(ColorType.KEY_HINT_TEXT), daytime.get(background)) >= 4.5)
            }
        }
    }

    @Test fun backgroundOpacityBlendsWithPaletteAndKeepsTheOriginalImage() {
        val prefs = app.prefs()
        val key = Settings.PREF_NATIQ_BACKGROUND_OPACITY
        val old = if (prefs.contains(key)) prefs.getInt(key, 100) else null
        val original = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val rendered = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.RED)
        val palette = EnumMap<ColorType, Int>(ColorType::class.java)
        palette[ColorType.MAIN_BACKGROUND] = Color.BLUE
        fun render(value: Int?): Int {
            val edit = prefs.edit()
            if (value == null) edit.remove(key) else edit.putInt(key, value)
            assertTrue(edit.commit())
            if (value != null) assertEquals(value, app.prefs().getInt(key, -1))
            instrumentation.runOnMainSync {
                rendered.eraseColor(Color.TRANSPARENT)
                val view = View(app)
                view.layout(0, 0, 8, 8)
                val colors = AllColors(palette, KeyboardTheme.STYLE_MATERIAL, false,
                    BitmapDrawable(app.resources, original))
                colors.setBackground(view, ColorType.MAIN_BACKGROUND)
                view.draw(Canvas(rendered))
            }
            return rendered.getPixel(4, 4)
        }
        try {
            assertEquals(Color.RED, render(null))
            assertEquals(Color.BLUE, render(0))
            val half = render(50)
            assertEquals(255, Color.alpha(half))
            assertTrue(Color.red(half) in 126..129)
            assertEquals(0, Color.green(half))
            assertTrue(Color.blue(half) in 126..129)
            assertEquals(Color.RED, render(100))
            assertEquals(Color.BLUE, render(-1))
            assertEquals(Color.RED, render(101))
            assertEquals(Color.RED, original.getPixel(4, 4))
        } finally {
            val edit = prefs.edit()
            if (old == null) edit.remove(key) else edit.putInt(key, old)
            edit.apply()
            rendered.recycle()
            original.recycle()
        }
    }

    @Test fun settingsShowsCurrentBackgroundPreviewWithoutChangingTheSavedPhoto() {
        val prefs = app.prefs()
        val dayNight = Settings.PREF_THEME_DAY_NIGHT
        val fit = Settings.PREF_NATIQ_BACKGROUND_FIT
        val oldDayNight = if (prefs.contains(dayNight)) prefs.getBoolean(dayNight, false) else null
        val opacity = Settings.PREF_NATIQ_BACKGROUND_OPACITY
        val brightness = Settings.PREF_NATIQ_BACKGROUND_BRIGHTNESS
        val oldFit = prefs.getString(fit, null)
        val oldOpacity = if (prefs.contains(opacity)) prefs.getInt(opacity, 100) else null
        val oldBrightness = if (prefs.contains(brightness)) prefs.getInt(brightness, 100) else null
        val file = Settings.getCustomBackgroundFile(app, false, false)
        assertFalse("The disposable fixture must not have an existing background to overwrite", file.exists())
        val photo = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().use {
            photo.eraseColor(Color.GREEN)
            assertTrue(photo.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        photo.recycle()
        val settings = launchSettings()
        try {
            assertTrue(replaceBackgroundImage(file) { png.inputStream() })
            assertTrue(prefs.edit().putBoolean(dayNight, false)
                .putString(fit, Settings.NATIQ_BACKGROUND_FIT_CONTAIN).remove(opacity).remove(brightness).commit())
            val preview = checkNotNull(renderSavedBackgroundPreview(app, file, false, Color.MAGENTA))
            val widePreview = checkNotNull(renderSavedBackgroundPreview(app, file, true, Color.MAGENTA))
            try {
                assertEquals(Color.MAGENTA, preview.getPixel(0, 0))
                assertEquals(Color.GREEN, preview.getPixel(preview.width / 2, preview.height / 2))
                assertEquals(Color.MAGENTA, widePreview.getPixel(0, 0))
                assertEquals(Color.GREEN, widePreview.getPixel(widePreview.width / 2, widePreview.height / 2))
                assertTrue(widePreview.height < preview.height)
            } finally {
                preview.recycle()
                widePreview.recycle()
            }
            openAppearance()
            val title = app.getString(R.string.customize_background_image)
            val row = scrollToPreference(title)
            val action = checkNotNull(clickableAncestor(row))
            if (!action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(action)
            val description = app.getString(R.string.natiq_theme_background_preview)
            awaitNode("visible saved keyboard background thumbnail") { it.contentDescription?.toString() == description }
            assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            awaitSettled("closed thumbnail while keeping Appearance visible") { visible ->
                visible.none { it.contentDescription?.toString() == description } &&
                    visible.any { label(it, app.getString(R.string.settings_screen_appearance)) }
            }
            assertArrayEquals(png, file.readBytes())
            assertEquals(Settings.NATIQ_BACKGROUND_FIT_CONTAIN, prefs.getString(fit, null))
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            val edit = prefs.edit()
            if (oldDayNight == null) edit.remove(dayNight) else edit.putBoolean(dayNight, oldDayNight)
            if (oldFit == null) edit.remove(fit) else edit.putString(fit, oldFit)
            if (oldOpacity == null) edit.remove(opacity) else edit.putInt(opacity, oldOpacity)
            if (oldBrightness == null) edit.remove(brightness) else edit.putInt(brightness, oldBrightness)
            edit.apply()
            file.delete()
            Settings.clearCachedBackgroundImages()
        }
    }

    @Test fun backgroundSizingFitsAndCropsWithoutStretchingEitherOrientation() {
        val prefs = app.prefs()
        val fitKey = Settings.PREF_NATIQ_BACKGROUND_FIT
        val opacityKey = Settings.PREF_NATIQ_BACKGROUND_OPACITY
        val brightnessKey = Settings.PREF_NATIQ_BACKGROUND_BRIGHTNESS
        val xKey = Settings.PREF_NATIQ_BACKGROUND_CROP_X
        val yKey = Settings.PREF_NATIQ_BACKGROUND_CROP_Y
        val oldX = if (prefs.contains(xKey)) prefs.getInt(xKey, 50) else null
        val oldY = if (prefs.contains(yKey)) prefs.getInt(yKey, 50) else null
        val oldFit = prefs.getString(fitKey, null)
        val oldOpacity = if (prefs.contains(opacityKey)) prefs.getInt(opacityKey, 100) else null
        val oldBrightness = if (prefs.contains(brightnessKey)) prefs.getInt(brightnessKey, 100) else null
        val palette = EnumMap<ColorType, Int>(ColorType::class.java).apply {
            put(ColorType.MAIN_BACKGROUND, Color.MAGENTA)
        }
        fun verify(photoIsWide: Boolean) {
            val side = 30
            val thin = 10
            val photo = Bitmap.createBitmap(if (photoIsWide) side else thin,
                if (photoIsWide) thin else side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(photo)
            photo.eraseColor(Color.RED)
            canvas.save()
            if (photoIsWide) canvas.clipRect(10, 0, 20, 10) else canvas.clipRect(0, 10, 10, 20)
            canvas.drawColor(Color.GREEN)
            canvas.restore()
            canvas.save()
            if (photoIsWide) canvas.clipRect(20, 0, 30, 10) else canvas.clipRect(0, 20, 10, 30)
            canvas.drawColor(Color.BLUE)
            canvas.restore()
            val width = if (photoIsWide) 10 else 14
            val height = if (photoIsWide) 14 else 10
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            fun render(mode: String?): Triple<Int, Int, Int> {
                val edit = prefs.edit()
                if (mode == null) edit.remove(fitKey) else edit.putString(fitKey, mode)
                assertTrue(edit.commit())
                assertEquals(mode, app.prefs().getString(fitKey, null))
                instrumentation.runOnMainSync {
                    image.eraseColor(Color.TRANSPARENT)
                    val view = View(app)
                    view.layout(0, 0, width, height)
                    AllColors(palette, KeyboardTheme.STYLE_MATERIAL, false, BitmapDrawable(app.resources, photo))
                        .setBackground(view, ColorType.MAIN_BACKGROUND)
                    view.draw(Canvas(image))
                }
                return Triple(image.getPixel(0, 0), image.getPixel(width / 2, height / 2),
                    if (photoIsWide) image.getPixel(0, height / 2) else image.getPixel(width / 2, 0))
            }
            try {
                assertEquals(Triple(Color.RED, Color.GREEN, Color.RED), render(null))
                assertEquals(Triple(Color.RED, Color.GREEN, Color.RED), render("unknown"))
                assertEquals(Triple(Color.MAGENTA, Color.GREEN, Color.RED), render(Settings.NATIQ_BACKGROUND_FIT_CONTAIN))
                assertEquals(Triple(Color.GREEN, Color.GREEN, Color.GREEN), render(Settings.NATIQ_BACKGROUND_FIT_CROP))
                val travel = if (photoIsWide) xKey else yKey
                assertTrue(prefs.edit().putInt(travel, -1).commit())
                assertEquals(Triple(Color.RED, Color.RED, Color.RED), render(Settings.NATIQ_BACKGROUND_FIT_CROP))
                assertTrue(prefs.edit().putInt(travel, 101).commit())
                assertEquals(Triple(Color.BLUE, Color.BLUE, Color.BLUE), render(Settings.NATIQ_BACKGROUND_FIT_CROP))
                assertEquals(Triple(Color.MAGENTA, Color.GREEN, Color.RED), render(Settings.NATIQ_BACKGROUND_FIT_CONTAIN))
                assertEquals(Color.RED, photo.getPixel(0, 0))
            } finally {
                prefs.edit().remove(xKey).remove(yKey).apply()
                image.recycle()
                photo.recycle()
            }
        }
        try {
            assertTrue(prefs.edit().remove(opacityKey).remove(brightnessKey).remove(xKey).remove(yKey).commit())
            verify(photoIsWide = true)
            verify(photoIsWide = false)
        } finally {
            val edit = prefs.edit()
            if (oldFit == null) edit.remove(fitKey) else edit.putString(fitKey, oldFit)
            if (oldOpacity == null) edit.remove(opacityKey) else edit.putInt(opacityKey, oldOpacity)
            if (oldBrightness == null) edit.remove(brightnessKey) else edit.putInt(brightnessKey, oldBrightness)
            if (oldX == null) edit.remove(xKey) else edit.putInt(xKey, oldX)
            if (oldY == null) edit.remove(yKey) else edit.putInt(yKey, oldY)
            edit.apply()
        }
    }

    @Test fun backgroundBrightnessCombinesWithOpacityWithoutEditingTheImage() {
        val prefs = app.prefs()
        val brightnessKey = Settings.PREF_NATIQ_BACKGROUND_BRIGHTNESS
        val opacityKey = Settings.PREF_NATIQ_BACKGROUND_OPACITY
        val oldBrightness = if (prefs.contains(brightnessKey)) prefs.getInt(brightnessKey, 100) else null
        val oldOpacity = if (prefs.contains(opacityKey)) prefs.getInt(opacityKey, 100) else null
        val original = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val rendered = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val neutral = Color.rgb(100, 80, 60)
        original.eraseColor(neutral)
        val palette = EnumMap<ColorType, Int>(ColorType::class.java)
        palette[ColorType.MAIN_BACKGROUND] = Color.BLUE

        fun save(brightness: Int?, opacity: Int?) {
            val edit = prefs.edit()
            if (brightness == null) edit.remove(brightnessKey) else edit.putInt(brightnessKey, brightness)
            if (opacity == null) edit.remove(opacityKey) else edit.putInt(opacityKey, opacity)
            assertTrue(edit.commit())
        }

        fun render(brightness: Int?, opacity: Int): Int {
            save(brightness, opacity)
            if (brightness != null) assertEquals(brightness, app.prefs().getInt(brightnessKey, -1))
            instrumentation.runOnMainSync {
                rendered.eraseColor(Color.TRANSPARENT)
                val view = View(app)
                view.layout(0, 0, 8, 8)
                val colors = AllColors(palette, KeyboardTheme.STYLE_MATERIAL, false,
                    BitmapDrawable(app.resources, original))
                colors.setBackground(view, ColorType.MAIN_BACKGROUND)
                view.draw(Canvas(rendered))
            }
            return rendered.getPixel(4, 4)
        }
        try {
            assertEquals(neutral, render(null, 100))
            val darker = render(50, 100)
            assertTrue(Color.red(darker) in 49..51)
            assertTrue(Color.green(darker) in 39..41)
            assertTrue(Color.blue(darker) in 29..31)
            val lighter = render(150, 100)
            assertTrue(Color.red(lighter) in 149..151)
            assertTrue(Color.green(lighter) in 119..121)
            assertTrue(Color.blue(lighter) in 89..91)
            assertEquals(darker, render(1, 100))
            assertEquals(lighter, render(999, 100))
            val layered = render(150, 50)
            assertEquals(255, Color.alpha(layered))
            assertTrue(Color.red(layered) in 73..77)
            assertTrue(Color.green(layered) in 58..62)
            assertTrue(Color.blue(layered) in 170..175)
            assertEquals(Color.BLUE, render(150, 0))
            assertEquals(neutral, original.getPixel(4, 4))
        } finally {
            save(oldBrightness, oldOpacity)
            rendered.recycle()
            original.recycle()
        }
    }

    @Test fun backgroundImportKeepsExistingImageUnlessReplacementIsValid() {
        val dir = File(app.cacheDir, "natiq-bg-test-" + UUID.randomUUID())
        assertTrue(dir.mkdir())
        val target = File(dir, "custom_background_image")
        fun png(width: Int, color: Int): ByteArray {
            val pixels = Bitmap.createBitmap(width, 2, Bitmap.Config.ARGB_8888)
            try {
                pixels.eraseColor(color)
                return ByteArrayOutputStream().use {
                    assertTrue(pixels.compress(Bitmap.CompressFormat.PNG, 100, it))
                    it.toByteArray()
                }
            } finally {
                pixels.recycle()
            }
        }
        try {
            val first = png(6, 0xff445566.toInt())
            val second = png(8, 0xff776655.toInt())
            assertTrue(replaceBackgroundImage(target) { first.inputStream() })
            assertArrayEquals(first, target.readBytes())

            fun assertRejected(open: () -> InputStream?) {
                assertFalse(replaceBackgroundImage(target, open))
                assertArrayEquals(first, target.readBytes())
                assertEquals(listOf(target.name), dir.list()?.toList())
            }
            assertRejected { null }
            assertRejected { throw SecurityException("fixture URI access revoked") }
            assertRejected { "invalid picture".byteInputStream() }
            assertRejected { second.copyOf(45).inputStream() }
            assertRejected { png(8193, 0xff776655.toInt()).inputStream() }
            assertRejected {
                object : InputStream() {
                    private var remaining = 16 * 1024 * 1024 + 1
                    override fun read(): Int = if (remaining-- > 0) 0 else -1
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (remaining == 0) return -1
                        val count = minOf(remaining, len)
                        b.fill(0, off, off + count)
                        remaining -= count
                        return count
                    }
                }
            }

            val cancelled = checkNotNull(stageBackgroundImage(target) { second.inputStream() })
            assertArrayEquals(first, target.readBytes())
            val thumbnail = checkNotNull(renderSavedBackgroundPreview(app, cancelled, false, Color.BLACK))
            thumbnail.recycle()
            assertTrue(cancelled.delete())
            assertArrayEquals(first, target.readBytes())
            assertEquals(listOf(target.name), dir.list()?.toList())

            val confirmed = checkNotNull(stageBackgroundImage(target) { second.inputStream() })
            assertArrayEquals(first, target.readBytes())
            assertTrue(installStagedBackground(confirmed, target))
            assertFalse(confirmed.exists())
            assertArrayEquals(second, target.readBytes())
            assertEquals(listOf(target.name), dir.list()?.toList())
            val decoded = checkNotNull(BitmapFactory.decodeFile(target.absolutePath))
            try {
                assertEquals(8, decoded.width)
                assertEquals(0xff776655.toInt(), decoded.getPixel(0, 0))
            } finally {
                decoded.recycle()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun settingsSearchShowsOnlyMatchingArabicAndEnglishClipboardRows() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val arabic = "مشروع الحَافِـظَة اختبار"
        val english = "Clipboard verification orchard"
        val now = System.currentTimeMillis()
        dao.addClip(now, false, arabic)
        dao.addClip(now + 1, false, english)
        val seeded = dao.getAll().filter { it.text == arabic || it.text == english }
        assertTrue(seeded.size == 2)
        val settings = launchSettings()
        try {
            openClipboardSettings()
            fun setQuery(query: String) {
                val field = awaitNode("clipboard search edit field", ::isClipboardSearch)
                enterText(field, query)
                awaitNode("search field reflects entered query") {
                    isClipboardSearch(it) && it.text?.toString() == query
                }
            }
            awaitSettled("both synthetic rows before searching") { visible ->
                visible.any { label(it, arabic) } && visible.any { label(it, english) }
            }
            setQuery("الحافظة")
            awaitSettled("Arabic match only after filtering") { visible ->
                visible.any { label(it, arabic) } && visible.none { label(it, english) }
            }
            setQuery("OrChArD")
            awaitSettled("English match only after filtering") { visible ->
                visible.any { label(it, english) } && visible.none { label(it, arabic) }
            }
            setQuery("unmatched-clipboard-fixture")
            val noResults = app.getString(R.string.natiq_clipboard_no_results)
            awaitSettled("confirmed empty result without stale rows") { visible ->
                visible.any { label(it, noResults) } && visible.none { label(it, arabic) || label(it, english) }
            }
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            seeded.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    @Test fun settingsCreatesAndKeepsClipboardFolderAssignmentAcrossActivityRestart() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val selected = "نص اصطناعي مختار Folder fixture selected"
        val unrelated = "نص اصطناعي آخر Folder fixture unrelated"
        val now = System.currentTimeMillis()
        val folder = "اختبار Folder " + now.toString().takeLast(6)
        dao.addClip(now, false, selected)
        dao.addClip(now + 1, false, unrelated)
        val seeded = dao.getAll().filter { it.text == selected || it.text == unrelated }
        assertEquals(2, seeded.size)
        var settings = launchSettings()
        try {
            openClipboardSettings()
            val allFolders = app.getString(R.string.natiq_clipboard_all_folders)
            val noFolder = app.getString(R.string.natiq_clipboard_no_folder)
            val folderName = app.getString(R.string.natiq_clipboard_folder_name)
            val save = app.getString(R.string.natiq_clipboard_save)
            val emptyResult = app.getString(R.string.natiq_clipboard_no_results)
            tapLabel("create folder button", app.getString(R.string.natiq_clipboard_new_folder))
            val field = awaitNode("folder name edit field") {
                canSetText(it) && (it.hintText?.toString() == folderName || it.contentDescription?.toString() == folderName)
            }
            enterText(field, folder)
            awaitNode("folder name matches typed text") { canSetText(it) && it.text?.toString() == folder }
            tapLabel("save new folder", save)
            awaitSettled("new folder is selected and empty") { visible ->
                visible.any { label(it, folder) } && visible.any { label(it, emptyResult) }
            }

            tapLabel("open current folder filter", folder)
            tapLabel("show all saved texts", allFolders)
            awaitSettled("both recorded rows with the all-folders filter active") { visible ->
                visible.any { label(it, allFolders) } &&
                    visible.any { label(it, selected) } && visible.any { label(it, unrelated) }
            }
            tapLabel("edit the selected saved text", selected)
            awaitNode("edit dialog shows the exact selected text") {
                canSetText(it) && it.text?.toString() == selected
            }
            tapLabel("show destination folders", noFolder)
            tapLabel("assign the new folder", folder)
            tapLabel("save selected text assignment", save)

            val storedFolder = dao.folders().single { it.name == folder }
            awaitSettled("only the selected row was assigned to the new folder") {
                val stored = dao.textHistorySnapshot()
                stored.any { it.text == selected && it.folderId == storedFolder.id } &&
                    stored.any { it.text == unrelated && it.folderId == null }
            }
            tapLabel("choose folder filter", allFolders)
            tapLabel("show only the new folder", folder)
            awaitSettled("filter shows the selected row without the unrelated one") { visible ->
                visible.any { label(it, selected) } && visible.none { label(it, unrelated) }
            }

            val previous = settings
            instrumentation.runOnMainSync { previous.finish() }
            instrumentation.waitForIdleSync()
            settings = launchSettings()
            assertTrue("Expected a new Settings Activity instance", settings !== previous)
            openClipboardSettings()
            tapLabel("open folder filter after relaunch", allFolders)
            tapLabel("show the existing folder after relaunch", folder)
            awaitSettled("reopened Settings still shows only the assigned text") { visible ->
                visible.any { label(it, selected) } && visible.none { label(it, unrelated) }
            }
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            // This suite runs on a fresh disposable AVD. No user folders or rows are touched.
            seeded.forEach { dao.deleteUnpinnedEntry(it) }
        }
    }

    @Test fun settingsEditsASelectedSavedTextWithoutRetainingAnOldCopy() {
        val dao = checkNotNull(ClipboardDao.getInstance(app))
        val old = "النص القديم Edit fixture original"
        val changed = "النص المحدّث Edit fixture updated"
        val secondLine = "Second edited line"
        val exactNew = "$changed\n$secondLine"
        val other = "نص مستقل Edit fixture untouched"
        val now = System.currentTimeMillis()
        dao.addClip(now, false, old)
        dao.addClip(now + 1, false, other)
        val initial = dao.textHistorySnapshot()
        val selected = initial.single { it.text == old }
        val unrelated = initial.single { it.text == other }
        try {
            val settings = launchSettings()
            try {
                openClipboardSettings()
                tapLabel("open selected saved text", old)
                val original = awaitNode("edit field contains original selected text") {
                    canSetText(it) && it.text?.toString() == old
                }
                enterText(original, exactNew)
                awaitNode("edit field contains exact multiline draft") {
                    canSetText(it) && it.text?.toString() == exactNew
                }
                tapLabel("save the edited clipboard text", app.getString(R.string.natiq_clipboard_save))

                awaitSettled("clipboard shows only the new selected text and the untouched row") { visible ->
                    visible.any { label(it, changed) } && visible.any { label(it, secondLine) } &&
                        visible.any { label(it, other) } && visible.none { label(it, old) }
                }
                val stored = dao.textHistorySnapshot()
                val updated = stored.single { it.entry.id == selected.entry.id }
                assertEquals(exactNew, updated.text)
                assertEquals(selected.copiedAt, updated.copiedAt)
                assertEquals(selected.folderId, updated.folderId)
                assertEquals(other, stored.single { it.entry.id == unrelated.entry.id }.text)
                assertTrue("Original text must not remain as another stored row", stored.none { it.text == old })
            } finally {
                instrumentation.runOnMainSync { settings.finish() }
            }
            // Keep this exact row and verify it through the real keyboard in a different app.
            NatiqClipboardImeTest().assertEditedTextPastesIntoSeparateEditor(exactNew)
        } finally {
            dao.deleteUnpinnedEntry(selected.entry)
            dao.deleteUnpinnedEntry(unrelated.entry)
        }
    }

    @Test fun settingsFiltersInstalledThemesWithoutChangingCurrentTheme() {
        val prefs = app.prefs()
        val dayBefore = prefs.getString(Settings.PREF_THEME_COLORS, null)
        val nightBefore = prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null)
        val arabic = "بَنَفْسَجِيّ تحقق محلي"
        val english = "NATIQ Theme Local Orchard"
        val arKey = Settings.PREF_USER_COLORS_PREFIX + arabic
        val enKey = Settings.PREF_USER_COLORS_PREFIX + english
        assertFalse(prefs.contains(arKey) || prefs.contains(enKey))
        // Seed only synthetic, non-selected palettes on the disposable emulator.
        assertTrue(prefs.edit().putString(arKey, "{}").putString(enKey, "{}").commit())
        var settings: SettingsActivity? = null
        try {
            settings = launchSettings()
            openThemePicker()
            var previousQuery: String? = null
            fun setQuery(query: String) {
                previousQuery?.let { previous ->
                    val clear = app.getString(R.string.natiq_theme_search_clear)
                    val clearButton = awaitNode("clear current theme query") { label(it, clear) }
                    val action = checkNotNull(clickableAncestor(clearButton))
                    assertTrue("Only tap controls from NATIQ settings", action.packageName == app.packageName)
                    assertFalse("Settings control has empty bounds", Rect().also(action::getBoundsInScreen).isEmpty)
                    // The dialog recentres when the result list shrinks. Use the actual
                    // clear action instead of coordinates captured during the transition.
                    assertTrue("Theme clear control must accept the click",
                        action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    awaitSettled("previous query cleared before entering another") { visible ->
                        visible.any(::canSetText) && visible.none { label(it, clear) } &&
                            visible.none { canSetText(it) && label(it, previous) }
                    }
                }
                val field = awaitNode("editable theme search") { canSetText(it) }
                enterText(field, query)
                awaitNode("theme search field reflects entered query") {
                    canSetText(it) && label(it, query)
                }
                previousQuery = query
            }
            setQuery("بنفسجي")
            awaitSettled("only the matching Arabic palette") { visible ->
                visible.any { label(it, arabic) } && visible.none { label(it, english) }
            }
            setQuery("OrCHaRd")
            awaitSettled("only the matching English palette") { visible ->
                visible.any { label(it, english) } && visible.none { label(it, arabic) }
            }
            setQuery("natiq-empty-theme-test-483ac")
            val noResults = app.getString(R.string.natiq_theme_no_results)
            awaitSettled("no matches and no stale previous rows") { visible ->
                visible.any { label(it, noResults) } && visible.none { label(it, arabic) || label(it, english) }
            }
            assertEquals(dayBefore, prefs.getString(Settings.PREF_THEME_COLORS, null))
            assertEquals(nightBefore, prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
        } finally {
            settings?.let { screen -> instrumentation.runOnMainSync { screen.finish() } }
            assertTrue(prefs.edit().remove(arKey).remove(enKey).commit())
        }
    }

    @Test fun settingsKeepsFavoriteThemesAcrossReopeningWithoutApplyingThem() {
        val prefs = app.prefs()
        val dayBefore = prefs.getString(Settings.PREF_THEME_COLORS, null)
        val nightBefore = prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null)
        val previousFavorites = NatiqThemeSearch.loadFavorites(prefs)
        val favorite = "NATIQ fixture favorite Cedar"
        val unrelated = "NATIQ fixture unrelated Birch"
        val favoriteKey = Settings.PREF_USER_COLORS_PREFIX + favorite
        val unrelatedKey = Settings.PREF_USER_COLORS_PREFIX + unrelated
        assertFalse(prefs.contains(favoriteKey) || prefs.contains(unrelatedKey))
        assertFalse(favorite in previousFavorites || unrelated in previousFavorites)
        assertTrue(prefs.edit().putString(favoriteKey, "{}").putString(unrelatedKey, "{}").commit())
        var settings: SettingsActivity? = null
        try {
            settings = launchSettings()
            openThemePicker()
            fun openFavorites() {
                val title = app.getString(R.string.natiq_theme_favorites)
                val node = awaitNode("theme favorites filter") { label(it, title) }
                tap(checkNotNull(clickableAncestor(node)))
            }
            fun favoriteControl(remove: Boolean): AccessibilityNodeInfo {
                val direction = if (remove) "remove" else "add"
                val id = "natiq_theme_${direction}_favorite"
                return awaitNode("separate theme favorite control: $direction") {
                    it.viewIdResourceName == id && clickableAncestor(it) != null
                }
            }
            fun favoriteAction(remove: Boolean) {
                val node = favoriteControl(remove)
                val expectedLabel = app.getString(
                    if (remove) R.string.natiq_theme_unfavorite else R.string.natiq_theme_favorite, favorite
                )
                // Confirm the named action is accessible, not just clickable by a test ID.
                val control = checkNotNull(clickableAncestor(node))
                assertTrue("Theme star must expose its localized action",
                    label(node, expectedLabel) || label(control, expectedLabel) ||
                        (0 until control.childCount).any { i -> control.getChild(i)?.let { label(it, expectedLabel) } == true })
                tap(control)
            }
            val search = awaitNode("theme search before selecting a favorite") { canSetText(it) }
            enterText(search, "fixture favorite Cedar")
            awaitSettled("one exact row before toggling its favorite") { visible ->
                visible.any { label(it, favorite) } && visible.none { label(it, unrelated) }
            }
            favoriteAction(remove = false)
            favoriteControl(remove = true)
            assertEquals(previousFavorites + favorite, NatiqThemeSearch.loadFavorites(prefs))

            val clear = app.getString(R.string.natiq_theme_search_clear)
            val clearButton = awaitNode("clear theme search before testing the independent filter") { label(it, clear) }
            tap(checkNotNull(clickableAncestor(clearButton)))
            awaitSettled("the unrelated palette is visible before enabling favorites") { visible ->
                visible.any { label(it, unrelated) }
            }
            openFavorites()
            awaitSettled("favorite filter excludes the unrelated palette") { visible ->
                visible.any { label(it, favorite) } && visible.none { label(it, unrelated) }
            }

            settings?.let { screen -> instrumentation.runOnMainSync { screen.finish() } }
            settings = launchSettings()
            openThemePicker()
            openFavorites()
            awaitSettled("favorite reloaded in a new settings activity") { visible ->
                visible.any { label(it, favorite) } && visible.none { label(it, unrelated) }
            }
            favoriteAction(remove = true)
            awaitSettled("removal clears the previously visible favorite") { visible ->
                visible.none { label(it, favorite) || label(it, unrelated) }
            }
            assertEquals(previousFavorites, NatiqThemeSearch.loadFavorites(prefs))
            assertEquals(dayBefore, prefs.getString(Settings.PREF_THEME_COLORS, null))
            assertEquals(nightBefore, prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
        } finally {
            settings?.let { screen -> instrumentation.runOnMainSync { screen.finish() } }
            NatiqThemeSearch.saveFavorites(prefs, previousFavorites)
            assertTrue(prefs.edit().remove(favoriteKey).remove(unrelatedKey).commit())
        }
    }

    @Test fun settingsPreviewsPaletteBeforeExplicitlyApplyingIt() {
        val prefs = app.prefs()
        val key = Settings.PREF_THEME_COLORS
        val originalDay = prefs.getString(key, null)
        val originalNight = prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null)
        val effectiveDay = originalDay ?: Defaults.PREF_THEME_COLORS
        val choice = if (effectiveDay == KeyboardTheme.THEME_NATIQ) KeyboardTheme.THEME_DARK else KeyboardTheme.THEME_NATIQ
        val choiceName = choice.getStringResourceOrName("theme_name_", app)
        val settings = launchSettings()
        try {
            openThemePicker()
            fun clickAction(node: AccessibilityNodeInfo, description: String) {
                val action = checkNotNull(clickableAncestor(node))
                assertEquals(app.packageName, action.packageName.toString())
                assertTrue(description, action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            }
            fun selectCategory(name: Int) {
                val chip = awaitNode("theme category filter") { it.viewIdResourceName == "natiq_theme_category_filter" }
                clickAction(chip, "Category filter must open")
                val option = awaitNode("theme category option") {
                    label(it, app.getString(name)) && clickableAncestor(it) != null
                }
                clickAction(option, "Theme category must be selectable")
            }
            val shibam = "natiq_shibam_clay"
            val shibamName = shibam.getStringResourceOrName("theme_name_", app)
            enterText(awaitNode("editable theme search before filtering", ::canSetText), shibam)
            awaitNode("Shibam in all themes") { label(it, shibamName) && clickableAncestor(it) != null }
            selectCategory(R.string.natiq_theme_category_nature)
            awaitSettled("Nature excludes a Heritage result") { visible ->
                visible.any { label(it, app.getString(R.string.natiq_theme_no_results)) } &&
                    visible.none { label(it, shibamName) }
            }
            selectCategory(R.string.natiq_theme_category_heritage)
            awaitNode("Heritage restores the matching result") { label(it, shibamName) && clickableAncestor(it) != null }
            assertEquals(originalDay, prefs.getString(key, null))
            assertEquals(originalNight, prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
            selectCategory(R.string.natiq_theme_category_all)

            val field = awaitNode("editable theme search before preview", ::canSetText)
            enterText(field, choice)
            val previewModeId = "natiq_theme_preview_mode"
            val control = awaitNode("palette preview mode") { it.viewIdResourceName == previewModeId }
            clickAction(control, "Preview mode must be selectable")
            awaitNode("palette preview mode selected") {
                it.viewIdResourceName == previewModeId && (it.isSelected || it.isChecked)
            }

            fun preview() {
                val theme = awaitNode("palette to preview") { label(it, choiceName) && clickableAncestor(it) != null }
                clickAction(theme, "Selected palette must open the preview")
                awaitNode("sample renders in palette preview") { label(it, app.getString(R.string.natiq_theme_preview_sample)) }
                assertEquals(originalDay, prefs.getString(key, null))
                assertEquals(originalNight, prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
            }
            preview()
            val cancel = app.getString(android.R.string.cancel)
            tapLabel("cancel palette preview", cancel)
            val sample = app.getString(R.string.natiq_theme_preview_sample)
            awaitSettled("returned to palette picker without applying") { visible ->
                visible.any(::canSetText) && visible.none { label(it, sample) }
            }
            assertEquals(originalDay, prefs.getString(key, null))

            preview()
            val apply = app.getString(R.string.natiq_theme_apply)
            val applyButton = awaitNode("explicit apply palette action") { label(it, apply) && clickableAncestor(it) != null }
            clickAction(applyButton, "Explicit Apply must accept the preview")
            awaitSettled("only explicit apply updates the palette") { prefs.getString(key, null) == choice }
            assertEquals(originalNight, prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, null))
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            val editor = prefs.edit()
            if (originalDay == null) editor.remove(key) else editor.putString(key, originalDay)
            assertTrue(editor.commit())
        }
    }

    @Test fun settingsRestoresOnlyConfirmedNatiqAppearanceDefaults() {
        val prefs = app.prefs()
        val day = Settings.PREF_THEME_COLORS
        val night = Settings.PREF_THEME_COLORS_NIGHT
        val shape = Settings.PREF_THEME_STYLE
        val borders = Settings.PREF_THEME_KEY_BORDERS
        val custom = Settings.PREF_USER_COLORS_PREFIX + "Synthetic reset fixture"
        val fontSize = Settings.PREF_FONT_SCALE
        val oldDay = prefs.getString(day, null)
        val oldNight = prefs.getString(night, null)
        val oldShape = prefs.getString(shape, null)
        val oldBorders = prefs.getBoolean(borders, Defaults.PREF_THEME_KEY_BORDERS)
        val oldFont = prefs.getFloat(fontSize, Defaults.PREF_FONT_SCALE)
        val hadBorders = prefs.contains(borders)
        val hadFont = prefs.contains(fontSize)
        assertFalse(prefs.contains(custom))
        assertTrue(prefs.edit().putString(day, KeyboardTheme.THEME_LIGHT)
            .putString(night, KeyboardTheme.THEME_DARK).putString(shape, KeyboardTheme.STYLE_HOLO)
            .putBoolean(borders, false).putFloat(fontSize, 1.1f).putString(custom, "{}").commit())
        val settings = launchSettings()
        try {
            openAppearance()
            val reset = app.getString(R.string.natiq_theme_restore_defaults)
            val details = app.getString(R.string.natiq_theme_restore_details)
            fun isResetExplanation(node: AccessibilityNodeInfo): Boolean =
                node.text?.toString() == details || node.contentDescription?.toString() == details
            fun openReset() {
                automation.waitForIdle(350,8000)
                val action=checkNotNull(clickableAncestor(awaitNode("visible restore appearance action") { label(it,reset) && clickableAncestor(it)!=null }))
                assertEquals(app.packageName,action.packageName.toString())
                if(!action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(action)
                awaitNode("full explicit appearance reset confirmation", ::isResetExplanation)
            }
            openReset()
            tapLabel("cancel appearance reset", app.getString(android.R.string.cancel))
            awaitSettled("confirmation dismissed without removing preferences") { visible ->
                visible.none(::isResetExplanation) && prefs.contains(day) && prefs.contains(night)
            }
            assertEquals(KeyboardTheme.THEME_LIGHT, prefs.getString(day, null))
            assertEquals(KeyboardTheme.STYLE_HOLO, prefs.getString(shape, null))
            openReset()
            tapLabel("confirm reset only for palette and shape", app.getString(R.string.natiq_theme_restore_confirm))
            awaitSettled("all and only chosen appearance keys reset") {
                listOf(day, night, shape, borders).none { key -> prefs.contains(key) }
            }
            assertEquals(KeyboardTheme.THEME_NATIQ, prefs.getString(day, Defaults.PREF_THEME_COLORS))
            assertEquals(KeyboardTheme.THEME_NATIQ, prefs.getString(night, Defaults.PREF_THEME_COLORS_NIGHT))
            assertEquals(KeyboardTheme.STYLE_ROUNDED, prefs.getString(shape, Defaults.PREF_THEME_STYLE))
            assertTrue(prefs.getBoolean(borders, Defaults.PREF_THEME_KEY_BORDERS))
            assertEquals("{}", prefs.getString(custom, null))
            assertEquals(1.1f, prefs.getFloat(fontSize, 0f), 0.001f)
        } finally {
            instrumentation.runOnMainSync { settings.finish() }
            val edit = prefs.edit().remove(custom)
            if (oldDay == null) edit.remove(day) else edit.putString(day, oldDay)
            if (oldNight == null) edit.remove(night) else edit.putString(night, oldNight)
            if (oldShape == null) edit.remove(shape) else edit.putString(shape, oldShape)
            if (hadBorders) edit.putBoolean(borders, oldBorders) else edit.remove(borders)
            if (hadFont) edit.putFloat(fontSize, oldFont) else edit.remove(fontSize)
            assertTrue(edit.commit())
        }
    }

    private fun openAppearance() {
        awaitNode("settings home before Appearance") { label(it, app.getString(R.string.ime_settings)) }
        instrumentation.waitForIdleSync()
        automation.waitForIdle(450,8000)
        if(android.os.Build.VERSION.SDK_INT>=34) automation.clearCache()
        val appearance = app.getString(R.string.settings_screen_appearance)
        val appearanceRow = awaitNode("Appearance settings action") {
            label(it, appearance) && clickableAncestor(it) != null
        }
        val action=checkNotNull(clickableAncestor(appearanceRow))
        if (android.os.Build.VERSION.SDK_INT >= 31) tap(action)
        else if(!action.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(action)
        // Never scroll the outgoing dashboard or skip the first appearance rows.
        awaitNode("appearance style control after navigation") {
            label(it,app.getString(R.string.theme_style)) && clickableAncestor(it)!=null
        }
        automation.waitForIdle(350,8000)
    }

    private fun openThemePicker() {
        openAppearance()
        val appearance = app.getString(R.string.settings_screen_appearance)
        val palette = app.getString(R.string.theme_colors)
        automation.waitForIdle(250, 8_000)
        val paletteRow = awaitNode("visible theme palette action") { label(it,palette) && clickableAncestor(it)!=null }
        val control = checkNotNull(clickableAncestor(paletteRow))
        assertEquals(app.packageName, control.packageName.toString())
        if (android.os.Build.VERSION.SDK_INT != 26 ||
            !control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(control)
        val deadline = SystemClock.uptimeMillis() + 1_500
        while (SystemClock.uptimeMillis() < deadline && nodes().none(::canSetText)) {
            SystemClock.sleep(100)
        }
        // Retry only the actual palette action if the Appearance screen is still active.
        if (nodes().none(::canSetText) && nodes().any { label(it, appearance) }) {
            nodes().firstOrNull { label(it, palette) }
                ?.let(::clickableAncestor)
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        awaitNode("editable theme search in the opened palette dialog", ::canSetText)
    }

    private fun launchSettings(): SettingsActivity {
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        return instrumentation.startActivitySync(
            Intent(app, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as SettingsActivity
    }

    private fun openClipboardSettings() {
        awaitNode("settings home") { label(it, app.getString(R.string.ime_settings)) }
        // Do not send navigation actions to the initial, still transitioning Compose tree.
        automation.waitForIdle(300, 8_000)
        val preferences = app.getString(R.string.settings_screen_preferences)
        if(nodes().none { label(it,preferences) && clickableAncestor(it)!=null })
            scrollToPreference(preferences)
        val preferencesControl = awaitNode("clickable Preferences menu in Settings home") { node ->
            label(node, preferences) && clickableAncestor(node) != null
        }
        // Compose can expose the label before its row is a usable touch target.
        // Activate the real Preference action, not the label's screen coordinates.
        val preferencesRow = checkNotNull(clickableAncestor(preferencesControl))
        assertTrue("Settings Preferences action must be accepted",
            preferencesRow.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        val inputCategory = app.getString(R.string.settings_category_input)
        val homeTitle = app.getString(R.string.ime_settings)
        val transitionDeadline = SystemClock.uptimeMillis() + 1_500
        while (SystemClock.uptimeMillis() < transitionDeadline && nodes().none { label(it, inputCategory) }) {
            SystemClock.sleep(100)
        }
        // Some API 31 runs report ACTION_CLICK handled but remain on the home
        // screen. Use one physical tap, only if the active root still exposes
        // the home title and the same enabled Preferences row.
        val active = automation.rootInActiveWindow
        if (active != null && active.packageName == app.packageName && nodes().none { label(it, inputCategory) }) {
            fun findLabel(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
                if (node.isVisibleToUser && label(node, text)) return node
                return (0 until node.childCount).firstNotNullOfOrNull { i ->
                    node.getChild(i)?.let { findLabel(it, text) }
                }
            }
            if (findLabel(active, homeTitle) != null) {
                findLabel(active, preferences)?.let(::clickableAncestor)?.let(::tap)
            }
        }
        awaitNode("Preferences input category") { label(it, inputCategory) }
        val manage = app.getString(R.string.natiq_clipboard_manage)
        // A partially scrolled Compose row can expose text under the navigation bar.
        // Activate the actual preference, as for the Appearance screen.
        val control = scrollToPreference(manage, requireAction = true)
        if (!control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) tap(control)
        val transition = SystemClock.uptimeMillis() + 1_500
        while (SystemClock.uptimeMillis() < transition) {
            if (nodes().any(::isClipboardSearch)) return
            SystemClock.sleep(120)
        }
        // If the touch landed on a clipped row, retry by its real accessibility
        // click only while the Preferences screen is still the sole UI state.
        val current = nodes()
        val newFolder = app.getString(R.string.natiq_clipboard_new_folder)
        if (current.none { label(it, newFolder) }) {
            var candidate = current.firstOrNull { label(it, manage) }
            while (candidate?.packageName == app.packageName) {
                val node = checkNotNull(candidate)
                if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) break
                candidate = node.parent
            }
        }
        awaitNode("clipboard dialog is open and search field is exposed", ::isClipboardSearch)
    }

    private fun isClipboardSearch(node: AccessibilityNodeInfo): Boolean =
        canSetText(node) && (node.viewIdResourceName == app.resources.getResourceName(R.id.natiq_clipboard_search_field) ||
            node.hintText?.toString() == app.getString(R.string.natiq_clipboard_search))

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null && current.packageName == app.packageName && current.isVisibleToUser) {
            if (current.isEnabled &&
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK in current.actionList
            ) return current
            current = current.parent
        }
        return null
    }

    private fun tapLabel(reason: String, value: String) = tap(awaitNode(reason) { label(it, value) })

    private fun label(node: AccessibilityNodeInfo, text: String): Boolean =
        node.text?.toString()?.split('\n', ',')?.any { it.trim() == text } == true ||
            node.contentDescription?.toString() == text

    private fun enterText(field: AccessibilityNodeInfo, value: String) {
        val input = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("Android did not accept text entry in the app's settings field",
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
    }

    private fun canSetText(node: AccessibilityNodeInfo): Boolean =
        AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT in node.actionList

    private fun scrollToPreference(title: String, requireAction: Boolean = false): AccessibilityNodeInfo {
        fun freshTarget(): AccessibilityNodeInfo? {
            // LazyColumn may expose an entering label before its actionable row.
            // Drop stale windows from the finished Activity, including on API 31.
            if (requireAction) {
                automation.waitForIdle(200, 5000)
                if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
                else if (android.os.Build.VERSION.SDK_INT > 26) automation.setServiceInfo(automation.serviceInfo)
            }
            val active = automation.rootInActiveWindow?.windowId
            val matches = nodes().filter { label(it, title) }
            if (!requireAction) return matches.firstOrNull()
            return matches.filter { it.windowId == active }.firstNotNullOfOrNull(::clickableAncestor)
        }
        repeat(8) {
            val target = freshTarget()
            if (target != null && !requireAction) return target
            val root = checkNotNull(automation.rootInActiveWindow)
            assertTrue("Swipe only the foreground NATIQ Preferences window", root.packageName == app.packageName)
            val bounds = Rect().also(root::getBoundsInScreen)
            assertFalse("Preferences window has empty bounds", bounds.isEmpty)
            val x = bounds.exactCenterX()
            val from = bounds.top + bounds.height() * 0.81f
            val row = target?.let { Rect().also(it::getBoundsInScreen) }
            if (row != null && !row.isEmpty && row.centerY() < bounds.top + bounds.height() * 0.82f)
                return checkNotNull(target)
            // Move a clipped bottom row well inside the viewport. Never tap the
            // navigation bar or settle for text without an enabled click action.
            val to = bounds.top + bounds.height() * (if (row == null) 0.32f else 0.53f)
            val started = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, x, from, started)
            for (step in 1..16) {
                SystemClock.sleep(21)
                touch(MotionEvent.ACTION_MOVE, x, from + (to - from) * step / 16, started)
            }
            SystemClock.sleep(55) // Release without a fling skipping over the target row.
            touch(MotionEvent.ACTION_UP, x, to, started)
            SystemClock.sleep(350)
        }
        if (requireAction) return checkNotNull(freshTarget()) { "No visible enabled row for $title" }
        return awaitNode("manage clipboard row after scrolling Preferences") { label(it, title) }
    }

    private fun tap(node: AccessibilityNodeInfo) {
        assertTrue("Only tap controls from NATIQ settings", node.packageName == app.packageName)
        val bounds = Rect().also(node::getBoundsInScreen)
        assertFalse("Settings control has empty bounds", bounds.isEmpty)
        val started = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, bounds.exactCenterX(), bounds.exactCenterY(), started)
        touch(MotionEvent.ACTION_UP, bounds.exactCenterX(), bounds.exactCenterY(), started)
    }

    private fun touch(action: Int, x: Float, y: Float, started: Long) {
        val event = MotionEvent.obtain(started, SystemClock.uptimeMillis(), action, x, y, 0)
            .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertTrue("Settings touch must be delivered", automation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }

    private fun awaitNode(reason: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < deadline) {
            if(android.os.Build.VERSION.SDK_INT>=34) automation.clearCache()
            nodes().firstOrNull(predicate)?.let { return it }
            SystemClock.sleep(100)
        }
        val visible = nodes()
        // Diagnostics contain only control classes/counts, not query or history text.
        throw AssertionError("Timed out: $reason; appNodes=${visible.size}; " +
            "editableActions=${visible.count(::canSetText)}; clickable=${visible.count { it.isClickable }}")
    }

    private fun awaitSettled(reason: String, predicate: (List<AccessibilityNodeInfo>) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 12_000
        var consecutive = 0
        while (SystemClock.uptimeMillis() < deadline) {
            // A native field can reflect text before Compose draws the filtered
            // rows; check both positive and negative evidence from one snapshot.
            consecutive = if (predicate(nodes())) consecutive + 1 else 0
            if (consecutive == 3) return
            SystemClock.sleep(120)
        }
        throw AssertionError("Timed out: $reason")
    }

    private fun nodes(): List<AccessibilityNodeInfo> = buildList {
        fun visit(node: AccessibilityNodeInfo) {
            if (node.packageName != app.packageName) return
            if (node.isVisibleToUser) add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        automation.currentFixtureWindows().filter { window ->
            window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
        }.forEach { it.root?.let(::visit) }
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.system.ErrnoException
import android.system.Os
import androidx.annotation.RequiresApi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.renderCustomBackgroundPhoto
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

private data class PendingBackgroundPhoto(
    val stagedFile: File, val destination: File, val night: Boolean, val landscape: Boolean
)

@Composable
fun BackgroundImagePref(setting: Setting, isLandscape: Boolean) {
    var showDayNightDialog by rememberSaveable { mutableStateOf(false) }
    var showSelectionDialog by rememberSaveable { mutableStateOf(false) }
    var showErrorDialog by rememberSaveable { mutableStateOf(false) }
    var isNight by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    fun getFile() = Settings.getCustomBackgroundFile(ctx, isNight, isLandscape)
    val b = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0) // necessary to reload dayNightPref
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")
    val dayNightPref = ctx.prefs().getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
    if (!dayNightPref)
        isNight = false
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var pendingPhoto by remember { mutableStateOf<PendingBackgroundPhoto?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        if (importing || pendingPhoto != null) return@rememberLauncherForActivityResult
        val destination = getFile()
        val selectedNight = isNight
        showSelectionDialog = false
        showDayNightDialog = false
        importing = true
        scope.launch {
            var staged: File? = null
            var keptForPreview = false
            try {
                if (BuildConfig.BUILD_TYPE == "preview") {
                    withContext(Dispatchers.IO) {
                        staged = stageBackgroundImage(destination) { ctx.contentResolver.openInputStream(uri) }
                    }
                    staged?.let { selected ->
                        pendingPhoto = PendingBackgroundPhoto(selected, destination, selectedNight, isLandscape)
                        keptForPreview = true
                    } ?: run { showErrorDialog = true }
                    return@launch
                }
                val installed = withContext(Dispatchers.IO) {
                    val replaced = replaceBackgroundImage(destination) {
                        ctx.contentResolver.openInputStream(uri)
                    }
                    // Invalidate even if the picker screen went away while reading the document.
                    if (replaced) Settings.clearCachedBackgroundImages()
                    replaced
                }
                if (installed) KeyboardSwitcher.getInstance().setThemeNeedsReload()
                else showErrorDialog = true
            } finally {
                if (!keptForPreview) staged?.delete()
                importing = false
            }
        }
    }
    val intent = IntentUtils.getResolvableTypeIntent(ctx, "image/*")
        .setAction(Intent.ACTION_OPEN_DOCUMENT)
    Preference(
        name = setting.title,
        onClick = click@{
            if (importing || pendingPhoto != null) return@click
            if (dayNightPref) {
                showDayNightDialog = true
            } else if (!getFile().exists()) {
                launcher.launch(intent)
            } else {
                showSelectionDialog = true
            }
        }
    )
    if (showDayNightDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDayNightDialog = false },
            onConfirmed = {
                isNight = false
                if (getFile().exists())
                    showSelectionDialog = true
                else launcher.launch(intent)
            },
            confirmButtonText = stringResource(R.string.day_or_night_day),
            cancelButtonText = "",
            onNeutral = {
                isNight = true
                if (getFile().exists())
                    showSelectionDialog = true
                else launcher.launch(intent)
            },
            neutralButtonText = stringResource(R.string.day_or_night_night),
            title = { Text(stringResource(R.string.day_or_night_image)) },
        )
    }
    if (showSelectionDialog) {
        val currentFile = getFile()
        ConfirmationDialog(
            onDismissRequest = { showSelectionDialog = false },
            title = { Text(setting.title) },
            content = if (BuildConfig.BUILD_TYPE == "preview") {
                { BackgroundPhotoPreview(currentFile, isNight, isLandscape) }
            } else null,
            confirmButtonText = stringResource(R.string.button_load_custom),
            onConfirmed = { launcher.launch(intent) },
            neutralButtonText = stringResource(R.string.delete),
            onNeutral = {
                currentFile.delete()
                Settings.clearCachedBackgroundImages()
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
                showSelectionDialog = false
            }
        )
    }
    pendingPhoto?.let { candidate ->
        DisposableEffect(candidate) {
            onDispose { candidate.stagedFile.delete() }
        }
        val preview by backgroundPhotoPreviewState(candidate.stagedFile, candidate.night, candidate.landscape)
        ThreeButtonAlertDialog(
            onDismissRequest = { pendingPhoto = null },
            title = { Text(stringResource(R.string.natiq_theme_background_preview_new)) },
            content = {
                val bitmap = preview
                if (bitmap != null) ShowBackgroundPhotoPreview(bitmap, R.string.natiq_theme_background_preview_new)
                else Text(stringResource(R.string.natiq_theme_background_apply_unavailable))
            },
            confirmButtonText = stringResource(R.string.natiq_theme_background_apply),
            checkOk = { preview != null },
            onConfirmed = {
                if (installStagedBackground(candidate.stagedFile, candidate.destination)) {
                    Settings.clearCachedBackgroundImages()
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                } else showErrorDialog = true
            },
        )
    }
    if (showErrorDialog) {
        InfoDialog(stringResource(R.string.file_read_error)) { showErrorDialog = false }
    }
}

@Composable
private fun BackgroundPhotoPreview(file: File, night: Boolean, landscape: Boolean) {
    val photo by backgroundPhotoPreviewState(file, night, landscape)
    photo?.let { ShowBackgroundPhotoPreview(it) }
}

@Composable
private fun backgroundPhotoPreviewState(file: File, night: Boolean, landscape: Boolean): State<Bitmap?> {
    val context = LocalContext.current
    val prefs = context.prefs()
    val theme = if (night) prefs.getString(Settings.PREF_THEME_COLORS_NIGHT, Defaults.PREF_THEME_COLORS_NIGHT)
        ?: Defaults.PREF_THEME_COLORS_NIGHT
    else prefs.getString(Settings.PREF_THEME_COLORS, Defaults.PREF_THEME_COLORS) ?: Defaults.PREF_THEME_COLORS
    val palette = remember(context, theme, night) {
        KeyboardTheme.getPalettePreview(Settings.getDayNightContext(context, night), theme, night)
            .get(ColorType.MAIN_BACKGROUND)
    }
    return produceState<Bitmap?>(null, file, landscape, palette) {
        value = withContext(Dispatchers.IO) { renderSavedBackgroundPreview(context, file, landscape, palette) }
    }
}

@Composable
private fun ShowBackgroundPhotoPreview(preview: Bitmap, label: Int = R.string.natiq_theme_background_preview) {
    Image(
        bitmap = preview.asImageBitmap(),
        contentDescription = stringResource(label),
        modifier = Modifier.fillMaxWidth().aspectRatio(preview.width.toFloat() / preview.height),
    )
}

internal fun renderSavedBackgroundPreview(
    context: Context, file: File, landscape: Boolean, palette: Int
): Bitmap? {
    if (!file.isFile || file.length() > BACKGROUND_BYTE_LIMIT) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val largestAxis = maxOf(bounds.outWidth, bounds.outHeight)
        if (largestAxis !in 1..BACKGROUND_AXIS_LIMIT || minOf(bounds.outWidth, bounds.outHeight) < 1) return null
        var sample = 1
        while ((largestAxis + sample - 1) / sample > 1024) sample *= 2
        val photo = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        try {
            val width = 480
            val height = if (landscape) 126 else 206
            val drawable = renderCustomBackgroundPhoto(context, BitmapDrawable(context.resources, photo),
                width, height, palette)
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { rendered ->
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(rendered))
            }
        } finally {
            photo.recycle()
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

private const val BACKGROUND_BYTE_LIMIT = 16L * 1024 * 1024
private const val BACKGROUND_PIXEL_LIMIT = 16_000_000L
private const val BACKGROUND_AXIS_LIMIT = 8192
private const val VALIDATION_AXIS_LIMIT = 2048

/** Stage beside the live image so the last valid background survives failed imports. */
internal fun replaceBackgroundImage(destination: File, openSource: () -> InputStream?): Boolean {
    val staged = stageBackgroundImage(destination, openSource) ?: return false
    try {
        return installStagedBackground(staged, destination)
    } finally {
        staged.delete()
    }
}

internal fun installStagedBackground(staged: File, destination: File): Boolean {
    if (staged.parentFile != destination.parentFile || !staged.isFile) return false
    return try {
        // POSIX rename replaces the old file atomically within this private directory.
        Os.rename(staged.absolutePath, destination.absolutePath)
        true
    } catch (_: ErrnoException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

internal fun stageBackgroundImage(destination: File, openSource: () -> InputStream?): File? {
    val directory = destination.parentFile ?: return null
    var pending: File? = null
    try {
        val source = openSource() ?: return null
        source.use { input ->
            val staged = File.createTempFile("natiq-background-", ".tmp", directory)
            pending = staged
            staged.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) return null
                    total += count
                    if (total > BACKGROUND_BYTE_LIMIT) return null
                    output.write(buffer, 0, count)
                }
            }
        }
        val staged = checkNotNull(pending)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(staged.absolutePath, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width !in 1..BACKGROUND_AXIS_LIMIT || height !in 1..BACKGROUND_AXIS_LIMIT ||
            width.toLong() * height > BACKGROUND_PIXEL_LIMIT) return null

        var sample = 1
        while ((maxOf(width, height) + sample - 1) / sample > VALIDATION_AXIS_LIMIT) sample *= 2
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            validateBackgroundImage(staged, sample)
        } else {
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(staged.absolutePath, options) ?: return null
            decoded.recycle()
        }

        pending = null // reader now owns the verified staged file
        return staged
    } catch (_: IOException) {
        return null
    } catch (_: SecurityException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    } finally {
        pending?.delete()
    }
}

@RequiresApi(Build.VERSION_CODES.P)
private fun validateBackgroundImage(file: File, sample: Int) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize(sample)
        decoder.setOnPartialImageListener { false }
    }.recycle()
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlin.math.max

private const val MAX_TILE_EDGE = 320
private const val MAX_SOURCE_EDGE = 16_384
private const val MAX_SOURCE_PIXELS = 64L * 1024L * 1024L

internal fun protectedThumbnailSample(width: Int, height: Int, target: Int, full:Boolean=false): Int? {
    if (width !in 1..MAX_SOURCE_EDGE || height !in 1..MAX_SOURCE_EDGE ||
        width.toLong() * height > MAX_SOURCE_PIXELS) return null
    val edge = max(width, height)
    val limit = target.coerceIn(1, if(full) 1024 else MAX_TILE_EDGE)
    var sample = 1
    while ((edge + sample - 1) / sample > limit) sample *= 2
    return sample
}

/** Only already-authenticated bytes may reach the decoder; caller owns and clears the bytes. */
internal fun decodeProtectedClipboardThumbnail(bytes: ByteArray, target: Int, full:Boolean=false): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val sample = protectedThumbnailSample(bounds.outWidth, bounds.outHeight, target,full) ?: return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inScaled = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    val limit = target.coerceIn(1, if(full) 1024 else MAX_TILE_EDGE)
    if (bitmap.width <= limit && bitmap.height <= limit) return bitmap
    bitmap.recycle()
    return null
}

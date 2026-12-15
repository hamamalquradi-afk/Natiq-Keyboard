// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import helium314.keyboard.keyboard.clipboard.protectedThumbnailSample
import helium314.keyboard.latin.database.ClipboardMediaCrypto
import helium314.keyboard.latin.database.protectedClipboardUriId

internal fun imageSources(clip: ClipData): List<Uri> {
    if (!clip.description.hasMimeType("image/*")) return emptyList()
    return (0 until minOf(clip.itemCount, 8)).mapNotNull { clip.getItemAt(it).uri }
        .filter { it.scheme == "content" }.distinct()
}

// Use the decoder, never the order of a multi-type description, to label the original bytes.
internal fun imageType(bytes: ByteArray, length: Int): String {
    require(length in 1..minOf(bytes.size, ClipboardMediaCrypto.MAX_CONTENT_BYTES))
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, length, opts)
    val mime = requireNotNull(opts.outMimeType)
    require(helium314.keyboard.latin.database.isClipboardImageMime(mime))
    opts.inSampleSize = requireNotNull(protectedThumbnailSample(opts.outWidth, opts.outHeight, 128))
    opts.inJustDecodeBounds = false
    requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, length, opts)).recycle()
    return mime
}

internal fun imageShare(context: Context, uri: Uri, mime: String): Intent {
    require(protectedClipboardUriId(context, uri) != null)
    require(helium314.keyboard.latin.database.isClipboardImageMime(mime))
    return Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("NATIQ", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

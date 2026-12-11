// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.Intent
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardTextRow

internal enum class ClipboardShareResult { OPENED, LOCKED, STALE, TOO_LARGE, UNAVAILABLE }

// Conservative bound for an Android interprocess parcel, not a storage or editing limit.
internal const val MAX_INLINE_SHARE_LENGTH = 100_000

internal fun openNatiqClipboardShare(
    dao: ClipboardDao,
    row: ClipboardTextRow,
    isLocked: () -> Boolean,
    launch: (Intent) -> Unit,
): ClipboardShareResult {
    if (isLocked()) return ClipboardShareResult.LOCKED
    val text = dao.textForExplicitShare(row) ?: return ClipboardShareResult.STALE
    if (text.length > MAX_INLINE_SHARE_LENGTH) return ClipboardShareResult.TOO_LARGE
    val share = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    if (isLocked()) return ClipboardShareResult.LOCKED
    return try {
        launch(Intent.createChooser(share, null))
        ClipboardShareResult.OPENED
    } catch (_: RuntimeException) {
        ClipboardShareResult.UNAVAILABLE
    }
}

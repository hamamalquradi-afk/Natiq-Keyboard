// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import helium314.keyboard.latin.database.ClipboardBulkResult
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardTextRow

internal fun copyNatiqClipboardSelection(
    context: Context, dao: ClipboardDao, rows: List<ClipboardTextRow>, isLocked: () -> Boolean,
): ClipboardBulkResult {
    // Before Android N there is no sensitive marker to suppress re-capture by NATIQ.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return ClipboardBulkResult.UNAVAILABLE
    return dao.copyTextSelection(rows, MAX_INLINE_SHARE_LENGTH, isLocked) { text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: error("Clipboard unavailable")
        val clip = ClipData.newPlainText("", text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(clip)
    }
}

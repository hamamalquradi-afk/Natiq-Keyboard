// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import helium314.keyboard.latin.ClipboardHistoryEntry
import java.text.Normalizer

// The separate text value stays immutable even if the entry is edited while a dialog is open.
internal class ClipboardTextRow(
    internal val entry: ClipboardHistoryEntry,
    val text: String,
    val folderId: Long?,
)

internal data class ClipboardFolder(val id: Long, val name: String)

internal enum class ClipboardTextEdit { SAVED, EMPTY, DUPLICATE, STALE, UNAVAILABLE }

internal fun filterClipboardText(
    rows: List<ClipboardTextRow>, query: String, folderId: Long? = null,
): List<ClipboardTextRow> {
    val needle = Normalizer.normalize(query.trim(), Normalizer.Form.NFC)
    if (needle.isEmpty() && folderId == null) return rows
    return rows.filter {
        (folderId == null || it.folderId == folderId) &&
            (needle.isEmpty() || Normalizer.normalize(it.text, Normalizer.Form.NFC).contains(needle, ignoreCase = true))
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import helium314.keyboard.latin.ClipboardHistoryEntry
import java.text.Normalizer

// The separate text value stays immutable even if the entry is edited while a dialog is open.
internal class ClipboardTextRow(internal val entry: ClipboardHistoryEntry, val text: String)

internal enum class ClipboardTextEdit { SAVED, EMPTY, DUPLICATE, STALE, UNAVAILABLE }

internal fun filterClipboardText(rows: List<ClipboardTextRow>, query: String): List<ClipboardTextRow> {
    val needle = Normalizer.normalize(query.trim(), Normalizer.Form.NFC)
    if (needle.isEmpty()) return rows
    return rows.filter {
        Normalizer.normalize(it.text, Normalizer.Form.NFC).contains(needle, ignoreCase = true)
    }
}

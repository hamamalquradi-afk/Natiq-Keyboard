// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import helium314.keyboard.latin.ClipboardHistoryEntry
import java.net.URI
import java.text.DateFormat
import java.text.Normalizer
import java.util.Date

// The separate text value stays immutable even if the entry is edited while a dialog is open.
internal class ClipboardTextRow(
    internal val entry: ClipboardHistoryEntry,
    val text: String,
    val folderId: Long?,
    val copiedAt: Long = entry.timeStamp,
    val lastUsedAt: Long? = entry.lastUsedAt,
)

internal data class ClipboardFolder(val id: Long, val name: String)

internal enum class ClipboardPhraseResult { SAVED, EMPTY, LOCKED, UNAVAILABLE }

internal enum class ClipboardBulkResult { DONE, LOCKED, STALE, PINNED, TOO_LARGE, UNAVAILABLE }

internal enum class ClipboardTextEdit { SAVED, EMPTY, DUPLICATE, STALE, UNAVAILABLE }

internal fun filterClipboardText(
    rows: List<ClipboardTextRow>, query: String, folderId: Long? = null, linksOnly: Boolean = false,
): List<ClipboardTextRow> {
    val needle = Normalizer.normalize(query.trim(), Normalizer.Form.NFC)
    if (needle.isEmpty() && folderId == null && !linksOnly) return rows
    val arabicNeedle = needle.takeIf { value -> value.any { it in '\u0621'..'\u063A' || it in '\u0641'..'\u064A' } }
        ?.withoutOptionalArabicMarks()?.takeIf { it.isNotBlank() }
    return rows.filter { row ->
        if ((folderId != null && row.folderId != folderId) || (linksOnly && !isClipboardLink(row.text))) {
            return@filter false
        }
        if (needle.isEmpty()) return@filter true
        val candidate = Normalizer.normalize(row.text, Normalizer.Form.NFC)
        candidate.contains(needle, ignoreCase = true) ||
            (arabicNeedle != null && candidate.withoutOptionalArabicMarks().contains(arabicNeedle, ignoreCase = true))
    }
}

// Comparison only: retain hamza, letter identity and every byte of the saved item.
private fun String.withoutOptionalArabicMarks(): String {
    fun isOptional(char: Char) = char == '\u0640' || char in '\u064B'..'\u0652' || char == '\u0670'
    return if (none(::isOptional)) this else filterNot(::isOptional)
}

internal enum class ClipboardTextOrder { COPIED, USED }

internal fun sortedClipboardText(rows: List<ClipboardTextRow>, order: ClipboardTextOrder): List<ClipboardTextRow> {
    val copied = compareByDescending<ClipboardTextRow> { it.copiedAt }.thenByDescending { it.entry.id }
    val comparator = if (order == ClipboardTextOrder.USED)
        compareByDescending<ClipboardTextRow> { it.lastUsedAt ?: Long.MIN_VALUE }.then(copied)
    else copied
    return rows.sortedWith(comparator)
}

// Classify a whole copied web URL without opening it or rewriting the stored text.
private fun isClipboardLink(text: String): Boolean {
    val value = text.trim()
    if (!value.startsWith("https://", ignoreCase = true) &&
        !value.startsWith("http://", ignoreCase = true)) return false
    return runCatching {
        val url = URI(value)
        !url.host.isNullOrEmpty() && url.rawUserInfo == null
    }.getOrDefault(false)
}

internal fun clipboardCopyTime(timestamp: Long, dateFormat: DateFormat, timeFormat: DateFormat): String? {
    if (timestamp <= 0L) return null
    val date = Date(timestamp)
    return "${dateFormat.format(date)} · ${timeFormat.format(date)}"
}

@kotlinx.serialization.Serializable internal data class SavedClip(val text:String,val pinned:Boolean,val time:Long,val folder:String?,val title:String="",val favorite:Boolean=false,val used:Long?=null)

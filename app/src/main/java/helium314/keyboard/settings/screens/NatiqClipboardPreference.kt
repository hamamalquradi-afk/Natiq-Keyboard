// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.text.InputType
import android.text.format.DateFormat
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import helium314.keyboard.latin.R
import helium314.keyboard.latin.NatiqClipboardLock
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardFolder
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.database.ClipboardTextRow
import helium314.keyboard.latin.database.ClipboardTextOrder
import helium314.keyboard.latin.database.sortedClipboardText
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.database.clipboardCopyTime
import helium314.keyboard.latin.database.filterClipboardText
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val NATIQ_MANAGE_CLIPBOARD = "natiq_manage_saved_clipboard"
internal const val NATIQ_CLIPBOARD_LOCK = "natiq_clipboard_lock_configuration"

@Composable
internal fun NatiqClipboardLockPreference(setting: Setting) {
    val context = LocalContext.current
    val revision by NatiqClipboardLock.changes.collectAsState()
    val enabled = remember(revision) { NatiqClipboardLock.enabled(context) }
    Preference(setting.title, { NatiqClipboardLock.requestToggle(context) },
        description = setting.description) {
        Text(stringResource(if (enabled) R.string.natiq_clipboard_lock_on else R.string.natiq_clipboard_lock_off))
    }
}

@Composable
internal fun NatiqClipboardPreference(setting: Setting) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val revision by NatiqClipboardLock.changes.collectAsState()
    val locked = remember(revision) { NatiqClipboardLock.isLocked(context) }
    Preference(setting.title, onClick = { open = true }, description = setting.description)
    if (open) {
        if (locked) {
            AlertDialog(
                onDismissRequest = { open = false },
                text = { Text(stringResource(R.string.natiq_clipboard_lock_locked)) },
                confirmButton = {
                    TextButton(onClick = { NatiqClipboardLock.requestUnlock(context) }) {
                        Text(stringResource(R.string.natiq_clipboard_lock_unlock))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
                },
            )
            return
        }
        val ready by ClipboardDao.availability.collectAsState()
        val first = remember { ClipboardDao.getInstance(context.applicationContext) }
        val dao = ready ?: first
        if (dao == null) {
            AlertDialog(
                onDismissRequest = { open = false },
                text = { Text(stringResource(R.string.natiq_clipboard_unavailable)) },
                confirmButton = {
                    TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        } else {
            ManageClipboardDialog(dao) { open = false }
        }
    }
}

@Composable
private fun ManageClipboardDialog(dao: ClipboardDao, close: () -> Unit) {
    val context = LocalContext.current
    val secureWindow = remember { DialogProperties(securePolicy = SecureFlagPolicy.SecureOn) }
    var rows by remember(dao) { mutableStateOf(dao.textHistorySnapshot()) }
    var query by remember { mutableStateOf("") }
    var folders by remember(dao) { mutableStateOf(dao.folders()) }
    var filter by remember { mutableStateOf<Long?>(null) }
    var linksOnly by remember { mutableStateOf(false) }
    val prefs = remember(context) { context.prefs() }
    var sortByUse by remember(prefs) { mutableStateOf(prefs.getBoolean("natiq_clipboard_sort_by_use", false)) }
    var creatingFolder by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ClipboardTextRow?>(null) }
    if (creatingFolder) {
        var name by remember { mutableStateOf("") }
        var failed by remember { mutableStateOf(false) }
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = { creatingFolder = false },
            title = { Text(stringResource(R.string.natiq_clipboard_new_folder)) },
            text = {
                Column {
                    PrivateClipboardField("", stringResource(R.string.natiq_clipboard_folder_name), false) {
                        name = it
                        failed = false
                    }
                    if (failed) Text(stringResource(R.string.natiq_clipboard_folder_error))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (NatiqClipboardLock.isLocked(context)) return@TextButton
                    val created = runCatching { dao.ensureFolder(name) }.getOrNull()
                    if (created == null) failed = true
                    else {
                        folders = dao.folders()
                        filter = created.id
                        creatingFolder = false
                    }
                }) { Text(stringResource(R.string.natiq_clipboard_save)) }
            },
            dismissButton = {
                TextButton(onClick = { creatingFolder = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
        return
    }
    val selected = editing
    if (selected != null) {
        var draft by remember(selected) { mutableStateOf(selected.text) }
        var error by remember(selected) { mutableStateOf<ClipboardTextEdit?>(null) }
        var shareError by remember(selected) { mutableStateOf<ClipboardShareResult?>(null) }
        var destination by remember(selected) { mutableStateOf(selected.folderId) }
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = {
                rows = dao.textHistorySnapshot()
                editing = null
            },
            title = { Text(stringResource(R.string.natiq_clipboard_edit)) },
            text = {
                Column {
                    PrivateClipboardField(selected.text, stringResource(R.string.natiq_clipboard_edit), true) {
                        draft = it
                        error = null
                        shareError = null
                    }
                    ClipboardFolderMenu(folders, destination, R.string.natiq_clipboard_no_folder) {
                        destination = it
                        error = null
                    }
                    val message = when (error) {
                        ClipboardTextEdit.EMPTY -> R.string.natiq_clipboard_empty
                        ClipboardTextEdit.DUPLICATE -> R.string.natiq_clipboard_duplicate
                        ClipboardTextEdit.STALE -> R.string.natiq_clipboard_stale
                        ClipboardTextEdit.UNAVAILABLE -> R.string.natiq_clipboard_unavailable
                        else -> null
                    }
                    if (message != null) Text(stringResource(message))
                    TextButton(
                        enabled = draft == selected.text,
                        onClick = {
                            shareError = openNatiqClipboardShare(dao, selected,
                                { NatiqClipboardLock.isLocked(context) }) { context.startActivity(it) }
                        },
                    ) { Text(stringResource(R.string.natiq_clipboard_share_saved)) }
                    val shareMessage = when (shareError) {
                        ClipboardShareResult.LOCKED -> R.string.natiq_clipboard_lock_locked
                        ClipboardShareResult.STALE -> R.string.natiq_clipboard_stale
                        ClipboardShareResult.TOO_LARGE -> R.string.natiq_clipboard_share_too_large
                        ClipboardShareResult.UNAVAILABLE -> R.string.natiq_clipboard_share_unavailable
                        else -> null
                    }
                    if (shareMessage != null) Text(stringResource(shareMessage))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (NatiqClipboardLock.isLocked(context)) return@TextButton
                    val result = dao.editText(selected, draft, destination)
                    if (result == ClipboardTextEdit.SAVED) {
                        rows = dao.textHistorySnapshot()
                        editing = null
                    } else {
                        error = result
                    }
                }) { Text(stringResource(R.string.natiq_clipboard_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    rows = dao.textHistorySnapshot()
                    editing = null
                }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    } else {
        val matches by produceState(emptyList<ClipboardTextRow>(), rows, query, filter, linksOnly, sortByUse) {
            value = withContext(Dispatchers.Default) {
                val order = if (sortByUse) ClipboardTextOrder.USED else ClipboardTextOrder.COPIED
                sortedClipboardText(filterClipboardText(rows, query, filter, linksOnly), order)
            }
        }
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = close,
            title = { Text(stringResource(R.string.natiq_clipboard_manage)) },
            text = {
                Column {
                    ClipboardFolderMenu(folders, filter, R.string.natiq_clipboard_all_folders) { filter = it }
                    TextButton(onClick = { creatingFolder = true }) {
                        Text(stringResource(R.string.natiq_clipboard_new_folder))
                    }
                    TextButton(onClick = { linksOnly = !linksOnly }) {
                        Text(stringResource(if (linksOnly) R.string.natiq_clipboard_show_all
                            else R.string.natiq_clipboard_show_links))
                    }
                    ClipboardSortMenu(sortByUse) { use ->
                        sortByUse = use
                        prefs.edit { putBoolean("natiq_clipboard_sort_by_use", use) }
                    }
                    PrivateClipboardField(query, stringResource(R.string.natiq_clipboard_search), false) {
                        query = it
                    }
                    if (matches.isEmpty()) Text(stringResource(R.string.natiq_clipboard_no_results))
                    else LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(matches) { row ->
                            ListItem(
                                modifier = Modifier.clickable { editing = row },
                                headlineContent = {
                                    Text(row.text.take(240), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    val folder = folders.firstOrNull { it.id == row.folderId }?.name
                                    val copiedAt = remember(row.copiedAt, context) {
                                        clipboardCopyTime(row.copiedAt, DateFormat.getDateFormat(context),
                                            DateFormat.getTimeFormat(context))
                                    }
                                    val details = listOfNotNull(folder, copiedAt).joinToString(" · ")
                                    if (details.isNotEmpty()) Text(details, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = close) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}

@Composable
private fun ClipboardSortMenu(sortByUse: Boolean, choose: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(stringResource(if (sortByUse) R.string.natiq_clipboard_sort_used else R.string.natiq_clipboard_sort_copied))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.natiq_clipboard_sort_copied)) }, onClick = {
                choose(false)
                expanded = false
            })
            DropdownMenuItem(text = { Text(stringResource(R.string.natiq_clipboard_sort_used)) }, onClick = {
                choose(true)
                expanded = false
            })
        }
    }
}

@Composable
private fun ClipboardFolderMenu(
    folders: List<ClipboardFolder>, selected: Long?, defaultLabel: Int, choose: (Long?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(folders.firstOrNull { it.id == selected }?.name ?: stringResource(defaultLabel),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(stringResource(defaultLabel)) }, onClick = {
                choose(null)
                expanded = false
            })
            folders.forEach { folder ->
                DropdownMenuItem(text = { Text(folder.name) }, onClick = {
                    choose(folder.id)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun PrivateClipboardField(value: String, fieldLabel: String, multiline: Boolean, onChange: (String) -> Unit) {
    AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context ->
        EditText(context).apply {
            hint = fieldLabel
            contentDescription = fieldLabel
            isSaveEnabled = false
            setSingleLine(!multiline)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                (if (multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            if (multiline) {
                minLines = 2
                maxLines = 6
            }
            setText(value)
            doAfterTextChanged { onChange(it?.toString().orEmpty()) }
        }
    })
}

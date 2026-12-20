// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.text.InputType
import android.text.format.DateFormat
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.annotation.IdRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import helium314.keyboard.latin.R
import helium314.keyboard.latin.NatiqClipboardLock
import helium314.keyboard.latin.database.ClipboardBulkResult
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardFolder
import helium314.keyboard.latin.database.ClipboardPhraseResult
import helium314.keyboard.latin.database.ClipboardTextEdit
import helium314.keyboard.latin.database.ClipboardTextRow
import helium314.keyboard.latin.database.ClipboardTextOrder
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.database.clipboardCopyTime
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
    var open by remember {
        val intent=(context as? android.app.Activity)?.intent
        val requested=intent?.getBooleanExtra("n4_search",false)==true
        if(requested)intent?.removeExtra("n4_search")
        mutableStateOf(requested)
    }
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
    val historyRevision by dao.textHistoryChanges.collectAsState()
    var query by remember { mutableStateOf("") }
    var folders by remember(dao) { mutableStateOf(dao.folders()) }
    var filter by remember { mutableStateOf<Long?>(null) }
    var linksOnly by remember { mutableStateOf(false) }
    val prefs = remember(context) { context.prefs() }
    var sortByUse by remember(prefs) { mutableStateOf(prefs.getBoolean("natiq_clipboard_sort_by_use", false)) }
    var rename by remember { mutableStateOf<Long?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var creatingPhrase by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ClipboardTextRow?>(null) }
    val scope = rememberCoroutineScope()
    var selecting by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf(emptyMap<Long, ClipboardTextRow>()) }
    var bulkMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var bulkBusy by remember { mutableStateOf(false) }
    var bulkMessage by remember { mutableStateOf<Int?>(null) }
    fun clearSelection() {
        marked = emptyMap()
        bulkMessage = null
    }
    if (confirmDelete) {
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = { if (!bulkBusy) confirmDelete = false },
            title = { Text(stringResource(R.string.natiq_clipboard_bulk_delete)) },
            text = { Text(stringResource(R.string.natiq_clipboard_bulk_confirm, marked.size)) },
            confirmButton = {
                TextButton(enabled = !bulkBusy, onClick = {
                    val chosen = marked.values.toList()
                    bulkBusy = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            dao.deleteTextSelection(chosen) { NatiqClipboardLock.isLocked(context) }
                        }
                        if (result == ClipboardBulkResult.DONE || result == ClipboardBulkResult.STALE)
                            clearSelection()
                        bulkMessage = bulkStatus(result, R.string.natiq_clipboard_bulk_deleted)
                        bulkBusy = false
                        confirmDelete = false
                    }
                }) { Text(stringResource(R.string.natiq_clipboard_bulk_delete)) }
            },
            dismissButton = {
                TextButton(enabled = !bulkBusy, onClick = { confirmDelete = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
        return
    }
    if (creatingPhrase) {
        var phrase by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf<Int?>(null) }
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = { if (!saving) creatingPhrase = false },
            title = { Text(stringResource(R.string.natiq_clipboard_phrase_new)) },
            text = {
                Column {
                    PrivateClipboardField("", stringResource(R.string.natiq_clipboard_phrase_body), true) {
                        phrase = it
                        message = null
                    }
                    message?.let { Text(stringResource(it)) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving && phrase.isNotBlank(), onClick = {
                    val submitted = phrase
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            dao.savePinnedPhrase(submitted, System.currentTimeMillis()) {
                                NatiqClipboardLock.isLocked(context)
                            }
                        }
                        saving = false
                        when (result) {
                            ClipboardPhraseResult.SAVED -> {
                                query = ""
                                filter = null
                                linksOnly = false
                                clearSelection()
                                bulkMessage = R.string.natiq_clipboard_phrase_saved
                                creatingPhrase = false
                            }
                            ClipboardPhraseResult.EMPTY -> message = R.string.natiq_clipboard_empty
                            ClipboardPhraseResult.LOCKED -> message = R.string.natiq_clipboard_lock_locked
                            ClipboardPhraseResult.UNAVAILABLE -> message = R.string.natiq_clipboard_unavailable
                        }
                    }
                }) { Text(stringResource(R.string.natiq_clipboard_save)) }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { creatingPhrase = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
        return
    }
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
                    val created = runCatching {
                        val id=rename
                        if(id==null) dao.ensureFolder(name)
                        else if(dao.changeFolder(id,name)) dao.folders().first { it.id==id } else null
                    }.getOrNull()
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
                        editing = null
                    } else {
                        error = result
                    }
                }) { Text(stringResource(R.string.natiq_clipboard_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    editing = null
                }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    } else {
        val criteria = remember(dao, historyRevision, query, filter, linksOnly, sortByUse) { Any() }
        var page by remember(criteria) { mutableStateOf(0) }
        val request = remember(criteria, page) { Any() }
        val results by produceState(null as Pair<Any, List<ClipboardTextRow>>?, request) {
            value = withContext(Dispatchers.Default) {
                val order = if (sortByUse) ClipboardTextOrder.USED else ClipboardTextOrder.COPIED
                request to dao.textPage(query, filter, linksOnly, order, page)
            }
        }
        val matches = results?.takeIf { it.first === request }?.second
        AlertDialog(
            properties = secureWindow,
            onDismissRequest = close,
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.natiq_clipboard_manage),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    filter?.let { id ->
                        TextButton({rename=id;creatingFolder=true}) { Text(stringResource(R.string.n5_rename)) }
                        TextButton({
                            if(!NatiqClipboardLock.isLocked(context) && runCatching { dao.changeFolder(id,null) }.getOrDefault(false)) {
                                folders=dao.folders()
                                filter=null
                                clearSelection()
                            }
                        }) { Text(stringResource(R.string.n5_unfolder)) }
                    }
                    ClipboardFolderMenu(folders, filter, R.string.natiq_clipboard_all_folders) { filter = it; clearSelection() }
                    Row {
                        TextButton(onClick = { clearSelection(); rename=null; creatingFolder = true }) {
                            Text(stringResource(R.string.natiq_clipboard_new_folder))
                        }
                        TextButton(onClick = { clearSelection(); creatingPhrase = true }) {
                            Text(stringResource(R.string.natiq_clipboard_phrase_new))
                        }
                    }
                    TextButton(onClick = { linksOnly = !linksOnly; clearSelection() }) {
                        Text(stringResource(if (linksOnly) R.string.natiq_clipboard_show_all
                            else R.string.natiq_clipboard_show_links))
                    }
                    ClipboardSortMenu(sortByUse) { use ->
                        sortByUse = use
                        clearSelection()
                        prefs.edit { putBoolean("natiq_clipboard_sort_by_use", use) }
                    }
                    PrivateClipboardField(query, stringResource(R.string.natiq_clipboard_search), false,
                        fieldId = R.id.natiq_clipboard_search_field) {
                        query = it
                        clearSelection()
                    }
                    TextButton(onClick = {
                        selecting = !selecting
                        clearSelection()
                    }) {
                        Text(stringResource(if (selecting) R.string.natiq_clipboard_bulk_done
                            else R.string.natiq_clipboard_bulk_select))
                    }
                    if (selecting) Box {
                        TextButton(enabled = marked.isNotEmpty(), onClick = { bulkMenu = true }) {
                            Text(stringResource(R.string.natiq_clipboard_bulk_count, marked.size))
                        }
                        DropdownMenu(expanded = bulkMenu, onDismissRequest = { bulkMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.natiq_clipboard_bulk_copy)) },
                                onClick = {
                                    bulkMenu = false
                                    val result = copyNatiqClipboardSelection(context, dao, marked.values.toList()) {
                                        NatiqClipboardLock.isLocked(context)
                                    }
                                    if (result == ClipboardBulkResult.STALE) {
                                        clearSelection()
                                    }
                                    bulkMessage = bulkStatus(result, R.string.natiq_clipboard_bulk_copied)
                                })
                            DropdownMenuItem(text = { Text(stringResource(R.string.natiq_clipboard_bulk_delete)) },
                                onClick = { bulkMenu = false; confirmDelete = true })
                        }
                    }
                    bulkMessage?.let { Text(stringResource(it)) }
                    if (page > 0 || (matches?.size ?: 0) > 64) Row {
                        TextButton(onClick = { page-- }, enabled = page > 0) { Text(stringResource(R.string.natiq_previous)) }
                        TextButton(onClick = { page++ }, enabled = (matches?.size ?: 0) > 64) { Text(stringResource(R.string.natiq_next)) }
                    }
                    if (matches == null) Text(stringResource(R.string.natiq_clipboard_search_loading))
                    else if (matches.isEmpty()) Text(stringResource(R.string.natiq_clipboard_no_results))
                    else LazyColumn(Modifier.heightIn(max = 280.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        items(matches.take(64), key = { it.entry.id }) { row ->
                            val isMarked = marked.containsKey(row.entry.id)
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor=if(isMarked)
                                    MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                                modifier = if (selecting) Modifier.clip(RoundedCornerShape(12.dp)).toggleable(isMarked, role = Role.Checkbox) { checked ->
                                    marked = if (checked) marked + (row.entry.id to row)
                                        else marked - row.entry.id
                                    bulkMessage = null
                                } else Modifier.clip(RoundedCornerShape(12.dp)).clickable { editing = row },
                                leadingContent = if (selecting) ({ Checkbox(checked = isMarked, onCheckedChange = null) })
                                    else null,
                                headlineContent = {
                                    Text(row.text.take(240), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    val folder = folders.firstOrNull { it.id == row.folderId }?.name
                                    val copiedAt = remember(row.copiedAt, context) {
                                        clipboardCopyTime(row.copiedAt, DateFormat.getDateFormat(context),
                                            DateFormat.getTimeFormat(context))
                                    }
                                    val details = listOfNotNull(row.entry.title.takeIf { it.isNotEmpty() },folder, copiedAt).joinToString(" · ")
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

private fun bulkStatus(status: ClipboardBulkResult, success: Int): Int = when (status) {
    ClipboardBulkResult.DONE -> success
    ClipboardBulkResult.LOCKED -> R.string.natiq_clipboard_lock_locked
    ClipboardBulkResult.STALE -> R.string.natiq_clipboard_stale
    ClipboardBulkResult.PINNED -> R.string.natiq_clipboard_bulk_pinned
    ClipboardBulkResult.TOO_LARGE -> R.string.natiq_clipboard_bulk_too_large
    ClipboardBulkResult.UNAVAILABLE -> R.string.natiq_clipboard_unavailable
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
private fun PrivateClipboardField(
    value: String,
    fieldLabel: String,
    multiline: Boolean,
    @IdRes fieldId: Int = android.view.View.NO_ID,
    onChange: (String) -> Unit,
) {
    AndroidView(modifier = Modifier.fillMaxWidth(), factory = { context ->
        EditText(context).apply {
            id = fieldId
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

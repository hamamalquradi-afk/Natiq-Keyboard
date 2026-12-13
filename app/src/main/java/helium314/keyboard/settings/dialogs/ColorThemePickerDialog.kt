// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.common.decodeBase36
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.htmlToAnnotated
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.withHtmlLink
import helium314.keyboard.latin.utils.DeleteButton
import helium314.keyboard.latin.utils.EditButton
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.filePicker
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.screens.SaveThoseColors
import helium314.keyboard.settings.contentTextDirectionStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.EnumMap
import androidx.core.content.edit

private fun NatiqThemeSearch.Category.labelRes(): Int = when (this) {
    NatiqThemeSearch.Category.ALL -> R.string.natiq_theme_category_all
    NatiqThemeSearch.Category.NATURE -> R.string.natiq_theme_category_nature
    NatiqThemeSearch.Category.HERITAGE -> R.string.natiq_theme_category_heritage
    NatiqThemeSearch.Category.MINIMAL -> R.string.natiq_theme_category_minimal
    NatiqThemeSearch.Category.CUSTOM -> R.string.natiq_theme_category_custom
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun ColorThemePickerDialog(
    onDismissRequest: () -> Unit,
    setting: Setting,
    isNight: Boolean,
    default: String
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val b = (LocalContext.current.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()
    if ((b?.value ?: 0) < 0)
        Log.v("irrelevant", "stupid way to trigger recomposition on preference change")

    val defaultColors = KeyboardTheme.getAvailableDefaultColors(prefs, isNight)

    // prefs.all is null in preview only
    val userColors = (prefs.all ?: mapOf(Settings.PREF_USER_COLORS_PREFIX + "usercolor" to "") ).keys.mapNotNull {
        when {
            it.startsWith(Settings.PREF_USER_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_COLORS_PREFIX)
            it.startsWith(Settings.PREF_USER_ALL_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_ALL_COLORS_PREFIX)
            it.startsWith(Settings.PREF_USER_MORE_COLORS_PREFIX) -> it.substringAfter(Settings.PREF_USER_MORE_COLORS_PREFIX)
            else -> null
        }
    }.toSortedSet() // we don't want duplicates, and we want a consistent order
    val selectedColor = prefs.getString(setting.key, default)!!
    if (selectedColor !in defaultColors)
        userColors.add(selectedColor) // there are cases where we have no settings for a user theme

    val searchEnabled = BuildConfig.NATIQ
    var query by remember { mutableStateOf("") }
    var previewTheme by remember { mutableStateOf<String?>(null) }
    var previewMode by remember { mutableStateOf(false) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(NatiqThemeSearch.Category.ALL) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(NatiqThemeSearch.loadFavorites(prefs)) }
    fun updateFavorite(item: String) {
        favorites = NatiqThemeSearch.toggleFavorite(favorites, item)
        NatiqThemeSearch.saveFavorites(prefs, favorites)
    }
    val colors = listOf("") + userColors + defaultColors
    val filtering = query.isNotBlank() || favoritesOnly || category != NatiqThemeSearch.Category.ALL
    val visibleColors = if (!filtering) colors else colors.filter { item ->
        item.isNotEmpty() && (!favoritesOnly || item in favorites) &&
            NatiqThemeSearch.inCategory(category, item, item in userColors && item !in defaultColors) &&
            NatiqThemeSearch.matches(query, item.getStringResourceOrName("theme_name_", ctx), item)
    }
    val state = rememberLazyListState()
    LaunchedEffect(selectedColor, query, favoritesOnly, category) {
        if (filtering) {
            if (visibleColors.isNotEmpty()) state.scrollToItem(0)
        } else {
            val index = colors.indexOf(selectedColor)
            if (index >= 5) state.animateScrollToItem(index, -state.layoutInfo.viewportSize.height / 3)
        }
    }
    var showLoadDialog by remember { mutableStateOf(false) }
    val targetScreen = if (isNight) SettingsDestination.ColorsNight else SettingsDestination.Colors
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        cancelButtonText = stringResource(R.string.dialog_close),
        onConfirmed = { },
        confirmButtonText = null,
        neutralButtonText = stringResource(R.string.load),
        onNeutral = { showLoadDialog = true },
        title = { Text(setting.title) },
        content = {
            CompositionLocalProvider(
                LocalTextStyle provides MaterialTheme.typography.bodyLarge
            ) {
                // The shared dialog provides a Box: keep the list below, not on top of, search.
                Column(
                    modifier = Modifier.semantics { testTagsAsResourceId = searchEnabled },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (searchEnabled) {
                        TextField(
                            value = query,
                            onValueChange = { query = it.take(128) },
                            label = { Text(stringResource(R.string.natiq_theme_search)) },
                            singleLine = true,
                            trailingIcon = if (query.isNotEmpty()) {
                                {
                                    val clear = stringResource(R.string.natiq_theme_search_clear)
                                    IconButton(onClick = { query = "" }) {
                                        Text("×", Modifier.clearAndSetSemantics { contentDescription = clear })
                                    }
                                }
                            } else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = favoritesOnly,
                                onClick = { favoritesOnly = !favoritesOnly },
                                label = { Text(stringResource(R.string.natiq_theme_favorites)) },
                            )
                            FilterChip(
                                selected = previewMode,
                                onClick = { previewMode = !previewMode },
                                modifier = Modifier.testTag("natiq_theme_preview_mode"),
                                label = { Text(stringResource(R.string.natiq_theme_preview)) },
                            )
                            Box {
                                FilterChip(
                                    selected = category != NatiqThemeSearch.Category.ALL,
                                    onClick = { categoryMenuOpen = true },
                                    modifier = Modifier.testTag("natiq_theme_category_filter"),
                                    label = { Text(stringResource(
                                        if (category == NatiqThemeSearch.Category.ALL) R.string.natiq_theme_categories
                                        else category.labelRes()
                                    )) },
                                )
                                DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                                    for (entry in NatiqThemeSearch.Category.entries) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(entry.labelRes())) },
                                            onClick = {
                                                category = entry
                                                categoryMenuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (visibleColors.isEmpty()) {
                        Text(stringResource(R.string.natiq_theme_no_results))
                    } else {
                        LazyColumn(
                            state = state,
                            modifier = Modifier.weight(1f, fill = false),
                        ) {
                            items(visibleColors) { item ->
                                if (item == "") {
                                    AddColorRow(onDismissRequest, userColors, targetScreen, setting.key)
                                } else {
                                    ColorItemRow(
                                        onDismissRequest, item, item == selectedColor, item in userColors,
                                        targetScreen, setting.key, item in favorites,
                                        if (searchEnabled) ({ updateFavorite(item) }) else null,
                                        onDeleted = { if (searchEnabled && item in favorites) updateFavorite(item) },
                                        onPreview = if (previewMode) ({ previewTheme = item }) else null,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
    previewTheme?.let { selected ->
        val palette = remember(selected, isNight, ctx) { KeyboardTheme.getPalettePreview(ctx, selected, isNight) }
        ThreeButtonAlertDialog(
            onDismissRequest = { previewTheme = null },
            title = { Text(stringResource(R.string.natiq_theme_preview_title, selected.getStringResourceOrName("theme_name_", ctx))) },
            content = {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(palette.get(ColorType.MAIN_BACKGROUND)), RoundedCornerShape(8.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (letter in listOf("أ", "ب", "ت", "A", "B", "C")) {
                            Text(
                                letter,
                                color = Color(palette.get(ColorType.KEY_TEXT)),
                                modifier = Modifier
                                    .background(Color(palette.get(ColorType.KEY_BACKGROUND)), RoundedCornerShape(5.dp))
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.natiq_theme_preview_sample),
                        color = Color(palette.get(ColorType.FUNCTIONAL_KEY_TEXT)),
                        modifier = Modifier.fillMaxWidth()
                            .background(Color(palette.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)), RoundedCornerShape(5.dp))
                            .padding(8.dp),
                    )
                }
            },
            confirmButtonText = stringResource(R.string.natiq_theme_apply),
            onConfirmed = {
                prefs.edit { putString(setting.key, selected) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
                onDismissRequest()
            },
        )
    }
    var errorDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val loadFilePicker = filePicker { uri ->
        scope.launch {
            errorDialog = !withContext(Dispatchers.IO) {
                try {
                    val text = ctx.contentResolver.openInputStream(uri)?.use(NatiqThemeImport::readUtf8)
                    text != null && loadColorString(text, prefs)
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
        }
    }
    if (showLoadDialog) {
        ConfirmationDialog(
            onDismissRequest = { showLoadDialog = false },
            title = { Text(stringResource(R.string.load)) },
            content = {
                val link = stringResource(R.string.discussion_section_link).withHtmlLink(Links.CUSTOM_COLORS)
                val text = stringResource(R.string.get_colors_message, link)
                Text(text.htmlToAnnotated())
            },
            onConfirmed = {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/*", "application/octet-stream", "application/json"))
                    .setType("*/*")
                loadFilePicker.launch(intent)
            },
            confirmButtonText = stringResource(R.string.button_load_custom),
            onNeutral = {
                showLoadDialog = false
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cm.primaryClip?.takeIf { it.itemCount > 0 } ?: return@ConfirmationDialog
                val text = clip.getItemAt(0).text
                scope.launch {
                    errorDialog = !withContext(Dispatchers.IO) {
                        val bounded = NatiqThemeImport.fromClipboard(text)
                        bounded != null && loadColorString(bounded, prefs)
                    }
                }
            },
            neutralButtonText = stringResource(R.string.paste)
        )
    }
    if (errorDialog)
        InfoDialog(stringResource(R.string.file_read_error)) { errorDialog = false } // todo: text (not always a file)
}

@Composable
private fun AddColorRow(onDismissRequest: () -> Unit, userColors: Collection<String>, targetScreen: String, prefKey: String) {
    var textValue by remember { mutableStateOf(TextFieldValue()) }
    val prefs = LocalContext.current.prefs()
    val defaultName = KeyboardTheme.getUnusedThemeName(stringResource(R.string.theme_name_user), prefs)
    val textEmpty = textValue.text.isEmpty()
    val currentName = if (textEmpty) defaultName else textValue.text
    val label: @Composable (() -> Unit)? = if (textEmpty) { { Text(defaultName) } } else null
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 10.dp)
    ) {
        Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.add))
        TextField(
            value = textValue,
            onValueChange = { textValue = it },
            modifier = Modifier.weight(1f),
            singleLine = true,
            label = label,
            textStyle = contentTextDirectionStyle,
        )
        EditButton(currentName.isNotBlank() && currentName !in userColors) {
            onDismissRequest()
            prefs.edit { putString(prefKey, currentName) }
            KeyboardTheme.writeUserMoreColors(prefs, currentName, Defaults.PREF_USER_MORE_COLORS) // write sth so theme is stored
            SettingsDestination.navigateTo(targetScreen + currentName)
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        }
    }
}

@Composable
private fun ColorItemRow(
    onDismissRequest: () -> Unit, item: String, isSelected: Boolean, isUser: Boolean, targetScreen: String,
    prefKey: String, isFavorite: Boolean, onFavorite: (() -> Unit)?, onDeleted: () -> Unit,
    onPreview: (() -> Unit)?,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val apply = {
        onDismissRequest()
        prefs.edit { putString(prefKey, item) }
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 6.dp).heightIn(min = 48.dp),
    ) {
        // Keep apply and secondary actions in sibling semantics nodes.
        Row(
            modifier = Modifier.weight(1f).selectable(selected = isSelected, role = Role.RadioButton, onClick = onPreview ?: apply),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = isSelected, onClick = null, modifier = Modifier.padding(end = 6.dp))
            Text(
                text = item.getStringResourceOrName("theme_name_", ctx),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (onFavorite != null) {
            val description = stringResource(
                if (isFavorite) R.string.natiq_theme_unfavorite else R.string.natiq_theme_favorite,
                item.getStringResourceOrName("theme_name_", ctx),
            )
            IconButton(
                onClick = onFavorite,
                modifier = Modifier.testTag(
                    if (isFavorite) "natiq_theme_remove_favorite" else "natiq_theme_add_favorite"
                ),
            ) {
                Icon(
                    painter = painterResource(if (isFavorite) R.drawable.natiq_theme_star else R.drawable.natiq_theme_star_outline),
                    contentDescription = description,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                )
            }
        }
        if (isUser && !item.startsWith(helium314.keyboard.keyboard.STUDIO)) {
            var showDialog by remember { mutableStateOf(false) }
            DeleteButton { showDialog = true }
            EditButton {
                onDismissRequest()
                SettingsDestination.navigateTo(targetScreen + item)
            }
            if (showDialog)
                ConfirmationDialog(
                    onDismissRequest = { showDialog = false },
                    content = { Text(stringResource(R.string.delete_confirmation, item)) },
                    onConfirmed = {
                        showDialog = false
                        prefs.edit {
                            remove(Settings.PREF_USER_COLORS_PREFIX + item)
                            remove(Settings.PREF_USER_ALL_COLORS_PREFIX + item)
                            remove(Settings.PREF_USER_MORE_COLORS_PREFIX + item)
                            if (isSelected) remove(prefKey)
                        }
                        onDeleted()
                        KeyboardSwitcher.getInstance().setThemeNeedsReload()
                    }
                )
        }
    }
}

// returns whether the string was successfully deserialized and stored in prefs
private fun loadColorString(colorString: String, prefs: SharedPreferences): Boolean {
    try {
        val that = Json.decodeFromString<SaveThoseColors>(colorString)
        val themeName = KeyboardTheme.getUnusedThemeName(that.name ?: "imported colors", prefs)
        val colors = that.colors.map { ColorSetting(it.key, it.value.second, it.value.first) }
        KeyboardTheme.writeUserColors(prefs, themeName, colors)
        KeyboardTheme.writeUserMoreColors(prefs, themeName, that.moreColors)
    } catch (_: SerializationException) {
        try {
            val allColorsStringMap = Json.decodeFromString<Map<String, Int>>(colorString)
            val allColors = EnumMap<ColorType, Int>(ColorType::class.java)
            var themeName = "imported colors"
            allColorsStringMap.forEach { (key, value) ->
                try {
                    allColors[ColorType.valueOf(key)] = value
                } catch (_: IllegalArgumentException) {
                    if (value == 0) // hacky way of storing theme name: put it in a key with value 0
                        runCatching { decodeBase36(key) }.getOrNull()?.let { themeName = it }
                }
            }
            themeName = KeyboardTheme.getUnusedThemeName(themeName, prefs)
            KeyboardTheme.writeUserAllColors(prefs, themeName, allColors)
            KeyboardTheme.writeUserMoreColors(prefs, themeName, 2)
        } catch (_: SerializationException) {
            return false
        }
    }
    return true
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        ColorThemePickerDialog(
            onDismissRequest = {},
            setting = Setting(LocalContext.current, "", R.string.settings) {},
            default = "dark",
            isNight = true
        )
    }
}

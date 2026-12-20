// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Intent
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.StudioStyle
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.NatiqVoice
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.DefaultColors
import helium314.keyboard.latin.common.Links
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.screens.*

@Composable
internal fun TestField() {
    // Deliberately ephemeral, including across recreation.
    var test by remember { mutableStateOf("") }
    OutlinedTextField(test, { test = it.take(2048) }, Modifier.fillMaxWidth(),
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(showKeyboardOnFocus=false),
        label = { Text(stringResource(R.string.nx_try_keys)) }, maxLines = 3)
}

@Composable
internal fun ProductHome(go: (String) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val imm = ctx.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (it) revision++ }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
    val enabled = remember(revision) { UncachedInputMethodManagerUtils.isThisImeEnabled(ctx, imm) }
    val current = remember(revision) { enabled && UncachedInputMethodManagerUtils.isThisImeCurrent(ctx, imm) }
    val style = remember(revision) {
        val colors = KeyboardTheme.getColorsForCurrentTheme(ctx)
        (colors as? DefaultColors)?.studio ?: StudioStyle(bg=colors.get(ColorType.MAIN_BACKGROUND),
            key=colors.get(ColorType.KEY_BACKGROUND), text=colors.get(ColorType.KEY_TEXT),
            accent=colors.get(ColorType.ACTION_KEY_BACKGROUND), function=colors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),
            suggestions=colors.get(ColorType.SUGGESTED_WORD), tools=colors.get(ColorType.TOOL_BAR_KEY))
    }
    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NATIQ | ناطق",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.nx_welcome),style=MaterialTheme.typography.bodyMedium)
            }
            FilledTonalIconButton({go(SettingsDestination.Settings)}) { helium314.keyboard.latin.utils.SearchIcon() }
        }
        Card(Modifier.fillMaxWidth().clickable { go("gallery") }) { Frame(style, false, revision) }
        if (current) Text("✓  "+stringResource(R.string.nx_active),color=MaterialTheme.colorScheme.primary)
        else Button(onClick={
            if (enabled) imm.showInputMethodPicker()
            else ctx.startActivity(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS))
        }) { Text(stringResource(if(enabled) R.string.nx_select else R.string.nx_enable)) }
        TestField()
        Text(stringResource(R.string.nx_shortcuts),style=MaterialTheme.typography.titleLarge)
        QuickCards(go)
        Text(stringResource(R.string.nx_mode),style=MaterialTheme.typography.titleMedium)
        val prefs = ctx.prefs()
        var selected by remember { mutableIntStateOf(prefs.getInt("nx_mode",0)) }
        val modes=listOf(stringResource(R.string.nx_system),stringResource(R.string.nx_light),
            stringResource(R.string.nx_dark),"AMOLED","Material You").take(if(android.os.Build.VERSION.SDK_INT>=31)5 else 4)
        modes.indices.chunked(if(androidx.compose.ui.platform.LocalDensity.current.fontScale>1.25f)1 else 2).forEach { group ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                group.forEach { i ->
                    FilterChip(selected==i,{selected=i;prefs.edit().putInt("nx_mode",i).apply()},
                        {Text(modes[i])},modifier=Modifier.weight(1f).heightIn(min=48.dp))
                }
            }
        }
        Text(stringResource(R.string.nr_support),style=MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton({go("developer")},Modifier.weight(1f)) { Text(stringResource(R.string.nx_developer)) }
            TextButton({go(SettingsDestination.About)},Modifier.weight(1f)) { Text(stringResource(R.string.settings_screen_about)) }
        }
        ProjectLinks()
    }
}

@Composable
internal fun ProjectLinks() {
    val context=LocalContext.current
    val root=Links.GITHUB+"/blob/integration/natiq-v1.0-simple-first/"
    Card(Modifier.fillMaxWidth()) {
    listOf(R.string.nx_guide to Links.WIKI_URL,R.string.nx_news to root+"CHANGELOG.md",
        R.string.nx_privacy to root+"PRIVACY.md",R.string.nx_credits to root+"NOTICE.md",
        R.string.nx_issue to Links.COMMUNITY_LINKS).forEach { (title,url) ->
        TextButton({ context.openLink(Intent(Intent.ACTION_VIEW,Uri.parse(url))) },Modifier.fillMaxWidth()) { Text(stringResource(title)) }
    }
    TextButton({ context.openLink(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type="text/plain"
        putExtra(Intent.EXTRA_TEXT,Links.GITHUB)
    },null)) }) { Text(stringResource(R.string.nx_share)) }
    }
    Text("NATIQ "+BuildConfig.VERSION_NAME+" · "+BuildConfig.VERSION_CODE)
    Text("Designed & Developed by Hammam Al-Qaradhi\nهمام القراضي")
}

private fun android.content.Context.openLink(intent:Intent) {
    try { startActivity(intent) } catch (_:android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(this,R.string.natiq_ui_cannot_load_or_validate_resource,android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun DeveloperPage(back:()->Unit) {
    val ctx=LocalContext.current
    SearchSettingsScreen(back,stringResource(R.string.nx_developer),emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("HQ",style=MaterialTheme.typography.displaySmall,color=MaterialTheme.colorScheme.primary)
            listOf(R.string.nx_bio_0,R.string.nx_bio_1,R.string.nx_bio_2,R.string.nx_bio_3,
                R.string.nx_bio_4,R.string.nx_bio_5,R.string.nx_bio_6,R.string.nx_bio_7).forEachIndexed { i,id ->
                Text(stringResource(id),style=when(i){
                    0 -> MaterialTheme.typography.headlineMedium
                    1,4,6 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.bodyLarge
                })
            }
            listOf("mailto:hamamalqurad@gmail.com","tel:775933577","https://github.com/hamamalquradi-afk").forEach { uri ->
                OutlinedButton({ctx.openLink(Intent(when {
                    uri.startsWith("tel:")->Intent.ACTION_DIAL
                    uri.startsWith("mailto:")->Intent.ACTION_SENDTO
                    else->Intent.ACTION_VIEW
                },Uri.parse(uri)))}) { Text(uri.substringAfter(':').removePrefix("//")) }
            }
            Text("Designed & Developed by Hammam Al-Qaradhi\nهمام القراضي")
        }
    }
}

@Composable
internal fun VoicePage(back:()->Unit) = SearchSettingsScreen(back,stringResource(R.string.nx_voice),
    listOf(NatiqVoice.FEEDBACK_HAPTIC,NatiqVoice.FEEDBACK_SOUND))

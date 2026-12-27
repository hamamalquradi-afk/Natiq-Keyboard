// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import helium314.keyboard.latin.clipIndex
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.LanguagePack
import helium314.keyboard.latin.TranslationModels
import helium314.keyboard.latin.NatiqVoice
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.keyboard.artDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Entry(val route:String,val title:Int,val icon:Int,val words:String)
private val destinations=listOf(
    Entry("languages",R.string.language_and_layouts_title,R.drawable.ic_settings_languages,"العربية الإنجليزية لغات languages layout"),
    Entry("appearance",R.string.settings_screen_appearance,R.drawable.ic_settings_appearance,"colors keyboard appearance لون ألوان المظهر"),
    Entry("preferences",R.string.settings_screen_preferences,R.drawable.ic_settings_preferences,"input numbers preferences تفضيلات أرقام"),
    Entry("dimensions",R.string.nx_size,R.drawable.ic_settings_layout,"height width spacing size ارتفاع حجم أبعاد"),
    Entry("gallery",R.string.nx_themes,R.drawable.ic_settings_appearance,"gallery themes ثيمات صور"),
    Entry("personal",R.string.nr_personal,R.drawable.ic_setup_key,"photo custom theme محرر تصميم شخصي"),
    Entry("voice",R.string.nx_voice,R.drawable.ic_settings_default,"dictation voice microphone صوت ميكروفون إملاء"),
    Entry("translate",R.string.nx_translation,R.drawable.ic_dictionary,"translation model offline تنزيل ترجمة نماذج"),
    Entry("text_correction",R.string.settings_screen_correction,R.drawable.ic_settings_correction,"correction spelling prediction تصحيح تنبؤ اقتراحات"),
    Entry("vault",R.string.nx_clipboard,R.drawable.ic_clipboard_pin_rounded,"copy clipboard paste history نسخ حافظة لصق سجل"),
    Entry("toolbar",R.string.settings_screen_toolbar,R.drawable.ic_settings_toolbar,"toolbar shortcuts أدوات اختصارات"),
    Entry("sound",R.string.nr_sound,R.drawable.ic_settings_preferences,"vibration sound صوت اهتزاز"),
    Entry("gestures",R.string.nr_gestures,R.drawable.ic_settings_gesture,"swipe cursor gestures إيماءات سحب مؤشر"),
    Entry("dictionaries",R.string.dictionary_settings_category,R.drawable.ic_dictionary,"dictionary قواميس"),
    Entry("layouts",R.string.settings_screen_secondary_layouts,R.drawable.ic_settings_layout,"secondary layouts تخطيطات"),
    Entry("security",R.string.nr_security,R.drawable.ic_settings_about_license,"privacy permissions incognito خصوصية أمان أذونات"),
    Entry("advanced",R.string.settings_screen_advanced,R.drawable.ic_settings_advanced,"backup restore advanced نسخ احتياطي استعادة متقدم"),
    Entry("diagnostics",R.string.nr_diagnostics,R.drawable.ic_settings_about_log,"diagnostics crashes memory أعطال تشخيص"),
    Entry("developer",R.string.nx_developer,R.drawable.ic_settings_about,"developer مطور"),
    Entry("about",R.string.nr_support,R.drawable.ic_settings_about_community,"legal help licenses about support دعم عن تراخيص")
)

@Composable private fun EntryCard(item:Entry,compact:Boolean,modifier:Modifier,go:(String)->Unit) {
    val context=LocalContext.current
    val colors=MaterialTheme.colorScheme
    Surface(modifier,shape=MaterialTheme.shapes.medium,color=colors.surfaceContainer) {
        val open=Modifier.clickable {
            if(item.route=="translate") context.startActivity(Intent(context,TranslationModels::class.java))
            else go(item.route)
        }.padding(14.dp)
        val symbol:@Composable ()->Unit={
            Surface(shape=RoundedCornerShape(12.dp),color=colors.secondaryContainer) {
                Icon(painterResource(item.icon),null,Modifier.padding(8.dp).size(21.dp),tint=colors.onSecondaryContainer)
            }
        }
        if(compact) Column(open,verticalArrangement=Arrangement.spacedBy(8.dp)) {
            symbol()
            Text(stringResource(item.title),style=MaterialTheme.typography.titleSmall)
            Text(stringResource(when(item.route) {
                "translate"->R.string.mt_models
                "vault"->R.string.natiq_clipboard_manage
                "voice"->R.string.natiq_voice_settings
                "appearance"->R.string.theme_colors
                "dimensions"->R.string.nr_looks
                "languages"->R.string.nr_writing
                "personal"->R.string.natiq_ui_choose_image
                "gallery"->R.string.nx_groups
                "toolbar"->R.string.nr_tools
                else->R.string.dictionary_settings_category
            }),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        } else Row(open,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            symbol()
            Text(stringResource(item.title),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            helium314.keyboard.latin.utils.NextScreenIcon()
        }
    }
}

@Composable internal fun QuickCards(go:(String)->Unit) {
    val count=if(androidx.compose.ui.platform.LocalDensity.current.fontScale>1.35f) 1 else 2
    listOf(7,9,8,10,0,3,6,4,1,5,12,16).chunked(count).forEach { ids ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            ids.forEach { EntryCard(destinations[it],true,Modifier.weight(1f).fillMaxHeight(),go) }
        }
    }
}

@Composable internal fun NatiqHub(back:()->Unit,go:(String)->Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler { if(search.isNotEmpty())search="" else back() }
    val context=LocalContext.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            helium314.keyboard.latin.utils.BackButton { back() }
            Text(stringResource(R.string.ime_settings),style=MaterialTheme.typography.headlineSmall)
        }
        OutlinedTextField(search,{search=it.take(80)},Modifier.fillMaxWidth(),singleLine=true,
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(showKeyboardOnFocus=false),
            label={Text(stringResource(R.string.nr_search))},shape=MaterialTheme.shapes.large)
        key(search.isEmpty()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical=12.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                val matches=destinations.filter { (context.getString(it.title)+" "+it.words).contains(search.trim(),true) }
                matches.forEachIndexed { i,item ->
                    val heading=when(i) { 0->R.string.nr_writing; 3->R.string.nr_looks; 6->R.string.nr_tools; 15->R.string.nr_device; else->null }
                    if(search.isBlank() && heading!=null)
                        Text(stringResource(heading),Modifier.padding(vertical=6.dp),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.titleSmall)
                    EntryCard(item,false,Modifier.fillMaxWidth(),go)
                }
                if(search.isNotBlank()) {
                    val prefs=SettingsActivity.settingsContainer.filter(search)
                    if(prefs.isEmpty() && matches.isEmpty()) Text(stringResource(R.string.nx_empty))
                    prefs.forEach { key(it.key) { it.Preference() } }
                }
            }
        }
    }
}

@Composable internal fun SpecialPage(route:String,back:()->Unit,go:(String)->Unit) {
    val context=LocalContext.current
    val title=destinations.first { it.route==route }.title
    val keys=when(route) {
        "voice"->listOf(NatiqVoice.FEEDBACK_HAPTIC,NatiqVoice.FEEDBACK_SOUND)
        "sound"->listOf(Settings.PREF_SOUND_ON,Settings.PREF_KEYPRESS_SOUND_VOLUME,Settings.PREF_VIBRATE_ON,
            Settings.PREF_VIBRATION_DURATION_SETTINGS,Settings.PREF_VIBRATE_IN_DND_MODE)
        "gestures"->listOf(Settings.PREF_TOOLBAR_SWIPE_DOWN_TO_HIDE,"n7_dismiss",Settings.PREF_SPACE_HORIZONTAL_SWIPE,Settings.PREF_SPACE_VERTICAL_SWIPE,
            Settings.PREF_DELETE_SWIPE,Settings.PREF_TOUCHPAD_SENSITIVITY,Settings.PREF_SPACE_TO_CHANGE_LANG)
        "security"->listOf(Settings.PREF_ALWAYS_INCOGNITO_MODE,SettingsWithoutKey.BACKUP_RESTORE)
        else->listOf(helium314.keyboard.settings.screens.NATIQ_MANAGE_CLIPBOARD,helium314.keyboard.settings.screens.NATIQ_CLIPBOARD_LOCK,
            Settings.PREF_ENABLE_CLIPBOARD_HISTORY,helium314.keyboard.latin.database.NATIQ_RETENTION,"n5_media",
            Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST,Settings.PREF_CLIPBOARD_USE_FILES,Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
    }
    SearchSettingsScreen(back,stringResource(title),emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if(route=="voice") {
                val voicePrefs=context.prefs()
                var mode by remember { mutableIntStateOf(voicePrefs.getInt("n4_voice_mode",1)) }
                var seconds by remember { mutableIntStateOf(voicePrefs.getInt("n4_silence",10)) }
                context.resources.getStringArray(R.array.n4_modes).forEachIndexed { i,label ->
                    Row(Modifier.fillMaxWidth().clickable {
                        mode=i
                        voicePrefs.edit().putInt("n4_voice_mode",i).apply()
                    },verticalAlignment=Alignment.CenterVertically) {
                        RadioButton(mode==i,null,Modifier.padding(12.dp))
                        Text(label)
                    }
                }
                Text(stringResource(R.string.n4_pause))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf(3,5,10,15,30).forEach { n ->
                        FilterChip(seconds==n,{
                            seconds=n
                            voicePrefs.edit().putInt("n4_silence",n).apply()
                        },{Text(n.toString())})
                    }
                }
                Text(stringResource(R.string.natiq_voice_disclosure))
                Button({context.startActivity(Intent(context,SettingsActivity::class.java).putExtra(NatiqVoice.SETTINGS_EXTRA,true))}) {
                    Text(stringResource(R.string.natiq_voice_settings))
                }
            }
            if(route=="vault" && android.os.Build.VERSION.SDK_INT>=26) {
                val index=context.clipIndex()
                var tree by remember { mutableStateOf(index.getString("tree",null)) }
                var problem by remember { mutableStateOf(false) }
                val picker=androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    if(uri!=null) try {
                        val leaf=android.provider.DocumentsContract.getTreeDocumentId(uri).substringAfterLast('/').substringAfterLast(':')
                        require(leaf.lowercase() in setOf("screenshots","screen shots","لقطات الشاشة"))
                        context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        tree=uri.toString()
                        index.edit().putString("tree",tree).putLong("after",System.currentTimeMillis()).apply()
                        problem=false
                    } catch(_:Exception) { problem=true }
                }
                Text(stringResource(R.string.n4_folder_info))
                OutlinedButton({
                    val existing=tree
                    if(existing==null) picker.launch(null)
                    else {
                        index.edit().remove("tree").remove("after").apply()
                        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(existing),Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        tree=null
                    }
                }) { Text(stringResource(if(tree==null)R.string.n4_folder else R.string.n4_disable)) }
                if(problem)Text(stringResource(R.string.n4_folder_error),color=MaterialTheme.colorScheme.error)
            }
            if(route=="security") {
                Text(stringResource(R.string.mt_notice))
                OutlinedButton({context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:"+context.packageName)))}) { Text(stringResource(R.string.nr_permissions)) }
            }
            if(route=="gestures" && JniUtils.sHaveGestureLib)
                OutlinedButton({go(SettingsDestination.GestureTyping)}) { Text(stringResource(R.string.settings_screen_gesture)) }
            keys.forEach { SettingsActivity.settingsContainer[it]?.Preference() }
        }
    }
}

@Composable internal fun Diagnostics(back:()->Unit) {
    val ctx=LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf("") }
    // Framework reason codes only. Never read stack messages, trace streams or logs.
    fun crashes():List<Pair<Long,Int>> {
        if(android.os.Build.VERSION.SDK_INT<30)return emptyList()
        val cleared=ctx.prefs().getLong("nr_clear_time",0L)
        return try {
            (ctx.getSystemService(android.app.ActivityManager::class.java) ?: return emptyList())
                .getHistoricalProcessExitReasons(ctx.packageName,0,20)
                .filter { it.timestamp>cleared && it.reason in listOf(
                    android.app.ApplicationExitInfo.REASON_CRASH,android.app.ApplicationExitInfo.REASON_CRASH_NATIVE,
                    android.app.ApplicationExitInfo.REASON_ANR,android.app.ApplicationExitInfo.REASON_LOW_MEMORY) }
                .map { it.timestamp to it.reason }
        } catch (_:SecurityException) { emptyList() }
    }
    LaunchedEffect(revision) {
        report=withContext(Dispatchers.IO) {
            val memory=android.app.ActivityManager.MemoryInfo()
            (ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(memory)
            val packs=LanguagePack.packs.filter { it.verified(it.folder(ctx)) }.joinToString { it.direction }
            val failure=ctx.prefs().getString("nr_failure",null)
            val error=when(failure) {
                "n4_dns"->R.string.n4_dns
                "n4_timeout"->R.string.n4_timeout
                "n4_tls"->R.string.n4_tls
                "n4_import_error"->R.string.n4_import_error
                "n4_server"->R.string.n4_server
                "n5_partial"->R.string.n5_partial
                "n5_connect"->R.string.n5_connect
                "nr_storage"->R.string.nr_storage
                "nr_engine"->R.string.nr_engine
                "nr_network"->R.string.nr_network
                "nr_hash"->R.string.nr_hash
                "nx_wifi"->R.string.nx_wifi
                else->R.string.mt_failed
            }
            buildString {
                appendLine("NATIQ "+BuildConfig.VERSION_NAME+" · API "+android.os.Build.VERSION.SDK_INT)
                appendLine(android.os.Build.SUPPORTED_ABIS.joinToString())
                appendLine(ctx.getString(R.string.nr_memory)+" · "+memory.availMem/1048576+" MiB")
                appendLine(ctx.getString(R.string.nx_translation)+" · "+LanguagePack.supported(ctx))
                appendLine(ctx.getString(R.string.nr_models)+" · "+packs.ifBlank { "—" })
                appendLine(ctx.getString(R.string.nr_last)+" · "+if(failure==null)"—" else ctx.getString(error))
                appendLine(ctx.getString(R.string.nr_assets)+" · "+artDir(ctx).list().orEmpty().size)
                appendLine(ctx.getString(R.string.nx_themes)+" · "+ctx.prefs().getInt("n6_total",0))
                val recent=crashes()
                appendLine(ctx.getString(R.string.nr_crashes)+" · "+if(android.os.Build.VERSION.SDK_INT<30)"API 30+" else recent.size)
                recent.maxByOrNull { it.first }?.let { appendLine(java.util.Date(it.first).toString()+" · Android #"+it.second) }
            }
        }
    }
    SearchSettingsScreen(back,stringResource(R.string.nr_diagnostics),emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Card { Text(report,Modifier.padding(16.dp),style=MaterialTheme.typography.bodyLarge) }
            Button({ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type="text/plain";putExtra(Intent.EXTRA_TEXT,report)
            },null))},enabled=report.isNotBlank()) { Text(stringResource(R.string.nr_export)) }
            OutlinedButton({
                (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("NATIQ",report))
            },enabled=report.isNotBlank()) { Text(stringResource(R.string.nr_copy)) }
            OutlinedButton({ctx.prefs().edit().remove("n5_pair").putLong("nr_clear_time",System.currentTimeMillis()).remove("nr_failure").apply();revision++}) {
                Text(stringResource(R.string.nr_clear))
            }
        }
    }
}

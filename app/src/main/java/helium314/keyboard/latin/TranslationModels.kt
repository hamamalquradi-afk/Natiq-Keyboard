// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.*

class TranslationModels:ComponentActivity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        setContent {
            helium314.keyboard.latin.utils.Theme() {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    @Composable private fun Screen() {
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            TextButton({finish()}) { Text(stringResource(R.string.mt_close)) }
            Text(stringResource(R.string.mt_models),style=MaterialTheme.typography.headlineSmall)
            if(!LanguagePack.supported(this@TranslationModels)) {
                Text(stringResource(R.string.nr_compat))
            } else {
                Packs()
            }
        }
    }

    @Composable private fun Packs() {
        val preferences=remember { prefs() }
        var wifi by remember { mutableStateOf(preferences.getBoolean("nx_wifi",false)) }
        var query by remember { mutableStateOf("") }
        val transfer = remember { mutableStateOf<Job?>(null) }
        Text(stringResource(R.string.mt_notice))
        Text("Slimt · Mozilla Firefox Translations 2.2 · MPL-2.0")
        Text(stringResource(R.string.nr_compat),style=MaterialTheme.typography.bodySmall)
        var insert by remember { mutableStateOf(preferences.getBoolean("n7_live_insert",false)) }
        FilterChip(insert,{insert=!insert;preferences.edit().putBoolean("n7_live_insert",insert).apply()},
            { Text(stringResource(R.string.n7_live)) })
        var auto by remember { mutableStateOf(preferences.getBoolean("mt_detect",false)) }
        FilterChip(auto,{auto=!auto;preferences.edit().putBoolean("mt_detect",auto).apply()},
            { Text(stringResource(R.string.nr_auto)) })
        OutlinedTextField(query,{query=it.take(48)},label={Text(stringResource(R.string.mt_search))},singleLine=true)
        FilterChip(wifi,{wifi=!wifi;preferences.edit().putBoolean("nx_wifi",wifi).apply()},
            { Text(stringResource(R.string.nx_wifi)) },enabled=transfer.value==null)
        var revision by remember { mutableIntStateOf(0) }
        for(pack in LanguagePack.packs) {
            key(pack.direction,revision) { PackRow(pack,query,wifi,transfer) }
        }
        val scope=rememberCoroutineScope()
        var state by remember { mutableIntStateOf(0) }
        var done by remember { mutableLongStateOf(0L) }
        val bundle=androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { uri ->
            if(uri!=null && uri.scheme=="content" && transfer.value==null) {
                state=R.string.nr_verify
                done=0
                transfer.value=scope.launch(start=CoroutineStart.LAZY) {
                    try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                                LanguagePack.importBundle(this@TranslationModels,input) { done=it }
                            }
                        }
                        state=R.string.mt_ready
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) {
                        state=when(e.message) {
                            "Storage" -> R.string.nr_storage
                            "Engine" -> R.string.nr_engine
                            else -> R.string.n4_import_error
                        }
                    } finally { transfer.value=null;revision++ }
                }.also { it.start() }
            }
        }
        OutlinedButton({bundle.launch(arrayOf("*/*"))},enabled=transfer.value==null) {
            Text(stringResource(R.string.n5_pack)+" · NATIQ-Mozilla-2.2.zip")
        }
        if(state!=0) Text(stringResource(state)+" · "+done+" / "+LanguagePack.packs.sumOf { it.bytes })
    }

    @Composable private fun PackRow(pack:LanguagePack,query:String,wifi:Boolean,transfer:MutableState<Job?>) {
        var active by transfer
        val scope=rememberCoroutineScope()
        val ar=stringResource(R.string.mt_ar)
        val en=stringResource(R.string.mt_en)
        val title=if(pack.direction=="aren") "$ar → $en" else "$en → $ar"
        var ready by remember { mutableStateOf(false) }
        var damaged by remember { mutableStateOf(false) }
        var checked by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableIntStateOf(0) }
        var phase by remember { mutableIntStateOf(R.string.nr_verify) }
        var detail by remember { mutableStateOf("") }
        fun fail(e:Exception) {
            detail=e.message?.takeIf { it.matches(Regex("HTTP [0-9]{3}")) } ?: e.javaClass.simpleName

            error=when {
                e is java.net.ConnectException || e is java.net.NoRouteToHostException -> R.string.n5_connect
                e.message=="Short download" || e.message=="HTTP 416" || e.message=="HTTP 206" -> R.string.n5_partial
                e is java.net.UnknownHostException -> R.string.n4_dns
                e is java.net.SocketTimeoutException -> R.string.n4_timeout
                e is javax.net.ssl.SSLException -> R.string.n4_tls
                e is java.io.EOFException || e is SecurityException || e is IllegalArgumentException -> R.string.n4_import_error
                e.message?.startsWith("HTTP ")==true -> R.string.n4_server
                else -> when(e.message) {
                "Wi-Fi required" -> R.string.nx_wifi
                "Storage" -> R.string.nr_storage
                "Engine" -> R.string.nr_engine
                "Invalid digest" -> R.string.nr_hash
                else -> if(e is java.io.IOException) R.string.nr_network else R.string.mt_failed
            }
            }
            prefs().edit().putString("nr_failure",resources.getResourceEntryName(error)).putString("n5_pair",pack.direction).apply()
        }
        var amount by remember { mutableLongStateOf(0L) }
        suspend fun inspect() = withContext(Dispatchers.IO) {
            val ctx=this@TranslationModels
            ready=false
            try { ready=pack.installed(ctx) }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { fail(e) }
            damaged=!ready && pack.folder(ctx).exists()
            amount=if(ready)pack.bytes else pack.downloaded(ctx)
            checked=true
        }
        LaunchedEffect(pack) {
            try { inspect() } catch(e:CancellationException) { throw e }
            catch(e:Exception) { fail(e);checked=true }
        }
        fun runTransfer(remove:Boolean, local:List<android.net.Uri>?=null) {
            if(active!=null)return
            error=0
            phase=if(local==null)R.string.n5_connecting else R.string.nr_verify
            busy=true
            active=scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        if(remove)pack.erase(this@TranslationModels)
                        else {
                            if(local!=null) {
                                pack.importFiles(this@TranslationModels,local) { amount=it }
                                phase=R.string.nr_verify
                            }
                            pack.install(this@TranslationModels,wifi,{phase=it}) { amount=it;phase=R.string.mt_download }
                        }
                    }
                } catch(e:CancellationException) { throw e }
                catch(e:Exception) { fail(e) }
                finally {
                    withContext(NonCancellable) {
                        try { inspect() } catch(e:Exception) { fail(e) }
                        busy=false
                        active=null
                    }
                }
            }
        }
        val single=androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { uri -> if(uri!=null) runTransfer(false,listOf(uri)) }
        val picker=androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
        ) { uris -> if(uris.isNotEmpty()) runTransfer(false,uris) }
        if(!busy && !"$title ${pack.direction}".contains(query.trim(),true)) return
        Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(title,style=MaterialTheme.typography.titleLarge)
        Text(android.text.format.Formatter.formatFileSize(this@TranslationModels,noBackupFilesDir.usableSpace)+" · "+stringResource(R.string.n5_space))
        val fraction=(amount.toFloat()/pack.bytes).coerceIn(0f,1f)
        if(busy || error!=0) {
            var offset=0L
            val current=pack.files.entries.firstOrNull { offset+=it.value.bytes; amount<offset }
            Text((current?.key.orEmpty())+" · $amount / "+pack.bytes+" B")
        }
        Text("%.1f / %.1f MB · %d%%".format(amount/1e6,pack.bytes/1e6,(fraction*100).toInt()))
        Text(stringResource(when {
            busy || !checked -> phase
            ready -> R.string.mt_ready
            damaged -> R.string.nr_hash
            amount>0 -> R.string.nr_paused
            else -> R.string.nr_missing
        }))
        LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth())

        if(error!=0)Text(stringResource(error)+" · "+pack.direction+" · "+detail,color=MaterialTheme.colorScheme.error)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            if(busy) TextButton({active?.cancel()}) { Text(stringResource(R.string.nx_pause)) }
            else {
                if(!ready) Button({runTransfer(false)},enabled=checked && active==null) {
                    Text(stringResource(if(error!=0)R.string.nx_retry else if(amount>0)R.string.nx_resume else R.string.mt_download))
                }
                if(ready || damaged || amount>0 || error!=0) TextButton({confirm=true},enabled=active==null) {
                    Text(stringResource(if(ready)R.string.mt_delete else R.string.nx_discard))
                }
                if(ready)TextButton({runTransfer(false)},enabled=active==null) { Text(stringResource(R.string.mt_check)) }
            }
        }
        if(!ready && !busy) {
            OutlinedButton({single.launch(arrayOf("*/*"))},enabled=checked && active==null) {
                Text(stringResource(R.string.n5_pack)+" · "+pack.direction+".natiq")
            }
            var show by remember { mutableStateOf(false) }
            TextButton({show=!show}) { Text(stringResource(R.string.n4_local)) }
            if(show) {
                Text(stringResource(R.string.n4_instructions))
                pack.files.forEach { (name,file) ->
                    TextButton({
                        try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(file.url().toString()))) }
                        catch(_:android.content.ActivityNotFoundException) { error=R.string.nr_network }
                    }) { Text("Mozilla · $name · ${file.bytes} B") }
                }
                OutlinedButton({picker.launch(arrayOf("*/*"))},enabled=checked && active==null) {
                    Text(stringResource(R.string.n4_pick))
                }
            }
        }
        } }
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(title)},
            confirmButton={TextButton({confirm=false;runTransfer(true)}) {Text(stringResource(R.string.mt_delete))}},
            dismissButton={TextButton({confirm=false}) {Text(stringResource(R.string.mt_cancel))}})
    }
}

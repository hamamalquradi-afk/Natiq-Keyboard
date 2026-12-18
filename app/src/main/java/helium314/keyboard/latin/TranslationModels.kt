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
            MaterialTheme(colorScheme=if(isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    @Composable private fun Screen() {
        val preferences=remember { prefs() }
        var wifi by remember { mutableStateOf(preferences.getBoolean("nx_wifi",false)) }
        var query by remember { mutableStateOf("") }
        var active by remember { mutableStateOf<Job?>(null) }
        val scope=rememberCoroutineScope()
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            TextButton({finish()}) { Text(stringResource(R.string.mt_close)) }
            Text(stringResource(R.string.mt_models),style=MaterialTheme.typography.headlineSmall)
            if(!LanguagePack.supported(this@TranslationModels)) {
                Text(stringResource(R.string.nx_blocked))
                return@Column
            }
            Text(stringResource(R.string.mt_notice))
            Text("Slimt · Mozilla Firefox Translations 2.2 · MPL-2.0")
            OutlinedTextField(query,{query=it.take(48)},label={Text(stringResource(R.string.mt_search))},singleLine=true)
            FilterChip(wifi,{wifi=!wifi;preferences.edit().putBoolean("nx_wifi",wifi).apply()},
                { Text(stringResource(R.string.nx_wifi)) },enabled=active==null)
            LanguagePack.packs.forEach { pack ->
                key(pack.direction) {
                    val ar=stringResource(R.string.mt_ar)
                    val en=stringResource(R.string.mt_en)
                    val title=if(pack.direction=="aren") "$ar → $en" else "$en → $ar"
                    var ready by remember { mutableStateOf(false) }
                    var checked by remember { mutableStateOf(false) }
                    var confirm by remember { mutableStateOf(false) }
                    var busy by remember { mutableStateOf(false) }
                    var failed by remember { mutableStateOf(false) }
                    var amount by remember { mutableLongStateOf(0L) }
                    suspend fun inspect() = withContext(Dispatchers.IO) {
                        val ctx=this@TranslationModels
                        ready=pack.verified(pack.folder(ctx))
                        amount=if(ready)pack.bytes else pack.downloaded(ctx)
                        checked=true
                    }
                    LaunchedEffect(pack) { inspect() }
                    fun runTransfer(remove:Boolean) {
                        if(active!=null)return
                        failed=false
                        busy=true
                        active=scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    if(remove)pack.erase(this@TranslationModels)
                                    else pack.install(this@TranslationModels,wifi) { amount=it }
                                }
                            } catch(e:CancellationException) { throw e }
                            catch(_:Exception) { failed=true }
                            finally {
                                withContext(NonCancellable) {
                                    try { inspect() } catch(_:Exception) { failed=true }
                                    busy=false
                                    active=null
                                }
                            }
                        }
                    }
                    if(!busy && !"$title ${pack.direction}".contains(query.trim(),true))return@key
                    HorizontalDivider()
                    Text(title,style=MaterialTheme.typography.titleLarge)
                    Text("$amount / ${pack.bytes} B")
                    if(!checked || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(ready)Text(stringResource(R.string.mt_ready))
                    if(failed)Text(stringResource(R.string.mt_failed),color=MaterialTheme.colorScheme.error)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        if(busy) TextButton({active?.cancel()}) { Text(stringResource(R.string.nx_pause)) }
                        else {
                            if(!ready) Button({runTransfer(false)},enabled=checked && active==null) {
                                Text(stringResource(if(failed)R.string.nx_retry else if(amount>0)R.string.nx_resume else R.string.mt_download))
                            }
                            if(ready || amount>0 || failed) TextButton({confirm=true},enabled=active==null) {
                                Text(stringResource(if(ready)R.string.mt_delete else R.string.nx_discard))
                            }
                            if(ready)TextButton({scope.launch { inspect() }},enabled=active==null) { Text(stringResource(R.string.mt_check)) }
                        }
                    }
                    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(title)},
                        confirmButton={TextButton({confirm=false;runTransfer(true)}) {Text(stringResource(R.string.mt_delete))}},
                        dismissButton={TextButton({confirm=false}) {Text(stringResource(R.string.mt_cancel))}})
                }
            }
        }
    }
}

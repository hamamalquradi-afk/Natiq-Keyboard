// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.preferences.Preference

@Composable internal fun QuickPreference() {
    var open by remember { mutableStateOf(false) }
    Preference(name=stringResource(R.string.n5_shortcuts),onClick={open=true}) {}
    if(!open)return
    val prefs=LocalContext.current.prefs()
    var values by remember { mutableStateOf(prefs.all) }
    var selected by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var auto by remember { mutableStateOf(false) }
    val token=key.trim().lowercase()
    val duplicate=token!=selected && "n5_text_"+token in values
    fun reset() {
        values=prefs.all
        selected=""
        key=""
        text=""
        auto=false
    }
    AlertDialog(onDismissRequest={open=false},properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        title={Text(stringResource(R.string.n5_shortcuts))},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(key,{key=it.take(32)},singleLine=true,isError=duplicate,label={Text(stringResource(R.string.n5_key))})
            OutlinedTextField(text,{if(it.length<=1024)text=it},maxLines=5,label={Text(stringResource(R.string.n5_value))})
            Row { Checkbox(auto,{auto=it});Text(stringResource(R.string.n5_auto)) }
            Row {
                Button({
                    prefs.edit().remove("n5_text_"+selected).remove("n5_auto_"+selected)
                        .putString("n5_text_"+token,text).putBoolean("n5_auto_"+token,auto).apply()
                    reset()
                },enabled=!duplicate && token.isNotBlank() && token.all { it.isLetter() } && text.isNotBlank()) {
                    Text(stringResource(R.string.natiq_clipboard_save))
                }
                if(selected.isNotEmpty()) TextButton({
                    prefs.edit().remove("n5_text_"+selected).remove("n5_auto_"+selected).apply()
                    reset()
                }) { Text(stringResource(R.string.mt_delete)) }
            }
            OutlinedTextField(query,{query=it},singleLine=true,label={Text(stringResource(R.string.n5_search))})
            values.keys.filter { it.startsWith("n5_text_") }.sorted().forEach {
                val name=it.removePrefix("n5_text_")
                val full=values[it] as? String ?: return@forEach
                if(name.contains(query,true) || full.contains(query,true))
                    TextButton({selected=name;key=name;text=full;auto=values["n5_auto_"+name]==true}) { Text(name+" · "+full.take(60)) }
            }
            val learning = values["n6_pairs"] == true
            FilterChip(learning,{
                prefs.edit().putBoolean("n6_pairs",!learning).apply()
                values=prefs.all
            },{Text(stringResource(R.string.n6_pairs))})
            val history=(values["n6_history"] as? String).orEmpty().lines().filter { it.isNotBlank() }
            history.distinct().filter { it.contains(query,true) }.take(12).forEach { pair ->
                TextButton({
                    prefs.edit().putString("n7_triples",prefs.getString("n7_triples","").orEmpty().lines()
                        .filterNot { it.startsWith("$pair ") || it.endsWith(" $pair") }.joinToString("\n")).putString("n6_history",history.filterNot { it==pair }.joinToString("\n")).apply()
                    values=prefs.all
                }) { Text("× "+pair) }
            }
            if("n5_chosen" in values || history.isNotEmpty()) TextButton({
                prefs.edit().remove("n5_chosen").remove("n6_history").remove("n7_triples").apply()
                values=prefs.all
            }) { Text(stringResource(R.string.n5_forget)) }
            val blocked=values["n5_muted"] as? Set<*>
            blocked?.filterIsInstance<String>()?.sorted()?.forEach { word ->
                TextButton({
                    prefs.edit().putStringSet("n5_muted",blocked.filterIsInstance<String>().toSet()-word).apply()
                    values=prefs.all
                }) { Text("↶ "+word) }
            }
        }},
        confirmButton={TextButton({open=false}) { Text(stringResource(R.string.mt_close)) }})
}

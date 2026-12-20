// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import helium314.keyboard.latin.R
import android.graphics.Bitmap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import android.graphics.BitmapFactory
import android.graphics.Color as Ink
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.GridItemSpan
import helium314.keyboard.settings.TestField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import helium314.keyboard.keyboard.*
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.NatiqThemeSearch
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.settings.preferences.stageBackgroundImage
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private data class Tile(val id: String, val title: String, val source: GalleryItem? = null, val built: StudioStyle? = null)

@Composable
internal fun GalleryPreference(title: String) {
    var open by remember { mutableStateOf(false) }
    Preference(name=title,onClick={open=true})
    if (open) Dialog({open=false},DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { Gallery(title) { open=false } }
    }
}

@Composable
internal fun Gallery(title: String, create:Boolean=false, close: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val scope = rememberCoroutineScope()
    val ar = ctx.resources.configuration.locale.language == "ar"
    var index by remember { mutableStateOf(emptyList<String>()) }
    var wifi by remember { mutableStateOf(prefs.getBoolean("nx_wifi",false)) }
    var quality by remember { mutableIntStateOf(prefs.getInt("nx_motion",1)) }
    suspend fun readIndex(refresh:Boolean):List<String> = withContext(Dispatchers.IO) {
        val legacy=NatiqIndex.local(ctx,ctx.assets.open("natiq-gallery.tsv").bufferedReader().use { it.readLines() })
        try { PlateCatalog.load(ctx,legacy,refresh,wifi) }
        catch(e:Exception) {
            if(refresh || e is CancellationException) throw e
            PlateCatalog.load(ctx,legacy,bundledOnly=true)
        }
    }
    var retry by remember { mutableIntStateOf(0) }
    var degraded by remember { mutableStateOf(false) }
    LaunchedEffect(ctx,retry) {
        try {
            val loaded=readIndex(false)
            index=loaded
            degraded=loaded.size<988
        } catch (cancel:CancellationException) { throw cancel }
          catch (_:Exception) { degraded=true }
    }
    val collection = remember(ar) { StudioCollection.names.indices.map { i ->
        val style = StudioCollection.style(i, ar)
        Tile("plate_$i", style.name, built=style)
    } + FieldPlates.en.indices.map { i ->
        val style = FieldPlates.style(i,ar)
        Tile("field_$i",style.name,built=style)
    } }
    var pickPhoto by remember { mutableStateOf(false) }
    var categories by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var previewLang by remember { mutableIntStateOf(if (ar) 1 else 2) }
    val catalog by produceState<List<Tile>>(emptyList(),index,ar) {
        val raw=index
        value=withContext(Dispatchers.Default) {
            raw.mapNotNull { line ->
                try {
                    val item=GalleryItem(line)
                    val style=item.style(ar).checked()
                    Tile("gallery_"+item.id,style.name,item)
                } catch (_:Exception) { null }
            }.distinctBy { it.id }
        }
        if(raw.isNotEmpty()) prefs.edit {
            putInt("nr_catalog",value.size+22) // preserve the original catalog integrity counter
            putInt("n6_total",value.size+collection.size+KeyboardTheme.natiqBundledPaletteIds.size)
        }
    }
    var refreshPrompt by remember { mutableStateOf(false) }
    val catalogHashes = remember(catalog) { catalog.mapNotNull { it.source?.hash }.toSet() }
    fun discardUnusedPhoto(hash: String) {
        if (hash.isEmpty() || hash in catalogHashes) return
        if (prefs.all.keys.none { it.startsWith(STUDIO) && studioStyle(ctx,it)?.art == hash }) {
            File(artDir(ctx),hash).delete()
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    val local by produceState<Set<String>>(emptySet(),revision) {
        value=withContext(Dispatchers.IO) { artDir(ctx).list().orEmpty().toSet() }
    }
    val personal by produceState<List<Tile>>(emptyList(),revision) {
        value=withContext(Dispatchers.IO) {
            prefs.all.keys.filter { it.startsWith(STUDIO+"user_") }
                .mapNotNull { id -> studioStyle(ctx,id)?.let { Tile(id,it.name,built=it) } }.sortedBy { it.title }
        }
    }
    val bundled = remember { KeyboardTheme.natiqBundledPaletteIds.map { Tile(it,it.getStringResourceOrName("theme_name_",ctx)) } }
    var favorites by remember { mutableStateOf(NatiqThemeSearch.loadFavorites(prefs)) }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var cat by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Tile?>(null) }
    var draft by remember { mutableStateOf<StudioStyle?>(null) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(create) {
        if(create) { chosen=Tile("","");draft=StudioStyle();editing=true }
    }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun report() = Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_cannot_load_or_validate_resource),Toast.LENGTH_LONG).show()
    var shareAfterExport by remember { mutableStateOf(false) }
    var exportStyle by remember { mutableStateOf<StudioStyle?>(null) }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val style=exportStyle
        exportStyle=null
        if(uri!=null && style!=null) {
            busy=true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { exportTheme(ctx,style,it) }
                    }
                    if(shareAfterExport) {
                        val intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type="application/octet-stream"
                            putExtra(android.content.Intent.EXTRA_STREAM,uri)
                            clipData=android.content.ClipData.newRawUri("NATIQ",uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(android.content.Intent.createChooser(intent,null))
                    }
                } catch (_:Exception) { report() } finally { busy=false }
            }
        }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) {
            busy=true
            scope.launch {
                try {
                    val style=withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use { importTheme(ctx,it) }
                    }
                    chosen=Tile("","")
                    draft=style
                    editing=true
                    revision++
                } catch (_:Exception) { report() } finally { busy=false }
            }
        }
    }
    fun applyStyle(id: String, style: StudioStyle?) {
        prefs.edit {
            if (style != null) {
                putString(id,Json.encodeToString(style.checked()))
                putBoolean(Settings.PREF_THEME_KEY_BORDERS,style.borders)
            }
            putString(Settings.PREF_THEME_COLORS,id)
            putString(Settings.PREF_THEME_COLORS_NIGHT,id)
        }
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
        close()
    }
    fun appearance(tile: Tile): StudioStyle? {
        val item=tile.source
        return when {
            tile.built!=null -> tile.built
            item!=null -> item.style(ar)
            tile.id.startsWith(STUDIO) -> studioStyle(ctx,tile.id)
            else -> KeyboardTheme.getPalettePreview(ctx,tile.id,false).let {
                StudioStyle(tile.title,bg=it.get(ColorType.MAIN_BACKGROUND),key=it.get(ColorType.KEY_BACKGROUND),
                    function=it.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),accent=it.get(ColorType.ACTION_KEY_BACKGROUND),
                    text=it.get(ColorType.KEY_TEXT),suggestions=it.get(ColorType.SUGGESTED_WORD),tools=it.get(ColorType.TOOL_BAR_KEY),opacity=100)
            }
        }
    }
    fun select(tile: Tile) {
        draft=appearance(tile)
        if (draft==null) return report()
        chosen=tile
        editing=false
    }
    val tile=chosen
    val d=draft
    if (tile!=null && d!=null) {
        // A cancelled import or replaced draft should not retain a private photo.
        DisposableEffect(d.art) { onDispose { discardUnusedPhoto(d.art) } }
        val remote=tile.source
        var download by remember(tile) { mutableStateOf<Job?>(null) }
        var transferred by remember(tile) { mutableLongStateOf(0L) }
        var failure by remember(tile) { mutableStateOf(false) }
        var sampleText by remember(tile) { mutableStateOf("") }
        var networkFrame by remember(tile) { mutableStateOf(false) }
        LaunchedEffect(tile) {
            if(remote!=null) transferred=withContext(Dispatchers.IO) { ContentTransfer.partial(ctx,remote.hash).length() }
        }
        val saved=tile.id.startsWith(STUDIO+"user_")
        val image=androidx.compose.runtime.key(d.art,revision) { produceState<Bitmap?>(null) {
            value=null
            value=withContext(Dispatchers.IO) { readArt(ctx,d.art) }
        }.value }
        val ready=d.art.isEmpty() || image!=null
        val newId=STUDIO+"user_"
        val readable=d.readable()
        val active=listOf(Settings.PREF_THEME_COLORS,Settings.PREF_THEME_COLORS_NIGHT)
            .mapNotNull { prefs.getString(it,null) }
        val inUse = if (saved) tile.id in active else (active+personal.map { it.id }).any {
            studioStyle(ctx,it)?.art==d.art
        }
        val back = { pickPhoto=false; confirmDelete=false; chosen=null; draft=null; revision++ ; if(create)close(); Unit }
        androidx.activity.compose.BackHandler { if (!busy) back() }
        Column(Modifier.safeDrawingPadding().imePadding().padding(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(enabled=!busy,onClick=back) { Text(ctx.getString(R.string.natiq_ui_cancel)) }
                Text(d.name,Modifier.weight(1f),maxLines=1)
                TextButton(onClick={
                    favorites=NatiqThemeSearch.toggleFavorite(favorites,tile.id)
                    NatiqThemeSearch.saveFavorites(prefs,favorites)
                },enabled=tile.id.isNotEmpty()) { Text(if(tile.id in favorites) "★" else "☆",fontSize=24.sp,modifier=Modifier.semantics { contentDescription=ctx.getString(R.string.natiq_ui_favorites) }) }
            }
            if (ready) Sample(d,image,language=previewLang,onKey={sampleText=(sampleText+it).takeLast(256)}) else if (remote!=null) Frame(d,false,revision,remote,networkFrame,wifi,previewLang) else Text(ctx.getString(R.string.natiq_ui_image_unavailable_choose_a_replacement))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Choices(listOf("ع · A","العربية","English"),previewLang) { previewLang=it }
                if (!editing) {
                    if(ready) OutlinedTextField(sampleText,{ sampleText=it.take(256) }, Modifier.fillMaxWidth(),
                        label={Text(ctx.getString(R.string.nx_test_preview))},maxLines=2)
                    else Text(ctx.getString(R.string.nx_sample))
                }
                if (!editing && !saved) Text("NATIQ · GPL-3.0-only · "+(remote?.let { "${it.bytes} B · GitHub" } ?: ctx.getString(R.string.natiq_ui_bundled)))
                if (busy) LinearProgressIndicator()
                if (!ready && remote!=null) {
                    Text(ctx.getString(R.string.natiq_ui_download_from_github_on_request_the_request_))
                    if(remote.plate && remote.fields[24].toInt() !in 110000..111199)
                        TextButton({networkFrame=true}) { Text(ctx.getString(R.string.nx_thumb)+" "+remote.fields[14]+" B") }
                    Text("$transferred / ${remote.bytes} B")
                    if(failure) Text(ctx.getString(R.string.nx_retry),color=MaterialTheme.colorScheme.error)
                    if(download!=null) {
                        TextButton({download?.cancel()}) {Text(ctx.getString(R.string.nx_pause))}
                    } else Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Button(enabled=!busy,onClick={
                            busy=true
                            failure=false
                            download=scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { remote.download(ctx,wifi) { transferred=it } }
                                    revision++
                                } catch (e:CancellationException) { throw e }
                                catch (_:Exception) { failure=true }
                                finally { busy=false;download=null }
                            }
                        }) { Text(ctx.getString(if(transferred>0) R.string.nx_resume else R.string.natiq_ui_download_and_preview)) }
                        if(transferred>0) TextButton({ContentTransfer.discard(ctx,remote.hash);transferred=0;failure=false}) {
                            Text(ctx.getString(R.string.nx_discard))
                        }
                    }
                }
                if (ready && !editing) {
                    if(!readable && (saved || remote!=null)) Text(ctx.getString(R.string.natiq_ui_increase_letter_contrast_in_the_editor))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Button(enabled=readable || (!saved && remote==null),onClick={ when {
                            saved -> applyStyle(tile.id,d)
                            remote!=null || tile.built!=null -> applyStyle(STUDIO+tile.id,d)
                            else -> applyStyle(tile.id,null)
                        } }) { Text(ctx.getString(R.string.natiq_ui_apply)) }
                        TextButton(onClick={editing=true}) { Text(if(saved)ctx.getString(R.string.natiq_ui_edit) else ctx.getString(R.string.natiq_ui_customize)) }
                        if (saved) TextButton(onClick={
                            chosen=Tile("",""); draft=d.copy(name=d.name.take(70)+" +"); editing=true
                        }) { Text(ctx.getString(R.string.natiq_ui_duplicate)) }
                    }
                }
                if (!editing && ready) {
                    Text(ctx.getString(R.string.natiq_ui_includes_the_image_and_palette_only_share_ar),style=MaterialTheme.typography.bodySmall)
                    Row {
                        for (share in listOf(false,true)) TextButton(enabled=!busy,onClick={
                            shareAfterExport=share
                            exportStyle=d
                            exporter.launch("NATIQ.natiqtheme")
                        }) { Text(if(share)ctx.getString(R.string.natiq_ui_save_and_share) else ctx.getString(R.string.natiq_ui_export)) }
                    }
                }
                if (!editing && (saved || remote!=null && remote.hash in local)) {
                    TextButton(enabled=!inUse && !busy,onClick={confirmDelete=true}) {
                        Text(if(inUse)ctx.getString(R.string.natiq_ui_in_use) else ctx.getString(R.string.natiq_ui_delete))
                    }
                    if (confirmDelete) AlertDialog(onDismissRequest={confirmDelete=false},
                        title={Text(ctx.getString(R.string.natiq_ui_confirm_deletion))},text={Text(d.name)},
                        confirmButton={TextButton(onClick={
                            confirmDelete=false
                            if (saved) {
                                prefs.edit { remove(tile.id) }
                                favorites=favorites-tile.id
                                NatiqThemeSearch.saveFavorites(prefs,favorites)
                                discardUnusedPhoto(d.art)
                            } else if (remote!=null) {
                                File(artDir(ctx),remote.hash).delete()
                                prefs.edit { remove(STUDIO+tile.id) }
                            }
                            back()
                        }) { Text(ctx.getString(R.string.natiq_ui_delete)) }})
                }
                if (!ready && remote==null && !editing) TextButton(onClick={editing=true}) {
                    Text(ctx.getString(R.string.natiq_ui_edit))
                }
                if (editing) Editor(d,{draft=it},pickPhoto,{pickPhoto=false}) { style,apply ->
                    val id=if(saved)tile.id else newId+UUID.randomUUID()
                    val previous = if (saved) studioStyle(ctx,id)?.art else null
                    if (apply) applyStyle(id,style) else {
                        prefs.edit { putString(id,Json.encodeToString(style.checked())) }
                        if (id in active) KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        back()
                    }
                    if (previous != null && previous != style.art) discardUnusedPhoto(previous)
                }
            }
        }
        return
    }
    val options=listOf(ctx.getString(R.string.natiq_ui_all),ctx.getString(R.string.natiq_ui_static),ctx.getString(R.string.natiq_ui_animated),ctx.getString(R.string.natiq_ui_favorites),
        ctx.getString(R.string.natiq_ui_downloaded),ctx.getString(R.string.natiq_ui_personal),ctx.getString(R.string.natiq_ui_bundled),ctx.getString(R.string.natiq_ui_newest),
        ctx.getString(R.string.natiq_ui_popular_editor_picks))
    val rows=remember(query,filter,cat,revision,favorites,catalog,personal,local) {
        val exact=query.trim().takeIf { it.matches(Regex("d[0-9]{2}-[0-9]{2}-[0-9]{3}")) }
        (collection+personal+bundled+catalog).filter {
            val item=it.source
            val motion=(item?.motion ?: it.built?.effect ?: (if(it.id.startsWith(STUDIO))studioStyle(ctx,it.id)?.effect else null) ?: 0)>0
            (cat.isEmpty() || item?.fields?.get(1)==cat) &&
                (if(exact!=null)
                    item?.id==exact else NatiqThemeSearch.matches(query,it.title,item?.fields?.take(5)?.joinToString(" ") ?: it.id)) &&
                when(filter) {
                    1 -> !motion
                    2 -> motion
                    3 -> it.id in favorites
                    4 -> item?.hash in local
                    5 -> it in personal
                    6 -> it in bundled || it in collection
                    7 -> item!=null || it in collection
                    8 -> it in collection || item!=null && item.id in editorPicks
                    else -> true
                }
        }.let { matches ->
            if (filter==7) matches.sortedByDescending { if(it.built!=null)"9999" else it.source?.fields?.getOrNull(12) ?: "2026-12-13" }
            else matches
        }
    }
    if (refreshPrompt) AlertDialog(onDismissRequest={ refreshPrompt=false },
        text={Text(ctx.getString(R.string.natiq_ui_fetch_the_index_only_from_github_the_server_))},
        dismissButton={TextButton({refreshPrompt=false}) { Text(ctx.getString(R.string.natiq_ui_cancel)) }},
        confirmButton={TextButton({
            refreshPrompt=false
            busy=true
            scope.launch {
                try {
                    val before=index.size
                    val next=readIndex(true)
                    check(next.size>=before)
                    index=next
                    Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_new_themes)+" "+(index.size-before),Toast.LENGTH_SHORT).show()
                } catch(_:Exception) { report() } finally { busy=false }
            }
        }) { Text(ctx.getString(R.string.natiq_ui_refresh)) }})
    Column(Modifier.safeDrawingPadding().imePadding().padding(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary)
            TextButton(enabled=!busy,onClick={importer.launch(arrayOf("*/*"))}) { Text(ctx.getString(R.string.natiq_ui_import)) }
            val focus=androidx.compose.ui.platform.LocalFocusManager.current
            val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            TextButton(onClick={
                focus.clearFocus(force=true)
                keyboard?.hide()
                close()
            }) { Text(ctx.getString(R.string.natiq_ui_close)) }
        }
        val groups=remember(catalog) { catalog.map { it.source!!.fields }.distinctBy { it[1] } }
        val browse = filter==0 && query.isBlank() && cat.isEmpty()
        val sections=remember(rows,browse,ar) {
            if (!browse) mapOf("" to rows) else rows.groupBy { tile ->
                tile.source?.fields?.get(if(ar)2 else 1) ?: ctx.getString(when {
                    tile in collection -> R.string.nx_collection
                    tile.id.startsWith(STUDIO) -> R.string.natiq_ui_personal
                    else -> R.string.natiq_ui_bundled
                })
            }
        }
        OutlinedTextField(query,{query=it.take(100)},Modifier.fillMaxWidth(),singleLine=true,
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(showKeyboardOnFocus=false),label={Text(ctx.getString(R.string.natiq_ui_search)+" · "+rows.size)})
        if(busy || (catalog.isEmpty() && !degraded)) LinearProgressIndicator()
        if(degraded || (catalog.isNotEmpty() && catalog.size!=index.size)) TextButton({retry++}) {
            Text(ctx.getString(R.string.natiq_ui_cannot_load_or_validate_resource)+" · "+ctx.getString(R.string.nx_retry))
        }
        Choices(options,filter) { filter=it }
        if (categories || cat.isNotEmpty()) Choices(listOf(ctx.getString(R.string.nx_groups))+groups.map { it[if(ar)2 else 1] },groups.indexOfFirst { it[1]==cat }+1) {
            cat=groups.getOrNull(it-1)?.get(1).orEmpty()
            categories=cat.isNotEmpty()
        }
        key(filter,cat,query) {
            LazyVerticalGrid(columns=GridCells.Adaptive(148.dp),
                horizontalArrangement=Arrangement.spacedBy(10.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(query.isBlank()) item(span={GridItemSpan(maxLineSpan)}) {
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf(R.string.natiq_ui_choose_image,R.string.nx_personal,R.string.nx_groups).forEachIndexed { i,id ->
                            FilledTonalButton({
                                if(i==2) { cat=""; categories=!categories }
                                else { pickPhoto=i==0; chosen=Tile("","");draft=StudioStyle();editing=true }
                            },Modifier.weight(1f),contentPadding=PaddingValues(6.dp)) {
                                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                    Text(listOf("▧","✎","▦")[i],fontSize=25.sp)
                                    Text(ctx.getString(id),style=MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                if(query.isBlank()) item(span={GridItemSpan(maxLineSpan)}) {
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        TextButton(enabled=!busy && index.isNotEmpty(),onClick={refreshPrompt=true}) { Text(ctx.getString(R.string.natiq_ui_refresh_index)) }
                        FilterChip(wifi,{wifi=!wifi;prefs.edit {putBoolean("nx_wifi",wifi)}},{Text(ctx.getString(R.string.nx_wifi))})
                    }
                }
                if(query.isBlank()) item(span={GridItemSpan(maxLineSpan)}) {
                        Choices(listOf(ctx.getString(R.string.nx_off),ctx.getString(R.string.nx_auto),ctx.getString(R.string.nx_eco)),quality) {
                            quality=it
                            prefs.edit { putInt("nx_motion",it) }
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        }
                }
                if(rows.isEmpty()) item(span={GridItemSpan(maxLineSpan)}) { Text(ctx.getString(R.string.nx_empty)) }
                sections.forEach { (heading,tiles) ->
                    if(heading.isNotBlank()) item(span={GridItemSpan(maxLineSpan)}) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text(heading,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                            tiles.first().source?.let { first ->
                                TextButton({cat=first.fields[1]}) { Text(ctx.getString(R.string.nx_more)) }
                            }
                        }
                    }
                items(if(browse && tiles.firstOrNull()?.source!=null) tiles.take(4) else tiles,key={it.id}) { row ->
                    val src=row.source
                    val style=remember(row,revision,ar) { appearance(row) }
                    Card(Modifier.fillMaxWidth().clickable { select(row) },colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainer)) {
                        if(style!=null) Frame(style,true,revision,src)
                        else Text(ctx.getString(R.string.natiq_ui_preview_unavailable))
                        Column(Modifier.padding(10.dp)) {
                            Text((if(row.id in favorites) "★ " else "")+row.title,
                                style=MaterialTheme.typography.bodyMedium)
                            val kind=if((style?.effect ?: 0)>0) ctx.getString(R.string.natiq_ui_animated_alt) else ctx.getString(R.string.natiq_ui_static_alt)
                            val state=when {
                                row.id.startsWith(STUDIO) -> ctx.getString(R.string.natiq_ui_personal_alt)
                                src==null -> ctx.getString(R.string.natiq_ui_bundled_alt)
                                src.hash in local -> ctx.getString(R.string.natiq_ui_downloaded_alt)
                                else -> ctx.getString(R.string.natiq_ui_available)
                            }
                            Text(kind+" · "+state,style=MaterialTheme.typography.bodySmall)
                            if(src!=null && src.hash !in local) TextButton(onClick={select(row)}) {
                                Text("↓  "+src.bytes+" B")
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun Choices(labels: List<String>, selected: Int, choose: (Int)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i,label -> FilterChip(i==selected,{choose(i)},{Text(label)}) }
    }
}

@Composable
internal fun Frame(style: StudioStyle, compact: Boolean, revision: Int, source:GalleryItem?=null,
                   fetch:Boolean=false,wifi:Boolean=false,language:Int=0) {
    val ctx=LocalContext.current
    val hash=style.art
    val still=remember(style,compact) { if(compact)style.copy(effect=0) else style }
    if(hash.isEmpty()) return Sample(still,null,compact,language)
    key(hash,revision,fetch) {
        var complete by remember { mutableStateOf(false) }
        val image by produceState<Bitmap?>(null) {
            value=try { withContext(frameDispatcher) {
                frames.get(hash) ?: (if(source?.plate==true) {
                    try { source.thumbnail(ctx,fetch,wifi) } catch(e:CancellationException) { throw e } catch(_:Exception) { null }
                } else loadFrame(ctx,hash))?.also { frames.put(hash,it) }
            } } catch (e:CancellationException) { throw e }
                catch (_:OutOfMemoryError) { frames.evictAll(); null }
                catch (_:Exception) { null }
            complete=true
        }
        when {
            image!=null -> Sample(still,image,compact,language)
            !complete -> Box(Modifier.fillMaxWidth().height(if(compact)94.dp else 138.dp)) { LinearProgressIndicator() }
            else -> Text(ctx.getString(R.string.natiq_ui_preview_unavailable))
        }
    }
}

private val frameDispatcher=Dispatchers.IO.limitedParallelism(2)
private val frames=object : android.util.LruCache<String,Bitmap>(2*1024*1024) {
    override fun sizeOf(key: String, value: Bitmap)=value.allocationByteCount
}

private fun loadFrame(ctx: android.content.Context, hash: String): Bitmap? {
    if(!hash.matches(Regex("[a-f0-9]{64}"))) return null
    return runCatching {
        ctx.assets.open("natiq-frames/$hash.webp").use { BitmapFactory.decodeStream(it) }
    }.getOrNull() ?: readArt(ctx,hash)?.let {
        val scale=minOf(1f,200f/maxOf(it.width,it.height))
        Bitmap.createScaledBitmap(it,maxOf(1,(it.width*scale).toInt()),maxOf(1,(it.height*scale).toInt()),true)
    }
}

@Composable
private fun Sample(s: StudioStyle, image: Bitmap?, compact: Boolean=false, language:Int=0, onKey:((String)->Unit)?=null) {
    val context=LocalContext.current
    val background=remember(s,image) { StudioDrawable(context,s,image) }
    Box(Modifier.fillMaxWidth().height(if(compact)94.dp else 138.dp)) {
        AndroidView({ImageView(it)},Modifier.matchParentSize(),update={it.background=background})
        Column(Modifier.fillMaxWidth().padding(if(compact)4.dp else 8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            if(compact) Row { Text("☰  ↶  ",color=Color(s.tools),fontSize=11.sp)
                Text("ناطق  Hello",color=Color(s.suggestions),fontSize=11.sp) }
            else Row { Text("☰  ✦  ↶",color=Color(s.tools)); Spacer(Modifier.width(24.dp)); Text("ناطق    Hello",color=Color(s.suggestions)) }
            val keys = when(language) {
                1 -> listOf("ضصثقفغع","شسيبلات")
                2 -> listOf("QWERTYU","ASDFGHJ")
                else -> listOf("ضصثقفغ","QWERTY")
            }
            val shape=RoundedCornerShape((if(s.radius<0)7 else s.radius).dp)
            keys.forEach { row ->
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    (row+"↵").forEach { ch ->
                        Box(Modifier.weight(1f).height(if(compact)24.dp else 39.dp)
                            .then(if(onKey==null)Modifier else Modifier.clickable { onKey(if(ch=='↵')"\n" else ch.toString()) })
                            .background(when {
                            ch=='↵' -> Color(s.accent)
                            ch=='Q' -> Color(s.function)
                            s.borders -> Color(s.key).copy(alpha=s.opacity/100f)
                            else -> Color.Transparent
                        },shape).then(if(s.borders && s.outline>0) Modifier.border(s.outline.dp,Color(s.tools),shape) else Modifier),contentAlignment=Alignment.Center) {
                            Text(ch.toString(),color=Color(s.text),fontSize=(s.scale*(if(compact).115f else .17f)).sp,
                                fontWeight=if(s.font==1)FontWeight.Bold else FontWeight.Normal,
                                fontFamily=when(s.font){2->FontFamily.Serif;3->FontFamily.Monospace;else->FontFamily.Default},
                                style=LocalTextStyle.current.copy(shadow=if(s.shadow>0)androidx.compose.ui.graphics.Shadow(blurRadius=s.shadow.toFloat()) else null))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Editor(s: StudioStyle, change: (StudioStyle)->Unit, pick:Boolean, consumed:()->Unit, save: (StudioStyle,Boolean)->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri!=null) {
            loading=true
            scope.launch {
                try {
                    val (hash,animated)=withContext(Dispatchers.IO) {
                        val tmp=checkNotNull(stageBackgroundImage(File(ctx.cacheDir,"photo")) { ctx.contentResolver.openInputStream(uri) })
                        try {
                            val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                            BitmapFactory.decodeFile(tmp.path,opts)
                            if (opts.outMimeType=="image/gif" && tmp.length()<=2097152 &&
                                opts.outWidth in 1..800 && opts.outHeight in 1..800) {
                                val bytes=tmp.readBytes()
                                if (animatedPhoto(bytes)!=null) return@withContext saveArt(ctx,bytes) to true
                            }
                            opts.inJustDecodeBounds=false
                            while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1536)
                                opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
                            val bitmap=checkNotNull(BitmapFactory.decodeFile(tmp.path,opts))
                            val out=ByteArrayOutputStream()
                            check(bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))
                            saveArt(ctx,out.toByteArray()) to false
                        } finally { tmp.delete() }
                    }
                    change(s.copy(art=hash,gif=animated,effect=if(animated)8 else if(s.effect==8)0 else s.effect))
                } catch (_:Exception) {
                    Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_invalid_image),Toast.LENGTH_SHORT).show()
                } finally { loading=false }
            }
        }
    }
    LaunchedEffect(pick) {
        if(pick) { consumed(); picker.launch("image/*") }
    }
    OutlinedTextField(s.name,{change(s.copy(name=it.take(80)))},singleLine=true,label={Text(ctx.getString(R.string.natiq_ui_name))})
    Row {
        TextButton({picker.launch("image/*")},enabled=!loading) { Text(ctx.getString(R.string.natiq_ui_choose_image)) }
        if(s.art.isNotEmpty()) TextButton({change(s.copy(art="",gif=false,effect=if(s.effect==8)0 else s.effect))}) {Text(ctx.getString(R.string.natiq_ui_remove))}
    }
    if (s.gif) Text(ctx.getString(R.string.natiq_ui_export_includes_the_original_gif_and_its_met))
    if (s.art.isNotEmpty()) {
        FilterChip(s.fit,{change(s.copy(fit=!s.fit))},{Text(ctx.getString(R.string.nx_fit))})
        Control(ctx.getString(R.string.natiq_ui_horizontal_crop),s.x) {change(s.copy(x=it))}
        Control(ctx.getString(R.string.natiq_ui_vertical_crop),s.y) {change(s.copy(y=it))}
        Control(ctx.getString(R.string.natiq_ui_blur),s.blur,0,12) {change(s.copy(blur=it))}
        Control(ctx.getString(R.string.natiq_ui_brightness),s.light,10,150) {change(s.copy(light=it))}
        Control(ctx.getString(R.string.natiq_ui_photo_opacity),s.photoAlpha) {change(s.copy(photoAlpha=it))}
    }
    Text(ctx.getString(R.string.nx_motif))
    val arabic=ctx.resources.configuration.locale.language=="ar"
    val motifs=if(arabic) StudioCollection.arabic+FieldPlates.ar else StudioCollection.names+FieldPlates.en
    Choices(listOf("—")+motifs, if(s.motif>=101)s.motif-90 else s.motif) {
        change(s.copy(motif=if(it>10)it+90 else it))
    }
    Text(ctx.getString(R.string.n6_shape))
    val shapes=if(arabic) listOf("مستطيل","مستدير","ناعم","كبسولة","بلا حدود","إطار","مدمج","بارز")
        else listOf("Square","Rounded","Soft","Pill","Borderless","Outline","Compact","Raised")
    val radii=listOf(0,7,15,32,0,8,3,5)
    Choices(shapes,when { !s.borders -> 4; s.outline>0 -> 5; else -> radii.indexOf(s.radius) }) {
        change(s.copy(borders=it!=4,radius=radii[it],outline=if(it==5)2 else 0,
            scale=if(it==6)85 else if(s.scale==85)100 else s.scale,shadow=if(it==7)4 else 0))
    }
    Control(ctx.getString(R.string.nx_radius),s.radius.coerceAtLeast(0),0,32) {change(s.copy(radius=it,borders=true))}
    Control(ctx.getString(R.string.nx_stroke),s.outline,0,3) {change(s.copy(outline=it,radius=if(s.radius<0)7 else s.radius,borders=true))}
    FilterChip(s.highlight,{change(s.copy(highlight=!s.highlight))},{Text(ctx.getString(R.string.nx_press))})
    TextButton({change(StudioStyle(name=s.name))}) { Text(ctx.getString(R.string.nx_reset)) }
    var slot by remember { mutableIntStateOf(0) }
    Choices(listOf(ctx.getString(R.string.natiq_ui_surface),ctx.getString(R.string.natiq_ui_keys),ctx.getString(R.string.natiq_ui_functions),ctx.getString(R.string.natiq_ui_action),ctx.getString(R.string.natiq_ui_letters),ctx.getString(R.string.natiq_ui_suggestions),ctx.getString(R.string.natiq_ui_toolbar)),slot) {slot=it}
    val color=listOf(s.bg,s.key,s.function,s.accent,s.text,s.suggestions,s.tools)[slot]
    fun update(c:Int) = change(when(slot) {
        0->s.copy(bg=c);1->s.copy(key=c);2->s.copy(function=c);3->s.copy(accent=c)
        4->s.copy(text=c);5->s.copy(suggestions=c);else->s.copy(tools=c)
    })
    val r=Ink.red(color); val g=Ink.green(color); val b=Ink.blue(color)
    Control("R",r,0,255) {update(Ink.rgb(it,g,b))}
    Control("G",g,0,255) {update(Ink.rgb(r,it,b))}
    Control("B",b,0,255) {update(Ink.rgb(r,g,it))}
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text(ctx.getString(R.string.natiq_ui_key_borders))
        Switch(s.borders,{change(s.copy(borders=it))})
    }
    Control(ctx.getString(R.string.natiq_ui_key_opacity),s.opacity,35) {change(s.copy(opacity=it))}
    Control(ctx.getString(R.string.natiq_ui_text_shadow),s.shadow,0,8) {change(s.copy(shadow=it))}
    Control(ctx.getString(R.string.natiq_ui_font_size),s.scale,70,125) {change(s.copy(scale=it))}
    Choices(listOf(ctx.getString(R.string.natiq_ui_regular),ctx.getString(R.string.natiq_ui_bold),ctx.getString(R.string.natiq_ui_serif),ctx.getString(R.string.natiq_ui_mono)),s.font) {change(s.copy(font=it))}
    val effects = listOf(ctx.getString(R.string.natiq_ui_still),ctx.getString(R.string.natiq_ui_snow),ctx.getString(R.string.natiq_ui_rain),ctx.getString(R.string.natiq_ui_stars),ctx.getString(R.string.natiq_ui_bubbles),ctx.getString(R.string.natiq_ui_light),ctx.getString(R.string.natiq_ui_hearts),ctx.getString(R.string.natiq_ui_flowers))
    Choices(if(s.gif)effects+"GIF" else effects,s.effect) {change(s.copy(effect=it))}
    if (s.effect!=0) {
        Control(ctx.getString(R.string.natiq_ui_speed),s.speed,1) {change(s.copy(speed=it))}
        if(s.effect!=8) Control(ctx.getString(R.string.natiq_ui_density),s.density,1,32) {change(s.copy(density=it))}
    }
    val readable=s.readable()
    if (!readable) Text(ctx.getString(R.string.natiq_ui_low_letter_contrast),color=MaterialTheme.colorScheme.error)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        val ok=s.name.isNotBlank() && !loading && (s.art.isEmpty() || File(artDir(ctx),s.art).isFile)
        Button({save(s,false)},enabled=ok) {Text(ctx.getString(R.string.natiq_ui_save))}
        TextButton({save(s,true)},enabled=ok && readable) { Text(ctx.getString(R.string.natiq_ui_save_and_apply)) }
        TextButton({change(StudioStyle())}) {Text(ctx.getString(R.string.natiq_ui_reset))}
    }
}

@Composable
private fun Control(name:String,value:Int,min:Int=0,max:Int=100,set:(Int)->Unit) {
    Text("$name   $value",style=MaterialTheme.typography.bodyMedium)
    Slider(value.toFloat(),{set(it.toInt())},valueRange=min.toFloat()..max.toFloat())
}

internal fun StudioStyle.readable(): Boolean {
    val surface=if (borders) ColorUtils.blendARGB(bg,key,opacity/100f) else bg
    return ColorUtils.calculateContrast(text,surface)>=4.5 && ColorUtils.calculateContrast(text,function)>=4.5
}


// Curated, not usage telemetry.
private val editorPicks = setOf("00-00","02-06","04-12","07-03","10-09","12-01","15-08","17-13",
    "19-11","22-05","26-02","29-15")

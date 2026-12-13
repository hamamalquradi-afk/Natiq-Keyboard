// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as Ink
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

private data class Tile(val id: String, val title: String, val source: GalleryItem? = null)

@Composable
internal fun GalleryPreference(title: String) {
    var open by remember { mutableStateOf(false) }
    Preference(name=title,onClick={open=true})
    if (open) Dialog({open=false},DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { Gallery(title) { open=false } }
    }
}

@Composable
private fun Gallery(title: String, close: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val scope = rememberCoroutineScope()
    val ar = ctx.resources.configuration.locale.language == "ar"
    fun t(a: String,b: String) = if (ar) a else b
    var index by remember { mutableStateOf(NatiqIndex.local(ctx,
        ctx.assets.open("natiq-gallery.tsv").bufferedReader().use { it.readLines() })) }
    val catalog = remember(index) { index.map { line ->
        val item = GalleryItem(line)
        Tile("gallery_"+item.id,item.title(ar),item)
    } }
    var refreshPrompt by remember { mutableStateOf(false) }
    val catalogHashes = remember(catalog) { catalog.mapNotNull { it.source?.hash }.toSet() }
    fun discardUnusedPhoto(hash: String) {
        if (hash.isEmpty() || hash in catalogHashes) return
        if (prefs.all.keys.none { it.startsWith(STUDIO) && studioStyle(ctx,it)?.art == hash }) {
            File(artDir(ctx),hash).delete()
        }
    }
    var revision by remember { mutableIntStateOf(0) }
    val local = remember(revision) { artDir(ctx).list().orEmpty().toSet() }
    val personal = remember(revision) { prefs.all.keys.filter { it.startsWith(STUDIO+"user_") }
        .mapNotNull { id -> studioStyle(ctx,id)?.let { Tile(id,it.name) } }.sortedBy { it.title } }
    val bundled = remember { KeyboardTheme.natiqBundledPaletteIds.map { Tile(it,it.getStringResourceOrName("theme_name_",ctx)) } }
    var favorites by remember { mutableStateOf(NatiqThemeSearch.loadFavorites(prefs)) }
    var filter by remember { mutableIntStateOf(0) }
    var cat by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Tile?>(null) }
    var draft by remember { mutableStateOf<StudioStyle?>(null) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun report() = Toast.makeText(ctx,t("تعذّر تحميل المورد أو التحقق منه","Cannot load or validate resource"),Toast.LENGTH_LONG).show()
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
    fun select(tile: Tile) {
        chosen=tile
        editing=false
        val item=tile.source
        draft=when {
            item!=null -> item.style(ar)
            tile.id.startsWith(STUDIO) -> studioStyle(ctx,tile.id)
            else -> KeyboardTheme.getPalettePreview(ctx,tile.id,false).let {
                StudioStyle(tile.title,bg=it.get(ColorType.MAIN_BACKGROUND),key=it.get(ColorType.KEY_BACKGROUND),
                    function=it.get(ColorType.FUNCTIONAL_KEY_BACKGROUND),accent=it.get(ColorType.ACTION_KEY_BACKGROUND),
                    text=it.get(ColorType.KEY_TEXT),suggestions=it.get(ColorType.SUGGESTED_WORD),tools=it.get(ColorType.TOOL_BAR_KEY),opacity=100)
            }
        }
    }
    val tile=chosen
    val d=draft
    if (tile!=null && d!=null) {
        // A cancelled import or replaced draft should not retain a private photo.
        DisposableEffect(d.art) { onDispose { discardUnusedPhoto(d.art) } }
        val remote=tile.source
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
        val back = { confirmDelete=false; chosen=null; draft=null; revision++ ; Unit }
        androidx.activity.compose.BackHandler { if (!busy) back() }
        Column(Modifier.safeDrawingPadding().imePadding().padding(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(enabled=!busy,onClick=back) { Text(t("رجوع","Back")) }
                Text(d.name,Modifier.weight(1f),maxLines=1)
                TextButton(onClick={
                    favorites=NatiqThemeSearch.toggleFavorite(favorites,tile.id)
                    NatiqThemeSearch.saveFavorites(prefs,favorites)
                },enabled=tile.id.isNotEmpty()) { Text(if(tile.id in favorites) "★" else "☆",fontSize=24.sp) }
            }
            if (ready) Sample(d,image) else if (remote==null) Text(t("تعذّر فتح الصورة. اختر بديلًا.","Image unavailable. Choose a replacement."))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (!editing && !saved) Text("NATIQ · GPL-3.0-only · "+(remote?.let { "${it.bytes} B · GitHub" } ?: t("مدمج","Bundled")))
                if (busy) LinearProgressIndicator()
                if (!ready && remote!=null) {
                    Text(t("يُجلب الرسم من GitHub عند الطلب. يتلقى الخادم عنوان الشبكة ومعرّف الرسم فقط من التطبيق.",
                        "Download from GitHub on request. The request identifies this image and exposes your IP address."))
                    Button(enabled=!busy,onClick={
                        busy=true
                        scope.launch {
                            try { withContext(Dispatchers.IO) { remote.download(ctx) }; revision++ }
                            catch (_: Exception) { report() } finally { busy=false }
                        }
                    }) { Text(t("تنزيل ومعاينة","Download and preview")) }
                }
                if (ready && !editing) {
                    if(!readable && (saved || remote!=null)) Text(t("زد تباين الحروف من المحرر","Increase letter contrast in the editor"))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Button(enabled=readable || (!saved && remote==null),onClick={ when {
                            saved -> applyStyle(tile.id,d)
                            remote!=null -> applyStyle(STUDIO+tile.id,d)
                            else -> applyStyle(tile.id,null)
                        } }) { Text(t("تطبيق","Apply")) }
                        TextButton(onClick={editing=true}) { Text(if(saved)t("تعديل","Edit") else t("تخصيص","Customize")) }
                        if (saved) TextButton(onClick={
                            chosen=Tile("",""); draft=d.copy(name=d.name.take(70)+" +"); editing=true
                        }) { Text(t("تكرار","Duplicate")) }
                    }
                }
                if (!editing && ready) {
                    Text(t("ملف السمة يشمل الصورة والألوان. شارك فقط ما تملك حق مشاركته.",
                        "Includes the image and palette. Only share artwork you may redistribute."),style=MaterialTheme.typography.bodySmall)
                    Row {
                        for (share in listOf(false,true)) TextButton(enabled=!busy,onClick={
                            shareAfterExport=share
                            exportStyle=d
                            exporter.launch("NATIQ.natiqtheme")
                        }) { Text(if(share)t("حفظ ومشاركة","Save and share") else t("تصدير","Export")) }
                    }
                }
                if (!editing && (saved || remote!=null && remote.hash in local)) {
                    TextButton(enabled=!inUse && !busy,onClick={confirmDelete=true}) {
                        Text(if(inUse)t("قيد الاستخدام","In use") else t("حذف","Delete"))
                    }
                    if (confirmDelete) AlertDialog(onDismissRequest={confirmDelete=false},
                        title={Text(t("تأكيد الحذف","Confirm deletion"))},text={Text(d.name)},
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
                        }) { Text(t("حذف","Delete")) }})
                }
                if (!ready && remote==null && !editing) TextButton(onClick={editing=true}) {
                    Text(t("تعديل","Edit"))
                }
                if (editing) Editor(d,ar,{draft=it}) { style,apply ->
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
    val options=listOf(t("الكل","All"),t("ثابت","Static"),t("متحرك","Animated"),t("المفضلة","Favorites"),
        t("منزّل","Downloaded"),t("شخصي","Personal"),t("مدمج","Bundled"),t("الجديدة","Newest"),
        t("الشائعة · اختيار المحرر","Popular · editor picks"))
    val rows=remember(query,filter,cat,revision,favorites,catalog) {
        (personal+bundled+catalog).filter {
            val item=it.source
            val motion=(item?.motion ?: studioStyle(ctx,it.id)?.effect ?: 0)>0
            (cat.isEmpty() || item?.fields?.get(1)==cat) &&
                NatiqThemeSearch.matches(query,it.title,item?.fields?.take(5)?.joinToString(" ") ?: it.id) &&
                when(filter) {
                    1 -> !motion
                    2 -> motion
                    3 -> it.id in favorites
                    4 -> item?.hash in local
                    5 -> it in personal
                    6 -> it in bundled
                    7 -> item!=null
                    8 -> item!=null && item.id in editorPicks
                    else -> true
                }
        }.let { matches ->
            if (filter==7) matches.sortedByDescending { it.source?.fields?.getOrNull(12) ?: "2026-12-13" }
            else matches
        }
    }
    if (refreshPrompt) AlertDialog(onDismissRequest={ refreshPrompt=false },
        text={Text(t("تنزيل الفهرس فقط من GitHub؟ يظهر عنوان الشبكة للخادم ولا تُرسل بيانات الكتابة.",
            "Fetch the index only from GitHub? The server sees your IP address. No typing data is sent."))},
        dismissButton={TextButton({refreshPrompt=false}) { Text(t("إلغاء","Cancel")) }},
        confirmButton={TextButton({
            refreshPrompt=false
            busy=true
            scope.launch {
                try {
                    val before=index.size
                    index=withContext(Dispatchers.IO) { NatiqIndex.refresh(ctx,index) }
                    Toast.makeText(ctx,t("عدد السمات الجديدة ","New themes ")+(index.size-before),Toast.LENGTH_SHORT).show()
                } catch(_:Exception) { report() } finally { busy=false }
            }
        }) { Text(t("تحديث","Refresh")) }})
    Column(Modifier.safeDrawingPadding().imePadding().padding(14.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            TextButton(enabled=!busy,onClick={importer.launch(arrayOf("*/*"))}) { Text(t("استيراد","Import")) }
            TextButton(onClick=close) { Text(t("إغلاق","Close")) }
        }
        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,label={Text(t("بحث","Search"))})
        if(busy) LinearProgressIndicator()
        Choices(options,filter) { filter=it }
        val groups=remember { catalog.map { it.source!!.fields }.distinctBy { it[1] } }
        Choices(listOf(t("التصنيفات","Categories"))+groups.map { it[if(ar)2 else 1] },groups.indexOfFirst { it[1]==cat }+1) {
            cat=groups.getOrNull(it-1)?.get(1).orEmpty()
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick={chosen=Tile("","");draft=StudioStyle();editing=true}) {
                Text(t("＋ إنشاء سمة شخصية","＋ Create personal theme")+"   ·   "+rows.size)
            }
            TextButton(enabled=!busy,onClick={refreshPrompt=true}) { Text(t("تحديث الفهرس","Refresh index")) }
        }
        key(filter,cat,query) {
            LazyColumn {
                items(rows,key={it.id}) { row ->
                    val src=row.source
                    Row(Modifier.fillMaxWidth().clickable { select(row) }.padding(vertical=12.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        if (src!=null) {
                            val s=src.style(ar)
                            listOf(s.bg,s.key,s.accent).forEach { color ->
                                Box(Modifier.size(17.dp,35.dp).background(Color(color)))
                            }
                        }
                        Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                            Text(row.title)
                            if(src!=null) Text((if(src.motion>0) "▶ " else "")+
                                if(src.hash in local)t("منزّل","Downloaded") else "${src.bytes} B",style=MaterialTheme.typography.bodySmall)
                        }
                        if(row.id in favorites) Text("★")
                    }
                    HorizontalDivider()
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
private fun Sample(s: StudioStyle, image: Bitmap?) {
    val context=LocalContext.current
    val background=remember(s,image) { StudioDrawable(context,s,image) }
    Box(Modifier.fillMaxWidth().height(138.dp)) {
        AndroidView({ImageView(it)},Modifier.matchParentSize(),update={it.background=background})
        Column(Modifier.fillMaxWidth().padding(8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Row { Text("☰  ✦  ↶",color=Color(s.tools)); Spacer(Modifier.width(24.dp)); Text("ناطق    Hello",color=Color(s.suggestions)) }
            listOf("ضصثقفغ","QWERTY").forEach { row ->
                Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    (row+"↵").forEach { ch ->
                        Box(Modifier.weight(1f).height(39.dp).background(when {
                            ch=='↵' -> Color(s.function)
                            s.borders -> Color(s.key).copy(alpha=s.opacity/100f)
                            else -> Color.Transparent
                        },RoundedCornerShape(7.dp)),contentAlignment=Alignment.Center) {
                            Text(ch.toString(),color=Color(s.text),fontSize=(s.scale*.17f).sp,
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
private fun Editor(s: StudioStyle, ar: Boolean, change: (StudioStyle)->Unit, save: (StudioStyle,Boolean)->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    fun t(a:String,b:String)=if(ar)a else b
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
                    Toast.makeText(ctx,t("صورة غير صالحة","Invalid image"),Toast.LENGTH_SHORT).show()
                } finally { loading=false }
            }
        }
    }
    OutlinedTextField(s.name,{change(s.copy(name=it.take(80)))},singleLine=true,label={Text(t("الاسم","Name"))})
    Row {
        TextButton({picker.launch("image/*")},enabled=!loading) { Text(t("اختيار صورة","Choose image")) }
        if(s.art.isNotEmpty()) TextButton({change(s.copy(art="",gif=false,effect=if(s.effect==8)0 else s.effect))}) {Text(t("إزالة","Remove"))}
    }
    if (s.gif) Text(t("يحفظ التصدير ملف GIF الأصلي بما فيه من بيانات وصفية.",
        "Export includes the original GIF and its metadata."))
    if (s.art.isNotEmpty()) {
        Control(t("موضع القص الأفقي","Horizontal crop"),s.x) {change(s.copy(x=it))}
        Control(t("موضع القص العمودي","Vertical crop"),s.y) {change(s.copy(y=it))}
        Control(t("التمويه","Blur"),s.blur,0,12) {change(s.copy(blur=it))}
        Control(t("السطوع","Brightness"),s.light,10,150) {change(s.copy(light=it))}
        Control(t("عتامة الصورة","Photo opacity"),s.photoAlpha) {change(s.copy(photoAlpha=it))}
    }
    var slot by remember { mutableIntStateOf(0) }
    Choices(if(ar)listOf("الخلفية","المفاتيح","الوظائف","الإجراء","الحروف","الاقتراحات","الأدوات")
        else listOf("Surface","Keys","Functions","Action","Letters","Suggestions","Toolbar"),slot) {slot=it}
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
        Text(t("حدود المفاتيح","Key borders"))
        Switch(s.borders,{change(s.copy(borders=it))})
    }
    Control(t("عتامة المفاتيح","Key opacity"),s.opacity,35) {change(s.copy(opacity=it))}
    Control(t("ظل الحرف","Text shadow"),s.shadow,0,8) {change(s.copy(shadow=it))}
    Control(t("حجم الخط","Font size"),s.scale,70,125) {change(s.copy(scale=it))}
    Choices(if(ar)listOf("عادي","عريض","مذيّل","ثابت العرض") else listOf("Regular","Bold","Serif","Mono"),s.font) {change(s.copy(font=it))}
    val effects = if(ar)listOf("ثابت","ثلج","مطر","نجوم","فقاعات","ضوء","قلوب","زهور")
        else listOf("Still","Snow","Rain","Stars","Bubbles","Light","Hearts","Flowers")
    Choices(if(s.gif)effects+"GIF" else effects,s.effect) {change(s.copy(effect=it))}
    if (s.effect!=0) {
        Control(t("السرعة","Speed"),s.speed,1) {change(s.copy(speed=it))}
        if(s.effect!=8) Control(t("الكثافة","Density"),s.density,1,32) {change(s.copy(density=it))}
    }
    val readable=s.readable()
    if (!readable) Text(t("تباين الحروف ضعيف","Low letter contrast"),color=MaterialTheme.colorScheme.error)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        val ok=s.name.isNotBlank() && !loading && (s.art.isEmpty() || File(artDir(ctx),s.art).isFile)
        Button({save(s,false)},enabled=ok) {Text(t("حفظ","Save"))}
        TextButton({save(s,true)},enabled=ok && readable) { Text(t("حفظ وتطبيق","Save and apply")) }
        TextButton({change(StudioStyle())}) {Text(t("الافتراضي","Reset"))}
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

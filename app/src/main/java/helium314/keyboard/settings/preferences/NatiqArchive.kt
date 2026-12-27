// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.latin.R
import helium314.keyboard.latin.clipIndex
import helium314.keyboard.latin.database.parseProtectedClipboardFilename
import helium314.keyboard.latin.database.isClipboardImageMime
import android.content.ContentValues
import android.content.Context
import helium314.keyboard.latin.database.SavedClip
import helium314.keyboard.latin.database.NATIQ_RETENTION
import helium314.keyboard.latin.database.finiteRetention
import android.provider.UserDictionary.Words
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import helium314.keyboard.keyboard.*
import helium314.keyboard.latin.NatiqClipboardLock
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.*
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

/** v1 = authenticated magic, random salt and nonce, then ciphertext and 128-bit tag. */
internal object ArchiveCipher {
    private val magic = "NATIQ01".toByteArray()
    const val LIMIT = 24*1024*1024
    private fun crypt(password: CharArray, header: ByteArray, input: ByteArray, mode: Int): ByteArray {
        require(password.size>=12 && header.copyOfRange(0,7).contentEquals(magic))
        val spec=PBEKeySpec(password,header.copyOfRange(7,23),600000,256)
        val key=try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        try {
            val cipher=Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,header.copyOfRange(23,35)))
            cipher.updateAAD(header)
            return cipher.doFinal(input)
        } finally { key.fill(0) }
    }
    fun seal(password: CharArray, data: ByteArray): ByteArray {
        require(data.size<=LIMIT-51)
        val header=magic+ByteArray(28).also { SecureRandom().nextBytes(it) }
        return header+crypt(password,header,data,Cipher.ENCRYPT_MODE)
    }
    fun open(password: CharArray,data: ByteArray): ByteArray {
        require(data.size in 51..LIMIT)
        return crypt(password,data.copyOfRange(0,35),data.copyOfRange(35,data.size),Cipher.DECRYPT_MODE)
    }
}


@Serializable private data class Lexeme(val text:String,val shortcut:String?,val locale:String?,val frequency:Int)
@Serializable private data class PhotoClip(val data:String,val type:String,val time:Long,val pin:Boolean,val star:Boolean,val shot:Boolean)
private val sections=listOf(R.string.n5_general,R.string.n5_languages,R.string.n5_tools,R.string.settings_screen_theme,
    R.string.n5_shortcuts,R.string.n5_muted,R.string.n5_stars,R.string.n5_chosen)
private fun section(k:String)=when {
    k.startsWith("n5_text_") || k.startsWith("n5_auto_")->4
    k=="n5_chosen" || k=="n7_triples" || k=="n6_history" || k=="n6_pairs" ->7
    k=="n5_muted" ->5
    k.contains("favorite") ->6
    k.startsWith(STUDIO) || k.contains("theme") || k.contains("color") ->3
    k.contains("toolbar") || k.contains("pinned_toolbar") ->2
    k.contains("language") || k.contains("layout") || k.contains("subtype") ->1
    else ->0
}
@Serializable private data class Snapshot(
    val version:Int, val flags:Map<String,Boolean>, val ints:Map<String,Int>, val longs:Map<String,Long>,
    val floats:Map<String,Float>,val strings:Map<String,String>,val sets:Map<String,Set<String>>,
    val images:Map<String,String>,val words:List<Lexeme>?,val clips:List<SavedClip>?,val media:List<PhotoClip> = emptyList()
)
private fun portable(key:String) = key!="n7_live_insert" && key !in setOf(Settings.PREF_LIBRARY_CHECKSUM,"natiq_clipboard_device_lock","natiq_voice_remote_consent") &&
    !key.contains("consent",true) && !key.contains("version_code",true) && !key.contains("permission",true)

private fun words(ctx:Context): List<Lexeme> {
    val columns=arrayOf(Words.WORD,Words.SHORTCUT,Words.LOCALE,Words.FREQUENCY)
    return checkNotNull(ctx.contentResolver.query(Words.CONTENT_URI,columns,null,null,null)).use { c ->
        buildList { while(c.moveToNext()) add(Lexeme(c.getString(0),c.getString(1),c.getString(2),c.getInt(3))) }
    }
}

private fun backgrounds(ctx: Context) = (0..3).associate { i ->
    "photo$i" to Settings.getCustomBackgroundFile(ctx,i>=2,i%2==1)
}

// Keep the existing encrypted format. Reserve headroom for the JSON, base64,
// plaintext and GCM copies, and never lift the wire limit above 24 MiB.
private fun mediaBudget() = minOf(16L*1024*1024, Runtime.getRuntime().maxMemory()/16)
private val restoreMutex = kotlinx.coroutines.sync.Mutex()

internal fun snapshot(ctx:Context,lexicon:Boolean,clipboard:Boolean,media:Boolean=false,includeSections:Set<Int> = sections.indices.toSet()): ByteArray {
    val budget = mediaBudget()
    require(ctx.cacheDir.usableSpace > 8388608L)
    val data=ctx.prefs().all.filterKeys { portable(it) && section(it) in includeSections }
    val images=mutableMapOf<String,String>()
    var total=0L
    fun include(id:String,file:File) {
        total+=file.length()
        require(total<=budget)
        val bytes = file.readBytes()
        if (!id.startsWith("photo")) require(bytes.artHash() == id)
        images[id]=Base64.encodeToString(bytes,Base64.NO_WRAP)
    }
    if(3 in includeSections) backgrounds(ctx).forEach { (id,f)-> if(f.isFile)include(id,f) }
    data.keys.filter { it.startsWith(STUDIO) }.forEach {
        val hash=checkNotNull(studioStyle(ctx,it)).art
        if(hash.isNotEmpty() && hash !in images)include(hash,File(artDir(ctx),hash))
    }
    val clips=if(clipboard) {
        check(!NatiqClipboardLock.isLocked(ctx))
        val dao=checkNotNull(ClipboardDao.getInstance(ctx))
        val names=dao.folders().associate { it.id to it.name }
        dao.textHistorySnapshot().map { SavedClip(it.text,it.entry.isPinned,it.copiedAt,names[it.folderId],it.entry.title,ctx.clipIndex().getBoolean("star"+it.entry.id,false),it.lastUsedAt) }
    } else null
    val photos=if(!media) emptyList() else {
        check(!NatiqClipboardLock.isLocked(ctx))
        val dao=checkNotNull(ClipboardDao.getInstance(ctx))
        dao.getAll().mapNotNull { entry ->
            val id=parseProtectedClipboardFilename(entry.filename) ?: return@mapNotNull null
            val bytes=dao.readProtectedMedia(id) { !NatiqClipboardLock.isLocked(ctx) }
            try {
                total+=bytes.size
                require(total<=budget)
                PhotoClip(Base64.encodeToString(bytes,Base64.NO_WRAP),entry.mimeTypes!!.first(),entry.timeStamp,entry.isPinned,
                    ctx.clipIndex().getBoolean("star"+entry.id,false),ctx.clipIndex().getBoolean("shot"+entry.id,false))
            } finally { bytes.fill(0) }
        }
    }
    @Suppress("UNCHECKED_CAST")
    val archive=Snapshot(2,data.filterValues { it is Boolean } as Map<String,Boolean>,
        data.filterValues { it is Int } as Map<String,Int>,data.filterValues { it is Long } as Map<String,Long>,
        data.filterValues { it is Float } as Map<String,Float>,data.filterValues { it is String } as Map<String,String>,
        data.filterValues { it is Set<*> } as Map<String,Set<String>>,images,if(lexicon)words(ctx) else null,clips,photos)
    val json=Json.encodeToString(archive)
    require(json.length <= ArchiveCipher.LIMIT-51)
    return json.toByteArray().also { require(it.size <= ArchiveCipher.LIMIT-51) }
}

internal fun merge(ctx:Context,bytes:ByteArray,lexicon:Boolean,clipboard:Boolean,media:Boolean=false,includeSections:Set<Int> = sections.indices.toSet()) {
    val source=Json.decodeFromString<Snapshot>(bytes.decodeToString(throwOnInvalidSequence=true))
    require(source.version in 1..2 && ctx.filesDir.usableSpace>bytes.size*2L+8388608)
    val keep:(String)->Boolean={ section(it) in includeSections }
    val archive=source.copy(flags=source.flags.filterKeys(keep),ints=source.ints.filterKeys(keep),
        longs=source.longs.filterKeys(keep),floats=source.floats.filterKeys(keep),strings=source.strings.filterKeys(keep),
        sets=source.sets.filterKeys(keep),images=if(3 in includeSections) source.images else emptyMap())
    val prefs=ctx.prefs()
    val current=prefs.all
    val editor=prefs.edit()
    val seen=mutableSetOf<String>()
    fun validate(k:String,v:Any) {
        require(k.isNotEmpty() && portable(k) && seen.add(k))
        when (k) {
            "nx_mode" -> require(v is Int && v in 0..4)
            "nx_motion" -> require(v is Int && v in 0..2)
            "nx_wifi","nx_setup_seen","nx_labels" -> require(v is Boolean)
            "n7_triples" -> require(v is String && v.length<=16896 && v.lines().size<=192 && v.lines().all { line ->
                line.isEmpty() || line.split(' ').let { parts -> parts.size==3 && parts.all { it.length in 2..28 && it.all(Char::isLetter) } }
            })
            "n7_digits" -> require(v in setOf("inherit","language","western","arabic"))
            "n7_toolbar_symbols" -> require(v in setOf("first","last","off"))
            "n7_dismiss" -> require(v in setOf("toolbar","48","64","84"))
            "n7_live_insert","n6_pairs" -> require(v is Boolean)
            "n6_history" -> require(v is String && v.length<=15000 && v.lines().size<=256 &&
                v.lines().all { it.isEmpty() || (it.split(' ').size==2 && it.split(' ').all { w -> w.length in 2..28 && w.all(Char::isLetter) }) })
            "n5_chosen" -> require(v is String && v.length<=3200 && v.all { it.isLetter() || it==' ' })
            "n5_muted" -> require(v is Set<*> && v.size<=512)
            "mt_detect" -> require(v is Boolean)
            "n5_media", NATIQ_RETENTION -> require(v is Int && (v == 0 || finiteRetention(v)))
            Settings.PREF_THEME_COLORS,Settings.PREF_THEME_COLORS_NIGHT,Settings.PREF_THEME_STYLE -> require(v is String)
            Settings.PREF_THEME_KEY_BORDERS,Settings.PREF_THEME_DAY_NIGHT -> require(v is Boolean)
            "natiq_favorite_color_themes" -> require(v is Set<*>)
        }
        if(k.startsWith("n5_text_")) require(v is String && v.length in 1..1024)
        if(k.startsWith("n5_auto_")) require(v is Boolean)
        current[k]?.let { require(it.javaClass==v.javaClass || (it is Set<*> && v is Set<*>)) }
        if(k.startsWith(STUDIO)) {
            val style=Json.decodeFromString<StudioStyle>(v as String).checked()
            require(style.art.isEmpty() || style.art in archive.images)
        }
    }
    archive.flags.forEach { (k,v)->validate(k,v); editor.putBoolean(k,v) }
    archive.ints.forEach { (k,v)->validate(k,v); editor.putInt(k,v) }
    archive.longs.forEach { (k,v)->validate(k,v); editor.putLong(k,v) }
    archive.floats.forEach { (k,v)->validate(k,v); require(v.isFinite()); editor.putFloat(k,v) }
    archive.strings.forEach { (k,v)->validate(k,v); editor.putString(k,v) }
    archive.sets.forEach { (k,v)->validate(k,v); editor.putStringSet(k,v) }
    val photos=backgrounds(ctx)
    val staged=mutableMapOf<File,File>()
    try {
        var total = 0L
        archive.images.forEach { (id,encoded) ->
            val data=Base64.decode(encoded,Base64.NO_WRAP)
            total += data.size
            require(total <= maxOf(12L*1024*1024,mediaBudget()))
            val dest=photos[id]
            if(dest!=null) staged[dest]=checkNotNull(stageBackgroundImage(dest) { data.inputStream() })
            else {
                require(id==data.artHash() && data.size<=2097152)
                decodeArt(data)
            }
        }
        if(archive.clips!=null && clipboard) require(archive.clips.all { clip ->
            clip.title.length<=120 && clip.title.none(Char::isISOControl) && clip.folder?.let { it.isNotBlank() && it.codePointCount(0,it.length)<=80 && it.none(Char::isISOControl) } != false
        })
        if(media) archive.media.forEach {
            require(isClipboardImageMime(it.type))
            val decoded=Base64.decode(it.data,Base64.NO_WRAP)
            total+=decoded.size
            val options=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(decoded,0,decoded.size,options)
            require(total<=maxOf(12L*1024*1024,mediaBudget()) && options.outWidth>0 && options.outHeight>0 && options.outMimeType==it.type)
        }
        val existing=if (lexicon && archive.words!=null) words(ctx).map { it.text to it.locale }.toMutableSet() else null
        val dao=if ((clipboard && archive.clips!=null) || media) {
            check(!NatiqClipboardLock.isLocked(ctx))
            checkNotNull(ClipboardDao.getInstance(ctx))
        } else null
        archive.images.filterKeys { it !in photos }.values.forEach { saveArt(ctx,Base64.decode(it,Base64.NO_WRAP)) }
        if(existing!=null) archive.words.orEmpty().forEach { w ->
            if(existing.add(w.text to w.locale)) checkNotNull(ctx.contentResolver.insert(Words.CONTENT_URI,ContentValues().apply {
                put(Words.WORD,w.text);put(Words.LOCALE,w.locale);put(Words.SHORTCUT,w.shortcut)
                put(Words.FREQUENCY,w.frequency.coerceIn(0,255));put(Words.APP_ID,0)
            }))
        }
        if(dao!=null) {
            val labels=ctx.clipIndex().edit()
            if(media) archive.media.forEach {
                val row=dao.saveProtectedMedia(it.time,null,listOf(it.type),Base64.decode(it.data,Base64.NO_WRAP).inputStream(),prefs,true) {
                    !NatiqClipboardLock.isLocked(ctx)
                }
                if(it.pin && !row.isPinned) check(dao.togglePinned(row))
                if(it.star)labels.putBoolean("star"+row.id,true)
                if(it.shot)labels.putBoolean("shot"+row.id,true)
            }
            if(clipboard) {
                dao.mergeBackup(archive.clips.orEmpty()) { NatiqClipboardLock.isLocked(ctx) }
                val stars=archive.clips.orEmpty().filter { it.favorite }.map { it.text }.toSet()
                if(stars.isNotEmpty()) dao.textHistorySnapshot().filter { it.text in stars }.forEach { labels.putBoolean("star"+it.entry.id,true) }
            }
            check(labels.commit())
        }
        staged.forEach { (dest,tmp)->check(installStagedBackground(tmp,dest)) }
        check(editor.commit())
        Settings.clearCachedBackgroundImages()
    } finally { staged.values.forEach { it.delete() } }
}

@Composable
internal fun ArchivePreference(title:String) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var lexicon by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(sections.indices.toSet()-7) }
    var clipboard by remember { mutableStateOf(false) }
    fun dismiss() {
        open=false
        password=""
        lexicon=false
        clipboard=false
        media=false
        enabled=sections.indices.toSet()-7
    }
    val pending=remember { File(ctx.noBackupFilesDir,"pending-restore.natiq") }
    var interrupted by remember { mutableStateOf(pending.isFile) }
    fun execute(uri:android.net.Uri?, restore:Boolean, resume:Boolean=false) {
        if(uri==null || busy || password.length<12 || !open)return
        val secret=password.toCharArray()
        password=""
        busy=true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if(restore) restoreMutex.withLock {
                        val buf=ByteArrayOutputStream()
                        (if(resume) pending.inputStream() else checkNotNull(ctx.contentResolver.openInputStream(uri))).use { src ->
                            val block=ByteArray(8192)
                            while(true) {
                                val n=src.read(block)
                                if(n<0)break
                                require(n>0 && buf.size()+n<=ArchiveCipher.LIMIT)
                                buf.write(block,0,n)
                            }
                        }
                        val encrypted=buf.toByteArray()
                        val plain=ArchiveCipher.open(secret,encrypted)
                        try {
                            if (!resume) {
                                require(!pending.exists() && pending.parentFile!!.usableSpace>encrypted.size*3L+8388608L)
                                val tmp=File(pending.parentFile,"pending-restore.tmp")
                                try {
                                    tmp.outputStream().use { it.write(encrypted); it.fd.sync() }
                                    check(tmp.renameTo(pending))
                                } finally { tmp.delete() }
                            }
                            merge(ctx,plain,lexicon,clipboard,media,enabled)
                            check(pending.delete())
                        } finally { plain.fill(0) }
                    } else {
                        val bytes=ArchiveCipher.seal(secret,snapshot(ctx,lexicon,clipboard,media,enabled))
                        check(!(clipboard || media) || !NatiqClipboardLock.isLocked(ctx))
                        checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }
                    }
                }
                if(restore) KeyboardSwitcher.getInstance().setThemeNeedsReload()
                Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_completed),Toast.LENGTH_LONG).show()
                dismiss()
            } catch (_:Exception) {
                Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_could_not_complete_check_file_password_permi),Toast.LENGTH_LONG).show()
            } finally { secret.fill(' ');interrupted=pending.isFile;busy=false }
        }
    }
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { execute(it,false) }
    val read=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {execute(it,true)}
    Preference(name=title,onClick={open=true})
    if(open)AlertDialog(properties=androidx.compose.ui.window.DialogProperties(securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn),onDismissRequest={if(!busy) dismiss()},title={Text(title)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(interrupted) {
                Text(ctx.getString(R.string.n7_resume))
                TextButton({ execute(android.net.Uri.EMPTY,true,true) },enabled=!busy && password.length>=12) {
                    Text(ctx.getString(R.string.nx_resume))
                }
                TextButton({ interrupted=!pending.delete() && pending.exists() },enabled=!busy) {
                    Text(ctx.getString(R.string.nx_discard))
                }
            }
            Text(ctx.getString(R.string.natiq_ui_encrypted_file_restore_overwrites_matching_s))
            OutlinedTextField(password,{password=it},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType=androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled=false),
                label={Text(ctx.getString(R.string.natiq_ui_password_12_characters))})
            sections.forEachIndexed { i,id ->
                Row { Checkbox(i in enabled,{ enabled=if(it)enabled+i else enabled-i },enabled=!busy);Text(ctx.getString(id)) }
            }
            Row { Checkbox(media,{media=it},enabled=!busy);Text(ctx.getString(R.string.n5_images)) }
            Row { Checkbox(lexicon,{lexicon=it},enabled=!busy);Text(ctx.getString(R.string.natiq_ui_device_personal_dictionary)) }
            Row { Checkbox(clipboard,{clipboard=it},enabled=!busy);Text(ctx.getString(R.string.natiq_ui_clipboard_text_and_folders_only)) }
            if(busy)LinearProgressIndicator()
        }
    },confirmButton={TextButton({create.launch("NATIQ-v1.natiq")},enabled=!busy && password.length>=12) {Text(ctx.getString(R.string.natiq_ui_back_up))}},
        dismissButton={TextButton({read.launch(arrayOf("*/*"))},enabled=!interrupted && !busy && password.length>=12) {Text(ctx.getString(R.string.natiq_ui_restore))}})
}

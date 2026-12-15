// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import helium314.keyboard.latin.R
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
@Serializable private data class Snapshot(
    val version:Int, val flags:Map<String,Boolean>, val ints:Map<String,Int>, val longs:Map<String,Long>,
    val floats:Map<String,Float>,val strings:Map<String,String>,val sets:Map<String,Set<String>>,
    val images:Map<String,String>,val words:List<Lexeme>?,val clips:List<SavedClip>?
)
private fun portable(key:String) = key !in setOf(Settings.PREF_LIBRARY_CHECKSUM,"natiq_clipboard_device_lock","natiq_voice_remote_consent") &&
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

internal fun snapshot(ctx:Context,lexicon:Boolean,clipboard:Boolean): ByteArray {
    val data=ctx.prefs().all.filterKeys { portable(it) }
    val images=mutableMapOf<String,String>()
    var total=0L
    fun include(id:String,file:File) {
        total+=file.length()
        require(total<=12*1024*1024)
        val bytes = file.readBytes()
        if (!id.startsWith("photo")) require(bytes.artHash() == id)
        images[id]=Base64.encodeToString(bytes,Base64.NO_WRAP)
    }
    backgrounds(ctx).forEach { (id,f)-> if(f.isFile)include(id,f) }
    data.keys.filter { it.startsWith(STUDIO) }.forEach {
        val hash=checkNotNull(studioStyle(ctx,it)).art
        if(hash.isNotEmpty() && hash !in images)include(hash,File(artDir(ctx),hash))
    }
    val clips=if(clipboard) {
        check(!NatiqClipboardLock.isLocked(ctx))
        val dao=checkNotNull(ClipboardDao.getInstance(ctx))
        val names=dao.folders().associate { it.id to it.name }
        dao.textHistorySnapshot().map { SavedClip(it.text,it.entry.isPinned,it.copiedAt,names[it.folderId]) }
    } else null
    @Suppress("UNCHECKED_CAST")
    val archive=Snapshot(1,data.filterValues { it is Boolean } as Map<String,Boolean>,
        data.filterValues { it is Int } as Map<String,Int>,data.filterValues { it is Long } as Map<String,Long>,
        data.filterValues { it is Float } as Map<String,Float>,data.filterValues { it is String } as Map<String,String>,
        data.filterValues { it is Set<*> } as Map<String,Set<String>>,images,if(lexicon)words(ctx) else null,clips)
    return Json.encodeToString(archive).toByteArray()
}

internal fun merge(ctx:Context,bytes:ByteArray,lexicon:Boolean,clipboard:Boolean) {
    val archive=Json.decodeFromString<Snapshot>(bytes.decodeToString(throwOnInvalidSequence=true))
    require(archive.version==1)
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
            NATIQ_RETENTION -> require(v is Int && (v == 0 || finiteRetention(v)))
            Settings.PREF_THEME_COLORS,Settings.PREF_THEME_COLORS_NIGHT,Settings.PREF_THEME_STYLE -> require(v is String)
            Settings.PREF_THEME_KEY_BORDERS,Settings.PREF_THEME_DAY_NIGHT -> require(v is Boolean)
            "natiq_favorite_color_themes" -> require(v is Set<*>)
        }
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
            require(total <= 12 * 1024 * 1024)
            val dest=photos[id]
            if(dest!=null) staged[dest]=checkNotNull(stageBackgroundImage(dest) { data.inputStream() })
            else {
                require(id==data.artHash() && data.size<=2097152)
                decodeArt(data)
            }
        }
        if(archive.clips!=null && clipboard) require(archive.clips.all { clip ->
            clip.folder?.let { it.isNotBlank() && it.codePointCount(0,it.length)<=80 && it.none(Char::isISOControl) } != false
        })
        val existing=if (lexicon && archive.words!=null) words(ctx).map { it.text to it.locale }.toMutableSet() else null
        val dao=if (clipboard && archive.clips!=null) {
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
        dao?.mergeBackup(archive.clips.orEmpty()) { NatiqClipboardLock.isLocked(ctx) }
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
    var clipboard by remember { mutableStateOf(false) }
    fun dismiss() {
        open=false
        password=""
        lexicon=false
        clipboard=false
    }
    fun execute(uri:android.net.Uri?, restore:Boolean) {
        if(uri==null || busy || password.length<12 || !open)return
        val secret=password.toCharArray()
        password=""
        busy=true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if(restore) {
                        val buf=ByteArrayOutputStream()
                        checkNotNull(ctx.contentResolver.openInputStream(uri)).use { src ->
                            val block=ByteArray(8192)
                            while(true) {
                                val n=src.read(block)
                                if(n<0)break
                                require(n>0 && buf.size()+n<=ArchiveCipher.LIMIT)
                                buf.write(block,0,n)
                            }
                        }
                        merge(ctx,ArchiveCipher.open(secret,buf.toByteArray()),lexicon,clipboard)
                    } else {
                        val bytes=ArchiveCipher.seal(secret,snapshot(ctx,lexicon,clipboard))
                        check(!clipboard || !NatiqClipboardLock.isLocked(ctx))
                        checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }
                    }
                }
                if(restore) KeyboardSwitcher.getInstance().setThemeNeedsReload()
                Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_completed),Toast.LENGTH_LONG).show()
                dismiss()
            } catch (_:Exception) {
                Toast.makeText(ctx,ctx.getString(R.string.natiq_ui_could_not_complete_check_file_password_permi),Toast.LENGTH_LONG).show()
            } finally { secret.fill(' ');busy=false }
        }
    }
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { execute(it,false) }
    val read=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {execute(it,true)}
    Preference(name=title,onClick={open=true})
    if(open)AlertDialog(onDismissRequest={if(!busy) dismiss()},title={Text(title)},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(ctx.getString(R.string.natiq_ui_encrypted_file_restore_overwrites_matching_s))
            OutlinedTextField(password,{password=it},enabled=!busy,singleLine=true,visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType=androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled=false),
                label={Text(ctx.getString(R.string.natiq_ui_password_12_characters))})
            Row { Checkbox(lexicon,{lexicon=it},enabled=!busy);Text(ctx.getString(R.string.natiq_ui_device_personal_dictionary)) }
            Row { Checkbox(clipboard,{clipboard=it},enabled=!busy);Text(ctx.getString(R.string.natiq_ui_clipboard_text_and_folders_only)) }
            if(busy)LinearProgressIndicator()
        }
    },confirmButton={TextButton({create.launch("NATIQ-v1.natiq")},enabled=!busy && password.length>=12) {Text(ctx.getString(R.string.natiq_ui_back_up))}},
        dismissButton={TextButton({read.launch(arrayOf("*/*"))},enabled=!busy && password.length>=12) {Text(ctx.getString(R.string.natiq_ui_restore))}})
}

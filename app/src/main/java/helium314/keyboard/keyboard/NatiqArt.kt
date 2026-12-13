// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.*
import android.util.LruCache
import android.graphics.drawable.Drawable
import android.os.*
import android.provider.Settings.Global
import android.view.View
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.common.DefaultColors
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.math.sin

internal const val STUDIO = "natiq_studio:"
internal const val CATALOG = "https://raw.githubusercontent.com/hamamalquradi-afk/Natiq-Keyboard/refs/heads/integration/natiq-v1.0-simple-first/themes/v1/"
internal fun ByteArray.artHash() = MessageDigest.getInstance("SHA-256").digest(this)
    .joinToString("") { "%02x".format(it) }

@Serializable
data class StudioStyle(
    val name: String = "NATIQ", val art: String = "", val bg: Int = 0xff211d29.toInt(),
    val key: Int = 0xff443a50.toInt(), val function: Int = 0xff665773.toInt(),
    val accent: Int = 0xffcd87c0.toInt(), val text: Int = Color.WHITE,
    val suggestions: Int = Color.WHITE, val tools: Int = Color.WHITE,
    val effect: Int = 0, val speed: Int = 50, val density: Int = 12,
    val opacity: Int = 84, val light: Int = 100, val x: Int = 50, val y: Int = 50,
    val font: Int = 0, val scale: Int = 100, val shadow: Int = 0, val borders: Boolean = true,
    val photoAlpha: Int = 100, val blur: Int = 0
) {
    fun checked() = apply {
        require(listOf(bg,key,function,accent,text,suggestions,tools).all { Color.alpha(it)==255 })
        require(name.isNotBlank() && name.length <= 80 && (art.isEmpty() || art.matches(Regex("[a-f0-9]{64}"))))
        require(effect in 0..5 && speed in 1..100 && density in 1..32 && opacity in 35..100)
        require(light in 10..150 && x in 0..100 && y in 0..100 && scale in 70..125)
        require(photoAlpha in 0..100 && shadow in 0..8 && font in 0..3 && blur in 0..12)
    }

    fun colors(ctx: Context, style: String): DefaultColors {
        val bitmap = readArt(ctx, art)
        return DefaultColors(style, borders, accent, bg, ColorUtils.setAlphaComponent(key, opacity*255/100),
            function, key, text, text, suggestionText = suggestions,
            keyboardBackground = StudioDrawable(ctx, this, bitmap), studio = this)
    }
}

internal fun artDir(ctx: Context) = File(ctx.filesDir, "natiq-art")
// Keep only the current immutable photo across repeated keyboard layout switches.
private val lastPhoto = LruCache<String,Bitmap>(1)
internal fun readArt(ctx: Context, hash: String): Bitmap? {
    if (!hash.matches(Regex("[0-9a-f]{64}"))) return null
    val file = File(artDir(ctx),hash)
    if (file.length() !in 1L..2_097_152L) return null
    val cacheKey = hash+":"+file.lastModified()
    lastPhoto.get(cacheKey)?.let { return it }
    return runCatching {
        val data = file.readBytes()
        require(data.artHash() == hash)
        decodeArt(data).also { lastPhoto.put(cacheKey,it) }
    }.getOrNull()
}
internal fun decodeArt(data: ByteArray): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data,0,data.size,opts)
    require(opts.outWidth in 1..2048 && opts.outHeight in 1..2048)
    return requireNotNull(BitmapFactory.decodeByteArray(data,0,data.size))
}
internal fun saveArt(ctx: Context, data: ByteArray): String {
    require(data.size in 1..2_097_152)
    decodeArt(data)
    val hash = data.artHash()
    val dir = artDir(ctx).apply { mkdirs() }
    val tmp = File.createTempFile("art", ".part",dir)
    try {
        tmp.writeBytes(data)
        check(tmp.renameTo(File(dir,hash)))
    } finally { tmp.delete() }
    return hash
}

internal class GalleryItem(line: String) {
    val fields = line.split('|')
    val id = fields[0]
    val bytes = fields[6].toInt()
    val hash = fields[7]
    val motion = fields[5].toInt()
    fun title(ar: Boolean) = if (ar) fields[2]+" · "+fields[4] else fields[1]+" · "+fields[3]
    private fun color(i: Int) = Color.parseColor("#"+fields[i])
    fun style(ar: Boolean) = StudioStyle(title(ar),hash,color(8),color(9),color(10),color(11),effect=motion)
    fun download(ctx: Context) {
        require(id.matches(Regex("[0-9]{2}-[0-9]{2}")) && bytes in 1..2097152)
        val conn = URL(CATALOG+id+".webp").openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            check(conn.responseCode == 200)
            val data = ByteArray(bytes)
            java.io.DataInputStream(conn.inputStream).use { it.readFully(data); check(it.read() == -1) }
            check(data.artHash() == hash)
            saveArt(ctx,data)
        } finally { conn.disconnect() }
    }
}

internal fun studioStyle(ctx: Context, id: String): StudioStyle? {
    if (!id.startsWith(STUDIO)) return null
    return runCatching { Json.decodeFromString<StudioStyle>(ctx.prefs().getString(id,null)!!).checked() }.getOrNull()
}

/** Only draws behind keys. No input hooks or timer threads. */
internal class StudioDrawable(ctx: Context, private val s: StudioStyle, bitmap: Bitmap?) : Drawable(), Runnable {
    private val app = ctx.applicationContext
    private val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val low = (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val image = if (bitmap == null || s.blur == 0) bitmap else
        Bitmap.createScaledBitmap(bitmap,maxOf(1,bitmap.width/(s.blur*3)),maxOf(1,bitmap.height/(s.blur*3)),true)
    private val dst = RectF()
    private var nextCheck = 0L
    private var allowed = false
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        alpha = s.photoAlpha*255/100
        val v = s.light/100f
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(v,v,v,1f) })
    }
    private fun canMove(): Boolean {
        if (power.isPowerSaveMode || !power.isInteractive) return false
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return false
        val charge = (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return charge !in 0..15 && Global.getFloat(app.contentResolver,Global.ANIMATOR_DURATION_SCALE,1f)>0
    }
    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w<=0 || h<=0) return
        canvas.save()
        canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        canvas.clipRect(0f,0f,w,h)
        canvas.drawColor(s.bg)
        image?.let {
            val scale = maxOf(w/it.width,h/it.height)*1.15f
            val dx = (w-it.width*scale)*s.x/100
            val dy = (h-it.height*scale)*s.y/100
            dst.set(dx,dy,dx+it.width*scale,dy+it.height*scale)
            canvas.drawBitmap(it,null,dst,photo)
        }
        val now = SystemClock.uptimeMillis()
        if (s.effect>0 && isVisible) {
            if (now>=nextCheck) {
                allowed = canMove()
                nextCheck = now+3000
            }
            if (allowed) {
                val t = now.toDouble()*(s.speed+5)/500000
                paint.color = s.accent
                paint.strokeWidth = w/350f
                for (i in 1..s.density) {
                    val x = ((i*.618+sin(t+i)*.07)%1).toFloat()*w
                    val y = ((i*.371+t*(.5+i%3))%1).toFloat()*h
                    paint.alpha = (105+75*sin(t*9+i)).toInt()
                    when (s.effect) {
                        1 -> canvas.drawCircle(x,y,w*.007f,paint)
                        2 -> canvas.drawLine(x,y,x-w*.018f,y+h*.08f,paint)
                        3 -> {canvas.drawLine(x-9,y,x+9,y,paint); canvas.drawLine(x,y-9,x,y+9,paint)}
                        4 -> canvas.drawCircle(x,h-y,w*.032f,paint)
                        5 -> canvas.drawLine(0f,y,w,y+h*.15f,paint)
                    }
                }
                unscheduleSelf(this)
                scheduleSelf(this,now+if (low) 125L else 66L)
            }
        }
        canvas.restore()
    }
    override fun run() {
        val v = callback as? View
        if (isVisible && (v == null || (v.isShown && v.windowVisibility == View.VISIBLE))) invalidateSelf()
    }
    override fun setVisible(visible: Boolean,restart: Boolean): Boolean {
        if (!visible) unscheduleSelf(this) else nextCheck = 0
        return super.setVisible(visible,restart)
    }
    override fun setAlpha(alpha: Int) { photo.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { photo.colorFilter = filter }
    @Deprecated("Drawable") override fun getOpacity() = PixelFormat.OPAQUE
}

// A portable theme includes only the approved visual properties and one verified image.
// Never deserialize preference maps, scripts, URIs or paths from a shared theme.
internal fun exportTheme(ctx: Context, style: StudioStyle, out: java.io.OutputStream) {
    val data = if (style.art.isEmpty()) byteArrayOf() else File(artDir(ctx),style.checked().art).readBytes()
    if (data.isNotEmpty()) require(data.artHash()==style.art)
    java.io.DataOutputStream(out).apply {
        writeUTF("NATIQ-THEME-1")
        writeUTF(Json.encodeToString(StudioStyle.serializer(),style.checked()))
        writeInt(data.size)
        write(data)
        flush()
    }
}

internal fun importTheme(ctx:Context, input: java.io.InputStream): StudioStyle {
    val stream=java.io.DataInputStream(input)
    require(stream.readUTF()=="NATIQ-THEME-1")
    val style=Json.decodeFromString<StudioStyle>(stream.readUTF()).checked()
    val length=stream.readInt()
    require(length in 0..2097152 && (length==0)==style.art.isEmpty())
    val data=ByteArray(length)
    stream.readFully(data)
    require(stream.read()==-1)
    if(length>0) {
        require(style.art==data.artHash())
        saveArt(ctx,data)
    }
    return style
}

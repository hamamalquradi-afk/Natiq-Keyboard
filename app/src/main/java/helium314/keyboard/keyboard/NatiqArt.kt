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
import java.security.MessageDigest
import kotlin.math.sin

internal const val STUDIO = "natiq_studio:"
internal const val CATALOG = "https://raw.githubusercontent.com/hamamalquradi-afk/Natiq-Keyboard/refs/heads/integration/natiq-v1.0-simple-first/themes/v1/"
internal fun ByteArray.artHash() = MessageDigest.getInstance("SHA-256").digest(this)
    .joinToString("") { "%02x".format(java.util.Locale.ROOT,it) }

@Serializable
data class StudioStyle(
    val name: String = "NATIQ", val art: String = "", val bg: Int = 0xff211d29.toInt(),
    val key: Int = 0xff443a50.toInt(), val function: Int = 0xff665773.toInt(),
    val accent: Int = 0xffcd87c0.toInt(), val text: Int = Color.WHITE,
    val suggestions: Int = Color.WHITE, val tools: Int = Color.WHITE,
    val effect: Int = 0, val speed: Int = 50, val density: Int = 12,
    val opacity: Int = 84, val light: Int = 100, val x: Int = 50, val y: Int = 50,
    val font: Int = 0, val scale: Int = 100, val shadow: Int = 0, val borders: Boolean = true,
    val photoAlpha: Int = 100, val blur: Int = 0, val gif: Boolean = false,
    val radius: Int = -1, val outline: Int = 0, val motif: Int = 0,
    val fit: Boolean = false, val highlight: Boolean = true
) {
    fun checked() = apply {
        require(listOf(bg,key,function,accent,text,suggestions,tools).all { Color.alpha(it)==255 })
        require(name.isNotBlank() && name.length <= 80 && (art.isEmpty() || art.matches(Regex("[a-f0-9]{64}"))))
        require(radius in -1..32 && outline in 0..3 && (motif in 0..10 || motif in 101..116))
        require(!gif || art.isNotEmpty())
        require(effect != 8 || gif)
        require(effect in 0..8 && speed in 1..100 && density in 1..32 && opacity in 35..100)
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
fun trimStudioCache() = lastPhoto.evictAll()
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
    val plate get() = fields.size==27
    fun style(ar:Boolean):StudioStyle {
        val base=StudioStyle(title(ar),hash,color(8),color(9),color(10),color(11),effect=motion)
        return if(!plate)base else base.copy(radius=fields[16].toInt(),outline=fields[17].toInt(),
            font=fields[18].toInt(),opacity=fields[19].toInt(),shadow=fields[20].toInt(),
            tools=color(21),speed=fields[22].toInt(),density=fields[23].toInt()).checked()
    }

    suspend fun download(ctx:Context,wifi:Boolean,progress:(Long)->Unit) {
        val path=if(plate)"themes/v2/$id.webp" else "themes/v1/$id.webp"
        val dest=File(artDir(ctx),hash)
        val dir=artDir(ctx)
        check(dir.listFiles().orEmpty().sumOf { it.length() } + bytes <= 256L*1024*1024)
        ContentTransfer.fetch(ctx,ContentFile(ContentKind.ART,path,bytes.toLong(),hash),dest,wifi,progress)
        if (readArt(ctx,hash)==null) { dest.delete();error("Unsupported artwork") }
    }

    suspend fun thumbnail(ctx:Context,fetch:Boolean,wifi:Boolean):Bitmap? {
        require(plate)
        val file=ContentFile(ContentKind.FRAME,"themes/frames/$id.webp",fields[14].toLong(),fields[15])
        val cached=File(ctx.cacheDir,"plates/"+file.hash)
        val data=try {
            ctx.assets.open("plates/$id.webp").use { it.readBytes() }
        } catch (_:java.io.FileNotFoundException) {
            if(cached.isFile && (cached.length()!=file.bytes || cached.sha256()!=file.hash)) cached.delete()
            if(!cached.isFile && fetch)ContentTransfer.fetch(ctx,file,cached,wifi)
            if(cached.length()!=file.bytes)return null
            cached.readBytes()
        }
        require(data.size.toLong()==file.bytes && data.artHash()==file.hash)
        val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(data,0,data.size,opts)
        require(opts.outWidth in 1..384 && opts.outHeight in 1..192)
        return BitmapFactory.decodeByteArray(data,0,data.size)
    }
}

internal fun studioStyle(ctx: Context, id: String): StudioStyle? {
    if (!id.startsWith(STUDIO)) return null
    return runCatching { Json.decodeFromString<StudioStyle>(ctx.prefs().getString(id,null)!!).checked() }.getOrNull()
}

// Movie provides the same bounded software path on API 26 and newer. Never
// start an independent animation clock. The regular first frame is the fallback.
@Suppress("DEPRECATION")
internal fun animatedPhoto(data:ByteArray): Movie? {
    if(data.size !in 13..2097152 || data[0]!=71.toByte() || data[1]!=73.toByte() || data[2]!=70.toByte()) return null
    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(data,0,data.size,bounds)
    if(bounds.outMimeType!="image/gif" || bounds.outWidth !in 1..800 || bounds.outHeight !in 1..800) return null
    return Movie.decodeByteArray(data,0,data.size)?.takeIf {
        it.duration()>0 && it.width()==bounds.outWidth && it.height()==bounds.outHeight
    }
}

@Suppress("DEPRECATION")
private class PhotoFrames(private val movie: Movie, width:Int, height:Int) {
    private val buffer = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
    private val surface = Canvas(buffer).apply { scale(width.toFloat()/movie.width(),height.toFloat()/movie.height()) }
    private var lastTime = -1L
    fun frame(now:Long, speed:Int): Bitmap {
        if(lastTime<0 || now-lastTime>=80L) {
            buffer.eraseColor(Color.TRANSPARENT)
            movie.setTime(((now*speed/50)%movie.duration()).toInt())
            movie.draw(surface,0f,0f)
            lastTime=now
        }
        return buffer
    }
}

/** Only draws behind keys. No input hooks or timer threads. */
internal class StudioDrawable(ctx: Context, private val s: StudioStyle, bitmap: Bitmap?) : Drawable(), Runnable {
    private val app = ctx.applicationContext
    private val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val motionMode = ctx.prefs().getInt("nx_motion",1)
    private val low = (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val image = if (bitmap == null || s.blur == 0) bitmap else
        Bitmap.createScaledBitmap(bitmap,maxOf(1,bitmap.width/(s.blur*3)),maxOf(1,bitmap.height/(s.blur*3)),true)
    private val frames = image?.takeIf { s.effect==8 }?.let { still -> runCatching {
        val file = File(artDir(ctx),s.art)
        require(file.length() in 1..2097152L)
        val data=file.readBytes()
        require(data.artHash()==s.art)
        animatedPhoto(data)?.let { PhotoFrames(it,still.width,still.height) }
    }.getOrNull() }
    private val heart = Path().apply {
        moveTo(0f,1f)
        cubicTo(-2f,-.4f,-.6f,-1.5f,0f,-.55f)
        cubicTo(.6f,-1.5f,2f,-.4f,0f,1f)
        close()
    }
    private val plate = when (s.motif) { 0 -> null; in 101..116 -> FieldPlates.draw(s.motif); else -> StudioCollection.plate(s.motif) }
    private val dst = RectF()
    private var nextCheck = 0L
    private var allowed = false
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        alpha = s.photoAlpha*255/100
        val v = s.light/100f
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(v,v,v,1f) })
    }
    private fun canMove(): Boolean {
        if (motionMode==0 || power.isPowerSaveMode || !power.isInteractive) return false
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
        val now = SystemClock.uptimeMillis()
        val moving = isVisible && s.effect>0 && (s.effect!=8 || frames!=null)
        if (moving && now>=nextCheck) {
            allowed = try { canMove() } catch (_: SecurityException) { false }
            nextCheck = now+3000
        }
        val frame = if (moving && allowed) frames?.frame(now,s.speed) else null
        (frame ?: image)?.let {
            val scale = if (s.fit) minOf(w/it.width,h/it.height) else maxOf(w/it.width,h/it.height)*1.15f
            val dx = (w-it.width*scale)*s.x/100
            val dy = (h-it.height*scale)*s.y/100
            dst.set(dx,dy,dx+it.width*scale,dy+it.height*scale)
            canvas.drawBitmap(it,null,dst,photo)
        }
        plate?.let {
            canvas.save()
            canvas.scale(w/200f,h/100f)
            paint.style=Paint.Style.STROKE
            paint.strokeWidth=.65f
            paint.color=ColorUtils.setAlphaComponent(s.tools,90)
            canvas.drawPath(it,paint)
            paint.style=Paint.Style.FILL
            canvas.restore()
        }
        if (moving && allowed) {
            if (s.effect!=8) {
                val t = now.toDouble()*(s.speed+5)/500000
                paint.color = s.accent
                paint.strokeWidth = w/350f
                for (i in 1..(if(low || motionMode==2) minOf(6,s.density) else s.density)) {
                    val x = ((i*.618+sin(t+i)*.07)%1).toFloat()*w
                    val y = ((i*.371+t*(.5+i%3))%1).toFloat()*h
                    paint.alpha = (105+75*sin(t*9+i)).toInt()
                    when (s.effect) {
                        1 -> canvas.drawCircle(x,y,w*.007f,paint)
                        2 -> canvas.drawLine(x,y,x-w*.018f,y+h*.08f,paint)
                        3 -> {canvas.drawLine(x-9,y,x+9,y,paint); canvas.drawLine(x,y-9,x,y+9,paint)}
                        4 -> canvas.drawCircle(x,h-y,w*.032f,paint)
                        5 -> canvas.drawLine(0f,y,w,y+h*.15f,paint)
                        6 -> {
                            canvas.save()
                            canvas.translate(x,y)
                            canvas.scale(w*.014f,w*.014f)
                            canvas.drawPath(heart,paint)
                            canvas.restore()
                        }
                        7 -> {
                            canvas.save()
                            canvas.translate(x,y)
                            repeat(5) {
                                canvas.drawCircle(0f,w*.009f,w*.006f,paint)
                                canvas.rotate(72f)
                            }
                            canvas.restore()
                        }
                    }
                }
            }
            unscheduleSelf(this)
            scheduleSelf(this,now+when { low || motionMode==2 -> 125L; frames!=null -> 83L; else -> 66L })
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

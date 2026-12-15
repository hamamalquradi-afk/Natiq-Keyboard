// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Updates come only from the owner repository over HTTPS. No URLs in the index. */
internal object NatiqIndex {
    private const val LIMIT = 384 * 1024
    private const val ROOT = "app/src/preview/assets/natiq-gallery.tsv"
    private fun cache(context: Context) = AtomicFile(File(context.filesDir, "gallery-v1.tsv"))

    fun validate(base: List<String>, data: ByteArray): List<String> {
        require(data.size in 1..LIMIT)
        val rows = data.decodeToString(throwOnInvalidSequence=true).trimEnd('\r','\n').lines()
        require(rows.size >= base.size && rows.take(base.size) == base)
        val groups = base.map { it.split('|').slice(1..2) }.toSet()
        val ids = hashSetOf<String>()
        val hashes = hashSetOf<String>()
        val day = java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.US).apply { isLenient=false }
        rows.forEachIndexed { index,row ->
            val item = GalleryItem(row)
            val f = item.fields
            require(ids.add(item.id) && hashes.add(item.hash))
            if (index >= base.size) {
                require(f.size==14 && f[13]=="GPL-3.0-only" && f.slice(1..2) in groups)
                require(item.id.matches(Regex("[0-9]{2}-[0-9]{2}")) && item.motion in 0..5)
                require(item.bytes in 1..2097152 && item.hash.matches(Regex("[0-9a-f]{64}")))
                require(f.slice(8..11).all { it.matches(Regex("[0-9a-fA-F]{6}")) })
                require(f.slice(3..4).all { name -> name.isNotBlank() && name.length<=36 &&
                    name.all { it.isLetterOrDigit() || it in " -." } })
                require(f[12].matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) && day.parse(f[12])!=null)
                item.style(false).checked()
                item.style(true).checked()
            }
        }
        return rows
    }

    fun local(ctx:Context, base:List<String>) = runCatching {
        validate(base,cache(ctx).run { require(baseFile.length() in 1L..LIMIT.toLong()); readFully() })
    }.getOrDefault(base)

    fun refresh(ctx:Context, current:List<String>): List<String> {
        val connection = URL(CATALOG.substringBefore("themes/v1/")+ROOT).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=10000
            connection.readTimeout=15000
            check(connection.responseCode==200)
            val bytes = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val block = ByteArray(8192)
                while(true) {
                    val n=input.read(block)
                    if(n<0) break
                    require(n>0 && out.size()+n<=LIMIT)
                    out.write(block,0,n)
                }
                out.toByteArray()
            }
            val rows=validate(current,bytes)
            if (rows.size>current.size) {
                val file=cache(ctx)
                val stream=file.startWrite()
                try {
                    stream.write(bytes)
                    file.finishWrite(stream)
                } catch(e:Exception) {
                    file.failWrite(stream)
                    throw e
                }
            }
            return rows
        } finally { connection.disconnect() }
    }
}

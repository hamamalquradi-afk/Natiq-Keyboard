// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer

/** Input bounds for the existing JSON palette format, not background images. */
internal object NatiqThemeImport {
    const val MAX_BYTES = 256 * 1024

    fun readUtf8(input: InputStream): String? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - output.size()))
            if (read < 0) break
            if (read == 0 || output.size() + read > MAX_BYTES) return null
            output.write(buffer, 0, read)
        }
        if (output.size() == 0) return null
        return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output.toByteArray()))
            .toString().removePrefix("\ufeff")
    }

    fun fromClipboard(text: CharSequence?): String? {
        if (text.isNullOrEmpty() || text.length > MAX_BYTES) return null
        val value = text.toString()
        return value.takeIf { it.toByteArray(Charsets.UTF_8).size <= MAX_BYTES }
    }
}

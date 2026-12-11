// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Private storage for authenticated clipboard assets, outside the legacy FileProvider and backup
 * roots. Run I/O off the main thread; the caller closes its input and retains the returned opaque ID
 * only after recording the corresponding clipboard row. No plaintext is written to disk.
 * The production owner should keep one active instance per directory to serialize file access.
 */
internal class ClipboardMediaStore(
    context: Context,
    private val crypto: ClipboardMediaCrypto,
) {
    private val directory = File(context.noBackupFilesDir, "natiq-clipboard-media-v1")

    fun put(input: InputStream, canAccess: () -> Boolean): UUID {
        requireAccess(canAccess)
        val content = readBounded(input, ClipboardMediaCrypto.MAX_CONTENT_BYTES)
        val id = UUID.randomUUID()
        val envelope = try {
            crypto.seal(id, content)
        } finally {
            content.fill(0)
        }
        return synchronized(this) { persist(id, envelope, canAccess) }
    }

    private fun persist(id: UUID, envelope: ByteArray, canAccess: () -> Boolean): UUID {
        requireAccess(canAccess)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory)
            throw IOException("Cannot create private clipboard media store")
        val target = file(id)
        if (target.baseFile.exists()) throw IOException("Duplicate clipboard media ID")
        val output = target.startWrite()
        try {
            output.write(envelope)
            requireAccess(canAccess)
            // AtomicFile's completion can log rather than propagate failed sync/rename;
            // check the committed bytes below before giving the caller a usable ID.
            target.finishWrite(output)
        } catch (e: Exception) {
            target.failWrite(output)
            target.delete()
            throw e
        }
        try {
            if (!target.openRead().use { matches(it, envelope) }) throw IOException("Clipboard media was not committed")
            requireAccess(canAccess)
            return id
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /** Caller owns the returned buffer and should clear it when it is no longer needed. */
    @Synchronized
    fun read(id: UUID, canAccess: () -> Boolean): ByteArray {
        requireAccess(canAccess)
        val envelope = file(id).openRead().use { readBounded(it, ClipboardMediaCrypto.MAX_ENVELOPE_BYTES) }
        val decoded = crypto.open(id, envelope)
        try {
            requireAccess(canAccess)
            return decoded
        } catch (e: Exception) {
            decoded.fill(0)
            throw e
        }
    }

    /** Used by the owning clipboard transaction when a row is not saved or is deleted. */
    @Synchronized
    fun delete(id: UUID) = file(id).delete()

    @Synchronized
    fun length(id: UUID): Long = file(id).baseFile.length()

    @Synchronized
    fun removeOrphans(retained: Set<UUID>) {
        if (!directory.isDirectory) return
        val candidates = directory.listFiles().orEmpty().mapNotNull {
            parseClipboardMediaUuid(it.name.substringBefore(".ncm"))
                ?.takeIf { id -> it.name in listOf("$id.ncm", "$id.ncm.new", "$id.ncm.bak") }
        }.toSet()
        (candidates - retained).forEach { file(it).delete() }
    }

    private fun file(id: UUID) = AtomicFile(File(directory, "$id.ncm"))

    private fun requireAccess(canAccess: () -> Boolean) {
        if (!canAccess()) throw FileNotFoundException("Clipboard media unavailable")
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val result = WipeableBuffer(maxBytes)
        try {
            while (true) {
                val remaining = maxBytes - result.size()
                // Read one extra byte to distinguish exact-limit input from oversized input.
                val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
                if (count < 0) return result.toByteArray()
                if (count == 0 || count > remaining) throw IOException("Invalid clipboard media size")
                result.write(buffer, 0, count)
            }
        } finally {
            buffer.fill(0)
            result.wipe()
        }
    }

    private fun matches(input: InputStream, expected: ByteArray): Boolean {
        val buffer = ByteArray(8192)
        var offset = 0
        while (offset < expected.size) {
            val count = input.read(buffer, 0, minOf(buffer.size, expected.size - offset))
            if (count <= 0) return false
            for (i in 0 until count) if (buffer[i] != expected[offset + i]) return false
            offset += count
        }
        return input.read() == -1
    }

    private class WipeableBuffer(private val maxBytes: Int) {
        private var bytes = ByteArray(minOf(8192, maxBytes))
        private var used = 0
        fun size() = used
        fun toByteArray() = bytes.copyOf(used)
        fun wipe() = bytes.fill(0)
        fun write(source: ByteArray, offset: Int, count: Int) {
            val needed = used + count // readBounded has already checked the limit
            if (needed > bytes.size) {
                val previous = bytes
                bytes = previous.copyOf(maxOf(needed, minOf(maxBytes, previous.size * 2)))
                previous.fill(0)
            }
            source.copyInto(bytes, used, offset, offset + count)
            used = needed
        }
    }
}

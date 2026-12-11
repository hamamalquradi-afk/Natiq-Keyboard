// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Authenticated envelope for small, fully buffered clipboard media. Not used by legacy storage.
 * Callers must bound input before buffering it and use a random, stable ID per media asset.
 * Decryption returns bytes only after the whole envelope has been authenticated.
 */
internal class ClipboardMediaCrypto(private val key: SecretKey) {
    fun seal(id: UUID, content: ByteArray): ByteArray {
        checkSize(content.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv.size != IV_BYTES) throw GeneralSecurityException("Unsupported clipboard media IV")
        cipher.updateAAD(context(id))
        val envelope = ByteArray(content.size + ENVELOPE_OVERHEAD)
        envelope[0] = VERSION
        iv.copyInto(envelope, 1)
        val written = cipher.doFinal(content, 0, content.size, envelope, HEADER_BYTES)
        if (written != content.size + TAG_BYTES) throw GeneralSecurityException("Invalid media envelope size")
        return envelope
    }

    fun open(id: UUID, envelope: ByteArray): ByteArray {
        checkSize(envelope.size - ENVELOPE_OVERHEAD)
        if (envelope[0] != VERSION) throw GeneralSecurityException("Unsupported clipboard media envelope")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, envelope, 1, IV_BYTES))
        cipher.updateAAD(context(id))
        // No update() output or stream available to the caller before doFinal() verifies the tag.
        return cipher.doFinal(envelope, HEADER_BYTES, envelope.size - HEADER_BYTES)
    }

    private fun checkSize(size: Int) {
        if (size !in 1..MAX_CONTENT_BYTES)
            throw GeneralSecurityException("Clipboard media exceeds bounded envelope size")
    }

    private fun context(id: UUID): ByteArray =
        ByteBuffer.allocate(DOMAIN.size + 2 * Long.SIZE_BYTES)
            .put(DOMAIN).putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).array()

    companion object {
        // This is a per-buffer engineering limit, not a history retention limit.
        const val MAX_CONTENT_BYTES = 8 * 1024 * 1024
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VERSION: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val HEADER_BYTES = 1 + IV_BYTES
        const val ENVELOPE_OVERHEAD = HEADER_BYTES + TAG_BYTES
        const val MAX_ENVELOPE_BYTES = MAX_CONTENT_BYTES + ENVELOPE_OVERHEAD
        private val DOMAIN = "NATIQ/clipboard/media/v1/".toByteArray(Charsets.UTF_8)
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal fun interface ClipboardKeyProvider {
    fun key(allowCreate: Boolean): SecretKey
}

internal object AndroidClipboardKeyProvider : ClipboardKeyProvider {
    private const val ALIAS = "natiq.preview.clipboard.text.v1"

    @Synchronized override fun key(allowCreate: Boolean): SecretKey {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            throw GeneralSecurityException("Clipboard encryption requires Android 6")
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null)
        if (existing is SecretKey) return existing
        if (!allowCreate || store.containsAlias(ALIAS))
            throw GeneralSecurityException("Clipboard key unavailable")
        val spec = KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }
}

internal class ClipboardTextCrypto(private val key: SecretKey, purpose: Purpose = Purpose.TEXT) {
    internal enum class Purpose(val domain: String) {
        TITLE("NATIQ/clipboard/title/v1/"), TEXT("NATIQ/clipboard/text/v1/"), FOLDER("NATIQ/clipboard/folder/v1/"),
    }

    private val domain = purpose.domain.toByteArray(Charsets.UTF_8)

    private fun context(rowId: Long): ByteArray =
        ByteBuffer.allocate(domain.size + Long.SIZE_BYTES).put(domain).putLong(rowId).array()

    fun seal(rowId: Long, text: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv.size != IV_BYTES) throw GeneralSecurityException("Unsupported clipboard IV")
        cipher.updateAAD(context(rowId))
        val bytes = text.toByteArray(Charsets.UTF_8)
        try {
            val envelope = ByteArray(1 + IV_BYTES + bytes.size + TAG_BITS / 8)
            envelope[0] = VERSION
            iv.copyInto(envelope, 1)
            return cipher.finishClipboard(bytes, 0, envelope, 1 + IV_BYTES)
        } finally {
            bytes.fill(0)
        }
    }

    fun open(rowId: Long, sealed: ByteArray): String {
        if (sealed.size < 1 + IV_BYTES + TAG_BITS / 8 || sealed[0] != VERSION)
            throw GeneralSecurityException("Invalid clipboard envelope")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 1, IV_BYTES))
        cipher.updateAAD(context(rowId))
        val text = cipher.finishClipboard(sealed, 1 + IV_BYTES, ByteArray(sealed.size - 1 - IV_BYTES - TAG_BITS / 8), 0)
        return try {
            text.toString(Charsets.UTF_8)
        } finally {
            text.fill(0)
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

// Android 8 KeyStoreCryptoOperationChunkedStreamer.update can discard the middle
// output of a call spanning >2 internal 64 KiB chunks. Feed bounded updates.
// One IV, one AAD and one final tag per original v1 envelope. Never publish
// partially decrypted data, including when the provider returns early output.
internal fun Cipher.finishClipboard(input: ByteArray, start: Int, output: ByteArray, offset: Int): ByteArray {
    val block = 32 * 1024
    var read = start
    var written = offset
    try {
        while (input.size - read > block) {
            written += update(input, read, block, output, written)
            read += block
        }
        written += doFinal(input, read, input.size - read, output, written)
        if (written != output.size) throw GeneralSecurityException("Incomplete clipboard envelope")
        return output
    } catch (failure: Exception) {
        output.fill(0)
        throw failure
    }
}

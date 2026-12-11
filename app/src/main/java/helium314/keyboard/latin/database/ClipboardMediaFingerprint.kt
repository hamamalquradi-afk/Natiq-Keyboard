// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.FilterInputStream
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

internal object AndroidClipboardMediaFingerprintKey : ClipboardKeyProvider {
    private const val ALIAS = "natiq.preview.clipboard.media.match.v1"

    @Synchronized override fun key(allowCreate: Boolean): SecretKey {
        if (Build.VERSION.SDK_INT < 23) throw GeneralSecurityException("Protected clipboard index unavailable")
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keystore.getKey(ALIAS, null)
        if (existing is SecretKey) return existing
        if (!allowCreate || keystore.containsAlias(ALIAS))
            throw GeneralSecurityException("Protected clipboard index unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            .apply {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build())
            }.generateKey()
    }
}

internal class ClipboardMediaFingerprint(private val key: SecretKey) {
    fun watch(input: InputStream, mime: String): FingerprintingInput = FingerprintingInput(input, start(mime))

    fun matches(bytes: ByteArray, mime: String, fingerprint: String): Boolean =
        start(mime).doFinal(bytes).hex() == fingerprint

    private fun start(mime: String): Mac = Mac.getInstance("HmacSHA256").apply {
        init(key)
        update("NATIQ/clipboard/media-match/v1/".toByteArray(Charsets.US_ASCII))
        update(mime.toByteArray(Charsets.US_ASCII))
        update(0.toByte())
    }

    internal class FingerprintingInput(input: InputStream, private val mac: Mac) : FilterInputStream(input) {
        override fun read(): Int {
            val byte = super.read()
            if (byte >= 0) mac.update(byte.toByte())
            return byte
        }

        override fun read(bytes: ByteArray, offset: Int, count: Int): Int {
            val length = super.read(bytes, offset, count)
            if (length > 0) mac.update(bytes, offset, length)
            return length
        }

        fun finish(): String = mac.doFinal().hex()
    }
}

private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

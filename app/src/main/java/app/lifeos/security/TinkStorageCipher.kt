package app.lifeos.security

import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * [StorageCipher] implementation backed by Google Tink [StreamingAead]
 * (`AES256_GCM_HKDF_4KB`), providing authenticated streaming encryption with
 * per-file relative-path AAD binding.
 */
class TinkStorageCipher(
    keysetHandle: KeysetHandle
) : StorageCipher {

    private val streamingAead: StreamingAead

    init {
        KeyEnvelopeCrypto.ensureTinkRegistered()
        streamingAead = keysetHandle.getPrimitive(
            RegistryConfiguration.get(),
            StreamingAead::class.java
        )
    }

    override fun encrypt(plainBytes: ByteArray, associatedData: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(plainBytes.size + HEADER_AND_TAG_OVERHEAD_ESTIMATE)
        streamingAead.newEncryptingStream(out, associatedData).use { encStream ->
            if (plainBytes.isNotEmpty()) {
                encStream.write(plainBytes)
            }
        }
        return out.toByteArray()
    }

    override fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray): ByteArray {
        val input = ByteArrayInputStream(cipherBytes)
        return streamingAead.newDecryptingStream(input, associatedData).use { decStream ->
            decStream.readBytes()
        }
    }

    override fun wrapOutputStream(
        output: OutputStream,
        associatedData: ByteArray
    ): OutputStream = streamingAead.newEncryptingStream(output, associatedData)

    override fun wrapInputStream(
        input: InputStream,
        associatedData: ByteArray
    ): InputStream = streamingAead.newDecryptingStream(input, associatedData)

    private companion object {
        const val HEADER_AND_TAG_OVERHEAD_ESTIMATE = 64
    }
}

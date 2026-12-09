package app.lifeos.security

import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for encrypting/decrypting all local day-mirror files and media attachments.
 * Phase 1 uses [NoOpCipher]; Phase 8 replaces the binding with a Google Tink StreamingAead cipher.
 */
interface StorageCipher {
    fun encrypt(plainBytes: ByteArray, associatedData: ByteArray = ByteArray(0)): ByteArray
    fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray = ByteArray(0)): ByteArray
    fun wrapOutputStream(output: OutputStream, associatedData: ByteArray = ByteArray(0)): OutputStream
    fun wrapInputStream(input: InputStream, associatedData: ByteArray = ByteArray(0)): InputStream
}

@Singleton
class NoOpCipher @Inject constructor() : StorageCipher {

    override fun encrypt(plainBytes: ByteArray, associatedData: ByteArray): ByteArray =
        plainBytes.copyOf()

    override fun decrypt(cipherBytes: ByteArray, associatedData: ByteArray): ByteArray =
        cipherBytes.copyOf()

    override fun wrapOutputStream(output: OutputStream, associatedData: ByteArray): OutputStream =
        output

    override fun wrapInputStream(input: InputStream, associatedData: ByteArray): InputStream =
        input
}

package app.lifeos.security

import app.lifeos.core.model.EventEnvelope
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.StreamingAead
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import java.security.MessageDigest
import javax.crypto.AEADBadTagException

class KeyEnvelopeCryptoTest {

    private val json = EventEnvelope.DefaultJson

    @Test
    fun generateMasterKey_andFingerprintPrefix_areValidAndDeterministic() {
        val mk1 = KeyEnvelopeCrypto.generateMasterKey()
        val mk2 = KeyEnvelopeCrypto.generateMasterKey()

        assertEquals(KeyEnvelopeCrypto.MASTER_KEY_BYTES, mk1.size)
        assertEquals(KeyEnvelopeCrypto.MASTER_KEY_BYTES, mk2.size)
        assertFalse("Two generated master keys must differ", mk1.contentEquals(mk2))

        val fp1 = KeyEnvelopeCrypto.masterKeyFingerprintPrefix(mk1)
        val fp1Again = KeyEnvelopeCrypto.masterKeyFingerprintPrefix(mk1)
        assertEquals(16, fp1.length)
        assertTrue("Fingerprint must be lowercase hex", fp1.matches(Regex("^[0-9a-f]{16}$")))
        assertEquals(fp1, fp1Again)

        val expectedSha256HexPrefix = MessageDigest.getInstance("SHA-256")
            .digest(mk1)
            .take(8)
            .joinToString("") { "%02x".format(it) }
        assertEquals(expectedSha256HexPrefix, fp1)
    }

    @Test
    fun streamingAeadKeyset_wrapUnwrapParse_andWrongMasterKeyRejection() {
        val masterKey = KeyEnvelopeCrypto.generateMasterKey()
        val wrongMasterKey = KeyEnvelopeCrypto.generateMasterKey()
        val keysetBytes = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
        assertTrue(keysetBytes.isNotEmpty())

        val wrapped = KeyEnvelopeCrypto.wrapDekKeyset(masterKey, keysetBytes)
        assertEquals(WrappedDekKeyset.CURRENT_VERSION, wrapped.version)
        assertEquals(WrappedDekKeyset.ALG_AES_256_GCM, wrapped.alg)
        assertEquals(WrappedDekKeyset.DEFAULT_AAD, wrapped.aad)

        // Verify JSON round-trip of WrappedDekKeyset
        val serialized = json.encodeToString(wrapped)
        val deserialized = json.decodeFromString<WrappedDekKeyset>(serialized)
        assertEquals(wrapped, deserialized)

        val unwrapped = KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, deserialized)
        assertArrayEquals(keysetBytes, unwrapped)

        // Parse into Tink KeysetHandle and verify StreamingAead primitive is obtainable
        val handle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(unwrapped)
        assertNotNull(handle)
        val streamingAead = handle.getPrimitive(RegistryConfiguration.get(), StreamingAead::class.java)
        assertNotNull(streamingAead)

        // Wrong master key must fail GCM authentication
        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelopeCrypto.unwrapDekKeyset(wrongMasterKey, wrapped)
        }

        // Tampered AAD must fail GCM authentication
        val tamperedAad = wrapped.copy(aad = "tampered-aad")
        assertThrows(GeneralSecurityException::class.java) {
            KeyEnvelopeCrypto.unwrapDekKeyset(masterKey, tamperedAad)
        }
    }

    @Test
    fun passphraseWrapping_defaultScryptParamsAndRoundTrip() {
        // Verify production default scrypt constants
        val defaultParams = ScryptParams()
        assertEquals(32768, defaultParams.n)
        assertEquals(8, defaultParams.r)
        assertEquals(1, defaultParams.p)
        assertEquals(32, defaultParams.dkLen)

        // Use fast scrypt params for unit tests
        val fastTestParams = ScryptParams(n = 1024, r = 8, p = 1, dkLen = 32)
        val masterKey = KeyEnvelopeCrypto.generateMasterKey()
        val passphrase = "correct-horse-battery-staple!"

        val wrapped = KeyEnvelopeCrypto.wrapMasterKeyWithPassphrase(
            masterKey = masterKey,
            passphrase = passphrase,
            params = fastTestParams
        )
        assertEquals(WrappedMasterKeyPassphrase.CURRENT_VERSION, wrapped.version)
        assertEquals(WrappedMasterKeyPassphrase.KDF_SCRYPT, wrapped.kdf)
        assertEquals(fastTestParams, wrapped.kdfParams)
        assertEquals(WrappedMasterKeyPassphrase.DEFAULT_AAD, wrapped.aad)

        // Verify JSON round-trip of WrappedMasterKeyPassphrase
        val serialized = json.encodeToString(wrapped)
        val deserialized = json.decodeFromString<WrappedMasterKeyPassphrase>(serialized)
        assertEquals(wrapped, deserialized)

        val unwrapped = KeyEnvelopeCrypto.unwrapMasterKeyWithPassphrase(passphrase, deserialized)
        assertArrayEquals(masterKey, unwrapped)

        // Wrong passphrase must fail GCM tag verification
        assertThrows(AEADBadTagException::class.java) {
            KeyEnvelopeCrypto.unwrapMasterKeyWithPassphrase("wrong-passphrase", deserialized)
        }
    }
}

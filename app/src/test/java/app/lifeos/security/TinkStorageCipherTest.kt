package app.lifeos.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.util.Random

class TinkStorageCipherTest {

    private lateinit var cipher: TinkStorageCipher

    @Before
    fun setUp() {
        val keysetBytes = KeyEnvelopeCrypto.generateStreamingAeadKeysetBytes()
        val handle = KeyEnvelopeCrypto.parseStreamingAeadKeyset(keysetBytes)
        cipher = TinkStorageCipher(handle)
    }

    @Test
    fun encryptDecrypt_emptySmallAndMultiChunkPayloads_roundTripExactly() {
        val aad = "days/2026-12-10/events_screen.jsonl".toByteArray(StandardCharsets.UTF_8)

        // 1. Empty payload
        val emptyPlain = ByteArray(0)
        val emptyCipher = cipher.encrypt(emptyPlain, aad)
        assertTrue("Ciphertext must contain Tink header/tag overhead", emptyCipher.isNotEmpty())
        assertArrayEquals(emptyPlain, cipher.decrypt(emptyCipher, aad))

        // 2. Small UTF-8 payload
        val smallPlain = """{"id":"ev-1","stream":"screen"}""".toByteArray(StandardCharsets.UTF_8)
        val smallCipher = cipher.encrypt(smallPlain, aad)
        assertFalse(smallPlain.contentEquals(smallCipher))
        assertArrayEquals(smallPlain, cipher.decrypt(smallCipher, aad))

        // 3. Multi-chunk payload (> 100 KB across many 4 KB HKDF segments)
        val largePlain = ByteArray(128 * 1024).also { Random(42L).nextBytes(it) }
        val largeCipher = cipher.encrypt(largePlain, aad)
        assertTrue(largeCipher.size > largePlain.size)
        assertArrayEquals(largePlain, cipher.decrypt(largeCipher, aad))
    }

    @Test
    fun wrapOutputAndInputStream_multiChunkStreaming_roundTripsExactly() {
        val aad = "days/2026-12-10/media/photo_120000.webp".toByteArray(StandardCharsets.UTF_8)
        val plain = ByteArray(150 * 1024).also { Random(99L).nextBytes(it) }

        val encryptedOut = ByteArrayOutputStream()
        cipher.wrapOutputStream(encryptedOut, aad).use { streamOut ->
            // Write in irregular chunk sizes to exercise Tink segment buffering
            var offset = 0
            val chunkSize = 1_337
            while (offset < plain.size) {
                val len = minOf(chunkSize, plain.size - offset)
                streamOut.write(plain, offset, len)
                offset += len
            }
        }

        val cipherBytes = encryptedOut.toByteArray()
        assertFalse(plain.contentEquals(cipherBytes))

        val decryptedOut = ByteArrayOutputStream()
        cipher.wrapInputStream(ByteArrayInputStream(cipherBytes), aad).use { streamIn ->
            val buf = ByteArray(2_048)
            while (true) {
                val read = streamIn.read(buf)
                if (read <= 0) break
                decryptedOut.write(buf, 0, read)
            }
        }

        assertArrayEquals(plain, decryptedOut.toByteArray())
    }

    @Test
    fun decrypt_wrongAad_throwsAuthenticationError() {
        val correctAad = "days/2026-12-10/tasks.json".toByteArray(StandardCharsets.UTF_8)
        val wrongAad = "days/2026-12-11/tasks.json".toByteArray(StandardCharsets.UTF_8)
        val plain = "sensitive journal text".toByteArray(StandardCharsets.UTF_8)

        val cipherBytes = cipher.encrypt(plain, correctAad)

        assertThrows(Exception::class.java) {
            try {
                cipher.decrypt(cipherBytes, wrongAad)
            } catch (e: IOException) {
                throw e
            } catch (e: GeneralSecurityException) {
                throw e
            }
        }
    }

    @Test
    fun decrypt_tamperedCiphertext_throwsAuthenticationError() {
        val aad = "days/2026-12-10/journal.json".toByteArray(StandardCharsets.UTF_8)
        val plain = ByteArray(16 * 1024).also { Random(7L).nextBytes(it) }
        val cipherBytes = cipher.encrypt(plain, aad)

        // Flip a bit near the end of the ciphertext (inside an encrypted segment / tag)
        val tampered = cipherBytes.copyOf()
        val targetIndex = tampered.size - 10
        tampered[targetIndex] = (tampered[targetIndex].toInt() xor 0x01).toByte()

        assertThrows(Exception::class.java) {
            try {
                cipher.decrypt(tampered, aad)
            } catch (e: IOException) {
                throw e
            } catch (e: GeneralSecurityException) {
                throw e
            }
        }
    }
}

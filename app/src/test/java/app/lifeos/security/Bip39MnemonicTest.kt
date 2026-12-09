package app.lifeos.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.security.SecureRandom

class Bip39MnemonicTest {

    @Test
    fun officialVector_allZeros256Bit() {
        val entropy = ByteArray(32) { 0x00 }
        val expectedPhrase =
            "abandon abandon abandon abandon abandon abandon abandon abandon " +
                "abandon abandon abandon abandon abandon abandon abandon abandon " +
                "abandon abandon abandon abandon abandon abandon abandon art"

        val words = Bip39Mnemonic.entropyToMnemonic(entropy, wordlist)
        assertEquals(Bip39Mnemonic.WORD_COUNT, words.size)
        assertEquals(expectedPhrase, words.joinToString(" "))

        val decoded = Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
        assertArrayEquals(entropy, decoded)
    }

    @Test
    fun officialVector_0x7fRepeated256Bit() {
        val entropy = ByteArray(32) { 0x7F.toByte() }
        val expectedPhrase =
            "legal winner thank year wave sausage worth useful " +
                "legal winner thank year wave sausage worth useful " +
                "legal winner thank year wave sausage worth title"

        val words = Bip39Mnemonic.entropyToMnemonic(entropy, wordlist)
        assertEquals(expectedPhrase, words.joinToString(" "))

        val decoded = Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
        assertArrayEquals(entropy, decoded)
    }

    @Test
    fun officialVector_0x80Repeated256Bit() {
        val entropy = ByteArray(32) { 0x80.toByte() }
        val expectedPhrase =
            "letter advice cage absurd amount doctor acoustic avoid " +
                "letter advice cage absurd amount doctor acoustic avoid " +
                "letter advice cage absurd amount doctor acoustic bless"

        val words = Bip39Mnemonic.entropyToMnemonic(entropy, wordlist)
        assertEquals(expectedPhrase, words.joinToString(" "))

        val decoded = Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
        assertArrayEquals(entropy, decoded)
    }

    @Test
    fun randomEntropyRoundTrip_andParsePhraseNormalization() {
        val entropy = ByteArray(32).also { SecureRandom().nextBytes(it) }

        val words = Bip39Mnemonic.entropyToMnemonic(entropy, wordlist)
        assertEquals(Bip39Mnemonic.WORD_COUNT, words.size)

        val messyPhrase = buildString {
            append("  \n\t ")
            words.forEachIndexed { index, word ->
                append(if (index % 2 == 0) word.uppercase() else word)
                append(if (index % 4 == 3) "\n  " else "   ")
            }
            append("\t\n")
        }

        val parsed = Bip39Mnemonic.parsePhrase(messyPhrase)
        assertEquals(words, parsed)

        val decoded = Bip39Mnemonic.mnemonicToEntropy(parsed, wordlist)
        assertArrayEquals(entropy, decoded)
    }

    @Test
    fun parsePhrase_blankInputReturnsEmptyList() {
        assertTrue(Bip39Mnemonic.parsePhrase("").isEmpty())
        assertTrue(Bip39Mnemonic.parsePhrase("   \n\t  ").isEmpty())
    }

    @Test
    fun mnemonicToEntropy_rejectsInvalidChecksum() {
        val badChecksumWords = Bip39Mnemonic.parsePhrase(
            "abandon abandon abandon abandon abandon abandon abandon abandon " +
                "abandon abandon abandon abandon abandon abandon abandon abandon " +
                "abandon abandon abandon abandon abandon abandon abandon abandon"
        )

        val ex = assertThrows(IllegalArgumentException::class.java) {
            Bip39Mnemonic.mnemonicToEntropy(badChecksumWords, wordlist)
        }
        assertTrue(ex.message.orEmpty().contains("checksum", ignoreCase = true))
    }

    @Test
    fun mnemonicToEntropy_rejectsWrongWordCount() {
        assertThrows(IllegalArgumentException::class.java) {
            Bip39Mnemonic.mnemonicToEntropy(List(12) { "abandon" }, wordlist)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Bip39Mnemonic.mnemonicToEntropy(List(25) { "abandon" }, wordlist)
        }
    }

    @Test
    fun mnemonicToEntropy_rejectsUnknownWord() {
        val words = MutableList(24) { "abandon" }
        words[23] = "notabip39word"

        val ex = assertThrows(IllegalArgumentException::class.java) {
            Bip39Mnemonic.mnemonicToEntropy(words, wordlist)
        }
        assertTrue(ex.message.orEmpty().contains("Unknown BIP-39 word"))
    }

    @Test
    fun entropyToMnemonic_rejectsWrongEntropyLength() {
        assertThrows(IllegalArgumentException::class.java) {
            Bip39Mnemonic.entropyToMnemonic(ByteArray(16), wordlist)
        }
    }

    companion object {
        private lateinit var wordlist: List<String>

        @JvmStatic
        @BeforeClass
        fun loadBip39Wordlist() {
            val candidates = listOf(
                File("src/main/res/raw/bip39_english.txt"),
                File("app/src/main/res/raw/bip39_english.txt")
            )
            val file = candidates.firstOrNull { it.exists() && it.isFile }
                ?: error("Could not locate bip39_english.txt in ${candidates.map { it.absolutePath }}")

            wordlist = file.inputStream().use { Bip39Mnemonic.loadWordlist(it) }
            assertEquals(Bip39Mnemonic.WORDLIST_SIZE, wordlist.size)
            assertEquals("abandon", wordlist.first())
            assertEquals("zoo", wordlist.last())
        }
    }
}

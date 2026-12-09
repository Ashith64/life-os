package app.lifeos.security

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure Kotlin BIP-39 encoder/decoder for 256-bit (32-byte) master key entropy <-> 24-word
 * English recovery phrases with 8-bit SHA-256 checksum validation.
 */
object Bip39Mnemonic {

    const val ENTROPY_BYTES = 32
    const val WORD_COUNT = 24
    const val WORDLIST_SIZE = 2048
    private const val BITS_PER_WORD = 11

    fun loadWordlist(inputStream: InputStream): List<String> {
        val words = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).useLines { seq ->
            seq.map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
                .toList()
        }
        require(words.size == WORDLIST_SIZE) {
            "Expected $WORDLIST_SIZE BIP-39 words, found ${words.size}."
        }
        return words
    }

    fun parsePhrase(rawPhrase: String): List<String> {
        val trimmed = rawPhrase.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed
            .split(WHITESPACE_REGEX)
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
    }

    fun entropyToMnemonic(
        entropy: ByteArray,
        wordlist: List<String>
    ): List<String> {
        require(entropy.size == ENTROPY_BYTES) {
            "BIP-39 24-word mnemonic requires exactly $ENTROPY_BYTES bytes of entropy, was ${entropy.size}."
        }
        require(wordlist.size == WORDLIST_SIZE) {
            "BIP-39 wordlist must contain exactly $WORDLIST_SIZE words, was ${wordlist.size}."
        }

        val checksumByte = MessageDigest.getInstance("SHA-256").digest(entropy)[0]
        val combined = ByteArray(ENTROPY_BYTES + 1)
        System.arraycopy(entropy, 0, combined, 0, ENTROPY_BYTES)
        combined[ENTROPY_BYTES] = checksumByte

        val words = ArrayList<String>(WORD_COUNT)
        for (wordIndex in 0 until WORD_COUNT) {
            val startBit = wordIndex * BITS_PER_WORD
            var value = 0
            for (bitOffset in 0 until BITS_PER_WORD) {
                val bitPos = startBit + bitOffset
                val byteVal = combined[bitPos ushr 3].toInt() and 0xFF
                val bit = (byteVal ushr (7 - (bitPos and 7))) and 1
                value = (value shl 1) or bit
            }
            words.add(wordlist[value])
        }

        combined.fill(0)
        return words
    }

    fun mnemonicToEntropy(
        words: List<String>,
        wordlist: List<String>
    ): ByteArray {
        require(words.size == WORD_COUNT) {
            "Recovery phrase must contain exactly $WORD_COUNT words, found ${words.size}."
        }
        require(wordlist.size == WORDLIST_SIZE) {
            "BIP-39 wordlist must contain exactly $WORDLIST_SIZE words, was ${wordlist.size}."
        }

        val indexByWord = HashMap<String, Int>(WORDLIST_SIZE * 2)
        for (i in wordlist.indices) {
            indexByWord[wordlist[i]] = i
        }

        val combined = ByteArray(ENTROPY_BYTES + 1)
        var bitPos = 0

        for (rawWord in words) {
            val normalized = rawWord.trim().lowercase(Locale.US)
            val wordIndex = indexByWord[normalized]
                ?: throw IllegalArgumentException("Unknown BIP-39 word: '$normalized'.")

            for (shift in (BITS_PER_WORD - 1) downTo 0) {
                val bit = (wordIndex ushr shift) and 1
                if (bit == 1) {
                    val byteIdx = bitPos ushr 3
                    val bitInByte = 7 - (bitPos and 7)
                    combined[byteIdx] = (combined[byteIdx].toInt() or (1 shl bitInByte)).toByte()
                }
                bitPos++
            }
        }

        val entropy = combined.copyOfRange(0, ENTROPY_BYTES)
        val expectedChecksumByte = combined[ENTROPY_BYTES]
        combined.fill(0)

        val actualChecksumByte = MessageDigest.getInstance("SHA-256").digest(entropy)[0]
        if (actualChecksumByte != expectedChecksumByte) {
            entropy.fill(0)
            throw IllegalArgumentException("Invalid BIP-39 recovery phrase checksum.")
        }

        return entropy
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}

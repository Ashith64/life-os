package app.lifeos.core.media

import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure Kotlin helpers for media scaling, filename sanitization, path construction, and SHA-256 hashing.
 */
object MediaProcessingHelper {

    const val DEFAULT_MAX_PHOTO_DIMENSION = 2000
    private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HHmmss", Locale.US)
    private val NON_SAFE_CHARS = Regex("""[^A-Za-z0-9._-]""")
    private val MULTIPLE_UNDERSCORES = Regex("""_+""")
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    fun computeScaledDimensions(
        width: Int,
        height: Int,
        maxDimension: Int = DEFAULT_MAX_PHOTO_DIMENSION
    ): Pair<Int, Int> {
        require(width > 0 && height > 0) {
            "Dimensions must be positive, was ${width}x$height"
        }
        require(maxDimension > 0) {
            "maxDimension must be positive, was $maxDimension"
        }

        val longest = maxOf(width, height)
        if (longest <= maxDimension) {
            return width to height
        }

        val scale = maxDimension.toDouble() / longest.toDouble()
        val scaledWidth = (width * scale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).roundToInt().coerceAtLeast(1)
        return scaledWidth to scaledHeight
    }

    fun sanitizeFileName(rawName: String): String {
        val base = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        val replaced = base
            .replace(NON_SAFE_CHARS, "_")
            .replace(MULTIPLE_UNDERSCORES, "_")
            .replace("_.", ".")
            .trim('_', '.')
        return replaced.ifEmpty { "attachment" }.take(80)
    }

    fun buildMediaRelativePath(
        localDate: String,
        prefix: String,
        extension: String,
        timestampMs: Long,
        shortId: String
    ): String {
        require(DATE_REGEX.matches(localDate)) {
            "localDate must match yyyy-MM-dd, was '$localDate'"
        }
        val cleanPrefix = sanitizeFileName(prefix).lowercase(Locale.US)
        val cleanExt = sanitizeFileName(extension).trimStart('.').lowercase(Locale.US)
            .ifEmpty { "bin" }
        val cleanId = sanitizeFileName(shortId).lowercase(Locale.US).take(8)
            .ifEmpty { "00000000" }
        val timeStamp = Instant.ofEpochMilli(timestampMs)
            .atOffset(ZoneOffset.UTC)
            .format(TIME_FORMATTER)

        return "days/$localDate/media/${cleanPrefix}_${timeStamp}_$cleanId.$cleanExt"
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        val hashBytes = digest.digest()
        val hex = StringBuilder(hashBytes.size * 2)
        for (b in hashBytes) {
            val value = b.toInt() and 0xFF
            hex.append(HEX_CHARS[value ushr 4])
            hex.append(HEX_CHARS[value and 0x0F])
        }
        return hex.toString()
    }
}

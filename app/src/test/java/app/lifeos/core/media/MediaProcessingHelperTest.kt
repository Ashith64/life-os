package app.lifeos.core.media

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.time.Instant

class MediaProcessingHelperTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun computeScaledDimensions_downscalesPreservingAspectRatioAndLeavesSmallUnchanged() {
        // Landscape > 2000px
        assertEquals(2000 to 1500, MediaProcessingHelper.computeScaledDimensions(4000, 3000, 2000))
        // Portrait > 2000px
        assertEquals(1000 to 2000, MediaProcessingHelper.computeScaledDimensions(2000, 4000, 2000))
        // Already <= 2000px
        assertEquals(1920 to 1080, MediaProcessingHelper.computeScaledDimensions(1920, 1080, 2000))
        // Exact boundary
        assertEquals(2000 to 2000, MediaProcessingHelper.computeScaledDimensions(2000, 2000, 2000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun computeScaledDimensions_rejectsNonPositiveDimensions() {
        MediaProcessingHelper.computeScaledDimensions(0, 1000)
    }

    @Test
    fun sanitizeFileName_stripsPathsAndUnsafeCharacters() {
        assertEquals("report_2026.pdf", MediaProcessingHelper.sanitizeFileName("../secret/report 2026!!.pdf"))
        assertEquals("attachment", MediaProcessingHelper.sanitizeFileName("   ///...   "))
    }

    @Test
    fun buildMediaRelativePath_formatsExpectedDayMediaLayout() {
        val ts = Instant.parse("2026-12-09T08:15:30Z").toEpochMilli()
        val path = MediaProcessingHelper.buildMediaRelativePath(
            localDate = "2026-12-09",
            prefix = "photo",
            extension = "webp",
            timestampMs = ts,
            shortId = "A1B2C3D4"
        )

        assertEquals("days/2026-12-09/media/photo_081530_a1b2c3d4.webp", path)
    }

    @Test
    fun sha256Hex_computesExpectedDigestForFile() {
        val file = tempFolder.newFile("sample.txt")
        file.writeText("hello", StandardCharsets.UTF_8)

        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            MediaProcessingHelper.sha256Hex(file)
        )
    }
}

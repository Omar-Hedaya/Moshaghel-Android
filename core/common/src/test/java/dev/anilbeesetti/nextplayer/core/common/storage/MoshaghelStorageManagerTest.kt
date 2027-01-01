package dev.anilbeesetti.nextplayer.core.common.storage

import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoshaghelStorageManagerTest {

    @Test
    fun sanitizeFileNameStripsInvalidCharsAndCapsLength() {
        val raw = "Lecture: 1/2*3?\"<>|very_long_name_" + "a".repeat(120) + ".mp4"
        val safe = MoshaghelStorageManager.sanitizeFileName(raw)
        assertFalse(safe.contains(':'))
        assertFalse(safe.contains('/'))
        assertFalse(safe.contains('*'))
        assertTrue(safe.endsWith(".mp4"))
        assertTrue(safe.length <= 80)
    }

    @Test
    fun resolveUniqueFileAppendsNumericSuffixOnCollision() {
        val tempDir = createTempDirectory(prefix = "moshaghel_storage_test").toFile()
        try {
            File(tempDir, "clip.mp4").writeText("a")
            File(tempDir, "clip_1.mp4").writeText("b")
            val next = MoshaghelStorageManager.resolveUniqueFile(tempDir, "clip.mp4")
            assertEquals("clip_2.mp4", next.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun relativePathsPointUnderDownloadMoshaghel() {
        assertTrue(
            MoshaghelStorageManager.displayPathFor(MoshaghelFolder.RECORDINGS) ==
                "Download/Moshaghel/Recordings",
        )
        assertTrue(
            MoshaghelStorageManager.displayPathFor(MoshaghelFolder.SCREENSHOTS) ==
                "Download/Moshaghel/Screenshots",
        )
        assertTrue(
            MoshaghelStorageManager.displayPathFor(MoshaghelFolder.TEMP) ==
                "Download/Moshaghel/Temp",
        )
    }
}

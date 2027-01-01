package dev.anilbeesetti.nextplayer.feature.tools

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsHelpers2Test {
    @Test
    fun storageEstimatorComputesExpectedSizeAndCapacity() {
        val bytes = StorageEstimatorHelper.estimateBytes(
            bitrateMbps = 8f,
            durationSeconds = 60L,
        )
        assertEquals(60_000_000L, bytes)
        assertEquals(
            1L,
            StorageEstimatorHelper.estimateRemainingMinutes(
                freeBytes = 60_000_000L,
                bitrateMbps = 8f,
            ),
        )
    }

    @Test
    fun examCountdownCalculatesDaysRemaining() {
        val now = 1_700_000_000_000L
        val item = ExamCountdownItem(
            id = "1",
            title = "Math Final",
            targetEpochMs = now + 5L * 24L * 60L * 60L * 1000L,
        )
        assertEquals(5, item.daysRemaining(nowMs = now))
    }

    @Test
    fun zipHelperRoundTripsFilesSafely() {
        val src = File.createTempFile("zip_src_", ".txt")
        val zip = File.createTempFile("zip_out_", ".zip")
        val outDir = File.createTempFile("zip_dir_", "").apply {
            delete()
            mkdirs()
        }
        try {
            src.writeText("hello-moshaghel")
            val created = ZipHelper.createZip(
                sourceFiles = listOf(src),
                outputZip = zip,
            )
            assertTrue(created.isSuccess)
            val count = ZipHelper.extractZip(
                zipFile = zip,
                targetDir = outDir,
            ).getOrThrow()
            assertEquals(1, count)
            assertEquals("hello-moshaghel", File(outDir, src.name).readText())
        } finally {
            src.delete()
            zip.delete()
            outDir.deleteRecursively()
        }
    }

    @Test
    fun voiceMemoFileNameSanitizesSubject() {
        val name = VoiceMemoHelper.buildFileName(
            subject = "OS Lecture / 1",
            nowMs = 1_700_000_000_000L,
        )
        assertTrue(name.startsWith("Memo_OS_Lecture_1_") && name.endsWith(".m4a"))
    }

    @Test
    fun fileSha256CheckerMatchesAndRejects() {
        val hash = FileSha256Checker.computeHex(
            ByteArrayInputStream("moshaghel".toByteArray(Charsets.UTF_8)),
        )
        assertTrue(FileSha256Checker.matchesExpected(hash, hash.uppercase()))
        assertFalse(FileSha256Checker.matchesExpected(hash, "0".repeat(64)))
    }
}

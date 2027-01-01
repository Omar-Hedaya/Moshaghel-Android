package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineAutoSubtitleTest {
    @Test
    fun srtFormatAndParseRoundTrip() {
        val original = listOf(
            GeneratedSubtitleCue(
                startMs = 0L,
                endMs = 2_350L,
                text = "Hello world",
            ),
            GeneratedSubtitleCue(
                startMs = 3_000L,
                endMs = 6_125L,
                text = "Line 1\nLine 2",
            ),
        )
        val srt = AutoSubtitleCache.formatSrt(original)
        val parsed = AutoSubtitleCache.parseSrt(srt)
        assertEquals(
            original,
            parsed,
        )
    }

    @Test
    fun cacheKeyDiffersByRange() {
        val fullKey = AutoSubtitleCache.buildCacheKey(
            mediaKey = "content://media/123",
            rangeStartMs = null,
            rangeEndMs = null,
        )
        val rangeKey = AutoSubtitleCache.buildCacheKey(
            mediaKey = "content://media/123",
            rangeStartMs = 10_000L,
            rangeEndMs = 25_000L,
        )
        val sameFullKey = AutoSubtitleCache.buildCacheKey(
            mediaKey = "content://media/123",
            rangeStartMs = null,
            rangeEndMs = null,
        )
        assertEquals(
            fullKey,
            sameFullKey,
        )
        assertTrue(fullKey != rangeKey)
    }

    @Test
    fun sha256VerifierDetectsMatchAndMismatch() {
        val temp = File.createTempFile(
            "moshaghel_sha_",
            ".bin",
        )
        try {
            temp.writeText(
                "moshaghel-test",
                Charsets.UTF_8,
            )
            val expected = Sha256Verifier.sha256String("moshaghel-test")
            assertTrue(
                Sha256Verifier.matches(
                    file = temp,
                    expectedSha256 = expected,
                ),
            )
            assertFalse(
                Sha256Verifier.matches(
                    file = temp,
                    expectedSha256 = "0".repeat(64),
                ),
            )
        } finally {
            temp.delete()
        }
    }

    @Test
    fun arabicCueNormalizationGuardsMixedTextAndPunctuation() {
        val raw = "مرحبا 1080p? كيف حال C++ اليوم;"
        val normalized = SubtitleArabicNormalizer.normalizeArabicCueText(raw)
        assertTrue(normalized.contains('؟'))
        assertTrue(normalized.contains('؛'))
        assertTrue(normalized.contains("\u20661080p\u2069"))
        assertTrue(normalized.contains("\u2066C++\u2069"))
    }

    @Test
    fun modelProfilesHavePinnedValidSha256() {
        val hex64 = Regex("^[0-9a-f]{64}$")
        AsrModelProfile.entries.forEach { profile ->
            assertTrue(
                "Invalid SHA-256 for ${profile.id}",
                hex64.matches(profile.sha256),
            )
            assertTrue(profile.sizeBytes > 0L)
            assertTrue(profile.downloadUrl.startsWith("https://"))
        }
    }

    @Test
    fun unavailableEngineReturnsTypedError() = runTest {
        val tempModel = File.createTempFile(
            "moshaghel_model_",
            ".bin",
        )
        val tempWav = File.createTempFile(
            "moshaghel_wav_",
            ".wav",
        )
        try {
            tempModel.writeBytes(byteArrayOf(1, 2, 3))
            tempWav.writeBytes(byteArrayOf(4, 5, 6))
            if (!OnDeviceWhisperBridge.isAvailable) {
                val result = OnDeviceWhisperBridge.transcribe(
                    wavFile = tempWav,
                    modelFile = tempModel,
                )
                assertTrue(result.isFailure)
                val error = result.exceptionOrNull() as? AsrUnavailableException
                assertEquals(
                    AsrUnavailableReason.NATIVE_ENGINE_MISSING,
                    error?.reason,
                )
            }
        } finally {
            tempModel.delete()
            tempWav.delete()
        }
    }
}

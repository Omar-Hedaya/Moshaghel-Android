package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiSrtPostProcessorTest {
    @Test
    fun `subtitleFileNameFor uses language pack code and sanitizes illegal chars`() {
        assertEquals(
            "lecture_01.ar.srt",
            TinyAsrTranscriptProcessor.subtitleFileNameFor("lecture:01", TinyAsrLanguagePack.ARABIC),
        )
        assertEquals(
            "course.en.srt",
            TinyAsrTranscriptProcessor.subtitleFileNameFor("course", TinyAsrLanguagePack.ENGLISH),
        )
        assertEquals(
            "video.fr.srt",
            TinyAsrTranscriptProcessor.subtitleFileNameFor("video", TinyAsrLanguagePack.OTHER_FR_DE),
        )
    }

    @Test
    fun `chunkCuesForAi splits cues without losing items`() {
        val cues = (1..7).map { i ->
            SrtCueBlock(i, "00:00:0$i,000 --> 00:00:0$i,500", "line $i")
        }
        val chunks = GeminiSrtPostProcessor.chunkCuesForAi(cues, chunkSize = 3)
        assertEquals(3, chunks.size)
        assertEquals(7, chunks.flatten().size)
    }

    @Test
    fun `mergeAiResponse strictly preserves indices and timestamps and falls back when a line is missing`() {
        val original = listOf(
            SrtCueBlock(1, "00:00:01,000 --> 00:00:03,000", "Hello Android"),
            SrtCueBlock(2, "00:00:03,500 --> 00:00:05,000", "Keep this"),
        )
        val merged = GeminiSrtPostProcessor.mergeAiResponse(
            originalCues = original,
            responseText = "[1] مرحباً بك في Android\n",
        )
        assertEquals(2, merged.size)
        assertEquals(1, merged[0].index)
        assertEquals("00:00:01,000 --> 00:00:03,000", merged[0].timingLine)
        assertEquals("مرحباً بك في Android", merged[0].text)
        assertEquals("Keep this", merged[1].text)
        assertTrue(GeminiSrtPostProcessor.cachedAiFileName("demo").endsWith(".ai.ar.srt"))
    }
}

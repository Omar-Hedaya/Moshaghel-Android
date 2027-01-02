package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrArabicTest {
    @Test
    fun `cleanTranscriptText removes extra whitespace and consecutive duplicate words`() {
        val cleaned = TinyAsrTranscriptProcessor.cleanTranscriptText("  مرحبا   مرحبا   في في في   مشغّل  ؟ ")
        assertEquals("مرحبا في مشغّل؟", cleaned)
    }

    @Test
    fun `formatSrtTimestamp formats hours minutes seconds and millis accurately`() {
        assertEquals("00:00:00,000", TinyAsrTranscriptProcessor.formatSrtTimestamp(0L))
        assertEquals("00:01:05,250", TinyAsrTranscriptProcessor.formatSrtTimestamp(65_250L))
        assertEquals("01:02:03,009", TinyAsrTranscriptProcessor.formatSrtTimestamp(3_723_009L))
    }

    @Test
    fun `groupWordsIntoCues splits on pauses and sentence endings`() {
        val words = listOf(
            TinyAsrWord("مرحبا", 0.0, 0.4),
            TinyAsrWord("بكم.", 0.45, 0.9),
            TinyAsrWord("هذا", 1.1, 1.4),
            TinyAsrWord("شرح", 1.45, 1.8),
            TinyAsrWord("سريع", 3.2, 3.6),
        )
        val cues = TinyAsrTranscriptProcessor.groupWordsIntoCues(words)
        assertEquals(3, cues.size)
        assertEquals("مرحبا بكم.", cues[0].text)
        assertEquals("هذا شرح", cues[1].text)
        assertEquals("سريع", cues[2].text)
        assertTrue(cues[0].timingLine.contains("-->"))
    }
}

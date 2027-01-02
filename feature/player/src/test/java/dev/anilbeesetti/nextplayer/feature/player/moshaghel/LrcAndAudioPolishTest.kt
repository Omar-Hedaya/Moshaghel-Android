package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import dev.anilbeesetti.nextplayer.core.common.AudioPolishPreferencesStore
import org.junit.Assert.assertEquals
import org.junit.Test

class LrcAndAudioPolishTest {

    @Test
    fun parsesLrcLinesWithMultipleTagsAndFindsActiveLine() {
        val sample = """
            [ti:Lecture 1]
            [00:05.00]Welcome everyone
            [00:10.50][00:20.00]Key concept
            [00:15]Next slide
        """.trimIndent()
        val lines = LrcParser.parseLrc(sample)
        assertEquals(4, lines.size)
        assertEquals(5_000L, lines[0].timestampMs)
        assertEquals(10_500L, lines[1].timestampMs)
        assertEquals(15_000L, lines[2].timestampMs)
        assertEquals(20_000L, lines[3].timestampMs)
        assertEquals(-1, LrcParser.activeLineIndex(lines, 1_000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 12_000L))
        assertEquals(3, LrcParser.activeLineIndex(lines, 25_000L))
    }

    @Test
    fun crossfadeClampsAndRampsDownSmoothly() {
        assertEquals(5, AudioPolishPreferencesStore.clampCrossfadeSeconds(9))
        assertEquals(0, AudioPolishPreferencesStore.clampCrossfadeSeconds(-2))
        assertEquals(1.0f, AudioPolishPreferencesStore.computeCrossfadeGain(1_000L, 0), 0.001f)
        assertEquals(0.5f, AudioPolishPreferencesStore.computeCrossfadeGain(2_000L, 4), 0.001f)
        assertEquals(0.0f, AudioPolishPreferencesStore.computeCrossfadeGain(0L, 4), 0.001f)
    }
}

package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVisualizerMathTest {

    @Test
    fun normalizesFftBarsWithinValidRange() {
        val fakeFft = ByteArray(64) { i -> (i * 2).toByte() }
        val bars = AudioVisualizerMath.normalizeFftBars(fakeFft, barCount = 16)
        assertEquals(16, bars.size)
        assertTrue(bars.all { it in 0.05f..1.0f })
    }

    @Test
    fun handlesEmptyFftSafely() {
        val bars = AudioVisualizerMath.normalizeFftBars(ByteArray(0), barCount = 8)
        assertEquals(8, bars.size)
        assertTrue(bars.all { it in 0.05f..1.0f })
    }
}

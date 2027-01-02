package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactSheetAndFadeTest {

    @Test
    fun fadeVolumeScalesLinearlyInFinalWindow() {
        assertEquals(1.0f, SleepTimerFadeHelper.computeFadeVolume(30L), 0.001f)
        assertEquals(1.0f, SleepTimerFadeHelper.computeFadeVolume(12L), 0.001f)
        assertEquals(0.5f, SleepTimerFadeHelper.computeFadeVolume(6L), 0.001f)
        assertEquals(0.0f, SleepTimerFadeHelper.computeFadeVolume(0L), 0.001f)
    }

    @Test
    fun sampleTimestampsAreEvenlySpacedInsideDuration() {
        val ts = ContactSheetGenerator.computeSampleTimestampsMs(100_000L, frameCount = 9)
        assertEquals(9, ts.size)
        assertEquals(5_000L, ts.first())
        assertTrue(ts.last() <= 95_000L)
        assertTrue(ts.zipWithNext().all { (a, b) -> b > a })
    }
}

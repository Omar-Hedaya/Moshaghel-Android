package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerExtraTools3Test {
    @Test
    fun cueDwellGuardExtendsShortCuesOnly() {
        assertEquals(
            1200L,
            CueDwellGuard.enforceMinimumDuration(
                startMs = 0L,
                endMs = 400L,
                minDwellMs = 1200L,
            ),
        )
        assertEquals(
            2500L,
            CueDwellGuard.enforceMinimumDuration(
                startMs = 0L,
                endMs = 2500L,
                minDwellMs = 1200L,
            ),
        )
    }

    @Test
    fun crossFileStemIgnoresQualityAndCodecTags() {
        val a = CrossFileJumpHelper.normalizeStem("Lecture.01.1080p.x264.mkv")
        val b = CrossFileJumpHelper.normalizeStem("Lecture_01_720p_HEVC.mp4")
        assertEquals(
            a,
            b,
        )
    }
}

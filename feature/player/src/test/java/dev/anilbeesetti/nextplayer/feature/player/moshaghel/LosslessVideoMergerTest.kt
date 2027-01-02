package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LosslessVideoMergerTest {

    @Test
    fun mergedPtsIsStrictlyMonotonicAcrossClips() {
        val a = LosslessVideoMerger.computeMergedPtsUs(0L, 0L, -1L)
        val b = LosslessVideoMerger.computeMergedPtsUs(33_333L, 0L, a)
        val c = LosslessVideoMerger.computeMergedPtsUs(0L, b + 33_333L, b)
        val d = LosslessVideoMerger.computeMergedPtsUs(0L, 0L, c)
        assertEquals(0L, a)
        assertTrue(b > a)
        assertTrue(c > b)
        assertEquals(c + 1L, d)
    }
}

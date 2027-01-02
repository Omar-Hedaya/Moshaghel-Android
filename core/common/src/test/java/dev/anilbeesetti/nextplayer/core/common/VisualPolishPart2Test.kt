package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualPolishPart2Test {

    @Test
    fun watchStatsComputesTotalsTopFoldersAndSpeed() {
        val daily = mapOf("2027-01-01" to 3600L, "2027-01-02" to 1800L)
        assertEquals(5400L, WatchTimeStatsStore.totalRecentSeconds(daily, 7))
        assertEquals("1h 30m", WatchTimeStatsStore.formatDuration(5400L))
        assertEquals("1.50x", WatchTimeStatsStore.mostUsedSpeed(mapOf("1.00x" to 2L, "1.50x" to 9L)))
        val top = WatchTimeStatsStore.topFolders(mapOf("A" to 10L, "B" to 50L, "C" to 30L), limit = 2)
        assertEquals(listOf("B", "C"), top.map { it.first })
    }

    @Test
    fun replayHeatmapBucketsAndNormalizes() {
        assertEquals(0, ReplayHeatmapStore.bucketIndex(0L, 10_000L, 10))
        assertEquals(5, ReplayHeatmapStore.bucketIndex(5_000L, 10_000L, 10))
        val norm = ReplayHeatmapStore.normalizeBuckets(listOf(0, 2, 4))
        assertEquals(0f, norm[0], 0.001f)
        assertEquals(0.5f, norm[1], 0.001f)
        assertEquals(1f, norm[2], 0.001f)
    }

    @Test
    fun smartShuffleAvoidsRecentAndInsertPlayNextWorks() {
        val next = SmartShuffleHelper.pickNextIndex(
            totalCount = 5,
            currentIndex = 0,
            recentIndices = listOf(1, 2, 3),
        )
        assertEquals(4, next)
        assertNotEquals(0, next)
        val q = SmartShuffleHelper.insertPlayNext(listOf("A", "B", "C"), currentIndex = 0, item = "X")
        assertEquals(listOf("A", "X", "B", "C"), q)
        assertTrue(q.size == 4)
    }
}

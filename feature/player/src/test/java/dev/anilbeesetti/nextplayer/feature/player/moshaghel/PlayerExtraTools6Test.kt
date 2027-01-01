package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerExtraTools6Test {
    @Test
    fun subtitleSearchFindsMatchingCuesCaseInsensitively() {
        val cues = listOf(
            GeneratedSubtitleCue(
                startMs = 1_000L,
                endMs = 3_000L,
                text = "Welcome to Operating Systems",
            ),
            GeneratedSubtitleCue(
                startMs = 4_000L,
                endMs = 6_000L,
                text = "Today we discuss Deadlocks",
            ),
        )
        val matches = SubtitleSearchHelper.searchCues(
            cues = cues,
            query = "deadlock",
        )
        assertEquals(1, matches.size)
        assertEquals(4_000L, matches.first().startMs)
    }

    @Test
    fun smartSeriesQueueFindsNextSequentialIndex() {
        assertEquals(1, SmartSeriesQueueHelper.findNextIndex(currentIndex = 0, itemCount = 3))
        assertNull(SmartSeriesQueueHelper.findNextIndex(currentIndex = 2, itemCount = 3))
        assertNull(SmartSeriesQueueHelper.findNextIndex(currentIndex = 0, itemCount = 1))
    }
}

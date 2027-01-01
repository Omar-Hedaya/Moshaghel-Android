package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtraTools2Test {
    @Test
    fun chaptersExportIncludesTitleBookmarksAndAbLoop() {
        val text = ChaptersExportHelper.formatAsText(
            title = "Lecture 01",
            bookmarks = listOf(
                VideoBookmark(
                    id = "1",
                    positionMs = 65_000L,
                    label = "Intro",
                    createdAtMs = 1L,
                ),
                VideoBookmark(
                    id = "2",
                    positionMs = 185_000L,
                    label = "Formula",
                    createdAtMs = 2L,
                ),
            ),
            abLoopPoints = AbLoopPoints(
                pointAMs = 120_000L,
                pointBMs = 150_000L,
            ),
        )
        assertTrue(text.contains("Lecture 01"))
        assertTrue(text.contains("01:05 - Intro"))
        assertTrue(text.contains("03:05 - Formula"))
        assertTrue(text.contains("A-B Loop: 02:00 -> 02:30"))
    }
}

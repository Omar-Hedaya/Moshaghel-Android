package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerExtraTools5Test {
    @Test
    fun studySheetMarkdownIncludesHeaderBookmarksAndRange() {
        val md = StudySheetExportHelper.formatAsMarkdown(
            title = "Algorithms Week 3",
            bookmarks = listOf(
                VideoBookmark(
                    id = "1",
                    positionMs = 12_000L,
                    label = "Big-O",
                    createdAtMs = 1L,
                ),
            ),
            abLoopPoints = AbLoopPoints(
                pointAMs = 60_000L,
                pointBMs = 125_000L,
            ),
        )
        assertTrue(md.contains("# Algorithms Week 3"))
        assertTrue(md.contains("**00:12** — Big-O"))
        assertTrue(md.contains("`01:00` → `02:05`"))
    }
}

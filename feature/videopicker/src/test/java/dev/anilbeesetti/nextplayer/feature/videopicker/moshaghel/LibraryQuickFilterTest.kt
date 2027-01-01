package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import dev.anilbeesetti.nextplayer.core.model.Video
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryQuickFilterTest {
    private fun video(
        name: String,
        durationMs: Long,
        format: String? = null,
        path: String = "/storage/emulated/0/Movies/$name",
    ) = Video(
        id = 1L,
        path = path,
        parentPath = path.substringBeforeLast('/'),
        duration = durationMs,
        uriString = "content://media/$name",
        nameWithExtension = name,
        width = 1920,
        height = 1080,
        size = 1024L,
        format = format,
    )

    @Test
    fun durationFiltersMatchThresholds() {
        val short = video(
            name = "short.mp4",
            durationMs = 4L * 60L * 1000L,
        )
        val five = video(
            name = "five.mp4",
            durationMs = 5L * 60L * 1000L,
        )
        val fifteen = video(
            name = "fifteen.mp4",
            durationMs = 15L * 60L * 1000L,
        )
        val thirty = video(
            name = "thirty.mp4",
            durationMs = 30L * 60L * 1000L,
        )

        assertTrue(matchesQuickFilter(short, QuickFilter.ALL))
        assertFalse(matchesQuickFilter(short, QuickFilter.MIN_5M))
        assertTrue(matchesQuickFilter(five, QuickFilter.MIN_5M))
        assertFalse(matchesQuickFilter(five, QuickFilter.MIN_15M))
        assertTrue(matchesQuickFilter(fifteen, QuickFilter.MIN_15M))
        assertFalse(matchesQuickFilter(fifteen, QuickFilter.MIN_30M))
        assertTrue(matchesQuickFilter(thirty, QuickFilter.MIN_30M))
    }

    @Test
    fun mkvFilterMatchesExtensionAndMimeTypeCaseInsensitively() {
        val byExt = video(
            name = "Lecture.MKV",
            durationMs = 1000L,
        )
        val byMime = video(
            name = "LectureNoExt",
            durationMs = 1000L,
            format = "video/x-matroska",
        )
        val mp4 = video(
            name = "clip.mp4",
            durationMs = 1000L,
            format = "video/mp4",
        )

        assertTrue(matchesQuickFilter(byExt, QuickFilter.MKV))
        assertTrue(matchesQuickFilter(byMime, QuickFilter.MKV))
        assertFalse(matchesQuickFilter(mp4, QuickFilter.MKV))
        assertTrue(matchesQuickFilter(mp4, QuickFilter.MP4))
    }

    @Test
    fun cleanDisplayTitleStripsNoisyTagsAndHashes() {
        val cleaned = cleanDisplayTitle("[Course] CS101_Lecture_02.1080p.x264.WEB-DL [ABCD1234].mkv")
        assertTrue(cleaned.contains("CS101 Lecture 02"))
        assertFalse(cleaned.contains("1080p"))
        assertFalse(cleaned.contains("x264"))
        assertFalse(cleaned.contains("ABCD1234"))
    }
}

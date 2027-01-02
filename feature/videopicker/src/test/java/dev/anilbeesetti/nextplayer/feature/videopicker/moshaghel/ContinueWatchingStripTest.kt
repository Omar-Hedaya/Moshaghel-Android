package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import dev.anilbeesetti.nextplayer.core.model.Video
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingStripTest {

    private fun sampleVideo(id: Long, pos: Long?, duration: Long, playedAtMs: Long?): Video = Video(
        id = id,
        path = "/storage/v$id.mp4",
        duration = duration,
        uriString = "content://media/$id",
        nameWithExtension = "v$id.mp4",
        width = 1920,
        height = 1080,
        size = 1024L,
        playbackPosition = pos,
        lastPlayedAt = playedAtMs?.let { Date(it) },
    )

    @Test
    fun filtersInProgressAndSortsMostRecentFirst() {
        val list = listOf(
            sampleVideo(1, 500L, 10_000L, 1000L),
            sampleVideo(2, 9900L, 10_000L, 5000L), // finished (>95%)
            sampleVideo(3, 2000L, 10_000L, 3000L),
            sampleVideo(4, null, 10_000L, 4000L), // no position
            sampleVideo(5, 1000L, 10_000L, null), // never played
        )
        val result = selectContinueWatchingVideos(list)
        assertEquals(listOf(3L, 1L), result.map { it.id })
    }
}

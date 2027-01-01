package dev.anilbeesetti.nextplayer.feature.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSettingsTest {
    @Test
    fun buildFileNameProducesCleanTimestampedNames() {
        val videoName = CaptureDirectoryManager.buildFileName(
            isVideo = true,
            nowMs = 1_700_000_000_000L,
        )
        val shotName = CaptureDirectoryManager.buildFileName(
            isVideo = false,
            nowMs = 1_700_000_000_000L,
        )
        assertTrue(videoName.startsWith("Moshaghel_REC_") && videoName.endsWith(".mp4"))
        assertTrue(shotName.startsWith("Moshaghel_SHOT_") && shotName.endsWith(".png"))
    }

    @Test
    fun bubbleDockSnapsToNearestEdge() {
        assertEquals(
            0,
            CaptureBubbleService.computeDockX(
                currentX = 120,
                screenWidth = 1080,
                bubbleWidth = 100,
            ),
        )
        assertEquals(
            980,
            CaptureBubbleService.computeDockX(
                currentX = 750,
                screenWidth = 1080,
                bubbleWidth = 100,
            ),
        )
    }
}

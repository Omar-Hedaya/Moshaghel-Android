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
    fun dimensionsAlignToMultipleOf16() {
        val (w, h) = CaptureDirectoryManager.resolveDimensions(
            resolution = CaptureResolution.RES_1080P,
            orientation = CaptureOrientation.PORTRAIT,
            displayWidth = 1080,
            displayHeight = 2400,
        )
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
        assertTrue(h > w)

        val (lw, lh) = CaptureDirectoryManager.resolveDimensions(
            resolution = CaptureResolution.RES_2K_1440P,
            orientation = CaptureOrientation.LANDSCAPE,
            displayWidth = 1080,
            displayHeight = 2400,
        )
        assertEquals(0, lw % 16)
        assertEquals(0, lh % 16)
        assertTrue(lw > lh)
    }

    @Test
    fun bubbleDockRespectsDisplayCutoutInsets() {
        assertEquals(
            48,
            CaptureBubbleService.computeDockX(
                currentX = 120,
                screenWidth = 1080,
                bubbleWidth = 100,
                safeInsetLeft = 48,
                safeInsetRight = 24,
            ),
        )
        assertEquals(
            956,
            CaptureBubbleService.computeDockX(
                currentX = 750,
                screenWidth = 1080,
                bubbleWidth = 100,
                safeInsetLeft = 48,
                safeInsetRight = 24,
            ),
        )
    }
}

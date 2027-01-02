package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameStepHelperTest {

    @Test
    fun calculatesStepFromFps() {
        assertEquals(33L, FrameStepHelper.frameStepMs(30f))
        assertEquals(17L, FrameStepHelper.frameStepMs(60f))
        assertEquals(33L, FrameStepHelper.frameStepMs(0f))
        assertEquals(67L, FrameStepHelper.frameStepMs(5f))
    }

    @Test
    fun stepsWithinBounds() {
        assertEquals(1033L, FrameStepHelper.stepPositionMs(1000L, 5000L, 30f, forward = true))
        assertEquals(967L, FrameStepHelper.stepPositionMs(1000L, 5000L, 30f, forward = false))
        assertEquals(0L, FrameStepHelper.stepPositionMs(10L, 5000L, 30f, forward = false))
        assertEquals(5000L, FrameStepHelper.stepPositionMs(4990L, 5000L, 30f, forward = true))
    }
}

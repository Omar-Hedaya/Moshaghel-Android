package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoColorFilterTest {

    @Test
    fun defaultIsIdentity() {
        assertTrue(VideoColorFilter().isDefault)
    }

    @Test
    fun nightPresetIsNotDefault() {
        val preset = VideoColorFilter.nightPreset()
        assertFalse(preset.isDefault)
        assertTrue(preset.nightDim)
        assertTrue(preset.brightness < 0f)
    }

    @Test
    fun clampedEnforcesBounds() {
        val clamped = VideoColorFilter(brightness = 9f, contrast = -2f, saturation = 99f).clamped()
        assertEquals(0.5f, clamped.brightness, 0.001f)
        assertEquals(0.5f, clamped.contrast, 0.001f)
        assertEquals(2f, clamped.saturation, 0.001f)
    }
}

package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class OsdPreferencesStoreTest {

    @Test
    fun clampedEnforcesOpacityAndScaleBounds() {
        val clamped = OsdSettings(alpha = 0.01f, scale = 5.0f).clamped()
        assertEquals(0.25f, clamped.alpha, 0.001f)
        assertEquals(1.5f, clamped.scale, 0.001f)
    }
}

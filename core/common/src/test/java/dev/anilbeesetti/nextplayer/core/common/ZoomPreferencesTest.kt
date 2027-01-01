package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomPreferencesTest {

    @Test
    fun defaultsToTenXAndPresetsMatchSpec() {
        assertEquals(10.0f, ZoomPreferencesStore.DEFAULT_MAX_ZOOM, 0.001f)
        assertEquals(listOf(4.0f, 8.0f, 10.0f, 15.0f), ZoomPreferencesStore.PRESET_MAX_ZOOMS)
    }

    @Test
    fun normalizeFallsBackToDefaultForUnknownValue() {
        assertEquals(8.0f, ZoomPreferencesStore.normalizeMaxZoom(8.0f), 0.001f)
        assertEquals(10.0f, ZoomPreferencesStore.normalizeMaxZoom(99.0f), 0.001f)
    }

    @Test
    fun clampPanOffsetSnapsToZeroWhenNotZoomed() {
        assertEquals(0f to 0f, ZoomPreferencesStore.clampPanOffset(120f, -80f, 1.0f, 1000f, 2000f))
        assertEquals(0f to 0f, ZoomPreferencesStore.clampPanOffset(120f, -80f, 0.5f, 1000f, 2000f))
    }

    @Test
    fun clampPanOffsetStaysWithinScaledBounds() {
        // scale 3x on 1000x2000 -> maxX = 1000, maxY = 2000
        val (x1, y1) = ZoomPreferencesStore.clampPanOffset(5000f, -5000f, 3.0f, 1000f, 2000f)
        assertEquals(1000f, x1, 0.001f)
        assertEquals(-2000f, y1, 0.001f)
        val (x2, y2) = ZoomPreferencesStore.clampPanOffset(250f, -400f, 3.0f, 1000f, 2000f)
        assertTrue(x2 == 250f && y2 == -400f)
    }
}

package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

object ZoomPreferencesStore {
    private const val PREFS_NAME = "moshaghel_zoom_prefs"
    private const val KEY_MAX_ZOOM = "max_zoom_factor"

    const val MIN_ZOOM: Float = 0.25f
    const val DEFAULT_MAX_ZOOM: Float = 10.0f
    const val RESET_VISIBILITY_THRESHOLD: Float = 1.05f

    val PRESET_MAX_ZOOMS: List<Float> = listOf(4.0f, 8.0f, 10.0f, 15.0f)

    fun normalizeMaxZoom(value: Float): Float = if (value in PRESET_MAX_ZOOMS) {
        value
    } else {
        DEFAULT_MAX_ZOOM
    }

    fun loadMaxZoom(context: Context): Float {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_MAX_ZOOM, DEFAULT_MAX_ZOOM)
        return normalizeMaxZoom(raw)
    }

    fun saveMaxZoom(
        context: Context,
        maxZoom: Float,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_MAX_ZOOM, normalizeMaxZoom(maxZoom))
            .apply()
    }

    /**
     * Clamps pan offsets strictly within the scaled media bounds so users can never
     * pan off into empty black space. When [scale] <= 1f, always snaps back to (0, 0).
     */
    fun clampPanOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        containerWidth: Float,
        containerHeight: Float,
    ): Pair<Float, Float> {
        if (scale <= 1.0f || containerWidth <= 0f || containerHeight <= 0f) {
            return 0f to 0f
        }
        val maxX = ((scale - 1f) * containerWidth) / 2f
        val maxY = ((scale - 1f) * containerHeight) / 2f
        return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
    }
}

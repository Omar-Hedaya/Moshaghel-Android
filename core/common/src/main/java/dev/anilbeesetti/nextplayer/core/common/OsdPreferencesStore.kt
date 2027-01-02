package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

data class OsdSettings(
    val showVolume: Boolean = true,
    val showBrightness: Boolean = true,
    val showZoom: Boolean = true,
    val showSeekTime: Boolean = true,
    val alpha: Float = 0.72f,
    val scale: Float = 1.0f,
) {
    fun clamped(): OsdSettings = copy(
        alpha = alpha.coerceIn(0.25f, 1.0f),
        scale = scale.coerceIn(0.75f, 1.5f),
    )
}

/**
 * Shared preferences for customizing player OSD indicators
 * (visibility, opacity, and scale of volume/brightness/zoom/seek badges).
 */
object OsdPreferencesStore {
    private const val PREFS_NAME = "moshaghel_osd_prefs"
    private const val KEY_VOLUME = "show_volume"
    private const val KEY_BRIGHTNESS = "show_brightness"
    private const val KEY_ZOOM = "show_zoom"
    private const val KEY_SEEK_TIME = "show_seek_time"
    private const val KEY_ALPHA = "alpha"
    private const val KEY_SCALE = "scale"

    fun load(context: Context): OsdSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return OsdSettings(
            showVolume = prefs.getBoolean(KEY_VOLUME, true),
            showBrightness = prefs.getBoolean(KEY_BRIGHTNESS, true),
            showZoom = prefs.getBoolean(KEY_ZOOM, true),
            showSeekTime = prefs.getBoolean(KEY_SEEK_TIME, true),
            alpha = prefs.getFloat(KEY_ALPHA, 0.72f),
            scale = prefs.getFloat(KEY_SCALE, 1.0f),
        ).clamped()
    }

    fun save(
        context: Context,
        settings: OsdSettings,
    ) {
        val c = settings.clamped()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VOLUME, c.showVolume)
            .putBoolean(KEY_BRIGHTNESS, c.showBrightness)
            .putBoolean(KEY_ZOOM, c.showZoom)
            .putBoolean(KEY_SEEK_TIME, c.showSeekTime)
            .putFloat(KEY_ALPHA, c.alpha)
            .putFloat(KEY_SCALE, c.scale)
            .apply()
    }
}

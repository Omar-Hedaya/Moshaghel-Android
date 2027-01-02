package dev.anilbeesetti.nextplayer.core.common

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

enum class AppIconStyle(val aliasClassName: String) {
    CLASSIC("dev.anilbeesetti.nextplayer.ClassicIconAlias"),
    OLED_BLACK("dev.anilbeesetti.nextplayer.OledIconAlias"),
    NEON("dev.anilbeesetti.nextplayer.NeonIconAlias"),
}

/**
 * Shared preferences for visual polish & luxury features:
 * - Audio Visualizer (default OFF for battery savings)
 * - Ambient Glow behind video (default OFF to preserve pure OLED #000000)
 * - Dynamic App Icon switcher via <activity-alias>
 */
object VisualPolishPreferencesStore {
    private const val PREFS_NAME = "moshaghel_visual_polish"
    private const val KEY_VISUALIZER = "audio_visualizer_enabled"
    private const val KEY_AMBIENT_GLOW = "ambient_glow_enabled"
    private const val KEY_APP_ICON = "app_icon_style"

    fun isAudioVisualizerEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_VISUALIZER, false)

    fun setAudioVisualizerEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VISUALIZER, enabled)
            .apply()
    }

    fun isAmbientGlowEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_AMBIENT_GLOW, false)

    fun setAmbientGlowEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AMBIENT_GLOW, enabled)
            .apply()
    }

    fun loadAppIconStyle(context: Context): AppIconStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_ICON, AppIconStyle.CLASSIC.name)
        return AppIconStyle.entries.firstOrNull { it.name == raw } ?: AppIconStyle.CLASSIC
    }

    fun switchAppIcon(
        context: Context,
        style: AppIconStyle,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_ICON, style.name)
            .apply()
        val pm = context.packageManager
        val pkg = context.packageName
        for (candidate in AppIconStyle.entries) {
            val newState = if (candidate == style) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, candidate.aliasClassName),
                    newState,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}

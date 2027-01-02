package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

enum class GestureAction {
    BRIGHTNESS,
    VOLUME,
    SEEK,
    PLAYBACK_SPEED,
    SUBTITLE_SWITCH,
    DISABLED,
}

data class GestureRemapSettings(
    val leftVertical: GestureAction = GestureAction.BRIGHTNESS,
    val rightVertical: GestureAction = GestureAction.VOLUME,
    val horizontalSwipe: GestureAction = GestureAction.SEEK,
    val doubleTapLeft: GestureAction = GestureAction.SEEK,
    val doubleTapRight: GestureAction = GestureAction.SEEK,
    val doubleTapCenter: GestureAction = GestureAction.DISABLED,
)

/**
 * Shared store for custom player gesture remapping.
 */
object GestureRemapStore {
    private const val PREFS_NAME = "moshaghel_gesture_remap"
    private const val KEY_LEFT_V = "left_vertical"
    private const val KEY_RIGHT_V = "right_vertical"
    private const val KEY_HORIZ = "horizontal_swipe"
    private const val KEY_DT_LEFT = "double_tap_left"
    private const val KEY_DT_RIGHT = "double_tap_right"
    private const val KEY_DT_CENTER = "double_tap_center"

    fun parseAction(
        raw: String?,
        fallback: GestureAction,
    ): GestureAction = GestureAction.entries.firstOrNull { it.name == raw } ?: fallback

    fun load(context: Context): GestureRemapSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return GestureRemapSettings(
            leftVertical = parseAction(prefs.getString(KEY_LEFT_V, null), GestureAction.BRIGHTNESS),
            rightVertical = parseAction(prefs.getString(KEY_RIGHT_V, null), GestureAction.VOLUME),
            horizontalSwipe = parseAction(prefs.getString(KEY_HORIZ, null), GestureAction.SEEK),
            doubleTapLeft = parseAction(prefs.getString(KEY_DT_LEFT, null), GestureAction.SEEK),
            doubleTapRight = parseAction(prefs.getString(KEY_DT_RIGHT, null), GestureAction.SEEK),
            doubleTapCenter = parseAction(prefs.getString(KEY_DT_CENTER, null), GestureAction.DISABLED),
        )
    }

    fun save(
        context: Context,
        settings: GestureRemapSettings,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LEFT_V, settings.leftVertical.name)
            .putString(KEY_RIGHT_V, settings.rightVertical.name)
            .putString(KEY_HORIZ, settings.horizontalSwipe.name)
            .putString(KEY_DT_LEFT, settings.doubleTapLeft.name)
            .putString(KEY_DT_RIGHT, settings.doubleTapRight.name)
            .putString(KEY_DT_CENTER, settings.doubleTapCenter.name)
            .apply()
    }
}

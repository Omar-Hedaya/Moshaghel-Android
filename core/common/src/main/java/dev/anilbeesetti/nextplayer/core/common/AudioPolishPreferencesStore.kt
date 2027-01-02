package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

/**
 * Shared audio polish preferences: optional crossfade (0 = off, 1..5s)
 * and mono downmix toggle for single-earbud listening.
 */
object AudioPolishPreferencesStore {
    private const val PREFS_NAME = "moshaghel_audio_polish"
    private const val KEY_CROSSFADE_SEC = "crossfade_seconds"
    private const val KEY_MONO_AUDIO = "mono_audio_enabled"

    const val MIN_CROSSFADE_SEC = 0
    const val MAX_CROSSFADE_SEC = 5

    fun clampCrossfadeSeconds(seconds: Int): Int =
        seconds.coerceIn(MIN_CROSSFADE_SEC, MAX_CROSSFADE_SEC)

    fun computeCrossfadeGain(
        remainingMs: Long,
        crossfadeSeconds: Int,
    ): Float {
        val windowMs = clampCrossfadeSeconds(crossfadeSeconds) * 1000L
        if (windowMs <= 0L || remainingMs >= windowMs) return 1.0f
        if (remainingMs <= 0L) return 0.0f
        return (remainingMs.toFloat() / windowMs.toFloat()).coerceIn(0.0f, 1.0f)
    }

    fun loadCrossfadeSeconds(context: Context): Int = clampCrossfadeSeconds(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_CROSSFADE_SEC, 0),
    )

    fun saveCrossfadeSeconds(
        context: Context,
        seconds: Int,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_CROSSFADE_SEC, clampCrossfadeSeconds(seconds))
            .apply()
    }

    fun isMonoAudioEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_MONO_AUDIO, false)

    fun setMonoAudioEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MONO_AUDIO, enabled)
            .apply()
    }
}

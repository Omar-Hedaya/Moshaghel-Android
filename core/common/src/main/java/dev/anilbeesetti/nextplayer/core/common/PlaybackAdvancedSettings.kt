package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

enum class SubtitleEncodingMode {
    AUTO,
    UTF_8,
    WINDOWS_1256,
}

/**
 * Shared, lightweight preferences for advanced Moshaghel playback features.
 * Default values are safe for phone speakers & standard screens.
 */
object PlaybackAdvancedSettingsStore {
    private const val PREFS_NAME = "moshaghel_advanced_playback"
    private const val KEY_SUBTITLE_ENCODING = "subtitle_encoding"
    private const val KEY_AUTO_FRAME_RATE = "auto_frame_rate"
    private const val KEY_AUDIO_PASSTHROUGH = "audio_passthrough"
    private const val KEY_POSTER_CARD_VIEW = "poster_card_view"
    private const val KEY_RECENT_STREAMS = "recent_streams"
    private const val MAX_RECENT_STREAMS = 10

    fun loadSubtitleEncoding(context: Context): SubtitleEncodingMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SUBTITLE_ENCODING, SubtitleEncodingMode.AUTO.name)
        return SubtitleEncodingMode.entries.firstOrNull { it.name == raw }
            ?: SubtitleEncodingMode.AUTO
    }

    fun saveSubtitleEncoding(
        context: Context,
        mode: SubtitleEncodingMode,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SUBTITLE_ENCODING, mode.name)
            .apply()
    }

    fun isAutoFrameRateEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_AUTO_FRAME_RATE, false)

    fun setAutoFrameRateEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_FRAME_RATE, enabled)
            .apply()
    }

    fun isAudioPassthroughEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_AUDIO_PASSTHROUGH, false)

    fun setAudioPassthroughEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUDIO_PASSTHROUGH, enabled)
            .apply()
    }

    fun isPosterCardViewEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_POSTER_CARD_VIEW, false)

    fun setPosterCardViewEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_POSTER_CARD_VIEW, enabled)
            .apply()
    }

    fun loadRecentStreams(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_STREAMS, "")
            .orEmpty()
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    fun addRecentStream(
        context: Context,
        url: String,
    ): List<String> {
        val cleaned = url.trim()
        if (cleaned.isEmpty()) return loadRecentStreams(context)
        val updated = (listOf(cleaned) + loadRecentStreams(context).filterNot { it == cleaned })
            .take(MAX_RECENT_STREAMS)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_STREAMS, updated.joinToString("\n"))
            .apply()
        return updated
    }

    private const val KEY_AUTO_TRANSLATE_SUBS = "auto_translate_subs_en_ar"

    fun isAutoTranslateSubtitlesEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_AUTO_TRANSLATE_SUBS, false)

    fun setAutoTranslateSubtitlesEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_TRANSLATE_SUBS, enabled)
            .apply()
    }

    private const val KEY_GEMINI_API_KEY = "gemini_api_key_byok"
    private const val KEY_GEMINI_MODEL = "gemini_model_name"
    private const val KEY_GEMINI_NOTICE_SHOWN = "gemini_srt_notice_shown"
    const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

    fun getGeminiApiKey(context: Context): String = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GEMINI_API_KEY, "")
            .orEmpty()
            .trim()
    }.getOrDefault("")

    fun setGeminiApiKey(
        context: Context,
        apiKey: String,
    ) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_GEMINI_API_KEY, apiKey.trim())
                .apply()
        }
    }

    fun getGeminiModel(context: Context): String = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)
            .orEmpty()
            .trim()
            .removePrefix("models/")
            .ifBlank { DEFAULT_GEMINI_MODEL }
    }.getOrDefault(DEFAULT_GEMINI_MODEL)

    fun setGeminiModel(
        context: Context,
        model: String,
    ) {
        val cleaned = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_GEMINI_MODEL, cleaned)
                .apply()
        }
    }

    fun hasShownGeminiSrtNotice(context: Context): Boolean = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_GEMINI_NOTICE_SHOWN, false)
    }.getOrDefault(false)

    fun markGeminiSrtNoticeShown(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_GEMINI_NOTICE_SHOWN, true)
                .apply()
        }
    }
}

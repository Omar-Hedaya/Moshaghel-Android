package dev.anilbeesetti.nextplayer.core.common

import android.content.Context
import org.json.JSONObject

data class PlaybackPreset(
    val speed: Float = 1.0f,
    val audioBoostPercent: Int = 100,
    val subtitleScale: Float = 1.0f,
)

enum class OrientationFilter {
    ALL,
    PORTRAIT,
    LANDSCAPE,
}

/**
 * Remembers per-video and per-folder playback presets (speed, audio boost, subtitle scale)
 * with clean fallback: video override -> parent folder override -> default.
 */
object FolderPlaybackPresetStore {
    private const val PREFS_NAME = "moshaghel_folder_video_presets"
    private const val KEY_VIDEO_PREFIX = "v:"
    private const val KEY_FOLDER_PREFIX = "f:"

    fun resolveKey(
        videoUri: String?,
        folderPath: String?,
        hasVideoOverride: (String) -> Boolean,
        hasFolderOverride: (String) -> Boolean,
    ): String? {
        val v = videoUri?.takeIf { it.isNotBlank() }
        if (v != null && hasVideoOverride(v)) return "$KEY_VIDEO_PREFIX$v"
        val f = folderPath?.trimEnd('/')?.takeIf { it.isNotBlank() }
        if (f != null && hasFolderOverride(f)) return "$KEY_FOLDER_PREFIX$f"
        return null
    }

    fun matchesOrientation(
        width: Int,
        height: Int,
        filter: OrientationFilter,
    ): Boolean = when (filter) {
        OrientationFilter.ALL -> true
        OrientationFilter.PORTRAIT -> height > width && width > 0
        OrientationFilter.LANDSCAPE -> width >= height && width > 0
    }

    fun saveForVideo(
        context: Context,
        videoUri: String,
        preset: PlaybackPreset,
    ) = save(context, "$KEY_VIDEO_PREFIX$videoUri", preset)

    fun saveForFolder(
        context: Context,
        folderPath: String,
        preset: PlaybackPreset,
    ) = save(context, "$KEY_FOLDER_PREFIX${folderPath.trimEnd('/')}", preset)

    fun loadEffective(
        context: Context,
        videoUri: String?,
        folderPath: String?,
    ): PlaybackPreset {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = resolveKey(
            videoUri = videoUri,
            folderPath = folderPath,
            hasVideoOverride = { prefs.contains("$KEY_VIDEO_PREFIX$it") },
            hasFolderOverride = { prefs.contains("$KEY_FOLDER_PREFIX$it") },
        ) ?: return PlaybackPreset()
        return parseJson(prefs.getString(key, null))
    }

    private fun save(
        context: Context,
        key: String,
        preset: PlaybackPreset,
    ) {
        val json = JSONObject().apply {
            put("speed", preset.speed.coerceIn(0.25f, 4.0f).toDouble())
            put("boost", preset.audioBoostPercent.coerceIn(100, 200))
            put("subScale", preset.subtitleScale.coerceIn(0.6f, 2.5f).toDouble())
        }.toString()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, json)
            .apply()
    }

    internal fun parseJson(raw: String?): PlaybackPreset = runCatching {
        if (raw.isNullOrBlank()) return PlaybackPreset()
        val obj = JSONObject(raw)
        PlaybackPreset(
            speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 4.0f),
            audioBoostPercent = obj.optInt("boost", 100).coerceIn(100, 200),
            subtitleScale = obj.optDouble("subScale", 1.0).toFloat().coerceIn(0.6f, 2.5f),
        )
    }.getOrDefault(PlaybackPreset())
}

package dev.anilbeesetti.nextplayer.core.common

import android.content.Context
import org.json.JSONObject

data class MediaTagOverride(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
)

/**
 * Lightweight local metadata/tags override store (Title, Artist, Album) per media URI.
 * Safe for all containers (mp4/mkv/mp3/m4a/flac) without risking container header corruption.
 */
object MediaTagsStore {
    private const val PREFS_NAME = "moshaghel_media_tags"

    fun serialize(tag: MediaTagOverride): String = JSONObject().apply {
        put("title", tag.title.trim())
        put("artist", tag.artist.trim())
        put("album", tag.album.trim())
    }.toString()

    fun parseJson(raw: String?): MediaTagOverride = runCatching {
        if (raw.isNullOrBlank()) return MediaTagOverride()
        val obj = JSONObject(raw)
        MediaTagOverride(
            title = obj.optString("title", ""),
            artist = obj.optString("artist", ""),
            album = obj.optString("album", ""),
        )
    }.getOrDefault(MediaTagOverride())

    fun load(
        context: Context,
        mediaUri: String?,
    ): MediaTagOverride {
        val key = mediaUri?.takeIf { it.isNotBlank() } ?: return MediaTagOverride()
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null)
        return parseJson(raw)
    }

    fun save(
        context: Context,
        mediaUri: String?,
        tag: MediaTagOverride,
    ) {
        val key = mediaUri?.takeIf { it.isNotBlank() } ?: return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, serialize(tag))
            .apply()
    }
}

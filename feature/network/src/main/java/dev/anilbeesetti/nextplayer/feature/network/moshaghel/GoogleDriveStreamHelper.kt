package dev.anilbeesetti.nextplayer.feature.network.moshaghel

import java.net.URLEncoder

/**
 * Pure-JVM helpers for converting Google Drive share links into direct
 * HTTP streaming URLs suitable for Media3/ExoPlayer without full pre-download.
 */
object GoogleDriveStreamHelper {
    private val FILE_PATH_REGEX = Regex("""drive\.google\.com/file/d/([a-zA-Z0-9_-]{10,})""")
    private val QUERY_ID_REGEX = Regex("""[?&]id=([a-zA-Z0-9_-]{10,})""")

    fun extractFileId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        FILE_PATH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        if (trimmed.contains("drive.google.com", ignoreCase = true) ||
            trimmed.contains("docs.google.com", ignoreCase = true)
        ) {
            QUERY_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    /**
     * Converts a Google Drive share URL into a direct streaming endpoint URL.
     * Returns null if the URL is not a recognized Drive file link.
     */
    fun toDirectStreamUrl(shareUrl: String): String? {
        val fileId = extractFileId(shareUrl) ?: return null
        return "https://drive.google.com/uc?export=download&confirm=t&id=$fileId"
    }

    /**
     * Builds an on-demand online subtitle search URL (no background requests).
     */
    fun buildSubtitleSearchUrl(
        query: String,
        languageCode: String = "ar",
    ): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val lang = if (languageCode.lowercase().startsWith("en")) "eng" else "ara"
        return "https://www.opensubtitles.org/en/search2/sublanguageid-$lang/moviename-$encoded"
    }
}

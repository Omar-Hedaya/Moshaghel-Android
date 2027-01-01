package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import android.content.Context
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.model.Video

enum class QuickFilter {
    ALL,
    IN_PROGRESS,
    REVIEW_QUEUE,
    MKV,
    MP4,
    MIN_5M,
    MIN_15M,
    MIN_30M,
}

object FavoritesStore {
    private const val PREFS_NAME = "moshaghel_favorites"
    private const val KEY_FOLDERS = "favorite_folder_paths"

    fun load(context: Context): Set<String> = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getStringSet(
            KEY_FOLDERS,
            emptySet(),
        )
        ?.toSet()
        .orEmpty()

    fun toggle(
        context: Context,
        folderPath: String,
    ): Set<String> {
        val current = load(context).toMutableSet()
        if (!current.add(folderPath)) {
            current.remove(folderPath)
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putStringSet(
                KEY_FOLDERS,
                current,
            )
            .apply()
        return current
    }
}

internal fun matchesQuickFilter(
    video: Video,
    filter: QuickFilter,
): Boolean {
    val nameExt = video.nameWithExtension.substringAfterLast(
        '.',
        "",
    ).lowercase()
    val pathExt = video.path.substringAfterLast(
        '.',
        "",
    ).lowercase()
    val format = video.format?.lowercase().orEmpty()
    return when (filter) {
        QuickFilter.ALL -> true
        QuickFilter.IN_PROGRESS -> {
            val pos = video.playbackPosition
            pos == null || (pos >= 0L && (video.duration <= 0L || pos < (video.duration * 0.95).toLong()))
        }
        QuickFilter.REVIEW_QUEUE -> false
        QuickFilter.MKV -> nameExt == "mkv" ||
            pathExt == "mkv" ||
            format == "video/x-matroska" ||
            format.contains("matroska") ||
            format == "mkv"
        QuickFilter.MP4 -> nameExt == "mp4" ||
            nameExt == "m4v" ||
            pathExt == "mp4" ||
            pathExt == "m4v" ||
            format.contains("mp4")
        QuickFilter.MIN_5M -> video.duration >= 5L * 60L * 1000L
        QuickFilter.MIN_15M -> video.duration >= 15L * 60L * 1000L
        QuickFilter.MIN_30M -> video.duration >= 30L * 60L * 1000L
    }
}

object ReviewQueueStore {
    private const val PREFS_NAME = "moshaghel_review_queue"
    private const val KEY_URIS = "review_uris"

    fun load(context: Context): Set<String> = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getStringSet(
            KEY_URIS,
            emptySet(),
        )
        ?.toSet()
        .orEmpty()

    fun toggle(
        context: Context,
        videoUri: String,
    ): Set<String> {
        val updated = load(context).toMutableSet()
        if (!updated.add(videoUri)) {
            updated.remove(videoUri)
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putStringSet(
                KEY_URIS,
                updated,
            )
            .apply()
        return updated
    }
}

private val DOWNLOAD_TAG_REGEX = Regex(
    """(?i)\b(480p|720p|1080p|2160p|4k|x264|x265|h264|h265|hevc|av1|aac|ac3|web[\s._-]?dl|bluray|hdrip|yify|rarbg|remux|10bit)\b""",
)
private val TRAILING_HASH_REGEX = Regex("""\s*[\[\(]?[0-9a-fA-F]{8,}[\]\)]?\s*$""")

internal fun cleanDisplayTitle(rawNameWithExt: String): String {
    val withoutExt = rawNameWithExt.substringBeforeLast('.')
    val cleaned = withoutExt
        .replace(
            Regex("""\[[^\]]*\]"""),
            " ",
        )
        .replace(
            DOWNLOAD_TAG_REGEX,
            " ",
        )
        .replace(
            TRAILING_HASH_REGEX,
            "",
        )
        .replace(
            Regex("""[._]+"""),
            " ",
        )
        .replace(
            Regex("""\s+"""),
            " ",
        )
        .trim(' ', '-', '_')
    return cleaned.ifBlank { withoutExt }
}

internal fun applyQuickFiltersAndFavorites(
    holder: MediaHolder,
    favoriteFolderPaths: Set<String>,
    filter: QuickFilter,
): MediaHolder {
    val sortedFolders = holder.folders.sortedByDescending { folder ->
        folder.path in favoriteFolderPaths
    }
    val filteredVideos = holder.videos.filter { video ->
        matchesQuickFilter(
            video = video,
            filter = filter,
        )
    }
    return MediaHolder(
        videos = filteredVideos,
        folders = sortedFolders,
    )
}

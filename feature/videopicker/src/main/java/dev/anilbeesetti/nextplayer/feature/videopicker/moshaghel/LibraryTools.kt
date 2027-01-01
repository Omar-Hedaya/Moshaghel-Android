package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import android.content.Context
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.model.Video

enum class QuickFilter {
    ALL,
    IN_PROGRESS,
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

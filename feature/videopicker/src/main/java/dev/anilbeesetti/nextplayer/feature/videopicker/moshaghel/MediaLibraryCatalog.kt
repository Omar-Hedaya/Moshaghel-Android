package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

enum class MediaTypeFilter {
    ALL,
    VIDEO,
    AUDIO,
    IMAGE,
}

enum class MediaKind {
    VIDEO,
    AUDIO,
    IMAGE,
    UNKNOWN,
}

data class AudioMediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val artist: String?,
    val album: String?,
    val path: String,
    val folderName: String,
    val mimeType: String,
    val extension: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
)

data class ImageMediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val path: String,
    val folderPath: String,
    val folderName: String,
    val mimeType: String,
    val extension: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
)

val audioStoragePermission: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
} else {
    Manifest.permission.READ_EXTERNAL_STORAGE
}

val imageStoragePermission: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_IMAGES
} else {
    Manifest.permission.READ_EXTERNAL_STORAGE
}

object MediaLibraryCatalog {

    val VIDEO_EXTENSIONS: Set<String> = setOf(
        "mp4",
        "m4v",
        "mkv",
        "avi",
        "flv",
        "wmv",
        "ts",
        "m2ts",
        "mov",
        "webm",
        "3gp",
        "ogv",
    )

    val AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3",
        "m4a",
        "aac",
        "flac",
        "ogg",
        "opus",
        "wav",
        "wma",
        "alac",
        "ac3",
        "dts",
        "mka",
    )

    val IMAGE_EXTENSIONS: Set<String> = setOf(
        "jpg",
        "jpeg",
        "png",
        "webp",
        "gif",
        "bmp",
        "heic",
        "heif",
        "avif",
    )

    fun extractExtension(nameOrPath: String): String = nameOrPath
        .substringBefore('?')
        .substringAfterLast('/', nameOrPath)
        .substringAfterLast('.', "")
        .lowercase()

    fun isSupportedVideo(
        nameOrPath: String,
        mimeType: String? = null,
    ): Boolean {
        val ext = extractExtension(nameOrPath)
        return ext in VIDEO_EXTENSIONS || mimeType?.startsWith("video/", ignoreCase = true) == true
    }

    fun isSupportedAudio(
        nameOrPath: String,
        mimeType: String? = null,
    ): Boolean {
        val ext = extractExtension(nameOrPath)
        return ext in AUDIO_EXTENSIONS || mimeType?.startsWith("audio/", ignoreCase = true) == true
    }

    fun isSupportedImage(
        nameOrPath: String,
        mimeType: String? = null,
    ): Boolean {
        val ext = extractExtension(nameOrPath)
        return ext in IMAGE_EXTENSIONS || mimeType?.startsWith("image/", ignoreCase = true) == true
    }

    fun classifyMediaType(
        nameOrPath: String,
        mimeType: String? = null,
    ): MediaKind = when {
        isSupportedVideo(nameOrPath, mimeType) -> MediaKind.VIDEO
        isSupportedAudio(nameOrPath, mimeType) -> MediaKind.AUDIO
        isSupportedImage(nameOrPath, mimeType) -> MediaKind.IMAGE
        else -> MediaKind.UNKNOWN
    }

    fun formatDurationMs(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    fun scanAudioItems(
        context: Context,
        folderPath: String? = null,
    ): List<AudioMediaItem> = runCatching {
        val items = mutableListOf<AudioMediaItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )
        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
        val normalizedFolder = folderPath?.trimEnd('/')

        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val mimeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val durIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val modIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: path.substringAfterLast('/')
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (!isSupportedAudio(displayName.ifBlank { path }, mime)) continue

                val parentPath = path.substringBeforeLast('/', "")
                if (normalizedFolder != null && parentPath.trimEnd('/') != normalizedFolder) {
                    continue
                }

                val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                if (sizeBytes <= 0L) continue

                val artistRaw = if (artistIdx >= 0) cursor.getString(artistIdx) else null
                val artist = artistRaw?.takeIf { it.isNotBlank() && it != "<unknown>" }
                val albumRaw = if (albumIdx >= 0) cursor.getString(albumIdx) else null
                val album = albumRaw?.takeIf { it.isNotBlank() && it != "<unknown>" }
                val durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                val dateMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val folderName = File(parentPath).name.ifBlank { parentPath }
                val ext = extractExtension(displayName.ifBlank { path })

                items.add(
                    AudioMediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        displayName = displayName,
                        artist = artist,
                        album = album,
                        path = path,
                        folderName = folderName,
                        mimeType = mime,
                        extension = ext,
                        durationMs = durationMs,
                        sizeBytes = sizeBytes,
                        dateModifiedSec = dateMod,
                    ),
                )
            }
        }
        items
    }.getOrDefault(emptyList())

    fun scanImageItems(
        context: Context,
        folderPath: String? = null,
    ): List<ImageMediaItem> = runCatching {
        val items = mutableListOf<ImageMediaItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATA,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_MODIFIED,
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
        val normalizedFolder = folderPath?.trimEnd('/')

        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
            val mimeIdx = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
            val wIdx = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
            val hIdx = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
            val sizeIdx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val modIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: path.substringAfterLast('/')
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (!isSupportedImage(displayName.ifBlank { path }, mime)) continue

                val parentPath = path.substringBeforeLast('/', "")
                if (normalizedFolder != null && parentPath.trimEnd('/') != normalizedFolder) {
                    continue
                }

                val sizeBytes = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                if (sizeBytes <= 0L) continue

                val width = if (wIdx >= 0) cursor.getInt(wIdx) else 0
                val height = if (hIdx >= 0) cursor.getInt(hIdx) else 0
                val dateMod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val folderName = File(parentPath).name.ifBlank { parentPath }
                val ext = extractExtension(displayName.ifBlank { path })

                items.add(
                    ImageMediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        displayName = displayName,
                        path = path,
                        folderPath = parentPath,
                        folderName = folderName,
                        mimeType = mime,
                        extension = ext,
                        width = width,
                        height = height,
                        sizeBytes = sizeBytes,
                        dateModifiedSec = dateMod,
                    ),
                )
            }
        }
        items
    }.getOrDefault(emptyList())
}

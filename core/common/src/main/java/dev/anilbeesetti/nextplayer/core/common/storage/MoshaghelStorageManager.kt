package dev.anilbeesetti.nextplayer.core.common.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.io.OutputStream

data class MoshaghelSaveResult(
    val uri: Uri,
    val fileName: String,
    val relativePath: String,
    val folder: MoshaghelFolder,
)

enum class MoshaghelFolder(
    val subfolder: String,
    val supportsNoMedia: Boolean = false,
) {
    RECORDINGS(
        subfolder = "Recordings",
        supportsNoMedia = true,
    ),
    SCREENSHOTS(
        subfolder = "Screenshots",
        supportsNoMedia = true,
    ),
    CLIPS(subfolder = "Clips"),
    AUDIO(subfolder = "Audio"),
    SUBTITLES(subfolder = "Subtitles"),
    BACKUPS(subfolder = "Backups"),
    DOCUMENTS(subfolder = "Documents"),
    TEMP(
        subfolder = "Temp",
        supportsNoMedia = true,
    ),
}

object MoshaghelStorageManager {
    const val ROOT_FOLDER_NAME = "Moshaghel"
    private const val PREFS_NAME = "moshaghel_storage_prefs"
    private const val KEY_CUSTOM_ROOT_URI = "custom_root_tree_uri"
    private const val KEY_NOMEDIA_PREFIX = "nomedia_"
    private const val MAX_FILE_NAME_LENGTH = 80
    private val INVALID_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]+")

    fun relativePathFor(folder: MoshaghelFolder): String =
        "${Environment.DIRECTORY_DOWNLOADS}/$ROOT_FOLDER_NAME/${folder.subfolder}"

    fun displayPathFor(folder: MoshaghelFolder): String =
        "Download/$ROOT_FOLDER_NAME/${folder.subfolder}"

    fun displaySavedPath(
        folder: MoshaghelFolder,
        fileName: String,
    ): String = "${displayPathFor(folder)}/$fileName"

    fun sanitizeFileName(
        rawName: String,
        maxLength: Int = MAX_FILE_NAME_LENGTH,
    ): String {
        val cleaned = rawName
            .replace(INVALID_CHARS_REGEX, "_")
            .trim()
            .trim('.')
            .replace(Regex("_+"), "_")
        if (cleaned.isEmpty()) return "file"

        val dotIndex = cleaned.lastIndexOf('.')
        val hasExt = dotIndex > 0 && dotIndex < cleaned.length - 1
        val base = if (hasExt) cleaned.substring(0, dotIndex) else cleaned
        val ext = if (hasExt) cleaned.substring(dotIndex) else ""
        val allowedBaseLen = (maxLength - ext.length).coerceAtLeast(8)
        val safeBase = base.take(allowedBaseLen).trimEnd('.', ' ', '_')
        return (if (safeBase.isEmpty()) "file" else safeBase) + ext
    }

    fun resolveUniqueFile(
        directory: File,
        desiredName: String,
    ): File {
        val safeName = sanitizeFileName(desiredName)
        val initial = File(directory, safeName)
        if (!initial.exists()) return initial

        val dotIndex = safeName.lastIndexOf('.')
        val hasExt = dotIndex > 0 && dotIndex < safeName.length - 1
        val base = if (hasExt) safeName.substring(0, dotIndex) else safeName
        val ext = if (hasExt) safeName.substring(dotIndex) else ""

        var counter = 1
        while (true) {
            val candidate = File(directory, "${base}_$counter$ext")
            if (!candidate.exists()) return candidate
            counter++
        }
    }

    fun ensureFolder(
        context: Context,
        folder: MoshaghelFolder,
    ): File {
        val publicDownloads = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS,
        )
        val primary = File(
            publicDownloads,
            "$ROOT_FOLDER_NAME/${folder.subfolder}",
        )
        val dir = if (primary.exists() || primary.mkdirs()) {
            primary
        } else {
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "$ROOT_FOLDER_NAME/${folder.subfolder}",
            ).apply { mkdirs() }
        }
        if (folder == MoshaghelFolder.TEMP || isNoMediaEnabled(context, folder)) {
            ensureNoMediaFile(dir, enabled = true)
        }
        return dir
    }

    fun ensureAllSubfolders(context: Context) {
        MoshaghelFolder.entries.forEach { folder ->
            ensureFolder(context, folder)
        }
    }

    fun isNoMediaEnabled(
        context: Context,
        folder: MoshaghelFolder,
    ): Boolean {
        if (folder == MoshaghelFolder.TEMP) return true
        if (!folder.supportsNoMedia) return false
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("$KEY_NOMEDIA_PREFIX${folder.name}", false)
    }

    fun setNoMediaEnabled(
        context: Context,
        folder: MoshaghelFolder,
        enabled: Boolean,
    ) {
        if (!folder.supportsNoMedia || folder == MoshaghelFolder.TEMP) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("$KEY_NOMEDIA_PREFIX${folder.name}", enabled)
            .apply()
        val dir = ensureFolder(context, folder)
        ensureNoMediaFile(dir, enabled = enabled)
    }

    private fun ensureNoMediaFile(
        dir: File,
        enabled: Boolean,
    ) {
        runCatching {
            val noMedia = File(dir, ".nomedia")
            if (enabled) {
                if (!noMedia.exists()) noMedia.createNewFile()
            } else {
                if (noMedia.exists()) noMedia.delete()
            }
        }
    }

    fun getCustomRootTreeUri(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_ROOT_URI, null)

    fun setCustomRootTreeUri(
        context: Context,
        uri: Uri,
    ) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_ROOT_URI, uri.toString())
            .apply()
    }

    fun resetToDefaultRoot(context: Context) {
        val current = getCustomRootTreeUri(context)
        if (current != null) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(current),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CUSTOM_ROOT_URI)
            .apply()
        ensureAllSubfolders(context)
    }

    fun writeAtomically(
        context: Context,
        folder: MoshaghelFolder,
        desiredName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit,
    ): Uri? = writeAtomicallyWithResult(
        context = context,
        folder = folder,
        desiredName = desiredName,
        mimeType = mimeType,
        writer = writer,
    ).getOrNull()?.uri

    fun writeAtomicallyWithResult(
        context: Context,
        folder: MoshaghelFolder,
        desiredName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit,
    ): Result<MoshaghelSaveResult> = runCatching {
        val safeName = sanitizeFileName(desiredName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, relativePathFor(folder))
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore.Downloads insert failed for $safeName")
            try {
                resolver.openOutputStream(uri)?.use(writer)
                    ?: error("Failed to open output stream for $uri")
                val done = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, done, null, null)
                if (updated <= 0) {
                    error("Failed to finalize MediaStore entry for $safeName")
                }
                val finalName = resolver.query(
                    uri,
                    arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: safeName
                MoshaghelSaveResult(
                    uri = uri,
                    fileName = finalName,
                    relativePath = displaySavedPath(folder, finalName),
                    folder = folder,
                )
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            val dir = ensureFolder(context, folder)
            val finalFile = resolveUniqueFile(dir, safeName)
            val tempFile = File(
                ensureFolder(context, MoshaghelFolder.TEMP),
                "${finalFile.name}.tmp",
            )
            try {
                tempFile.outputStream().use(writer)
                val target = if (tempFile.renameTo(finalFile)) {
                    finalFile
                } else {
                    tempFile.copyTo(finalFile, overwrite = false)
                    tempFile.delete()
                    finalFile
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(target.absolutePath),
                    arrayOf(mimeType),
                    null,
                )
                MoshaghelSaveResult(
                    uri = Uri.fromFile(target),
                    fileName = target.name,
                    relativePath = displaySavedPath(folder, target.name),
                    folder = folder,
                )
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                throw t
            }
        }
    }

    fun cleanupStaleTempAndPending(
        context: Context,
        maxAgeMs: Long = 10L * 60L * 1000L,
    ): Int {
        val cutoffMs = System.currentTimeMillis() - maxAgeMs
        var removed = 0

        listOf(
            ensureFolder(context, MoshaghelFolder.TEMP),
            File(context.cacheDir, "capture_tmp"),
        ).forEach { dir ->
            dir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.name.endsWith(".tmp") &&
                    file.lastModified() < cutoffMs
                ) {
                    if (file.delete()) removed++
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val cutoffSec = cutoffMs / 1000L
                val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND " +
                    "${MediaStore.Downloads.IS_PENDING} = 1 AND " +
                    "${MediaStore.Downloads.DATE_MODIFIED} < ?"
                val args = arrayOf(
                    "${Environment.DIRECTORY_DOWNLOADS}/$ROOT_FOLDER_NAME/%",
                    cutoffSec.toString(),
                )
                removed += context.contentResolver.delete(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    selection,
                    args,
                )
            }
        }
        return removed
    }

    fun listLegacyCaptureFiles(context: Context): List<File> {
        val legacyDirs = listOf(
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "Moshaghel/Captures",
            ),
            File(
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
                "Moshaghel_Captures",
            ),
        )
        return legacyDirs.flatMap { dir ->
            dir.listFiles()?.filter { file ->
                file.isFile && !file.name.endsWith(".tmp") &&
                    file.extension.lowercase() in setOf("mp4", "png", "jpg", "jpeg")
            }.orEmpty()
        }
    }

    fun migrateLegacyCaptures(context: Context): Int {
        val files = listLegacyCaptureFiles(context)
        var migrated = 0
        files.forEach { src ->
            val isVideo = src.extension.lowercase() == "mp4"
            val targetFolder = if (isVideo) MoshaghelFolder.RECORDINGS else MoshaghelFolder.SCREENSHOTS
            val dstDir = ensureFolder(context, targetFolder)
            val dst = resolveUniqueFile(dstDir, src.name)
            val ok = runCatching {
                val moved = src.renameTo(dst)
                if (!moved) {
                    src.copyTo(dst, overwrite = false)
                    src.delete()
                }
                val mime = if (isVideo) "video/mp4" else "image/png"
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dst.absolutePath),
                    arrayOf(mime),
                    null,
                )
            }.isSuccess
            if (ok) migrated++
        }
        return migrated
    }

    fun buildOpenFolderIntent(
        context: Context,
        folder: MoshaghelFolder = MoshaghelFolder.RECORDINGS,
    ): Intent {
        val customUri = getCustomRootTreeUri(context)
        if (customUri != null) {
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(customUri), DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val docId = "primary:${relativePathFor(folder)}"
        val uri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            docId,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

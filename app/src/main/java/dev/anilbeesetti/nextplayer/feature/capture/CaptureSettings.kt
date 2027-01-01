package dev.anilbeesetti.nextplayer.feature.capture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CaptureResolution(val label: String, val width: Int, val height: Int) {
    RES_720P(
        label = "720p",
        width = 720,
        height = 1280,
    ),
    RES_1080P(
        label = "1080p",
        width = 1080,
        height = 1920,
    ),
    RES_NATIVE(
        label = "Native",
        width = 0,
        height = 0,
    ),
}

enum class CaptureFps(val value: Int) {
    FPS_30(30),
    FPS_60(60),
}

enum class CaptureAudioSource {
    MUTE,
    MIC,
    INTERNAL,
}

data class CaptureSettings(
    val resolution: CaptureResolution = CaptureResolution.RES_1080P,
    val fps: CaptureFps = CaptureFps.FPS_30,
    val audioSource: CaptureAudioSource = CaptureAudioSource.MUTE,
    val bitrateMbps: Int = 8,
    val countdownEnabled: Boolean = true,
    val hideOnRecord: Boolean = true,
    val customTreeUri: String? = null,
)

data class CapturedMediaItem(
    val file: File,
    val name: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

object CaptureSettingsStore {
    private const val PREFS_NAME = "moshaghel_capture_settings"
    private const val KEY_RES = "resolution"
    private const val KEY_FPS = "fps"
    private const val KEY_AUDIO = "audio_source"
    private const val KEY_BITRATE = "bitrate_mbps"
    private const val KEY_COUNTDOWN = "countdown"
    private const val KEY_HIDE = "hide_on_record"
    private const val KEY_TREE_URI = "custom_tree_uri"

    fun load(context: Context): CaptureSettings {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val resName = prefs.getString(
            KEY_RES,
            CaptureResolution.RES_1080P.name,
        )
        val fpsValue = prefs.getInt(
            KEY_FPS,
            CaptureFps.FPS_30.value,
        )
        val audioName = prefs.getString(
            KEY_AUDIO,
            CaptureAudioSource.MUTE.name,
        )
        return CaptureSettings(
            resolution = CaptureResolution.entries.firstOrNull { it.name == resName }
                ?: CaptureResolution.RES_1080P,
            fps = CaptureFps.entries.firstOrNull { it.value == fpsValue }
                ?: CaptureFps.FPS_30,
            audioSource = CaptureAudioSource.entries.firstOrNull { it.name == audioName }
                ?: CaptureAudioSource.MUTE,
            bitrateMbps = prefs.getInt(
                KEY_BITRATE,
                8,
            ).coerceIn(
                2,
                24,
            ),
            countdownEnabled = prefs.getBoolean(
                KEY_COUNTDOWN,
                true,
            ),
            hideOnRecord = prefs.getBoolean(
                KEY_HIDE,
                true,
            ),
            customTreeUri = prefs.getString(
                KEY_TREE_URI,
                null,
            ),
        )
    }

    fun save(
        context: Context,
        settings: CaptureSettings,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_RES,
                settings.resolution.name,
            )
            .putInt(
                KEY_FPS,
                settings.fps.value,
            )
            .putString(
                KEY_AUDIO,
                settings.audioSource.name,
            )
            .putInt(
                KEY_BITRATE,
                settings.bitrateMbps.coerceIn(
                    2,
                    24,
                ),
            )
            .putBoolean(
                KEY_COUNTDOWN,
                settings.countdownEnabled,
            )
            .putBoolean(
                KEY_HIDE,
                settings.hideOnRecord,
            )
            .putString(
                KEY_TREE_URI,
                settings.customTreeUri,
            )
            .apply()
    }
}

object CaptureDirectoryManager {
    private const val DEFAULT_SUBDIR = "Moshaghel/Captures"

    fun ensureDefaultDirectory(context: Context): File {
        val publicMovies = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_MOVIES,
        )
        val primary = File(
            publicMovies,
            DEFAULT_SUBDIR,
        )
        if (primary.exists() || primary.mkdirs()) {
            return primary
        }
        val fallback = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
            "Moshaghel_Captures",
        )
        fallback.mkdirs()
        return fallback
    }

    fun buildFileName(
        isVideo: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val stamp = SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.ROOT,
        ).format(Date(nowMs))
        return if (isVideo) {
            "Moshaghel_REC_$stamp.mp4"
        } else {
            "Moshaghel_SHOT_$stamp.png"
        }
    }

    fun listCapturedItems(context: Context): List<CapturedMediaItem> {
        val dir = ensureDefaultDirectory(context)
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { file ->
            file.isFile && file.extension.lowercase() in setOf(
                "mp4",
                "png",
                "jpg",
            )
        }.map { file ->
            CapturedMediaItem(
                file = file,
                name = file.name,
                isVideo = file.extension.lowercase() == "mp4",
                sizeBytes = file.length(),
                lastModifiedMs = file.lastModified(),
            )
        }.sortedByDescending { it.lastModifiedMs }
    }

    fun getShareUri(
        context: Context,
        file: File,
    ): Uri = runCatching {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }.getOrElse { Uri.fromFile(file) }

    fun shareCapture(
        context: Context,
        item: CapturedMediaItem,
    ) {
        val uri = getShareUri(
            context = context,
            file = item.file,
        )
        val mime = if (item.isVideo) "video/mp4" else "image/png"
        val targets = listOf(
            "org.localsend.localsend_app",
            "com.vesec.app",
            "com.omarhedaya.vesec",
        )
        val pm = context.packageManager
        val matchedPkg = targets.firstOrNull { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(
                Intent.EXTRA_STREAM,
                uri,
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (matchedPkg != null) setPackage(matchedPkg)
        }
        val launched = runCatching {
            if (matchedPkg != null) {
                context.startActivity(intent)
            } else {
                val chooser = Intent.createChooser(
                    intent,
                    item.name,
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
        if (launched.isFailure && matchedPkg != null) {
            intent.setPackage(null)
            val chooser = Intent.createChooser(
                intent,
                item.name,
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(chooser) }
        }
    }

    fun renameCapture(
        item: CapturedMediaItem,
        newBaseName: String,
    ): Boolean {
        val cleaned = newBaseName.trim().replace(
            Regex("""[\\/:*?"<>|]+"""),
            "_",
        )
        if (cleaned.isEmpty()) return false
        val ext = item.file.extension
        val target = File(
            item.file.parentFile ?: return false,
            "$cleaned.$ext",
        )
        if (target.exists()) return false
        return item.file.renameTo(target)
    }

    fun deleteCapture(item: CapturedMediaItem): Boolean = !item.file.exists() || item.file.delete()
}

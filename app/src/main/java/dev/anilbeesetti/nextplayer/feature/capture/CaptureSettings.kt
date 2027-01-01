package dev.anilbeesetti.nextplayer.feature.capture

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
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
    RES_2K_1440P(
        label = "2K (1440p)",
        width = 1440,
        height = 2560,
    ),
    RES_NATIVE(
        label = "Native",
        width = 0,
        height = 0,
    ),
}

enum class CaptureOrientation {
    AUTO,
    PORTRAIT,
    LANDSCAPE,
}

enum class CaptureFps(val value: Int) {
    FPS_30(30),
    FPS_60(60),
}

enum class CaptureQuality {
    AUTO,
    STANDARD,
    HIGH,
}

enum class CaptureCodec(val mime: String) {
    H264("video/avc"),
    HEVC("video/hevc"),
}

enum class CaptureAudioSource {
    MUTE,
    MIC,
    INTERNAL,
    BOTH,
}

data class CaptureSettings(
    val resolution: CaptureResolution = CaptureResolution.RES_1080P,
    val orientation: CaptureOrientation = CaptureOrientation.AUTO,
    val fps: CaptureFps = CaptureFps.FPS_30,
    val audioSource: CaptureAudioSource = CaptureAudioSource.MUTE,
    val quality: CaptureQuality = CaptureQuality.AUTO,
    val codec: CaptureCodec = CaptureCodec.H264,
    val countdownEnabled: Boolean = true,
    val hideOnRecord: Boolean = true,
    val customTreeUri: String? = null,
) {
    fun resolveBitrateBps(): Int {
        if (quality == CaptureQuality.AUTO) return autoBitrateBps(resolution, fps, codec)
        val baseMbps = when (resolution) {
            CaptureResolution.RES_720P -> if (quality == CaptureQuality.HIGH) 8 else 5
            CaptureResolution.RES_1080P -> if (quality == CaptureQuality.HIGH) 14 else 8
            CaptureResolution.RES_2K_1440P -> if (quality == CaptureQuality.HIGH) 22 else 14
            CaptureResolution.RES_NATIVE -> if (quality == CaptureQuality.HIGH) 16 else 10
        }
        val fpsFactor = if (fps == CaptureFps.FPS_60) 1.35f else 1.0f
        val codecFactor = if (codec == CaptureCodec.HEVC) HEVC_BITRATE_FACTOR else 1.0f
        return (baseMbps * fpsFactor * codecFactor * 1_000_000f).toInt()
    }

    companion object {
        const val HEVC_BITRATE_FACTOR = 0.65f

        /**
         * Smart bitrate: enough for crisp text without wasting storage.
         * ~6 Mbps for 1080p@30, ~11 Mbps for 1080p@60, lower for 720p.
         */
        fun autoBitrateBps(
            resolution: CaptureResolution,
            fps: CaptureFps,
            codec: CaptureCodec = CaptureCodec.H264,
        ): Int {
            val is60 = fps == CaptureFps.FPS_60
            val mbps = when (resolution) {
                CaptureResolution.RES_720P -> if (is60) 5.0f else 3.5f
                CaptureResolution.RES_1080P -> if (is60) 11.0f else 6.0f
                CaptureResolution.RES_2K_1440P -> if (is60) 18.0f else 10.0f
                CaptureResolution.RES_NATIVE -> if (is60) 12.0f else 7.0f
            }
            val factor = if (codec == CaptureCodec.HEVC) HEVC_BITRATE_FACTOR else 1.0f
            return (mbps * factor * 1_000_000f).toInt()
        }
    }
}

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
    private const val KEY_ORIENTATION = "orientation"
    private const val KEY_FPS = "fps"
    private const val KEY_AUDIO = "audio_source"
    private const val KEY_QUALITY = "quality"
    private const val KEY_CODEC = "codec"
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
        val orientName = prefs.getString(
            KEY_ORIENTATION,
            CaptureOrientation.AUTO.name,
        )
        val fpsValue = prefs.getInt(
            KEY_FPS,
            CaptureFps.FPS_30.value,
        )
        val audioName = prefs.getString(
            KEY_AUDIO,
            CaptureAudioSource.MUTE.name,
        )
        val qualityName = prefs.getString(
            KEY_QUALITY,
            CaptureQuality.AUTO.name,
        )
        val codecName = prefs.getString(
            KEY_CODEC,
            CaptureCodec.H264.name,
        )
        return CaptureSettings(
            resolution = CaptureResolution.entries.firstOrNull { it.name == resName }
                ?: CaptureResolution.RES_1080P,
            orientation = CaptureOrientation.entries.firstOrNull { it.name == orientName }
                ?: CaptureOrientation.AUTO,
            fps = CaptureFps.entries.firstOrNull { it.value == fpsValue }
                ?: CaptureFps.FPS_30,
            audioSource = CaptureAudioSource.entries.firstOrNull { it.name == audioName }
                ?: CaptureAudioSource.MUTE,
            quality = CaptureQuality.entries.firstOrNull { it.name == qualityName }
                ?: CaptureQuality.AUTO,
            codec = CaptureCodec.entries.firstOrNull { it.name == codecName }
                ?: CaptureCodec.H264,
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
            .putString(
                KEY_ORIENTATION,
                settings.orientation.name,
            )
            .putInt(
                KEY_FPS,
                settings.fps.value,
            )
            .putString(
                KEY_AUDIO,
                settings.audioSource.name,
            )
            .putString(
                KEY_QUALITY,
                settings.quality.name,
            )
            .putString(
                KEY_CODEC,
                settings.codec.name,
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

    fun alignTo16(value: Int): Int {
        val safe = value.coerceAtLeast(16)
        return (safe / 16) * 16
    }

    fun resolveDimensions(
        resolution: CaptureResolution,
        orientation: CaptureOrientation,
        displayWidth: Int,
        displayHeight: Int,
    ): Pair<Int, Int> {
        val baseW = if (resolution.width > 0) resolution.width else displayWidth
        val baseH = if (resolution.height > 0) resolution.height else displayHeight
        val shortSide = minOf(baseW, baseH)
        val longSide = maxOf(baseW, baseH)
        val isDisplayLandscape = displayWidth > displayHeight
        val useLandscape = when (orientation) {
            CaptureOrientation.AUTO -> isDisplayLandscape
            CaptureOrientation.PORTRAIT -> false
            CaptureOrientation.LANDSCAPE -> true
        }
        val rawW = if (useLandscape) longSide else shortSide
        val rawH = if (useLandscape) shortSide else longSide
        return alignTo16(rawW) to alignTo16(rawH)
    }

    fun ensureDefaultDirectory(context: Context): File =
        MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.RECORDINGS)

    fun screenshotsDirectory(context: Context): File =
        MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SCREENSHOTS)

    fun tempDir(context: Context): File =
        MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.TEMP)

    fun cleanupStaleTempFiles(
        context: Context,
        maxAgeMs: Long = 10L * 60L * 1000L,
    ): Int = MoshaghelStorageManager.cleanupStaleTempAndPending(
        context = context,
        maxAgeMs = maxAgeMs,
    )

    fun commitTempFileAtomically(
        context: Context,
        tempFile: File,
        finalFile: File,
        mimeType: String,
    ): File {
        val targetFolder = if (mimeType.startsWith("image/")) {
            MoshaghelFolder.SCREENSHOTS
        } else {
            MoshaghelFolder.RECORDINGS
        }
        val targetDir = MoshaghelStorageManager.ensureFolder(context, targetFolder)
        val safeFinal = MoshaghelStorageManager.resolveUniqueFile(targetDir, finalFile.name)
        val committed = if (tempFile.renameTo(safeFinal)) {
            safeFinal
        } else {
            tempFile.copyTo(
                target = safeFinal,
                overwrite = false,
            )
            tempFile.delete()
            safeFinal
        }
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(committed.absolutePath),
                arrayOf(mimeType),
                null,
            )
        }
        return committed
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
        val dirs = listOf(
            ensureDefaultDirectory(context),
            screenshotsDirectory(context),
        ).distinctBy { it.absolutePath }
        return dirs.flatMap { dir ->
            dir.listFiles()?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".tmp") &&
                    file.extension.lowercase() in setOf(
                        "mp4",
                        "png",
                        "jpg",
                    )
            }.orEmpty()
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

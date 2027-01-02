package dev.anilbeesetti.nextplayer.feature.social

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File

enum class SocialQuality(
    val formatSelector: String,
    val isAudioOnly: Boolean = false,
) {
    Q360P("best[height<=360]/best"),
    Q720P("best[height<=720]/best"),
    Q1080P("best[height<=1080]/best"),
    BEST("best"),
    AUDIO_ONLY("bestaudio/best", isAudioOnly = true),
}

data class ParsedSocialMedia(
    val title: String,
    val directUrl: String,
    val audioUrl: String?,
    val durationSec: Long,
    val ext: String,
)

/**
 * Direct social link extraction & download powered by youtubedl-android (yt-dlp).
 * Strictly truncates output filenames via %(title).50s [%(id)s].%(ext)s and
 * --restrict-filenames to prevent Errno 36 (File name too long) on Android filesystems.
 */
object YtDlpHelper {
    const val SAFE_OUTPUT_TEMPLATE: String = "%(title).50s [%(id)s].%(ext)s"
    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    @Volatile
    private var initialized = false

    fun extractFirstUrl(sharedText: String?): String? {
        if (sharedText.isNullOrBlank()) return null
        return URL_REGEX.find(sharedText)?.value?.trimEnd('.', ',', ')', ']')
    }

    fun buildOutputTemplate(outputDir: File): String =
        File(outputDir, SAFE_OUTPUT_TEMPLATE).absolutePath

    fun buildSafeDownloadRequest(
        url: String,
        outputDir: File,
        quality: SocialQuality,
    ): YoutubeDLRequest = YoutubeDLRequest(url).apply {
        addOption("-f", quality.formatSelector)
        addOption("-o", buildOutputTemplate(outputDir))
        addOption("--restrict-filenames")
        addOption("--no-playlist")
        addOption("--no-mtime")
        if (quality.isAudioOnly) {
            addOption("--extract-audio")
            addOption("--audio-format", "m4a")
        }
    }

    fun ensureInitialized(context: Context): Boolean {
        if (initialized) return true
        return synchronized(this) {
            if (initialized) return@synchronized true
            runCatching {
                YoutubeDL.getInstance().init(context.applicationContext)
                initialized = true
                true
            }.getOrDefault(false)
        }
    }

    fun parseMedia(
        context: Context,
        url: String,
        quality: SocialQuality,
    ): Result<ParsedSocialMedia> = runCatching {
        check(ensureInitialized(context)) { "yt-dlp engine failed to initialize" }
        val videoReq = YoutubeDLRequest(url).apply {
            addOption("-f", quality.formatSelector)
            addOption("--no-playlist")
        }
        val info = YoutubeDL.getInstance().getInfo(videoReq)
        val directUrl = info.url?.takeIf { it.isNotBlank() }
            ?: error("Could not extract playable URL")
        val audioUrl = runCatching {
            val audioReq = YoutubeDLRequest(url).apply {
                addOption("-f", SocialQuality.AUDIO_ONLY.formatSelector)
                addOption("--no-playlist")
            }
            YoutubeDL.getInstance().getInfo(audioReq).url?.takeIf { it.isNotBlank() }
        }.getOrNull()

        ParsedSocialMedia(
            title = info.title?.ifBlank { "Video" } ?: "Video",
            directUrl = directUrl,
            audioUrl = audioUrl,
            durationSec = info.duration.toLong().coerceAtLeast(0L),
            ext = info.ext?.ifBlank { "mp4" } ?: "mp4",
        )
    }

    fun downloadToMoshaghel(
        context: Context,
        url: String,
        quality: SocialQuality,
        onProgress: (Float) -> Unit,
    ): Result<MoshaghelSaveResult> = runCatching {
        check(ensureInitialized(context)) { "yt-dlp engine failed to initialize" }
        val workDir = File(context.cacheDir, "ytdlp_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val req = buildSafeDownloadRequest(url, workDir, quality)
            YoutubeDL.getInstance().execute(req) { progress, _, _ ->
                if (progress >= 0f) {
                    onProgress((progress / 100f).coerceIn(0f, 1f))
                }
            }
            val downloaded = workDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                ?.maxByOrNull { it.lastModified() }
                ?: error("Download completed but output file was not found")

            val targetFolder = if (quality.isAudioOnly) {
                MoshaghelFolder.AUDIO
            } else {
                MoshaghelFolder.RECORDINGS
            }
            val mimeType = if (quality.isAudioOnly) "audio/mp4" else "video/mp4"
            val safeName = MoshaghelStorageManager.sanitizeFileName(downloaded.name)
            MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = targetFolder,
                desiredName = safeName,
                mimeType = mimeType,
            ) { out ->
                downloaded.inputStream().use { it.copyTo(out) }
            }.getOrThrow()
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    fun updateEngine(context: Context): Result<String> = runCatching {
        check(ensureInitialized(context)) { "yt-dlp engine failed to initialize" }
        val status = YoutubeDL.getInstance().updateYoutubeDL(
            context.applicationContext,
            YoutubeDL.UpdateChannel.STABLE,
        )
        status?.name ?: "DONE"
    }
}

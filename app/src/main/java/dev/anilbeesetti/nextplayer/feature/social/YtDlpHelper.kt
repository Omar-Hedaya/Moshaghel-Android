package dev.anilbeesetti.nextplayer.feature.social

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File

enum class AudioDownloadFormat(
    val formatId: String,
    val label: String,
    val mimeType: String,
) {
    M4A("m4a", "M4A", "audio/mp4"),
    MP3("mp3", "MP3", "audio/mpeg"),
}

data class DownloadProgressInfo(
    val fraction: Float,
    val speedLabel: String? = null,
    val etaLabel: String? = null,
    val sizeLabel: String? = null,
)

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
    const val SAFE_PLAYLIST_TEMPLATE: String = "%(playlist_index)03d - %(title).45s [%(id)s].%(ext)s"
    private const val COOKIES_FILE_NAME = "ytdlp_cookies.txt"
    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val PLAYLIST_URL_REGEX = Regex(
        """(?i)([?&]list=|youtube\.com/playlist|youtube\.com/@|youtube\.com/channel/|youtube\.com/c/|facebook\.com/.*/playlists)""",
    )
    private val SPEED_REGEX = Regex("""at\s+([0-9.]+(?:[KMG]i?B)/s)""", RegexOption.IGNORE_CASE)
    private val ETA_REGEX = Regex("""ETA\s+([0-9:]+)""", RegexOption.IGNORE_CASE)
    private val SIZE_REGEX = Regex("""of\s+~?([0-9.]+(?:[KMG]i?B))""", RegexOption.IGNORE_CASE)

    @Volatile
    private var initialized = false

    fun parseProgressLine(
        line: String?,
        progress: Float,
    ): DownloadProgressInfo {
        val raw = line.orEmpty()
        return DownloadProgressInfo(
            fraction = if (progress >= 0f) (progress / 100f).coerceIn(0f, 1f) else 0f,
            speedLabel = SPEED_REGEX.find(raw)?.groupValues?.getOrNull(1),
            etaLabel = ETA_REGEX.find(raw)?.groupValues?.getOrNull(1),
            sizeLabel = SIZE_REGEX.find(raw)?.groupValues?.getOrNull(1),
        )
    }

    fun extractFirstUrl(sharedText: String?): String? {
        if (sharedText.isNullOrBlank()) return null
        return URL_REGEX.find(sharedText)?.value?.trimEnd('.', ',', ')', ']')
    }

    fun isPlaylistUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return PLAYLIST_URL_REGEX.containsMatchIn(url)
    }

    /**
     * When Data Saver is enabled: caps metered (mobile data) connections to 360p/480p or audio-only,
     * and allows up to 1080p/best on Wi-Fi.
     */
    fun resolveDataSaverQuality(
        dataSaverEnabled: Boolean,
        isMeteredConnection: Boolean,
        selected: SocialQuality,
    ): SocialQuality {
        if (!dataSaverEnabled) return selected
        return if (isMeteredConnection) {
            if (selected.isAudioOnly) SocialQuality.AUDIO_ONLY else SocialQuality.Q360P
        } else {
            if (selected.isAudioOnly) SocialQuality.AUDIO_ONLY else SocialQuality.Q1080P
        }
    }

    private fun cookiesFile(context: Context): File =
        File(context.applicationContext.filesDir, COOKIES_FILE_NAME)

    fun hasCookies(context: Context): Boolean = cookiesFile(context).let { it.exists() && it.length() > 0L }

    fun importCookies(
        context: Context,
        sourceUri: android.net.Uri,
    ): Result<Unit> = runCatching {
        val dst = cookiesFile(context)
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            dst.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Cannot open cookies file")
    }

    fun deleteCookies(context: Context): Boolean = runCatching {
        val file = cookiesFile(context)
        !file.exists() || file.delete()
    }.getOrDefault(false)

    private fun YoutubeDLRequest.attachCookiesIfPresent(context: Context): YoutubeDLRequest = apply {
        val file = cookiesFile(context)
        if (file.exists() && file.length() > 0L) {
            addOption("--cookies", file.absolutePath)
        }
    }

    fun buildOutputTemplate(outputDir: File): String =
        File(outputDir, SAFE_OUTPUT_TEMPLATE).absolutePath

    fun buildPlaylistOutputTemplate(outputDir: File): String =
        File(outputDir, SAFE_PLAYLIST_TEMPLATE).absolutePath

    fun buildSafeDownloadRequest(
        url: String,
        outputDir: File,
        quality: SocialQuality,
        allowPlaylist: Boolean = false,
        audioFormat: AudioDownloadFormat = AudioDownloadFormat.M4A,
    ): YoutubeDLRequest = YoutubeDLRequest(url).apply {
        addOption("-f", quality.formatSelector)
        addOption(
            "-o",
            if (allowPlaylist) buildPlaylistOutputTemplate(outputDir) else buildOutputTemplate(outputDir),
        )
        addOption("--restrict-filenames")
        addOption("--continue")
        addOption("--no-update")
        addOption("--no-warnings")
        if (!allowPlaylist) {
            addOption("--no-playlist")
        }
        addOption("--no-mtime")
        if (quality.isAudioOnly) {
            addOption("--extract-audio")
            addOption("--audio-format", audioFormat.formatId)
        }
    }

    internal fun extractConciseError(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return "Unknown yt-dlp error"
        val errorLine = text.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
        return errorLine ?: text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("WARNING:", ignoreCase = true) }
            .lastOrNull()
            ?: text.take(220)
    }

    fun getYtDlpVersion(context: Context): String = runCatching {
        ensureInitializedResult(context)
        YoutubeDL.getInstance().version(context.applicationContext)?.takeIf { it.isNotBlank() } ?: "—"
    }.getOrDefault("—")

    @Volatile
    private var lastInitError: String? = null

    fun ensureInitializedResult(context: Context): Result<Unit> {
        if (initialized) return Result.success(Unit)
        return synchronized(this) {
            if (initialized) return@synchronized Result.success(Unit)
            runCatching {
                YoutubeDL.getInstance().init(context.applicationContext)
                initialized = true
                lastInitError = null
            }.onFailure { err ->
                val detail = buildString {
                    append(err.javaClass.simpleName)
                    if (!err.message.isNullOrBlank()) {
                        append(": ")
                        append(err.message)
                    }
                    err.cause?.message?.takeIf { it.isNotBlank() }?.let { causeMsg ->
                        append(" (")
                        append(causeMsg)
                        append(")")
                    }
                }
                lastInitError = detail
            }
        }
    }

    fun ensureInitialized(context: Context): Boolean =
        ensureInitializedResult(context).isSuccess

    private fun requireInitialized(context: Context) {
        val result = ensureInitializedResult(context)
        if (result.isFailure) {
            val detail = lastInitError
                ?: result.exceptionOrNull()?.message
                ?: "unknown error"
            throw IllegalStateException("yt-dlp engine failed to initialize: $detail")
        }
    }

    fun parseMedia(
        context: Context,
        url: String,
        quality: SocialQuality,
    ): Result<ParsedSocialMedia> = runCatching {
        requireInitialized(context)
        val videoReq = YoutubeDLRequest(url).apply {
            addOption("-f", quality.formatSelector)
            addOption("--no-playlist")
            addOption("--no-update")
            addOption("--no-warnings")
            attachCookiesIfPresent(context)
        }
        val info = YoutubeDL.getInstance().getInfo(videoReq)
        val directUrl = info.url?.takeIf { it.isNotBlank() }
            ?: error("Could not extract playable URL")
        val audioUrl = runCatching {
            val audioReq = YoutubeDLRequest(url).apply {
                addOption("-f", SocialQuality.AUDIO_ONLY.formatSelector)
                addOption("--no-playlist")
                addOption("--no-update")
                addOption("--no-warnings")
                attachCookiesIfPresent(context)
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
    }.recoverCatching { err ->
        throw IllegalStateException(extractConciseError(err.message), err)
    }

    fun downloadToMoshaghel(
        context: Context,
        url: String,
        quality: SocialQuality,
        allowPlaylist: Boolean = false,
        audioFormat: AudioDownloadFormat = AudioDownloadFormat.M4A,
        onProgress: (Float) -> Unit,
        onProgressInfo: (DownloadProgressInfo) -> Unit = {},
    ): Result<MoshaghelSaveResult> = runCatching {
        requireInitialized(context)
        val urlHash = (url.trim().hashCode().toUInt()).toString(16)
        val workDir = File(context.cacheDir, "ytdlp_resume_$urlHash").apply {
            mkdirs()
        }
        val req = buildSafeDownloadRequest(
            url = url,
            outputDir = workDir,
            quality = quality,
            allowPlaylist = allowPlaylist,
            audioFormat = audioFormat,
        ).attachCookiesIfPresent(context)
        YoutubeDL.getInstance().execute(req) { progress, _, line ->
            val info = parseProgressLine(line, progress)
            if (progress >= 0f) {
                onProgress(info.fraction)
            }
            onProgressInfo(info)
        }
        val downloadedFiles = workDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            ?.sortedBy { it.name }
            .orEmpty()
        if (downloadedFiles.isEmpty()) {
            error("Download completed but output file was not found")
        }

        val targetFolder = if (quality.isAudioOnly) {
            MoshaghelFolder.AUDIO
        } else {
            MoshaghelFolder.RECORDINGS
        }
        val mimeType = if (quality.isAudioOnly) audioFormat.mimeType else "video/mp4"
        var lastSaved: MoshaghelSaveResult? = null
        for (file in downloadedFiles) {
            val safeName = MoshaghelStorageManager.sanitizeFileName(file.name)
            lastSaved = MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = targetFolder,
                desiredName = safeName,
                mimeType = mimeType,
            ) { out ->
                file.inputStream().use { it.copyTo(out) }
            }.getOrThrow()
        }
        runCatching { workDir.deleteRecursively() }
        lastSaved ?: error("No files saved")
    }.recoverCatching { err ->
        throw IllegalStateException(extractConciseError(err.message), err)
    }

    fun updateEngine(context: Context): Result<String> = runCatching {
        requireInitialized(context)
        val status = YoutubeDL.getInstance().updateYoutubeDL(
            context.applicationContext,
            YoutubeDL.UpdateChannel.STABLE,
        )
        status?.name ?: "DONE"
    }
}

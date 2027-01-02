package dev.anilbeesetti.nextplayer.feature.social

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient
import dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val maxHeight: Int = Int.MAX_VALUE,
) {
    Q360P("best[height<=360][ext=mp4]/best[height<=360]/bestvideo[height<=360]+bestaudio/best", maxHeight = 360),
    Q720P("best[height<=720][ext=mp4]/best[height<=720]/bestvideo[height<=720]+bestaudio/best", maxHeight = 720),
    Q1080P("best[height<=1080][ext=mp4]/best[height<=1080]/bestvideo[height<=1080]+bestaudio/best", maxHeight = 1080),
    BEST("best[ext=mp4]/bestvideo*+bestaudio/best", maxHeight = Int.MAX_VALUE),
    AUDIO_ONLY("bestaudio[ext=m4a]/bestaudio/best", isAudioOnly = true, maxHeight = 0),
}

data class ParsedSocialMedia(
    val title: String,
    val directUrl: String,
    val audioUrl: String?,
    val durationSec: Long,
    val ext: String,
    val actualHeight: Int = 0,
    val streamQualityLabel: String = "",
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
    private val YOUTUBE_URL_REGEX = Regex(
        """(?i)(youtube\.com|youtu\.be|youtube-nocookie\.com)""",
    )
    private val FALLBACK_FORMAT_SELECTORS = listOf(
        "bestvideo*+bestaudio/best",
        "best",
    )
    private val YOUTUBE_CLIENT_ARGS: List<String?> = listOf(
        null, // Default yt-dlp extraction (no forced player_client)
        "youtube:player_client=tv,android_vr,mweb",
        "youtube:player_client=ios",
    )
    private val SPEED_REGEX = Regex("""at\s+([0-9.]+(?:[KMG]i?B)/s)""", RegexOption.IGNORE_CASE)
    private val ETA_REGEX = Regex("""ETA\s+([0-9:]+)""", RegexOption.IGNORE_CASE)
    private val SIZE_REGEX = Regex("""of\s+~?([0-9.]+(?:[KMG]i?B))""", RegexOption.IGNORE_CASE)

    @Volatile
    private var initialized = false

    @Volatile
    private var lastKnownVersion: String? = null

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

    fun isYouTubeUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return YOUTUBE_URL_REGEX.containsMatchIn(url)
    }

    internal fun isFormatUnavailableError(message: String?): Boolean {
        val text = message?.lowercase().orEmpty()
        return text.contains("requested format is not available") ||
            text.contains("no video formats found") ||
            text.contains("sign in to confirm") ||
            text.contains("po token")
    }

    private fun clientArgsCandidates(url: String): List<String?> =
        if (isYouTubeUrl(url)) YOUTUBE_CLIENT_ARGS else listOf(null)

    private fun YoutubeDLRequest.attachExtractorArgsIfPresent(extractorArgs: String?): YoutubeDLRequest = apply {
        if (!extractorArgs.isNullOrBlank()) {
            addOption("--extractor-args", extractorArgs)
        }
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
        formatOverride: String? = null,
        useFormatFlag: Boolean = true,
        extractorArgs: String? = null,
        playlistItemsSpec: String? = null,
    ): YoutubeDLRequest = YoutubeDLRequest(url).apply {
        if (useFormatFlag) {
            addOption("-f", formatOverride ?: quality.formatSelector)
        }
        addOption(
            "-o",
            if (allowPlaylist) buildPlaylistOutputTemplate(outputDir) else buildOutputTemplate(outputDir),
        )
        addOption("--restrict-filenames")
        addOption("--trim-filenames", "80")
        addOption("--continue")
        addOption("--no-update")
        addOption("--no-warnings")
        attachExtractorArgsIfPresent(extractorArgs)
        if (!allowPlaylist) {
            addOption("--no-playlist")
        } else if (!playlistItemsSpec.isNullOrBlank()) {
            addOption("--playlist-items", playlistItemsSpec)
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
        val initRes = ensureInitializedResult(context)
        if (initRes.isFailure) return@runCatching lastKnownVersion ?: "—"
        val appCtx = context.applicationContext
        val instance = YoutubeDL.getInstance()
        val direct = runCatching { instance.version(appCtx)?.trim() }.getOrNull()
        if (!direct.isNullOrBlank()) {
            lastKnownVersion = direct
            return@runCatching direct
        }
        val reflected = runCatching {
            val method = instance.javaClass.getMethod("versionName", Context::class.java)
            (method.invoke(instance, appCtx) as? String)?.trim()
        }.getOrNull()
        if (!reflected.isNullOrBlank()) {
            lastKnownVersion = reflected
            return@runCatching reflected
        }
        lastKnownVersion ?: "—"
    }.getOrDefault(lastKnownVersion ?: "—")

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

    private fun fetchInfoWithFallback(
        context: Context,
        url: String,
        primaryFormat: String?,
    ) = run {
        val clients = clientArgsCandidates(url)
        val formatCandidates: List<String?> = buildList {
            if (!primaryFormat.isNullOrBlank()) add(primaryFormat)
            addAll(FALLBACK_FORMAT_SELECTORS)
            add(null) // Fallback: no -f flag so metadata/formats dump succeeds
        }.distinct()
        var lastErr: Throwable? = null
        for ((clientIdx, extractorArgs) in clients.withIndex()) {
            for ((fmtIdx, formatSelector) in formatCandidates.withIndex()) {
                val req = YoutubeDLRequest(url).apply {
                    if (!formatSelector.isNullOrBlank()) {
                        addOption("-f", formatSelector)
                    }
                    addOption("--no-playlist")
                    addOption("--no-update")
                    addOption("--no-warnings")
                    attachExtractorArgsIfPresent(extractorArgs)
                    attachCookiesIfPresent(context)
                }
                val attempt = runCatching { YoutubeDL.getInstance().getInfo(req) }
                if (attempt.isSuccess) return@run attempt.getOrThrow()
                lastErr = attempt.exceptionOrNull()
                val hasMoreFormats = fmtIdx < formatCandidates.lastIndex
                val hasMoreClients = clientIdx < clients.lastIndex
                if (!isFormatUnavailableError(lastErr?.message)) {
                    if (hasMoreClients) break else throw lastErr ?: IllegalStateException("yt-dlp getInfo failed")
                }
                if (!hasMoreFormats && !hasMoreClients) {
                    throw lastErr ?: IllegalStateException("yt-dlp getInfo failed")
                }
            }
        }
        throw lastErr ?: IllegalStateException("yt-dlp getInfo failed")
    }

    private data class SelectedStream(
        val videoUrl: String,
        val audioUrl: String?,
        val height: Int,
        val ext: String,
        val qualityLabel: String,
    )

    private fun selectBestStream(
        infoUrl: String?,
        infoExt: String?,
        formats: List<com.yausername.youtubedl_android.mapper.VideoFormat>?,
        quality: SocialQuality,
    ): SelectedStream? {
        val candidates = formats.orEmpty().filter { !it.url.isNullOrBlank() }

        fun isAudioOnlyFormat(f: com.yausername.youtubedl_android.mapper.VideoFormat): Boolean =
            (f.vcodec.isNullOrBlank() || f.vcodec == "none") &&
                !f.acodec.isNullOrBlank() && f.acodec != "none"

        fun isMuxedFormat(f: com.yausername.youtubedl_android.mapper.VideoFormat): Boolean =
            !f.vcodec.isNullOrBlank() && f.vcodec != "none" &&
                !f.acodec.isNullOrBlank() && f.acodec != "none"

        fun isVideoOnlyFormat(f: com.yausername.youtubedl_android.mapper.VideoFormat): Boolean =
            !f.vcodec.isNullOrBlank() && f.vcodec != "none" &&
                (f.acodec.isNullOrBlank() || f.acodec == "none")

        fun isHlsManifest(f: com.yausername.youtubedl_android.mapper.VideoFormat): Boolean =
            f.ext.equals("m3u8", ignoreCase = true) ||
                f.ext.equals("m3u8_native", ignoreCase = true) ||
                f.url.orEmpty().contains(".m3u8", ignoreCase = true)

        val bestAudio = candidates
            .filter { isAudioOnlyFormat(it) }
            .sortedWith(
                compareByDescending<com.yausername.youtubedl_android.mapper.VideoFormat> {
                    it.ext.equals("m4a", ignoreCase = true)
                }.thenByDescending { it.abr },
            )
            .firstOrNull()
        val bestAudioUrl = bestAudio?.url

        if (quality.isAudioOnly) {
            val url = bestAudioUrl
                ?: candidates.firstOrNull { !it.acodec.isNullOrBlank() && it.acodec != "none" }?.url
                ?: infoUrl?.takeIf { it.isNotBlank() }
                ?: return null
            return SelectedStream(
                videoUrl = url,
                audioUrl = url,
                height = 0,
                ext = bestAudio?.ext?.ifBlank { "m4a" } ?: "m4a",
                qualityLabel = "Audio",
            )
        }

        val maxH = quality.maxHeight
        val playableVideo = candidates.filter { it.height > 0 && (isMuxedFormat(it) || isVideoOnlyFormat(it) || isHlsManifest(it)) }

        // Prefer matching requested height (<= maxH), falling back to smallest above maxH if none exist
        val matching = playableVideo.filter { it.height <= maxH }
        val pool = if (matching.isNotEmpty()) matching else playableVideo

        // Separate high-res DASH video-only (paired with bestAudioUrl) and HLS/muxed
        val bestDashWithAudio = if (!bestAudioUrl.isNullOrBlank()) {
            pool.filter { isVideoOnlyFormat(it) }
                .sortedWith(
                    compareByDescending<com.yausername.youtubedl_android.mapper.VideoFormat> { it.height }
                        .thenByDescending { it.ext.equals("mp4", ignoreCase = true) },
                )
                .firstOrNull()
        } else {
            null
        }
        val bestHls = pool.filter { isHlsManifest(it) }
            .maxByOrNull { it.height }
        val bestMuxed = pool.filter { isMuxedFormat(it) }
            .sortedWith(
                compareByDescending<com.yausername.youtubedl_android.mapper.VideoFormat> { it.height }
                    .thenByDescending { it.ext.equals("mp4", ignoreCase = true) },
            )
            .firstOrNull()

        // Pick whichever yields the highest true resolution (e.g., 720p/1080p DASH+audio over 360p muxed)
        val bestChoice = listOfNotNull(
            bestMuxed?.let { Triple(it, null as String?, 3) },
            bestHls?.let { Triple(it, null as String?, 2) },
            bestDashWithAudio?.let { Triple(it, bestAudioUrl, 1) },
        ).sortedWith(
            compareByDescending<Triple<com.yausername.youtubedl_android.mapper.VideoFormat, String?, Int>> {
                it.first.height
            }.thenByDescending { it.third },
        ).firstOrNull()

        if (bestChoice != null) {
            val (fmt, sidecarAudio, _) = bestChoice
            val h = fmt.height
            return SelectedStream(
                videoUrl = fmt.url.orEmpty(),
                audioUrl = sidecarAudio ?: bestAudioUrl,
                height = h,
                ext = fmt.ext?.ifBlank { "mp4" } ?: "mp4",
                qualityLabel = if (h > 0) "${h}p" else "Auto",
            )
        }

        val fallbackUrl = infoUrl?.takeIf { it.isNotBlank() } ?: candidates.firstOrNull()?.url ?: return null
        return SelectedStream(
            videoUrl = fallbackUrl,
            audioUrl = bestAudioUrl,
            height = 0,
            ext = infoExt?.ifBlank { "mp4" } ?: "mp4",
            qualityLabel = "Auto",
        )
    }

    fun parseMedia(
        context: Context,
        url: String,
        quality: SocialQuality,
    ): Result<ParsedSocialMedia> = runCatching {
        requireInitialized(context)
        val info = fetchInfoWithFallback(
            context = context,
            url = url,
            primaryFormat = if (quality.isAudioOnly) quality.formatSelector else null,
        )
        val selected = selectBestStream(
            infoUrl = info.url,
            infoExt = info.ext,
            formats = info.formats,
            quality = quality,
        ) ?: error("Could not extract playable URL")

        val audioUrl = selected.audioUrl ?: runCatching {
            fetchInfoWithFallback(
                context = context,
                url = url,
                primaryFormat = SocialQuality.AUDIO_ONLY.formatSelector,
            ).let { audioInfo ->
                selectBestStream(
                    infoUrl = audioInfo.url,
                    infoExt = audioInfo.ext,
                    formats = audioInfo.formats,
                    quality = SocialQuality.AUDIO_ONLY,
                )?.videoUrl
            }
        }.getOrNull()

        ParsedSocialMedia(
            title = info.title?.ifBlank { "Video" } ?: "Video",
            directUrl = selected.videoUrl,
            audioUrl = audioUrl,
            durationSec = info.duration.toLong().coerceAtLeast(0L),
            ext = selected.ext,
            actualHeight = selected.height,
            streamQualityLabel = selected.qualityLabel,
        )
    }.recoverCatching { err ->
        throw IllegalStateException(extractConciseError(err.message), err)
    }

    data class PlaylistEntryItem(
        val index: Int,
        val id: String,
        val title: String,
        val url: String,
    )

    fun listPlaylistEntries(
        context: Context,
        url: String,
        maxItems: Int = 60,
    ): Result<List<PlaylistEntryItem>> = runCatching {
        requireInitialized(context)
        val req = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--playlist-end", maxItems.coerceIn(1, 200).toString())
            addOption("--no-update")
            addOption("--no-warnings")
            addOption("--print", "%(playlist_index)s\t%(id)s\t%(title)s\t%(url)s")
            attachCookiesIfPresent(context)
        }
        val response = YoutubeDL.getInstance().execute(req)
        val output = response.out.orEmpty()
        output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.contains('\t') }
            .mapIndexedNotNull { idx, line ->
                val parts = line.split('\t', limit = 4)
                val id = parts.getOrNull(1)?.trim().orEmpty()
                val title = parts.getOrNull(2)?.trim().orEmpty().ifBlank { "Video ${idx + 1}" }
                val rawUrl = parts.getOrNull(3)?.trim().orEmpty()
                val itemIndex = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: (idx + 1)
                val resolvedUrl = when {
                    rawUrl.startsWith("http") -> rawUrl
                    id.isNotBlank() && isYouTubeUrl(url) -> "https://www.youtube.com/watch?v=$id"
                    else -> rawUrl
                }
                if (id.isBlank() && resolvedUrl.isBlank()) {
                    null
                } else {
                    PlaylistEntryItem(
                        index = itemIndex,
                        id = id.ifBlank { itemIndex.toString() },
                        title = title,
                        url = resolvedUrl,
                    )
                }
            }
            .toList()
    }

    fun cancelDownload(processId: String): Boolean = runCatching {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }.getOrDefault(false)

    fun downloadToMoshaghel(
        context: Context,
        url: String,
        quality: SocialQuality,
        allowPlaylist: Boolean = false,
        audioFormat: AudioDownloadFormat = AudioDownloadFormat.M4A,
        playlistItemsSpec: String? = null,
        processId: String? = null,
        onProgress: (Float) -> Unit,
        onProgressInfo: (DownloadProgressInfo) -> Unit = {},
    ): Result<MoshaghelSaveResult> = runCatching {
        requireInitialized(context)
        val urlHash = (url.trim().hashCode().toUInt()).toString(16)
        val workDir = File(context.cacheDir, "ytdlp_resume_$urlHash").apply {
            mkdirs()
        }
        val clients = clientArgsCandidates(url)
        val formatCandidates = (listOf(quality.formatSelector) + FALLBACK_FORMAT_SELECTORS).distinct()
        var lastErr: Throwable? = null
        var succeeded = false
        outer@ for ((clientIdx, extractorArgs) in clients.withIndex()) {
            for ((fmtIdx, formatSelector) in formatCandidates.withIndex()) {
                val req = buildSafeDownloadRequest(
                    url = url,
                    outputDir = workDir,
                    quality = quality,
                    allowPlaylist = allowPlaylist,
                    audioFormat = audioFormat,
                    formatOverride = formatSelector,
                    extractorArgs = extractorArgs,
                    playlistItemsSpec = playlistItemsSpec,
                ).attachCookiesIfPresent(context)
                val attempt = runCatching {
                    YoutubeDL.getInstance().execute(
                        request = req,
                        processId = processId,
                    ) { progress, _, line ->
                        val info = parseProgressLine(line, progress)
                        if (progress >= 0f) {
                            onProgress(info.fraction)
                        }
                        onProgressInfo(info)
                    }
                }
                if (attempt.isSuccess) {
                    succeeded = true
                    break@outer
                }
                lastErr = attempt.exceptionOrNull()
                val hasMoreFormats = fmtIdx < formatCandidates.lastIndex
                val hasMoreClients = clientIdx < clients.lastIndex
                if (!isFormatUnavailableError(lastErr?.message)) {
                    if (hasMoreClients) break else throw lastErr ?: IllegalStateException("yt-dlp download failed")
                }
                if (!hasMoreFormats && !hasMoreClients) {
                    throw lastErr ?: IllegalStateException("yt-dlp download failed")
                }
            }
        }
        if (!succeeded) {
            throw lastErr ?: IllegalStateException("yt-dlp download failed")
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
        getYtDlpVersion(context)
        status?.name ?: "DONE"
    }

    internal fun stripMarkdownFormatting(text: String): String = text
        .replace("**", "")
        .replace("__", "")
        .replace("*", "")
        .replace("`", "")
        .replace(Regex("(?m)^#{1,6}\\s+"), "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    suspend fun diagnoseErrorWithAi(
        context: Context,
        errorText: String,
        qualityLabel: String,
        audioOnly: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = PlaybackAdvancedSettingsStore.getGeminiApiKey(context)
            if (apiKey.isBlank()) {
                error("يرجى إضافة مفتاح Gemini API أولاً من إعدادات الترجمة (BYOK)")
            }
            val modelId = PlaybackAdvancedSettingsStore.getGeminiModel(context)
            val mode = if (audioOnly) "صوت فقط" else "فيديو ($qualityLabel)"
            val prompt = buildString {
                appendLine("أنت مساعد تقني لتطبيق مشغّل فيديو أندرويد يستخدم yt-dlp.")
                appendLine("اشرح سبب الخطأ التالي في سطرين أو 3 سطور عربية بسيطة ومختصرة مع خطوات عملية (مثل تحديث yt-dlp أو خفض الجودة أو استيراد cookies.txt).")
                appendLine("اكتب نصاً عربياً عادياً بدون أي رموز Markdown مثل * أو ** أو #.")
                appendLine("الوضع المختار: $mode")
                appendLine("الخطأ:")
                appendLine(errorText.take(1200))
            }
            val response = GeminiModelsClient.generateTextSync(
                apiKey = apiKey,
                modelId = modelId,
                prompt = prompt,
            )
            val cleaned = stripMarkdownFormatting(response)
            if (cleaned.isBlank()) {
                error("لم يُرجع النموذج تشخيصاً، حاول مرة أخرى")
            }
            cleaned
        }
    }
}

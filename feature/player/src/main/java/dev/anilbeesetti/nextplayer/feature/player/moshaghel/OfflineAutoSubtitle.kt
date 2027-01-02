package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.floor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val WHISPER_PINNED_REV = "5359861c739e955e79d9a303bcbc70fb988958b1"
private const val TARGET_SAMPLE_RATE = 16000
private const val TARGET_CHANNELS = 1
private const val BITS_PER_SAMPLE = 16
private const val WAV_HEADER_SIZE = 44

enum class AsrModelProfile(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val sizeLabel: String,
    val downloadUrl: String,
    val sha256: String,
) {
    TINY_FAST(
        id = "tiny_q5_1",
        fileName = "ggml-tiny-q5_1.bin",
        sizeBytes = 32_152_673L,
        sizeLabel = "32 MB",
        downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/" +
            "$WHISPER_PINNED_REV/ggml-tiny-q5_1.bin",
        sha256 = "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
    ),
    BASE_ACCURATE(
        id = "base_q5_1",
        fileName = "ggml-base-q5_1.bin",
        sizeBytes = 59_707_625L,
        sizeLabel = "60 MB",
        downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/" +
            "$WHISPER_PINNED_REV/ggml-base-q5_1.bin",
        sha256 = "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
    ),
}

data class GeneratedSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

enum class AsrUnavailableReason {
    NATIVE_ENGINE_MISSING,
    MODEL_NOT_DOWNLOADED,
    MODEL_CORRUPT,
}

class AsrUnavailableException(
    val reason: AsrUnavailableReason,
    message: String,
) : IllegalStateException(message)

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : ModelDownloadState
    data object Verifying : ModelDownloadState
    data object Ready : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

interface OfflineAsrEngine {
    val isAvailable: Boolean
    val engineName: String

    suspend fun transcribe(
        wavFile: File,
        modelFile: File,
        language: String? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<List<GeneratedSubtitleCue>>
}

object OnDeviceWhisperBridge : OfflineAsrEngine {
    private val candidateLibraries = listOf(
        "whisper_android",
        "whisper",
        "sherpa-onnx-jni",
    )

    private var loadedLibrary: String? = null
    private var loadAttempted = false

    override val isAvailable: Boolean
        get() {
            ensureProbe()
            return loadedLibrary != null
        }

    override val engineName: String
        get() {
            ensureProbe()
            return loadedLibrary ?: "unavailable"
        }

    @Synchronized
    private fun ensureProbe() {
        if (loadAttempted) return
        loadAttempted = true
        for (libName in candidateLibraries) {
            val loaded = runCatching {
                System.loadLibrary(libName)
                true
            }.getOrDefault(false)
            if (loaded) {
                loadedLibrary = libName
                return
            }
        }
    }

    override suspend fun transcribe(
        wavFile: File,
        modelFile: File,
        language: String?,
        onProgress: (Float) -> Unit,
    ): Result<List<GeneratedSubtitleCue>> = withContext(Dispatchers.Default) {
        if (!modelFile.exists() || modelFile.length() == 0L) {
            return@withContext Result.failure(
                AsrUnavailableException(
                    reason = AsrUnavailableReason.MODEL_NOT_DOWNLOADED,
                    message = "Model file not downloaded",
                ),
            )
        }
        if (!isAvailable) {
            return@withContext Result.failure(
                AsrUnavailableException(
                    reason = AsrUnavailableReason.NATIVE_ENGINE_MISSING,
                    message = "On-device ASR native engine is not bundled in this build",
                ),
            )
        }
        runCatching {
            val bridgeClass = Class.forName(
                "dev.anilbeesetti.nextplayer.asr.NativeWhisperAdapter",
            )
            val method = bridgeClass.getMethod(
                "transcribeWav",
                String::class.java,
                String::class.java,
                String::class.java,
            )
            onProgress(0.25f)
            val rawSrt = method.invoke(
                null,
                wavFile.absolutePath,
                modelFile.absolutePath,
                language ?: "auto",
            ) as? String ?: error("Native ASR engine returned empty output")
            onProgress(0.95f)
            AutoSubtitleCache.parseSrt(rawSrt)
        }.recoverCatching { throwable ->
            if (throwable is CancellationException) throw throwable
            if (throwable is ClassNotFoundException || throwable is NoSuchMethodException) {
                throw AsrUnavailableException(
                    reason = AsrUnavailableReason.NATIVE_ENGINE_MISSING,
                    message = "Native ASR adapter is not present in this build",
                )
            }
            throw throwable
        }
    }
}

object Sha256Verifier {
    fun computeHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        BufferedInputStream(FileInputStream(file)).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(
                    buffer,
                    0,
                    read,
                )
            }
        }
        return digest.digest().joinToString("") { byte ->
            String.format(
                Locale.ROOT,
                "%02x",
                byte,
            )
        }
    }

    fun matches(
        file: File,
        expectedSha256: String,
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        val normalizedExpected = expectedSha256.trim().lowercase(Locale.ROOT)
        if (normalizedExpected.isEmpty()) return false
        return computeHex(file) == normalizedExpected
    }

    fun sha256String(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { byte ->
            String.format(
                Locale.ROOT,
                "%02x",
                byte,
            )
        }
    }
}

object OfflineAsrModelManager {
    private const val MODELS_DIR_NAME = "asr_models"

    fun modelsDir(context: Context): File = File(
        context.filesDir,
        MODELS_DIR_NAME,
    ).apply { mkdirs() }

    fun modelFile(
        context: Context,
        profile: AsrModelProfile,
    ): File = File(
        modelsDir(context),
        profile.fileName,
    )

    fun isModelReady(
        context: Context,
        profile: AsrModelProfile,
    ): Boolean {
        val file = modelFile(
            context = context,
            profile = profile,
        )
        return file.exists() && file.length() == profile.sizeBytes
    }

    fun deleteModel(
        context: Context,
        profile: AsrModelProfile,
    ): Boolean {
        val partFile = File(
            modelsDir(context),
            "${profile.fileName}.part",
        )
        if (partFile.exists()) partFile.delete()
        val file = modelFile(
            context = context,
            profile = profile,
        )
        return !file.exists() || file.delete()
    }

    suspend fun downloadAndVerify(
        context: Context,
        profile: AsrModelProfile,
        onState: (ModelDownloadState) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = modelsDir(context)
        val destination = File(
            dir,
            profile.fileName,
        )
        val tempFile = File(
            dir,
            "${profile.fileName}.part",
        )

        try {
            if (destination.exists() &&
                destination.length() == profile.sizeBytes &&
                Sha256Verifier.matches(
                    file = destination,
                    expectedSha256 = profile.sha256,
                )
            ) {
                onState(ModelDownloadState.Ready)
                return@withContext Result.success(destination)
            }

            if (tempFile.exists()) tempFile.delete()

            val connection = (
                URL(profile.downloadUrl).openConnection() as HttpURLConnection
                ).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }

            try {
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) {
                    val message = "HTTP $code"
                    onState(ModelDownloadState.Error(message))
                    return@withContext Result.failure(IllegalStateException(message))
                }

                val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                    ?: profile.sizeBytes
                var downloadedBytes = 0L
                val buffer = ByteArray(32 * 1024)

                connection.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(
                                buffer,
                                0,
                                read,
                            )
                            downloadedBytes += read
                            val progress = (downloadedBytes.toFloat() / totalBytes.toFloat())
                                .coerceIn(
                                    0f,
                                    1f,
                                )
                            onState(
                                ModelDownloadState.Downloading(
                                    progress = progress,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                ),
                            )
                        }
                        output.fd.sync()
                    }
                }
            } finally {
                connection.disconnect()
            }

            currentCoroutineContext().ensureActive()
            onState(ModelDownloadState.Verifying)

            val checksumValid = Sha256Verifier.matches(
                file = tempFile,
                expectedSha256 = profile.sha256,
            )
            if (!checksumValid) {
                tempFile.delete()
                val message = "SHA-256 verification failed"
                onState(ModelDownloadState.Error(message))
                return@withContext Result.failure(
                    AsrUnavailableException(
                        reason = AsrUnavailableReason.MODEL_CORRUPT,
                        message = message,
                    ),
                )
            }

            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(
                    target = destination,
                    overwrite = true,
                )
                tempFile.delete()
            }
            onState(ModelDownloadState.Ready)
            Result.success(destination)
        } catch (cancel: CancellationException) {
            if (tempFile.exists()) tempFile.delete()
            throw cancel
        } catch (t: Throwable) {
            if (tempFile.exists()) tempFile.delete()
            val message = t.message ?: "Download failed"
            onState(ModelDownloadState.Error(message))
            Result.failure(t)
        }
    }
}

object AutoSubtitleCache {
    private const val CACHE_DIR_NAME = "auto_subtitles"

    fun cacheDir(context: Context): File = File(
        context.filesDir,
        CACHE_DIR_NAME,
    ).apply { mkdirs() }

    fun buildCacheKey(
        mediaKey: String,
        rangeStartMs: Long?,
        rangeEndMs: Long?,
    ): String {
        val raw = "$mediaKey|${rangeStartMs ?: 0L}|${rangeEndMs ?: -1L}"
        return Sha256Verifier.sha256String(raw).take(32)
    }

    fun cacheFile(
        context: Context,
        mediaKey: String,
        rangeStartMs: Long?,
        rangeEndMs: Long?,
    ): File {
        val key = buildCacheKey(
            mediaKey = mediaKey,
            rangeStartMs = rangeStartMs,
            rangeEndMs = rangeEndMs,
        )
        return File(
            cacheDir(context),
            "$key.srt",
        )
    }

    fun hasCachedSubtitle(
        context: Context,
        mediaKey: String,
        rangeStartMs: Long?,
        rangeEndMs: Long?,
    ): Boolean {
        val file = cacheFile(
            context = context,
            mediaKey = mediaKey,
            rangeStartMs = rangeStartMs,
            rangeEndMs = rangeEndMs,
        )
        return file.exists() && file.length() > 0L
    }

    fun saveCues(
        context: Context,
        mediaKey: String,
        rangeStartMs: Long?,
        rangeEndMs: Long?,
        cues: List<GeneratedSubtitleCue>,
        normalizeRtl: Boolean,
        offsetMs: Long = 0L,
    ): File {
        val adjustedCues = cues.map { cue ->
            val shiftedStart = (cue.startMs + offsetMs).coerceAtLeast(0L)
            val shiftedEnd = (cue.endMs + offsetMs).coerceAtLeast(shiftedStart + 200L)
            val processedText = if (normalizeRtl) {
                SubtitleArabicNormalizer.normalizeArabicCueText(cue.text)
            } else {
                cue.text
            }
            GeneratedSubtitleCue(
                startMs = shiftedStart,
                endMs = shiftedEnd,
                text = processedText,
            )
        }
        val srt = formatSrt(adjustedCues)
        val file = cacheFile(
            context = context,
            mediaKey = mediaKey,
            rangeStartMs = rangeStartMs,
            rangeEndMs = rangeEndMs,
        )
        file.writeText(
            text = srt,
            charset = Charsets.UTF_8,
        )
        return file
    }

    data class SubtitleDiagnosticReport(
        val hasIssue: Boolean,
        val summary: String,
    )

    fun inspectAndDiagnose(
        player: Player,
        srtFile: File?,
        expectedLanguage: String?,
        errorMessage: String? = null,
    ): SubtitleDiagnosticReport {
        val exists = srtFile?.exists() == true
        val sizeBytes = if (exists) srtFile!!.length() else 0L
        val raw = if (exists && sizeBytes > 0L) {
            runCatching { srtFile!!.readText(Charsets.UTF_8) }.getOrDefault("")
        } else {
            ""
        }
        val cues = if (raw.isNotEmpty()) parseSrt(raw) else emptyList()
        val firstTimestamp = Regex("""\d{2}:\d{2}:\d{2},\d{3}\s*-->\s*\d{2}:\d{2}:\d{2},\d{3}""")
            .find(raw)
            ?.value
            ?: "none"
        val textDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val textGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val selectedTextTracks = textGroups.count { it.isSelected }
        val trackSummary = if (textGroups.isEmpty()) {
            "none (0 groups)"
        } else {
            textGroups.joinToString("; ") { group ->
                val fmt = if (group.length > 0) group.getTrackFormat(0) else null
                "lang=${fmt?.language ?: "?"}, label=${fmt?.label ?: "?"}, selected=${group.isSelected}"
            }
        }
        val hasIssue = !errorMessage.isNullOrBlank() ||
            !exists ||
            sizeBytes == 0L ||
            cues.isEmpty() ||
            firstTimestamp == "none" ||
            textDisabled ||
            textGroups.isEmpty() ||
            selectedTextTracks == 0

        val report = buildString {
            appendLine("=== Moshaghel Subtitle Diagnostic ===")
            appendLine("SRT Path: ${srtFile?.absolutePath ?: "null"}")
            appendLine("File Exists: $exists | Size: $sizeBytes bytes")
            appendLine("Cue Count: ${cues.size} | First Timestamp: $firstTimestamp")
            appendLine("Expected Language: ${expectedLanguage ?: "auto"}")
            appendLine("Text Track Disabled: $textDisabled")
            appendLine("Active ExoPlayer Text Tracks: $trackSummary")
            appendLine("Selected Text Tracks: $selectedTextTracks")
            if (!errorMessage.isNullOrBlank()) {
                appendLine("Error: $errorMessage")
            }
        }.trim()

        return SubtitleDiagnosticReport(hasIssue = hasIssue, summary = report)
    }

    fun attachSrtToPlayer(
        player: Player,
        srtFile: File,
        label: String,
        language: String? = null,
    ): Boolean {
        val currentItem = player.currentMediaItem ?: return false
        val validSrt = runCatching {
            srtFile.exists() && srtFile.length() > 0L &&
                srtFile.readText(Charsets.UTF_8).contains("-->")
        }.getOrDefault(false)
        if (!validSrt) return false

        val resolvedLang = language?.takeIf { it.isNotBlank() }
            ?: when {
                srtFile.name.endsWith(".en.srt", ignoreCase = true) -> "en"
                srtFile.name.endsWith(".fr.srt", ignoreCase = true) -> "fr"
                srtFile.name.endsWith(".de.srt", ignoreCase = true) -> "de"
                srtFile.name.endsWith(".es.srt", ignoreCase = true) -> "es"
                else -> "ar"
            }

        val subtitleUri = Uri.fromFile(srtFile)
        val subConfig = MediaItem.SubtitleConfiguration.Builder(subtitleUri)
            .setMimeType(MimeTypes.APPLICATION_SUBRIP)
            .setLanguage(resolvedLang)
            .setLabel(label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_AUTOSELECT)
            .build()
        val existing = currentItem.localConfiguration
            ?.subtitleConfigurations
            .orEmpty()
            .filterNot { it.uri == subtitleUri }
        val updated = currentItem.buildUpon()
            .setSubtitleConfigurations(existing + subConfig)
            .build()
        val position = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.isPlaying
        val index = player.currentMediaItemIndex

        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setPreferredTextLanguage(resolvedLang)
            .build()

        player.replaceMediaItem(
            index,
            updated,
        )
        if (player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
        player.seekTo(position)
        if (wasPlaying) player.play()
        return true
    }

    internal fun formatSrt(cues: List<GeneratedSubtitleCue>): String {
        if (cues.isEmpty()) return ""
        return cues.mapIndexed { index, cue ->
            val start = formatSrtTimestamp(cue.startMs)
            val end = formatSrtTimestamp(cue.endMs.coerceAtLeast(cue.startMs + 200L))
            "${index + 1}\n$start --> $end\n${cue.text.trim()}"
        }.joinToString(
            separator = "\n\n",
            postfix = "\n",
        )
    }

    internal fun formatSrtTimestamp(positionMs: Long): String {
        val clamped = positionMs.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(
            Locale.ROOT,
            "%02d:%02d:%02d,%03d",
            hours,
            minutes,
            seconds,
            millis,
        )
    }

    internal fun parseSrt(raw: String): List<GeneratedSubtitleCue> {
        val normalized = raw
            .replace(
                "\r\n",
                "\n",
            )
            .replace(
                '\r',
                '\n',
            )
            .trim()
        if (normalized.isEmpty()) return emptyList()

        return normalized.split(Regex("""\n{2,}""")).mapNotNull { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.size < 2) return@mapNotNull null
            val timingLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timingLineIndex < 0) return@mapNotNull null
            val parts = lines[timingLineIndex].split("-->")
            if (parts.size != 2) return@mapNotNull null
            val startMs = parseSrtTimestamp(parts[0].trim()) ?: return@mapNotNull null
            val endMs = parseSrtTimestamp(parts[1].trim()) ?: return@mapNotNull null
            val text = lines.drop(timingLineIndex + 1).joinToString("\n").trim()
            if (text.isEmpty()) return@mapNotNull null
            GeneratedSubtitleCue(
                startMs = startMs,
                endMs = endMs.coerceAtLeast(startMs + 200L),
                text = text,
            )
        }
    }

    private fun parseSrtTimestamp(value: String): Long? {
        val match = Regex("""(\d{2}):(\d{2}):(\d{2})[,.](\d{3})""").find(value) ?: return null
        val hours = match.groupValues[1].toLongOrNull() ?: return null
        val minutes = match.groupValues[2].toLongOrNull() ?: return null
        val seconds = match.groupValues[3].toLongOrNull() ?: return null
        val millis = match.groupValues[4].toLongOrNull() ?: return null
        return hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + millis
    }
}

object Pcm16kAudioExtractor {
    private const val AUDIO_CACHE_DIR = "asr_audio"
    private const val CODEC_TIMEOUT_US = 10_000L

    suspend fun extractToWav(
        context: Context,
        mediaUri: Uri,
        rangeStartMs: Long? = null,
        rangeEndMs: Long? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(
            context.cacheDir,
            AUDIO_CACHE_DIR,
        ).apply { mkdirs() }
        val outputFile = File(
            dir,
            "extract_${System.currentTimeMillis()}.wav",
        )
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        var pfd: android.os.ParcelFileDescriptor? = null
        try {
            val audioTrackIndex = openExtractorWithFallback(
                extractor = extractor,
                context = context,
                mediaUri = mediaUri,
                onPfd = { pfd = it },
            )
            if (audioTrackIndex < 0) {
                return@withContext Result.failure(
                    IllegalStateException("لا يوجد مسار صوتي في هذا الملف (أو صيغة الصوت غير مدعومة للاستخراج)"),
                )
            }
            extractor.selectTrack(audioTrackIndex)
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: error("Audio track MIME type is missing")
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            val startUs = (rangeStartMs ?: 0L).coerceAtLeast(0L) * 1_000L
            val endUs = rangeEndMs?.let { it * 1_000L } ?: Long.MAX_VALUE
            if (startUs > 0L) {
                extractor.seekTo(
                    startUs,
                    MediaExtractor.SEEK_TO_CLOSEST_SYNC,
                )
            }

            val effectiveDurationUs = if (endUs != Long.MAX_VALUE && endUs > startUs) {
                endUs - startUs
            } else {
                (durationUs - startUs).coerceAtLeast(1L)
            }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(
                    inputFormat,
                    null,
                    null,
                    0,
                )
                start()
            }

            var inputSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                TARGET_SAMPLE_RATE
            }
            var inputChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var dataBytesWritten = 0L

            RandomAccessFile(
                outputFile,
                "rw",
            ).use { raf ->
                raf.setLength(0L)
                raf.write(ByteArray(WAV_HEADER_SIZE))

                while (!outputDone) {
                    currentCoroutineContext().ensureActive()

                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (inputIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inputIndex)
                            val sampleSize = if (inputBuffer != null) {
                                extractor.readSampleData(
                                    inputBuffer,
                                    0,
                                )
                            } else {
                                -1
                            }
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || sampleTimeUs > endUs) {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    sampleSize,
                                    sampleTimeUs,
                                    0,
                                )
                                extractor.advance()
                            }
                        }
                    }

                    val outputIndex = codec.dequeueOutputBuffer(
                        bufferInfo,
                        CODEC_TIMEOUT_US,
                    )
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = codec.outputFormat
                            if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                inputSampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                inputChannels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }

                        outputIndex >= 0 -> {
                            val outputBuffer = codec.getOutputBuffer(outputIndex)
                            if (outputBuffer != null &&
                                bufferInfo.size > 0 &&
                                bufferInfo.presentationTimeUs >= startUs
                            ) {
                                val mono16kBytes = downmixAndResampleTo16kPcm16(
                                    buffer = outputBuffer,
                                    offset = bufferInfo.offset,
                                    size = bufferInfo.size,
                                    inputSampleRate = inputSampleRate,
                                    inputChannels = inputChannels,
                                )
                                raf.write(mono16kBytes)
                                dataBytesWritten += mono16kBytes.size
                            }
                            codec.releaseOutputBuffer(
                                outputIndex,
                                false,
                            )

                            val progress = ((bufferInfo.presentationTimeUs - startUs).toFloat() /
                                effectiveDurationUs.toFloat()).coerceIn(
                                0f,
                                1f,
                            )
                            onProgress(progress)

                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                                bufferInfo.presentationTimeUs > endUs
                            ) {
                                outputDone = true
                            }
                        }
                    }
                }

                writeWavHeader(
                    raf = raf,
                    dataSize = dataBytesWritten,
                )
            }

            Result.success(outputFile)
        } catch (cancel: CancellationException) {
            if (outputFile.exists()) outputFile.delete()
            throw cancel
        } catch (t: Throwable) {
            if (outputFile.exists()) outputFile.delete()
            Result.failure(t)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            runCatching { pfd?.close() }
        }
    }

    private fun openExtractorWithFallback(
        extractor: MediaExtractor,
        context: Context,
        mediaUri: Uri,
        onPfd: (android.os.ParcelFileDescriptor?) -> Unit,
    ): Int {
        // Strategy 1: direct Context + Uri
        val directTrack = runCatching {
            extractor.setDataSource(context, mediaUri, null)
            findAudioTrackIndex(extractor)
        }.getOrDefault(-1)
        if (directTrack >= 0) return directTrack

        // Strategy 2: resolve filesystem path from MediaStore DATA column
        if (mediaUri.scheme == "content") {
            val path = runCatching {
                context.contentResolver.query(
                    mediaUri,
                    arrayOf(android.provider.MediaStore.MediaColumns.DATA),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            if (!path.isNullOrBlank()) {
                val pathTrack = runCatching {
                    extractor.setDataSource(path)
                    findAudioTrackIndex(extractor)
                }.getOrDefault(-1)
                if (pathTrack >= 0) return pathTrack
            }

            // Strategy 3: ParcelFileDescriptor
            val fdTrack = runCatching {
                val descriptor = context.contentResolver.openFileDescriptor(mediaUri, "r")
                    ?: return@runCatching -1
                onPfd(descriptor)
                extractor.setDataSource(descriptor.fileDescriptor)
                findAudioTrackIndex(extractor)
            }.getOrDefault(-1)
            if (fdTrack >= 0) return fdTrack
        }

        return -1
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }

    private fun downmixAndResampleTo16kPcm16(
        buffer: ByteBuffer,
        offset: Int,
        size: Int,
        inputSampleRate: Int,
        inputChannels: Int,
    ): ByteArray {
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        dup.position(offset)
        dup.limit(offset + size)
        val totalShorts = size / 2
        val safeChannels = inputChannels.coerceAtLeast(1)
        val frameCount = totalShorts / safeChannels
        if (frameCount <= 0) return ByteArray(0)

        val mono = ShortArray(frameCount)
        for (frame in 0 until frameCount) {
            var sum = 0
            for (ch in 0 until safeChannels) {
                sum += dup.short.toInt()
            }
            mono[frame] = (sum / safeChannels).coerceIn(
                Short.MIN_VALUE.toInt(),
                Short.MAX_VALUE.toInt(),
            ).toShort()
        }

        val resampled = if (inputSampleRate == TARGET_SAMPLE_RATE || inputSampleRate <= 0) {
            mono
        } else {
            val ratio = inputSampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            val outCount = (frameCount / ratio).toInt().coerceAtLeast(1)
            ShortArray(outCount) { outIndex ->
                val srcPos = outIndex * ratio
                val idx = floor(srcPos).toInt().coerceIn(
                    0,
                    frameCount - 1,
                )
                val nextIdx = (idx + 1).coerceAtMost(frameCount - 1)
                val frac = srcPos - idx
                val interpolated = mono[idx] * (1.0 - frac) + mono[nextIdx] * frac
                interpolated.toInt().coerceIn(
                    Short.MIN_VALUE.toInt(),
                    Short.MAX_VALUE.toInt(),
                ).toShort()
            }
        }

        val outBytes = ByteArray(resampled.size * 2)
        val outBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in resampled) {
            outBuf.putShort(sample)
        }
        return outBytes
    }

    private fun writeWavHeader(
        raf: RandomAccessFile,
        dataSize: Long,
    ) {
        val byteRate = TARGET_SAMPLE_RATE * TARGET_CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = TARGET_CHANNELS * (BITS_PER_SAMPLE / 8)
        val header = ByteBuffer.allocate(WAV_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataSize).coerceAtMost(UInt.MAX_VALUE.toLong()).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(TARGET_CHANNELS.toShort())
            putInt(TARGET_SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize.coerceAtMost(UInt.MAX_VALUE.toLong()).toInt())
        }
        raf.seek(0L)
        raf.write(header.array())
    }
}

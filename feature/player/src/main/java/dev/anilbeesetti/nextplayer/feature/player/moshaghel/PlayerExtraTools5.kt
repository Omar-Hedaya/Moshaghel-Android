package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// --- Feature 1: Direct Share to VeSec / LocalSend ---

object DirectShareHelper {
    private val KNOWN_TARGETS = listOf(
        "org.localsend.localsend_app",
        "com.vesec.app",
        "com.omarhedaya.vesec",
    )

    fun shareToTarget(
        context: Context,
        uri: Uri,
        mimeType: String = "video/*",
        preferredPackage: String? = null,
        chooserTitle: String = "Share",
    ) {
        val pm = context.packageManager
        val resolvedPkg = preferredPackage?.takeIf { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        } ?: KNOWN_TARGETS.firstOrNull { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(
                Intent.EXTRA_STREAM,
                uri,
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (resolvedPkg != null) {
                setPackage(resolvedPkg)
            }
        }
        val launched = runCatching {
            if (resolvedPkg != null) {
                context.startActivity(intent)
            } else {
                val chooser = Intent.createChooser(
                    intent,
                    chooserTitle,
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
        if (launched.isFailure && resolvedPkg != null) {
            intent.setPackage(null)
            val chooser = Intent.createChooser(
                intent,
                chooserTitle,
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(chooser) }
        }
    }
}

// --- Feature 2: Smart Screen Capture / Burst ---

object SmartCaptureBurstHelper {
    suspend fun captureBurst(
        context: Context,
        surfaceHost: View?,
        frameCount: Int = 3,
        intervalMs: Long = 350L,
        stampTextProvider: (() -> String?)? = null,
    ): List<Uri> {
        val captured = mutableListOf<Uri>()
        repeat(frameCount.coerceIn(1, 5)) { index ->
            val result = CleanScreenshotHelper.captureAndSave(
                context = context,
                surfaceHost = surfaceHost,
                stampText = stampTextProvider?.invoke(),
            )
            result.getOrNull()?.let { uri -> captured.add(uri) }
            if (index < frameCount - 1) delay(intervalMs)
        }
        return captured
    }
}

// --- Feature 3: Quick Clip Trim (Lossless A-B Segment Mux) ---

object QuickClipTrimHelper {
    suspend fun trimSegment(
        context: Context,
        mediaUri: Uri,
        startMs: Long,
        endMs: Long,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (endMs <= startMs) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid trim range"),
            )
        }
        val outDir = File(
            context.cacheDir,
            "clips",
        ).apply { mkdirs() }
        val outFile = File(
            outDir,
            "Moshaghel_clip_${System.currentTimeMillis()}.mp4",
        )
        muxTracks(
            context = context,
            mediaUri = mediaUri,
            outFile = outFile,
            startMs = startMs,
            endMs = endMs,
            includeVideo = true,
            includeAudio = true,
        )
    }
}

// --- Feature 4: Audio-Only Export ---

object AudioOnlyExportHelper {
    suspend fun exportAudio(
        context: Context,
        mediaUri: Uri,
        startMs: Long? = null,
        endMs: Long? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        val outDir = File(
            context.cacheDir,
            "audio_export",
        ).apply { mkdirs() }
        val outFile = File(
            outDir,
            "Moshaghel_audio_${System.currentTimeMillis()}.m4a",
        )
        muxTracks(
            context = context,
            mediaUri = mediaUri,
            outFile = outFile,
            startMs = startMs ?: 0L,
            endMs = endMs,
            includeVideo = false,
            includeAudio = true,
        )
    }
}

private fun muxTracks(
    context: Context,
    mediaUri: Uri,
    outFile: File,
    startMs: Long,
    endMs: Long?,
    includeVideo: Boolean,
    includeAudio: Boolean,
): Result<File> {
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    return runCatching {
        extractor.setDataSource(
            context,
            mediaUri,
            null,
        )
        muxer = MediaMuxer(
            outFile.absolutePath,
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        )
        val trackMap = mutableMapOf<Int, Int>()
        var maxInputSize = 256 * 1024

        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            val wanted = (includeVideo && mime.startsWith("video/")) ||
                (includeAudio && mime.startsWith("audio/"))
            if (wanted) {
                extractor.selectTrack(i)
                val outTrack = muxer!!.addTrack(format)
                trackMap[i] = outTrack
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInputSize = maxOf(
                        maxInputSize,
                        format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE),
                    )
                }
            }
        }
        if (trackMap.isEmpty()) error("No compatible tracks found")

        val startUs = startMs.coerceAtLeast(0L) * 1000L
        val endUs = endMs?.let { it * 1000L } ?: Long.MAX_VALUE
        if (startUs > 0L) {
            extractor.seekTo(
                startUs,
                MediaExtractor.SEEK_TO_PREVIOUS_SYNC,
            )
        }
        muxer!!.start()
        muxerStarted = true

        val buffer = ByteBuffer.allocate(maxInputSize)
        val info = MediaCodec.BufferInfo()
        while (true) {
            info.offset = 0
            info.size = extractor.readSampleData(
                buffer,
                0,
            )
            if (info.size < 0) break
            val sampleTime = extractor.sampleTime
            if (sampleTime > endUs) break
            if (sampleTime >= startUs) {
                val srcTrack = extractor.sampleTrackIndex
                val dstTrack = trackMap[srcTrack]
                if (dstTrack != null) {
                    info.presentationTimeUs = sampleTime - startUs
                    info.flags = extractor.sampleFlags
                    muxer!!.writeSampleData(
                        dstTrack,
                        buffer,
                        info,
                    )
                }
            }
            extractor.advance()
        }
        outFile
    }.onFailure { err ->
        if (outFile.exists()) outFile.delete()
        dev.anilbeesetti.nextplayer.core.common.GlobalErrorBus.report(
            sourceScreen = "AudioExtractor",
            errorMessage = err.message ?: err.javaClass.simpleName,
            extraContext = "output=${outFile.name}",
        )
    }.also {
        if (muxerStarted) runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        runCatching { extractor.release() }
    }
}

// --- Feature 5: Dual Subtitle Preview ---

data class DualSubtitleState(
    val enabled: Boolean = false,
    val primaryDelayMs: Long = 0L,
    val secondaryDelayMs: Long = 0L,
)

@Composable
fun DualSubtitleDialog(
    state: DualSubtitleState,
    onSave: (DualSubtitleState) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember(state) { mutableStateOf(state.enabled) }
    var primaryDelay by remember(state) { mutableFloatStateOf(state.primaryDelayMs.toFloat()) }
    var secondaryDelay by remember(state) { mutableFloatStateOf(state.secondaryDelayMs.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.dual_subtitle_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.dual_subtitle_enable),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }
                Text(
                    text = stringResource(
                        R.string.dual_subtitle_primary_delay,
                        primaryDelay.toLong(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = primaryDelay,
                    onValueChange = { primaryDelay = it },
                    valueRange = -2000f..2000f,
                )
                Text(
                    text = stringResource(
                        R.string.dual_subtitle_secondary_delay,
                        secondaryDelay.toLong(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = secondaryDelay,
                    onValueChange = { secondaryDelay = it },
                    valueRange = -2000f..2000f,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        DualSubtitleState(
                            enabled = enabled,
                            primaryDelayMs = primaryDelay.toLong(),
                            secondaryDelayMs = secondaryDelay.toLong(),
                        ),
                    )
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

// --- Feature 6: Study Sheet Export (Markdown) ---

object StudySheetExportHelper {
    fun formatAsMarkdown(
        title: String,
        bookmarks: List<VideoBookmark>,
        abLoopPoints: AbLoopPoints,
    ): String = buildString {
        appendLine("# ${title.ifBlank { "Moshaghel Study Sheet" }}")
        appendLine()
        if (bookmarks.isNotEmpty()) {
            appendLine("## Bookmarks & Chapters")
            bookmarks.sortedBy { it.positionMs }.forEach { bookmark ->
                appendLine("- **${formatTimestamp(bookmark.positionMs)}** — ${bookmark.label}")
            }
            appendLine()
        }
        if (abLoopPoints.isActive &&
            abLoopPoints.pointAMs != null &&
            abLoopPoints.pointBMs != null
        ) {
            appendLine("## Selected A-B Range")
            appendLine(
                "- `${formatTimestamp(abLoopPoints.pointAMs)}` → " +
                    "`${formatTimestamp(abLoopPoints.pointBMs)}`",
            )
        }
    }.trim()

    fun shareMarkdown(
        context: Context,
        title: String,
        bookmarks: List<VideoBookmark>,
        abLoopPoints: AbLoopPoints,
    ) {
        val md = formatAsMarkdown(
            title = title,
            bookmarks = bookmarks,
            abLoopPoints = abLoopPoints,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(
                Intent.EXTRA_TEXT,
                md,
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(
            intent,
            title.ifBlank { "Study Sheet" },
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}

// --- Feature 7: Decoder & Playback Diagnostics Overlay ---

@Composable
fun PlaybackDiagnosticsOverlay(
    player: Player,
    decoderLabel: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val exo = player as? ExoPlayer
    val videoFormat = exo?.videoFormat
    val audioFormat = exo?.audioFormat
    val droppedFrames = exo?.videoDecoderCounters?.droppedBufferCount ?: 0
    val bufferState = when (player.playbackState) {
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "IDLE"
    }
    Surface(
        modifier = modifier.padding(12.dp),
        shape = RoundedCornerShape(10.dp),
        color = Color(0xE6000000),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "DEC: $decoderLabel | $bufferState",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "V: ${videoFormat?.sampleMimeType ?: "-"} " +
                    "${videoFormat?.width ?: 0}x${videoFormat?.height ?: 0}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
            Text(
                text = "A: ${audioFormat?.sampleMimeType ?: "-"} | Drop: $droppedFrames",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        }
    }
}

// --- Feature 8: Session / History Lock ---

object SessionHistoryLockStore {
    private const val PREFS_NAME = "moshaghel_session_lock"
    private const val KEY_LOCKED = "history_locked"

    fun isHistoryLocked(context: Context): Boolean = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getBoolean(
            KEY_LOCKED,
            false,
        )

    fun setHistoryLocked(
        context: Context,
        locked: Boolean,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_LOCKED,
                locked,
            )
            .apply()
    }
}

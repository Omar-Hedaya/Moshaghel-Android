package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun OfflineAutoSubtitleDialog(
    player: Player,
    mediaTools: PlayerToolsController,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaUri = mediaTools.currentMediaUri
    val rawTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
        ?.takeIf { it.isNotBlank() }
        ?: mediaUri?.lastPathSegment?.substringBeforeLast('.')
        ?: "video"
    val abPoints = mediaTools.abLoopPoints
    val hasAbRange = abPoints.isActive

    var useAbRange by remember(hasAbRange) { mutableStateOf(hasAbRange) }
    var modelReady by remember { mutableStateOf(TinyAsrModelManager.isReady(context)) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var isWorking by remember { mutableStateOf(false) }
    var stageText by remember { mutableStateOf<String?>(null) }
    var stageProgress by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val showFirstUseNotice = remember { !TinyAsrModelManager.hasShownNotice(context) }
    val existingCachedFile = remember(rawTitle) {
        ArabicSubtitleFallback.findCachedArabicTranslation(
            context = context,
            videoBaseName = rawTitle,
        )
    }

    val rangeStartMs = if (useAbRange && hasAbRange) abPoints.pointAMs else null
    val rangeEndMs = if (useAbRange && hasAbRange) abPoints.pointBMs else null

    val subtitleLabel = stringResource(R.string.auto_subtitle_track_label)
    val extractingLabel = stringResource(R.string.auto_subtitle_extracting)
    val transcribingLabel = stringResource(R.string.auto_subtitle_transcribing)
    val attachedToast = stringResource(R.string.auto_subtitle_attached)
    val modelReadyToast = stringResource(R.string.auto_subtitle_model_ready)
    val modelFailedText = stringResource(R.string.auto_subtitle_model_failed)
    val noMediaText = stringResource(R.string.auto_subtitle_no_media)

    fun launchGeneration(forceRegenerate: Boolean) {
        if (mediaUri == null) {
            errorMessage = noMediaText
            return
        }
        errorMessage = null

        if (!forceRegenerate && existingCachedFile != null) {
            AutoSubtitleCache.attachSrtToPlayer(
                player = player,
                srtFile = existingCachedFile,
                label = subtitleLabel,
            )
            Toast.makeText(context, attachedToast, Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }

        if (!TinyAsrModelManager.isReady(context)) {
            modelReady = false
            errorMessage = modelFailedText
            return
        }

        TinyAsrModelManager.markNoticeShown(context)
        isWorking = true
        stageProgress = 0f
        stageText = extractingLabel

        activeJob = scope.launch {
            var wavFile: java.io.File? = null
            try {
                val extractResult = Pcm16kAudioExtractor.extractToWav(
                    context = context,
                    mediaUri = mediaUri,
                    rangeStartMs = rangeStartMs,
                    rangeEndMs = rangeEndMs,
                    onProgress = { progress ->
                        stageProgress = progress * 0.35f
                    },
                )
                wavFile = extractResult.getOrThrow()

                stageText = transcribingLabel
                val srtFile = TinyAsrWebViewRunner.transcribeWavToArabicSrt(
                    context = context,
                    wavFile = wavFile,
                    videoBaseName = rawTitle,
                    normalizeRtl = mediaTools.normalizeArabicSubtitles,
                    onProgress = { progress ->
                        stageProgress = 0.35f + progress * 0.65f
                    },
                ).getOrThrow()

                AutoSubtitleCache.attachSrtToPlayer(
                    player = player,
                    srtFile = srtFile,
                    label = subtitleLabel,
                )
                Toast.makeText(context, attachedToast, Toast.LENGTH_SHORT).show()
                onDismiss()
            } catch (_: CancellationException) {
                stageText = null
            } catch (t: Throwable) {
                errorMessage = t.message ?: modelFailedText
            } finally {
                wavFile?.let { runCatching { it.delete() } }
                isWorking = false
                stageText = null
                activeJob = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isWorking && !isDownloading) {
                onDismiss()
            }
        },
        title = {
            Text(text = stringResource(R.string.auto_subtitles_offline))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (showFirstUseNotice) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = stringResource(R.string.tinyasr_first_use_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (hasAbRange && abPoints.pointAMs != null && abPoints.pointBMs != null) {
                    Text(
                        text = stringResource(R.string.auto_subtitle_range),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = useAbRange,
                            onClick = { useAbRange = true },
                            enabled = !isWorking,
                        )
                        Text(
                            text = stringResource(
                                R.string.auto_subtitle_range_ab,
                                formatTimestamp(abPoints.pointAMs),
                                formatTimestamp(abPoints.pointBMs),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = !useAbRange,
                            onClick = { useAbRange = false },
                            enabled = !isWorking,
                        )
                        Text(
                            text = stringResource(R.string.auto_subtitle_range_full),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Text(
                    text = stringResource(
                        R.string.tinyasr_model_info,
                        TinyAsrModelManager.APPROX_DOWNLOAD_MB,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when {
                    isDownloading -> {
                        Text(
                            text = stringResource(
                                R.string.auto_subtitle_downloading,
                                (downloadProgress * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    modelReady -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.auto_subtitle_model_ready),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(
                                enabled = !isWorking,
                                onClick = {
                                    TinyAsrModelManager.clearModels(context)
                                    modelReady = false
                                },
                            ) {
                                Text(text = stringResource(R.string.delete))
                            }
                        }
                    }

                    else -> {
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isWorking,
                            onClick = {
                                errorMessage = null
                                isDownloading = true
                                downloadProgress = 0f
                                activeJob = scope.launch {
                                    try {
                                        TinyAsrModelManager.downloadArabicPack(
                                            context = context,
                                            onProgress = { downloadProgress = it },
                                        ).onSuccess {
                                            modelReady = true
                                            Toast.makeText(
                                                context,
                                                modelReadyToast,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }.onFailure { err ->
                                            errorMessage = err.message ?: modelFailedText
                                        }
                                    } catch (_: CancellationException) {
                                        // User cancelled cleanly
                                    } finally {
                                        isDownloading = false
                                        activeJob = null
                                    }
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.auto_subtitle_download_model,
                                    "${TinyAsrModelManager.APPROX_DOWNLOAD_MB} MB",
                                ),
                            )
                        }
                    }
                }

                if (isWorking && stageText != null) {
                    Text(
                        text = stageText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LinearProgressIndicator(
                        progress = { stageProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (existingCachedFile != null && !isWorking && !isDownloading) {
                    TextButton(
                        onClick = { launchGeneration(forceRegenerate = true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.auto_subtitle_regenerate))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isWorking && !isDownloading && (existingCachedFile != null || modelReady),
                onClick = { launchGeneration(forceRegenerate = false) },
            ) {
                Text(
                    text = if (existingCachedFile != null) {
                        stringResource(R.string.auto_subtitle_use_cached)
                    } else {
                        stringResource(R.string.auto_subtitle_generate)
                    },
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    activeJob?.cancel()
                    activeJob = null
                    if (isDownloading || isWorking) {
                        isDownloading = false
                        isWorking = false
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text(
                    text = if (isWorking || isDownloading) {
                        stringResource(R.string.cancel)
                    } else {
                        stringResource(R.string.close)
                    },
                )
            }
        },
    )
}

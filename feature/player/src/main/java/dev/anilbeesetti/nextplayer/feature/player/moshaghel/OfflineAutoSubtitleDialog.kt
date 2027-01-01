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
    val mediaKey = mediaUri?.toString()
    val abPoints = mediaTools.abLoopPoints
    val hasAbRange = abPoints.isActive

    var selectedProfile by remember { mutableStateOf(AsrModelProfile.TINY_FAST) }
    var useAbRange by remember(hasAbRange) { mutableStateOf(hasAbRange) }
    var downloadState by remember(selectedProfile) {
        val ready = OfflineAsrModelManager.isModelReady(
            context = context,
            profile = selectedProfile,
        )
        mutableStateOf(
            if (ready) ModelDownloadState.Ready else ModelDownloadState.Idle,
        )
    }
    var isWorking by remember { mutableStateOf(false) }
    var stageText by remember { mutableStateOf<String?>(null) }
    var stageProgress by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val rangeStartMs = if (useAbRange && hasAbRange) abPoints.pointAMs else null
    val rangeEndMs = if (useAbRange && hasAbRange) abPoints.pointBMs else null
    val hasCached = if (mediaKey != null) {
        AutoSubtitleCache.hasCachedSubtitle(
            context = context,
            mediaKey = mediaKey,
            rangeStartMs = rangeStartMs,
            rangeEndMs = rangeEndMs,
        )
    } else {
        false
    }
    val engineAvailable = remember { OnDeviceWhisperBridge.isAvailable }
    val subtitleLabel = stringResource(R.string.auto_subtitle_track_label)
    val extractingLabel = stringResource(R.string.auto_subtitle_extracting)
    val transcribingLabel = stringResource(R.string.auto_subtitle_transcribing)
    val engineMissingText = stringResource(R.string.auto_subtitle_engine_missing)
    val attachedToast = stringResource(R.string.auto_subtitle_attached)
    val modelReadyToast = stringResource(R.string.auto_subtitle_model_ready)
    val modelFailedText = stringResource(R.string.auto_subtitle_model_failed)
    val noMediaText = stringResource(R.string.auto_subtitle_no_media)

    fun launchGeneration(forceRegenerate: Boolean) {
        if (mediaUri == null || mediaKey == null) {
            errorMessage = noMediaText
            return
        }
        errorMessage = null

        if (!forceRegenerate && hasCached) {
            val cachedFile = AutoSubtitleCache.cacheFile(
                context = context,
                mediaKey = mediaKey,
                rangeStartMs = rangeStartMs,
                rangeEndMs = rangeEndMs,
            )
            AutoSubtitleCache.attachSrtToPlayer(
                player = player,
                srtFile = cachedFile,
                label = subtitleLabel,
            )
            Toast.makeText(
                context,
                attachedToast,
                Toast.LENGTH_SHORT,
            ).show()
            onDismiss()
            return
        }

        if (!engineAvailable) {
            errorMessage = engineMissingText
            return
        }

        if (!OfflineAsrModelManager.isModelReady(
                context = context,
                profile = selectedProfile,
            )
        ) {
            errorMessage = modelFailedText
            return
        }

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
                        stageProgress = progress * 0.4f
                    },
                )
                wavFile = extractResult.getOrThrow()

                stageText = transcribingLabel
                val modelFile = OfflineAsrModelManager.modelFile(
                    context = context,
                    profile = selectedProfile,
                )
                val asrResult = OnDeviceWhisperBridge.transcribe(
                    wavFile = wavFile,
                    modelFile = modelFile,
                    language = null,
                    onProgress = { progress ->
                        stageProgress = 0.4f + progress * 0.6f
                    },
                )
                val cues = asrResult.getOrThrow()
                val srtFile = AutoSubtitleCache.saveCues(
                    context = context,
                    mediaKey = mediaKey,
                    rangeStartMs = rangeStartMs,
                    rangeEndMs = rangeEndMs,
                    cues = cues,
                    normalizeRtl = mediaTools.normalizeArabicSubtitles,
                    offsetMs = rangeStartMs ?: 0L,
                )
                AutoSubtitleCache.attachSrtToPlayer(
                    player = player,
                    srtFile = srtFile,
                    label = subtitleLabel,
                )
                Toast.makeText(
                    context,
                    attachedToast,
                    Toast.LENGTH_SHORT,
                ).show()
                onDismiss()
            } catch (_: CancellationException) {
                stageText = null
            } catch (t: Throwable) {
                errorMessage = if (t is AsrUnavailableException &&
                    t.reason == AsrUnavailableReason.NATIVE_ENGINE_MISSING
                ) {
                    engineMissingText
                } else {
                    t.message ?: modelFailedText
                }
            } finally {
                wavFile?.delete()
                isWorking = false
                stageText = null
                activeJob = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isWorking && downloadState !is ModelDownloadState.Downloading) {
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
                if (!engineAvailable) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = engineMissingText,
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
                    text = stringResource(R.string.auto_subtitle_model_profile),
                    style = MaterialTheme.typography.labelLarge,
                )
                AsrModelProfile.entries.forEach { profile ->
                    val labelRes = if (profile == AsrModelProfile.TINY_FAST) {
                        R.string.auto_subtitle_model_fast
                    } else {
                        R.string.auto_subtitle_model_accurate
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedProfile == profile,
                            onClick = {
                                if (!isWorking &&
                                    downloadState !is ModelDownloadState.Downloading
                                ) {
                                    selectedProfile = profile
                                    errorMessage = null
                                }
                            },
                            enabled = !isWorking,
                        )
                        Text(
                            text = stringResource(
                                labelRes,
                                profile.sizeLabel,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                when (val state = downloadState) {
                    is ModelDownloadState.Downloading -> {
                        Text(
                            text = stringResource(
                                R.string.auto_subtitle_downloading,
                                (state.progress * 100).toInt(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            onClick = {
                                activeJob?.cancel()
                                activeJob = null
                                downloadState = ModelDownloadState.Idle
                            },
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }

                    ModelDownloadState.Verifying -> {
                        Text(
                            text = stringResource(R.string.auto_subtitle_verifying),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    ModelDownloadState.Ready -> {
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
                                    OfflineAsrModelManager.deleteModel(
                                        context = context,
                                        profile = selectedProfile,
                                    )
                                    downloadState = ModelDownloadState.Idle
                                },
                            ) {
                                Text(text = stringResource(R.string.delete))
                            }
                        }
                    }

                    is ModelDownloadState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                errorMessage = null
                                activeJob = scope.launch {
                                    OfflineAsrModelManager.downloadAndVerify(
                                        context = context,
                                        profile = selectedProfile,
                                        onState = { downloadState = it },
                                    ).onSuccess {
                                        Toast.makeText(
                                            context,
                                            modelReadyToast,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        ) {
                            Text(text = stringResource(R.string.retry))
                        }
                    }

                    ModelDownloadState.Idle -> {
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isWorking,
                            onClick = {
                                errorMessage = null
                                activeJob = scope.launch {
                                    OfflineAsrModelManager.downloadAndVerify(
                                        context = context,
                                        profile = selectedProfile,
                                        onState = { downloadState = it },
                                    ).onSuccess {
                                        Toast.makeText(
                                            context,
                                            modelReadyToast,
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.auto_subtitle_download_model,
                                    selectedProfile.sizeLabel,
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

                if (hasCached && !isWorking) {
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
                enabled = !isWorking && downloadState !is ModelDownloadState.Downloading &&
                    (hasCached || (engineAvailable && downloadState is ModelDownloadState.Ready)),
                onClick = { launchGeneration(forceRegenerate = false) },
            ) {
                Text(
                    text = if (hasCached) {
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
                    onDismiss()
                },
            ) {
                Text(
                    text = if (isWorking) {
                        stringResource(R.string.cancel)
                    } else {
                        stringResource(R.string.close)
                    },
                )
            }
        },
    )
}

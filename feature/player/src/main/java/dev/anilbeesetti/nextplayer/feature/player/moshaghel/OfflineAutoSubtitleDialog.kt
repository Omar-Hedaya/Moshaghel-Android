package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SourceAudioChoice(val labelRes: Int, val pack: TinyAsrLanguagePack, val langCode: String) {
    AUTO(R.string.auto_sub_source_auto, TinyAsrLanguagePack.ARABIC, "auto"),
    ARABIC(R.string.tinyasr_lang_arabic, TinyAsrLanguagePack.ARABIC, "ar"),
    ENGLISH(R.string.tinyasr_lang_english, TinyAsrLanguagePack.ENGLISH, "en"),
    OTHER_FR_DE(R.string.tinyasr_lang_other, TinyAsrLanguagePack.OTHER_FR_DE, "fr"),
    OTHER_AI(R.string.auto_sub_source_other_ai, TinyAsrLanguagePack.ENGLISH, "other"),
}

private enum class TargetSubLanguage(val code: String, val englishName: String, val labelRes: Int) {
    ARABIC("ar", "Arabic", R.string.auto_sub_target_ar),
    ENGLISH("en", "English", R.string.auto_sub_target_en),
    FRENCH("fr", "French", R.string.auto_sub_target_fr),
    GERMAN("de", "German", R.string.auto_sub_target_de),
    SPANISH("es", "Spanish", R.string.auto_sub_target_es),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineAutoSubtitleDialog(
    player: Player,
    mediaTools: PlayerToolsController,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val mediaUri = mediaTools.currentMediaUri
    val rawTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
        ?.takeIf { it.isNotBlank() }
        ?: mediaUri?.lastPathSegment?.substringBeforeLast('.')
        ?: "video"
    val abPoints = mediaTools.abLoopPoints
    val hasAbRange = abPoints.isActive

    var sourceChoice by remember { mutableStateOf(SourceAudioChoice.AUTO) }
    val selectedPack = sourceChoice.pack
    var targetLanguage by remember { mutableStateOf(TargetSubLanguage.ARABIC) }
    var useAbRange by remember(hasAbRange) { mutableStateOf(hasAbRange) }
    var modelReady by remember(selectedPack) {
        mutableStateOf(TinyAsrModelManager.isReady(context, selectedPack))
    }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var isWorking by remember { mutableStateOf(false) }
    var stageText by remember { mutableStateOf<String?>(null) }
    var stageProgress by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var diagnosticReport by remember { mutableStateOf<String?>(null) }
    var aiSummary by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val showFirstUseNotice = remember { !TinyAsrModelManager.hasShownNotice(context) }
    val hasGeminiKey = remember { PlaybackAdvancedSettingsStore.getGeminiApiKey(context).isNotBlank() }
    val showGeminiNotice = remember { !PlaybackAdvancedSettingsStore.hasShownGeminiSrtNotice(context) }

    val existingCachedFile = remember(rawTitle, selectedPack) {
        runCatching {
            val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
            val file = File(subsDir, TinyAsrTranscriptProcessor.subtitleFileNameFor(rawTitle, selectedPack))
            if (file.exists() && file.length() > 0L) file else null
        }.getOrNull()
    }
    var activeSrtFile by remember(existingCachedFile) { mutableStateOf(existingCachedFile) }
    val cachedAiFile = remember(rawTitle) {
        GeminiSrtPostProcessor.findCachedAiSubtitle(context, rawTitle)
    }

    val rangeStartMs = if (useAbRange && hasAbRange) abPoints.pointAMs else null
    val rangeEndMs = if (useAbRange && hasAbRange) abPoints.pointBMs else null

    val subtitleLabel = stringResource(R.string.auto_subtitle_track_label)
    val extractingLabel = stringResource(R.string.auto_subtitle_extracting)
    val transcribingLabel = stringResource(R.string.auto_subtitle_transcribing)
    val aiProcessingLabel = stringResource(R.string.gemini_srt_processing)
    val attachedToast = stringResource(R.string.auto_subtitle_attached)
    val modelReadyToast = stringResource(R.string.auto_subtitle_model_ready)
    val modelFailedText = stringResource(R.string.auto_subtitle_model_failed)
    val noMediaText = stringResource(R.string.auto_subtitle_no_media)
    val missingKeyToast = stringResource(R.string.gemini_api_key_missing_prompt)
    val diagCopiedToast = stringResource(R.string.auto_sub_diag_copied)
    val translatingTargetFormat = stringResource(
        R.string.auto_sub_translating_target,
        stringResource(targetLanguage.labelRes),
    )

    suspend fun attachAndVerify(srtFile: File, expectedLang: String): Boolean {
        val attached = AutoSubtitleCache.attachSrtToPlayer(
            player = player,
            srtFile = srtFile,
            label = subtitleLabel,
            language = expectedLang,
        )
        if (!attached) {
            val diag = AutoSubtitleCache.inspectAndDiagnose(
                player = player,
                srtFile = srtFile,
                expectedLanguage = expectedLang,
                errorMessage = "attachSrtToPlayer returned false",
            )
            diagnosticReport = diag.summary
            errorMessage = modelFailedText
            return false
        }
        mediaTools.trackMismatchHintDismissed = true
        delay(650L)
        val diag = AutoSubtitleCache.inspectAndDiagnose(
            player = player,
            srtFile = srtFile,
            expectedLanguage = expectedLang,
        )
        if (diag.hasIssue) {
            diagnosticReport = diag.summary
            return false
        }
        diagnosticReport = null
        Toast.makeText(context, attachedToast, Toast.LENGTH_SHORT).show()
        return true
    }

    fun launchGeneration(forceRegenerate: Boolean) {
        if (mediaUri == null) {
            errorMessage = noMediaText
            return
        }
        errorMessage = null
        diagnosticReport = null

        if (!forceRegenerate && existingCachedFile != null) {
            isWorking = true
            activeJob = scope.launch {
                try {
                    val ok = attachAndVerify(existingCachedFile, selectedPack.langCode)
                    if (ok) {
                        activeSrtFile = existingCachedFile
                        onDismiss()
                    }
                } finally {
                    isWorking = false
                    activeJob = null
                }
            }
            return
        }

        if (!TinyAsrModelManager.isReady(context, selectedPack)) {
            modelReady = false
            errorMessage = modelFailedText
            return
        }

        TinyAsrModelManager.markNoticeShown(context)
        isWorking = true
        stageProgress = 0f
        stageText = extractingLabel

        activeJob = scope.launch {
            var wavFile: File? = null
            var finalSrt: File? = null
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
                var srtFile = TinyAsrWebViewRunner.transcribeWavToSrt(
                    context = context,
                    wavFile = wavFile,
                    videoBaseName = rawTitle,
                    languagePack = selectedPack,
                    normalizeRtl = mediaTools.normalizeArabicSubtitles,
                    onProgress = { progress ->
                        stageProgress = 0.35f + progress * 0.55f
                    },
                ).getOrThrow()

                val needsTranslation = (sourceChoice != SourceAudioChoice.AUTO &&
                    sourceChoice.langCode != targetLanguage.code) ||
                    (sourceChoice == SourceAudioChoice.OTHER_AI)
                if (needsTranslation && hasGeminiKey) {
                    stageText = translatingTargetFormat
                    srtFile = GeminiSrtPostProcessor.translateSrtToLanguage(
                        context = context,
                        sourceSrtFile = srtFile,
                        videoBaseName = rawTitle,
                        targetLangCode = targetLanguage.code,
                        targetLangName = targetLanguage.englishName,
                        normalizeRtl = targetLanguage == TargetSubLanguage.ARABIC,
                        onProgress = { progress ->
                            stageProgress = 0.90f + progress * 0.10f
                        },
                    ).getOrDefault(srtFile)
                }

                finalSrt = srtFile
                activeSrtFile = srtFile
                val expectedLang = if (needsTranslation && hasGeminiKey) {
                    targetLanguage.code
                } else {
                    selectedPack.langCode
                }
                val ok = attachAndVerify(srtFile, expectedLang)
                if (ok && !hasGeminiKey) {
                    onDismiss()
                }
            } catch (_: CancellationException) {
                stageText = null
            } catch (t: Throwable) {
                val msg = t.message ?: modelFailedText
                errorMessage = msg
                diagnosticReport = AutoSubtitleCache.inspectAndDiagnose(
                    player = player,
                    srtFile = finalSrt,
                    expectedLanguage = targetLanguage.code,
                    errorMessage = msg,
                ).summary
            } finally {
                wavFile?.let { runCatching { it.delete() } }
                isWorking = false
                stageText = null
                activeJob = null
            }
        }
    }

    fun launchAiTask(task: GeminiSrtTask) {
        val source = activeSrtFile ?: cachedAiFile
        if (source == null) return
        if (!hasGeminiKey) {
            Toast.makeText(context, missingKeyToast, Toast.LENGTH_SHORT).show()
            return
        }
        errorMessage = null

        if (cachedAiFile != null && task == GeminiSrtTask.POLISH_ARABIC && cachedAiFile == source) {
            if (AutoSubtitleCache.attachSrtToPlayer(player, cachedAiFile, subtitleLabel, "ar")) {
                mediaTools.trackMismatchHintDismissed = true
            }
            Toast.makeText(context, attachedToast, Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }

        PlaybackAdvancedSettingsStore.markGeminiSrtNoticeShown(context)
        isWorking = true
        stageProgress = 0f
        stageText = aiProcessingLabel

        activeJob = scope.launch {
            try {
                val aiFile = GeminiSrtPostProcessor.processSrtFile(
                    context = context,
                    sourceSrtFile = source,
                    videoBaseName = rawTitle,
                    task = task,
                    normalizeRtl = mediaTools.normalizeArabicSubtitles,
                    onProgress = { stageProgress = it },
                ).getOrThrow()
                if (AutoSubtitleCache.attachSrtToPlayer(player, aiFile, subtitleLabel, "ar")) {
                    mediaTools.trackMismatchHintDismissed = true
                }
                Toast.makeText(context, attachedToast, Toast.LENGTH_SHORT).show()
                onDismiss()
            } catch (_: CancellationException) {
                stageText = null
            } catch (t: Throwable) {
                errorMessage = t.message ?: modelFailedText
            } finally {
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

                Text(
                    text = stringResource(R.string.auto_sub_source_lang_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SourceAudioChoice.entries.forEach { choice ->
                        FilterChip(
                            selected = sourceChoice == choice,
                            enabled = !isWorking && !isDownloading,
                            onClick = {
                                sourceChoice = choice
                                errorMessage = null
                                diagnosticReport = null
                            },
                            label = { Text(text = stringResource(choice.labelRes)) },
                        )
                    }
                }
                if (sourceChoice == SourceAudioChoice.OTHER_AI && !hasGeminiKey) {
                    Text(
                        text = stringResource(R.string.gemini_api_key_missing_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Text(
                    text = stringResource(R.string.auto_sub_target_lang_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TargetSubLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = targetLanguage == lang,
                            enabled = !isWorking && !isDownloading,
                            onClick = {
                                targetLanguage = lang
                                errorMessage = null
                            },
                            label = { Text(text = stringResource(lang.labelRes)) },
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

                val selectedLangLabel = stringResource(
                    when (selectedPack) {
                        TinyAsrLanguagePack.ARABIC -> R.string.tinyasr_lang_arabic
                        TinyAsrLanguagePack.ENGLISH -> R.string.tinyasr_lang_english
                        TinyAsrLanguagePack.OTHER_FR_DE -> R.string.tinyasr_lang_other
                    },
                )
                Text(
                    text = stringResource(
                        R.string.tinyasr_model_info,
                        selectedPack.approxSizeMb,
                        selectedLangLabel,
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
                                    TinyAsrModelManager.clearPack(context, selectedPack)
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
                                        TinyAsrModelManager.downloadPack(
                                            context = context,
                                            pack = selectedPack,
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
                                    "${selectedPack.approxSizeMb} MB",
                                ),
                            )
                        }
                    }
                }

                if (activeSrtFile != null || cachedAiFile != null) {
                    HorizontalDivider()
                    if (showGeminiNotice) {
                        Text(
                            text = stringResource(R.string.gemini_srt_privacy_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!hasGeminiKey) {
                        Text(
                            text = stringResource(R.string.gemini_api_key_missing_prompt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                enabled = !isWorking && !isDownloading,
                                onClick = { launchAiTask(GeminiSrtTask.POLISH_ARABIC) },
                            ) {
                                Text(text = stringResource(R.string.gemini_srt_polish_button))
                            }
                            FilledTonalButton(
                                enabled = !isWorking && !isDownloading,
                                onClick = { launchAiTask(GeminiSrtTask.TRANSLATE_TO_ARABIC) },
                            ) {
                                Text(text = stringResource(R.string.gemini_srt_translate_button))
                            }
                            FilledTonalButton(
                                enabled = !isWorking && !isDownloading,
                                onClick = {
                                    val source = activeSrtFile ?: cachedAiFile ?: return@FilledTonalButton
                                    errorMessage = null
                                    aiSummary = null
                                    isWorking = true
                                    stageText = aiProcessingLabel
                                    stageProgress = 0.5f
                                    activeJob = scope.launch {
                                        try {
                                            GeminiSrtPostProcessor.summarizeSrtFile(
                                                context = context,
                                                sourceSrtFile = source,
                                            ).onSuccess { summary ->
                                                aiSummary = summary
                                            }.onFailure { err ->
                                                errorMessage = err.message ?: modelFailedText
                                            }
                                        } finally {
                                            isWorking = false
                                            stageText = null
                                            activeJob = null
                                        }
                                    }
                                },
                            ) {
                                Text(text = stringResource(R.string.gemini_srt_summary_button))
                            }
                        }
                        aiSummary?.let { summaryText ->
                            Surface(
                                color = Color(0xFF121212),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.gemini_srt_summary_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    SelectionContainer {
                                        Text(
                                            text = summaryText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(summaryText))
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.gemini_srt_summary_copied),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                    ) {
                                        Text(text = stringResource(R.string.gemini_srt_summary_copy))
                                    }
                                }
                            }
                        }
                    }
                    val shareTarget = activeSrtFile ?: cachedAiFile
                    if (shareTarget != null && shareTarget.exists()) {
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isWorking && !isDownloading,
                            onClick = {
                                runCatching {
                                    val shareDir = File(context.cacheDir, "shared_subs").apply { mkdirs() }
                                    val shareCopy = File(shareDir, shareTarget.name)
                                    shareTarget.copyTo(shareCopy, overwrite = true)
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        shareCopy,
                                    )
                                    val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "application/x-subrip"
                                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        android.content.Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.auto_sub_share_srt),
                                        ),
                                    )
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: modelFailedText,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        ) {
                            Text(text = stringResource(R.string.auto_sub_share_srt))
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

                diagnosticReport?.let { report ->
                    Surface(
                        color = Color(0xFF121212),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.auto_sub_diag_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                            )
                            SelectionContainer {
                                Text(
                                    text = report,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFDADCE0),
                                )
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !isWorking && !isDownloading,
                                    onClick = { launchGeneration(forceRegenerate = true) },
                                ) {
                                    Text(text = stringResource(R.string.auto_sub_diag_retry))
                                }
                                OutlinedButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(report))
                                        Toast.makeText(context, diagCopiedToast, Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Text(text = stringResource(R.string.auto_sub_diag_copy))
                                }
                                OutlinedButton(
                                    onClick = {
                                        dev.anilbeesetti.nextplayer.core.common.GlobalErrorBus.report(
                                            sourceScreen = "OfflineAutoSubtitle / tinyasr",
                                            errorMessage = report,
                                            extraContext = "video=$rawTitle, source=${sourceChoice.langCode}, target=${targetLanguage.code}",
                                            requestOpenAssistant = true,
                                        )
                                        val launchIntent = context.packageManager
                                            .getLaunchIntentForPackage(context.packageName)
                                            ?.addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                                        if (launchIntent != null) {
                                            runCatching { context.startActivity(launchIntent) }
                                        }
                                        onDismiss()
                                    },
                                ) {
                                    Text(text = stringResource(R.string.social_ai_diagnose))
                                }
                            }
                        }
                    }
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

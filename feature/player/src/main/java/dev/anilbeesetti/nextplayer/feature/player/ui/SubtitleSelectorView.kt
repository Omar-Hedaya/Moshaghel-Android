package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import dev.anilbeesetti.nextplayer.feature.player.extensions.getName
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.LocalPlayerTools
import dev.anilbeesetti.nextplayer.feature.player.state.SubtitleOptionsEvent
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSubtitleOptionsState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberTracksState
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Composable
fun BoxScope.SubtitleSelectorView(
    modifier: Modifier = Modifier,
    show: Boolean,
    player: Player,
    onSelectSubtitleClick: () -> Unit,
    onEvent: (SubtitleOptionsEvent) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val subtitleTracksState = rememberTracksState(
        player = player,
        C.TRACK_TYPE_TEXT,
    )
    val subtitleOptionsState = rememberSubtitleOptionsState(
        player = player,
        onEvent = onEvent,
    )

    OverlayView(
        modifier = modifier,
        show = show,
        title = stringResource(R.string.select_subtitle_track),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(state = rememberScrollState())
                .padding(bottom = 24.dp)
                .padding(horizontal = 24.dp)
                .selectableGroup(),
        ) {
            subtitleTracksState.tracks.forEachIndexed { index, track ->
                RadioButtonRow(
                    selected = track.isSelected,
                    text = track.mediaTrackGroup.getName(
                        C.TRACK_TYPE_TEXT,
                        index = index,
                    ),
                    onClick = {
                        subtitleTracksState.switchTrack(index = index)
                        onDismiss()
                    },
                )
            }
            RadioButtonRow(
                selected = subtitleTracksState.tracks.none { it.isSelected },
                text = stringResource(R.string.disable),
                onClick = {
                    subtitleTracksState.switchTrack(index = -1)
                    onDismiss()
                },
            )
            Spacer(modifier = Modifier.size(16.dp))
            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    onSelectSubtitleClick()
                    onDismiss()
                },
            ) { Text(text = stringResource(R.string.open_subtitle)) }
            LocalPlayerTools.current?.let { tools ->
                Spacer(modifier = Modifier.size(8.dp))
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        tools.activeDialog = dev.anilbeesetti.nextplayer.feature.player
                            .moshaghel.ActiveToolDialog.AUTO_SUBTITLES
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.auto_subtitles_offline))
                }
                val context = androidx.compose.ui.platform.LocalContext.current
                val matchedSubtitles = remember(
                    tools.currentMediaUri,
                    show,
                ) {
                    if (show) {
                        dev.anilbeesetti.nextplayer.feature.player.moshaghel.SmartSubtitleMatcher
                            .findMatches(
                                context = context,
                                videoUri = tools.currentMediaUri,
                            )
                    } else {
                        emptyList()
                    }
                }
                if (matchedSubtitles.isNotEmpty()) {
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.smart_subtitle_match),
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    )
                    matchedSubtitles.take(3).forEach { match ->
                        Spacer(modifier = Modifier.size(6.dp))
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val currentItem = player.currentMediaItem
                                if (currentItem != null) {
                                    val subConfig = androidx.media3.common.MediaItem
                                        .SubtitleConfiguration.Builder(match.uri)
                                        .setLabel(match.fileName)
                                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                        .build()
                                    val updated = currentItem.buildUpon()
                                        .setSubtitleConfigurations(
                                            currentItem.localConfiguration
                                                ?.subtitleConfigurations.orEmpty() + subConfig,
                                        )
                                        .build()
                                    val pos = player.currentPosition
                                    val wasPlaying = player.isPlaying
                                    val idx = player.currentMediaItemIndex
                                    player.replaceMediaItem(
                                        idx,
                                        updated,
                                    )
                                    player.seekTo(pos)
                                    if (wasPlaying) player.play()
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.smart_subtitle_loaded,
                                            match.fileName,
                                        ),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                onDismiss()
                            },
                        ) {
                            Text(
                                text = match.fileName,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.size(16.dp))
            DelayInput(
                value = subtitleOptionsState.delayMilliseconds,
                enabled = subtitleOptionsState.isTimingReady,
                onValueChange = { subtitleOptionsState.setDelay(delayMillis = it) },
                onStep = subtitleOptionsState::stepDelay,
                onStepFinished = subtitleOptionsState::finishDelayAdjustment,
            )
            Spacer(modifier = Modifier.size(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    enabled = subtitleOptionsState.isTimingReady,
                    onClick = {
                        subtitleOptionsState.setDelay(
                            delayMillis = subtitleOptionsState.delayMilliseconds - 100L,
                        )
                        subtitleOptionsState.finishDelayAdjustment()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.subtitle_delay_minus))
                }
                FilledTonalButton(
                    enabled = subtitleOptionsState.isTimingReady &&
                        subtitleOptionsState.delayMilliseconds != 0L,
                    onClick = {
                        subtitleOptionsState.setDelay(delayMillis = 0L)
                        subtitleOptionsState.finishDelayAdjustment()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.subtitle_delay_reset))
                }
                FilledTonalButton(
                    enabled = subtitleOptionsState.isTimingReady,
                    onClick = {
                        subtitleOptionsState.setDelay(
                            delayMillis = subtitleOptionsState.delayMilliseconds + 100L,
                        )
                        subtitleOptionsState.finishDelayAdjustment()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.subtitle_delay_plus))
                }
            }
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = stringResource(
                    R.string.subtitle_fine_tune_ms,
                    subtitleOptionsState.delayMilliseconds,
                ),
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            )
            androidx.compose.material3.Slider(
                enabled = subtitleOptionsState.isTimingReady,
                value = subtitleOptionsState.delayMilliseconds.toFloat().coerceIn(
                    -2000f,
                    2000f,
                ),
                onValueChange = { raw ->
                    val snapped = ((raw / 10f).toLong() * 10L)
                    subtitleOptionsState.setDelay(delayMillis = snapped)
                },
                onValueChangeFinished = subtitleOptionsState::finishDelayAdjustment,
                valueRange = -2000f..2000f,
            )
            Spacer(modifier = Modifier.size(10.dp))
            run {
                val encContext = LocalContext.current
                var encodingMode by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                            .loadSubtitleEncoding(encContext),
                    )
                }
                Text(
                    text = stringResource(R.string.subtitle_encoding_title),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
                Spacer(modifier = Modifier.size(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        dev.anilbeesetti.nextplayer.core.common.SubtitleEncodingMode.AUTO to R.string.subtitle_encoding_auto,
                        dev.anilbeesetti.nextplayer.core.common.SubtitleEncodingMode.UTF_8 to R.string.subtitle_encoding_utf8,
                        dev.anilbeesetti.nextplayer.core.common.SubtitleEncodingMode.WINDOWS_1256 to R.string.subtitle_encoding_cp1256,
                    ).forEach { (mode, labelRes) ->
                        androidx.compose.material3.FilterChip(
                            selected = encodingMode == mode,
                            onClick = {
                                encodingMode = mode
                                dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                    .saveSubtitleEncoding(encContext, mode)
                            },
                            label = { Text(text = stringResource(labelRes)) },
                        )
                    }
                }
                Spacer(modifier = Modifier.size(8.dp))
                FilledTonalButton(
                    onClick = {
                        val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
                            ?.ifBlank { null }
                            ?: ""
                        val encoded = java.net.URLEncoder.encode(title.trim(), "UTF-8")
                        val url = "https://www.opensubtitles.org/en/search2/sublanguageid-ara,eng/moviename-$encoded"
                        val browserIntent = android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(url),
                        )
                        runCatching { encContext.startActivity(browserIntent) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.subtitle_online_search_button))
                }
            }
            Spacer(modifier = Modifier.size(8.dp))
            val liveCueText = player.currentCues.cues
                .mapNotNull { it.text?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (liveCueText.isNotEmpty()) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    color = androidx.compose.material3.MaterialTheme.colorScheme
                        .surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = liveCueText,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            LocalPlayerTools.current?.let { tools ->
                Spacer(modifier = Modifier.size(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.subtitle_rtl_normalize),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = tools.normalizeArabicSubtitles,
                        onCheckedChange = tools::setSubtitleRtlNormalization,
                    )
                }
            }
            Spacer(modifier = Modifier.size(16.dp))
            SpeedInput(
                value = subtitleOptionsState.speedMultiplier,
                enabled = subtitleOptionsState.isTimingReady,
                onValueChange = { subtitleOptionsState.setSpeed(speed = it) },
                onStep = subtitleOptionsState::stepSpeed,
                onStepFinished = subtitleOptionsState::finishSpeedAdjustment,
            )
        }
    }
}

@Composable
private fun DelayInput(
    value: Long,
    enabled: Boolean,
    onValueChange: (Long) -> Unit,
    onStep: (Long) -> Unit,
    onStepFinished: () -> Unit,
) {
    var valueString by remember {
        mutableStateOf(value = if (value == 0L) "0" else "%.2f".format(value / 1000.0))
    }

    LaunchedEffect(key1 = value) {
        val currentValue = valueString.toDoubleOrNull() ?: 0.0
        if (currentValue == (value / 1000.0)) return@LaunchedEffect
        valueString = if (value == 0L) "0" else "%.2f".format(value / 1000.0)
    }

    NumberChooserInput(
        title = stringResource(R.string.delay),
        value = valueString,
        enabled = enabled,
        suffix = { Text(text = "sec") },
        onValueChange = { newValue ->
            if (newValue.isBlank()) {
                valueString = ""
                onValueChange(0)
                return@NumberChooserInput
            }

            val cleanedValue = newValue.trimStart()

            if (cleanedValue == "-" || cleanedValue == ".") {
                valueString = cleanedValue
                return@NumberChooserInput
            }

            val decimalPattern = "^-?\\d*\\.?\\d{0,2}$".toRegex()
            if (!cleanedValue.matches(regex = decimalPattern)) {
                return@NumberChooserInput
            }

            valueString = cleanedValue

            runCatching {
                val doubleValue = cleanedValue.toDoubleOrNull() ?: 0.0
                val milliseconds = (doubleValue * 1000).roundToLong()
                onValueChange(milliseconds)
            }
        },
        onIncrement = { onStep(100) },
        onDecrement = { onStep(-100) },
        onStepFinished = onStepFinished,
    )
}

@Composable
private fun SpeedInput(
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onStep: (Int) -> Unit,
    onStepFinished: () -> Unit,
) {
    var valueString by remember {
        mutableStateOf(value = formatSubtitleSpeed(value))
    }

    LaunchedEffect(key1 = value) {
        val currentValue = valueString.toFloatOrNull()
        if (currentValue == value) return@LaunchedEffect
        valueString = formatSubtitleSpeed(value)
    }

    NumberChooserInput(
        title = stringResource(R.string.speed),
        value = valueString,
        enabled = enabled,
        suffix = { Text(text = "x") },
        onValueChange = { newValue ->
            if (newValue.isBlank()) {
                valueString = ""
                onValueChange(1f)
                return@NumberChooserInput
            }

            val cleanedValue = newValue.trimStart()

            if (cleanedValue == ".") {
                valueString = cleanedValue
                return@NumberChooserInput
            }

            val decimalPattern = "^\\d*\\.?\\d{0,3}$".toRegex()
            if (!cleanedValue.matches(regex = decimalPattern)) {
                return@NumberChooserInput
            }

            valueString = cleanedValue

            runCatching {
                val floatValue = cleanedValue.toFloatOrNull() ?: 1f
                onValueChange(floatValue)
            }
        },
        onIncrement = { onStep(1) },
        onDecrement = { onStep(-1) },
        onStepFinished = onStepFinished,
    )
}

private fun formatSubtitleSpeed(value: Float): String = "%.3f".format(
    Locale.ROOT,
    value,
)
    .trimEnd('0')
    .trimEnd('.')

@Composable
private fun NumberChooserInput(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onIncrement: () -> Unit = {},
    onDecrement: () -> Unit = {},
    onStepFinished: () -> Unit = {},
    suffix: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FilledTonalIconButton(
            enabled = enabled,
            onClick = {},
            modifier = Modifier.repeatingClickable(
                enabled = enabled,
                onClick = onDecrement,
                onFinished = onStepFinished,
            ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_remove),
                contentDescription = null,
            )
        }
        NextOutlinedTextField(
            label = { Text(text = title) },
            enabled = enabled,
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(weight = 1f),
            suffix = suffix,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
            ),
        )
        FilledTonalIconButton(
            enabled = enabled,
            onClick = {},
            modifier = Modifier.repeatingClickable(
                enabled = enabled,
                onClick = onIncrement,
                onFinished = onStepFinished,
            ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
            )
        }
    }
}

private fun Modifier.repeatingClickable(
    enabled: Boolean = true,
    maxDelayMillis: Long = 200,
    minDelayMillis: Long = 20,
    delayDecayFactor: Float = .20f,
    onClick: () -> Unit,
    onFinished: () -> Unit,
): Modifier = composed {
    val updatedOnClick by rememberUpdatedState(newValue = onClick)
    val updatedOnFinished by rememberUpdatedState(newValue = onFinished)

    this.pointerInput(key1 = enabled) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val heldButtonJob = launch {
                    var currentDelayMillis = maxDelayMillis
                    while (enabled && down.pressed) {
                        updatedOnClick()
                        delay(timeMillis = currentDelayMillis)
                        val nextMillis =
                            currentDelayMillis - (currentDelayMillis * delayDecayFactor)
                        currentDelayMillis =
                            nextMillis.toLong().coerceAtLeast(minimumValue = minDelayMillis)
                    }
                }
                try {
                    waitForUpOrCancellation()
                } finally {
                    heldButtonJob.cancel()
                    updatedOnFinished()
                }
            }
        }
    }
}

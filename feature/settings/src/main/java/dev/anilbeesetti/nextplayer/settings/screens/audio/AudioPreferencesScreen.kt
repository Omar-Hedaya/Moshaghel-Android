package dev.anilbeesetti.nextplayer.settings.screens.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.RadioTextButton
import dev.anilbeesetti.nextplayer.core.ui.components.playbackScreenInsets
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.utils.LocalesHelper

@Composable
fun AudioPreferencesScreen(viewModel: AudioPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    AudioPreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun AudioPreferencesScreenContent(
    state: AudioPreferencesUiState,
    onAction: (AudioPreferencesUiEvent) -> Unit,
) {
    val languages = remember {
        listOf(
            element = Pair(
                first = "None",
                second = "",
            ),
        ) +
            LocalesHelper.getAvailableLocales()
    }

    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.audio),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(AudioPreferencesUiEvent.NavigateUp)
                        },
                        modifier = Modifier.tvFocusDown(target = listFocusRequester),
                    ) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(id = R.string.navigate_up),
                        )
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = rememberScrollState())
                .tvListFocus(focusRequester = listFocusRequester)
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            ListSectionTitle(text = stringResource(id = R.string.playback))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.preferred_audio_lang),
                    description =
                        LocalesHelper.getLocaleDisplayLanguage(
                            state.preferences.preferredAudioLanguage,
                        )
                            .takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.preferred_audio_lang_description),
                    icon = NextIcons.Language,
                    onClick = {
                        onAction(
                            AudioPreferencesUiEvent.ShowDialog(
                                value = AudioPreferenceDialog.AudioLanguageDialog,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                PreferenceSwitch(
                    title = stringResource(R.string.require_audio_focus),
                    description = stringResource(R.string.require_audio_focus_desc),
                    icon = NextIcons.Focus,
                    isChecked = state.preferences.requireAudioFocus,
                    onClick = { onAction(AudioPreferencesUiEvent.ToggleRequireAudioFocus) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.pause_on_headset_disconnect),
                    description = stringResource(id = R.string.pause_on_headset_disconnect_desc),
                    icon = NextIcons.HeadsetOff,
                    isChecked = state.preferences.pauseOnHeadsetDisconnect,
                    onClick = { onAction(AudioPreferencesUiEvent.TogglePauseOnHeadsetDisconnect) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.system_volume_panel),
                    description = stringResource(id = R.string.system_volume_panel_desc),
                    icon = NextIcons.Headset,
                    isChecked = state.preferences.showSystemVolumePanel,
                    onClick = { onAction(AudioPreferencesUiEvent.ToggleShowSystemVolumePanel) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.volume_boost),
                    description = stringResource(id = R.string.volume_boost_desc),
                    icon = NextIcons.VolumeUp,
                    isChecked = state.preferences.enableVolumeBoost,
                    onClick = { onAction(AudioPreferencesUiEvent.ToggleVolumeBoost) },
                )
                run {
                    val passthroughContext = androidx.compose.ui.platform.LocalContext.current
                    var passthroughEnabled by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf(
                            dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                .isAudioPassthroughEnabled(passthroughContext),
                        )
                    }
                    PreferenceSwitch(
                        title = stringResource(id = R.string.audio_passthrough_title),
                        description = stringResource(id = R.string.audio_passthrough_desc),
                        icon = NextIcons.Headset,
                        isChecked = passthroughEnabled,
                        onClick = {
                            val next = !passthroughEnabled
                            passthroughEnabled = next
                            dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                .setAudioPassthroughEnabled(passthroughContext, next)
                        },
                        isLastItem = true,
                    )
                    val btDeviceKey = remember {
                        dev.anilbeesetti.nextplayer.core.common.BluetoothAudioDelayStore
                            .detectActiveBluetoothDeviceKey(passthroughContext)
                            ?: dev.anilbeesetti.nextplayer.core.common.BluetoothAudioDelayStore.DEFAULT_DEVICE_KEY
                    }
                    var btDelayMs by remember {
                        androidx.compose.runtime.mutableIntStateOf(
                            dev.anilbeesetti.nextplayer.core.common.BluetoothAudioDelayStore
                                .loadDelayMs(passthroughContext, btDeviceKey),
                        )
                    }
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        androidx.compose.material3.Text(
                            text = "${stringResource(id = R.string.bt_audio_delay_title)}: \u200E${btDelayMs}ms\u200E",
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        )
                        androidx.compose.material3.Text(
                            text = btDeviceKey,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        )
                        androidx.compose.material3.Slider(
                            value = btDelayMs.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 10f).toInt() * 10).coerceIn(-500, 500)
                                btDelayMs = snapped
                                dev.anilbeesetti.nextplayer.core.common.BluetoothAudioDelayStore
                                    .saveDelayMs(passthroughContext, btDeviceKey, snapped)
                            },
                            valueRange = -500f..500f,
                        )
                        androidx.compose.material3.TextButton(
                            onClick = {
                                btDelayMs = 0
                                dev.anilbeesetti.nextplayer.core.common.BluetoothAudioDelayStore
                                    .resetDelay(passthroughContext, btDeviceKey)
                            },
                        ) {
                            androidx.compose.material3.Text(text = stringResource(id = R.string.reset))
                        }
                        var crossfadeSec by remember {
                            androidx.compose.runtime.mutableIntStateOf(
                                dev.anilbeesetti.nextplayer.core.common.AudioPolishPreferencesStore
                                    .loadCrossfadeSeconds(passthroughContext),
                            )
                        }
                        androidx.compose.material3.Text(
                            text = if (crossfadeSec == 0) {
                                "${stringResource(id = R.string.audio_crossfade_title)}: ${stringResource(id = R.string.audio_crossfade_off)}"
                            } else {
                                "${stringResource(id = R.string.audio_crossfade_title)}: \u200E${crossfadeSec}s\u200E"
                            },
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        )
                        androidx.compose.material3.Slider(
                            value = crossfadeSec.toFloat(),
                            onValueChange = { raw ->
                                val sec = raw.toInt().coerceIn(0, 5)
                                crossfadeSec = sec
                                dev.anilbeesetti.nextplayer.core.common.AudioPolishPreferencesStore
                                    .saveCrossfadeSeconds(passthroughContext, sec)
                            },
                            valueRange = 0f..5f,
                            steps = 4,
                        )
                    }
                    var monoEnabled by remember {
                        androidx.compose.runtime.mutableStateOf(
                            dev.anilbeesetti.nextplayer.core.common.AudioPolishPreferencesStore
                                .isMonoAudioEnabled(passthroughContext),
                        )
                    }
                    PreferenceSwitch(
                        title = stringResource(id = R.string.audio_mono_title),
                        description = stringResource(id = R.string.audio_mono_desc),
                        icon = NextIcons.Audio,
                        isChecked = monoEnabled,
                        onClick = {
                            val next = !monoEnabled
                            monoEnabled = next
                            dev.anilbeesetti.nextplayer.core.common.AudioPolishPreferencesStore
                                .setMonoAudioEnabled(passthroughContext, next)
                        },
                        isLastItem = true,
                    )
                }
            }
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                AudioPreferenceDialog.AudioLanguageDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.preferred_audio_lang),
                        onDismissClick = {
                            onAction(AudioPreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(items = languages) {
                            RadioTextButton(
                                text = it.first,
                                selected = it.second == state.preferences.preferredAudioLanguage,
                                onClick = {
                                    onAction(AudioPreferencesUiEvent.UpdateAudioLanguage(it.second))
                                    onAction(AudioPreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun AudioPreferencesScreenPreview() {
    NextPlayerTheme {
        AudioPreferencesScreenContent(
            state = AudioPreferencesUiState(),
            onAction = {},
        )
    }
}

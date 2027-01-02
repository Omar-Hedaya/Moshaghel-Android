package dev.anilbeesetti.nextplayer.settings.screens.gesture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.common.ZoomPreferencesStore
import dev.anilbeesetti.nextplayer.core.common.extensions.toString
import dev.anilbeesetti.nextplayer.core.model.DoubleTapGesture
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSlider
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitchWithDivider
import dev.anilbeesetti.nextplayer.core.ui.components.RadioTextButton
import dev.anilbeesetti.nextplayer.core.ui.components.playbackScreenInsets
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.extensions.name

@Composable
fun GesturePreferencesScreen(viewModel: GesturePreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    GesturePreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun GesturePreferencesScreenContent(
    state: GesturePreferencesUiState,
    onAction: (GesturePreferencesUiEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.gestures),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(GesturePreferencesUiEvent.NavigateUp)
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
            ListSectionTitle(text = stringResource(id = R.string.gestures))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                PreferenceSwitch(
                    title = stringResource(id = R.string.seek_gesture),
                    description = stringResource(id = R.string.seek_gesture_description),
                    icon = NextIcons.SwipeHorizontal,
                    isChecked = state.preferences.useSeekControls,
                    onClick = { onAction(GesturePreferencesUiEvent.ToggleUseSeekControls) },
                    isFirstItem = true,
                )
                PreferenceSlider(
                    title = stringResource(R.string.seek_gesture_sensitivity),
                    description = state.preferences.seekSensitivity.toString(decimalPlaces = 2),
                    icon = NextIcons.Sensitivity,
                    enabled = state.preferences.useSeekControls,
                    value = state.preferences.seekSensitivity,
                    valueRange = 0.1f..2.0f,
                    onValueChange = {
                        onAction(GesturePreferencesUiEvent.UpdateSeekSensitivity(value = it))
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = state.preferences.useSeekControls,
                            onClick = {
                                onAction(
                                    GesturePreferencesUiEvent.UpdateSeekSensitivity(
                                        PlayerPreferences.DEFAULT_SEEK_SENSITIVITY,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_seek_sensitivity,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.brightness_gesture),
                    description = stringResource(id = R.string.brightness_gesture_description),
                    icon = NextIcons.SwipeVertical,
                    isChecked = state.preferences.enableBrightnessSwipeGesture,
                    onClick = {
                        onAction(GesturePreferencesUiEvent.ToggleEnableBrightnessSwipeGesture)
                    },
                )
                PreferenceSlider(
                    title = stringResource(R.string.brightness_gesture_sensitivity),
                    description = state.preferences.brightnessGestureSensitivity.toString(
                        decimalPlaces = 2,
                    ),
                    icon = NextIcons.Sensitivity,
                    enabled = state.preferences.enableBrightnessSwipeGesture,
                    value = state.preferences.brightnessGestureSensitivity,
                    valueRange = 0.1f..2.0f,
                    onValueChange = {
                        onAction(
                            GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(
                                value = it,
                            ),
                        )
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = state.preferences.enableBrightnessSwipeGesture,
                            onClick = {
                                onAction(
                                    GesturePreferencesUiEvent.UpdateBrightnessGestureSensitivity(
                                        PlayerPreferences.DEFAULT_BRIGHTNESS_GESTURE_SENSITIVITY,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_brightness_gesture_sensitivity,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.volume_gesture),
                    description = stringResource(id = R.string.volume_gesture_description),
                    icon = NextIcons.SwipeVertical,
                    isChecked = state.preferences.enableVolumeSwipeGesture,
                    onClick = {
                        onAction(GesturePreferencesUiEvent.ToggleEnableVolumeSwipeGesture)
                    },
                )
                PreferenceSlider(
                    title = stringResource(R.string.volume_gesture_sensitivity),
                    description = state.preferences.volumeGestureSensitivity.toString(
                        decimalPlaces = 2,
                    ),
                    icon = NextIcons.Sensitivity,
                    enabled = state.preferences.enableVolumeSwipeGesture,
                    value = state.preferences.volumeGestureSensitivity,
                    valueRange = 0.1f..2.0f,
                    onValueChange = {
                        onAction(
                            GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(value = it),
                        )
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = state.preferences.enableVolumeSwipeGesture,
                            onClick = {
                                onAction(
                                    GesturePreferencesUiEvent.UpdateVolumeGestureSensitivity(
                                        PlayerPreferences.DEFAULT_VOLUME_GESTURE_SENSITIVITY,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_volume_gesture_sensitivity,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.zoom_gesture),
                    description = stringResource(id = R.string.zoom_gesture_description),
                    icon = NextIcons.Pinch,
                    isChecked = state.preferences.useZoomControls,
                    onClick = { onAction(GesturePreferencesUiEvent.ToggleUseZoomControls) },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.pan_gesture),
                    description = stringResource(id = R.string.pan_gesture_description),
                    icon = NextIcons.Pan,
                    enabled = state.preferences.useZoomControls,
                    isChecked = state.preferences.enablePanGesture,
                    onClick = { onAction(GesturePreferencesUiEvent.ToggleEnablePanGesture) },
                )
                run {
                    val context = LocalContext.current
                    var maxZoom by remember { mutableFloatStateOf(ZoomPreferencesStore.loadMaxZoom(context)) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.zoom_max_limit),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(id = R.string.zoom_max_limit_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ZoomPreferencesStore.PRESET_MAX_ZOOMS.forEach { preset ->
                                FilterChip(
                                    selected = maxZoom == preset,
                                    onClick = {
                                        maxZoom = preset
                                        ZoomPreferencesStore.saveMaxZoom(context, preset)
                                    },
                                    label = {
                                        Text(text = "\u200E${(preset * 100).toInt()}%\u200E")
                                    },
                                )
                            }
                        }
                    }
                    var remap by remember {
                        androidx.compose.runtime.mutableStateOf(
                            dev.anilbeesetti.nextplayer.core.common.GestureRemapStore.load(context),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(id = R.string.gesture_remap_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val actionOptions = listOf(
                            dev.anilbeesetti.nextplayer.core.common.GestureAction.BRIGHTNESS to R.string.osd_brightness,
                            dev.anilbeesetti.nextplayer.core.common.GestureAction.VOLUME to R.string.osd_volume,
                            dev.anilbeesetti.nextplayer.core.common.GestureAction.SEEK to R.string.osd_seek_time,
                            dev.anilbeesetti.nextplayer.core.common.GestureAction.PLAYBACK_SPEED to R.string.playback_speed,
                            dev.anilbeesetti.nextplayer.core.common.GestureAction.DISABLED to R.string.gesture_action_disabled,
                        )
                        Text(
                            text = stringResource(id = R.string.gesture_slot_left_vertical),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            actionOptions.forEach { (action, labelRes) ->
                                FilterChip(
                                    selected = remap.leftVertical == action,
                                    onClick = {
                                        val next = remap.copy(leftVertical = action)
                                        remap = next
                                        dev.anilbeesetti.nextplayer.core.common.GestureRemapStore.save(context, next)
                                    },
                                    label = { Text(text = stringResource(labelRes)) },
                                )
                            }
                        }
                        Text(
                            text = stringResource(id = R.string.gesture_slot_right_vertical),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            actionOptions.forEach { (action, labelRes) ->
                                FilterChip(
                                    selected = remap.rightVertical == action,
                                    onClick = {
                                        val next = remap.copy(rightVertical = action)
                                        remap = next
                                        dev.anilbeesetti.nextplayer.core.common.GestureRemapStore.save(context, next)
                                    },
                                    label = { Text(text = stringResource(labelRes)) },
                                )
                            }
                        }
                    }
                }
                PreferenceSwitchWithDivider(
                    title = stringResource(id = R.string.double_tap),
                    description = stringResource(id = R.string.double_tap_description),
                    icon = NextIcons.DoubleTap,
                    isChecked = (state.preferences.doubleTapGesture != DoubleTapGesture.NONE),
                    onChecked = { onAction(GesturePreferencesUiEvent.ToggleDoubleTapGesture) },
                    onClick = {
                        onAction(
                            GesturePreferencesUiEvent.ShowDialog(
                                value = GesturePreferenceDialog.DoubleTapDialog,
                            ),
                        )
                    },
                )
                val longPressSpeed = if (state.preferences.useLongPressControls) {
                    state.preferences.longPressControlsSpeed
                } else {
                    0f
                }
                val resetLongPressSpeed = {
                    onAction(
                        GesturePreferencesUiEvent.UpdateLongPressControlsSpeed(
                            PlayerPreferences.DEFAULT_LONG_PRESS_SPEED,
                        ),
                    )
                }
                PreferenceSlider(
                    title = stringResource(R.string.long_press_gesture),
                    description = if (longPressSpeed == 0f) {
                        stringResource(R.string.off)
                    } else {
                        stringResource(
                            R.string.long_press_gesture_desc,
                            longPressSpeed,
                        )
                    },
                    icon = NextIcons.Tap,
                    value = longPressSpeed,
                    valueRange = 0f..4f,
                    onValueChange = {
                        onAction(GesturePreferencesUiEvent.UpdateLongPressControlsSpeed(it))
                    },
                    onReset = resetLongPressSpeed,
                    trailingContent = {
                        FilledIconButton(onClick = resetLongPressSpeed) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    R.string.reset_long_press_speed,
                                ),
                            )
                        }
                    },
                )
                PreferenceSlider(
                    title = stringResource(R.string.seek_increment),
                    description = stringResource(
                        R.string.seconds,
                        state.preferences.seekIncrement,
                    ),
                    isLastItem = true,
                    icon = NextIcons.Replay,
                    value = state.preferences.seekIncrement.toFloat(),
                    valueRange = 1.0f..60.0f,
                    onValueChange = {
                        onAction(GesturePreferencesUiEvent.UpdateSeekIncrement(it.toInt()))
                    },
                    onReset = {
                        onAction(
                            GesturePreferencesUiEvent.UpdateSeekIncrement(
                                PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                            ),
                        )
                    },
                    trailingContent = {
                        FilledIconButton(onClick = {
                            onAction(
                                GesturePreferencesUiEvent.UpdateSeekIncrement(
                                    PlayerPreferences.DEFAULT_SEEK_INCREMENT,
                                ),
                            )
                        }) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_seek_increment,
                                ),
                            )
                        }
                    },
                )
            }
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                GesturePreferenceDialog.DoubleTapDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.double_tap),
                        onDismissClick = {
                            onAction(GesturePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(DoubleTapGesture.entries.toTypedArray()) {
                            RadioTextButton(
                                text = it.name(),
                                selected = (it == state.preferences.doubleTapGesture),
                                onClick = {
                                    onAction(
                                        GesturePreferencesUiEvent.UpdateDoubleTapGesture(
                                            gesture = it,
                                        ),
                                    )
                                    onAction(GesturePreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@DayNightPreview
@Composable
private fun GesturePreferencesScreenPreview() {
    NextPlayerTheme {
        GesturePreferencesScreenContent(
            state = GesturePreferencesUiState(),
            onAction = {},
        )
    }
}

package dev.anilbeesetti.nextplayer.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.playbackScreenInsets
import dev.anilbeesetti.nextplayer.core.ui.components.rememberRestorableFocusState
import dev.anilbeesetti.nextplayer.core.ui.components.restorableFocusGroup
import dev.anilbeesetti.nextplayer.core.ui.components.restorableFocusItem
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.settings.BuildConfig
import dev.anilbeesetti.nextplayer.settings.updater.AvailableUpdate
import dev.anilbeesetti.nextplayer.settings.updater.GitHubAppUpdater
import dev.anilbeesetti.nextplayer.settings.updater.UpdateAvailableDialog
import dev.anilbeesetti.nextplayer.settings.updater.UpdateCheckResult
import kotlinx.coroutines.launch

data class SettingsOutput(val navigateUp: () -> Unit, val openSetting: (Setting) -> Unit)

private sealed interface SettingsAction {
    data object NavigateUp : SettingsAction
    data class OpenSetting(val setting: Setting) : SettingsAction
}

@Composable
fun SettingsScreen(output: SettingsOutput) {
    SettingsScreenContent { action ->
        when (action) {
            is SettingsAction.NavigateUp -> output.navigateUp()
            is SettingsAction.OpenSetting -> output.openSetting(action.setting)
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun SettingsScreenContent(onAction: (SettingsAction) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingRows = remember {
        SettingRow.entries.filter { BuildConfig.DEBUG || it.setting != Setting.DEVELOPER }
    }
    val advancedSettings = remember {
        setOf(
            Setting.DECODER,
            Setting.GESTURES,
            Setting.DEVELOPER,
        )
    }
    val primaryRows = remember(settingRows) {
        settingRows.filterNot { it.setting in advancedSettings }
    }
    val advancedRows = remember(settingRows) {
        settingRows.filter { it.setting in advancedSettings }
    }
    var showAdvanced by remember { mutableStateOf(false) }
    var showTabCustomizer by remember { mutableStateOf(false) }
    var showCacheCleanup by remember { mutableStateOf(false) }
    val focusState = rememberRestorableFocusState()
    var isCheckingForUpdates by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AvailableUpdate?>(null) }

    if (showTabCustomizer) {
        TabCustomizerDialog(onDismiss = { showTabCustomizer = false })
    }
    if (showCacheCleanup) {
        dev.anilbeesetti.nextplayer.settings.backup.CacheBreakdownDialog(
            onDismiss = { showCacheCleanup = false },
        )
    }

    availableUpdate?.let { update ->
        UpdateAvailableDialog(
            update = update,
            onDismiss = { availableUpdate = null },
        )
    }

    Scaffold(
        modifier = Modifier.testTag("settings_screen"),
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.settings),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = { onAction(SettingsAction.NavigateUp) },
                        modifier = Modifier.tvFocusDown(focusState.requester),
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
                .restorableFocusGroup(state = focusState)
                .padding(paddingValues = innerPadding)
                .padding(horizontal = 16.dp)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            AppHealthCard(
                onOpenCacheCleanup = { showCacheCleanup = true },
            )
            ClickablePreferenceItem(
                title = stringResource(id = R.string.tab_customizer_title),
                description = stringResource(id = R.string.tab_customizer_desc),
                icon = NextIcons.Settings,
                onClick = { showTabCustomizer = true },
                isFirstItem = true,
                isLastItem = false,
            )
            primaryRows.forEachIndexed { index, row ->
                key(row) {
                    ClickablePreferenceItem(
                        modifier = Modifier.restorableFocusItem(
                            state = focusState,
                            row.name,
                        ),
                        title = stringResource(id = row.titleResId),
                        description = stringResource(id = row.descriptionResId),
                        icon = row.icon,
                        onClick = { onAction(SettingsAction.OpenSetting(row.setting)) },
                        isFirstItem = false,
                        isLastItem = false,
                    )
                }
            }
            ClickablePreferenceItem(
                modifier = Modifier.restorableFocusItem(
                    state = focusState,
                    "CHECK_FOR_UPDATES",
                ),
                title = stringResource(id = R.string.check_for_updates),
                description = if (isCheckingForUpdates) {
                    stringResource(id = R.string.checking_for_updates)
                } else {
                    stringResource(id = R.string.check_for_updates_description)
                },
                icon = NextIcons.Update,
                enabled = !isCheckingForUpdates,
                isLastItem = false,
                onClick = {
                    if (isCheckingForUpdates) return@ClickablePreferenceItem
                    isCheckingForUpdates = true
                    GitHubAppUpdater.clearSkippedUpdateTag(context)
                    scope.launch {
                        val currentVersion = GitHubAppUpdater.getCurrentVersionName(context)
                        when (val result = GitHubAppUpdater.checkForUpdate(currentVersion)) {
                            is UpdateCheckResult.UpdateAvailable -> {
                                availableUpdate = result.update
                            }

                            is UpdateCheckResult.UpToDate -> {
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.up_to_date,
                                        currentVersion,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }

                            is UpdateCheckResult.Error -> {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.update_check_failed),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        isCheckingForUpdates = false
                    }
                },
            )
            ClickablePreferenceItem(
                modifier = Modifier.restorableFocusItem(
                    state = focusState,
                    "ADVANCED_SECTION",
                ),
                title = stringResource(id = R.string.advanced_settings),
                description = stringResource(id = R.string.advanced_settings_desc),
                icon = NextIcons.ExtraSettings,
                isLastItem = !showAdvanced,
                onClick = { showAdvanced = !showAdvanced },
            )
            if (showAdvanced) {
                advancedRows.forEachIndexed { index, row ->
                    key(row) {
                        ClickablePreferenceItem(
                            modifier = Modifier.restorableFocusItem(
                                state = focusState,
                                row.name,
                            ),
                            title = stringResource(id = row.titleResId),
                            description = stringResource(id = row.descriptionResId),
                            icon = row.icon,
                            onClick = { onAction(SettingsAction.OpenSetting(row.setting)) },
                            isFirstItem = false,
                            isLastItem = index == advancedRows.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

enum class Setting {
    APPEARANCE,
    MEDIA_LIBRARY,
    PLAYER,
    DECODER,
    GESTURES,
    AUDIO,
    SUBTITLE,
    GENERAL,
    ABOUT,
    DEVELOPER,
}

private enum class SettingRow(
    val titleResId: Int,
    val descriptionResId: Int,
    val icon: ImageVector,
    val setting: Setting,
) {
    APPEARANCE(
        titleResId = R.string.appearance_name,
        descriptionResId = R.string.appearance_description,
        icon = NextIcons.Appearance,
        setting = Setting.APPEARANCE,
    ),
    MEDIA_LIBRARY(
        titleResId = R.string.media_library,
        descriptionResId = R.string.media_library_description,
        icon = NextIcons.Movie,
        setting = Setting.MEDIA_LIBRARY,
    ),
    PLAYER(
        titleResId = R.string.player_name,
        descriptionResId = R.string.player_description,
        icon = NextIcons.Player,
        setting = Setting.PLAYER,
    ),
    DECODER(
        titleResId = R.string.decoder,
        descriptionResId = R.string.decoder_preferences_description,
        icon = NextIcons.Decoder,
        setting = Setting.DECODER,
    ),
    GESTURES(
        titleResId = R.string.gestures_name,
        descriptionResId = R.string.gestures_description,
        icon = NextIcons.SwipeHorizontal,
        setting = Setting.GESTURES,
    ),
    AUDIO(
        titleResId = R.string.audio,
        descriptionResId = R.string.audio_desc,
        icon = NextIcons.Audio,
        setting = Setting.AUDIO,
    ),
    SUBTITLE(
        titleResId = R.string.subtitle,
        descriptionResId = R.string.subtitle_desc,
        icon = NextIcons.Subtitle,
        setting = Setting.SUBTITLE,
    ),
    GENERAL(
        titleResId = R.string.general_name,
        descriptionResId = R.string.general_description,
        icon = NextIcons.ExtraSettings,
        setting = Setting.GENERAL,
    ),
    ABOUT(
        titleResId = R.string.about_name,
        descriptionResId = R.string.about_description,
        icon = NextIcons.Info,
        setting = Setting.ABOUT,
    ),
    DEVELOPER(
        titleResId = R.string.developer_settings,
        descriptionResId = R.string.developer_settings_description,
        icon = NextIcons.ExtraSettings,
        setting = Setting.DEVELOPER,
    ),
}

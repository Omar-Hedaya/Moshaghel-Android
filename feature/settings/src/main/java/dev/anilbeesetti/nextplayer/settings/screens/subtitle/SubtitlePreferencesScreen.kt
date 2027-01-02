package dev.anilbeesetti.nextplayer.settings.screens.subtitle

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.Font
import dev.anilbeesetti.nextplayer.core.model.PlayerPreferences
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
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
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.extensions.name
import dev.anilbeesetti.nextplayer.settings.utils.LocalesHelper
import java.nio.charset.Charset
import kotlinx.coroutines.launch

@Composable
fun SubtitlePreferencesScreen(viewModel: SubtitlePreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    SubtitlePreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun SubtitlePreferencesScreenContent(
    state: SubtitlePreferencesUiState,
    onAction: (SubtitlePreferencesUiEvent) -> Unit,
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
    val charsetResource = stringArrayResource(id = R.array.charsets_list)
    val context = LocalContext.current

    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.subtitle),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(SubtitlePreferencesUiEvent.NavigateUp)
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
                    title = stringResource(id = R.string.preferred_subtitle_lang),
                    description =
                        LocalesHelper.getLocaleDisplayLanguage(
                            state.preferences.preferredSubtitleLanguage,
                        )
                            .takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.preferred_subtitle_lang_description),
                    icon = NextIcons.Language,
                    onClick = {
                        onAction(
                            SubtitlePreferencesUiEvent.ShowDialog(
                                value = SubtitlePreferenceDialog.SubtitleLanguageDialog,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.subtitle_text_encoding),
                    description = charsetResource.first {
                        it.contains(state.preferences.subtitleTextEncoding)
                    },
                    icon = NextIcons.Subtitle,
                    onClick = {
                        onAction(
                            SubtitlePreferencesUiEvent.ShowDialog(
                                value = SubtitlePreferenceDialog.SubtitleEncodingDialog,
                            ),
                        )
                    },
                )
                var autoTranslateEnAr by remember {
                    mutableStateOf(
                        dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                            .isAutoTranslateSubtitlesEnabled(context),
                    )
                }
                PreferenceSwitch(
                    title = stringResource(id = R.string.subtitle_auto_translate_title),
                    description = stringResource(id = R.string.subtitle_auto_translate_desc),
                    icon = NextIcons.Language,
                    isChecked = autoTranslateEnAr,
                    onClick = {
                        val next = !autoTranslateEnAr
                        autoTranslateEnAr = next
                        dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                            .setAutoTranslateSubtitlesEnabled(context, next)
                    },
                )
                var showGeminiKeyDialog by remember { mutableStateOf(false) }
                var geminiKeyConfigured by remember {
                    mutableStateOf(
                        dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                            .getGeminiApiKey(context).isNotBlank(),
                    )
                }
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.gemini_api_key_title),
                    description = if (geminiKeyConfigured) {
                        stringResource(id = R.string.gemini_api_key_configured)
                    } else {
                        stringResource(id = R.string.gemini_api_key_desc)
                    },
                    icon = NextIcons.Style,
                    onClick = { showGeminiKeyDialog = true },
                )
                if (showGeminiKeyDialog) {
                    var keyInput by remember {
                        mutableStateOf(
                            dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                .getGeminiApiKey(context),
                        )
                    }
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { showGeminiKeyDialog = false },
                        title = { androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_api_key_title)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                androidx.compose.material3.Text(
                                    text = stringResource(id = R.string.gemini_srt_privacy_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                androidx.compose.material3.OutlinedTextField(
                                    value = keyInput,
                                    onValueChange = { keyInput = it },
                                    singleLine = true,
                                    label = { androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_api_key_hint)) },
                                )
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                        .setGeminiApiKey(context, keyInput)
                                    geminiKeyConfigured = keyInput.trim().isNotBlank()
                                    showGeminiKeyDialog = false
                                },
                            ) {
                                androidx.compose.material3.Text(text = stringResource(id = R.string.save))
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                onClick = { showGeminiKeyDialog = false },
                            ) {
                                androidx.compose.material3.Text(text = stringResource(id = R.string.cancel))
                            }
                        },
                    )
                }
                var showGeminiModelDialog by remember { mutableStateOf(false) }
                var activeGeminiModel by remember {
                    mutableStateOf(
                        dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                            .getGeminiModel(context),
                    )
                }
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.gemini_model_title),
                    description = activeGeminiModel,
                    icon = NextIcons.Subtitle,
                    onClick = { showGeminiModelDialog = true },
                )
                if (showGeminiModelDialog) {
                    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
                    var modelInput by remember { mutableStateOf(activeGeminiModel) }
                    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
                    var isBusy by remember { mutableStateOf(false) }
                    var statusMessage by remember { mutableStateOf<String?>(null) }
                    var isError by remember { mutableStateOf(false) }
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { if (!isBusy) showGeminiModelDialog = false },
                        title = { androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_model_title)) },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                androidx.compose.material3.OutlinedTextField(
                                    value = modelInput,
                                    onValueChange = { modelInput = it },
                                    singleLine = true,
                                    label = { androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_model_hint)) },
                                )
                                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                                androidx.compose.foundation.layout.FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val choices = (dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient.PRESET_MODELS + fetchedModels)
                                        .distinct()
                                    choices.forEach { id ->
                                        androidx.compose.material3.FilterChip(
                                            selected = modelInput.trim().removePrefix("models/") == id,
                                            onClick = { modelInput = id },
                                            label = { androidx.compose.material3.Text(text = id) },
                                        )
                                    }
                                }
                                androidx.compose.material3.FilledTonalButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        val key = dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                            .getGeminiApiKey(context)
                                        isBusy = true
                                        statusMessage = null
                                        isError = false
                                        coroutineScope.launch {
                                            dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient
                                                .fetchAvailableModels(key)
                                                .onSuccess { list ->
                                                    fetchedModels = list
                                                    statusMessage = context.getString(R.string.gemini_models_fetched_count, list.size)
                                                    isError = false
                                                }
                                                .onFailure { err ->
                                                    statusMessage = err.message ?: "خطأ"
                                                    isError = true
                                                }
                                            isBusy = false
                                        }
                                    },
                                ) {
                                    androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_fetch_models_button))
                                }
                                androidx.compose.material3.FilledTonalButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        val key = dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                            .getGeminiApiKey(context)
                                        isBusy = true
                                        statusMessage = null
                                        isError = false
                                        coroutineScope.launch {
                                            dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient
                                                .testConnection(key, modelInput)
                                                .onSuccess { msg ->
                                                    statusMessage = msg
                                                    isError = false
                                                }
                                                .onFailure { err ->
                                                    statusMessage = err.message ?: "خطأ"
                                                    isError = true
                                                }
                                            isBusy = false
                                        }
                                    },
                                ) {
                                    androidx.compose.material3.Text(text = stringResource(id = R.string.gemini_test_connection_button))
                                }
                                if (isBusy) {
                                    androidx.compose.material3.LinearProgressIndicator()
                                }
                                if (!statusMessage.isNullOrBlank()) {
                                    androidx.compose.material3.Text(
                                        text = statusMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isError) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(
                                enabled = !isBusy,
                                onClick = {
                                    dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                        .setGeminiModel(context, modelInput)
                                    activeGeminiModel = dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
                                        .getGeminiModel(context)
                                    showGeminiModelDialog = false
                                },
                            ) {
                                androidx.compose.material3.Text(text = stringResource(id = R.string.save))
                            }
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(
                                enabled = !isBusy,
                                onClick = { showGeminiModelDialog = false },
                            ) {
                                androidx.compose.material3.Text(text = stringResource(id = R.string.cancel))
                            }
                        },
                    )
                }
                var cachedSttMb by remember {
                    mutableStateOf(
                        runCatching {
                            java.io.File(context.filesDir, "tinyasr_models")
                                .listFiles()
                                ?.sumOf { if (it.isFile) it.length() else 0L }
                                ?.let { (it / (1024.0 * 1024.0)).toInt() }
                                ?: 0
                        }.getOrDefault(0),
                    )
                }
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.tinyasr_clear_model_title),
                    description = stringResource(id = R.string.tinyasr_clear_model_desc, cachedSttMb),
                    icon = NextIcons.History,
                    enabled = cachedSttMb > 0,
                    onClick = {
                        runCatching {
                            val dir = java.io.File(context.filesDir, "tinyasr_models")
                            if (dir.exists()) {
                                dir.listFiles()?.forEach { runCatching { it.delete() } }
                            }
                        }
                        cachedSttMb = 0
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.tinyasr_model_cleared),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    },
                    isLastItem = true,
                )
            }
            ListSectionTitle(text = stringResource(id = R.string.appearance_name))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                PreferenceSwitchWithDivider(
                    title = stringResource(R.string.system_caption_style),
                    description = stringResource(R.string.system_caption_style_desc),
                    icon = NextIcons.Caption,
                    isChecked = state.preferences.useSystemCaptionStyle,
                    onChecked = {
                        onAction(SubtitlePreferencesUiEvent.ToggleUseSystemCaptionStyle)
                    },
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_CAPTIONING_SETTINGS))
                    },
                    isFirstItem = true,
                )
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.subtitle_font),
                    description = state.preferences.subtitleFont.name(),
                    icon = NextIcons.Font,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    onClick = {
                        onAction(
                            SubtitlePreferencesUiEvent.ShowDialog(
                                value = SubtitlePreferenceDialog.SubtitleFontDialog,
                            ),
                        )
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.subtitle_text_bold),
                    description = stringResource(id = R.string.subtitle_text_bold_desc),
                    icon = NextIcons.Bold,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    isChecked = state.preferences.subtitleTextBold,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleSubtitleTextBold) },
                )
                PreferenceSlider(
                    title = stringResource(id = R.string.subtitle_text_size),
                    description = state.preferences.subtitleTextSize.toString(),
                    icon = NextIcons.FontSize,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    value = state.preferences.subtitleTextSize.toFloat(),
                    valueRange = 10f..60f,
                    onValueChange = {
                        onAction(SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(it.toInt()))
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = state.preferences.useSystemCaptionStyle.not(),
                            onClick = {
                                onAction(
                                    SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(
                                        PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE,
                                    ),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(
                                    id = R.string.reset_seek_increment,
                                ),
                            )
                        }
                    },
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.subtitle_background),
                    description = stringResource(id = R.string.subtitle_background_desc),
                    icon = NextIcons.Background,
                    enabled = state.preferences.useSystemCaptionStyle.not(),
                    isChecked = state.preferences.subtitleBackground,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleSubtitleBackground) },
                )
                PreferenceSwitch(
                    title = stringResource(R.string.embedded_styles),
                    description = stringResource(R.string.embedded_styles_desc),
                    icon = NextIcons.Style,
                    isChecked = state.preferences.applyEmbeddedStyles,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ToggleApplyEmbeddedStyles) },
                )
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.reset_subtitle_position),
                    description = stringResource(id = R.string.reset_subtitle_position_desc),
                    icon = NextIcons.History,
                    enabled = state.preferences.subtitleOffsetY != 0f,
                    onClick = { onAction(SubtitlePreferencesUiEvent.ResetSubtitlePosition) },
                    isLastItem = true,
                )
            }
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                SubtitlePreferenceDialog.SubtitleLanguageDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.preferred_subtitle_lang),
                        onDismissClick = {
                            onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(items = languages) {
                            RadioTextButton(
                                text = it.first,
                                selected = it.second == state.preferences.preferredSubtitleLanguage,
                                onClick = {
                                    onAction(
                                        SubtitlePreferencesUiEvent.UpdateSubtitleLanguage(
                                            it.second,
                                        ),
                                    )
                                    onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }

                SubtitlePreferenceDialog.SubtitleFontDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.subtitle_font),
                        onDismissClick = {
                            onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(Font.entries.toTypedArray()) {
                            RadioTextButton(
                                text = it.name(),
                                selected = it == state.preferences.subtitleFont,
                                onClick = {
                                    onAction(
                                        SubtitlePreferencesUiEvent.UpdateSubtitleFont(value = it),
                                    )
                                    onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }

                SubtitlePreferenceDialog.SubtitleEncodingDialog -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.subtitle_text_encoding),
                        onDismissClick = {
                            onAction(SubtitlePreferencesUiEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(items = charsetResource) {
                            val currentCharset = it.substringAfterLast(
                                delimiter = "(",
                                missingDelimiterValue = "",
                            ).removeSuffix(suffix = ")")
                            if (currentCharset.isEmpty() || Charset.isSupported(currentCharset)) {
                                RadioTextButton(
                                    text = it,
                                    selected =
                                        currentCharset == state.preferences.subtitleTextEncoding,
                                    onClick = {
                                        onAction(
                                            SubtitlePreferencesUiEvent.UpdateSubtitleEncoding(
                                                value = currentCharset,
                                            ),
                                        )
                                        onAction(
                                            SubtitlePreferencesUiEvent.ShowDialog(value = null),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SubtitlePreferencesScreenPreview() {
    NextPlayerTheme {
        SubtitlePreferencesScreenContent(
            state = SubtitlePreferencesUiState(),
            onAction = {},
        )
    }
}

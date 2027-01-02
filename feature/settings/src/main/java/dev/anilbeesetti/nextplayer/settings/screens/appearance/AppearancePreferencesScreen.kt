package dev.anilbeesetti.nextplayer.settings.screens.appearance

import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.model.AppFont
import dev.anilbeesetti.nextplayer.core.model.ThemeConfig
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitch
import dev.anilbeesetti.nextplayer.core.ui.components.PreferenceSwitchWithDivider
import dev.anilbeesetti.nextplayer.core.ui.components.RadioTextButton
import dev.anilbeesetti.nextplayer.core.ui.components.playbackScreenInsets
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.core.ui.theme.supportsDynamicTheming
import dev.anilbeesetti.nextplayer.settings.composables.OptionsDialog
import dev.anilbeesetti.nextplayer.settings.extensions.name

private enum class AppLanguageOption(
    val languageTag: String,
    val labelRes: Int,
) {
    ARABIC(
        languageTag = "ar",
        labelRes = R.string.app_language_arabic,
    ),
    ENGLISH(
        languageTag = "en",
        labelRes = R.string.app_language_english,
    ),
    SYSTEM(
        languageTag = "",
        labelRes = R.string.app_language_system,
    ),
}

private fun currentAppLanguageOption(): AppLanguageOption {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    return when {
        tags.startsWith("ar") -> AppLanguageOption.ARABIC
        tags.startsWith("en") -> AppLanguageOption.ENGLISH
        else -> AppLanguageOption.SYSTEM
    }
}

private fun applyAppLanguage(option: AppLanguageOption) {
    val locales = if (option.languageTag.isEmpty()) {
        LocaleListCompat.getEmptyLocaleList()
    } else {
        LocaleListCompat.forLanguageTags(option.languageTag)
    }
    AppCompatDelegate.setApplicationLocales(locales)
}

@Composable
private fun AppFont.label(): String = stringResource(
    id = when (this) {
        AppFont.NOTO_SANS_ARABIC -> R.string.app_font_noto_arabic
        AppFont.SYSTEM -> R.string.app_font_system
    },
)

@Composable
fun AppearancePreferencesScreen(viewModel: AppearancePreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    AppearancePreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun AppearancePreferencesScreenContent(
    state: AppearancePreferencesUiState,
    onAction: (AppearancePreferencesEvent) -> Unit,
) {
    val listFocusRequester = rememberTvListFocusRequester()
    val currentLanguage = currentAppLanguageOption()
    Scaffold(
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.appearance_name),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(AppearancePreferencesEvent.NavigateUp)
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
            ListSectionTitle(text = stringResource(id = R.string.appearance_name))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                run {
                    val iconContext = androidx.compose.ui.platform.LocalContext.current
                    var iconStyle by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf(
                            dev.anilbeesetti.nextplayer.core.common.VisualPolishPreferencesStore
                                .loadAppIconStyle(iconContext),
                        )
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        androidx.compose.material3.Text(
                            text = stringResource(id = R.string.app_icon_picker_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                dev.anilbeesetti.nextplayer.core.common.AppIconStyle.CLASSIC to R.string.app_icon_classic,
                                dev.anilbeesetti.nextplayer.core.common.AppIconStyle.OLED_BLACK to R.string.app_icon_oled,
                                dev.anilbeesetti.nextplayer.core.common.AppIconStyle.NEON to R.string.app_icon_neon,
                            ).forEach { (style, labelRes) ->
                                androidx.compose.material3.FilterChip(
                                    selected = iconStyle == style,
                                    onClick = {
                                        iconStyle = style
                                        dev.anilbeesetti.nextplayer.core.common.VisualPolishPreferencesStore
                                            .switchAppIcon(iconContext, style)
                                    },
                                    label = { androidx.compose.material3.Text(text = stringResource(labelRes)) },
                                )
                            }
                        }
                    }
                }
                PreferenceSwitchWithDivider(
                    title = stringResource(id = R.string.app_theme),
                    description = state.preferences.themeConfig.name(),
                    isChecked = state.preferences.themeConfig == ThemeConfig.ON,
                    onChecked = { onAction(AppearancePreferencesEvent.ToggleDarkTheme) },
                    icon = NextIcons.DarkMode,
                    onClick = {
                        onAction(
                            AppearancePreferencesEvent.ShowDialog(
                                value = AppearancePreferenceDialog.Theme,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                PreferenceSwitch(
                    title = stringResource(id = R.string.oled_black_theme),
                    description = stringResource(id = R.string.oled_black_theme_desc),
                    icon = NextIcons.Contrast,
                    isChecked = state.preferences.useHighContrastDarkTheme,
                    onClick = {
                        onAction(AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme)
                    },
                )
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.language),
                    description = stringResource(id = currentLanguage.labelRes),
                    icon = NextIcons.Language,
                    onClick = {
                        onAction(
                            AppearancePreferencesEvent.ShowDialog(
                                value = AppearancePreferenceDialog.Language,
                            ),
                        )
                    },
                )
                ClickablePreferenceItem(
                    title = stringResource(id = R.string.app_font),
                    description = state.preferences.appFont.label(),
                    icon = NextIcons.Font,
                    onClick = {
                        onAction(
                            AppearancePreferencesEvent.ShowDialog(
                                value = AppearancePreferenceDialog.Font,
                            ),
                        )
                    },
                    isLastItem = !supportsDynamicTheming(),
                )
                if (supportsDynamicTheming()) {
                    PreferenceSwitch(
                        title = stringResource(id = R.string.dynamic_theme),
                        description = stringResource(id = R.string.dynamic_theme_description),
                        icon = NextIcons.Appearance,
                        isChecked = state.preferences.useDynamicColors,
                        onClick = { onAction(AppearancePreferencesEvent.ToggleUseDynamicColors) },
                        isLastItem = true,
                    )
                }
            }
        }

        state.showDialog?.let { showDialog ->
            when (showDialog) {
                AppearancePreferenceDialog.Theme -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.app_theme),
                        onDismissClick = {
                            onAction(AppearancePreferencesEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(ThemeConfig.entries.toTypedArray()) {
                            RadioTextButton(
                                text = it.name(),
                                selected = (it == state.preferences.themeConfig),
                                onClick = {
                                    onAction(
                                        AppearancePreferencesEvent.UpdateThemeConfig(
                                            themeConfig = it,
                                        ),
                                    )
                                    onAction(AppearancePreferencesEvent.ShowDialog(value = null))
                                },
                            )
                        }
                    }
                }

                AppearancePreferenceDialog.Language -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.language),
                        onDismissClick = {
                            onAction(AppearancePreferencesEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(AppLanguageOption.entries.toTypedArray()) { option ->
                            RadioTextButton(
                                text = stringResource(id = option.labelRes),
                                selected = (option == currentLanguage),
                                onClick = {
                                    onAction(AppearancePreferencesEvent.ShowDialog(value = null))
                                    applyAppLanguage(option)
                                },
                            )
                        }
                    }
                }

                AppearancePreferenceDialog.Font -> {
                    OptionsDialog(
                        text = stringResource(id = R.string.app_font),
                        onDismissClick = {
                            onAction(AppearancePreferencesEvent.ShowDialog(value = null))
                        },
                    ) {
                        items(AppFont.entries.toTypedArray()) { font ->
                            RadioTextButton(
                                text = font.label(),
                                selected = (font == state.preferences.appFont),
                                onClick = {
                                    onAction(
                                        AppearancePreferencesEvent.UpdateAppFont(
                                            appFont = font,
                                        ),
                                    )
                                    onAction(AppearancePreferencesEvent.ShowDialog(value = null))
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
private fun AppearancePreferencesScreenPreview() {
    NextPlayerTheme {
        AppearancePreferencesScreenContent(
            state = AppearancePreferencesUiState(),
            onAction = {},
        )
    }
}

package dev.anilbeesetti.nextplayer.settings.screens.general

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.CancelButton
import dev.anilbeesetti.nextplayer.core.ui.components.ClickablePreferenceItem
import dev.anilbeesetti.nextplayer.core.ui.components.ListSectionTitle
import dev.anilbeesetti.nextplayer.core.ui.components.NextDialog
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.playbackScreenInsets
import dev.anilbeesetti.nextplayer.core.ui.components.rememberTvListFocusRequester
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusDown
import dev.anilbeesetti.nextplayer.core.ui.components.tvListFocus
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun GeneralPreferencesScreen(viewModel: GeneralPreferencesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    GeneralPreferencesScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
private fun GeneralPreferencesScreenContent(
    state: GeneralPreferencesUiState,
    onAction: (GeneralPreferencesUiEvent) -> Unit,
) {
    var includeNetworkConnections by rememberSaveable { mutableStateOf(false) }
    val exportDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.let {
            onAction(
                GeneralPreferencesUiEvent.ExportSettings(
                    it,
                    includeNetworkConnections,
                ),
            )
        }
    }
    val importDocument =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { onAction(GeneralPreferencesUiEvent.PrepareImport(it)) }
        }
    val listFocusRequester = rememberTvListFocusRequester()
    Scaffold(
        contentWindowInsets = playbackScreenInsets(),
        topBar = {
            NextTopAppBar(
                title = stringResource(id = R.string.general_name),
                navigationIcon = {
                    FilledTonalIconButton(
                        onClick = {
                            onAction(GeneralPreferencesUiEvent.NavigateUp)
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
            if (state.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            ListSectionTitle(text = stringResource(id = R.string.user_data))
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                ClickablePreferenceItem(
                    title = stringResource(R.string.settings_export),
                    description = stringResource(R.string.settings_export_description),
                    icon = NextIcons.ArrowUpward,
                    enabled = !state.isBusy,
                    onClick = {
                        includeNetworkConnections = false
                        onAction(
                            GeneralPreferencesUiEvent.ShowDialog(
                                GeneralPreferencesDialog.ExportSettingsDialog,
                            ),
                        )
                    },
                    isFirstItem = true,
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.settings_import),
                    description = stringResource(R.string.settings_import_description),
                    icon = NextIcons.ArrowDownward,
                    enabled = !state.isBusy,
                    onClick = {
                        importDocument.launch(
                            arrayOf(
                                "application/json",
                                "text/plain",
                                "application/octet-stream",
                            ),
                        )
                    },
                )
                val backupContext = androidx.compose.ui.platform.LocalContext.current
                val backupScope = androidx.compose.runtime.rememberCoroutineScope()
                val mediaRepository:
                    dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository =
                    org.koin.compose.koinInject()
                val playlistRepository:
                    dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository =
                    org.koin.compose.koinInject()
                val exportDataBackup = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/json"),
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    backupScope.launch {
                        val result = dev.anilbeesetti.nextplayer.settings.backup.MoshaghelDataBackup
                            .exportToUri(
                                context = backupContext,
                                uri = uri,
                                mediaRepository = mediaRepository,
                                playlistRepository = playlistRepository,
                            )
                        val msgRes = if (result.isSuccess) {
                            R.string.data_backup_export_success
                        } else {
                            R.string.data_backup_export_failed
                        }
                        Toast.makeText(
                            backupContext,
                            backupContext.getString(msgRes),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                val importDataBackup = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    backupScope.launch {
                        val result = dev.anilbeesetti.nextplayer.settings.backup.MoshaghelDataBackup
                            .importFromUri(
                                context = backupContext,
                                uri = uri,
                                mediaRepository = mediaRepository,
                                playlistRepository = playlistRepository,
                            )
                        val msgRes = if (result.isSuccess) {
                            R.string.data_backup_import_success
                        } else {
                            R.string.data_backup_import_failed
                        }
                        Toast.makeText(
                            backupContext,
                            backupContext.getString(msgRes),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                ClickablePreferenceItem(
                    title = stringResource(R.string.data_backup_export),
                    description = stringResource(R.string.data_backup_export_desc),
                    icon = NextIcons.ArrowUpward,
                    enabled = !state.isBusy,
                    onClick = {
                        val timestamp = SimpleDateFormat(
                            "yyyyMMdd-HHmmss",
                            Locale.ROOT,
                        ).format(Date())
                        exportDataBackup.launch("Moshaghel_backup_$timestamp.json")
                    },
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.ytdlp_update_title),
                    description = stringResource(R.string.ytdlp_update_desc),
                    icon = NextIcons.Update,
                    enabled = !state.isBusy,
                    onClick = {
                        backupScope.launch {
                            val status = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val helper = Class.forName(
                                        "dev.anilbeesetti.nextplayer.feature.social.YtDlpHelper",
                                    )
                                    val instance = helper.getField("INSTANCE").get(null)
                                    val method = helper.getMethod(
                                        "updateEngine",
                                        android.content.Context::class.java,
                                    )
                                    method.invoke(instance, backupContext)
                                }
                            }
                            Toast.makeText(
                                backupContext,
                                backupContext.getString(
                                    if (status.isSuccess) {
                                        R.string.ytdlp_update_done
                                    } else {
                                        R.string.ytdlp_update_failed
                                    },
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.storage_cleaner_title),
                    description = stringResource(R.string.storage_cleaner_desc),
                    icon = NextIcons.DeleteSweep,
                    enabled = !state.isBusy,
                    onClick = {
                        backupScope.launch {
                            val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                dev.anilbeesetti.nextplayer.core.common.storage
                                    .MoshaghelStorageCleaner.scan(backupContext)
                            }
                            if (items.isEmpty()) {
                                Toast.makeText(
                                    backupContext,
                                    backupContext.getString(R.string.storage_cleaner_clean),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                val reclaimed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    dev.anilbeesetti.nextplayer.core.common.storage
                                        .MoshaghelStorageCleaner.deleteItems(items)
                                }
                                val formatted = android.text.format.Formatter
                                    .formatShortFileSize(backupContext, reclaimed)
                                Toast.makeText(
                                    backupContext,
                                    backupContext.getString(R.string.storage_cleaner_done, items.size, formatted),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )
                val cloudSyncLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree(),
                ) { uri ->
                    if (uri != null) {
                        runCatching {
                            backupContext.contentResolver.takePersistableUriPermission(
                                uri,
                                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        }
                        dev.anilbeesetti.nextplayer.core.common.CloudSyncPreferencesStore
                            .setFolderUri(backupContext, uri.toString())
                        Toast.makeText(
                            backupContext,
                            backupContext.getString(R.string.cloud_sync_connected),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                ClickablePreferenceItem(
                    title = stringResource(R.string.cloud_sync_title),
                    description = stringResource(R.string.cloud_sync_desc),
                    icon = NextIcons.Cloud,
                    enabled = !state.isBusy,
                    onClick = { cloudSyncLauncher.launch(null) },
                )
                run {
                    var showStats by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf(false)
                    }
                    ClickablePreferenceItem(
                        title = stringResource(R.string.watch_stats_title),
                        description = stringResource(R.string.watch_stats_desc),
                        icon = NextIcons.History,
                        enabled = !state.isBusy,
                        onClick = { showStats = true },
                    )
                    if (showStats) {
                        val summary = androidx.compose.runtime.remember {
                            dev.anilbeesetti.nextplayer.core.common.WatchTimeStatsStore
                                .loadSummary(backupContext)
                        }
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showStats = false },
                            title = { androidx.compose.material3.Text(text = stringResource(R.string.watch_stats_title)) },
                            text = {
                                androidx.compose.foundation.layout.Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    androidx.compose.material3.Text(
                                        text = "${stringResource(R.string.watch_stats_week)}: \u200E${dev.anilbeesetti.nextplayer.core.common.WatchTimeStatsStore.formatDuration(summary.weeklySeconds)}\u200E",
                                    )
                                    androidx.compose.material3.Text(
                                        text = "${stringResource(R.string.watch_stats_month)}: \u200E${dev.anilbeesetti.nextplayer.core.common.WatchTimeStatsStore.formatDuration(summary.monthlySeconds)}\u200E",
                                    )
                                    androidx.compose.material3.Text(
                                        text = "${stringResource(R.string.watch_stats_top_speed)}: \u200E${summary.mostUsedSpeed}\u200E",
                                    )
                                    if (summary.topFolders.isNotEmpty()) {
                                        androidx.compose.material3.Text(
                                            text = stringResource(R.string.watch_stats_top_folders),
                                        )
                                        summary.topFolders.forEach { (name, sec) ->
                                            androidx.compose.material3.Text(
                                                text = "• $name — \u200E${dev.anilbeesetti.nextplayer.core.common.WatchTimeStatsStore.formatDuration(sec)}\u200E",
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = { showStats = false }) {
                                    androidx.compose.material3.Text(text = stringResource(R.string.close))
                                }
                            },
                        )
                    }
                }
                ClickablePreferenceItem(
                    title = stringResource(R.string.data_backup_import),
                    description = stringResource(R.string.data_backup_import_desc),
                    icon = NextIcons.ArrowDownward,
                    enabled = !state.isBusy,
                    onClick = {
                        importDataBackup.launch(
                            arrayOf(
                                "application/json",
                                "text/plain",
                                "application/octet-stream",
                            ),
                        )
                    },
                )
                ClickablePreferenceItem(
                    title = stringResource(R.string.delete_thumbnail_cache),
                    description = stringResource(R.string.delete_thumbnail_cache_description),
                    icon = NextIcons.DeleteSweep,
                    enabled = !state.isBusy,
                    onClick = {
                        onAction(
                            GeneralPreferencesUiEvent.ShowDialog(
                                value = GeneralPreferencesDialog.ClearThumbnailCacheDialog,
                            ),
                        )
                    },
                )
                var showCacheBreakdown by remember { mutableStateOf(false) }
                ClickablePreferenceItem(
                    title = stringResource(R.string.cache_breakdown_title),
                    description = stringResource(R.string.cache_breakdown_desc),
                    icon = NextIcons.Delete,
                    enabled = !state.isBusy,
                    onClick = { showCacheBreakdown = true },
                )
                if (showCacheBreakdown) {
                    dev.anilbeesetti.nextplayer.settings.backup.CacheBreakdownDialog(
                        onDismiss = { showCacheBreakdown = false },
                    )
                }
                ClickablePreferenceItem(
                    title = stringResource(R.string.reset_settings),
                    description = stringResource(R.string.reset_settings_description),
                    icon = NextIcons.History,
                    enabled = !state.isBusy,
                    onClick = {
                        onAction(
                            GeneralPreferencesUiEvent.ShowDialog(
                                value = GeneralPreferencesDialog.ResetSettingsDialog,
                            ),
                        )
                    },
                    isLastItem = true,
                )
            }
        }

        state.showDialog?.let { dialog ->
            when (dialog) {
                GeneralPreferencesDialog.ExportSettingsDialog -> ExportSettingsDialog(
                    includeNetworkConnections = includeNetworkConnections,
                    onIncludeNetworkConnectionsChanged = { includeNetworkConnections = it },
                    onDismiss = { onAction(GeneralPreferencesUiEvent.ShowDialog(null)) },
                    onConfirm = {
                        onAction(GeneralPreferencesUiEvent.ShowDialog(null))
                        val timestamp = SimpleDateFormat(
                            "yyyyMMdd-HHmmss-SSS",
                            Locale.ROOT,
                        ).format(Date())
                        exportDocument.launch("moshaghel-settings-$timestamp.json")
                    },
                )

                GeneralPreferencesDialog.ImportSettingsDialog -> ImportSettingsDialog(
                    onConfirm = { onAction(GeneralPreferencesUiEvent.ImportSettings) },
                    onDismiss = { onAction(GeneralPreferencesUiEvent.ShowDialog(null)) },
                )

                GeneralPreferencesDialog.ClearThumbnailCacheDialog -> {
                    NextDialog(
                        onDismissRequest = {
                            onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                        },
                        title = {
                            Text(
                                text = stringResource(R.string.delete_thumbnail_cache),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    onAction(GeneralPreferencesUiEvent.ClearThumbnailCache)
                                    onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                                },
                            ) { Text(text = stringResource(R.string.delete)) }
                        },
                        dismissButton = {
                            CancelButton(onClick = {
                                onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                            })
                        },
                        content = {
                            Text(
                                text = stringResource(R.string.delete_thumbnail_cache_confirmation),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        },
                    )
                }

                GeneralPreferencesDialog.ResetSettingsDialog -> {
                    NextDialog(
                        onDismissRequest = {
                            onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                        },
                        title = {
                            Text(
                                text = stringResource(R.string.reset_settings),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    onAction(GeneralPreferencesUiEvent.ResetSettings)
                                    onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                                },
                            ) { Text(text = stringResource(R.string.reset)) }
                        },
                        dismissButton = {
                            CancelButton(onClick = {
                                onAction(GeneralPreferencesUiEvent.ShowDialog(value = null))
                            })
                        },
                        content = {
                            Text(
                                text = stringResource(R.string.reset_settings_confirmation),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        },
                    )
                }
            }
        }
    }
}

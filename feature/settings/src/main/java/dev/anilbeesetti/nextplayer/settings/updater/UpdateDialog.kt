package dev.anilbeesetti.nextplayer.settings.updater

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import kotlinx.coroutines.launch

private sealed interface UpdateDialogState {
    data object Idle : UpdateDialogState
    data class Downloading(val progress: DownloadProgress) : UpdateDialogState
    data class ReadyToInstall(val apkFile: File) : UpdateDialogState
    data class Failed(val isChecksumMismatch: Boolean = false) : UpdateDialogState
}

@Composable
fun UpdateAvailableDialog(
    update: AvailableUpdate,
    onDismiss: () -> Unit,
    currentVersion: String? = null,
    onSkipVersion: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installedVersion = remember(
        context,
        currentVersion,
    ) {
        currentVersion ?: GitHubAppUpdater.getCurrentVersionName(context)
    }
    var dialogState by remember(update) {
        mutableStateOf<UpdateDialogState>(UpdateDialogState.Idle)
    }

    LaunchedEffect(update) {
        val cachedApk = GitHubAppUpdater.findValidCachedApk(
            context = context,
            asset = update.apkAsset,
            checksumAsset = update.checksumAsset,
        )
        if (cachedApk != null) {
            dialogState = UpdateDialogState.ReadyToInstall(apkFile = cachedApk)
        }
    }

    fun launchInstaller(apkFile: File) {
        if (!GitHubAppUpdater.canRequestPackageInstalls(context)) {
            Toast.makeText(
                context,
                context.getString(R.string.install_permission_required),
                Toast.LENGTH_LONG,
            ).show()
            GitHubAppUpdater.openInstallPermissionSettings(context)
            return
        }
        GitHubAppUpdater.installApk(
            context = context,
            apkFile = apkFile,
        )
    }

    fun startDownload() {
        dialogState = UpdateDialogState.Downloading(
            progress = DownloadProgress(
                bytesDownloaded = 0L,
                totalBytes = update.apkAsset.size,
            ),
        )
        scope.launch {
            val result = GitHubAppUpdater.downloadApk(
                context = context,
                asset = update.apkAsset,
                checksumAsset = update.checksumAsset,
                onProgress = { progress ->
                    dialogState = UpdateDialogState.Downloading(progress = progress)
                },
            )
            result.onSuccess { apkFile ->
                dialogState = UpdateDialogState.ReadyToInstall(apkFile = apkFile)
                launchInstaller(apkFile)
            }.onFailure { error ->
                dialogState = UpdateDialogState.Failed(
                    isChecksumMismatch = error is ChecksumMismatchException,
                )
            }
        }
    }

    val releaseNotes = update.release.body
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: stringResource(id = R.string.update_release_notes_empty)

    AlertDialog(
        onDismissRequest = {
            if (dialogState !is UpdateDialogState.Downloading) {
                onDismiss()
            }
        },
        title = {
            Text(
                text = stringResource(
                    id = R.string.update_available_title,
                    update.release.tagName,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (installedVersion.isNotBlank()) {
                    Text(
                        text = stringResource(
                            id = R.string.update_version_comparison,
                            installedVersion,
                            update.release.tagName,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Text(
                    text = releaseNotes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                )

                when (val state = dialogState) {
                    is UpdateDialogState.Downloading -> {
                        val fraction = state.progress.fraction
                        if (fraction != null) {
                            val percent = (fraction * 100).toInt().coerceIn(
                                0,
                                100,
                            )
                            Text(
                                text = stringResource(
                                    id = R.string.downloading_update,
                                    percent,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    id = R.string.downloading_update_indeterminate,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }

                    is UpdateDialogState.Failed -> {
                        Text(
                            text = stringResource(
                                id = if (state.isChecksumMismatch) {
                                    R.string.update_checksum_failed
                                } else {
                                    R.string.download_failed
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    is UpdateDialogState.ReadyToInstall -> {
                        if (!GitHubAppUpdater.canRequestPackageInstalls(context)) {
                            Text(
                                text = stringResource(id = R.string.install_permission_required),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    UpdateDialogState.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (val state = dialogState) {
                UpdateDialogState.Idle -> {
                    Button(onClick = ::startDownload) {
                        Text(text = stringResource(id = R.string.download_and_install))
                    }
                }

                is UpdateDialogState.Downloading -> {
                    Button(
                        onClick = {},
                        enabled = false,
                    ) {
                        Text(text = stringResource(id = R.string.download_and_install))
                    }
                }

                is UpdateDialogState.ReadyToInstall -> {
                    Button(onClick = { launchInstaller(state.apkFile) }) {
                        Text(text = stringResource(id = R.string.install))
                    }
                }

                is UpdateDialogState.Failed -> {
                    Button(onClick = ::startDownload) {
                        Text(text = stringResource(id = R.string.retry))
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        GitHubAppUpdater.setSkippedUpdateTag(
                            context = context,
                            tagName = update.release.tagName,
                        )
                        if (onSkipVersion != null) {
                            onSkipVersion()
                        } else {
                            onDismiss()
                        }
                    },
                    enabled = dialogState !is UpdateDialogState.Downloading,
                ) {
                    Text(text = stringResource(id = R.string.skip_version))
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = dialogState !is UpdateDialogState.Downloading,
                ) {
                    Text(text = stringResource(id = R.string.later))
                }
            }
        },
    )
}

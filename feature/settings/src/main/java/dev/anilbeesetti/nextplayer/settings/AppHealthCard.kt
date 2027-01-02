package dev.anilbeesetti.nextplayer.settings

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.TabVisibilityStore
import dev.anilbeesetti.nextplayer.settings.backup.CacheBreakdownHelper
import dev.anilbeesetti.nextplayer.settings.updater.GitHubAppUpdater

@Composable
fun AppHealthCard(
    onOpenCacheCleanup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val version = remember { GitHubAppUpdater.getCurrentVersionName(context) }
    val totalCacheBytes = remember {
        CacheBreakdownHelper.loadCategories(context).sumOf { it.sizeBytes }
    }
    val batteryExempt = remember { isIgnoringBatteryOptimizations(context) }
    val abi = remember { Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a" }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.app_health_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            HealthRow(
                label = stringResource(R.string.app_health_version),
                value = "v$version",
            )
            HealthRow(
                label = stringResource(R.string.app_health_abi),
                value = "$abi • R8",
            )
            HealthRow(
                label = stringResource(R.string.app_health_battery),
                value = stringResource(
                    if (batteryExempt) {
                        R.string.app_health_battery_ok
                    } else {
                        R.string.app_health_battery_warn
                    },
                ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.app_health_cache,
                        Formatter.formatShortFileSize(
                            context,
                            totalCacheBytes,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenCacheCleanup) {
                    Text(text = stringResource(R.string.cache_breakdown_title))
                }
            }
        }
    }
}

@Composable
private fun HealthRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun TabCustomizerDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var visibility by remember { mutableStateOf(TabVisibilityStore.current(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tab_customizer_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.tab_customizer_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TabToggleRow(
                    label = stringResource(R.string.playlists),
                    checked = visibility.showPlaylists,
                    onCheckedChange = {
                        visibility = visibility.copy(showPlaylists = it)
                        TabVisibilityStore.save(
                            context = context,
                            visibility = visibility,
                        )
                    },
                )
                TabToggleRow(
                    label = stringResource(R.string.network),
                    checked = visibility.showNetwork,
                    onCheckedChange = {
                        visibility = visibility.copy(showNetwork = it)
                        TabVisibilityStore.save(
                            context = context,
                            visibility = visibility,
                        )
                    },
                )
                TabToggleRow(
                    label = stringResource(R.string.capture_tab),
                    checked = visibility.showCapture,
                    onCheckedChange = {
                        visibility = visibility.copy(showCapture = it)
                        TabVisibilityStore.save(
                            context = context,
                            visibility = visibility,
                        )
                    },
                )
                TabToggleRow(
                    label = stringResource(R.string.more),
                    checked = visibility.showMore,
                    onCheckedChange = {
                        visibility = visibility.copy(showMore = it)
                        TabVisibilityStore.save(
                            context = context,
                            visibility = visibility,
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
private fun TabToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
        )
        dev.anilbeesetti.nextplayer.core.ui.components.NextSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

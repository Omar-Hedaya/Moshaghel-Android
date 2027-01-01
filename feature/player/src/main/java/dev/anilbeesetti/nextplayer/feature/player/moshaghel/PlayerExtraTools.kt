package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import dev.anilbeesetti.nextplayer.core.ui.R

data class SkipOffsets(
    val introSeconds: Int = 0,
    val outroSeconds: Int = 0,
)

object SkipOffsetsStore {
    private const val PREFS_NAME = "moshaghel_skip_offsets"

    fun load(
        context: Context,
        folderKey: String,
    ): SkipOffsets {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return SkipOffsets(
            introSeconds = prefs.getInt(
                "${folderKey}_intro",
                0,
            ),
            outroSeconds = prefs.getInt(
                "${folderKey}_outro",
                0,
            ),
        )
    }

    fun save(
        context: Context,
        folderKey: String,
        offsets: SkipOffsets,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit()
            .putInt(
                "${folderKey}_intro",
                offsets.introSeconds.coerceAtLeast(0),
            )
            .putInt(
                "${folderKey}_outro",
                offsets.outroSeconds.coerceAtLeast(0),
            )
            .apply()
    }
}

object AudioPreferenceStore {
    private const val PREFS_NAME = "moshaghel_audio_prefs"

    fun saveTrackIndex(
        context: Context,
        mediaKey: String,
        trackIndex: Int,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit()
            .putInt(
                mediaKey,
                trackIndex,
            )
            .apply()
    }

    fun loadTrackIndex(
        context: Context,
        mediaKey: String,
    ): Int? {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return if (prefs.contains(mediaKey)) {
            prefs.getInt(
                mediaKey,
                0,
            )
        } else {
            null
        }
    }
}

data class WatchStatsSnapshot(
    val totalWatchSeconds: Long = 0L,
    val completedVideos: Int = 0,
    val hwSeconds: Long = 0L,
    val hwPlusSeconds: Long = 0L,
    val swSeconds: Long = 0L,
)

object WatchStatsStore {
    private const val PREFS_NAME = "moshaghel_watch_stats"
    private const val KEY_TOTAL = "total_seconds"
    private const val KEY_COMPLETED = "completed_videos"
    private const val KEY_HW = "hw_seconds"
    private const val KEY_HW_PLUS = "hw_plus_seconds"
    private const val KEY_SW = "sw_seconds"

    fun load(context: Context): WatchStatsSnapshot {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return WatchStatsSnapshot(
            totalWatchSeconds = prefs.getLong(
                KEY_TOTAL,
                0L,
            ),
            completedVideos = prefs.getInt(
                KEY_COMPLETED,
                0,
            ),
            hwSeconds = prefs.getLong(
                KEY_HW,
                0L,
            ),
            hwPlusSeconds = prefs.getLong(
                KEY_HW_PLUS,
                0L,
            ),
            swSeconds = prefs.getLong(
                KEY_SW,
                0L,
            ),
        )
    }

    fun addSecond(
        context: Context,
        decoderLabel: String,
    ) {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val editor = prefs.edit()
            .putLong(
                KEY_TOTAL,
                prefs.getLong(
                    KEY_TOTAL,
                    0L,
                ) + 1L,
            )
        when (decoderLabel) {
            "HW+" -> editor.putLong(
                KEY_HW_PLUS,
                prefs.getLong(
                    KEY_HW_PLUS,
                    0L,
                ) + 1L,
            )

            "SW" -> editor.putLong(
                KEY_SW,
                prefs.getLong(
                    KEY_SW,
                    0L,
                ) + 1L,
            )

            else -> editor.putLong(
                KEY_HW,
                prefs.getLong(
                    KEY_HW,
                    0L,
                ) + 1L,
            )
        }
        editor.apply()
    }

    fun incrementCompleted(context: Context) {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        prefs.edit()
            .putInt(
                KEY_COMPLETED,
                prefs.getInt(
                    KEY_COMPLETED,
                    0,
                ) + 1,
            )
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit().clear().apply()
    }
}

object TimestampShareHelper {
    fun shareCurrentTimestamp(
        context: Context,
        title: String,
        positionMs: Long,
    ) {
        val formattedTime = formatTimestamp(positionMs)
        val text = if (title.isNotBlank()) {
            "$title @ $formattedTime"
        } else {
            formattedTime
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(
                "timestamp",
                text,
            ),
        )
        Toast.makeText(
            context,
            context.getString(
                R.string.timestamp_copied,
                formattedTime,
            ),
            Toast.LENGTH_SHORT,
        ).show()

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                text,
            )
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    shareIntent,
                    context.getString(R.string.share_timestamp),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

@Composable
fun SmartScreenLockOverlay(
    onUnlock: () -> Unit,
) {
    BackHandler(enabled = true) {
        // Absorb accidental Back presses while locked.
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
            ),
    ) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 40.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = 0.72f),
            tonalElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .clickable(onClick = onUnlock)
                    .padding(
                        horizontal = 20.dp,
                        vertical = 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = stringResource(R.string.smart_screen_unlock),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.smart_screen_unlock),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
fun SkipOffsetsDialog(
    initialOffsets: SkipOffsets,
    onSave: (SkipOffsets) -> Unit,
    onDismiss: () -> Unit,
) {
    var introText by remember { mutableStateOf(initialOffsets.introSeconds.toString()) }
    var outroText by remember { mutableStateOf(initialOffsets.outroSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.skip_offsets))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = introText,
                    onValueChange = { value -> introText = value.filter { it.isDigit() }.take(4) },
                    label = { Text(text = stringResource(R.string.skip_intro_seconds)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = outroText,
                    onValueChange = { value -> outroText = value.filter { it.isDigit() }.take(4) },
                    label = { Text(text = stringResource(R.string.skip_outro_seconds)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        SkipOffsets(
                            introSeconds = introText.toIntOrNull() ?: 0,
                            outroSeconds = outroText.toIntOrNull() ?: 0,
                        ),
                    )
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
fun WatchStatsDialog(
    stats: WatchStatsSnapshot,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val totalDecoderSeconds = (stats.hwSeconds + stats.hwPlusSeconds + stats.swSeconds)
        .coerceAtLeast(1L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.watch_stats))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatRow(
                    label = stringResource(R.string.watch_stats_total_time),
                    value = formatCountdown(stats.totalWatchSeconds),
                )
                StatRow(
                    label = stringResource(R.string.watch_stats_completed),
                    value = stats.completedVideos.toString(),
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = stringResource(R.string.watch_stats_decoders),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                DecoderStatBar(
                    label = "HW",
                    seconds = stats.hwSeconds,
                    totalSeconds = totalDecoderSeconds,
                )
                DecoderStatBar(
                    label = "HW+",
                    seconds = stats.hwPlusSeconds,
                    totalSeconds = totalDecoderSeconds,
                )
                DecoderStatBar(
                    label = "SW",
                    seconds = stats.swSeconds,
                    totalSeconds = totalDecoderSeconds,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
        dismissButton = {
            TextButton(onClick = onReset) {
                Text(text = stringResource(R.string.watch_stats_reset))
            }
        },
    )
}

@Composable
private fun StatRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun DecoderStatBar(
    label: String,
    seconds: Long,
    totalSeconds: Long,
) {
    val fraction = (seconds.toFloat() / totalSeconds.toFloat()).coerceIn(
        0f,
        1f,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StatRow(
            label = label,
            value = formatCountdown(seconds),
        )
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun AudioQuickSwitchDialog(
    player: Player,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val audioGroups = remember(player.currentTracks) {
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.audio_quick_switch))
        },
        text = {
            if (audioGroups.isEmpty()) {
                Text(text = stringResource(R.string.tech_info_unavailable))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(audioGroups.indices.toList()) { index ->
                        val group = audioGroups[index]
                        val format = group.getTrackFormat(0)
                        val label = listOfNotNull(
                            format.label?.takeIf { it.isNotBlank() },
                            format.language?.takeIf { it.isNotBlank() },
                            "Track ${index + 1}",
                        ).first()
                        val selected = group.isSelected
                        FilledTonalButton(
                            onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(
                                        TrackSelectionOverride(
                                            group.mediaTrackGroup,
                                            0,
                                        ),
                                    )
                                    .build()
                                onSelectTrack(index)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (selected) "✓ $label" else label,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

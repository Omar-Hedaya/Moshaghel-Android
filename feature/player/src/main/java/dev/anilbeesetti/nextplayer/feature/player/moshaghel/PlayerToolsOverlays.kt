package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R

private val SLEEP_PRESET_MINUTES = listOf(
    15,
    30,
    45,
    60,
)

@Composable
fun SleepTimerDialog(
    currentMode: SleepTimerMode,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfVideo: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onSelectEndOfChapter: (() -> Unit)? = null,
) {
    var customMinutesText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.sleep_timer))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (currentMode != SleepTimerMode.Off) {
                    val statusText = when (currentMode) {
                        is SleepTimerMode.Countdown -> stringResource(
                            R.string.sleep_timer_active,
                            formatCountdown(currentMode.remainingSeconds),
                        )

                        SleepTimerMode.EndOfVideo -> stringResource(R.string.sleep_timer_end_short)

                        SleepTimerMode.EndOfChapter -> stringResource(
                            R.string.sleep_timer_end_chapter,
                        )

                        SleepTimerMode.Off -> ""
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SLEEP_PRESET_MINUTES.take(2).forEach { minutes ->
                        FilledTonalButton(
                            onClick = {
                                onSelectMinutes(minutes)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.sleep_timer_minutes,
                                    minutes,
                                ),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SLEEP_PRESET_MINUTES.drop(2).forEach { minutes ->
                        FilledTonalButton(
                            onClick = {
                                onSelectMinutes(minutes)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.sleep_timer_minutes,
                                    minutes,
                                ),
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onSelectEndOfVideo()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.sleep_timer_end_of_video))
                }
                if (onSelectEndOfChapter != null) {
                    FilledTonalButton(
                        onClick = {
                            onSelectEndOfChapter()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.sleep_timer_end_chapter))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { value ->
                            customMinutesText = value.filter { it.isDigit() }.take(3)
                        },
                        label = {
                            Text(text = stringResource(R.string.sleep_timer_custom))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = (customMinutesText.toIntOrNull() ?: 0) > 0,
                        onClick = {
                            val minutes = customMinutesText.toIntOrNull() ?: return@Button
                            if (minutes > 0) {
                                onSelectMinutes(minutes)
                                onDismiss()
                            }
                        },
                    ) {
                        Text(text = stringResource(R.string.sleep_timer_set))
                    }
                }
            }
        },
        confirmButton = {
            if (currentMode != SleepTimerMode.Off) {
                TextButton(
                    onClick = {
                        onClear()
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.sleep_timer_off))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
fun AbLoopDialog(
    points: AbLoopPoints,
    currentPositionMs: Long,
    onSetA: (Long) -> Unit,
    onSetB: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val pointAText = points.pointAMs?.let { formatTimestamp(it) } ?: "--:--"
    val pointBText = points.pointBMs?.let { formatTimestamp(it) } ?: "--:--"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.ab_loop))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.ab_loop_status,
                        pointAText,
                        pointBText,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onSetA(currentPositionMs) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.ab_loop_set_a))
                    }
                    Button(
                        onClick = {
                            val a = points.pointAMs
                            if (a == null || currentPositionMs <= a) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.ab_loop_invalid_b),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                onSetB(currentPositionMs)
                            }
                        },
                        enabled = points.pointAMs != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.ab_loop_set_b))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = points.pointAMs != null || points.pointBMs != null,
                onClick = {
                    onClear()
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.ab_loop_clear))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
fun BookmarksDialog(
    bookmarks: List<VideoBookmark>,
    currentPositionMs: Long,
    onAddBookmark: (String?) -> Unit,
    onJumpToBookmark: (Long) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDismiss: () -> Unit,
    onExport: (() -> Unit)? = null,
) {
    var titleInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.bookmarks))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { value -> titleInput = value.take(40) },
                    label = {
                        Text(text = stringResource(R.string.bookmark_title_hint))
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    onClick = {
                        onAddBookmark(titleInput.takeIf { it.isNotBlank() })
                        titleInput = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "${stringResource(R.string.add_bookmark)} " +
                            "(${formatTimestamp(currentPositionMs)})",
                    )
                }
                if (onExport != null && bookmarks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onExport,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.export_chapters_bookmarks))
                    }
                }

                if (bookmarks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.bookmark_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = bookmarks,
                            key = { "strip_${it.id}" },
                        ) { bookmark ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.clickable {
                                    onJumpToBookmark(bookmark.positionMs)
                                    onDismiss()
                                },
                            ) {
                                Column(
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 8.dp,
                                    ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = formatTimestamp(bookmark.positionMs),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = bookmark.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                    ) {
                        items(
                            items = bookmarks,
                            key = { it.id },
                        ) { bookmark ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToBookmark(bookmark.positionMs)
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bookmark.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatTimestamp(bookmark.positionMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(onClick = { onDeleteBookmark(bookmark.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(
                                            R.string.delete_bookmark,
                                        ),
                                    )
                                }
                            }
                            HorizontalDivider()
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

@Composable
fun AudioOnlyDimOverlay(
    title: String,
    isPlaying: Boolean,
    sleepTimerMode: SleepTimerMode,
    onTogglePlayPause: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (sleepTimerMode is SleepTimerMode.Countdown) {
                Text(
                    text = stringResource(
                        R.string.sleep_timer_active,
                        formatCountdown(sleepTimerMode.remainingSeconds),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                )
            } else if (sleepTimerMode is SleepTimerMode.EndOfVideo) {
                Text(
                    text = stringResource(R.string.sleep_timer_end_short),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                )
            }
            FilledTonalIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.audio_only_dim_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.45f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.audio_only_tap_to_wake),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.35f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun ScreenshotPreviewBanner(
    uri: Uri,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .padding(
                horizontal = 24.dp,
                vertical = 16.dp,
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 16.dp,
                vertical = 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.screenshot_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    onOpen()
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.screenshot_view))
            }
        }
    }
}

@Composable
fun TechInfoDialog(
    player: androidx.media3.common.Player,
    videoDecoderLabel: String,
    audioDecoderLabel: String,
    onDismiss: () -> Unit,
) {
    val unavailable = stringResource(R.string.tech_info_unavailable)
    val videoFormat = remember(player.currentTracks) {
        player.currentTracks.groups
            .firstOrNull {
                it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO && it.isSelected
            }
            ?.let { group ->
                (0 until group.length)
                    .firstOrNull { group.isTrackSelected(it) }
                    ?.let { group.getTrackFormat(it) }
            }
    }
    val audioFormat = remember(player.currentTracks) {
        player.currentTracks.groups
            .firstOrNull {
                it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO && it.isSelected
            }
            ?.let { group ->
                (0 until group.length)
                    .firstOrNull { group.isTrackSelected(it) }
                    ?.let { group.getTrackFormat(it) }
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.tech_info))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.tech_info_video),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_codec),
                    value = videoFormat?.codecs
                        ?: videoFormat?.sampleMimeType
                        ?: unavailable,
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_resolution),
                    value = if (
                        videoFormat != null &&
                        videoFormat.width > 0 &&
                        videoFormat.height > 0
                    ) {
                        "${videoFormat.width} × ${videoFormat.height}"
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_fps),
                    value = if (videoFormat != null && videoFormat.frameRate > 0f) {
                        String.format(
                            java.util.Locale.ROOT,
                            "%.2f",
                            videoFormat.frameRate,
                        )
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_bitrate),
                    value = if (videoFormat != null && videoFormat.bitrate > 0) {
                        "${videoFormat.bitrate / 1000} kbps"
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_decoder),
                    value = videoDecoderLabel,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = stringResource(R.string.tech_info_audio),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_codec),
                    value = audioFormat?.codecs
                        ?: audioFormat?.sampleMimeType
                        ?: unavailable,
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_channels),
                    value = if (audioFormat != null && audioFormat.channelCount > 0) {
                        "${audioFormat.channelCount}"
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_sample_rate),
                    value = if (audioFormat != null && audioFormat.sampleRate > 0) {
                        "${audioFormat.sampleRate} Hz"
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_bitrate),
                    value = if (audioFormat != null && audioFormat.bitrate > 0) {
                        "${audioFormat.bitrate / 1000} kbps"
                    } else {
                        unavailable
                    },
                )
                TechInfoRow(
                    label = stringResource(R.string.tech_info_decoder),
                    value = audioDecoderLabel,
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
private fun TechInfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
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

package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.provider.MediaStore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import org.json.JSONObject

// --- Feature 1: Cue Dwell Guard ---

object CueDwellGuard {
    private const val PREFS_NAME = "moshaghel_prefs"
    private const val KEY_MIN_MS = "cue_dwell_min_ms"
    const val DEFAULT_MIN_DWELL_MS = 1200L

    fun loadMinDwellMs(context: Context): Long = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getLong(
            KEY_MIN_MS,
            DEFAULT_MIN_DWELL_MS,
        )

    fun saveMinDwellMs(
        context: Context,
        minDwellMs: Long,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putLong(
                KEY_MIN_MS,
                minDwellMs.coerceAtLeast(0L),
            )
            .apply()
    }

    fun enforceMinimumDuration(
        startMs: Long,
        endMs: Long,
        minDwellMs: Long = DEFAULT_MIN_DWELL_MS,
    ): Long {
        if (minDwellMs <= 0L) return endMs
        val currentDuration = endMs - startMs
        return if (currentDuration < minDwellMs) {
            startMs + minDwellMs
        } else {
            endMs
        }
    }
}

// --- Feature 2: Pitch-Preserving Slow-Mo ---

@Composable
fun SlowMoPitchDialog(
    player: Player,
    onDismiss: () -> Unit,
) {
    val currentSpeed = player.playbackParameters.speed
    val presets = listOf(
        0.5f to "0.5x",
        0.75f to "0.75x",
        0.85f to "0.85x",
        1.0f to "1.0x",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.slow_mo_pitch))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.slow_mo_pitch_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presets.forEach { (speed, label) ->
                        FilterChip(
                            selected = kotlin.math.abs(currentSpeed - speed) < 0.01f,
                            onClick = {
                                player.playbackParameters = PlaybackParameters(
                                    speed,
                                    1.0f,
                                )
                                onDismiss()
                            },
                            label = { Text(text = label) },
                        )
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

// --- Feature 3: Lecture Slide Snap ---

object LectureSlideSnapHelper {
    private const val PREFS_NAME = "moshaghel_slide_snaps"

    fun getSnapCount(
        context: Context,
        mediaKey: String,
    ): Int = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getInt(
            mediaKey,
            0,
        )

    fun incrementSnapCount(
        context: Context,
        mediaKey: String,
    ): Int {
        val next = getSnapCount(
            context = context,
            mediaKey = mediaKey,
        ) + 1
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putInt(
                mediaKey,
                next,
            )
            .apply()
        return next
    }
}

// --- Feature 4: Cross-File Timestamp Jump ---

data class AlternateMediaFile(
    val fileName: String,
    val uri: Uri,
)

object CrossFileJumpHelper {
    private val VIDEO_EXTENSIONS = setOf(
        "mp4",
        "mkv",
        "webm",
        "avi",
        "mov",
        "m4v",
        "ts",
    )
    private val TAG_NOISE_REGEX = Regex(
        """(?i)\b(480p|720p|1080p|2160p|4k|x264|x265|h264|h265|hevc|av1|aac|ac3|web[\s._-]?dl|bluray|hdrip|remux)\b""",
    )

    fun normalizeStem(fileName: String): String = fileName
        .substringBeforeLast('.')
        .replace(
            Regex("""[._\-\[\]()]+"""),
            " ",
        )
        .replace(
            TAG_NOISE_REGEX,
            " ",
        )
        .replace(
            Regex("""\s+"""),
            " ",
        )
        .trim()
        .lowercase()

    fun findAlternates(
        context: Context,
        currentUri: Uri?,
    ): List<AlternateMediaFile> {
        currentUri ?: return emptyList()
        val path = resolvePath(
            context = context,
            uri = currentUri,
        ) ?: return emptyList()
        val currentFile = File(path)
        val parent = currentFile.parentFile ?: return emptyList()
        val siblings = parent.listFiles() ?: return emptyList()
        val targetStem = normalizeStem(currentFile.name)
        if (targetStem.isEmpty()) return emptyList()

        return siblings.filter { candidate ->
            candidate.isFile &&
                candidate.absolutePath != currentFile.absolutePath &&
                candidate.extension.lowercase() in VIDEO_EXTENSIONS &&
                normalizeStem(candidate.name) == targetStem
        }.map { file ->
            AlternateMediaFile(
                fileName = file.name,
                uri = Uri.fromFile(file),
            )
        }
    }

    private fun resolvePath(
        context: Context,
        uri: Uri,
    ): String? {
        if (uri.scheme == "file") return uri.path
        if (uri.scheme != "content") return null
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}

@Composable
fun CrossFileJumpDialog(
    player: Player,
    currentUri: Uri?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val currentPos = player.currentPosition.coerceAtLeast(0L)
    val alternates = remember(currentUri) {
        CrossFileJumpHelper.findAlternates(
            context = context,
            currentUri = currentUri,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.cross_file_jump))
        },
        text = {
            if (alternates.isEmpty()) {
                Text(
                    text = stringResource(R.string.cross_file_jump_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = alternates,
                        key = { it.uri.toString() },
                    ) { alt ->
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val item = MediaItem.Builder()
                                    .setUri(alt.uri)
                                    .build()
                                player.setMediaItem(
                                    item,
                                    currentPos,
                                )
                                player.prepare()
                                player.play()
                                onDismiss()
                            },
                        ) {
                            Text(
                                text = "${alt.fileName} (${formatTimestamp(currentPos)})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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

// --- Feature 6: Crop & Zoom Memory ---

data class CropZoomFrame(
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
)

object CropZoomMemoryStore {
    private const val PREFS_NAME = "moshaghel_crop_zoom"

    fun load(
        context: Context,
        mediaKey: String,
    ): CropZoomFrame {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            mediaKey,
            null,
        ) ?: return CropZoomFrame()
        return runCatching {
            val obj = JSONObject(raw)
            CropZoomFrame(
                scale = obj.optDouble(
                    "scale",
                    1.0,
                ).toFloat().coerceIn(
                    1f,
                    3f,
                ),
                panX = obj.optDouble(
                    "panX",
                    0.0,
                ).toFloat().coerceIn(
                    -1f,
                    1f,
                ),
                panY = obj.optDouble(
                    "panY",
                    0.0,
                ).toFloat().coerceIn(
                    -1f,
                    1f,
                ),
            )
        }.getOrDefault(CropZoomFrame())
    }

    fun save(
        context: Context,
        mediaKey: String,
        frame: CropZoomFrame,
    ) {
        val obj = JSONObject().apply {
            put(
                "scale",
                frame.scale.toDouble(),
            )
            put(
                "panX",
                frame.panX.toDouble(),
            )
            put(
                "panY",
                frame.panY.toDouble(),
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                mediaKey,
                obj.toString(),
            )
            .apply()
    }
}

@Composable
fun CropZoomDialog(
    initialFrame: CropZoomFrame,
    onSave: (CropZoomFrame) -> Unit,
    onDismiss: () -> Unit,
) {
    var scale by remember(initialFrame) { mutableFloatStateOf(initialFrame.scale) }
    var panX by remember(initialFrame) { mutableFloatStateOf(initialFrame.panX) }
    var panY by remember(initialFrame) { mutableFloatStateOf(initialFrame.panY) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.crop_zoom_memory))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.crop_zoom_scale,
                        (scale * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = scale,
                    onValueChange = { scale = it },
                    valueRange = 1f..3f,
                )
                Text(
                    text = stringResource(
                        R.string.crop_zoom_pan_x,
                        (panX * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = panX,
                    onValueChange = { panX = it },
                    valueRange = -1f..1f,
                )
                Text(
                    text = stringResource(
                        R.string.crop_zoom_pan_y,
                        (panY * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = panY,
                    onValueChange = { panY = it },
                    valueRange = -1f..1f,
                )
                TextButton(
                    onClick = {
                        scale = 1f
                        panX = 0f
                        panY = 0f
                    },
                ) {
                    Text(text = stringResource(R.string.watch_stats_reset))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        CropZoomFrame(
                            scale = scale,
                            panX = panX,
                            panY = panY,
                        ),
                    )
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

// --- Feature 7: Low-Battery Playback Guard ---

@Composable
fun LowBatteryGuardBanner(
    thresholdPercent: Int = 15,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var batteryPercent by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                intent ?: return
                val level = intent.getIntExtra(
                    BatteryManager.EXTRA_LEVEL,
                    -1,
                )
                val scale = intent.getIntExtra(
                    BatteryManager.EXTRA_SCALE,
                    100,
                ).coerceAtLeast(1)
                if (level >= 0) {
                    batteryPercent = (level * 100) / scale
                }
                val status = intent.getIntExtra(
                    BatteryManager.EXTRA_STATUS,
                    -1,
                )
                isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val sticky = context.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        sticky?.let { receiver.onReceive(context, it) }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    if (batteryPercent > thresholdPercent || isCharging) return

    Surface(
        modifier = modifier.padding(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC2C1A1A),
    ) {
        Row(
            modifier = Modifier.padding(
                start = 12.dp,
                end = 4.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.BatteryAlert,
                contentDescription = null,
                tint = Color(0xFFFF8A80),
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = stringResource(
                    R.string.low_battery_guard,
                    batteryPercent,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

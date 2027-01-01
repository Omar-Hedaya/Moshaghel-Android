package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

// --- Feature 1: Smart PiP Controls ---

enum class PipCorner(val labelRes: Int) {
    TOP_START(R.string.pip_corner_top_start),
    TOP_END(R.string.pip_corner_top_end),
    BOTTOM_START(R.string.pip_corner_bottom_start),
    BOTTOM_END(R.string.pip_corner_bottom_end),
}

object PipPreferencesStore {
    private const val PREFS_NAME = "moshaghel_pip_prefs"
    private const val KEY_CORNER = "pip_corner"

    fun loadCorner(context: Context): PipCorner {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            KEY_CORNER,
            PipCorner.BOTTOM_END.name,
        )
        return PipCorner.entries.firstOrNull { it.name == raw } ?: PipCorner.BOTTOM_END
    }

    fun saveCorner(
        context: Context,
        corner: PipCorner,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_CORNER,
                corner.name,
            )
            .apply()
    }

    fun enterPip(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val activity = context.findHostActivity() ?: return false
        return runCatching {
            val params = PictureInPictureParams.Builder().build()
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }
}

@Composable
fun SmartPipControlsDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var corner by remember { mutableStateOf(PipPreferencesStore.loadCorner(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.smart_pip_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.smart_pip_corner_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PipCorner.entries.take(2).forEach { item ->
                        FilterChip(
                            selected = corner == item,
                            onClick = {
                                corner = item
                                PipPreferencesStore.saveCorner(
                                    context = context,
                                    corner = item,
                                )
                            },
                            label = { Text(text = stringResource(item.labelRes)) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PipCorner.entries.drop(2).forEach { item ->
                        FilterChip(
                            selected = corner == item,
                            onClick = {
                                corner = item
                                PipPreferencesStore.saveCorner(
                                    context = context,
                                    corner = item,
                                )
                            },
                            label = { Text(text = stringResource(item.labelRes)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    PipPreferencesStore.enterPip(context)
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.smart_pip_enter))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

// --- Feature 2: Subtitle Full-Text Search ---

object SubtitleSearchHelper {
    fun searchCues(
        cues: List<GeneratedSubtitleCue>,
        query: String,
    ): List<GeneratedSubtitleCue> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return cues.filter { cue ->
            cue.text.lowercase().contains(needle)
        }
    }

    fun loadSidecarCues(
        context: Context,
        mediaUri: Uri?,
    ): List<GeneratedSubtitleCue> {
        val matches = SmartSubtitleMatcher.findMatches(
            context = context,
            videoUri = mediaUri,
        )
        val firstUri = matches.firstOrNull()?.uri ?: return emptyList()
        val raw = runCatching {
            context.contentResolver.openInputStream(firstUri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
        }.getOrDefault("")
        return AutoSubtitleCache.parseSrt(raw)
    }
}

@Composable
fun SubtitleSearchDialog(
    mediaUri: Uri?,
    onJumpToMs: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val allCues = remember(mediaUri) {
        SubtitleSearchHelper.loadSidecarCues(
            context = context,
            mediaUri = mediaUri,
        )
    }
    val results = remember(
        allCues,
        query,
    ) {
        SubtitleSearchHelper.searchCues(
            cues = allCues,
            query = query,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.subtitle_search_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                        )
                    },
                    label = { Text(text = stringResource(R.string.subtitle_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    allCues.isEmpty() -> Text(
                        text = stringResource(R.string.subtitle_search_no_file),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    query.isNotBlank() && results.isEmpty() -> Text(
                        text = stringResource(R.string.subtitle_search_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    else -> LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = results,
                            key = { "${it.startMs}_${it.text.hashCode()}" },
                        ) { cue ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToMs(cue.startMs)
                                        onDismiss()
                                    },
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = formatTimestamp(cue.startMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = cue.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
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

// --- Feature 3: Timestamped Video Notes ---

data class VideoNote(
    val id: String,
    val positionMs: Long,
    val text: String,
    val createdAtMs: Long,
)

object VideoNotesStore {
    private const val PREFS_NAME = "moshaghel_video_notes"

    fun load(
        context: Context,
        mediaKey: String,
    ): List<VideoNote> {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            mediaKey,
            null,
        ) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        VideoNote(
                            id = obj.getString("id"),
                            positionMs = obj.getLong("positionMs"),
                            text = obj.getString("text"),
                            createdAtMs = obj.optLong(
                                "createdAtMs",
                                0L,
                            ),
                        ),
                    )
                }
            }.sortedBy { it.positionMs }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        mediaKey: String,
        positionMs: Long,
        text: String,
    ): VideoNote {
        val item = VideoNote(
            id = UUID.randomUUID().toString(),
            positionMs = positionMs.coerceAtLeast(0L),
            text = text.trim(),
            createdAtMs = System.currentTimeMillis(),
        )
        val updated = (load(context, mediaKey) + item).sortedBy { it.positionMs }
        save(
            context = context,
            mediaKey = mediaKey,
            notes = updated,
        )
        return item
    }

    fun delete(
        context: Context,
        mediaKey: String,
        id: String,
    ) {
        val updated = load(context, mediaKey).filterNot { it.id == id }
        save(
            context = context,
            mediaKey = mediaKey,
            notes = updated,
        )
    }

    fun exportAllJson(context: Context): JSONObject {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return JSONObject().apply {
            prefs.all.forEach { (key, value) ->
                val raw = value as? String ?: return@forEach
                runCatching {
                    put(
                        key,
                        JSONArray(raw),
                    )
                }
            }
        }
    }

    private fun save(
        context: Context,
        mediaKey: String,
        notes: List<VideoNote>,
    ) {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(
                JSONObject().apply {
                    put(
                        "id",
                        note.id,
                    )
                    put(
                        "positionMs",
                        note.positionMs,
                    )
                    put(
                        "text",
                        note.text,
                    )
                    put(
                        "createdAtMs",
                        note.createdAtMs,
                    )
                },
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                mediaKey,
                array.toString(),
            )
            .apply()
    }
}

@Composable
fun VideoNotesDialog(
    notes: List<VideoNote>,
    currentPositionMs: Long,
    onAddNote: (String) -> Unit,
    onJumpToNote: (Long) -> Unit,
    onDeleteNote: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.video_notes_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(200) },
                    label = { Text(text = stringResource(R.string.video_notes_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    enabled = input.isNotBlank(),
                    onClick = {
                        onAddNote(input)
                        input = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NoteAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "${stringResource(R.string.video_notes_add)} " +
                            "(${formatTimestamp(currentPositionMs)})",
                    )
                }
                if (notes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.video_notes_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                    ) {
                        items(
                            items = notes,
                            key = { it.id },
                        ) { note ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onJumpToNote(note.positionMs)
                                        onDismiss()
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = formatTimestamp(note.positionMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = note.text,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                IconButton(onClick = { onDeleteNote(note.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(R.string.delete),
                                    )
                                }
                            }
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

// --- Feature 6: Extra-Dim Night Overlay ---

@Composable
fun ExtraDimOverlay(
    dimAlpha: Float,
    modifier: Modifier = Modifier,
) {
    if (dimAlpha <= 0.01f) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = dimAlpha.coerceIn(0f, 0.85f))),
    )
}

@Composable
fun ExtraDimDialog(
    currentAlpha: Float,
    onAlphaChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var alpha by remember(currentAlpha) { mutableFloatStateOf(currentAlpha) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.extra_dim_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.extra_dim_percent,
                        (alpha * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = alpha,
                    onValueChange = {
                        alpha = it
                        onAlphaChange(it)
                    },
                    valueRange = 0f..0.85f,
                )
                TextButton(
                    onClick = {
                        alpha = 0f
                        onAlphaChange(0f)
                    },
                ) {
                    Text(text = stringResource(R.string.watch_stats_reset))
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

// --- Feature 7: Auto-Pause on Audio Disconnect ---

@Composable
fun AutoPauseOnNoisyEffect(
    player: Player,
) {
    val context = LocalContext.current
    DisposableEffect(context, player) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY &&
                    player.isPlaying
                ) {
                    player.pause()
                }
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}

// --- Feature 8: Smart Series Queue ("Up Next" Card) ---

object SmartSeriesQueueHelper {
    fun findNextIndex(
        currentIndex: Int,
        itemCount: Int,
    ): Int? {
        if (itemCount <= 1) return null
        val next = currentIndex + 1
        return if (next in 0 until itemCount) next else null
    }
}

@Composable
fun UpNextSeriesCard(
    nextTitle: String,
    onPlayNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.padding(16.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xE6000000),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.up_next_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = nextTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(onClick = onPlayNow) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        }
    }
}

// --- Feature 9: Hold-to-Speed Boost ---

object HoldSpeedBoostStore {
    private const val PREFS_NAME = "moshaghel_prefs"
    private const val KEY_SPEED = "hold_speed_boost"

    fun load(context: Context): Float = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getFloat(
            KEY_SPEED,
            2.0f,
        )

    fun save(
        context: Context,
        speed: Float,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putFloat(
                KEY_SPEED,
                speed.coerceIn(
                    1.25f,
                    3.0f,
                ),
            )
            .apply()
    }
}

@Composable
fun HoldSpeedBoostDialog(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.hold_speed_boost_title)) },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    1.5f to "1.5x",
                    2.0f to "2.0x",
                    2.5f to "2.5x",
                ).forEach { (speed, label) ->
                    FilterChip(
                        selected = kotlin.math.abs(currentSpeed - speed) < 0.05f,
                        onClick = {
                            onSelectSpeed(speed)
                            onDismiss()
                        },
                        label = { Text(text = label) },
                    )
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

// --- Feature 10: One-Tap Local Snapshot ---

object LocalSnapshotHelper {
    fun buildSnapshotJson(context: Context): String {
        val bookmarks = context.getSharedPreferences(
            "moshaghel_player_bookmarks",
            Context.MODE_PRIVATE,
        ).all
        val bookmarksObj = JSONObject().apply {
            bookmarks.forEach { (k, v) ->
                val raw = v as? String ?: return@forEach
                runCatching {
                    put(
                        k,
                        JSONArray(raw),
                    )
                }
            }
        }
        val notesObj = VideoNotesStore.exportAllJson(context)
        val prefsObj = JSONObject().apply {
            context.getSharedPreferences(
                "moshaghel_prefs",
                Context.MODE_PRIVATE,
            ).all.forEach { (k, v) ->
                put(
                    k,
                    v,
                )
            }
        }
        return JSONObject().apply {
            put(
                "app",
                "Moshaghel",
            )
            put(
                "version",
                1,
            )
            put(
                "exportedAtMs",
                System.currentTimeMillis(),
            )
            put(
                "prefs",
                prefsObj,
            )
            put(
                "bookmarks",
                bookmarksObj,
            )
            put(
                "notes",
                notesObj,
            )
        }.toString(2)
    }

    fun exportAndShare(context: Context) {
        val json = buildSnapshotJson(context)
        val outFile = File(
            context.cacheDir,
            "Moshaghel_snapshot_${System.currentTimeMillis()}.json",
        )
        outFile.writeText(
            text = json,
            charset = Charsets.UTF_8,
        )
        val uri = runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
        }.getOrElse { Uri.fromFile(outFile) }
        DirectShareHelper.shareToTarget(
            context = context,
            uri = uri,
            mimeType = "application/json",
            chooserTitle = "Moshaghel Snapshot",
        )
        Toast.makeText(
            context,
            context.getString(R.string.local_snapshot_exported),
            Toast.LENGTH_SHORT,
        ).show()
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

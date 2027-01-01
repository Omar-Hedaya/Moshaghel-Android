package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

// --- Feature 1: Silence Skip ---

data class SilenceSkipSettings(
    val enabled: Boolean = false,
    val minSilenceMs: Long = 1200L,
    val thresholdPercent: Int = 5,
    val totalSavedMs: Long = 0L,
)

object SilenceSkipStore {
    private const val PREFS_NAME = "moshaghel_silence_skip"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_MIN_MS = "min_silence_ms"
    private const val KEY_THRESHOLD = "threshold_percent"
    private const val KEY_SAVED_MS = "total_saved_ms"

    fun load(context: Context): SilenceSkipSettings {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return SilenceSkipSettings(
            enabled = prefs.getBoolean(
                KEY_ENABLED,
                false,
            ),
            minSilenceMs = prefs.getLong(
                KEY_MIN_MS,
                1200L,
            ),
            thresholdPercent = prefs.getInt(
                KEY_THRESHOLD,
                5,
            ),
            totalSavedMs = prefs.getLong(
                KEY_SAVED_MS,
                0L,
            ),
        )
    }

    fun save(
        context: Context,
        settings: SilenceSkipSettings,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_ENABLED,
                settings.enabled,
            )
            .putLong(
                KEY_MIN_MS,
                settings.minSilenceMs,
            )
            .putInt(
                KEY_THRESHOLD,
                settings.thresholdPercent,
            )
            .putLong(
                KEY_SAVED_MS,
                settings.totalSavedMs.coerceAtLeast(0L),
            )
            .apply()
    }

    fun addSavedMs(
        context: Context,
        deltaMs: Long,
    ): SilenceSkipSettings {
        val current = load(context)
        val updated = current.copy(
            totalSavedMs = (current.totalSavedMs + deltaMs).coerceAtLeast(0L),
        )
        save(
            context = context,
            settings = updated,
        )
        return updated
    }

    fun resetSaved(context: Context): SilenceSkipSettings {
        val updated = load(context).copy(totalSavedMs = 0L)
        save(
            context = context,
            settings = updated,
        )
        return updated
    }
}

@Composable
fun SilenceSkipDialog(
    settings: SilenceSkipSettings,
    onSave: (SilenceSkipSettings) -> Unit,
    onResetSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember(settings) { mutableStateOf(settings.enabled) }
    var minMs by remember(settings) { mutableStateOf(settings.minSilenceMs) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.silence_skip))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.silence_skip_enable),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }
                Text(
                    text = stringResource(R.string.silence_skip_min_duration),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        800L to "0.8s",
                        1200L to "1.2s",
                        2000L to "2.0s",
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = minMs == value,
                            onClick = { minMs = value },
                            label = { Text(text = label) },
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.silence_skip_saved,
                                formatTimestamp(settings.totalSavedMs),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = onResetSaved) {
                            Text(text = stringResource(R.string.watch_stats_reset))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        settings.copy(
                            enabled = enabled,
                            minSilenceMs = minMs,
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

// --- Feature 2: Timeline Scrubbing Preview ---

object ScrubFrameCache {
    private val cache = object : LruCache<String, Bitmap>(24) {}

    suspend fun getFrame(
        context: Context,
        mediaUri: Uri?,
        positionMs: Long,
    ): Bitmap? {
        mediaUri ?: return null
        val bucketSec = (positionMs / 2000L).coerceAtLeast(0L)
        val key = "${mediaUri}_$bucketSec"
        cache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(
                    context,
                    mediaUri,
                )
                val frame = retriever.getFrameAtTime(
                    positionMs.coerceAtLeast(0L) * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                ) ?: return@withContext null
                val scaled = Bitmap.createScaledBitmap(
                    frame,
                    240,
                    135,
                    true,
                )
                if (scaled != frame) frame.recycle()
                cache.put(
                    key,
                    scaled,
                )
                scaled
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}

@Composable
fun ScrubPreviewOverlay(
    mediaUri: Uri?,
    positionMs: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(
        mediaUri,
        positionMs / 1000L,
    ) {
        delay(120L)
        previewBitmap = ScrubFrameCache.getFrame(
            context = context,
            mediaUri = mediaUri,
            positionMs = positionMs,
        )
    }

    Surface(
        modifier = modifier.padding(bottom = 112.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.88f),
        tonalElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            previewBitmap?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(144.dp)
                        .height(81.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            Text(
                text = formatTimestamp(positionMs),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
            )
        }
    }
}

// --- Feature 3 & 9: Per-Media Audio Profile & Audio Level Normalization ---

enum class AudioEqPreset(val labelRes: Int) {
    FLAT(R.string.audio_eq_flat),
    VOICE(R.string.audio_eq_voice),
    BASS(R.string.audio_eq_bass),
    TREBLE(R.string.audio_eq_treble),
    NIGHT(R.string.audio_eq_night),
}

data class MediaAudioProfile(
    val boostPercent: Int = 100,
    val eqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val audioDelayMs: Int = 0,
    val normalizeLoudness: Boolean = false,
)

object MediaAudioProfileStore {
    private const val PREFS_NAME = "moshaghel_audio_profiles"

    fun load(
        context: Context,
        mediaKey: String,
    ): MediaAudioProfile {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            mediaKey,
            null,
        ) ?: return MediaAudioProfile()
        return runCatching {
            val obj = JSONObject(raw)
            val eqName = obj.optString(
                "eqPreset",
                AudioEqPreset.FLAT.name,
            )
            MediaAudioProfile(
                boostPercent = obj.optInt(
                    "boostPercent",
                    100,
                ).coerceIn(
                    100,
                    200,
                ),
                eqPreset = AudioEqPreset.entries.firstOrNull { it.name == eqName }
                    ?: AudioEqPreset.FLAT,
                audioDelayMs = obj.optInt(
                    "audioDelayMs",
                    0,
                ).coerceIn(
                    -500,
                    500,
                ),
                normalizeLoudness = obj.optBoolean(
                    "normalizeLoudness",
                    false,
                ),
            )
        }.getOrDefault(MediaAudioProfile())
    }

    fun save(
        context: Context,
        mediaKey: String,
        profile: MediaAudioProfile,
    ) {
        val obj = JSONObject().apply {
            put(
                "boostPercent",
                profile.boostPercent,
            )
            put(
                "eqPreset",
                profile.eqPreset.name,
            )
            put(
                "audioDelayMs",
                profile.audioDelayMs,
            )
            put(
                "normalizeLoudness",
                profile.normalizeLoudness,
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

object AudioEffectsApplier {
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var boundSessionId: Int = -1

    fun applyProfile(
        audioSessionId: Int,
        profile: MediaAudioProfile,
    ) {
        if (audioSessionId <= 0) return
        if (boundSessionId != audioSessionId) {
            release()
            boundSessionId = audioSessionId
        }
        runCatching {
            val boostMb = ((profile.boostPercent - 100) * 15).coerceAtLeast(0)
            val normMb = if (profile.normalizeLoudness) 600 else 0
            val targetMb = (boostMb + normMb).coerceAtMost(2000)
            if (targetMb > 0) {
                val enhancer = loudnessEnhancer ?: LoudnessEnhancer(audioSessionId).also {
                    loudnessEnhancer = it
                }
                enhancer.setTargetGain(targetMb)
                enhancer.enabled = true
            } else {
                loudnessEnhancer?.enabled = false
            }
        }
        runCatching {
            val eq = equalizer ?: Equalizer(
                0,
                audioSessionId,
            ).also {
                equalizer = it
            }
            val bands = eq.numberOfBands.toInt()
            val maxLevel = eq.bandLevelRange[1]
            val minLevel = eq.bandLevelRange[0]
            for (band in 0 until bands) {
                val ratio = when (profile.eqPreset) {
                    AudioEqPreset.FLAT -> 0f
                    AudioEqPreset.VOICE -> if (band in 1 until bands - 1) 0.55f else -0.25f
                    AudioEqPreset.BASS -> if (band == 0) 0.65f else 0f
                    AudioEqPreset.TREBLE -> if (band == bands - 1) 0.65f else 0f
                    AudioEqPreset.NIGHT -> if (band in 1 until bands - 1) 0.35f else -0.35f
                }
                val level = if (ratio >= 0f) {
                    (maxLevel * ratio).toInt().toShort()
                } else {
                    (minLevel * -ratio).toInt().toShort()
                }
                eq.setBandLevel(
                    band.toShort(),
                    level,
                )
            }
            eq.enabled = profile.eqPreset != AudioEqPreset.FLAT
        }
    }

    fun release() {
        runCatching { loudnessEnhancer?.release() }
        runCatching { equalizer?.release() }
        loudnessEnhancer = null
        equalizer = null
        boundSessionId = -1
    }
}

@Composable
fun AudioProfileDialog(
    initialProfile: MediaAudioProfile,
    onSave: (MediaAudioProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    var boost by remember(initialProfile) {
        mutableFloatStateOf(initialProfile.boostPercent.toFloat())
    }
    var preset by remember(initialProfile) { mutableStateOf(initialProfile.eqPreset) }
    var delayMs by remember(initialProfile) {
        mutableIntStateOf(initialProfile.audioDelayMs)
    }
    var normalize by remember(initialProfile) {
        mutableStateOf(initialProfile.normalizeLoudness)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.audio_profile_title))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.audio_profile_boost,
                        boost.toInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = boost,
                    onValueChange = { boost = it },
                    valueRange = 100f..200f,
                )
                Text(
                    text = stringResource(R.string.audio_profile_eq),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AudioEqPreset.entries.take(3).forEach { item ->
                        FilterChip(
                            selected = preset == item,
                            onClick = { preset = item },
                            label = { Text(text = stringResource(item.labelRes)) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AudioEqPreset.entries.drop(3).forEach { item ->
                        FilterChip(
                            selected = preset == item,
                            onClick = { preset = item },
                            label = { Text(text = stringResource(item.labelRes)) },
                        )
                    }
                }
                Text(
                    text = stringResource(
                        R.string.audio_profile_delay,
                        delayMs,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = delayMs.toFloat(),
                    onValueChange = { delayMs = it.toInt() },
                    valueRange = -500f..500f,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.audio_level_normalization),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = normalize,
                        onCheckedChange = { normalize = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        MediaAudioProfile(
                            boostPercent = boost.toInt(),
                            eqPreset = preset,
                            audioDelayMs = delayMs,
                            normalizeLoudness = normalize,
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

// --- Feature 5: Lecture Mode ---

@Composable
fun LectureModeController(
    active: Boolean,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    DisposableEffect(active) {
        val activity = context.findActivity()
        val previous = activity?.requestedOrientation
        if (active && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        }
        onDispose {
            if (active && activity != null && previous != null) {
                activity.requestedOrientation = previous
            }
        }
    }
    if (active) {
        Surface(
            modifier = modifier
                .padding(16.dp)
                .clickable(onClick = onExit),
            shape = RoundedCornerShape(20.dp),
            color = Color.Black.copy(alpha = 0.72f),
        ) {
            Text(
                text = stringResource(R.string.lecture_mode_active),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = 8.dp,
                ),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// --- Feature 6: Chapters & Bookmarks Export ---

object ChaptersExportHelper {
    fun formatAsText(
        title: String,
        bookmarks: List<VideoBookmark>,
        abLoopPoints: AbLoopPoints,
    ): String = buildString {
        if (title.isNotBlank()) {
            appendLine(title)
            appendLine("---")
        }
        bookmarks.sortedBy { it.positionMs }.forEach { bookmark ->
            appendLine("${formatTimestamp(bookmark.positionMs)} - ${bookmark.label}")
        }
        if (abLoopPoints.isActive &&
            abLoopPoints.pointAMs != null &&
            abLoopPoints.pointBMs != null
        ) {
            appendLine(
                "A-B Loop: ${formatTimestamp(abLoopPoints.pointAMs)} -> " +
                    formatTimestamp(abLoopPoints.pointBMs),
            )
        }
    }.trim()

    fun shareExport(
        context: Context,
        title: String,
        bookmarks: List<VideoBookmark>,
        abLoopPoints: AbLoopPoints,
    ) {
        val text = formatAsText(
            title = title,
            bookmarks = bookmarks,
            abLoopPoints = abLoopPoints,
        )
        if (text.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                text,
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(
            intent,
            title.ifBlank { "Moshaghel" },
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}

// --- Feature 10: Pre-Play Resource Hint ---

@Composable
fun ResourceHintBanner(
    isLargeFile: Boolean,
    isSoftwareDecoder: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isLargeFile && !isSoftwareDecoder) return
    val messageRes = if (isSoftwareDecoder) {
        R.string.resource_hint_sw_decoder
    } else {
        R.string.resource_hint_large_file
    }
    Surface(
        modifier = modifier.padding(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC1E2428),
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
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = stringResource(messageRes),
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

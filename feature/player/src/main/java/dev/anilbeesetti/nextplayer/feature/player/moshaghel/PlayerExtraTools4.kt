package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import org.json.JSONObject

// --- Feature 1: Background Audio Controls ---

data class BackgroundAudioSettings(
    val keepPlayingInBackground: Boolean = true,
    val quickSkipSeconds: Int = 15,
    val showAudioTrackToggle: Boolean = true,
)

object BackgroundAudioStore {
    private const val PREFS_NAME = "moshaghel_bg_audio"
    private const val KEY_KEEP = "keep_bg"
    private const val KEY_SKIP = "skip_seconds"
    private const val KEY_TOGGLE = "show_track_toggle"

    fun load(context: Context): BackgroundAudioSettings {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return BackgroundAudioSettings(
            keepPlayingInBackground = prefs.getBoolean(
                KEY_KEEP,
                true,
            ),
            quickSkipSeconds = prefs.getInt(
                KEY_SKIP,
                15,
            ),
            showAudioTrackToggle = prefs.getBoolean(
                KEY_TOGGLE,
                true,
            ),
        )
    }

    fun save(
        context: Context,
        settings: BackgroundAudioSettings,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_KEEP,
                settings.keepPlayingInBackground,
            )
            .putInt(
                KEY_SKIP,
                settings.quickSkipSeconds.coerceIn(
                    5,
                    60,
                ),
            )
            .putBoolean(
                KEY_TOGGLE,
                settings.showAudioTrackToggle,
            )
            .apply()
    }
}

@Composable
fun BackgroundAudioDialog(
    settings: BackgroundAudioSettings,
    onSave: (BackgroundAudioSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    var keepPlaying by remember(settings) { mutableStateOf(settings.keepPlayingInBackground) }
    var skipSec by remember(settings) { mutableIntStateOf(settings.quickSkipSeconds) }
    var trackToggle by remember(settings) { mutableStateOf(settings.showAudioTrackToggle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.bg_audio_controls))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.bg_audio_keep_playing),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = keepPlaying,
                        onCheckedChange = { keepPlaying = it },
                    )
                }
                Text(
                    text = stringResource(R.string.bg_audio_skip_step),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        10,
                        15,
                        30,
                    ).forEach { seconds ->
                        FilterChip(
                            selected = skipSec == seconds,
                            onClick = { skipSec = seconds },
                            label = { Text(text = "${seconds}s") },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.bg_audio_track_toggle),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = trackToggle,
                        onCheckedChange = { trackToggle = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        BackgroundAudioSettings(
                            keepPlayingInBackground = keepPlaying,
                            quickSkipSeconds = skipSec,
                            showAudioTrackToggle = trackToggle,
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

// --- Feature 2: Per-Language Subtitle Styling ---

data class LanguageSubtitleStyle(
    val languageCode: String = "ar",
    val fontSizeSp: Float = 18f,
    val colorName: String = "white",
    val delayMs: Long = 0L,
)

object PerLanguageSubtitleStyleStore {
    private const val PREFS_NAME = "moshaghel_sub_lang_styles"

    fun load(
        context: Context,
        languageCode: String,
    ): LanguageSubtitleStyle {
        val code = languageCode.lowercase().ifBlank { "default" }
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            code,
            null,
        ) ?: return LanguageSubtitleStyle(languageCode = code)
        return runCatching {
            val obj = JSONObject(raw)
            LanguageSubtitleStyle(
                languageCode = code,
                fontSizeSp = obj.optDouble(
                    "fontSizeSp",
                    18.0,
                ).toFloat().coerceIn(
                    12f,
                    36f,
                ),
                colorName = obj.optString(
                    "colorName",
                    "white",
                ),
                delayMs = obj.optLong(
                    "delayMs",
                    0L,
                ).coerceIn(
                    -2000L,
                    2000L,
                ),
            )
        }.getOrDefault(LanguageSubtitleStyle(languageCode = code))
    }

    fun save(
        context: Context,
        style: LanguageSubtitleStyle,
    ) {
        val code = style.languageCode.lowercase().ifBlank { "default" }
        val obj = JSONObject().apply {
            put(
                "fontSizeSp",
                style.fontSizeSp.toDouble(),
            )
            put(
                "colorName",
                style.colorName,
            )
            put(
                "delayMs",
                style.delayMs,
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                code,
                obj.toString(),
            )
            .apply()
    }
}

@Composable
fun PerLanguageSubtitleDialog(
    context: Context,
    onDismiss: () -> Unit,
) {
    var selectedLang by remember { mutableStateOf("ar") }
    var loaded by remember(selectedLang) {
        mutableStateOf(
            PerLanguageSubtitleStyleStore.load(
                context = context,
                languageCode = selectedLang,
            ),
        )
    }
    var fontSize by remember(loaded) { mutableFloatStateOf(loaded.fontSizeSp) }
    var colorName by remember(loaded) { mutableStateOf(loaded.colorName) }
    var delayMs by remember(loaded) { mutableFloatStateOf(loaded.delayMs.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.sub_lang_style_title))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "ar" to "العربية",
                        "en" to "English",
                        "default" to "Default",
                    ).forEach { (code, label) ->
                        FilterChip(
                            selected = selectedLang == code,
                            onClick = { selectedLang = code },
                            label = { Text(text = label) },
                        )
                    }
                }
                Text(
                    text = stringResource(
                        R.string.sub_lang_font_size,
                        fontSize.toInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = fontSize,
                    onValueChange = { fontSize = it },
                    valueRange = 12f..34f,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "white" to stringResource(R.string.sub_color_white),
                        "yellow" to stringResource(R.string.sub_color_yellow),
                        "cyan" to stringResource(R.string.sub_color_cyan),
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = colorName == value,
                            onClick = { colorName = value },
                            label = { Text(text = label) },
                        )
                    }
                }
                Text(
                    text = stringResource(
                        R.string.subtitle_fine_tune_ms,
                        delayMs.toLong(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = delayMs,
                    onValueChange = { delayMs = it },
                    valueRange = -2000f..2000f,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val style = LanguageSubtitleStyle(
                        languageCode = selectedLang,
                        fontSizeSp = fontSize,
                        colorName = colorName,
                        delayMs = delayMs.toLong(),
                    )
                    PerLanguageSubtitleStyleStore.save(
                        context = context,
                        style = style,
                    )
                    loaded = style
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

// --- Feature 6: Track Mismatch Hint ---

fun detectMissingPreferredLanguage(
    player: Player,
    preferredLanguage: String,
    trackType: Int,
): Boolean {
    if (preferredLanguage.isBlank()) return false
    val groups = player.currentTracks.groups.filter { it.type == trackType }
    if (groups.isEmpty()) return true
    val target = preferredLanguage.lowercase()
    return groups.none { group ->
        (0 until group.length).any { idx ->
            val lang = group.getTrackFormat(idx).language?.lowercase().orEmpty()
            lang == target || lang.startsWith(target)
        }
    }
}

@Composable
fun TrackMismatchHintBanner(
    player: Player,
    preferredLang: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val missingAudio = remember(
        player.currentMediaItem?.mediaId,
        preferredLang,
    ) {
        detectMissingPreferredLanguage(
            player = player,
            preferredLanguage = preferredLang,
            trackType = C.TRACK_TYPE_AUDIO,
        )
    }
    val missingSub = remember(
        player.currentMediaItem?.mediaId,
        preferredLang,
    ) {
        detectMissingPreferredLanguage(
            player = player,
            preferredLanguage = preferredLang,
            trackType = C.TRACK_TYPE_TEXT,
        )
    }
    if (!missingAudio && !missingSub) return

    Surface(
        modifier = modifier.padding(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC20262B),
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
                imageVector = Icons.Rounded.SubtitlesOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = stringResource(
                    R.string.track_mismatch_hint,
                    preferredLang.uppercase(),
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

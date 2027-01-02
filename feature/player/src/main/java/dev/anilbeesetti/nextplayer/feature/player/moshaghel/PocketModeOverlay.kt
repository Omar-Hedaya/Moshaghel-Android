package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.MediaTagOverride
import dev.anilbeesetti.nextplayer.core.ui.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

object OledBurnInHelper {
    private val OFFSETS = listOf(
        0f to 0f,
        3f to -2f,
        -3f to 2f,
        2f to 3f,
        -2f to -3f,
    )

    /**
     * Returns subtle ±3dp pixel-shift offsets cycling every ~60s
     * to help protect OLED panels from static overlay burn-in.
     */
    fun computePixelShiftDp(tickIndex: Int): Pair<Float, Float> {
        val safeIdx = ((tickIndex % OFFSETS.size) + OFFSETS.size) % OFFSETS.size
        return OFFSETS[safeIdx]
    }
}

/**
 * Pure #000000 OLED Pocket Mode touch-blocking overlay.
 * Unlocks only on deliberate long-press to prevent accidental taps
 * and save maximum battery during audio/background listening.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PocketModeOverlay(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var shiftTick by remember { mutableIntStateOf(0) }
    var clockText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.ROOT)
        while (true) {
            clockText = fmt.format(Date())
            delay(60_000L)
            shiftTick++
        }
    }

    val (dx, dy) = OledBurnInHelper.computePixelShiftDp(shiftTick)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onUnlock,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.offset(x = dx.dp, y = dy.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "\u200E$clockText\u200E",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontWeight = FontWeight.Light,
                ),
                color = Color.White.copy(alpha = 0.28f),
            )
            Text(
                text = stringResource(R.string.pocket_mode_unlock_hint),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.32f),
            )
        }
    }
}

@Composable
fun MediaTagsEditorDialog(
    initial: MediaTagOverride,
    onSave: (MediaTagOverride) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial.title) }
    var artist by remember { mutableStateOf(initial.artist) }
    var album by remember { mutableStateOf(initial.album) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.media_tags_editor_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(text = stringResource(R.string.media_tags_title_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text(text = stringResource(R.string.media_tags_artist_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text(text = stringResource(R.string.media_tags_album_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(MediaTagOverride(title = title, artist = artist, album = album))
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

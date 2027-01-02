package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlin.math.abs

/**
 * Lightweight, zero-re-encode video color & night-dim settings.
 */
data class VideoColorFilter(
    val brightness: Float = 0f, // -0.5f .. +0.5f
    val contrast: Float = 1f, // 0.5f .. 1.5f
    val saturation: Float = 1f, // 0f .. 2f
    val nightDim: Boolean = false,
) {
    val isDefault: Boolean
        get() = abs(brightness) < 0.01f &&
            abs(contrast - 1f) < 0.01f &&
            abs(saturation - 1f) < 0.01f &&
            !nightDim

    fun clamped(): VideoColorFilter = copy(
        brightness = brightness.coerceIn(-0.5f, 0.5f),
        contrast = contrast.coerceIn(0.5f, 1.5f),
        saturation = saturation.coerceIn(0f, 2f),
    )

    companion object {
        fun nightPreset(): VideoColorFilter = VideoColorFilter(
            brightness = -0.25f,
            contrast = 0.9f,
            saturation = 0.8f,
            nightDim = true,
        )
    }
}

/**
 * Lightweight GPU-composited scrim applying brightness, contrast hint, and warm night dim
 * without re-encoding or breaking SurfaceView hardware playback.
 */
@Composable
fun VideoColorFilterOverlay(
    filter: VideoColorFilter,
    modifier: Modifier = Modifier,
) {
    if (filter.isDefault) return
    val bright = filter.brightness
    val overlayColor = when {
        filter.nightDim -> Color(0xFF1A0F00).copy(alpha = (0.28f + (-bright).coerceAtLeast(0f) * 0.55f).coerceIn(0f, 0.72f))
        bright < 0f -> Color.Black.copy(alpha = ((-bright) * 1.1f).coerceIn(0f, 0.7f))
        bright > 0f -> Color.White.copy(alpha = (bright * 0.35f).coerceIn(0f, 0.25f))
        else -> Color.Transparent
    }
    if (overlayColor != Color.Transparent) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(overlayColor),
        )
    }
}

@Composable
fun VideoColorFilterDialog(
    filter: VideoColorFilter,
    onChange: (VideoColorFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.video_color_filters_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filter.nightDim,
                        onClick = {
                            onChange(
                                if (filter.nightDim) VideoColorFilter() else VideoColorFilter.nightPreset(),
                            )
                        },
                        label = { Text(text = stringResource(R.string.video_color_night_preset)) },
                    )
                    FilterChip(
                        selected = filter.isDefault,
                        onClick = { onChange(VideoColorFilter()) },
                        label = { Text(text = stringResource(R.string.reset)) },
                    )
                }

                Text(
                    text = "${stringResource(R.string.video_color_brightness)}: \u200E${(filter.brightness * 100).toInt()}%\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = filter.brightness,
                    onValueChange = { onChange(filter.copy(brightness = it, nightDim = false).clamped()) },
                    valueRange = -0.5f..0.5f,
                )

                Text(
                    text = "${stringResource(R.string.video_color_contrast)}: \u200E${(filter.contrast * 100).toInt()}%\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = filter.contrast,
                    onValueChange = { onChange(filter.copy(contrast = it).clamped()) },
                    valueRange = 0.5f..1.5f,
                )

                Text(
                    text = "${stringResource(R.string.video_color_saturation)}: \u200E${(filter.saturation * 100).toInt()}%\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = filter.saturation,
                    onValueChange = { onChange(filter.copy(saturation = it).clamped()) },
                    valueRange = 0f..2f,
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

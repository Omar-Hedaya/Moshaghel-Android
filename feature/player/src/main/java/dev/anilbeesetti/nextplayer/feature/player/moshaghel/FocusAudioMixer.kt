package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sin
import kotlin.random.Random

enum class FocusSoundType {
    OFF,
    WHITE_NOISE,
    BROWN_NOISE,
    RAIN,
}

/**
 * Lightweight zero-asset ambient noise synthesizer (white noise, brown noise, gentle rain)
 * played via AudioTrack on a background thread with independent volume control.
 */
class FocusAudioMixer {
    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    @Volatile
    private var volume: Float = 0.25f

    @Volatile
    private var activeType: FocusSoundType = FocusSoundType.OFF

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
    }

    fun start(
        type: FocusSoundType,
        initialVolume: Float,
    ) {
        volume = initialVolume.coerceIn(0f, 1f)
        if (type == FocusSoundType.OFF) {
            stop()
            return
        }
        activeType = type
        if (running.get()) return
        running.set(true)
        worker = Thread({ synthesizeLoop() }, "MoshaghelFocusNoise").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        activeType = FocusSoundType.OFF
        runCatching { worker?.interrupt() }
        worker = null
    }

    private fun synthesizeLoop() {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()

            val pcm = ShortArray(1024)
            var brown = 0.0
            var phase = 0.0
            while (running.get()) {
                val type = activeType
                val gain = volume
                for (i in pcm.indices) {
                    val white = Random.nextDouble(-1.0, 1.0)
                    val sample = when (type) {
                        FocusSoundType.WHITE_NOISE -> white * 0.25
                        FocusSoundType.BROWN_NOISE -> {
                            brown = (brown + 0.04 * white).coerceIn(-1.0, 1.0)
                            brown *= 0.992
                            brown * 0.65
                        }

                        FocusSoundType.RAIN -> {
                            brown = (brown + 0.06 * white).coerceIn(-1.0, 1.0)
                            brown *= 0.97
                            val mod = 0.65 + 0.35 * sin(phase)
                            phase += 0.00018
                            (brown * 0.5 + white * 0.12) * mod
                        }

                        FocusSoundType.OFF -> 0.0
                    }
                    pcm[i] = (sample * gain * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }
                track.write(pcm, 0, pcm.size)
            }
        } catch (_: Throwable) {
            // Safe fallback if audio track fails on device.
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}

@Composable
fun ReplayHeatmapBar(
    normalizedBuckets: List<Float>,
    color: Color = Color(0xFF2DD4BF),
    modifier: Modifier = Modifier,
) {
    if (normalizedBuckets.size < 2 || normalizedBuckets.all { it <= 0f }) return
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(20.dp),
    ) {
        val path = Path()
        val stepX = size.width / (normalizedBuckets.size - 1)
        normalizedBuckets.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - (v * (size.height - 2f)).coerceAtLeast(1f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color.copy(alpha = 0.72f),
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusAudioMixerDialog(
    selected: FocusSoundType,
    volume: Float,
    onSelectType: (FocusSoundType) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.focus_mixer_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        FocusSoundType.OFF to R.string.audio_crossfade_off,
                        FocusSoundType.WHITE_NOISE to R.string.focus_mixer_white,
                        FocusSoundType.BROWN_NOISE to R.string.focus_mixer_brown,
                        FocusSoundType.RAIN to R.string.focus_mixer_rain,
                    ).forEach { (type, labelRes) ->
                        FilterChip(
                            selected = selected == type,
                            onClick = { onSelectType(type) },
                            label = { Text(text = stringResource(labelRes)) },
                        )
                    }
                }
                Text(
                    text = "${stringResource(R.string.osd_volume)}: \u200E${(volume * 100).toInt()}%\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..1f,
                    enabled = selected != FocusSoundType.OFF,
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

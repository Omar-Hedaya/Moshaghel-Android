package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.media.audiofx.Visualizer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.delay

object AudioVisualizerMath {
    /**
     * Converts raw FFT bytes from Android Visualizer into normalized bar heights (0.05..1.0).
     */
    fun normalizeFftBars(
        fft: ByteArray,
        barCount: Int = 24,
    ): List<Float> {
        if (barCount <= 0) return emptyList()
        if (fft.size < 4) return List(barCount) { 0.08f }
        val binsAvailable = (fft.size / 2) - 1
        if (binsAvailable <= 0) return List(barCount) { 0.08f }
        return List(barCount) { idx ->
            val bin = ((idx.toFloat() / barCount) * binsAvailable).toInt().coerceIn(0, binsAvailable - 1)
            val rfk = fft[bin * 2 + 2].toFloat()
            val ifk = fft[bin * 2 + 3].toFloat()
            val magnitude = hypot(rfk, ifk)
            (magnitude / 90f).coerceIn(0.05f, 1.0f)
        }
    }
}

/**
 * Lightweight Canvas-based FFT frequency visualizer on pure OLED #000000.
 * Safely binds to Android Visualizer when available and falls back to a smooth
 * animated sine-wave curve if RECORD_AUDIO permission or hardware FX is unavailable.
 */
@Composable
fun AudioVisualizerOverlay(
    audioSessionId: Int,
    barCount: Int = 24,
    accentColor: Color = Color(0xFF2DD4BF),
    modifier: Modifier = Modifier,
) {
    var bars by remember { mutableStateOf(List(barCount) { 0.1f }) }
    var usingFallback by remember { mutableStateOf(true) }

    DisposableEffect(audioSessionId) {
        var visualizer: Visualizer? = null
        if (audioSessionId > 0) {
            runCatching {
                val v = Visualizer(audioSessionId).apply {
                    captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(128)
                    setDataCaptureListener(
                        object : Visualizer.OnDataCaptureListener {
                            override fun onWaveFormDataCapture(
                                vis: Visualizer?,
                                waveform: ByteArray?,
                                samplingRate: Int,
                            ) = Unit

                            override fun onFftDataCapture(
                                vis: Visualizer?,
                                fft: ByteArray?,
                                samplingRate: Int,
                            ) {
                                if (fft != null && fft.isNotEmpty()) {
                                    bars = AudioVisualizerMath.normalizeFftBars(fft, barCount)
                                }
                            }
                        },
                        Visualizer.getMaxCaptureRate() / 2,
                        false,
                        true,
                    )
                    enabled = true
                }
                visualizer = v
                usingFallback = false
            }.onFailure {
                usingFallback = true
            }
        }
        onDispose {
            runCatching {
                visualizer?.enabled = false
                visualizer?.release()
            }
        }
    }

    LaunchedEffect(usingFallback) {
        if (!usingFallback) return@LaunchedEffect
        var phase = 0.0
        while (usingFallback) {
            bars = List(barCount) { i ->
                val v = 0.25 + 0.55 * ((sin(phase + i * 0.45) + 1.0) / 2.0)
                v.toFloat().coerceIn(0.08f, 1.0f)
            }
            phase += 0.28
            delay(80L)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
    ) {
        val gap = 4.dp.toPx()
        val totalGap = gap * (barCount - 1)
        val barWidth = ((size.width - totalGap) / barCount).coerceAtLeast(2f)
        bars.forEachIndexed { i, fraction ->
            val h = (size.height * fraction).coerceAtLeast(4f)
            val x = i * (barWidth + gap)
            val y = size.height - h
            drawRoundRect(
                color = accentColor.copy(alpha = 0.85f),
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

/**
 * Optional soft ambient glow behind letterbox/pillarbox edges.
 * Default OFF to preserve pure OLED #000000.
 */
@Composable
fun AmbientGlowBackdrop(
    enabled: Boolean,
    tint: Color = Color(0xFF134E4A),
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.35f),
                        Color.Black,
                    ),
                ),
            ),
    )
}

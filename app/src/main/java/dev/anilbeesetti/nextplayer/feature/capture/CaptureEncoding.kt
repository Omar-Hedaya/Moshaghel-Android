package dev.anilbeesetti.nextplayer.feature.capture

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

/** Pure, JVM-testable timeline: excludes paused time and keeps timestamps monotonic per track. */
class CaptureClock(private val nowNs: () -> Long = System::nanoTime) {
    private val startNs: Long = nowNs()
    private var pausedTotalNs: Long = 0L
    private var pauseStartNs: Long = -1L
    private val lastUs = LongArray(TRACKS) { -1L }

    @Synchronized
    fun pause() {
        if (pauseStartNs < 0) pauseStartNs = nowNs()
    }

    @Synchronized
    fun resume() {
        if (pauseStartNs >= 0) {
            pausedTotalNs += nowNs() - pauseStartNs
            pauseStartNs = -1L
        }
    }

    /** Presentation time in µs starting at ~0, without paused gaps, strictly non-decreasing per [track]. */
    @Synchronized
    fun nextPtsUs(track: Int): Long {
        val activePause = if (pauseStartNs >= 0) nowNs() - pauseStartNs else 0L
        val raw = ((nowNs() - startNs - pausedTotalNs - activePause) / 1000L).coerceAtLeast(0L)
        val pts = if (raw <= lastUs[track]) lastUs[track] + 1L else raw
        lastUs[track] = pts
        return pts
    }

    companion object {
        const val TRACK_VIDEO = 0
        const val TRACK_AUDIO = 1
        private const val TRACKS = 2
    }
}

object CaptureEncoderSelector {
    private val SOFTWARE_PREFIXES = listOf("OMX.google.", "c2.android.", "OMX.SEC.sw.", "c2.google.")

    fun isSoftwareName(name: String): Boolean = SOFTWARE_PREFIXES.any { name.startsWith(it, ignoreCase = true) } ||
        name.contains(".sw.", ignoreCase = true)

    /** Returns the hardware encoder name for [mime], or null if none exists. */
    fun hardwareEncoderName(mime: String): String? = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .asSequence()
            .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, ignoreCase = true) } }
            .firstOrNull { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated && !info.isSoftwareOnly
                } else {
                    !isSoftwareName(info.name)
                }
            }
            ?.name
    }.getOrNull()

    /** HEVC only when a hardware encoder exists; otherwise H.264. */
    fun resolveMime(requested: CaptureCodec): String {
        if (requested == CaptureCodec.HEVC && hardwareEncoderName(CaptureCodec.HEVC.mime) != null) {
            return CaptureCodec.HEVC.mime
        }
        return CaptureCodec.H264.mime
    }

    @Suppress("unused")
    private val surfaceFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
}

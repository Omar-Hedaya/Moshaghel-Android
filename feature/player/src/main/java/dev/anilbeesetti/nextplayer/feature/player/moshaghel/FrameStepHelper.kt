package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import androidx.media3.common.C
import androidx.media3.common.Player
import kotlin.math.roundToLong

/**
 * Pure-JVM helpers for frame-by-frame stepping (-1 Frame / +1 Frame)
 * using the video track's frame rate (~16ms for 60fps, ~33ms for 30fps).
 */
object FrameStepHelper {
    const val DEFAULT_FRAME_STEP_MS: Long = 33L
    private const val MIN_STEP_MS: Long = 10L
    private const val MAX_STEP_MS: Long = 67L

    fun frameStepMs(fps: Float): Long {
        if (fps <= 0f || fps.isNaN() || fps.isInfinite()) return DEFAULT_FRAME_STEP_MS
        return (1000f / fps).roundToLong().coerceIn(MIN_STEP_MS, MAX_STEP_MS)
    }

    fun stepPositionMs(
        currentPositionMs: Long,
        durationMs: Long,
        fps: Float,
        forward: Boolean,
    ): Long {
        val step = frameStepMs(fps)
        val delta = if (forward) step else -step
        val upper = durationMs.coerceAtLeast(0L)
        return if (upper > 0L) {
            (currentPositionMs + delta).coerceIn(0L, upper)
        } else {
            (currentPositionMs + delta).coerceAtLeast(0L)
        }
    }

    fun stepPlayerFrame(
        player: Player,
        forward: Boolean,
    ) {
        if (!player.isCurrentMediaItemSeekable) return
        val fps = runCatching {
            val videoGroup = player.currentTracks.groups.firstOrNull { group ->
                group.type == C.TRACK_TYPE_VIDEO && group.isSelected
            }
            var detected = 0f
            if (videoGroup != null) {
                for (i in 0 until videoGroup.length) {
                    if (videoGroup.isTrackSelected(i)) {
                        val fr = videoGroup.getTrackFormat(i).frameRate
                        if (fr > 0f && !fr.isNaN() && !fr.isInfinite()) {
                            detected = fr
                            break
                        }
                    }
                }
            }
            if (detected > 0f) detected else 30f
        }.getOrDefault(30f)
        if (player.isPlaying) {
            player.pause()
        }
        val target = stepPositionMs(
            currentPositionMs = player.currentPosition,
            durationMs = player.duration,
            fps = fps,
            forward = forward,
        )
        player.seekTo(target)
    }
}

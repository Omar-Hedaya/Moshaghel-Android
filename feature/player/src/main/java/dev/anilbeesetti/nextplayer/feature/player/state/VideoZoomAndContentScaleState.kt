package dev.anilbeesetti.nextplayer.feature.player.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Constraints
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.listen
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import dev.anilbeesetti.nextplayer.core.common.ZoomPreferencesStore
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.feature.player.extensions.copy
import dev.anilbeesetti.nextplayer.feature.player.extensions.next
import dev.anilbeesetti.nextplayer.feature.player.extensions.videoZoom
import dev.anilbeesetti.nextplayer.feature.player.service.getVideoZoom
import dev.anilbeesetti.nextplayer.feature.player.service.setVideoZoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@UnstableApi
@Composable
fun rememberVideoZoomAndContentScaleState(
    player: Player,
    initialContentScale: VideoContentScale,
    enableZoomGesture: Boolean,
    enablePanGesture: Boolean,
    maxZoom: Float = ZoomPreferencesStore.DEFAULT_MAX_ZOOM,
    onEvent: (VideoZoomEvent) -> Unit = {},
): VideoZoomAndContentScaleState {
    val coroutineScope = rememberCoroutineScope()
    val videoZoomAndContentScaleState = remember(
        player,
        initialContentScale,
        enableZoomGesture,
        enablePanGesture,
        maxZoom,
    ) {
        VideoZoomAndContentScaleState(
            player = player,
            initialContentScale = initialContentScale,
            enableZoomGesture = enableZoomGesture,
            enablePanGesture = enablePanGesture,
            maxZoom = maxZoom,
            onEvent = onEvent,
            coroutineScope = coroutineScope,
        )
    }
    LaunchedEffect(videoZoomAndContentScaleState) { videoZoomAndContentScaleState.observe() }
    return videoZoomAndContentScaleState
}

@Stable
class VideoZoomAndContentScaleState(
    private val player: Player,
    initialContentScale: VideoContentScale,
    private val enableZoomGesture: Boolean = true,
    private val enablePanGesture: Boolean = true,
    private val maxZoom: Float = ZoomPreferencesStore.DEFAULT_MAX_ZOOM,
    private val onEvent: (VideoZoomEvent) -> Unit,
    private val coroutineScope: CoroutineScope,
) {
    companion object Companion {
        private const val MIN_ZOOM = ZoomPreferencesStore.MIN_ZOOM
        private const val CONTENT_SCALE_INDICATOR_DURATION_MS = 1000L
    }

    var videoContentScale: VideoContentScale by mutableStateOf(value = initialContentScale)
        private set

    var zoom: Float by mutableFloatStateOf(value = 1f)
        private set

    var offset: Offset by mutableStateOf(Offset.Zero)
        private set

    var isZooming: Boolean by mutableStateOf(value = false)
        private set

    var showContentScaleIndicator: Boolean by mutableStateOf(value = false)
        private set

    private var showContentScaleJob: Job? = null
    private var zoomRevision = 0L
    private var isZoomReady = player !is MediaController

    fun onVideoContentScaleChanged(newContentScale: VideoContentScale) {
        videoContentScale = newContentScale
        zoom = 1f
        offset = Offset.Zero
        onEvent(VideoZoomEvent.ContentScaleChanged(contentScale = videoContentScale))
        updateVideoScaleMetadataAndSendEvent()
        showContentScaleIndicator()
    }

    fun resetZoom() {
        zoomRevision++
        zoom = 1f
        offset = Offset.Zero
        isZooming = false
        updateVideoScaleMetadataAndSendEvent(zoom = 1f)
    }

    /**
     * Resets transient pinch-to-zoom and pan offsets when screen orientation changes so
     * vertical (9:16) videos recalculate cleanly against the new container bounds.
     * Leaves [videoContentScale] untouched so BEST_FIT (or explicit user choice) is preserved.
     */
    fun resetZoomForOrientationChange() {
        if (zoom == 1f && offset == Offset.Zero && !isZooming) return
        zoomRevision++
        zoom = 1f
        offset = Offset.Zero
        isZooming = false
        updateVideoScaleMetadataAndSendEvent(zoom = 1f)
    }

    private fun showContentScaleIndicator() {
        showContentScaleJob?.cancel()
        showContentScaleIndicator = true
        showContentScaleJob = coroutineScope.launch {
            delay(timeMillis = CONTENT_SCALE_INDICATOR_DURATION_MS)
            showContentScaleIndicator = false
            showContentScaleJob = null
        }
    }

    fun switchToNextVideoContentScale() {
        onVideoContentScaleChanged(videoContentScale.next())
    }

    fun onZoomPanGesture(constraints: Constraints, panChange: Offset, zoomChange: Float) {
        if (player.duration == C.TIME_UNSET) return
        if (!enableZoomGesture || !isZoomReady) return

        isZooming = true
        zoomRevision++
        zoom = (zoom * zoomChange).coerceIn(
            minimumValue = MIN_ZOOM,
            maximumValue = maxZoom,
        )

        if (zoom <= 1.0f) {
            offset = Offset.Zero
        } else if (enablePanGesture || zoomChange == 1f) {
            val (clampedX, clampedY) = ZoomPreferencesStore.clampPanOffset(
                offsetX = offset.x + zoom * panChange.x,
                offsetY = offset.y + zoom * panChange.y,
                scale = zoom,
                containerWidth = constraints.maxWidth.toFloat(),
                containerHeight = constraints.maxHeight.toFloat(),
            )
            offset = Offset(
                x = clampedX,
                y = clampedY,
            )
        }
    }

    fun onZoomPanGestureEnd() {
        if (!isZooming) return
        isZooming = false
        updateVideoScaleMetadataAndSendEvent()
    }

    suspend fun observe(): Unit = coroutineScope {
        var refresh: Job? = null

        fun refreshZoom() {
            refresh?.cancel()
            offset = Offset.Zero
            isZooming = false
            val fallback = player.currentMediaItem?.mediaMetadata?.videoZoom ?: 1f
            if (player is MediaController) {
                isZoomReady = false
                val revision = zoomRevision
                refresh = launch {
                    val savedZoom = player.getVideoZoom()
                    if (zoomRevision == revision) {
                        zoom = savedZoom?.takeIf { it > 0f } ?: fallback.takeIf { it > 0f } ?: 1f
                    }
                    isZoomReady = true
                }
            } else {
                zoom = fallback.takeIf { it > 0f } ?: 1f
            }
        }

        refreshZoom()
        player.listen { events ->
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                (player !is MediaController && events.contains(Player.EVENT_MEDIA_METADATA_CHANGED))
            ) {
                offset = Offset.Zero
                isZooming = false
                refreshZoom()
            }
        }
    }

    private fun updateVideoScaleMetadataAndSendEvent(zoom: Float = this.zoom) {
        val currentMediaItem = player.currentMediaItem ?: return
        zoomRevision++
        if (player is MediaController) {
            player.setVideoZoom(zoom)
        } else {
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                currentMediaItem.copy(videoZoom = zoom),
            )
        }
        onEvent(
            VideoZoomEvent.ZoomChanged(
                mediaItem = currentMediaItem,
                zoom = zoom,
            ),
        )
    }
}

sealed interface VideoZoomEvent {
    data class ContentScaleChanged(val contentScale: VideoContentScale) : VideoZoomEvent
    data class ZoomChanged(val mediaItem: MediaItem, val zoom: Float) : VideoZoomEvent
}

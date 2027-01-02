package dev.anilbeesetti.nextplayer.feature.player

import android.os.Bundle
import android.view.Display.HdrCapabilities
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.anilbeesetti.nextplayer.core.common.ZoomPreferencesStore
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.model.playbackDynamicRangeLabel
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.AbLoopDialog
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.AbLoopPoints
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.ActiveToolDialog
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.AudioOnlyDimOverlay
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.BookmarksDialog
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.CleanScreenshotHelper
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.LocalPlayerTools
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.PlayerToolsController
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.ScreenshotPreviewBanner
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.SleepTimerDialog
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.SleepTimerMode
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.formatTimestamp
import dev.anilbeesetti.nextplayer.feature.player.state.ControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.PlayerOrientationEffect
import dev.anilbeesetti.nextplayer.feature.player.state.rememberBrightnessState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberControlsVisibilityState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberCuesState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberDisplayHdrTypes
import dev.anilbeesetti.nextplayer.feature.player.state.rememberErrorState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberPictureInPictureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSeekGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberSubtitlePositionState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberTapGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVideoZoomAndContentScaleState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVolumeAndBrightnessGestureState
import dev.anilbeesetti.nextplayer.feature.player.state.rememberVolumeState
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerErrorDialogs
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerGestures
import dev.anilbeesetti.nextplayer.feature.player.ui.PlayerVerticalGestureIndicators
import dev.anilbeesetti.nextplayer.feature.player.ui.SubtitleConfiguration
import dev.anilbeesetti.nextplayer.feature.player.ui.preview.rememberPreviewPlayer
import dev.anilbeesetti.nextplayer.feature.player.utils.PlayerApi
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

val LocalControlsVisibilityState = compositionLocalOf<ControlsVisibilityState?> { null }
val LocalUseMaterialYouControls = compositionLocalOf { false }

@OptIn(UnstableApi::class)
@Composable
internal fun MediaPlayerScreen(
    viewModel: PlayerViewModel,
    player: Player?,
    api: PlayerApi? = null,
    sessionExtras: Bundle = Bundle.EMPTY,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    MediaPlayerContent(
        player = player,
        state = state,
        onAction = viewModel::onAction,
        api = api,
        sessionExtras = sessionExtras,
    )
}

@OptIn(UnstableApi::class)
@Composable
internal fun MediaPlayerContent(
    player: Player?,
    state: PlayerUiState,
    onAction: (PlayerAction) -> Unit,
    api: PlayerApi? = null,
    sessionExtras: Bundle = Bundle.EMPTY,
) {
    val playerPreferences = state.playerPreferences
    val isPreview = LocalInspectionMode.current
    // Layout previews have neither a PlayerActivity nor a live video/audio session.
    val volumeState = if (!isPreview) {
        rememberVolumeState(
            player = player,
            showVolumePanelIfHeadsetIsOn = playerPreferences.showSystemVolumePanel,
        )
    } else {
        null
    }
    if (player == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val context = LocalContext.current
    val displayHdrTypes = rememberDisplayHdrTypes()
    val videoDynamicRange = state.decoderServiceState.videoDynamicRange
        .takeIf { api?.videoVisible != false }
    val supportsCurrentHdr = videoDynamicRange?.isSupportedHdr(displayHdrTypes) == true
    val canToggleHdr = supportsCurrentHdr && state.decoderServiceState.canToggleHdr
    val dynamicRangeLabelRes = videoDynamicRange?.playbackDynamicRangeLabel(
        outputRange = state.decoderServiceState.outputDynamicRange,
        displayHdrTypes = displayHdrTypes,
    )

    val controlsVisibilityState = rememberControlsVisibilityState(
        player = player,
        hideAfter = playerPreferences.controllerAutoHideTimeout.seconds,
    )
    val tapGestureState = rememberTapGestureState(
        player = player,
        doubleTapGesture = playerPreferences.doubleTapGesture,
        seekIncrementMillis = playerPreferences.seekIncrement.seconds.inWholeMilliseconds,
        useLongPressGesture = playerPreferences.useLongPressControls,
        longPressSpeed = playerPreferences.longPressControlsSpeed,
    )
    val seekGestureState = rememberSeekGestureState(
        player = player,
        sensitivity = playerPreferences.seekSensitivity,
        enableSeekGesture = playerPreferences.useSeekControls,
    )
    val pictureInPictureState = if (!isPreview) {
        rememberPictureInPictureState(
            player = player,
            autoEnter = playerPreferences.autoPip,
        )
    } else {
        null
    }
    val maxZoom = remember { ZoomPreferencesStore.loadMaxZoom(context) }
    val videoZoomAndContentScaleState = rememberVideoZoomAndContentScaleState(
        player = player,
        initialContentScale = api?.videoContentScale ?: playerPreferences.playerVideoZoom,
        enableZoomGesture = playerPreferences.useZoomControls,
        enablePanGesture = playerPreferences.enablePanGesture,
        maxZoom = maxZoom,
        onEvent = { onAction(PlayerAction.OnVideoZoomEvent(event = it)) },
    )
    val brightnessState = if (!isPreview) rememberBrightnessState() else null
    val volumeAndBrightnessGestureState = if (volumeState != null && brightnessState != null) {
        rememberVolumeAndBrightnessGestureState(
            volumeState = volumeState,
            brightnessState = brightnessState,
            enableVolumeGesture = playerPreferences.enableVolumeSwipeGesture,
            enableBrightnessGesture = playerPreferences.enableBrightnessSwipeGesture,
            volumeGestureSensitivity = playerPreferences.volumeGestureSensitivity,
            brightnessGestureSensitivity = playerPreferences.brightnessGestureSensitivity,
        )
    } else {
        null
    }
    if (!isPreview) {
        PlayerOrientationEffect(
            player = player,
            screenOrientation = playerPreferences.playerScreenOrientation,
            orientationOverride = api?.orientation,
        )
    }
    val errorState = rememberErrorState(player = player)
    val cuesState = rememberCuesState(player = player)
    val subtitlePositionState = rememberSubtitlePositionState(
        savedOffsetY = playerPreferences.subtitleOffsetY,
        onPositionSaved = { onAction(PlayerAction.UpdateSubtitleOffset(it)) },
    )
    val hapticFeedback = LocalHapticFeedback.current
    var wasDraggingSubtitle by remember { mutableStateOf(false) }
    LaunchedEffect(subtitlePositionState.isDragging) {
        if (subtitlePositionState.isDragging) {
            wasDraggingSubtitle = true
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            controlsVisibilityState.hideControls()
        } else if (wasDraggingSubtitle) {
            wasDraggingSubtitle = false
            controlsVisibilityState.showControls()
        }
    }

    LaunchedEffect(pictureInPictureState?.isInPictureInPictureMode) {
        if (pictureInPictureState?.isInPictureInPictureMode == true) {
            controlsVisibilityState.hideControls()
        }
    }
    LaunchedEffect(tapGestureState.isLongPressGestureInAction) {
        if (tapGestureState.isLongPressGestureInAction) controlsVisibilityState.hideControls()
    }
    if (brightnessState != null) {
        LifecycleEventEffect(Lifecycle.Event.ON_START) {
            if (playerPreferences.rememberPlayerBrightness) {
                brightnessState.setBrightness(playerPreferences.playerBrightness)
            }
        }
        LaunchedEffect(brightnessState.currentBrightness) {
            if (playerPreferences.rememberPlayerBrightness) {
                onAction(PlayerAction.UpdatePlayerBrightness(brightnessState.currentBrightness))
            }
        }
    }

    val playerTools = remember(context) { PlayerToolsController(context) }
    DisposableEffect(player) {
        val currentKey = player.currentMediaItem?.localConfiguration?.uri?.toString()
            ?: player.currentMediaItem?.mediaId
        playerTools.updateMediaKey(currentKey)
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                if (playerTools.sleepTimerMode == SleepTimerMode.EndOfVideo) {
                    player.pause()
                    playerTools.sleepTimerMode = SleepTimerMode.Off
                    Toast.makeText(
                        context,
                        context.getString(R.string.sleep_timer_expired),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                val newKey = mediaItem?.localConfiguration?.uri?.toString() ?: mediaItem?.mediaId
                playerTools.updateMediaKey(newKey)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    playerTools.recordCompletedVideo()
                    if (playerTools.sleepTimerMode == SleepTimerMode.EndOfVideo) {
                        player.pause()
                        playerTools.sleepTimerMode = SleepTimerMode.Off
                        Toast.makeText(
                            context,
                            context.getString(R.string.sleep_timer_expired),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(
        player,
        state.decoderServiceState.videoMode,
    ) {
        val decoderLabel = when (state.decoderServiceState.videoMode) {
            dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HW_PLUS -> "HW+"
            dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.FFMPEG -> "SW"
            else -> "HW"
        }
        while (true) {
            delay(1_000L)
            if (player.isPlaying) {
                playerTools.recordWatchSecond(decoderLabel)
            }
        }
    }
    LaunchedEffect(
        player,
        playerTools.skipOffsets,
    ) {
        while (true) {
            val offsets = playerTools.skipOffsets
            if (player.isPlaying && (offsets.introSeconds > 0 || offsets.outroSeconds > 0)) {
                val pos = player.currentPosition
                val duration = player.duration
                val introMs = offsets.introSeconds * 1_000L
                val outroMs = offsets.outroSeconds * 1_000L
                if (
                    introMs > 0L &&
                    !playerTools.introSkippedForCurrentMedia &&
                    pos in 0L until introMs &&
                    (duration <= 0L || introMs < duration)
                ) {
                    playerTools.introSkippedForCurrentMedia = true
                    player.seekTo(introMs)
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.skip_intro_applied,
                            offsets.introSeconds,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else if (
                    outroMs > 0L &&
                    duration > outroMs &&
                    pos >= duration - outroMs &&
                    player.hasNextMediaItem()
                ) {
                    player.seekToNextMediaItem()
                }
            }
            delay(500L)
        }
    }
    LaunchedEffect(playerTools.sleepTimerMode) {
        val mode = playerTools.sleepTimerMode
        if (mode is SleepTimerMode.Countdown) {
            if (mode.remainingSeconds <= 0L) {
                player.pause()
                player.volume = 1f
                playerTools.sleepTimerMode = SleepTimerMode.Off
                Toast.makeText(
                    context,
                    context.getString(R.string.sleep_timer_expired),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                player.volume = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                    .SleepTimerFadeHelper.computeFadeVolume(mode.remainingSeconds)
                delay(1_000L)
                val current = playerTools.sleepTimerMode
                if (current is SleepTimerMode.Countdown) {
                    playerTools.sleepTimerMode = SleepTimerMode.Countdown(
                        remainingSeconds = (current.remainingSeconds - 1L).coerceAtLeast(0L),
                    )
                }
            }
        } else {
            player.volume = 1f
        }
    }
    LaunchedEffect(
        player,
        playerTools.abLoopPoints,
    ) {
        val points = playerTools.abLoopPoints
        if (points.isActive) {
            val pointA = points.pointAMs ?: return@LaunchedEffect
            val pointB = points.pointBMs ?: return@LaunchedEffect
            while (playerTools.abLoopPoints.isActive) {
                if (player.isPlaying && player.currentPosition >= pointB) {
                    player.seekTo(pointA)
                }
                delay(150L)
            }
        }
    }
    LaunchedEffect(playerTools.lastScreenshotUri) {
        if (playerTools.lastScreenshotUri != null) {
            delay(5_000L)
            playerTools.lastScreenshotUri = null
        }
    }

    CompositionLocalProvider(LocalPlayerTools provides playerTools) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (pictureInPictureState != null) {
            PlayerContentFrame(
                player = player,
                pictureInPictureState = pictureInPictureState,
                videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                videoVisible = api?.videoVisible ?: true,
                displayAspectRatio = api?.displayAspectRatio,
                cuesState = cuesState,
                subtitlePositionState = subtitlePositionState,
                subtitleConfiguration = SubtitleConfiguration(
                    useSystemCaptionStyle = playerPreferences.useSystemCaptionStyle,
                    showBackground = playerPreferences.subtitleBackground,
                    font = playerPreferences.subtitleFont,
                    textSize = playerPreferences.subtitleTextSize,
                    textBold = playerPreferences.subtitleTextBold,
                    applyEmbeddedStyles = playerPreferences.applyEmbeddedStyles,
                    useMaterialYouControls = playerPreferences.useMaterialYouControls,
                    controlsVisible = controlsVisibilityState.controlsVisible &&
                        !controlsVisibilityState.controlsLocked,
                ),
            )
            if (volumeAndBrightnessGestureState != null) {
                PlayerGestures(
                    controlsVisibilityState = controlsVisibilityState,
                    tapGestureState = tapGestureState,
                    pictureInPictureState = pictureInPictureState,
                    seekGestureState = seekGestureState,
                    videoZoomAndContentScaleState = videoZoomAndContentScaleState,
                    volumeAndBrightnessGestureState = volumeAndBrightnessGestureState,
                    subtitlePositionState = subtitlePositionState,
                    hasSubtitles = cuesState.currentCues?.cues?.isNotEmpty() == true,
                    canRepositionSubtitles = cuesState.canReposition,
                )
            }
        }
        MediaPlayerControls(
            player = player,
            state = state,
            onAction = onAction,
            controlsVisibilityState = controlsVisibilityState,
            tapGestureState = tapGestureState,
            seekGestureState = seekGestureState,
            videoZoomAndContentScaleState = videoZoomAndContentScaleState,
            dpadUpDown = api?.dpadUpDown,
            dynamicRangeLabelRes = dynamicRangeLabelRes,
            onHdrEnabledChange = if (canToggleHdr) {
                { enabled -> onAction(PlayerAction.SetHdrEnabled(enabled)) }
            } else {
                null
            },
            canConvertDolbyVision = HdrCapabilities.HDR_TYPE_HDR10_PLUS in displayHdrTypes &&
                HdrCapabilities.HDR_TYPE_DOLBY_VISION !in displayHdrTypes,
            isInPictureInPicture = pictureInPictureState?.isInPictureInPictureMode == true,
            isPipSupported = pictureInPictureState?.isPipSupported == true,
            sessionExtras = sessionExtras,
            onPictureInPictureClick = {
                pictureInPictureState?.let {
                    if (!it.hasPipPermission) {
                        Toast.makeText(
                            context,
                            R.string.enable_pip_from_settings,
                            Toast.LENGTH_SHORT,
                        ).show()
                        it.openPictureInPictureSettings()
                    } else {
                        it.enterPictureInPictureMode()
                    }
                }
            },
        )
        if (volumeAndBrightnessGestureState != null && volumeState != null &&
            brightnessState != null
        ) {
            PlayerVerticalGestureIndicators(
                activeGesture = volumeAndBrightnessGestureState.activeGesture,
                volumePercentage = volumeState.volumePercentage,
                maxVolumePercentage = volumeState.maxVolumePercentage,
                brightnessPercentage = brightnessState.brightnessPercentage,
                useMaterialYouControls = playerPreferences.useMaterialYouControls,
            )
        }
        playerTools.lastScreenshotUri?.let { screenshotUri ->
            ScreenshotPreviewBanner(
                uri = screenshotUri,
                onOpen = {
                    CleanScreenshotHelper.openScreenshot(
                        context = context,
                        uri = screenshotUri,
                    )
                },
                onDismiss = { playerTools.lastScreenshotUri = null },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        run {
            val currentMediaId = player.currentMediaItem?.mediaId
            var pillDismissedFor by remember(currentMediaId) { mutableStateOf(false) }
            val hasAnyTextTrack = remember(player.currentTracks, currentMediaId) {
                player.currentTracks.groups.any { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
            }
            if (!hasAnyTextTrack &&
                !pillDismissedFor &&
                playerTools.lastScreenshotUri == null &&
                !playerTools.isAudioOnlyDimActive &&
                !playerTools.isSmartLockActive &&
                !playerTools.isPocketModeActive &&
                pictureInPictureState?.isInPictureInPictureMode != true &&
                controlsVisibilityState.controlsVisible &&
                !controlsVisibilityState.controlsLocked
            ) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f),
                    contentColor = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 112.dp),
                    onClick = {
                        pillDismissedFor = true
                        playerTools.activeDialog = ActiveToolDialog.AUTO_SUBTITLES
                    },
                ) {
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.subtitle_generate_arabic_pill),
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (playerTools.isAudioOnlyDimActive) {
            AudioOnlyDimOverlay(
                title = player.mediaMetadata.title?.toString().orEmpty(),
                isPlaying = player.isPlaying,
                sleepTimerMode = playerTools.sleepTimerMode,
                onTogglePlayPause = {
                    if (player.isPlaying) player.pause() else player.play()
                },
                onDismiss = { playerTools.isAudioOnlyDimActive = false },
            )
        }
        if (playerTools.isSmartLockActive) {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SmartScreenLockOverlay(
                onUnlock = { playerTools.isSmartLockActive = false },
            )
        }
        playerTools.scrubPreviewPositionMs?.let { scrubPos ->
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.ScrubPreviewOverlay(
                mediaUri = playerTools.currentMediaUri,
                positionMs = scrubPos,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        dev.anilbeesetti.nextplayer.feature.player.moshaghel.LectureModeController(
            active = playerTools.isLectureModeActive,
            onExit = { playerTools.isLectureModeActive = false },
            modifier = Modifier.align(Alignment.TopEnd),
        )
        if (playerTools.showColorFilterDialog) {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.VideoColorFilterDialog(
                filter = playerTools.videoColorFilter,
                onChange = { playerTools.videoColorFilter = it },
                onDismiss = { playerTools.showColorFilterDialog = false },
            )
        }
        run {
            var remoteServer by remember {
                mutableStateOf<dev.anilbeesetti.nextplayer.feature.player.moshaghel.WifiRemoteServer?>(null)
            }
            var remoteUrl by remember { mutableStateOf<String?>(null) }
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose {
                    runCatching { remoteServer?.stop() }
                    remoteServer = null
                    remoteUrl = null
                }
            }
            if (playerTools.showWifiRemoteDialog) {
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.WifiRemoteDialog(
                    serverUrl = remoteUrl,
                    onStart = {
                        runCatching {
                            val srv = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .WifiRemoteServer.createForPlayer(
                                    context = context,
                                    player = player,
                                )
                            srv.start()
                            remoteServer = srv
                            val ip = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .WifiRemoteServer.findLocalIpAddress()
                            remoteUrl = "http://$ip:${srv.listeningPort}"
                        }
                    },
                    onStop = {
                        runCatching { remoteServer?.stop() }
                        remoteServer = null
                        remoteUrl = null
                    },
                    onDismiss = { playerTools.showWifiRemoteDialog = false },
                )
            }
        }
        run {
            var lrcLines by remember {
                mutableStateOf<List<dev.anilbeesetti.nextplayer.feature.player.moshaghel.LrcLine>>(emptyList())
            }
            var lrcPosMs by remember { mutableStateOf(0L) }
            val lrcPicker = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    lrcLines = dev.anilbeesetti.nextplayer.feature.player.moshaghel.LrcParser
                        .loadFromUri(context, uri)
                }
            }
            LaunchedEffect(playerTools.showLyricsDialog) {
                if (playerTools.showLyricsDialog && lrcLines.isEmpty()) {
                    val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
                    val matched = dev.anilbeesetti.nextplayer.feature.player.moshaghel.LrcParser
                        .findMatchingLrcInSubtitles(context, title)
                    if (matched != null) {
                        lrcLines = dev.anilbeesetti.nextplayer.feature.player.moshaghel.LrcParser
                            .loadFromUri(context, android.net.Uri.fromFile(matched))
                    }
                }
                while (playerTools.showLyricsDialog) {
                    lrcPosMs = player.currentPosition
                    delay(250L)
                }
            }
            if (playerTools.showLyricsDialog) {
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.SyncedLyricsDialog(
                    lines = lrcLines,
                    currentPositionMs = lrcPosMs,
                    onSeekTo = { ts ->
                        if (player.isCurrentMediaItemSeekable) {
                            player.seekTo(ts)
                            lrcPosMs = ts
                        }
                    },
                    onPickLrcFile = { lrcPicker.launch(arrayOf("*/*")) },
                    onDismiss = { playerTools.showLyricsDialog = false },
                )
            }
        }
        run {
            var partyServer by remember {
                mutableStateOf<dev.anilbeesetti.nextplayer.feature.player.moshaghel.WatchPartyServer?>(null)
            }
            var hostUrl by remember { mutableStateOf<String?>(null) }
            var roomCode by remember { mutableStateOf<String?>(null) }
            var joinedTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose {
                    runCatching { partyServer?.stop() }
                    partyServer = null
                }
            }

            LaunchedEffect(joinedTarget) {
                val target = joinedTarget ?: return@LaunchedEffect
                while (joinedTarget != null) {
                    val state = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        dev.anilbeesetti.nextplayer.feature.player.moshaghel.WatchPartyServer
                            .fetchState(target.first, target.second)
                    }
                    if (state != null) {
                        if (state.isPlaying && !player.isPlaying) player.play()
                        if (!state.isPlaying && player.isPlaying) player.pause()
                        if (kotlin.math.abs(player.currentPosition - state.positionMs) > 2_000L &&
                            player.isCurrentMediaItemSeekable
                        ) {
                            player.seekTo(state.positionMs)
                        }
                    }
                    delay(1_500L)
                }
            }

            if (playerTools.showWatchPartyDialog) {
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.WatchPartyDialog(
                    hostUrl = hostUrl,
                    roomCode = roomCode,
                    isJoined = joinedTarget != null,
                    onStartHost = {
                        runCatching {
                            val srv = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .WatchPartyServer(
                                    getPlaybackState = { player.isPlaying to player.currentPosition },
                                    onRemoteCommand = { playing, pos ->
                                        pos?.let { if (player.isCurrentMediaItemSeekable) player.seekTo(it) }
                                        when (playing) {
                                            true -> player.play()
                                            false -> player.pause()
                                            null -> Unit
                                        }
                                    },
                                )
                            srv.start()
                            partyServer = srv
                            val ip = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .WifiRemoteServer.findLocalIpAddress()
                            hostUrl = "http://$ip:${srv.listeningPort}"
                            roomCode = srv.roomCode
                        }
                    },
                    onStopHost = {
                        runCatching { partyServer?.stop() }
                        partyServer = null
                        hostUrl = null
                        roomCode = null
                    },
                    onJoinRoom = { url, code -> joinedTarget = url to code },
                    onLeaveRoom = { joinedTarget = null },
                    onDismiss = { playerTools.showWatchPartyDialog = false },
                )
            }

            if (playerTools.showSkipIntroDialog) {
                val folderKey = playerTools.currentMediaUri?.path?.substringBeforeLast('/')
                    ?: "default_folder"
                val initial = remember(folderKey) {
                    dev.anilbeesetti.nextplayer.core.common.SkipIntroOutroStore
                        .loadForFolder(context, folderKey)
                }
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.SkipIntroOutroDialog(
                    initial = initial,
                    onSave = { updated ->
                        dev.anilbeesetti.nextplayer.core.common.SkipIntroOutroStore
                            .saveForFolder(context, folderKey, updated)
                    },
                    onDismiss = { playerTools.showSkipIntroDialog = false },
                )
            }
            if (playerTools.showMediaTagsDialog) {
                val uriKey = playerTools.currentMediaUri?.toString()
                val initialTag = remember(uriKey) {
                    dev.anilbeesetti.nextplayer.core.common.MediaTagsStore.load(context, uriKey)
                }
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.MediaTagsEditorDialog(
                    initial = initialTag,
                    onSave = { updated ->
                        dev.anilbeesetti.nextplayer.core.common.MediaTagsStore
                            .save(context, uriKey, updated)
                    },
                    onDismiss = { playerTools.showMediaTagsDialog = false },
                )
            }
            if (playerTools.isPocketModeActive) {
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.PocketModeOverlay(
                    onUnlock = { playerTools.isPocketModeActive = false },
                )
            }
            if (playerTools.showAudioVisualizer && !playerTools.isPocketModeActive) {
                val sessionId = runCatching {
                    (player as? androidx.media3.exoplayer.ExoPlayer)?.audioSessionId ?: 0
                }.getOrDefault(0)
                dev.anilbeesetti.nextplayer.feature.player.moshaghel.AudioVisualizerOverlay(
                    audioSessionId = sessionId,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 96.dp),
                )
            }
            run {
                val mixer = remember {
                    dev.anilbeesetti.nextplayer.feature.player.moshaghel.FocusAudioMixer()
                }
                var focusType by remember {
                    mutableStateOf(
                        dev.anilbeesetti.nextplayer.feature.player.moshaghel.FocusSoundType.OFF,
                    )
                }
                var focusVol by remember { mutableStateOf(0.25f) }
                androidx.compose.runtime.DisposableEffect(Unit) {
                    onDispose { mixer.stop() }
                }
                if (playerTools.showFocusMixerDialog) {
                    dev.anilbeesetti.nextplayer.feature.player.moshaghel.FocusAudioMixerDialog(
                        selected = focusType,
                        volume = focusVol,
                        onSelectType = { type ->
                            focusType = type
                            mixer.start(type, focusVol)
                        },
                        onVolumeChange = { vol ->
                            focusVol = vol
                            mixer.setVolume(vol)
                        },
                        onDismiss = { playerTools.showFocusMixerDialog = false },
                    )
                }
            }
        }
        if (!playerTools.resourceHintDismissed && !playerTools.isAudioOnlyDimActive) {
            val isSw = state.decoderServiceState.videoMode ==
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.FFMPEG
            val fileSizeBytes = remember(playerTools.currentMediaUri) {
                val uri = playerTools.currentMediaUri
                if (uri?.scheme == "file") {
                    uri.path?.let { java.io.File(it).length() } ?: 0L
                } else {
                    0L
                }
            }
            val isLarge = fileSizeBytes >= 1_500L * 1024L * 1024L
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.ResourceHintBanner(
                isLargeFile = isLarge,
                isSoftwareDecoder = isSw,
                onDismiss = { playerTools.resourceHintDismissed = true },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        if (!playerTools.lowBatteryHintDismissed && !playerTools.isAudioOnlyDimActive) {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.LowBatteryGuardBanner(
                onDismiss = { playerTools.lowBatteryHintDismissed = true },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        if (!playerTools.trackMismatchHintDismissed && !playerTools.isAudioOnlyDimActive) {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.TrackMismatchHintBanner(
                player = player,
                preferredLang = java.util.Locale.getDefault().language.ifBlank { "ar" },
                onDismiss = { playerTools.trackMismatchHintDismissed = true },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        if (playerTools.showDiagnosticsOverlay) {
            val diagDecoder = when (state.decoderServiceState.videoMode) {
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HARDWARE -> "HW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HW_PLUS -> "HW+"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.FFMPEG -> "SW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.AUTO, null -> "AUTO"
            }
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.PlaybackDiagnosticsOverlay(
                player = player,
                decoderLabel = diagDecoder,
                onDismiss = { playerTools.showDiagnosticsOverlay = false },
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        dev.anilbeesetti.nextplayer.feature.player.moshaghel.AutoPauseOnNoisyEffect(
            player = player,
        )
        dev.anilbeesetti.nextplayer.feature.player.moshaghel.ExtraDimOverlay(
            dimAlpha = playerTools.extraDimAlpha,
        )
        androidx.compose.runtime.LaunchedEffect(
            playerTools.audioProfile,
            playerTools.currentMediaUri,
        ) {
            val exo = player as? androidx.media3.exoplayer.ExoPlayer ?: return@LaunchedEffect
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.AudioEffectsApplier.applyProfile(
                audioSessionId = exo.audioSessionId,
                profile = playerTools.audioProfile,
            )
        }
    }

    when (playerTools.activeDialog) {
        ActiveToolDialog.SLEEP_TIMER -> {
            SleepTimerDialog(
                currentMode = playerTools.sleepTimerMode,
                onSelectMinutes = { minutes ->
                    playerTools.sleepTimerMode = SleepTimerMode.Countdown(
                        remainingSeconds = minutes * 60L,
                    )
                },
                onSelectEndOfVideo = {
                    playerTools.sleepTimerMode = SleepTimerMode.EndOfVideo
                },
                onSelectEndOfChapter = {
                    playerTools.sleepTimerMode = SleepTimerMode.EndOfChapter
                },
                onClear = {
                    playerTools.sleepTimerMode = SleepTimerMode.Off
                },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.AB_LOOP -> {
            AbLoopDialog(
                points = playerTools.abLoopPoints,
                currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                onSetA = { pos ->
                    playerTools.abLoopPoints = playerTools.abLoopPoints.withPointA(pos)
                },
                onSetB = { pos ->
                    playerTools.abLoopPoints.withPointB(pos)?.let { updated ->
                        playerTools.abLoopPoints = updated
                    }
                },
                onClear = { playerTools.abLoopPoints = AbLoopPoints() },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.BOOKMARKS -> {
            val defaultLabel = context.getString(R.string.bookmarks)
            BookmarksDialog(
                bookmarks = playerTools.bookmarks,
                currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                onAddBookmark = { customTitle ->
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val saved = playerTools.addBookmark(
                        positionMs = pos,
                        defaultLabelPrefix = defaultLabel,
                        customLabel = customTitle,
                    )
                    if (saved != null) {
                        Toast.makeText(
                            context,
                            context.getString(
                                R.string.bookmark_saved,
                                formatTimestamp(pos),
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onJumpToBookmark = { pos ->
                    if (player.isCurrentMediaItemSeekable) {
                        player.seekTo(pos)
                    }
                },
                onDeleteBookmark = { id -> playerTools.deleteBookmark(id) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.TECH_INFO -> {
            val videoDecoderLabel = when (state.decoderServiceState.videoMode) {
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HARDWARE -> "HW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HW_PLUS -> "HW+"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.FFMPEG -> "SW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.AUTO, null -> "AUTO"
            }
            val audioDecoderLabel = when (state.decoderServiceState.audioMode) {
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HARDWARE -> "HW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.HW_PLUS -> "HW+"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.FFMPEG -> "SW"
                dev.anilbeesetti.nextplayer.feature.player.model.DecoderMode.AUTO, null -> "AUTO"
            }
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.TechInfoDialog(
                player = player,
                videoDecoderLabel = videoDecoderLabel,
                audioDecoderLabel = audioDecoderLabel,
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.AUDIO_SWITCHER -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.AudioQuickSwitchDialog(
                player = player,
                onSelectTrack = { index ->
                    playerTools.rememberAudioTrack(index)
                    Toast.makeText(
                        context,
                        context.getString(R.string.audio_track_remembered),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SKIP_OFFSETS -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SkipOffsetsDialog(
                initialOffsets = playerTools.skipOffsets,
                onSave = { offsets ->
                    playerTools.saveSkipOffsets(offsets)
                    Toast.makeText(
                        context,
                        context.getString(R.string.skip_offsets_saved),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.WATCH_STATS -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.WatchStatsDialog(
                stats = playerTools.watchStats,
                onReset = { playerTools.resetWatchStats() },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.AUTO_SUBTITLES -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.OfflineAutoSubtitleDialog(
                player = player,
                mediaTools = playerTools,
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SILENCE_SKIP -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SilenceSkipDialog(
                settings = playerTools.silenceSkipSettings,
                onSave = { updated -> playerTools.saveSilenceSkip(updated) },
                onResetSaved = { playerTools.resetSilenceSaved() },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.AUDIO_PROFILE -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.AudioProfileDialog(
                initialProfile = playerTools.audioProfile,
                onSave = { updated -> playerTools.saveAudioProfile(updated) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SLOW_MO_PITCH -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SlowMoPitchDialog(
                player = player,
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.CROSS_FILE_JUMP -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.CrossFileJumpDialog(
                player = player,
                currentUri = playerTools.currentMediaUri,
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.CROP_ZOOM -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.CropZoomDialog(
                initialFrame = playerTools.cropZoomFrame,
                onSave = { updated -> playerTools.saveCropZoom(updated) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.BACKGROUND_AUDIO -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.BackgroundAudioDialog(
                settings = playerTools.backgroundAudioSettings,
                onSave = { updated -> playerTools.saveBackgroundAudio(updated) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SUB_LANG_STYLE -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.PerLanguageSubtitleDialog(
                context = context,
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.DUAL_SUBTITLE -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.DualSubtitleDialog(
                state = playerTools.dualSubtitleState,
                onSave = { updated -> playerTools.dualSubtitleState = updated },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SMART_PIP -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SmartPipControlsDialog(
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.SUBTITLE_SEARCH -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.SubtitleSearchDialog(
                mediaUri = playerTools.currentMediaUri,
                onJumpToMs = { pos ->
                    if (player.isCurrentMediaItemSeekable) player.seekTo(pos)
                },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.VIDEO_NOTES -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.VideoNotesDialog(
                notes = playerTools.videoNotes,
                currentPositionMs = player.currentPosition.coerceAtLeast(0L),
                onAddNote = { text ->
                    playerTools.addVideoNote(
                        positionMs = player.currentPosition.coerceAtLeast(0L),
                        text = text,
                    )
                },
                onJumpToNote = { pos ->
                    if (player.isCurrentMediaItemSeekable) player.seekTo(pos)
                },
                onDeleteNote = { id -> playerTools.deleteVideoNote(id) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.EXTRA_DIM -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.ExtraDimDialog(
                currentAlpha = playerTools.extraDimAlpha,
                onAlphaChange = { alpha -> playerTools.extraDimAlpha = alpha },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        ActiveToolDialog.HOLD_SPEED_BOOST -> {
            dev.anilbeesetti.nextplayer.feature.player.moshaghel.HoldSpeedBoostDialog(
                currentSpeed = playerTools.holdSpeedBoost,
                onSelectSpeed = { speed -> playerTools.saveHoldSpeedBoost(speed) },
                onDismiss = { playerTools.activeDialog = null },
            )
        }

        null -> Unit
    }
    }

    if (api?.suppressErrorMessage != true) {
        PlayerErrorDialogs(
            decoderRecoveryState = state.decoderServiceState.recoveryState,
            playbackError = errorState.playbackError,
            hasNextMediaItem = player.hasNextMediaItem(),
            onTryDecoderFallback = { onAction(PlayerAction.TryDecoderFallback) },
            onPlayNextVideo = {
                errorState.dismiss()
                player.seekToNext()
                player.play()
            },
            onExit = {
                errorState.dismiss()
                onAction(PlayerAction.NavigateUp)
            },
        )
    }
}

@OptIn(UnstableApi::class)
@Preview(
    name = "Landscape",
    widthDp = 960,
    heightDp = 540,
)
@Preview(
    name = "Portrait",
    widthDp = 540,
    heightDp = 960,
)
@Composable
private fun MediaPlayerContentPreview() {
    NextPlayerTheme(darkTheme = true) {
        MediaPlayerContent(
            player = rememberPreviewPlayer(),
            state = PlayerUiState(),
            onAction = {},
        )
    }
}

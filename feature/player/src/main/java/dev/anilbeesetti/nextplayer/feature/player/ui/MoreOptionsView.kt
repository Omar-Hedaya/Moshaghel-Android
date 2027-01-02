package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.InputMode
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.requestFocusUntilLanded
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.ActiveToolDialog
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.CleanScreenshotHelper
import dev.anilbeesetti.nextplayer.feature.player.moshaghel.LocalPlayerTools
import dev.anilbeesetti.nextplayer.feature.player.ui.controls.PlayerTopAction
import kotlinx.coroutines.launch

@Composable
fun BoxScope.MoreOptionsView(
    show: Boolean,
    inlineActionCount: Int,
    player: Player,
    showingInfo: Boolean,
    onOptionClick: (OverlayView) -> Unit,
    onShare: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onInfo: (() -> Unit)?,
    onDismissInfo: () -> Unit,
    hdrEnabled: Boolean = false,
    hdrSwitchInProgress: Boolean = false,
    onHdrEnabledChange: ((Boolean) -> Unit)? = null,
    dolbyVisionConversion: Boolean? = null,
    onDolbyVisionConversionChange: (Boolean) -> Unit = {},
) {
    val buttonsFocusRequester = remember { FocusRequester() }
    val infoFocusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(
        show,
        showingInfo,
        inlineActionCount,
    ) {
        if (show && inputModeManager.inputMode == InputMode.Keyboard) {
            val requester = if (showingInfo) infoFocusRequester else buttonsFocusRequester
            requester.requestFocusUntilLanded()
        }
    }
    OverlayView(
        show = show,
        title = null,
    ) {
        AnimatedContent(
            targetState = showingInfo,
            modifier = Modifier.fillMaxSize().clipToBounds(),
            transitionSpec = {
                val direction = if (targetState) {
                    SlideDirection.Start
                } else {
                    SlideDirection.End
                }
                val animation = tween<IntOffset>(
                    durationMillis = 220,
                    easing = FastOutSlowInEasing,
                )
                slideIntoContainer(
                    towards = direction,
                    animationSpec = animation,
                ) togetherWith slideOutOfContainer(
                    towards = direction,
                    animationSpec = animation,
                )
            },
            label = "More options",
        ) { infoVisible ->
            val focusModifier = if (infoVisible) {
                Modifier.focusRequester(infoFocusRequester).focusGroup()
            } else {
                Modifier
            }
            Column(modifier = Modifier.fillMaxSize().then(focusModifier)) {
                if (infoVisible) {
                    OverlayTitle(
                        title = stringResource(R.string.info),
                        onBack = onDismissInfo,
                    )
                    PlaybackStatsView(player = player)
                } else {
                    OverlayTitle(title = stringResource(R.string.more))
                    MoreOptionsButtons(
                        modifier = Modifier.focusRequester(buttonsFocusRequester).focusGroup(),
                        inlineActionCount = inlineActionCount,
                        player = player,
                        onOptionClick = onOptionClick,
                        onShare = onShare,
                        onRename = onRename,
                        onInfo = onInfo,
                        hdrEnabled = hdrEnabled,
                        hdrSwitchInProgress = hdrSwitchInProgress,
                        onHdrEnabledChange = onHdrEnabledChange,
                        dolbyVisionConversion = dolbyVisionConversion,
                        onDolbyVisionConversionChange = onDolbyVisionConversionChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreOptionsButtons(
    modifier: Modifier,
    inlineActionCount: Int,
    player: Player,
    onOptionClick: (OverlayView) -> Unit,
    onShare: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onInfo: (() -> Unit)?,
    hdrEnabled: Boolean,
    hdrSwitchInProgress: Boolean,
    onHdrEnabledChange: ((Boolean) -> Unit)?,
    dolbyVisionConversion: Boolean?,
    onDolbyVisionConversionChange: (Boolean) -> Unit,
) {
    val trackOptions = PlayerTopAction.entries.drop(inlineActionCount)
    val playerTools = LocalPlayerTools.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val minColumnWidth = 72.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val columnGap = 8.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        val columns = ((maxWidth + columnGap) / (minColumnWidth + columnGap))
            .toInt()
            .coerceAtLeast(1)
            .coerceAtMost(4)
            .coerceAtMost(trackOptions.size + 3)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(columnGap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = trackOptions,
                key = { it.labelRes },
            ) { option ->
                MoreOptionButton(
                    label = stringResource(option.labelRes),
                    painter = painterResource(option.iconRes),
                    onClick = { onOptionClick(option.overlay) },
                )
            }
            item(key = R.string.share) {
                MoreOptionButton(
                    label = stringResource(R.string.share),
                    painter = rememberVectorPainter(NextIcons.Share),
                    onClick = onShare,
                )
            }
            item(key = R.string.rename) {
                MoreOptionButton(
                    label = stringResource(R.string.rename),
                    painter = rememberVectorPainter(NextIcons.Edit),
                    onClick = onRename,
                )
            }
            item(key = R.string.info) {
                MoreOptionButton(
                    label = stringResource(R.string.info),
                    painter = rememberVectorPainter(NextIcons.Info),
                    onClick = onInfo,
                )
            }
            if (playerTools != null) {
                item(key = R.string.sleep_timer) {
                    MoreOptionButton(
                        label = stringResource(R.string.sleep_timer),
                        painter = rememberVectorPainter(NextIcons.Timer),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SLEEP_TIMER },
                    )
                }
                item(key = R.string.ab_loop) {
                    MoreOptionButton(
                        label = stringResource(R.string.ab_loop),
                        painter = rememberVectorPainter(Icons.Rounded.Repeat),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.AB_LOOP },
                    )
                }
                item(key = R.string.bookmarks) {
                    MoreOptionButton(
                        label = stringResource(R.string.bookmarks),
                        painter = rememberVectorPainter(Icons.Rounded.Bookmark),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.BOOKMARKS },
                    )
                }
                item(key = R.string.clean_screenshot) {
                    MoreOptionButton(
                        label = stringResource(R.string.clean_screenshot),
                        painter = rememberVectorPainter(Icons.Rounded.Screenshot),
                        onClick = {
                            scope.launch {
                                val title = player.mediaMetadata.title?.toString().orEmpty()
                                val ts = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .formatTimestamp(player.currentPosition.coerceAtLeast(0L))
                                val stamp = if (playerTools.stampScreenshot) {
                                    "$title • $ts".trim(' ', '•')
                                } else {
                                    null
                                }
                                val result = CleanScreenshotHelper.captureAndSave(
                                    context = context,
                                    surfaceHost = playerTools.getVideoSurface(),
                                    stampText = stamp,
                                )
                                result.onSuccess { uri ->
                                    playerTools.lastScreenshotUri = uri
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.screenshot_saved),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.screenshot_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    )
                }
                item(key = R.string.audio_only_dim_mode) {
                    MoreOptionButton(
                        label = stringResource(R.string.audio_only_dim_mode),
                        painter = rememberVectorPainter(Icons.Rounded.BrightnessLow),
                        onClick = { playerTools.isAudioOnlyDimActive = true },
                    )
                }
                item(key = R.string.tech_info) {
                    MoreOptionButton(
                        label = stringResource(R.string.tech_info),
                        painter = rememberVectorPainter(NextIcons.Decoder),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.TECH_INFO },
                    )
                }
                item(key = R.string.smart_screen_lock) {
                    MoreOptionButton(
                        label = stringResource(R.string.smart_screen_lock),
                        painter = rememberVectorPainter(NextIcons.Lock),
                        onClick = { playerTools.isSmartLockActive = true },
                    )
                }
                item(key = R.string.audio_quick_switch) {
                    MoreOptionButton(
                        label = stringResource(R.string.audio_quick_switch),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.AUDIO_SWITCHER },
                    )
                }
                item(key = R.string.skip_offsets) {
                    MoreOptionButton(
                        label = stringResource(R.string.skip_offsets),
                        painter = rememberVectorPainter(NextIcons.FastForward),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SKIP_OFFSETS },
                    )
                }
                item(key = R.string.watch_stats) {
                    MoreOptionButton(
                        label = stringResource(R.string.watch_stats),
                        painter = rememberVectorPainter(NextIcons.History),
                        onClick = {
                            playerTools.refreshWatchStats()
                            playerTools.activeDialog = ActiveToolDialog.WATCH_STATS
                        },
                    )
                }
                item(key = R.string.share_timestamp) {
                    MoreOptionButton(
                        label = stringResource(R.string.share_timestamp),
                        painter = rememberVectorPainter(NextIcons.Share),
                        onClick = {
                            val title = player.mediaMetadata.title?.toString().orEmpty()
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .TimestampShareHelper.shareCurrentTimestamp(
                                    context = context,
                                    title = title,
                                    positionMs = player.currentPosition.coerceAtLeast(0L),
                                )
                        },
                    )
                }
                item(key = R.string.silence_skip) {
                    MoreOptionButton(
                        label = stringResource(R.string.silence_skip),
                        painter = rememberVectorPainter(NextIcons.FastForward),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SILENCE_SKIP },
                    )
                }
                item(key = R.string.audio_profile_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.audio_profile_title),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.AUDIO_PROFILE },
                    )
                }
                item(key = R.string.lecture_mode) {
                    MoreOptionButton(
                        label = stringResource(R.string.lecture_mode),
                        painter = rememberVectorPainter(NextIcons.Info),
                        onClick = {
                            playerTools.isLectureModeActive = !playerTools.isLectureModeActive
                        },
                    )
                }
                item(key = R.string.slow_mo_pitch) {
                    MoreOptionButton(
                        label = stringResource(R.string.slow_mo_pitch),
                        painter = rememberVectorPainter(NextIcons.Timer),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SLOW_MO_PITCH },
                    )
                }
                item(key = R.string.slide_snap) {
                    MoreOptionButton(
                        label = stringResource(R.string.slide_snap),
                        painter = rememberVectorPainter(Icons.Rounded.Screenshot),
                        onClick = {
                            scope.launch {
                                val title = player.mediaMetadata.title?.toString().orEmpty()
                                val ts = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .formatTimestamp(player.currentPosition.coerceAtLeast(0L))
                                val result = CleanScreenshotHelper.captureAndSave(
                                    context = context,
                                    surfaceHost = playerTools.getVideoSurface(),
                                    stampText = if (playerTools.stampScreenshot) {
                                        "$title • $ts".trim(' ', '•')
                                    } else {
                                        null
                                    },
                                )
                                result.onSuccess {
                                    playerTools.incrementSlideSnap()
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.slide_snap_saved,
                                            playerTools.slideSnapCount,
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }.onFailure {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.screenshot_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                    )
                }
                item(key = R.string.cross_file_jump) {
                    MoreOptionButton(
                        label = stringResource(R.string.cross_file_jump),
                        painter = rememberVectorPainter(NextIcons.Share),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.CROSS_FILE_JUMP },
                    )
                }
                item(key = R.string.crop_zoom_memory) {
                    MoreOptionButton(
                        label = stringResource(R.string.crop_zoom_memory),
                        painter = rememberVectorPainter(NextIcons.Decoder),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.CROP_ZOOM },
                    )
                }
                item(
                    key = R.string.screenshot_stamp_toggle,
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    MoreOptionSwitch(
                        label = stringResource(R.string.screenshot_stamp_toggle),
                        checked = playerTools.stampScreenshot,
                        enabled = true,
                        onCheckedChange = playerTools::setScreenshotStamp,
                    )
                }
                item(key = R.string.bg_audio_controls) {
                    MoreOptionButton(
                        label = stringResource(R.string.bg_audio_controls),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.BACKGROUND_AUDIO },
                    )
                }
                item(key = R.string.sub_lang_style_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.sub_lang_style_title),
                        painter = rememberVectorPainter(NextIcons.Subtitle),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SUB_LANG_STYLE },
                    )
                }
                item(key = R.string.quick_sub_toggle) {
                    MoreOptionButton(
                        label = stringResource(
                            if (playerTools.subtitlesQuickHidden) {
                                R.string.quick_sub_show
                            } else {
                                R.string.quick_sub_hide
                            },
                        ),
                        painter = rememberVectorPainter(NextIcons.Subtitle),
                        onClick = {
                            val nextHidden = !playerTools.subtitlesQuickHidden
                            playerTools.subtitlesQuickHidden = nextHidden
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(
                                    androidx.media3.common.C.TRACK_TYPE_TEXT,
                                    nextHidden,
                                )
                                .build()
                        },
                    )
                }
                playerTools.lastPreSeekPositionMs?.let { returnPos ->
                    item(key = R.string.quick_return_point) {
                        MoreOptionButton(
                            label = stringResource(
                                R.string.quick_return_point_label,
                                dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .formatTimestamp(returnPos),
                            ),
                            painter = rememberVectorPainter(NextIcons.History),
                            onClick = {
                                if (player.isCurrentMediaItemSeekable) {
                                    player.seekTo(returnPos)
                                }
                            },
                        )
                    }
                }
                item(key = R.string.direct_share_target) {
                    MoreOptionButton(
                        label = stringResource(R.string.direct_share_target),
                        painter = rememberVectorPainter(NextIcons.Share),
                        onClick = {
                            val uri = playerTools.currentMediaUri ?: return@MoreOptionButton
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel.DirectShareHelper
                                .shareToTarget(
                                    context = context,
                                    uri = uri,
                                )
                        },
                    )
                }
                item(key = R.string.video_color_filters_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.video_color_filters_title),
                        painter = rememberVectorPainter(NextIcons.Brightness),
                        onClick = {
                            playerTools.showColorFilterDialog = true
                        },
                    )
                }
                item(key = R.string.frame_step_prev) {
                    MoreOptionButton(
                        label = stringResource(R.string.frame_step_prev),
                        painter = rememberVectorPainter(NextIcons.ArrowBack),
                        onClick = {
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel.FrameStepHelper
                                .stepPlayerFrame(
                                    player = player,
                                    forward = false,
                                )
                        },
                    )
                }
                item(key = R.string.frame_step_next) {
                    MoreOptionButton(
                        label = stringResource(R.string.frame_step_next),
                        painter = rememberVectorPainter(NextIcons.ArrowForward),
                        onClick = {
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel.FrameStepHelper
                                .stepPlayerFrame(
                                    player = player,
                                    forward = true,
                                )
                        },
                    )
                }
                item(key = R.string.video_mirror_toggle) {
                    MoreOptionButton(
                        label = stringResource(R.string.video_mirror_toggle),
                        painter = rememberVectorPainter(NextIcons.Rotation),
                        onClick = {
                            playerTools.isVideoMirrored = !playerTools.isVideoMirrored
                        },
                    )
                }
                item(key = R.string.contact_sheet_grid) {
                    MoreOptionButton(
                        label = stringResource(R.string.contact_sheet_grid),
                        painter = rememberVectorPainter(NextIcons.DashBoard),
                        onClick = {
                            val uri = playerTools.currentMediaUri ?: return@MoreOptionButton
                            scope.launch {
                                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                        .ContactSheetGenerator.generateAndSave(
                                            context = context,
                                            mediaUri = uri,
                                        )
                                }
                                res.onSuccess { saved ->
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.storage_saved_to,
                                            dev.anilbeesetti.nextplayer.core.common.storage
                                                .MoshaghelStorageManager.displaySavedPath(
                                                    saved.folder,
                                                    saved.fileName,
                                                ),
                                        ),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        },
                    )
                }
                item(key = R.string.video_compare_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.video_compare_title),
                        painter = rememberVectorPainter(NextIcons.Video),
                        onClick = {
                            val intent = android.content.Intent(
                                context,
                                dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .VideoCompareActivity::class.java,
                            ).apply {
                                data = playerTools.currentMediaUri
                            }
                            runCatching { context.startActivity(intent) }
                        },
                    )
                }
                item(key = R.string.wifi_remote_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.wifi_remote_title),
                        painter = rememberVectorPainter(NextIcons.Network),
                        onClick = {
                            playerTools.showWifiRemoteDialog = true
                        },
                    )
                }
                item(key = R.string.lyrics_lrc_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.lyrics_lrc_title),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = {
                            playerTools.showLyricsDialog = true
                        },
                    )
                }
                item(key = R.string.merge_videos_lossless) {
                    val mergeLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        contract = androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
                    ) { uris ->
                        if (uris.size < 2) {
                            if (uris.isNotEmpty()) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.merge_videos_need_two),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                            return@rememberLauncherForActivityResult
                        }
                        scope.launch {
                            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .LosslessVideoMerger.mergeVideos(
                                        context = context,
                                        uris = uris,
                                    )
                            }
                            res.onSuccess { saved ->
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.storage_saved_to,
                                        dev.anilbeesetti.nextplayer.core.common.storage
                                            .MoshaghelStorageManager.displaySavedPath(
                                                saved.folder,
                                                saved.fileName,
                                            ),
                                    ),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.merge_videos_failed),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    }
                    MoreOptionButton(
                        label = stringResource(R.string.merge_videos_lossless),
                        painter = rememberVectorPainter(NextIcons.Movie),
                        onClick = { mergeLauncher.launch(arrayOf("video/*")) },
                    )
                }
                item(key = R.string.watch_party_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.watch_party_title),
                        painter = rememberVectorPainter(NextIcons.Network),
                        onClick = { playerTools.showWatchPartyDialog = true },
                    )
                }
                item(key = R.string.skip_intro_outro_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.skip_intro_outro_title),
                        painter = rememberVectorPainter(NextIcons.FastForward),
                        onClick = { playerTools.showSkipIntroDialog = true },
                    )
                }
                item(key = R.string.pocket_mode_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.pocket_mode_title),
                        painter = rememberVectorPainter(NextIcons.DarkMode),
                        onClick = { playerTools.isPocketModeActive = true },
                    )
                }
                item(key = R.string.media_tags_editor_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.media_tags_editor_title),
                        painter = rememberVectorPainter(NextIcons.Edit),
                        onClick = { playerTools.showMediaTagsDialog = true },
                    )
                }
                item(key = R.string.audio_visualizer_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.audio_visualizer_title),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = {
                            val next = !dev.anilbeesetti.nextplayer.core.common
                                .VisualPolishPreferencesStore.isAudioVisualizerEnabled(context)
                            dev.anilbeesetti.nextplayer.core.common
                                .VisualPolishPreferencesStore.setAudioVisualizerEnabled(context, next)
                            playerTools.showAudioVisualizer = next
                        },
                    )
                }
                item(key = R.string.ambient_glow_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.ambient_glow_title),
                        painter = rememberVectorPainter(NextIcons.Appearance),
                        onClick = {
                            val next = !dev.anilbeesetti.nextplayer.core.common
                                .VisualPolishPreferencesStore.isAmbientGlowEnabled(context)
                            dev.anilbeesetti.nextplayer.core.common
                                .VisualPolishPreferencesStore.setAmbientGlowEnabled(context, next)
                        },
                    )
                }
                item(key = R.string.focus_mixer_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.focus_mixer_title),
                        painter = rememberVectorPainter(NextIcons.Headset),
                        onClick = { playerTools.showFocusMixerDialog = true },
                    )
                }
                item(key = R.string.smart_capture_burst) {
                    MoreOptionButton(
                        label = stringResource(R.string.smart_capture_burst),
                        painter = rememberVectorPainter(Icons.Rounded.Screenshot),
                        onClick = {
                            scope.launch {
                                val frames = dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .SmartCaptureBurstHelper.captureBurst(
                                        context = context,
                                        surfaceHost = playerTools.getVideoSurface(),
                                    )
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.smart_capture_burst_saved,
                                        frames.size,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                }
                item(key = R.string.quick_clip_trim) {
                    MoreOptionButton(
                        label = stringResource(R.string.quick_clip_trim),
                        painter = rememberVectorPainter(Icons.Rounded.Repeat),
                        onClick = {
                            val uri = playerTools.currentMediaUri ?: return@MoreOptionButton
                            val ab = playerTools.abLoopPoints
                            if (!ab.isActive || ab.pointAMs == null || ab.pointBMs == null) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.quick_clip_trim_need_ab),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@MoreOptionButton
                            }
                            scope.launch {
                                dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .QuickClipTrimHelper.trimSegment(
                                        context = context,
                                        mediaUri = uri,
                                        startMs = ab.pointAMs,
                                        endMs = ab.pointBMs,
                                    ).onSuccess {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.quick_clip_trim_saved),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.quick_clip_trim_failed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                            }
                        },
                    )
                }
                item(key = R.string.audio_only_export) {
                    MoreOptionButton(
                        label = stringResource(R.string.audio_only_export),
                        painter = rememberVectorPainter(NextIcons.Audio),
                        onClick = {
                            val uri = playerTools.currentMediaUri ?: return@MoreOptionButton
                            scope.launch {
                                dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                    .AudioOnlyExportHelper.exportAudio(
                                        context = context,
                                        mediaUri = uri,
                                    ).onSuccess {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.audio_only_export_saved),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.audio_only_export_failed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                            }
                        },
                    )
                }
                item(key = R.string.dual_subtitle_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.dual_subtitle_title),
                        painter = rememberVectorPainter(NextIcons.Subtitle),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.DUAL_SUBTITLE },
                    )
                }
                item(key = R.string.study_sheet_export) {
                    MoreOptionButton(
                        label = stringResource(R.string.study_sheet_export),
                        painter = rememberVectorPainter(NextIcons.Share),
                        onClick = {
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .StudySheetExportHelper.shareMarkdown(
                                    context = context,
                                    title = player.mediaMetadata.title?.toString().orEmpty(),
                                    bookmarks = playerTools.bookmarks,
                                    abLoopPoints = playerTools.abLoopPoints,
                                )
                        },
                    )
                }
                item(key = R.string.playback_diagnostics) {
                    MoreOptionButton(
                        label = stringResource(R.string.playback_diagnostics),
                        painter = rememberVectorPainter(NextIcons.Decoder),
                        onClick = {
                            playerTools.showDiagnosticsOverlay =
                                !playerTools.showDiagnosticsOverlay
                        },
                    )
                }
                item(
                    key = R.string.session_history_lock,
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    MoreOptionSwitch(
                        label = stringResource(R.string.session_history_lock),
                        checked = playerTools.isHistoryLocked,
                        enabled = true,
                        onCheckedChange = playerTools::updateHistoryLocked,
                    )
                }
                item(key = R.string.smart_pip_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.smart_pip_title),
                        painter = rememberVectorPainter(NextIcons.Decoder),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SMART_PIP },
                    )
                }
                item(key = R.string.subtitle_search_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.subtitle_search_title),
                        painter = rememberVectorPainter(NextIcons.Subtitle),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.SUBTITLE_SEARCH },
                    )
                }
                item(key = R.string.video_notes_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.video_notes_title),
                        painter = rememberVectorPainter(NextIcons.Edit),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.VIDEO_NOTES },
                    )
                }
                item(key = R.string.extra_dim_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.extra_dim_title),
                        painter = rememberVectorPainter(Icons.Rounded.BrightnessLow),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.EXTRA_DIM },
                    )
                }
                item(key = R.string.hold_speed_boost_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.hold_speed_boost_title),
                        painter = rememberVectorPainter(NextIcons.FastForward),
                        onClick = { playerTools.activeDialog = ActiveToolDialog.HOLD_SPEED_BOOST },
                    )
                }
                item(key = R.string.local_snapshot_title) {
                    MoreOptionButton(
                        label = stringResource(R.string.local_snapshot_title),
                        painter = rememberVectorPainter(NextIcons.Share),
                        onClick = {
                            dev.anilbeesetti.nextplayer.feature.player.moshaghel
                                .LocalSnapshotHelper.exportAndShare(context)
                        },
                    )
                }
            }
            if (onHdrEnabledChange != null) {
                item(
                    key = R.string.hdr_playback,
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    MoreOptionSwitch(
                        label = stringResource(R.string.hdr_playback),
                        checked = hdrEnabled,
                        enabled = !hdrSwitchInProgress,
                        onCheckedChange = onHdrEnabledChange,
                    )
                }
            }
            if (dolbyVisionConversion != null) {
                item(
                    key = R.string.dolby_vision_to_hdr10_plus,
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    MoreOptionSwitch(
                        label = stringResource(R.string.dolby_vision_to_hdr10_plus),
                        checked = dolbyVisionConversion,
                        enabled = !hdrSwitchInProgress,
                        onCheckedChange = onDolbyVisionConversionChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreOptionSwitch(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusRing(shape = RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .heightIn(min = 48.dp)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label)
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun MoreOptionButton(label: String, painter: Painter, onClick: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalIconButton(
            modifier = Modifier.tvFocusRing(),
            enabled = onClick != null,
            onClick = { onClick?.invoke() },
        ) {
            Icon(
                painter = painter,
                contentDescription = label,
            )
        }
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics {},
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}

package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme

/**
 * Lightweight side-by-side (landscape) / stacked (portrait) two-video comparison tool
 * with synchronized Play/Pause and -5s/+5s Seek controls. Pure OLED black background.
 */
class VideoCompareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialA = intent?.data
        setContent {
            NextPlayerTheme(
                darkTheme = true,
                highContrastDarkTheme = true,
            ) {
                VideoCompareScreen(
                    initialUriA = initialA,
                    onClose = { finish() },
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoCompareScreen(
    initialUriA: Uri?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val playerA = remember { ExoPlayer.Builder(context).build().apply { volume = 1f } }
    val playerB = remember { ExoPlayer.Builder(context).build().apply { volume = 0f } }
    var uriA by remember { mutableStateOf(initialUriA) }
    var uriB by remember { mutableStateOf<Uri?>(null) }
    var isPlaying by remember { mutableStateOf(false) }

    val pickA = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            uriA = uri
            playerA.setMediaItem(MediaItem.fromUri(uri))
            playerA.prepare()
        }
    }
    val pickB = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            uriB = uri
            playerB.setMediaItem(MediaItem.fromUri(uri))
            playerB.prepare()
        }
    }

    DisposableEffect(Unit) {
        if (initialUriA != null) {
            playerA.setMediaItem(MediaItem.fromUri(initialUriA))
            playerA.prepare()
        }
        onDispose {
            playerA.release()
            playerB.release()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.video_compare_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                TextButton(onClick = onClose) {
                    Text(text = stringResource(R.string.close))
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CompareSlot(
                        player = playerA,
                        hasMedia = uriA != null,
                        label = stringResource(R.string.video_compare_pick_a),
                        onPick = { pickA.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    CompareSlot(
                        player = playerB,
                        hasMedia = uriB != null,
                        label = stringResource(R.string.video_compare_pick_b),
                        onPick = { pickB.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CompareSlot(
                        player = playerA,
                        hasMedia = uriA != null,
                        label = stringResource(R.string.video_compare_pick_a),
                        onPick = { pickA.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    CompareSlot(
                        player = playerB,
                        hasMedia = uriB != null,
                        label = stringResource(R.string.video_compare_pick_b),
                        onPick = { pickB.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = {
                        val nextA = (playerA.currentPosition - 5_000L).coerceAtLeast(0L)
                        val nextB = (playerB.currentPosition - 5_000L).coerceAtLeast(0L)
                        playerA.seekTo(nextA)
                        playerB.seekTo(nextB)
                    },
                ) {
                    Text(text = "\u200E-5s\u200E")
                }
                Button(
                    onClick = {
                        val next = !isPlaying
                        isPlaying = next
                        if (next) {
                            if (uriA != null) playerA.play()
                            if (uriB != null) playerB.play()
                        } else {
                            playerA.pause()
                            playerB.pause()
                        }
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isPlaying) R.string.video_compare_pause else R.string.play,
                        ),
                    )
                }
                FilledTonalButton(
                    onClick = {
                        if (uriA != null) {
                            playerA.seekTo((playerA.currentPosition + 5_000L).coerceAtMost(playerA.duration.coerceAtLeast(0L)))
                        }
                        if (uriB != null) {
                            playerB.seekTo((playerB.currentPosition + 5_000L).coerceAtMost(playerB.duration.coerceAtLeast(0L)))
                        }
                    },
                ) {
                    Text(text = "\u200E+5s\u200E")
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun CompareSlot(
    player: ExoPlayer,
    hasMedia: Boolean,
    label: String,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(Color(0xFF0A0A0A)),
        contentAlignment = Alignment.Center,
    ) {
        if (hasMedia) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        this.player = player
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            OutlinedButton(onClick = onPick) {
                Text(text = label)
            }
        }
    }
}

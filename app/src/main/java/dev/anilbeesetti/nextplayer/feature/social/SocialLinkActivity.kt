package dev.anilbeesetti.nextplayer.feature.social

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles both in-app "Play from Social Link" and incoming ACTION_SEND text/plain
 * intents from YouTube, Facebook, Instagram, TikTok, etc.
 * Uses youtubedl-android (yt-dlp) strictly off the main thread.
 */
class SocialLinkActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val sharedText = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> intent?.dataString
        }
        val initialUrl = YtDlpHelper.extractFirstUrl(sharedText).orEmpty()

        setContent {
            NextPlayerTheme(
                darkTheme = true,
                highContrastDarkTheme = true,
            ) {
                SocialLinkScreen(
                    initialUrl = initialUrl,
                    onPlayUrl = { streamUrl ->
                        val playIntent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(streamUrl),
                            this,
                            PlayerActivity::class.java,
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { startActivity(playIntent) }
                        finish()
                    },
                    onClose = { finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SocialLinkScreen(
    initialUrl: String,
    onPlayUrl: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var urlInput by remember { mutableStateOf(initialUrl) }
    var selectedQuality by remember { mutableStateOf(SocialQuality.Q720P) }
    var isParsing by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var parsedMedia by remember { mutableStateOf<ParsedSocialMedia?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun triggerParse(targetUrl: String) {
        val clean = YtDlpHelper.extractFirstUrl(targetUrl) ?: targetUrl.trim()
        if (clean.isBlank()) return
        isParsing = true
        errorMessage = null
        parsedMedia = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                YtDlpHelper.parseMedia(context, clean, selectedQuality)
            }
            isParsing = false
            result.onSuccess { parsedMedia = it }
                .onFailure { errorMessage = it.message ?: context.getString(R.string.social_parse_failed) }
        }
    }

    LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank()) {
            triggerParse(initialUrl)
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
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.social_link_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                TextButton(onClick = onClose) {
                    Text(text = stringResource(R.string.close))
                }
            }

            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = stringResource(R.string.social_link_hint)) },
                singleLine = true,
            )

            Text(
                text = stringResource(R.string.social_quality_title),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    SocialQuality.Q360P to "\u200E360p\u200E",
                    SocialQuality.Q720P to "\u200E720p\u200E",
                    SocialQuality.Q1080P to "\u200E1080p\u200E",
                    SocialQuality.BEST to stringResource(R.string.social_quality_best),
                    SocialQuality.AUDIO_ONLY to stringResource(R.string.social_quality_audio),
                ).forEach { (quality, label) ->
                    FilterChip(
                        selected = selectedQuality == quality,
                        onClick = { selectedQuality = quality },
                        label = { Text(text = label) },
                    )
                }
            }

            Button(
                onClick = { triggerParse(urlInput) },
                enabled = !isParsing && !isDownloading && urlInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.social_parse_button))
            }

            if (isParsing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.social_parsing),
                        color = Color.White,
                    )
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            parsedMedia?.let { media ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Button(
                    onClick = { onPlayUrl(media.directUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading,
                ) {
                    Text(text = stringResource(R.string.social_play_video))
                }

                OutlinedButton(
                    onClick = { onPlayUrl(media.audioUrl ?: media.directUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading,
                ) {
                    Text(text = stringResource(R.string.social_play_audio))
                }

                OutlinedButton(
                    onClick = {
                        val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                        isDownloading = true
                        downloadProgress = 0f
                        errorMessage = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                YtDlpHelper.downloadToMoshaghel(
                                    context = context,
                                    url = cleanUrl,
                                    quality = selectedQuality,
                                    onProgress = { downloadProgress = it },
                                )
                            }
                            isDownloading = false
                            result.onSuccess { saved ->
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.storage_saved_to,
                                        MoshaghelStorageManager.displaySavedPath(
                                            saved.folder,
                                            saved.fileName,
                                        ),
                                    ),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }.onFailure { err ->
                                errorMessage = err.message ?: context.getString(R.string.social_download_failed)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading,
                ) {
                    Text(text = stringResource(R.string.social_download_button))
                }

                if (isDownloading) {
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "\u200E${(downloadProgress * 100).toInt()}%\u200E",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

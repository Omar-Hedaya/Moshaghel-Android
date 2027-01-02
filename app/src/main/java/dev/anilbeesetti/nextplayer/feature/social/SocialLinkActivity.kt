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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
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
                    onPlayUrl = { streamUrl, externalAudioUrl ->
                        val playIntent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(streamUrl),
                            this,
                            PlayerActivity::class.java,
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
                            if (!externalAudioUrl.isNullOrBlank() && externalAudioUrl != streamUrl) {
                                putExtra(PlayerActivity.EXTRA_EXTERNAL_AUDIO_URI, externalAudioUrl)
                            }
                        }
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
    onPlayUrl: (String, String?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var urlInput by remember { mutableStateOf(initialUrl) }
    var selectedQuality by remember { mutableStateOf(SocialQuality.Q720P) }
    var selectedAudioFormat by remember { mutableStateOf(AudioDownloadFormat.M4A) }
    var isParsing by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var progressInfo by remember { mutableStateOf<DownloadProgressInfo?>(null) }
    var parsedMedia by remember { mutableStateOf<ParsedSocialMedia?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var aiDiagnosis by remember { mutableStateOf<String?>(null) }
    var isDiagnosing by remember { mutableStateOf(false) }
    var dataSaverEnabled by remember { mutableStateOf(false) }
    var hasCookies by remember { mutableStateOf(YtDlpHelper.hasCookies(context)) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var historyItems by remember { mutableStateOf(DownloadsHistoryStore.load(context)) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var isLoadingPlaylist by remember { mutableStateOf(false) }
    var playlistEntries by remember { mutableStateOf<List<YtDlpHelper.PlaylistEntryItem>>(emptyList()) }
    var selectedPlaylistIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val serviceState by YtDlpDownloadService.state.collectAsState()
    val isPlaylist = remember(urlInput) { YtDlpHelper.isPlaylistUrl(urlInput) }

    LaunchedEffect(serviceState.isDownloading, serviceState.progress, serviceState.progressInfo) {
        isDownloading = serviceState.isDownloading
        downloadProgress = serviceState.progress
        progressInfo = serviceState.progressInfo
    }
    LaunchedEffect(serviceState.completedCount) {
        if (serviceState.completedCount > 0) {
            historyItems = DownloadsHistoryStore.load(context)
            serviceState.lastSavedPath?.let { savedPath ->
                Toast.makeText(
                    context,
                    context.getString(R.string.storage_saved_to, savedPath),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    LaunchedEffect(serviceState.lastError) {
        val err = serviceState.lastError
        if (!err.isNullOrBlank() && !serviceState.isDownloading) {
            errorMessage = err
            historyItems = DownloadsHistoryStore.load(context)
        }
    }

    val cookiesLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    YtDlpHelper.importCookies(context, uri)
                }
                hasCookies = YtDlpHelper.hasCookies(context)
                Toast.makeText(
                    context,
                    context.getString(
                        if (res.isSuccess) R.string.ytdlp_cookies_imported else R.string.ytdlp_cookies_failed,
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun effectiveQuality(): SocialQuality {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val metered = cm?.isActiveNetworkMetered == true
        return YtDlpHelper.resolveDataSaverQuality(
            dataSaverEnabled = dataSaverEnabled,
            isMeteredConnection = metered,
            selected = selectedQuality,
        )
    }

    fun triggerParse(targetUrl: String) {
        val clean = YtDlpHelper.extractFirstUrl(targetUrl) ?: targetUrl.trim()
        if (clean.isBlank()) return
        isParsing = true
        errorMessage = null
        aiDiagnosis = null
        isDiagnosing = false
        parsedMedia = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                YtDlpHelper.parseMedia(context, clean, effectiveQuality())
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
                .imePadding()
                .verticalScroll(rememberScrollState())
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
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            historyItems = DownloadsHistoryStore.load(context)
                            showHistoryDialog = true
                        },
                    ) {
                        Text(text = stringResource(R.string.social_downloads_history))
                    }
                    TextButton(onClick = onClose) {
                        Text(text = stringResource(R.string.close))
                    }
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

            if (selectedQuality == SocialQuality.AUDIO_ONLY) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.social_audio_format_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                    AudioDownloadFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedAudioFormat == fmt,
                            onClick = { selectedAudioFormat = fmt },
                            label = { Text(text = fmt.label) },
                        )
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = dataSaverEnabled,
                    onClick = { dataSaverEnabled = !dataSaverEnabled },
                    label = { Text(text = stringResource(R.string.social_data_saver)) },
                )
                FilterChip(
                    selected = hasCookies,
                    onClick = {
                        if (hasCookies) {
                            YtDlpHelper.deleteCookies(context)
                            hasCookies = false
                            Toast.makeText(
                                context,
                                context.getString(R.string.ytdlp_cookies_deleted),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            cookiesLauncher.launch(arrayOf("text/*", "*/*"))
                        }
                    },
                    label = {
                        Text(
                            text = stringResource(
                                if (hasCookies) R.string.ytdlp_cookies_delete else R.string.ytdlp_cookies_import,
                            ),
                        )
                    },
                )
                var ytVersion by remember { mutableStateOf("—") }
                var isUpdatingEngine by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    ytVersion = withContext(Dispatchers.IO) {
                        YtDlpHelper.getYtDlpVersion(context)
                    }
                }
                FilterChip(
                    selected = false,
                    enabled = !isUpdatingEngine && !isParsing && !isDownloading,
                    onClick = {
                        isUpdatingEngine = true
                        errorMessage = null
                        aiDiagnosis = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                YtDlpHelper.updateEngine(context)
                            }
                            ytVersion = withContext(Dispatchers.IO) {
                                YtDlpHelper.getYtDlpVersion(context)
                            }
                            isUpdatingEngine = false
                            result.onSuccess {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.ytdlp_update_success, ytVersion),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }.onFailure { err ->
                                errorMessage = err.message ?: context.getString(R.string.ytdlp_update_failed)
                            }
                        }
                    },
                    label = {
                        Text(
                            text = if (isUpdatingEngine) {
                                stringResource(R.string.ytdlp_updating)
                            } else {
                                stringResource(R.string.ytdlp_update_chip, ytVersion)
                            },
                        )
                    },
                )
            }

            if (isPlaylist) {
                OutlinedButton(
                    onClick = {
                        val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                        errorMessage = null
                        aiDiagnosis = null
                        isLoadingPlaylist = true
                        showPlaylistDialog = true
                        playlistEntries = emptyList()
                        selectedPlaylistIndices = emptySet()
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                YtDlpHelper.listPlaylistEntries(context, cleanUrl)
                            }
                            isLoadingPlaylist = false
                            res.onSuccess { items ->
                                playlistEntries = items
                                selectedPlaylistIndices = items.map { it.index }.toSet()
                            }.onFailure { err ->
                                showPlaylistDialog = false
                                errorMessage = err.message ?: context.getString(R.string.social_parse_failed)
                            }
                        }
                    },
                    enabled = !isDownloading && !isLoadingPlaylist,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.social_playlist_select_button))
                }
                OutlinedButton(
                    onClick = {
                        val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                        errorMessage = null
                        aiDiagnosis = null
                        YtDlpDownloadService.start(
                            context = context,
                            url = cleanUrl,
                            title = parsedMedia?.title ?: context.getString(R.string.social_playlist_select_title),
                            quality = effectiveQuality(),
                            audioFormat = selectedAudioFormat,
                            allowPlaylist = true,
                        )
                    },
                    enabled = !isDownloading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.social_download_playlist))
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
                Surface(
                    color = Color(0xFF121212),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = err,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(err))
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.social_error_copied),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            ) {
                                Text(text = stringResource(R.string.social_copy_error))
                            }
                            OutlinedButton(
                                enabled = !isDiagnosing,
                                onClick = {
                                    isDiagnosing = true
                                    aiDiagnosis = null
                                    val q = effectiveQuality()
                                    val qualityLabel = when (q) {
                                        SocialQuality.Q360P -> "360p"
                                        SocialQuality.Q720P -> "720p"
                                        SocialQuality.Q1080P -> "1080p"
                                        SocialQuality.BEST -> "Best"
                                        SocialQuality.AUDIO_ONLY -> selectedAudioFormat.label
                                    }
                                    scope.launch {
                                        val res = YtDlpHelper.diagnoseErrorWithAi(
                                            context = context,
                                            errorText = err,
                                            qualityLabel = qualityLabel,
                                            audioOnly = q.isAudioOnly,
                                        )
                                        isDiagnosing = false
                                        aiDiagnosis = res.getOrElse { failure ->
                                            failure.message ?: context.getString(R.string.social_parse_failed)
                                        }
                                    }
                                },
                            ) {
                                if (isDiagnosing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                                    Text(text = stringResource(R.string.social_ai_diagnosing))
                                } else {
                                    Text(text = stringResource(R.string.social_ai_diagnose))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val q = effectiveQuality()
                                    val safeHost = runCatching {
                                        Uri.parse(YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()).host.orEmpty()
                                    }.getOrDefault("")
                                    dev.anilbeesetti.nextplayer.core.common.GlobalErrorBus.report(
                                        sourceScreen = "yt-dlp / SocialLinkActivity",
                                        errorMessage = err,
                                        extraContext = "quality=$q, host=$safeHost",
                                        requestOpenAssistant = true,
                                    )
                                    val launchIntent = context.packageManager
                                        .getLaunchIntentForPackage(context.packageName)
                                        ?.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                                    if (launchIntent != null) {
                                        runCatching { context.startActivity(launchIntent) }
                                    }
                                    onClose()
                                },
                            ) {
                                Text(text = stringResource(R.string.ai_open_in_assistant))
                            }
                            OutlinedButton(
                                onClick = {
                                    val targetUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                                    if (targetUrl.isNotBlank()) {
                                        runCatching {
                                            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(viewIntent)
                                        }.onFailure {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.social_open_external_failed),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                            ) {
                                Text(text = stringResource(R.string.social_open_external))
                            }
                        }
                        aiDiagnosis?.let { diag ->
                            Surface(
                                color = Color(0xFF1A1D21),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.social_ai_diagnosis_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    SelectionContainer {
                                        Text(
                                            text = diag,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            parsedMedia?.let { media ->
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (media.streamQualityLabel.isNotBlank()) {
                        Surface(
                            color = Color(0xFF1F2A33),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "\u200E${media.streamQualityLabel}\u200E",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Button(
                    onClick = { onPlayUrl(media.directUrl, media.audioUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading,
                ) {
                    Text(text = stringResource(R.string.social_play_video))
                }

                OutlinedButton(
                    onClick = { onPlayUrl(media.audioUrl ?: media.directUrl, null) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading,
                ) {
                    Text(text = stringResource(R.string.social_play_audio))
                }

                OutlinedButton(
                    onClick = {
                        val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                        errorMessage = null
                        aiDiagnosis = null
                        YtDlpDownloadService.start(
                            context = context,
                            url = cleanUrl,
                            title = media.title,
                            quality = selectedQuality,
                            audioFormat = selectedAudioFormat,
                            allowPlaylist = false,
                        )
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
                    val statsParts = buildList {
                        add("\u200E${(downloadProgress * 100).toInt()}%\u200E")
                        progressInfo?.speedLabel?.let {
                            add(context.getString(R.string.social_stats_speed, it))
                        }
                        progressInfo?.etaLabel?.let {
                            add(context.getString(R.string.social_stats_eta, it))
                        }
                        progressInfo?.sizeLabel?.let {
                            add(context.getString(R.string.social_stats_size, it))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = statsParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { YtDlpDownloadService.cancel(context) },
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }

    if (showHistoryDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text(text = stringResource(R.string.social_downloads_history)) },
            text = {
                if (historyItems.isEmpty()) {
                    Text(text = stringResource(R.string.social_downloads_empty))
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        historyItems.take(10).forEach { entry ->
                            androidx.compose.material3.Surface(
                                color = Color(0xFF121212),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = entry.title.ifBlank { entry.url },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val statusLabel = when (entry.status) {
                                        DownloadEntryStatus.COMPLETED -> stringResource(R.string.social_status_completed)
                                        DownloadEntryStatus.FAILED -> stringResource(R.string.social_status_failed)
                                        DownloadEntryStatus.DOWNLOADING -> stringResource(R.string.social_status_downloading)
                                    }
                                    Text(
                                        text = listOfNotNull(statusLabel, entry.filePath).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF9AA0A6),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (entry.status == DownloadEntryStatus.FAILED && entry.url.isNotBlank()) {
                                            TextButton(
                                                onClick = {
                                                    urlInput = entry.url
                                                    showHistoryDialog = false
                                                    triggerParse(entry.url)
                                                },
                                            ) {
                                                Text(text = stringResource(R.string.social_retry_download))
                                            }
                                        }
                                        TextButton(
                                            onClick = {
                                                historyItems = DownloadsHistoryStore.remove(context, entry.id)
                                            },
                                        ) {
                                            Text(text = stringResource(R.string.delete))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text(text = stringResource(R.string.close))
                }
            },
        )
    }

    if (showPlaylistDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                if (!isLoadingPlaylist) showPlaylistDialog = false
            },
            title = { Text(text = stringResource(R.string.social_playlist_select_title)) },
            text = {
                if (isLoadingPlaylist) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(text = stringResource(R.string.social_playlist_loading))
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        playlistEntries.forEach { entry ->
                            val checked = selectedPlaylistIndices.contains(entry.index)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedPlaylistIndices = if (isChecked) {
                                            selectedPlaylistIndices + entry.index
                                        } else {
                                            selectedPlaylistIndices - entry.index
                                        }
                                    },
                                )
                                Text(
                                    text = "${entry.index.toString().padStart(2, '0')} - ${entry.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!isLoadingPlaylist && playlistEntries.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            enabled = selectedPlaylistIndices.isNotEmpty(),
                            onClick = {
                                val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                                val spec = selectedPlaylistIndices.sorted().joinToString(",")
                                showPlaylistDialog = false
                                YtDlpDownloadService.start(
                                    context = context,
                                    url = cleanUrl,
                                    title = parsedMedia?.title ?: context.getString(R.string.social_playlist_select_title),
                                    quality = effectiveQuality(),
                                    audioFormat = selectedAudioFormat,
                                    allowPlaylist = true,
                                    playlistItemsSpec = spec,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.social_playlist_download_selected,
                                    selectedPlaylistIndices.size,
                                ),
                            )
                        }
                        Button(
                            onClick = {
                                val cleanUrl = YtDlpHelper.extractFirstUrl(urlInput) ?: urlInput.trim()
                                showPlaylistDialog = false
                                YtDlpDownloadService.start(
                                    context = context,
                                    url = cleanUrl,
                                    title = parsedMedia?.title ?: context.getString(R.string.social_playlist_select_title),
                                    quality = effectiveQuality(),
                                    audioFormat = selectedAudioFormat,
                                    allowPlaylist = true,
                                )
                            },
                        ) {
                            Text(text = stringResource(R.string.social_playlist_download_all))
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlaylistDialog = false }) {
                    Text(text = stringResource(R.string.close))
                }
            },
        )
    }
}

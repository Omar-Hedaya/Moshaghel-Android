package dev.anilbeesetti.nextplayer.feature.capture

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun CaptureScreen(
    onPlayVideo: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionState by ScreenCaptureService.sessionState.collectAsState()
    val isBubbleRunning by CaptureBubbleService.isRunning.collectAsState()

    var settings by remember { mutableStateOf(CaptureSettingsStore.load(context)) }
    var capturedItems by remember {
        mutableStateOf(CaptureDirectoryManager.listCapturedItems(context))
    }
    var defaultDirPath by remember {
        mutableStateOf(CaptureDirectoryManager.ensureDefaultDirectory(context).absolutePath)
    }
    var isIgnoringBattery by remember {
        mutableStateOf(checkIgnoringBatteryOptimizations(context))
    }
    var showOverlayDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<CapturedMediaItem?>(null) }
    var deleteTarget by remember { mutableStateOf<CapturedMediaItem?>(null) }
    var optimizingName by remember { mutableStateOf<String?>(null) }
    var optimizeProgress by remember { mutableFloatStateOf(0f) }
    var renameInput by remember { mutableStateOf("") }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var pendingScreenshot by remember { mutableStateOf(false) }
    var hideFromGallery by remember {
        mutableStateOf(
            MoshaghelStorageManager.isNoMediaEnabled(context, MoshaghelFolder.RECORDINGS) &&
                MoshaghelStorageManager.isNoMediaEnabled(context, MoshaghelFolder.SCREENSHOTS),
        )
    }
    var legacyCount by remember {
        mutableIntStateOf(MoshaghelStorageManager.listLegacyCaptureFiles(context).size)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = checkIgnoringBatteryOptimizations(context)
                legacyCount = MoshaghelStorageManager.listLegacyCaptureFiles(context).size
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        CaptureDirectoryManager.cleanupStaleTempFiles(context)
        isIgnoringBattery = checkIgnoringBatteryOptimizations(context)
        legacyCount = MoshaghelStorageManager.listLegacyCaptureFiles(context).size
    }

    LaunchedEffect(
        sessionState.lastSavedFile,
        sessionState.isRecording,
    ) {
        capturedItems = CaptureDirectoryManager.listCapturedItems(context)
        isIgnoringBattery = checkIgnoringBatteryOptimizations(context)
    }

    val batteryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        isIgnoringBattery = checkIgnoringBatteryOptimizations(context)
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Settings.canDrawOverlays(context)) {
            context.startService(
                Intent(
                    context,
                    CaptureBubbleService::class.java,
                ),
            )
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.capture_overlay_denied),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val isShot = pendingScreenshot
            pendingScreenshot = false
            val serviceIntent = Intent(
                context,
                ScreenCaptureService::class.java,
            ).apply {
                action = if (isShot) {
                    ScreenCaptureService.ACTION_SCREENSHOT
                } else {
                    ScreenCaptureService.ACTION_START_RECORD
                }
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_CODE,
                    result.resultCode,
                )
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_DATA,
                    result.data,
                )
            }
            ContextCompat.startForegroundService(
                context,
                serviceIntent,
            )
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val pm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
            as MediaProjectionManager
        pendingScreenshot = false
        projectionLauncher.launch(pm.createScreenCaptureIntent())
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            MoshaghelStorageManager.setCustomRootTreeUri(
                context = context,
                uri = uri,
            )
            val updated = settings.copy(customTreeUri = uri.toString())
            settings = updated
            CaptureSettingsStore.save(
                context = context,
                settings = updated,
            )
        }
    }

    fun updateSettings(next: CaptureSettings) {
        settings = next
        CaptureSettingsStore.save(
            context = context,
            settings = next,
        )
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val needsMic = settings.audioSource == CaptureAudioSource.MIC ||
            settings.audioSource == CaptureAudioSource.BOTH
        if (needsMic &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            val pm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                as MediaProjectionManager
            pendingScreenshot = false
            projectionLauncher.launch(pm.createScreenCaptureIntent())
        }
    }

    fun triggerStartRecording() {
        val launchProjection = {
            val needsMic = settings.audioSource == CaptureAudioSource.MIC ||
                settings.audioSource == CaptureAudioSource.BOTH
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (needsMic &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                val pm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                    as MediaProjectionManager
                pendingScreenshot = false
                projectionLauncher.launch(pm.createScreenCaptureIntent())
            }
        }
        if (settings.countdownEnabled) {
            scope.launch {
                for (sec in 3 downTo 1) {
                    countdownRemaining = sec
                    delay(1000L)
                }
                countdownRemaining = 0
                launchProjection()
            }
        } else {
            launchProjection()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.capture_tab)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 112.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "actions") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (countdownRemaining > 0) {
                            Text(
                                text = stringResource(
                                    R.string.capture_countdown_status,
                                    countdownRemaining,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (sessionState.isRecording) {
                                        context.startService(
                                            Intent(
                                                context,
                                                ScreenCaptureService::class.java,
                                            ).apply {
                                                action = ScreenCaptureService.ACTION_STOP
                                            },
                                        )
                                    } else {
                                        triggerStartRecording()
                                    }
                                },
                            ) {
                                Text(
                                    text = stringResource(
                                        if (sessionState.isRecording) {
                                            R.string.capture_stop
                                        } else {
                                            R.string.capture_start
                                        },
                                    ),
                                )
                            }
                            FilledTonalButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val pm = context.getSystemService(
                                        Context.MEDIA_PROJECTION_SERVICE,
                                    ) as MediaProjectionManager
                                    pendingScreenshot = true
                                    projectionLauncher.launch(pm.createScreenCaptureIntent())
                                },
                            ) {
                                Text(text = stringResource(R.string.capture_screenshot))
                            }
                        }
                        if (sessionState.isRecording) {
                            FilledTonalButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    context.startService(
                                        Intent(
                                            context,
                                            ScreenCaptureService::class.java,
                                        ).apply {
                                            action = ScreenCaptureService.ACTION_PAUSE_RESUME
                                        },
                                    )
                                },
                            ) {
                                Text(
                                    text = stringResource(
                                        if (sessionState.isPaused) {
                                            R.string.capture_resume
                                        } else {
                                            R.string.capture_pause
                                        },
                                    ),
                                )
                            }
                        }
                        FilledTonalButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (isBubbleRunning) {
                                    context.stopService(
                                        Intent(
                                            context,
                                            CaptureBubbleService::class.java,
                                        ),
                                    )
                                } else if (Settings.canDrawOverlays(context)) {
                                    context.startService(
                                        Intent(
                                            context,
                                            CaptureBubbleService::class.java,
                                        ),
                                    )
                                } else {
                                    showOverlayDialog = true
                                }
                            },
                        ) {
                            Text(
                                text = stringResource(
                                    if (isBubbleRunning) {
                                        R.string.capture_hide_bubble
                                    } else {
                                        R.string.capture_show_bubble
                                    },
                                ),
                            )
                        }
                    }
                }
            }

            item(key = "battery_pill") {
                AssistChip(
                    onClick = {
                        if (!isIgnoringBattery &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                        ) {
                            val direct = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}"),
                            )
                            val launched = runCatching { batteryLauncher.launch(direct) }
                            if (launched.isFailure) {
                                val fallback = Intent(
                                    Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                                )
                                runCatching { batteryLauncher.launch(fallback) }
                            }
                        }
                    },
                    label = {
                        Text(
                            text = stringResource(
                                if (isIgnoringBattery) {
                                    R.string.capture_battery_exempt_yes
                                } else {
                                    R.string.capture_battery_exempt_no
                                },
                            ),
                            color = if (isIgnoringBattery) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                )
            }

            item(key = "settings_divider") {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item(key = "settings") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.capture_audio_source),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            CaptureAudioSource.MUTE to R.string.capture_audio_mute,
                            CaptureAudioSource.MIC to R.string.capture_audio_mic,
                            CaptureAudioSource.INTERNAL to R.string.capture_audio_internal,
                            CaptureAudioSource.BOTH to R.string.capture_audio_both,
                        ).forEach { (source, labelRes) ->
                            FilterChip(
                                selected = settings.audioSource == source,
                                onClick = { updateSettings(settings.copy(audioSource = source)) },
                                label = { Text(text = stringResource(labelRes)) },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.capture_audio_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text(
                        text = stringResource(R.string.capture_resolution),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CaptureResolution.entries.forEach { res ->
                            val label = if (res == CaptureResolution.RES_NATIVE) {
                                stringResource(R.string.capture_res_native)
                            } else {
                                res.label
                            }
                            FilterChip(
                                selected = settings.resolution == res,
                                onClick = { updateSettings(settings.copy(resolution = res)) },
                                label = { Text(text = label) },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.capture_orientation),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            CaptureOrientation.AUTO to R.string.capture_orient_auto,
                            CaptureOrientation.PORTRAIT to R.string.capture_orient_portrait,
                            CaptureOrientation.LANDSCAPE to R.string.capture_orient_landscape,
                        ).forEach { (orient, labelRes) ->
                            FilterChip(
                                selected = settings.orientation == orient,
                                onClick = { updateSettings(settings.copy(orientation = orient)) },
                                label = { Text(text = stringResource(labelRes)) },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.capture_fps),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CaptureFps.entries.forEach { fps ->
                            FilterChip(
                                selected = settings.fps == fps,
                                onClick = { updateSettings(settings.copy(fps = fps)) },
                                label = { Text(text = "\u200E${fps.value} fps\u200E") },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.capture_quality),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            CaptureQuality.AUTO to R.string.capture_quality_auto,
                            CaptureQuality.STANDARD to R.string.capture_quality_standard,
                            CaptureQuality.HIGH to R.string.capture_quality_high,
                        ).forEach { (quality, labelRes) ->
                            FilterChip(
                                selected = settings.quality == quality,
                                onClick = { updateSettings(settings.copy(quality = quality)) },
                                label = { Text(text = stringResource(labelRes)) },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.capture_codec),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            CaptureCodec.H264 to "\u200EH.264\u200E",
                            CaptureCodec.HEVC to "\u200EH.265 (HEVC)\u200E",
                        ).forEach { (codec, label) ->
                            FilterChip(
                                selected = settings.codec == codec,
                                onClick = { updateSettings(settings.copy(codec = codec)) },
                                label = { Text(text = label) },
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.capture_codec_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text(
                        text = stringResource(R.string.capture_countdown_toggle),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = !settings.countdownEnabled,
                            onClick = { updateSettings(settings.copy(countdownEnabled = false)) },
                            label = { Text(text = stringResource(R.string.capture_countdown_off)) },
                        )
                        FilterChip(
                            selected = settings.countdownEnabled,
                            onClick = { updateSettings(settings.copy(countdownEnabled = true)) },
                            label = { Text(text = stringResource(R.string.capture_countdown_3s)) },
                        )
                    }
                }
            }

            item(key = "storage_location") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.capture_save_location),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = settings.customTreeUri ?: defaultDirPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { folderPickerLauncher.launch(null) },
                        ) {
                            Icon(
                                imageVector = NextIcons.Folder,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text(text = stringResource(R.string.capture_choose_folder))
                        }
                        TextButton(
                            onClick = {
                                val opened = runCatching {
                                    context.startActivity(
                                        MoshaghelStorageManager.buildOpenFolderIntent(
                                            context = context,
                                            folder = MoshaghelFolder.RECORDINGS,
                                        ),
                                    )
                                }
                                if (opened.isFailure) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.storage_no_folder_handler),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        ) {
                            Text(text = stringResource(R.string.storage_open_folder))
                        }
                        if (settings.customTreeUri != null) {
                            TextButton(
                                onClick = {
                                    MoshaghelStorageManager.resetToDefaultRoot(context)
                                    updateSettings(settings.copy(customTreeUri = null))
                                    defaultDirPath = CaptureDirectoryManager
                                        .ensureDefaultDirectory(context)
                                        .absolutePath
                                },
                            ) {
                                Text(text = stringResource(R.string.storage_reset_default))
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = hideFromGallery,
                            onClick = {
                                val next = !hideFromGallery
                                hideFromGallery = next
                                MoshaghelStorageManager.setNoMediaEnabled(
                                    context = context,
                                    folder = MoshaghelFolder.RECORDINGS,
                                    enabled = next,
                                )
                                MoshaghelStorageManager.setNoMediaEnabled(
                                    context = context,
                                    folder = MoshaghelFolder.SCREENSHOTS,
                                    enabled = next,
                                )
                            },
                            label = {
                                Text(text = stringResource(R.string.storage_hide_from_gallery))
                            },
                        )
                        if (legacyCount > 0) {
                            AssistChip(
                                onClick = {
                                    val moved = MoshaghelStorageManager.migrateLegacyCaptures(
                                        context,
                                    )
                                    legacyCount = MoshaghelStorageManager
                                        .listLegacyCaptureFiles(context)
                                        .size
                                    capturedItems = CaptureDirectoryManager
                                        .listCapturedItems(context)
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.storage_migrated_done, moved),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                label = {
                                    Text(
                                        text = stringResource(
                                            R.string.storage_migrate_legacy,
                                            legacyCount,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            item(key = "list_header") {
                Text(
                    text = stringResource(R.string.capture_saved_items),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (capturedItems.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.capture_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(
                    items = capturedItems,
                    key = { it.file.absolutePath },
                ) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = Formatter.formatShortFileSize(
                                    context,
                                    item.sizeBytes,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                val uri = CaptureDirectoryManager.getShareUri(
                                    context = context,
                                    file = item.file,
                                )
                                if (item.isVideo) {
                                    onPlayVideo(uri.toString())
                                } else {
                                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(
                                            uri,
                                            "image/*",
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(viewIntent) }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.Play,
                                contentDescription = stringResource(R.string.play),
                            )
                        }
                        IconButton(
                            onClick = {
                                CaptureDirectoryManager.shareCapture(
                                    context = context,
                                    item = item,
                                )
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.Share,
                                contentDescription = stringResource(R.string.share),
                            )
                        }
                        IconButton(
                            onClick = {
                                renameTarget = item
                                renameInput = item.file.nameWithoutExtension
                            },
                        ) {
                            Icon(
                                imageVector = NextIcons.Edit,
                                contentDescription = stringResource(R.string.rename),
                            )
                        }
                        IconButton(
                            onClick = { deleteTarget = item },
                        ) {
                            Icon(
                                imageVector = NextIcons.Delete,
                                contentDescription = stringResource(R.string.delete),
                            )
                        }
                    }
                    if (item.isVideo) {
                        val busy = optimizingName == item.name
                        TextButton(
                            enabled = optimizingName == null,
                            onClick = {
                                optimizingName = item.name
                                optimizeProgress = 0f
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        CaptureCompressor.compress(
                                            context = context,
                                            source = item.file,
                                            cancelled = AtomicBoolean(false),
                                            onProgress = { optimizeProgress = it },
                                        )
                                    }
                                    optimizingName = null
                                    result.onSuccess { saved ->
                                        capturedItems = CaptureDirectoryManager.listCapturedItems(context)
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
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.capture_optimize_failed),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            },
                        ) {
                            Text(
                                text = if (busy) {
                                    stringResource(R.string.capture_optimize_running) +
                                        " \u200E${(optimizeProgress * 100).toInt()}%\u200E"
                                } else {
                                    stringResource(R.string.capture_optimize_share)
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }
    }

    if (showOverlayDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayDialog = false },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text(text = stringResource(R.string.capture_overlay_title)) },
            text = { Text(text = stringResource(R.string.capture_overlay_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayDialog = false
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        )
                        overlayPermissionLauncher.launch(intent)
                    },
                ) {
                    Text(text = stringResource(R.string.capture_overlay_grant))
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text(text = stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        CaptureDirectoryManager.renameCapture(
                            item = target,
                            newBaseName = renameInput,
                        )
                        capturedItems = CaptureDirectoryManager.listCapturedItems(context)
                        renameTarget = null
                    },
                ) {
                    Text(text = stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text(text = stringResource(R.string.delete)) },
            text = { Text(text = target.name) },
            confirmButton = {
                Button(
                    onClick = {
                        CaptureDirectoryManager.deleteCapture(target)
                        capturedItems = CaptureDirectoryManager.listCapturedItems(context)
                        deleteTarget = null
                    },
                ) {
                    Text(text = stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun checkIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

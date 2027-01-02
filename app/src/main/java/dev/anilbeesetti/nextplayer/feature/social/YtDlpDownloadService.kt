package dev.anilbeesetti.nextplayer.feature.social

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class YtDlpServiceState(
    val isDownloading: Boolean = false,
    val title: String = "",
    val progress: Float = 0f,
    val progressInfo: DownloadProgressInfo? = null,
    val lastSavedPath: String? = null,
    val lastError: String? = null,
    val completedCount: Int = 0,
)

/**
 * Lightweight foreground service keeping yt-dlp downloads alive across app switches and
 * screen lock with a NotificationCompat progress bar, live speed, and instant Cancel button.
 */
class YtDlpDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var activeProcessId: String? = null
    private var lastNotifyMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val pid = activeProcessId
                if (!pid.isNullOrBlank()) {
                    YtDlpHelper.cancelDownload(pid)
                }
                activeJob?.cancel()
                activeJob = null
                activeProcessId = null
                _state.value = _state.value.copy(
                    isDownloading = false,
                    progress = 0f,
                    progressInfo = null,
                    lastError = getString(R.string.social_download_cancelled),
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() } ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.social_downloads_history)
                val qualityName = intent.getStringExtra(EXTRA_QUALITY)
                val quality = SocialQuality.entries.firstOrNull { it.name == qualityName }
                    ?: SocialQuality.Q720P
                val audioFormatName = intent.getStringExtra(EXTRA_AUDIO_FORMAT)
                val audioFormat = AudioDownloadFormat.entries.firstOrNull { it.name == audioFormatName }
                    ?: AudioDownloadFormat.M4A
                val allowPlaylist = intent.getBooleanExtra(EXTRA_ALLOW_PLAYLIST, false)
                val playlistItemsSpec = intent.getStringExtra(EXTRA_PLAYLIST_ITEMS)
                val entryId = url.hashCode().toUInt().toString(16)

                ensureChannel()
                val initialNotification = buildNotification(title, 0, null)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            initialNotification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, initialNotification)
                    }
                }

                activeJob?.cancel()
                val processId = "moshaghel_${System.currentTimeMillis()}"
                activeProcessId = processId
                _state.value = YtDlpServiceState(
                    isDownloading = true,
                    title = title,
                    progress = 0f,
                )
                DownloadsHistoryStore.upsert(
                    this,
                    DownloadHistoryEntry(
                        id = entryId,
                        title = title,
                        url = url,
                        status = DownloadEntryStatus.DOWNLOADING,
                    ),
                )

                activeJob = serviceScope.launch {
                    val result = YtDlpHelper.downloadToMoshaghel(
                        context = applicationContext,
                        url = url,
                        quality = quality,
                        allowPlaylist = allowPlaylist,
                        audioFormat = audioFormat,
                        playlistItemsSpec = playlistItemsSpec,
                        processId = processId,
                        onProgress = { fraction ->
                            _state.value = _state.value.copy(progress = fraction)
                        },
                        onProgressInfo = { info ->
                            _state.value = _state.value.copy(
                                progress = info.fraction,
                                progressInfo = info,
                            )
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 450L) {
                                lastNotifyMs = now
                                val nm = getSystemService(NotificationManager::class.java)
                                nm?.notify(
                                    NOTIFICATION_ID,
                                    buildNotification(
                                        title = title,
                                        percent = (info.fraction * 100).toInt().coerceIn(0, 100),
                                        speedLabel = info.speedLabel,
                                    ),
                                )
                            }
                        },
                    )
                    activeProcessId = null
                    result.onSuccess { saved ->
                        val savedPath = MoshaghelStorageManager.displaySavedPath(
                            saved.folder,
                            saved.fileName,
                        )
                        DownloadsHistoryStore.upsert(
                            applicationContext,
                            DownloadHistoryEntry(
                                id = entryId,
                                title = title,
                                url = url,
                                filePath = savedPath,
                                status = DownloadEntryStatus.COMPLETED,
                            ),
                        )
                        _state.value = _state.value.copy(
                            isDownloading = false,
                            progress = 1f,
                            lastSavedPath = savedPath,
                            lastError = null,
                            completedCount = _state.value.completedCount + 1,
                        )
                        showCompletionNotification(
                            title = title,
                            text = getString(R.string.storage_saved_to, savedPath),
                        )
                    }.onFailure { err ->
                        val msg = err.message ?: getString(R.string.social_download_failed)
                        DownloadsHistoryStore.upsert(
                            applicationContext,
                            DownloadHistoryEntry(
                                id = entryId,
                                title = title,
                                url = url,
                                status = DownloadEntryStatus.FAILED,
                                errorMessage = msg,
                            ),
                        )
                        _state.value = _state.value.copy(
                            isDownloading = false,
                            lastError = msg,
                        )
                        showCompletionNotification(
                            title = getString(R.string.social_download_failed),
                            text = msg,
                        )
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeProcessId?.let { YtDlpHelper.cancelDownload(it) }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.social_downloads_history),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        title: String,
        percent: Int,
        speedLabel: String?,
    ) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(title)
        .setContentText(
            listOfNotNull(
                "$percent%",
                speedLabel?.let { getString(R.string.social_stats_speed, it) },
            ).joinToString(" • "),
        )
        .setProgress(100, percent, percent == 0)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.cancel),
            PendingIntent.getService(
                this,
                1,
                Intent(this, YtDlpDownloadService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    private fun showCompletionNotification(
        title: String,
        text: String,
    ) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID + 1, notif)
    }

    companion object {
        const val ACTION_START = "dev.anilbeesetti.nextplayer.social.ACTION_START_DOWNLOAD"
        const val ACTION_CANCEL = "dev.anilbeesetti.nextplayer.social.ACTION_CANCEL_DOWNLOAD"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_QUALITY = "extra_quality"
        const val EXTRA_AUDIO_FORMAT = "extra_audio_format"
        const val EXTRA_ALLOW_PLAYLIST = "extra_allow_playlist"
        const val EXTRA_PLAYLIST_ITEMS = "extra_playlist_items"
        private const val CHANNEL_ID = "moshaghel_ytdlp_downloads"
        private const val NOTIFICATION_ID = 4421

        private val _state = MutableStateFlow(YtDlpServiceState())
        val state: StateFlow<YtDlpServiceState> = _state.asStateFlow()

        fun start(
            context: Context,
            url: String,
            title: String,
            quality: SocialQuality,
            audioFormat: AudioDownloadFormat,
            allowPlaylist: Boolean = false,
            playlistItemsSpec: String? = null,
        ) {
            val intent = Intent(context, YtDlpDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_QUALITY, quality.name)
                putExtra(EXTRA_AUDIO_FORMAT, audioFormat.name)
                putExtra(EXTRA_ALLOW_PLAYLIST, allowPlaylist)
                if (!playlistItemsSpec.isNullOrBlank()) {
                    putExtra(EXTRA_PLAYLIST_ITEMS, playlistItemsSpec)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancel(context: Context) {
            val intent = Intent(context, YtDlpDownloadService::class.java).setAction(ACTION_CANCEL)
            runCatching { context.startService(intent) }
        }
    }
}

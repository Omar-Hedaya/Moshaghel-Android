package dev.anilbeesetti.nextplayer.feature.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CaptureSessionState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val lastSavedFile: String? = null,
    val lastError: String? = null,
)

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var outputFile: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_START_RECORD -> handleStartRecord(intent)
            ACTION_PAUSE_RESUME -> handlePauseResume()
            ACTION_STOP -> stopRecordingAndSelf()
            ACTION_SCREENSHOT -> handleQuickScreenshot(intent)
        }
        return START_NOT_STICKY
    }

    private fun handleStartRecord(intent: Intent) {
        if (sessionStateInternal.value.isRecording) return
        val resultCode = intent.getIntExtra(
            EXTRA_RESULT_CODE,
            Activity.RESULT_CANCELED,
        )
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(
                EXTRA_RESULT_DATA,
                Intent::class.java,
            )
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            sessionStateInternal.value = sessionStateInternal.value.copy(
                lastError = "Screen capture permission denied",
            )
            stopSelf()
            return
        }

        ensureNotificationChannel()
        val settings = CaptureSettingsStore.load(this)
        val notification = buildNotification(isPaused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (settings.audioSource == CaptureAudioSource.MIC &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            ) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            startForeground(
                NOTIFICATION_ID,
                notification,
                type,
            )
        } else {
            startForeground(
                NOTIFICATION_ID,
                notification,
            )
        }

        val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = pm.getMediaProjection(
            resultCode,
            data,
        )
        if (projection == null) {
            stopRecordingAndSelf()
            return
        }
        mediaProjection = projection
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    stopRecordingAndSelf()
                }
            },
            null,
        )

        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        val targetWidth = if (settings.resolution.width > 0) {
            settings.resolution.width
        } else {
            metrics.widthPixels
        }
        val targetHeight = if (settings.resolution.height > 0) {
            settings.resolution.height
        } else {
            metrics.heightPixels
        }

        val dir = CaptureDirectoryManager.ensureDefaultDirectory(this)
        val destFile = File(
            dir,
            CaptureDirectoryManager.buildFileName(isVideo = true),
        )
        outputFile = destFile

        val started = runCatching {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            if (settings.audioSource == CaptureAudioSource.MIC) {
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setOutputFile(destFile.absolutePath)
            recorder.setVideoSize(
                targetWidth,
                targetHeight,
            )
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (settings.audioSource == CaptureAudioSource.MIC) {
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            }
            recorder.setVideoEncodingBitRate(settings.bitrateMbps * 1_000_000)
            recorder.setVideoFrameRate(settings.fps.value)
            recorder.prepare()

            virtualDisplay = projection.createVirtualDisplay(
                "MoshaghelCapture",
                targetWidth,
                targetHeight,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                null,
            )
            recorder.start()
            mediaRecorder = recorder
        }

        if (started.isSuccess) {
            sessionStateInternal.value = CaptureSessionState(
                isRecording = true,
                isPaused = false,
            )
        } else {
            sessionStateInternal.value = CaptureSessionState(
                isRecording = false,
                lastError = started.exceptionOrNull()?.message ?: "Recording failed",
            )
            destFile.delete()
            stopRecordingAndSelf()
        }
    }

    private fun handlePauseResume() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val recorder = mediaRecorder ?: return
        val current = sessionStateInternal.value
        if (!current.isRecording) return
        runCatching {
            if (current.isPaused) {
                recorder.resume()
            } else {
                recorder.pause()
            }
            val nextPaused = !current.isPaused
            sessionStateInternal.value = current.copy(isPaused = nextPaused)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(
                NOTIFICATION_ID,
                buildNotification(isPaused = nextPaused),
            )
        }
    }

    private fun handleQuickScreenshot(intent: Intent) {
        val resultCode = intent.getIntExtra(
            EXTRA_RESULT_CODE,
            Activity.RESULT_CANCELED,
        )
        val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(
                EXTRA_RESULT_DATA,
                Intent::class.java,
            )
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != Activity.RESULT_OK || data == null) return

        ensureNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(isPaused = false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(isPaused = false),
            )
        }
        val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = pm.getMediaProjection(
            resultCode,
            data,
        ) ?: run {
            stopSelf()
            return
        }
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        val reader = ImageReader.newInstance(
            metrics.widthPixels,
            metrics.heightPixels,
            PixelFormat.RGBA_8888,
            2,
        )
        val vd = projection.createVirtualDisplay(
            "MoshaghelShot",
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null,
        )
        reader.setOnImageAvailableListener(
            { r ->
                val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                runCatching {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * metrics.widthPixels
                    val bitmap = Bitmap.createBitmap(
                        metrics.widthPixels + rowPadding / pixelStride,
                        metrics.heightPixels,
                        Bitmap.Config.ARGB_8888,
                    )
                    bitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(
                        bitmap,
                        0,
                        0,
                        metrics.widthPixels,
                        metrics.heightPixels,
                    )
                    val dir = CaptureDirectoryManager.ensureDefaultDirectory(this)
                    val shotFile = File(
                        dir,
                        CaptureDirectoryManager.buildFileName(isVideo = false),
                    )
                    FileOutputStream(shotFile).use { out ->
                        cropped.compress(
                            Bitmap.CompressFormat.PNG,
                            100,
                            out,
                        )
                    }
                    if (cropped != bitmap) cropped.recycle()
                    bitmap.recycle()
                    sessionStateInternal.value = sessionStateInternal.value.copy(
                        lastSavedFile = shotFile.absolutePath,
                    )
                }
                image.close()
                vd.release()
                reader.close()
                projection.stop()
                stopSelf()
            },
            null,
        )
    }

    private fun stopRecordingAndSelf() {
        val savedPath = outputFile?.absolutePath
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        outputFile = null

        sessionStateInternal.value = sessionStateInternal.value.copy(
            isRecording = false,
            isPaused = false,
            lastSavedFile = savedPath ?: sessionStateInternal.value.lastSavedFile,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (sessionStateInternal.value.isRecording) {
            runCatching { mediaRecorder?.stop() }
        }
        runCatching { mediaRecorder?.release() }
        runCatching { virtualDisplay?.release() }
        runCatching { mediaProjection?.stop() }
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.capture_tab),
                NotificationManager.IMPORTANCE_LOW,
            )
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(isPaused: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_IMMUTABLE,
        )
        val pauseIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, ScreenCaptureService::class.java).apply {
                action = ACTION_PAUSE_RESUME
            },
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(
            this,
            CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_play)
            .setContentTitle(getString(R.string.capture_tab))
            .setContentText(
                getString(
                    if (isPaused) R.string.capture_paused else R.string.capture_recording_active,
                ),
            )
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(
                0,
                getString(
                    if (isPaused) R.string.capture_resume else R.string.capture_pause,
                ),
                pauseIntent,
            )
            .addAction(
                0,
                getString(R.string.capture_stop),
                stopIntent,
            )
            .build()
    }

    companion object {
        const val ACTION_START_RECORD = "dev.anilbeesetti.nextplayer.capture.START"
        const val ACTION_PAUSE_RESUME = "dev.anilbeesetti.nextplayer.capture.PAUSE_RESUME"
        const val ACTION_STOP = "dev.anilbeesetti.nextplayer.capture.STOP"
        const val ACTION_SCREENSHOT = "dev.anilbeesetti.nextplayer.capture.SCREENSHOT"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "moshaghel_capture_channel"
        private const val NOTIFICATION_ID = 7041

        private val sessionStateInternal = MutableStateFlow(CaptureSessionState())
        val sessionState: StateFlow<CaptureSessionState> = sessionStateInternal.asStateFlow()
    }
}

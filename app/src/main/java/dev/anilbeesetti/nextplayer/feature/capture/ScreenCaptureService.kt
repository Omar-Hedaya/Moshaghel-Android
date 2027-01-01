package dev.anilbeesetti.nextplayer.feature.capture

import android.annotation.SuppressLint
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
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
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

    @Volatile
    private var recordWidth = 0

    @Volatile
    private var recordHeight = 0
    private var videoEncoder: MediaCodec? = null
    private var videoInputSurface: Surface? = null
    private var audioEncoder: MediaCodec? = null
    private var micRecord: AudioRecord? = null
    private var internalRecord: AudioRecord? = null
    private var muxer: MediaMuxer? = null

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var hasAudioTrack = false
    private val muxerLock = Any()
    private val muxerStarted = AtomicBoolean(false)
    private val recordingFlag = AtomicBoolean(false)
    private val pausedFlag = AtomicBoolean(false)

    @Volatile
    private var clock = CaptureClock()

    private var videoThread: Thread? = null
    private var audioThread: Thread? = null
    private var tempFile: File? = null
    private var finalFile: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        try {
            when (intent?.action) {
                ACTION_START_RECORD -> handleStartRecord(intent)
                ACTION_PAUSE_RESUME -> handlePauseResume()
                ACTION_STOP -> stopRecordingAndSelf()
                ACTION_SCREENSHOT -> handleQuickScreenshot(intent)
            }
        } catch (t: Throwable) {
            sessionStateInternal.value = sessionStateInternal.value.copy(
                lastError = t.message ?: "Capture failed",
            )
            if (!recordingFlag.get()) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun handleStartRecord(intent: Intent) {
        if (recordingFlag.get()) return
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
        val wantsMic = settings.audioSource == CaptureAudioSource.MIC ||
            settings.audioSource == CaptureAudioSource.BOTH
        val wantsInternal = (settings.audioSource == CaptureAudioSource.INTERNAL ||
            settings.audioSource == CaptureAudioSource.BOTH) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val notification = buildNotification(isPaused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (wantsMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
        ) ?: run {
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
        val (targetWidth, targetHeight) = CaptureDirectoryManager.resolveDimensions(
            resolution = settings.resolution,
            orientation = settings.orientation,
            displayWidth = metrics.widthPixels,
            displayHeight = metrics.heightPixels,
        )

        val fileName = CaptureDirectoryManager.buildFileName(isVideo = true)
        val tmp = File(
            CaptureDirectoryManager.tempDir(this),
            "$fileName.tmp",
        )
        val dst = File(
            CaptureDirectoryManager.ensureDefaultDirectory(this),
            fileName,
        )
        tempFile = tmp
        finalFile = dst
        videoTrackIndex = -1
        audioTrackIndex = -1
        muxerStarted.set(false)
        hasAudioTrack = wantsMic || wantsInternal

        val started = runCatching {
            val vCodec = createVideoEncoder(
                settings = settings,
                width = targetWidth,
                height = targetHeight,
            )
            val inputSurface = vCodec.createInputSurface()
            vCodec.start()
            videoEncoder = vCodec
            videoInputSurface = inputSurface

            muxer = MediaMuxer(
                tmp.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            )

            if (hasAudioTrack) {
                prepareAudioPipeline(
                    projection = projection,
                    wantsMic = wantsMic,
                    wantsInternal = wantsInternal,
                )
            }

            recordWidth = targetWidth
            recordHeight = targetHeight
            virtualDisplay = projection.createVirtualDisplay(
                "MoshaghelCapture",
                targetWidth,
                targetHeight,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null,
            )

            clock = CaptureClock()
            recordingFlag.set(true)
            pausedFlag.set(false)

            videoThread = Thread(
                { drainVideoEncoder() },
                "MoshaghelVideoDrain",
            ).apply { start() }

            if (hasAudioTrack && audioEncoder != null) {
                audioThread = Thread(
                    { pumpAndDrainAudio() },
                    "MoshaghelAudioCapture",
                ).apply { start() }
            }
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
            tmp.delete()
            stopRecordingAndSelf()
        }
    }

    @SuppressLint("MissingPermission")
    private fun prepareAudioPipeline(
        projection: MediaProjection,
        wantsMic: Boolean,
        wantsInternal: Boolean,
    ) {
        val sampleRate = 48_000
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            channelConfig,
            pcmEncoding,
        ).coerceAtLeast(4096)

        if (wantsMic) {
            runCatching {
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    channelConfig,
                    pcmEncoding,
                    minBuf * 2,
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    rec.startRecording()
                    micRecord = rec
                } else {
                    rec.release()
                }
            }
        }
        if (wantsInternal && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .build()
                val rec = AudioRecord.Builder()
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(pcmEncoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelConfig)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    rec.startRecording()
                    internalRecord = rec
                } else {
                    rec.release()
                }
            }
        }
        if (micRecord == null && internalRecord == null) {
            hasAudioTrack = false
            return
        }
        val aFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            1,
        ).apply {
            setInteger(
                MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC,
            )
            setInteger(
                MediaFormat.KEY_BIT_RATE,
                128_000,
            )
            setInteger(
                MediaFormat.KEY_MAX_INPUT_SIZE,
                16_384,
            )
        }
        audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(
                aFormat,
                null,
                null,
                MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            start()
        }
    }

    /**
     * Hardware-only encoder. HEVC is used only if requested and a hardware encoder exists;
     * any configure failure falls back to hardware-friendly H.264.
     */
    private fun createVideoEncoder(
        settings: CaptureSettings,
        width: Int,
        height: Int,
    ): MediaCodec {
        val preferred = CaptureEncoderSelector.resolveMime(settings.codec)
        val attempts = if (preferred == CaptureCodec.H264.mime) {
            listOf(CaptureCodec.H264.mime)
        } else {
            listOf(preferred, CaptureCodec.H264.mime)
        }
        var lastError: Throwable? = null
        for (mime in attempts) {
            val isHevc = mime == CaptureCodec.HEVC.mime
            val bitrate = CaptureSettings(
                resolution = settings.resolution,
                fps = settings.fps,
                quality = settings.quality,
                codec = if (isHevc) CaptureCodec.HEVC else CaptureCodec.H264,
            ).resolveBitrateBps()
            val format = MediaFormat.createVideoFormat(mime, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, settings.fps.value)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                )
                // Static screens: re-emit the last frame at a low rate so duration/seek stay clean
                // without burning CPU; motion is submitted at the full target FPS.
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, IDLE_REPEAT_AFTER_US)
            }
            var codec: MediaCodec? = null
            try {
                val hwName = CaptureEncoderSelector.hardwareEncoderName(mime)
                codec = if (hwName != null) {
                    MediaCodec.createByCodecName(hwName)
                } else {
                    MediaCodec.createEncoderByType(mime)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return codec
            } catch (t: Throwable) {
                lastError = t
                runCatching { codec?.release() }
            }
        }
        throw lastError ?: IllegalStateException("No video encoder available")
    }

    private fun drainVideoEncoder() {
        val encoder = videoEncoder ?: return
        val info = MediaCodec.BufferInfo()

        while (recordingFlag.get()) {
            val outIndex = encoder.dequeueOutputBuffer(
                info,
                10_000L,
            )
            when {
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted.get()) {
                            videoTrackIndex = muxer?.addTrack(encoder.outputFormat) ?: -1
                            maybeStartMuxerLocked()
                        }
                    }
                }

                outIndex >= 0 -> {
                    val buf = encoder.getOutputBuffer(outIndex)
                    if (buf != null &&
                        info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        muxerStarted.get() &&
                        !pausedFlag.get()
                    ) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        info.presentationTimeUs = clock.nextPtsUs(CaptureClock.TRACK_VIDEO)
                        synchronized(muxerLock) {
                            muxer?.writeSampleData(
                                videoTrackIndex,
                                buf,
                                info,
                            )
                        }
                    }
                    encoder.releaseOutputBuffer(
                        outIndex,
                        false,
                    )
                }
            }
        }
    }

    private fun pumpAndDrainAudio() {
        val encoder = audioEncoder ?: return
        val info = MediaCodec.BufferInfo()
        val micBuf = ByteArray(4096)
        val intBuf = ByteArray(4096)
        val mixedBuf = ByteArray(4096)

        while (recordingFlag.get()) {
            if (!pausedFlag.get()) {
                val micRead = micRecord?.read(
                    micBuf,
                    0,
                    micBuf.size,
                ) ?: 0
                val intRead = internalRecord?.read(
                    intBuf,
                    0,
                    intBuf.size,
                ) ?: 0
                val bytesRead = maxOf(
                    micRead,
                    intRead,
                )
                if (bytesRead > 0) {
                    mixPcm16(
                        micBuf = micBuf,
                        micLen = micRead.coerceAtLeast(0),
                        intBuf = intBuf,
                        intLen = intRead.coerceAtLeast(0),
                        outBuf = mixedBuf,
                    )
                    val inIdx = encoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)
                        inBuf?.clear()
                        inBuf?.put(
                            mixedBuf,
                            0,
                            bytesRead,
                        )
                        encoder.queueInputBuffer(
                            inIdx,
                            0,
                            bytesRead,
                            clock.nextPtsUs(CaptureClock.TRACK_AUDIO),
                            0,
                        )
                    }
                }
            }

            while (true) {
                val outIdx = encoder.dequeueOutputBuffer(
                    info,
                    0L,
                )
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(muxerLock) {
                        if (!muxerStarted.get()) {
                            audioTrackIndex = muxer?.addTrack(encoder.outputFormat) ?: -1
                            maybeStartMuxerLocked()
                        }
                    }
                } else if (outIdx >= 0) {
                    val outBuf = encoder.getOutputBuffer(outIdx)
                    if (outBuf != null &&
                        info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        muxerStarted.get() &&
                        !pausedFlag.get()
                    ) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        synchronized(muxerLock) {
                            muxer?.writeSampleData(
                                audioTrackIndex,
                                outBuf,
                                info,
                            )
                        }
                    }
                    encoder.releaseOutputBuffer(
                        outIdx,
                        false,
                    )
                } else {
                    break
                }
            }
        }
    }

    private fun mixPcm16(
        micBuf: ByteArray,
        micLen: Int,
        intBuf: ByteArray,
        intLen: Int,
        outBuf: ByteArray,
    ) {
        val len = maxOf(
            micLen,
            intLen,
        )
        val micShorts = ByteBuffer.wrap(micBuf).order(ByteOrder.LITTLE_ENDIAN)
        val intShorts = ByteBuffer.wrap(intBuf).order(ByteOrder.LITTLE_ENDIAN)
        val outShorts = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until (len / 2)) {
            val a = if (i * 2 + 1 < micLen) micShorts.getShort(i * 2).toInt() else 0
            val b = if (i * 2 + 1 < intLen) intShorts.getShort(i * 2).toInt() else 0
            val sum = (a + b).coerceIn(
                Short.MIN_VALUE.toInt(),
                Short.MAX_VALUE.toInt(),
            )
            outShorts.putShort(
                i * 2,
                sum.toShort(),
            )
        }
    }

    private fun maybeStartMuxerLocked() {
        val videoReady = videoTrackIndex >= 0
        val audioReady = !hasAudioTrack || audioTrackIndex >= 0
        if (videoReady && audioReady && !muxerStarted.get()) {
            muxer?.start()
            muxerStarted.set(true)
        }
    }

    private fun handlePauseResume() {
        if (!recordingFlag.get()) return
        val nextPaused = !pausedFlag.get()
        if (nextPaused) clock.pause() else clock.resume()
        pausedFlag.set(nextPaused)
        sessionStateInternal.value = sessionStateInternal.value.copy(isPaused = nextPaused)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NOTIFICATION_ID,
            buildNotification(isPaused = nextPaused),
        )
    }

    private fun handleQuickScreenshot(intent: Intent) {
        try {
            if (recordingFlag.get() && virtualDisplay != null) {
                captureDuringRecording()
                return
            }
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
                // No projection session: ask for permission (NEW_TASK is added by start()).
                CapturePermissionActivity.start(
                    context = this,
                    mode = CapturePermissionActivity.MODE_SCREENSHOT,
                )
                stopSelf()
                return
            }
            captureWithNewProjection(resultCode, data)
        } catch (t: Throwable) {
            failScreenshot(t)
        }
    }

    private fun failScreenshot(t: Throwable) {
        if (!recordingFlag.get()) {
            sessionStateInternal.value = sessionStateInternal.value.copy(
                lastError = t.message ?: "Screenshot failed",
            )
            @Suppress("DEPRECATION")
            runCatching { stopForeground(true) }
            runCatching { mediaProjection?.stop() }
            stopSelf()
        } else {
            sessionStateInternal.value = sessionStateInternal.value.copy(
                lastError = t.message ?: "Screenshot failed",
            )
        }
    }

    private fun saveScreenshotImage(
        image: android.media.Image,
        width: Int,
        height: Int,
    ) {
        val plane = image.planes[0]
        val pixelStride = plane.pixelStride
        val rowPadding = plane.rowStride - pixelStride * width
        val bitmap = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888,
        )
        bitmap.copyPixelsFromBuffer(plane.buffer)
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
        val name = CaptureDirectoryManager.buildFileName(isVideo = false)
        val tmpShot = File(
            CaptureDirectoryManager.tempDir(this),
            "$name.tmp",
        )
        val dstShot = File(
            CaptureDirectoryManager.screenshotsDirectory(this),
            name,
        )
        FileOutputStream(tmpShot).use { out ->
            cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val committed = CaptureDirectoryManager.commitTempFileAtomically(
            context = this,
            tempFile = tmpShot,
            finalFile = dstShot,
            mimeType = "image/png",
        )
        if (cropped != bitmap) cropped.recycle()
        bitmap.recycle()
        sessionStateInternal.value = sessionStateInternal.value.copy(
            lastSavedFile = committed.absolutePath,
        )
    }

    /** Screenshot using the already-running projection by temporarily pointing the display at an ImageReader. */
    private fun captureDuringRecording() {
        val display = virtualDisplay ?: return
        val width = recordWidth
        val height = recordHeight
        val encoderSurface = videoInputSurface
        if (width <= 0 || height <= 0 || encoderSurface == null) return
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val finished = AtomicBoolean(false)
        val restore = {
            runCatching { display.surface = encoderSurface }
            runCatching { reader.close() }
        }
        reader.setOnImageAvailableListener(
            { r ->
                if (finished.get()) return@setOnImageAvailableListener
                val image = runCatching { r.acquireLatestImage() }.getOrNull()
                    ?: return@setOnImageAvailableListener
                if (!finished.compareAndSet(false, true)) {
                    image.close()
                    return@setOnImageAvailableListener
                }
                runCatching { saveScreenshotImage(image, width, height) }
                runCatching { image.close() }
                restore()
            },
            handler,
        )
        display.surface = reader.surface
        handler.postDelayed(
            {
                if (finished.compareAndSet(false, true)) restore()
            },
            SCREENSHOT_TIMEOUT_MS,
        )
    }

    private fun captureWithNewProjection(
        resultCode: Int,
        data: Intent,
    ) {
        ensureNotificationChannel()
        // startForeground (mediaProjection type) must precede getMediaProjection/createVirtualDisplay.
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
        val projection = pm.getMediaProjection(resultCode, data)
        if (projection == null) {
            failScreenshot(IllegalStateException("No media projection"))
            return
        }
        mediaProjection = projection
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        // Android 14+ requires a registered callback before createVirtualDisplay.
        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!recordingFlag.get()) stopSelf()
                }
            },
            handler,
        )
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val shotDisplay = projection.createVirtualDisplay(
            "MoshaghelShot",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler,
        )
        val finished = AtomicBoolean(false)
        val cleanup = {
            runCatching { shotDisplay?.release() }
            runCatching { reader.close() }
            runCatching { projection.stop() }
            mediaProjection = null
            @Suppress("DEPRECATION")
            runCatching { stopForeground(true) }
            stopSelf()
        }
        reader.setOnImageAvailableListener(
            { r ->
                if (finished.get()) return@setOnImageAvailableListener
                val image = runCatching { r.acquireLatestImage() }.getOrNull()
                    ?: return@setOnImageAvailableListener
                if (!finished.compareAndSet(false, true)) {
                    image.close()
                    return@setOnImageAvailableListener
                }
                runCatching { saveScreenshotImage(image, width, height) }
                runCatching { image.close() }
                cleanup()
            },
            handler,
        )
        handler.postDelayed(
            {
                if (finished.compareAndSet(false, true)) cleanup()
            },
            SCREENSHOT_TIMEOUT_MS,
        )
    }

    private fun stopRecordingAndSelf() {
        val wasStarted = muxerStarted.get()
        recordingFlag.set(false)
        pausedFlag.set(false)

        runCatching { videoThread?.join(1500L) }
        runCatching { audioThread?.join(1500L) }
        videoThread = null
        audioThread = null

        runCatching { micRecord?.stop() }
        runCatching { micRecord?.release() }
        micRecord = null
        runCatching { internalRecord?.stop() }
        runCatching { internalRecord?.release() }
        internalRecord = null

        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null
        runCatching { videoInputSurface?.release() }
        videoInputSurface = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null

        if (wasStarted) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        muxer = null

        val tmp = tempFile
        val dst = finalFile
        var savedPath: String? = null
        if (tmp != null && dst != null && tmp.exists() && tmp.length() > 0L && wasStarted) {
            val committed = CaptureDirectoryManager.commitTempFileAtomically(
                context = this,
                tempFile = tmp,
                finalFile = dst,
                mimeType = "video/mp4",
            )
            savedPath = committed.absolutePath
        } else {
            tmp?.delete()
        }
        tempFile = null
        finalFile = null

        sessionStateInternal.value = sessionStateInternal.value.copy(
            isRecording = false,
            isPaused = false,
            lastSavedFile = savedPath ?: sessionStateInternal.value.lastSavedFile,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (recordingFlag.get()) {
            stopRecordingAndSelf()
        }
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
        private const val IDLE_REPEAT_AFTER_US = 500_000L
        private const val SCREENSHOT_TIMEOUT_MS = 3_000L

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

package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.text.Cue
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface SleepTimerMode {
    data object Off : SleepTimerMode
    data class Countdown(val remainingSeconds: Long) : SleepTimerMode
    data object EndOfVideo : SleepTimerMode
    data object EndOfChapter : SleepTimerMode
}

data class AbLoopPoints(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
) {
    val isActive: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs

    fun withPointA(positionMs: Long): AbLoopPoints {
        val safeA = max(
            0L,
            positionMs,
        )
        val validB = pointBMs?.takeIf { it > safeA }
        return AbLoopPoints(
            pointAMs = safeA,
            pointBMs = validB,
        )
    }

    fun withPointB(positionMs: Long): AbLoopPoints? {
        val a = pointAMs ?: return null
        if (positionMs <= a) return null
        return copy(pointBMs = positionMs)
    }
}

data class VideoBookmark(
    val id: String,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long,
)

enum class ActiveToolDialog {
    SLEEP_TIMER,
    AB_LOOP,
    BOOKMARKS,
    TECH_INFO,
    AUDIO_SWITCHER,
    SKIP_OFFSETS,
    WATCH_STATS,
    AUTO_SUBTITLES,
    SILENCE_SKIP,
    AUDIO_PROFILE,
    SLOW_MO_PITCH,
    CROSS_FILE_JUMP,
    CROP_ZOOM,
    BACKGROUND_AUDIO,
    SUB_LANG_STYLE,
    DUAL_SUBTITLE,
    SMART_PIP,
    SUBTITLE_SEARCH,
    VIDEO_NOTES,
    EXTRA_DIM,
    HOLD_SPEED_BOOST,
}

@Stable
class PlayerToolsController(
    context: Context,
) {
    private val appContext = context.applicationContext

    var sleepTimerMode by mutableStateOf<SleepTimerMode>(SleepTimerMode.Off)
    var abLoopPoints by mutableStateOf(AbLoopPoints())
    var bookmarks by mutableStateOf<List<VideoBookmark>>(emptyList())
    var videoNotes by mutableStateOf<List<VideoNote>>(emptyList())
    var extraDimAlpha by mutableStateOf(0f)
    var holdSpeedBoost by mutableStateOf(HoldSpeedBoostStore.load(appContext))
    var upNextDismissed by mutableStateOf(false)
    var activeDialog by mutableStateOf<ActiveToolDialog?>(null)
    var isAudioOnlyDimActive by mutableStateOf(false)
    var isSmartLockActive by mutableStateOf(false)
    var isLectureModeActive by mutableStateOf(false)
    var showDiagnosticsOverlay by mutableStateOf(false)
    var dualSubtitleState by mutableStateOf(DualSubtitleState())
    var isHistoryLocked by mutableStateOf(SessionHistoryLockStore.isHistoryLocked(appContext))
    var scrubPreviewPositionMs by mutableStateOf<Long?>(null)
    var lastPreSeekPositionMs by mutableStateOf<Long?>(null)
    var subtitlesQuickHidden by mutableStateOf(false)
    var trackMismatchHintDismissed by mutableStateOf(false)
    var resourceHintDismissed by mutableStateOf(false)
    var lowBatteryHintDismissed by mutableStateOf(false)
    var stampScreenshot by mutableStateOf(
        CleanScreenshotHelper.isStampEnabled(appContext),
    )
    var cropZoomFrame by mutableStateOf(CropZoomFrame())
    var slideSnapCount by mutableStateOf(0)
    var backgroundAudioSettings by mutableStateOf(BackgroundAudioStore.load(appContext))
    var silenceSkipSettings by mutableStateOf(SilenceSkipStore.load(appContext))
    var audioProfile by mutableStateOf(MediaAudioProfile())
    var videoColorFilter by mutableStateOf(VideoColorFilter())
    var showColorFilterDialog by mutableStateOf(false)
    var subtitlePinchScale by mutableStateOf(1f)
    var isVideoMirrored by mutableStateOf(false)
    var showWifiRemoteDialog by mutableStateOf(false)
    var showLyricsDialog by mutableStateOf(false)
    var showWatchPartyDialog by mutableStateOf(false)
    var showSkipIntroDialog by mutableStateOf(false)
    var isPocketModeActive by mutableStateOf(false)
    var showMediaTagsDialog by mutableStateOf(false)
    var showAudioVisualizer by mutableStateOf(
        dev.anilbeesetti.nextplayer.core.common.VisualPolishPreferencesStore
            .isAudioVisualizerEnabled(appContext),
    )
    var showFocusMixerDialog by mutableStateOf(false)
    var lastScreenshotUri by mutableStateOf<Uri?>(null)
    var normalizeArabicSubtitles by mutableStateOf(
        SubtitleArabicNormalizer.isEnabled(appContext),
    )
    var skipOffsets by mutableStateOf(SkipOffsets())
    var watchStats by mutableStateOf(WatchStatsStore.load(appContext))
    var currentMediaUri by mutableStateOf<Uri?>(null)
    var introSkippedForCurrentMedia = false

    private var videoSurfaceRef: WeakReference<View>? = null
    private var currentMediaKey: String? = null
    private var currentFolderKey: String = "default"

    fun attachVideoSurface(view: View?) {
        videoSurfaceRef = view?.let { WeakReference(it) }
    }

    fun getVideoSurface(): View? = videoSurfaceRef?.get()

    fun updateMediaKey(mediaKey: String?) {
        if (mediaKey == currentMediaKey) return
        currentMediaKey = mediaKey
        currentMediaUri = mediaKey?.let { runCatching { Uri.parse(it) }.getOrNull() }
        introSkippedForCurrentMedia = false
        resourceHintDismissed = false
        lowBatteryHintDismissed = false
        trackMismatchHintDismissed = false
        lastPreSeekPositionMs = null
        subtitlesQuickHidden = false
        scrubPreviewPositionMs = null
        abLoopPoints = AbLoopPoints()
        currentFolderKey = mediaKey?.substringBeforeLast('/')?.takeIf { it.isNotBlank() }
            ?: "default"
        skipOffsets = SkipOffsetsStore.load(
            context = appContext,
            folderKey = currentFolderKey,
        )
        cropZoomFrame = if (mediaKey.isNullOrBlank()) {
            CropZoomFrame()
        } else {
            CropZoomMemoryStore.load(
                context = appContext,
                mediaKey = mediaKey,
            )
        }
        slideSnapCount = if (mediaKey.isNullOrBlank()) {
            0
        } else {
            LectureSlideSnapHelper.getSnapCount(
                context = appContext,
                mediaKey = mediaKey,
            )
        }
        audioProfile = if (mediaKey.isNullOrBlank()) {
            MediaAudioProfile()
        } else {
            MediaAudioProfileStore.load(
                context = appContext,
                mediaKey = mediaKey,
            )
        }
        bookmarks = if (mediaKey.isNullOrBlank()) {
            emptyList()
        } else {
            VideoBookmarksStore.load(
                context = appContext,
                mediaKey = mediaKey,
            )
        }
        upNextDismissed = false
        videoNotes = if (mediaKey.isNullOrBlank()) {
            emptyList()
        } else {
            VideoNotesStore.load(
                context = appContext,
                mediaKey = mediaKey,
            )
        }
    }

    fun addVideoNote(
        positionMs: Long,
        text: String,
    ): VideoNote? {
        val key = currentMediaKey ?: return null
        val saved = VideoNotesStore.add(
            context = appContext,
            mediaKey = key,
            positionMs = positionMs,
            text = text,
        )
        videoNotes = VideoNotesStore.load(
            context = appContext,
            mediaKey = key,
        )
        return saved
    }

    fun deleteVideoNote(id: String) {
        val key = currentMediaKey ?: return
        VideoNotesStore.delete(
            context = appContext,
            mediaKey = key,
            id = id,
        )
        videoNotes = VideoNotesStore.load(
            context = appContext,
            mediaKey = key,
        )
    }

    fun saveHoldSpeedBoost(speed: Float) {
        holdSpeedBoost = speed
        HoldSpeedBoostStore.save(
            context = appContext,
            speed = speed,
        )
    }

    fun saveBackgroundAudio(settings: BackgroundAudioSettings) {
        backgroundAudioSettings = settings
        BackgroundAudioStore.save(
            context = appContext,
            settings = settings,
        )
    }

    fun updateHistoryLocked(locked: Boolean) {
        isHistoryLocked = locked
        SessionHistoryLockStore.setHistoryLocked(
            context = appContext,
            locked = locked,
        )
    }

    fun setScreenshotStamp(enabled: Boolean) {
        stampScreenshot = enabled
        CleanScreenshotHelper.setStampEnabled(
            context = appContext,
            enabled = enabled,
        )
    }

    fun saveCropZoom(frame: CropZoomFrame) {
        cropZoomFrame = frame
        val key = currentMediaKey ?: return
        CropZoomMemoryStore.save(
            context = appContext,
            mediaKey = key,
            frame = frame,
        )
    }

    fun incrementSlideSnap() {
        val key = currentMediaKey ?: return
        slideSnapCount = LectureSlideSnapHelper.incrementSnapCount(
            context = appContext,
            mediaKey = key,
        )
    }

    fun saveSilenceSkip(settings: SilenceSkipSettings) {
        silenceSkipSettings = settings
        SilenceSkipStore.save(
            context = appContext,
            settings = settings,
        )
    }

    fun resetSilenceSaved() {
        silenceSkipSettings = SilenceSkipStore.resetSaved(appContext)
    }

    fun saveAudioProfile(profile: MediaAudioProfile) {
        audioProfile = profile
        val key = currentMediaKey ?: return
        MediaAudioProfileStore.save(
            context = appContext,
            mediaKey = key,
            profile = profile,
        )
    }

    fun saveSkipOffsets(offsets: SkipOffsets) {
        skipOffsets = offsets
        SkipOffsetsStore.save(
            context = appContext,
            folderKey = currentFolderKey,
            offsets = offsets,
        )
    }

    fun rememberAudioTrack(trackIndex: Int) {
        val key = currentMediaKey ?: return
        AudioPreferenceStore.saveTrackIndex(
            context = appContext,
            mediaKey = key,
            trackIndex = trackIndex,
        )
    }

    fun getRememberedAudioTrack(): Int? {
        val key = currentMediaKey ?: return null
        return AudioPreferenceStore.loadTrackIndex(
            context = appContext,
            mediaKey = key,
        )
    }

    fun recordWatchSecond(decoderLabel: String) {
        WatchStatsStore.addSecond(
            context = appContext,
            decoderLabel = decoderLabel,
        )
        if (activeDialog == ActiveToolDialog.WATCH_STATS) {
            watchStats = WatchStatsStore.load(appContext)
        }
    }

    fun recordCompletedVideo() {
        WatchStatsStore.incrementCompleted(appContext)
        watchStats = WatchStatsStore.load(appContext)
    }

    fun refreshWatchStats() {
        watchStats = WatchStatsStore.load(appContext)
    }

    fun resetWatchStats() {
        WatchStatsStore.reset(appContext)
        watchStats = WatchStatsStore.load(appContext)
    }

    fun addBookmark(
        positionMs: Long,
        defaultLabelPrefix: String,
        customLabel: String? = null,
    ): VideoBookmark? {
        val key = currentMediaKey ?: return null
        val resolvedLabel = customLabel?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "$defaultLabelPrefix ${bookmarks.size + 1}"
        val bookmark = VideoBookmarksStore.add(
            context = appContext,
            mediaKey = key,
            positionMs = max(
                0L,
                positionMs,
            ),
            label = resolvedLabel,
        )
        bookmarks = VideoBookmarksStore.load(
            context = appContext,
            mediaKey = key,
        )
        return bookmark
    }

    fun deleteBookmark(id: String) {
        val key = currentMediaKey ?: return
        VideoBookmarksStore.delete(
            context = appContext,
            mediaKey = key,
            id = id,
        )
        bookmarks = VideoBookmarksStore.load(
            context = appContext,
            mediaKey = key,
        )
    }

    fun setSubtitleRtlNormalization(enabled: Boolean) {
        normalizeArabicSubtitles = enabled
        SubtitleArabicNormalizer.setEnabled(
            context = appContext,
            enabled = enabled,
        )
    }
}

val LocalPlayerTools = compositionLocalOf<PlayerToolsController?> { null }

object VideoBookmarksStore {
    private const val PREFS_NAME = "moshaghel_player_bookmarks"

    fun load(
        context: Context,
        mediaKey: String,
    ): List<VideoBookmark> {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            mediaKey,
            null,
        ) ?: return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        VideoBookmark(
                            id = obj.getString("id"),
                            positionMs = obj.getLong("positionMs"),
                            label = obj.optString(
                                "label",
                                formatTimestamp(obj.getLong("positionMs")),
                            ),
                            createdAtMs = obj.optLong(
                                "createdAtMs",
                                0L,
                            ),
                        ),
                    )
                }
            }.sortedBy { it.positionMs }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        mediaKey: String,
        positionMs: Long,
        label: String,
    ): VideoBookmark {
        val existing = load(
            context = context,
            mediaKey = mediaKey,
        )
        val item = VideoBookmark(
            id = UUID.randomUUID().toString(),
            positionMs = positionMs,
            label = label,
            createdAtMs = System.currentTimeMillis(),
        )
        save(
            context = context,
            mediaKey = mediaKey,
            items = (existing + item).sortedBy { it.positionMs },
        )
        return item
    }

    fun delete(
        context: Context,
        mediaKey: String,
        id: String,
    ) {
        val updated = load(
            context = context,
            mediaKey = mediaKey,
        ).filterNot { it.id == id }
        save(
            context = context,
            mediaKey = mediaKey,
            items = updated,
        )
    }

    private fun save(
        context: Context,
        mediaKey: String,
        items: List<VideoBookmark>,
    ) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put(
                        "id",
                        item.id,
                    )
                    put(
                        "positionMs",
                        item.positionMs,
                    )
                    put(
                        "label",
                        item.label,
                    )
                    put(
                        "createdAtMs",
                        item.createdAtMs,
                    )
                },
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                mediaKey,
                array.toString(),
            )
            .apply()
    }
}

object SubtitleArabicNormalizer {
    private const val PREFS_NAME = "moshaghel_prefs"
    private const val KEY_ENABLED = "subtitle_rtl_normalize"
    private const val RLE = "\u202B"
    private const val PDF = "\u202C"
    private const val RLM = "\u200F"
    private const val LRI = "\u2066"
    private const val PDI = "\u2069"
    private val ARABIC_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]")
    private val DIRECTION_CONTROLS = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val MIXED_LTR_TOKEN = Regex(
        """https?://\S+|[A-Za-z][A-Za-z0-9_.+#\-/:]*|[vV]?\d+(?:[.,:/\-]\d+)*[A-Za-z%+#]*""",
    )

    fun isEnabled(context: Context): Boolean = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getBoolean(
            KEY_ENABLED,
            true,
        )

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_ENABLED,
                enabled,
            )
            .apply()
    }

    fun normalizeCues(cues: List<Cue>?): List<Cue>? = cues?.map { cue ->
        val rawText = cue.text?.toString() ?: return@map cue
        val normalized = normalizeArabicCueText(rawText)
        if (normalized == rawText) {
            cue
        } else {
            cue.buildUpon()
                .setText(normalized)
                .build()
        }
    }

    internal fun normalizeArabicCueText(input: String): String {
        if (!ARABIC_REGEX.containsMatchIn(input)) return input
        return input.split("\n").joinToString("\n") { line ->
            if (!ARABIC_REGEX.containsMatchIn(line)) {
                line
            } else {
                val cleaned = line.replace(
                    DIRECTION_CONTROLS,
                    "",
                )
                    .replace(
                        '?',
                        '؟',
                    )
                    .replace(
                        ';',
                        '؛',
                    )
                    .trim()
                val guarded = MIXED_LTR_TOKEN.replace(cleaned) { match ->
                    "$LRI${match.value}$PDI"
                }
                "$RLE$RLM$guarded$RLM$PDF"
            }
        }
    }
}

object CleanScreenshotHelper {
    private const val PREFS_NAME = "moshaghel_prefs"
    private const val KEY_STAMP = "screenshot_stamp_enabled"

    fun isStampEnabled(context: Context): Boolean = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getBoolean(
            KEY_STAMP,
            false,
        )

    fun setStampEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_STAMP,
                enabled,
            )
            .apply()
    }

    suspend fun captureAndSave(
        context: Context,
        surfaceHost: View?,
        stampText: String? = null,
    ): Result<Uri> {
        val targetView = findVideoSurfaceView(surfaceHost)
            ?: return Result.failure(IllegalStateException("Video surface unavailable"))

        val bitmap = withContext(Dispatchers.Main) {
            captureBitmap(targetView)
        } ?: return Result.failure(IllegalStateException("Unable to capture video frame"))

        return withContext(Dispatchers.IO) {
            runCatching {
                val finalBitmap = if (!stampText.isNullOrBlank()) {
                    drawWatermark(
                        source = bitmap,
                        text = stampText,
                    )
                } else {
                    bitmap
                }
                try {
                    saveBitmapToPictures(
                        context = context,
                        bitmap = finalBitmap,
                    )
                } finally {
                    if (finalBitmap !== bitmap) finalBitmap.recycle()
                }
            }.also {
                bitmap.recycle()
            }
        }
    }

    private fun drawWatermark(
        source: Bitmap,
        text: String,
    ): Bitmap {
        val copy = source.copy(
            Bitmap.Config.ARGB_8888,
            true,
        )
        val canvas = android.graphics.Canvas(copy)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = (copy.height * 0.032f).coerceIn(
                18f,
                42f,
            )
            setShadowLayer(
                4f,
                1f,
                1f,
                android.graphics.Color.BLACK,
            )
        }
        val textWidth = paint.measureText(text)
        val pad = paint.textSize * 0.7f
        val x = (copy.width - textWidth - pad).coerceAtLeast(pad)
        val y = (copy.height - pad).coerceAtLeast(paint.textSize)
        val bgPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(
                128,
                0,
                0,
                0,
            )
        }
        canvas.drawRoundRect(
            x - pad * 0.4f,
            y - paint.textSize * 1.1f,
            x + textWidth + pad * 0.4f,
            y + pad * 0.35f,
            8f,
            8f,
            bgPaint,
        )
        canvas.drawText(
            text,
            x,
            y,
            paint,
        )
        return copy
    }

    private fun findVideoSurfaceView(root: View?): View? {
        root ?: return null
        if (root is SurfaceView || root is TextureView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findVideoSurfaceView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private suspend fun captureBitmap(view: View): Bitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        if (view is TextureView) {
            return view.bitmap
        }
        if (view is SurfaceView && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val bitmap = Bitmap.createBitmap(
                view.width,
                view.height,
                Bitmap.Config.ARGB_8888,
            )
            return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                runCatching {
                    PixelCopy.request(
                        view,
                        bitmap,
                        { copyResult ->
                            if (cont.isActive) {
                                if (copyResult == PixelCopy.SUCCESS) {
                                    cont.resumeWith(Result.success(bitmap))
                                } else {
                                    bitmap.recycle()
                                    cont.resumeWith(Result.success(null))
                                }
                            }
                        },
                        Handler(Looper.getMainLooper()),
                    )
                }.onFailure {
                    bitmap.recycle()
                    if (cont.isActive) cont.resumeWith(Result.success(null))
                }
            }
        }
        return null
    }

    private fun saveBitmapToPictures(
        context: Context,
        bitmap: Bitmap,
    ): Uri {
        val timestamp = SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.ROOT,
        ).format(Date())
        val fileName = "Moshaghel_$timestamp.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    fileName,
                )
                put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/png",
                )
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/Moshaghel",
                )
                put(
                    MediaStore.Images.Media.IS_PENDING,
                    1,
                )
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values,
            ) ?: error("Failed to create MediaStore entry")

            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    stream,
                )
            } ?: error("Failed to open output stream")

            values.clear()
            values.put(
                MediaStore.Images.Media.IS_PENDING,
                0,
            )
            resolver.update(
                uri,
                values,
                null,
                null,
            )
            return uri
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Moshaghel",
            ).apply { mkdirs() }
            val file = File(
                dir,
                fileName,
            )
            FileOutputStream(file).use { stream ->
                bitmap.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    stream,
                )
            }
            return Uri.fromFile(file)
        }
    }

    fun openScreenshot(
        context: Context,
        uri: Uri,
    ) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                uri,
                "image/*",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

fun formatTimestamp(positionMs: Long): String {
    val totalSeconds = max(
        0L,
        positionMs / 1000L,
    )
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(
            Locale.ROOT,
            "%d:%02d:%02d",
            hours,
            minutes,
            seconds,
        )
    } else {
        String.format(
            Locale.ROOT,
            "%02d:%02d",
            minutes,
            seconds,
        )
    }
}

fun formatCountdown(remainingSeconds: Long): String = formatTimestamp(
    max(
        0L,
        remainingSeconds,
    ) * 1000L,
)

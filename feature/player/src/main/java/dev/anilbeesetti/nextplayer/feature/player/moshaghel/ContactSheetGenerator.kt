package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SleepTimerFadeHelper {
    const val DEFAULT_FADE_WINDOW_SECONDS: Long = 12L

    /**
     * Smoothly scales playback volume from 1.0 down to 0.0 during the final
     * [fadeWindowSeconds] of a sleep timer countdown.
     */
    fun computeFadeVolume(
        remainingSeconds: Long,
        fadeWindowSeconds: Long = DEFAULT_FADE_WINDOW_SECONDS,
    ): Float {
        if (fadeWindowSeconds <= 0L || remainingSeconds >= fadeWindowSeconds) return 1.0f
        if (remainingSeconds <= 0L) return 0.0f
        return (remainingSeconds.toFloat() / fadeWindowSeconds.toFloat()).coerceIn(0.0f, 1.0f)
    }
}

/**
 * Generates a clean labeled 3x3 contact-sheet JPEG of evenly spaced frames
 * via MediaMetadataRetriever on a background thread and saves it to
 * Download/Moshaghel/Screenshots/ via MoshaghelStorageManager.
 */
object ContactSheetGenerator {

    fun computeSampleTimestampsMs(
        durationMs: Long,
        frameCount: Int = 9,
    ): List<Long> {
        if (durationMs <= 0L || frameCount <= 0) return emptyList()
        val start = (durationMs * 0.05).toLong()
        val end = (durationMs * 0.95).toLong().coerceAtLeast(start)
        if (frameCount == 1 || end == start) return listOf(start)
        val step = (end - start).toDouble() / (frameCount - 1)
        return List(frameCount) { idx ->
            (start + (idx * step).toLong()).coerceIn(0L, durationMs)
        }
    }

    fun generateAndSave(
        context: Context,
        mediaUri: Uri,
        columns: Int = 3,
        rows: Int = 3,
    ): Result<MoshaghelSaveResult> = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, mediaUri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION,
            )?.toLongOrNull() ?: error("Unable to read video duration")

            val timestamps = computeSampleTimestampsMs(durationMs, columns * rows)
            val cellW = 320
            val cellH = 180
            val pad = 8
            val sheetW = columns * cellW + (columns + 1) * pad
            val sheetH = rows * cellH + (rows + 1) * pad
            val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.BLACK)

            val labelBg = Paint().apply {
                color = Color.argb(180, 0, 0, 0)
            }
            val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 20f
            }

            timestamps.forEachIndexed { index, tsMs ->
                val frame = runCatching {
                    retriever.getFrameAtTime(
                        tsMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    )
                }.getOrNull() ?: return@forEachIndexed
                val col = index % columns
                val row = index / columns
                val left = pad + col * (cellW + pad)
                val top = pad + row * (cellH + pad)
                val dst = Rect(left, top, left + cellW, top + cellH)
                canvas.drawBitmap(frame, null, dst, null)
                frame.recycle()

                val label = formatTimestamp(tsMs)
                val tw = labelText.measureText(label)
                canvas.drawRect(
                    left + 4f,
                    top + cellH - 28f,
                    left + 12f + tw,
                    top + cellH - 4f,
                    labelBg,
                )
                canvas.drawText(label, left + 8f, top + cellH - 10f, labelText)
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
            val fileName = "Moshaghel_Grid_$stamp.jpg"
            val result = MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.SCREENSHOTS,
                desiredName = fileName,
                mimeType = "image/jpeg",
            ) { out ->
                sheet.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }.getOrThrow()
            sheet.recycle()
            result
        } finally {
            runCatching { retriever.release() }
        }
    }
}

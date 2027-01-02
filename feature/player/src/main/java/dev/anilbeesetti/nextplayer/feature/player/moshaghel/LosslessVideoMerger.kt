package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lossless video concat/merge using MediaExtractor + MediaMuxer stream copy
 * (zero re-encoding). Saves output to Download/Moshaghel/Clips/.
 */
object LosslessVideoMerger {
    private const val BUFFER_SIZE = 512 * 1024

    fun computeMergedPtsUs(
        sampleTimeUs: Long,
        offsetUs: Long,
        lastWrittenUs: Long,
    ): Long {
        val candidate = (sampleTimeUs + offsetUs).coerceAtLeast(0L)
        return if (candidate <= lastWrittenUs) lastWrittenUs + 1L else candidate
    }

    fun mergeVideos(
        context: Context,
        uris: List<Uri>,
    ): Result<MoshaghelSaveResult> = runCatching {
        require(uris.size >= 2) { "Select at least 2 videos to merge" }
        val tmpOut = File.createTempFile("moshaghel_merge_", ".mp4", context.cacheDir)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val firstEx = MediaExtractor().apply { setDataSource(context, uris.first(), null) }
            val videoTrackSrc = findTrack(firstEx, "video/") ?: run {
                firstEx.release()
                error("No video track in first file")
            }
            val audioTrackSrc = findTrack(firstEx, "audio/")
            val vFormat = firstEx.getTrackFormat(videoTrackSrc)
            val aFormat = audioTrackSrc?.let { firstEx.getTrackFormat(it) }
            firstEx.release()

            val mux = MediaMuxer(tmpOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val outVideoTrack = mux.addTrack(vFormat)
            val outAudioTrack = aFormat?.let { mux.addTrack(it) } ?: -1
            mux.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocate(BUFFER_SIZE)
            val info = MediaCodec.BufferInfo()
            var videoOffsetUs = 0L
            var audioOffsetUs = 0L
            var lastVideoPts = -1L
            var lastAudioPts = -1L

            for (uri in uris) {
                val ex = MediaExtractor().apply { setDataSource(context, uri, null) }
                try {
                    val vIdx = findTrack(ex, "video/")
                    var maxVUs = 0L
                    if (vIdx != null) {
                        ex.selectTrack(vIdx)
                        while (true) {
                            buffer.clear()
                            val size = ex.readSampleData(buffer, 0)
                            if (size < 0) break
                            val sampleTime = ex.sampleTime.coerceAtLeast(0L)
                            val pts = computeMergedPtsUs(sampleTime, videoOffsetUs, lastVideoPts)
                            lastVideoPts = pts
                            if (sampleTime > maxVUs) maxVUs = sampleTime
                            info.set(0, size, pts, ex.sampleFlags)
                            mux.writeSampleData(outVideoTrack, buffer, info)
                            ex.advance()
                        }
                        ex.unselectTrack(vIdx)
                        videoOffsetUs = lastVideoPts + 33_333L
                    }

                    if (outAudioTrack >= 0) {
                        val aIdx = findTrack(ex, "audio/")
                        if (aIdx != null) {
                            ex.selectTrack(aIdx)
                            while (true) {
                                buffer.clear()
                                val size = ex.readSampleData(buffer, 0)
                                if (size < 0) break
                                val sampleTime = ex.sampleTime.coerceAtLeast(0L)
                                val pts = computeMergedPtsUs(sampleTime, audioOffsetUs, lastAudioPts)
                                lastAudioPts = pts
                                info.set(0, size, pts, ex.sampleFlags)
                                mux.writeSampleData(outAudioTrack, buffer, info)
                                ex.advance()
                            }
                            audioOffsetUs = maxOf(lastAudioPts + 23_220L, videoOffsetUs)
                        } else {
                            audioOffsetUs = maxOf(audioOffsetUs + maxVUs, videoOffsetUs)
                        }
                    }
                } finally {
                    runCatching { ex.release() }
                }
            }

            if (muxerStarted) {
                runCatching { mux.stop() }
                muxerStarted = false
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
            val outName = "Moshaghel_Merged_$stamp.mp4"
            MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.CLIPS,
                desiredName = outName,
                mimeType = "video/mp4",
            ) { out ->
                tmpOut.inputStream().use { it.copyTo(out) }
            }.getOrThrow()
        } finally {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { tmpOut.delete() }
        }
    }

    private fun findTrack(
        extractor: MediaExtractor,
        mimePrefix: String,
    ): Int? = (0 until extractor.trackCount).firstOrNull { i ->
        extractor.getTrackFormat(i)
            .getString(MediaFormat.KEY_MIME)
            ?.startsWith(mimePrefix, ignoreCase = true) == true
    }
}

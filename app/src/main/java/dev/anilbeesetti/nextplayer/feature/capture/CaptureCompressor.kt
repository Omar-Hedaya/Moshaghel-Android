package dev.anilbeesetti.nextplayer.feature.capture

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Explicit, user-triggered, hardware-only (MediaCodec) re-encode for sharing.
 * Never runs automatically. Video: H.264 at a reduced bitrate; audio is copied as-is.
 */
object CaptureCompressor {
    private const val TIMEOUT_US = 10_000L
    private const val MAX_SHARE_BITRATE = 4_000_000

    /** Target bitrate for the shareable copy: ~55% of the source, capped, never below 800 kbps. */
    fun targetBitrate(sourceBitrate: Int, width: Int, height: Int, fps: Int): Int {
        val pixelBudget = (width.toLong() * height * fps / 20L).coerceIn(800_000L, MAX_SHARE_BITRATE.toLong()).toInt()
        val reduced = if (sourceBitrate > 0) (sourceBitrate * 0.55f).toInt() else pixelBudget
        return minOf(reduced, pixelBudget).coerceAtLeast(800_000)
    }

    fun compress(
        context: Context,
        source: File,
        cancelled: AtomicBoolean = AtomicBoolean(false),
        onProgress: (Float) -> Unit = {},
    ): Result<MoshaghelSaveResult> = runCatching {
        val tmp = File.createTempFile("moshaghel_opt_", ".mp4", context.cacheDir)
        try {
            transcode(source, tmp, cancelled, onProgress)
            if (cancelled.get()) error("cancelled")
            val name = source.nameWithoutExtension + "_optimized.mp4"
            MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.RECORDINGS,
                desiredName = name,
                mimeType = "video/mp4",
            ) { out -> tmp.inputStream().use { it.copyTo(out) } }.getOrThrow()
        } finally {
            tmp.delete()
        }
    }

    private fun transcode(
        src: File,
        dst: File,
        cancelled: AtomicBoolean,
        onProgress: (Float) -> Unit,
    ) {
        val videoExtractor = MediaExtractor().apply { setDataSource(src.absolutePath) }
        val audioExtractor = MediaExtractor().apply { setDataSource(src.absolutePath) }
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val vIdx = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("no video track")
            val aIdx = (0 until audioExtractor.trackCount).firstOrNull {
                audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            videoExtractor.selectTrack(vIdx)
            val inFormat = videoExtractor.getTrackFormat(vIdx)
            val width = inFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = inFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val fps = if (inFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                inFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60)
            } else {
                30
            }
            val durationUs = if (inFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                readDurationUs(src)
            }
            val sourceBitrate = if (inFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                inFormat.getInteger(MediaFormat.KEY_BIT_RATE)
            } else if (durationUs > 0) {
                (src.length() * 8L * 1_000_000L / durationUs).toInt()
            } else {
                0
            }

            val outFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate(sourceBitrate, width, height, fps))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                )
            }
            val hw = CaptureEncoderSelector.hardwareEncoderName(CaptureCodec.H264.mime)
            val enc = if (hw != null) {
                MediaCodec.createByCodecName(hw)
            } else {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
            encoder = enc
            enc.configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = enc.createInputSurface()
            enc.start()

            val dec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
            decoder = dec
            dec.configure(inFormat, surface, null, 0)
            dec.start()

            val mux = MediaMuxer(dst.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            if (videoExtractor.sampleTime >= 0 && inFormat.containsKey("rotation-degrees")) {
                mux.setOrientationHint(inFormat.getInteger("rotation-degrees"))
            }

            var videoTrack = -1
            var audioTrack = -1
            val dInfo = MediaCodec.BufferInfo()
            val eInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decoderDone = false
            var encoderDone = false
            var lastPts = -1L

            while (!encoderDone) {
                if (cancelled.get()) return
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val buf = dec.getInputBuffer(i)!!
                        val size = videoExtractor.readSampleData(buf, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, size, videoExtractor.sampleTime, 0)
                            videoExtractor.advance()
                        }
                    }
                }
                if (!decoderDone) {
                    val o = dec.dequeueOutputBuffer(dInfo, TIMEOUT_US)
                    if (o >= 0) {
                        val eos = dInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        val render = dInfo.size > 0
                        if (render) {
                            dec.releaseOutputBuffer(o, dInfo.presentationTimeUs * 1000L)
                        } else {
                            dec.releaseOutputBuffer(o, false)
                        }
                        if (eos) {
                            decoderDone = true
                            enc.signalEndOfInputStream()
                        }
                    }
                }
                val e = enc.dequeueOutputBuffer(eInfo, TIMEOUT_US)
                when {
                    e == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        videoTrack = mux.addTrack(enc.outputFormat)
                        if (aIdx != null) {
                            audioExtractor.selectTrack(aIdx)
                            audioTrack = mux.addTrack(audioExtractor.getTrackFormat(aIdx))
                        }
                        mux.start()
                        muxerStarted = true
                    }

                    e >= 0 -> {
                        val out: ByteBuffer? = enc.getOutputBuffer(e)
                        val isConfig = eInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (out != null && eInfo.size > 0 && !isConfig && muxerStarted) {
                            if (eInfo.presentationTimeUs <= lastPts) eInfo.presentationTimeUs = lastPts + 1
                            lastPts = eInfo.presentationTimeUs
                            out.position(eInfo.offset)
                            out.limit(eInfo.offset + eInfo.size)
                            mux.writeSampleData(videoTrack, out, eInfo)
                            if (durationUs > 0) {
                                onProgress((lastPts.toFloat() / durationUs).coerceIn(0f, 0.95f))
                            }
                        }
                        enc.releaseOutputBuffer(e, false)
                        if (eInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) encoderDone = true
                    }
                }
            }

            if (aIdx != null && audioTrack >= 0 && muxerStarted) {
                val buf = ByteBuffer.allocate(256 * 1024)
                val aInfo = MediaCodec.BufferInfo()
                while (!cancelled.get()) {
                    val size = audioExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    aInfo.set(0, size, audioExtractor.sampleTime, audioExtractor.sampleFlags)
                    mux.writeSampleData(audioTrack, buf, aInfo)
                    audioExtractor.advance()
                }
            }
            onProgress(1f)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }
    }

    private fun readDurationUs(file: File): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { r.release() }
        }
    }
}

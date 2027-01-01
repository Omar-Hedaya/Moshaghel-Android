package dev.anilbeesetti.nextplayer.feature.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureEncodingTest {

    @Test
    fun autoBitrateMatchesSmartTargets() {
        val r1080p30 = CaptureSettings(resolution = CaptureResolution.RES_1080P, fps = CaptureFps.FPS_30).resolveBitrateBps()
        val r1080p60 = CaptureSettings(resolution = CaptureResolution.RES_1080P, fps = CaptureFps.FPS_60).resolveBitrateBps()
        val r720p30 = CaptureSettings(resolution = CaptureResolution.RES_720P, fps = CaptureFps.FPS_30).resolveBitrateBps()
        assertEquals(6_000_000, r1080p30)
        assertTrue(r1080p60 in 10_000_000..12_000_000)
        assertTrue(r720p30 < r1080p30)
    }

    @Test
    fun hevcNeedsLessBitrateThanH264() {
        val h264 = CaptureSettings.autoBitrateBps(CaptureResolution.RES_1080P, CaptureFps.FPS_30, CaptureCodec.H264)
        val hevc = CaptureSettings.autoBitrateBps(CaptureResolution.RES_1080P, CaptureFps.FPS_30, CaptureCodec.HEVC)
        assertTrue(hevc < h264)
    }

    @Test
    fun manualPresetsUnchangedForH264() {
        assertEquals(
            8_000_000,
            CaptureSettings(quality = CaptureQuality.STANDARD).resolveBitrateBps(),
        )
    }

    @Test
    fun clockExcludesPausedTimeAndIsMonotonic() {
        var now = 0L
        val clock = CaptureClock { now }
        now = 1_000_000_000L
        val a = clock.nextPtsUs(CaptureClock.TRACK_VIDEO)
        clock.pause()
        now = 6_000_000_000L
        clock.resume()
        now = 7_000_000_000L
        val b = clock.nextPtsUs(CaptureClock.TRACK_VIDEO)
        val c = clock.nextPtsUs(CaptureClock.TRACK_VIDEO)
        assertEquals(1_000_000L, a)
        assertEquals(2_000_000L, b)
        assertTrue(c > b)
    }

    @Test
    fun compressorTargetIsLowerAndBounded() {
        val t = CaptureCompressor.targetBitrate(12_000_000, 1920, 1080, 30)
        assertTrue(t <= 4_000_000)
        assertTrue(t >= 800_000)
    }
}

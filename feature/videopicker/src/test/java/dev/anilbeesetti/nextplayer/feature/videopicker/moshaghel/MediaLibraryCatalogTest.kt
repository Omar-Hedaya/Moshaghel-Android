package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLibraryCatalogTest {

    @Test
    fun supportsAllRequestedVideoFormats() {
        val samples = listOf(
            "movie.mp4",
            "clip.mkv",
            "old.avi",
            "stream.flv",
            "win.wmv",
            "broadcast.ts",
            "cam.mov",
            "web.webm",
            "hevc_sample.m4v",
        )
        samples.forEach { name ->
            assertTrue("Expected video: $name", MediaLibraryCatalog.isSupportedVideo(name))
            assertEquals(MediaKind.VIDEO, MediaLibraryCatalog.classifyMediaType(name))
        }
    }

    @Test
    fun supportsAllRequestedAudioFormats() {
        val samples = listOf(
            "song.mp3",
            "voice.m4a",
            "track.aac",
            "lossless.flac",
            "pod.ogg",
            "note.opus",
            "raw.wav",
            "legacy.wma",
            "apple.alac",
            "surround.ac3",
            "cinema.dts",
        )
        samples.forEach { name ->
            assertTrue("Expected audio: $name", MediaLibraryCatalog.isSupportedAudio(name))
            assertEquals(MediaKind.AUDIO, MediaLibraryCatalog.classifyMediaType(name))
        }
    }

    @Test
    fun supportsAllRequestedImageFormats() {
        val samples = listOf(
            "photo.jpg",
            "photo.jpeg",
            "graphic.png",
            "modern.webp",
            "anim.gif",
            "bitmap.bmp",
            "iphone.heic",
            "camera.heif",
            "nextgen.avif",
        )
        samples.forEach { name ->
            assertTrue("Expected image: $name", MediaLibraryCatalog.isSupportedImage(name))
            assertEquals(MediaKind.IMAGE, MediaLibraryCatalog.classifyMediaType(name))
        }
    }

    @Test
    fun formatsDurationsCleanly() {
        assertEquals("0:00", MediaLibraryCatalog.formatDurationMs(0L))
        assertEquals("1:05", MediaLibraryCatalog.formatDurationMs(65_000L))
        assertEquals("1:02:03", MediaLibraryCatalog.formatDurationMs(3_723_000L))
    }
}

package dev.anilbeesetti.nextplayer.feature.social

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpHelperTest {

    @Test
    fun extractsUrlFromSharedText() {
        val text = "Watch this! https://youtu.be/dQw4w9WgXcQ?si=abc)"
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc", YtDlpHelper.extractFirstUrl(text))
        assertNull(YtDlpHelper.extractFirstUrl("no link here"))
    }

    @Test
    fun usesSafeTruncatedOutputTemplateToPreventErrno36() {
        assertEquals("%(title).50s [%(id)s].%(ext)s", YtDlpHelper.SAFE_OUTPUT_TEMPLATE)
        val tpl = YtDlpHelper.buildOutputTemplate(File("/tmp/out"))
        assertTrue(tpl.endsWith("%(title).50s [%(id)s].%(ext)s"))
    }

    @Test
    fun audioOnlyQualityIsFlaggedProperly() {
        assertTrue(SocialQuality.AUDIO_ONLY.isAudioOnly)
        assertTrue(SocialQuality.Q720P.formatSelector.contains("720"))
    }
}

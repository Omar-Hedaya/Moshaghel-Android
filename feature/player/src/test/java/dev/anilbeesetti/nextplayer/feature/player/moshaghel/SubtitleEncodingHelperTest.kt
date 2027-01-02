package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import dev.anilbeesetti.nextplayer.core.common.SubtitleEncodingMode
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleEncodingHelperTest {

    @Test
    fun decodesUtf8ArabicProperly() {
        val sample = "مرحبا بالعالم"
        val bytes = sample.toByteArray(Charsets.UTF_8)
        assertTrue(SubtitleEncodingHelper.isValidUtf8(bytes))
        assertEquals(sample, SubtitleEncodingHelper.decodeSubtitleBytes(bytes, SubtitleEncodingMode.AUTO))
    }

    @Test
    fun decodesWindows1256ArabicInAutoAndExplicitMode() {
        val sample = "مرحبا بالعالم"
        val cp1256 = Charset.forName("windows-1256")
        val bytes = sample.toByteArray(cp1256)
        assertFalse(SubtitleEncodingHelper.isValidUtf8(bytes))
        assertEquals(sample, SubtitleEncodingHelper.decodeSubtitleBytes(bytes, SubtitleEncodingMode.AUTO))
        assertEquals(sample, SubtitleEncodingHelper.decodeSubtitleBytes(bytes, SubtitleEncodingMode.WINDOWS_1256))
    }
}

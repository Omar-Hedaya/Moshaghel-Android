package dev.anilbeesetti.nextplayer.feature.network.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleDriveStreamHelperTest {

    @Test
    fun extractsFileIdAndBuildsDirectUrl() {
        val share = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrSt/view?usp=sharing"
        assertEquals("1AbCdEfGhIjKlMnOpQrSt", GoogleDriveStreamHelper.extractFileId(share))
        assertEquals(
            "https://drive.google.com/uc?export=download&confirm=t&id=1AbCdEfGhIjKlMnOpQrSt",
            GoogleDriveStreamHelper.toDirectStreamUrl(share),
        )
    }

    @Test
    fun handlesQueryIdFormatAndIgnoresNonDriveUrls() {
        val openUrl = "https://drive.google.com/open?id=1234567890ABCDEF"
        assertEquals("1234567890ABCDEF", GoogleDriveStreamHelper.extractFileId(openUrl))
        assertNull(GoogleDriveStreamHelper.toDirectStreamUrl("https://example.com/video.mp4"))
    }

    @Test
    fun buildsSubtitleSearchUrlWithLanguage() {
        val arUrl = GoogleDriveStreamHelper.buildSubtitleSearchUrl("Inception", "ar")
        assertTrue(arUrl.contains("sublanguageid-ara"))
        assertTrue(arUrl.contains("Inception"))
    }
}

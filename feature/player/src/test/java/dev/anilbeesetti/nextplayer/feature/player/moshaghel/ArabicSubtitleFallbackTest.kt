package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicSubtitleFallbackTest {
    @Test
    fun `language tag and filename detection identifies Arabic and English`() {
        assertTrue(ArabicSubtitleFallback.isArabicFileName("lecture_01.ar.srt"))
        assertTrue(ArabicSubtitleFallback.isArabicFileName("movie_ara.vtt"))
        assertTrue(ArabicSubtitleFallback.isArabicFileName("محاضرة_1.srt"))
        assertFalse(ArabicSubtitleFallback.isArabicFileName("lecture_01.en.srt"))

        assertTrue(ArabicSubtitleFallback.isEnglishFileName("lecture_01.en.srt"))
        assertTrue(ArabicSubtitleFallback.isEnglishFileName("movie.eng.ass"))
        assertFalse(ArabicSubtitleFallback.isEnglishFileName("lecture_01.ar.srt"))

        assertTrue(ArabicSubtitleFallback.isArabicLanguageTag("ar"))
        assertTrue(ArabicSubtitleFallback.isArabicLanguageTag("ar-EG"))
        assertTrue(ArabicSubtitleFallback.isArabicLanguageTag("ara"))
        assertTrue(ArabicSubtitleFallback.isEnglishLanguageTag("en-US"))
        assertTrue(ArabicSubtitleFallback.isEnglishLanguageTag("eng"))
    }

    @Test
    fun `resolvePriorityOrder strictly prefers local Arabic then embedded Arabic then English then none`() {
        val localWins = ArabicSubtitleFallback.resolvePriorityOrder(
            localFileNames = listOf("lec.en.srt", "lec.ar.srt"),
            embeddedLanguages = listOf("ar", "en"),
        )
        assertEquals(SubtitleFallbackSource.LOCAL_ARABIC, localWins.source)
        assertEquals("lec.ar.srt", localWins.localFileName)

        val embeddedWins = ArabicSubtitleFallback.resolvePriorityOrder(
            localFileNames = listOf("lec.en.srt"),
            embeddedLanguages = listOf("en", "ar"),
        )
        assertEquals(SubtitleFallbackSource.EMBEDDED_ARABIC, embeddedWins.source)
        assertEquals("ar", embeddedWins.embeddedLanguage)

        val englishFallback = ArabicSubtitleFallback.resolvePriorityOrder(
            localFileNames = listOf("lec.en.srt"),
            embeddedLanguages = listOf("fr"),
        )
        assertEquals(SubtitleFallbackSource.ENGLISH_FOR_TRANSLATION, englishFallback.source)
        assertEquals("lec.en.srt", englishFallback.localFileName)

        val embeddedEnglishFallback = ArabicSubtitleFallback.resolvePriorityOrder(
            localFileNames = emptyList(),
            embeddedLanguages = listOf("en-US"),
        )
        assertEquals(SubtitleFallbackSource.ENGLISH_FOR_TRANSLATION, embeddedEnglishFallback.source)
        assertEquals("en-US", embeddedEnglishFallback.embeddedLanguage)

        val noneFound = ArabicSubtitleFallback.resolvePriorityOrder(
            localFileNames = emptyList(),
            embeddedLanguages = listOf("ja", "fr"),
        )
        assertEquals(SubtitleFallbackSource.NONE, noneFound.source)
    }

    @Test
    fun `parseSrtBlocks and formatSrtBlocks preserve timings and apply BiDi normalization`() {
        val sample = """
            1
            00:00:01,000 --> 00:00:03,000
            مرحبا بكم في Android 15?

            2
            00:00:04,000 --> 00:00:06,000
            Hello world
        """.trimIndent()

        val parsed = ArabicSubtitleFallback.parseSrtBlocks(sample)
        assertEquals(2, parsed.size)
        assertEquals("00:00:01,000 --> 00:00:03,000", parsed[0].timingLine)

        val formatted = ArabicSubtitleFallback.formatSrtBlocks(parsed, normalizeArabic = true)
        assertTrue(formatted.contains("؟"))
        assertTrue(formatted.contains("\u2066Android\u2069"))
        assertTrue(formatted.contains("Hello world"))
    }
}

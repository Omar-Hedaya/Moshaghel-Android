package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerToolsTest {

    @Test
    fun `formatTimestamp formats mm-ss and h-mm-ss`() {
        assertEquals(
            "00:00",
            formatTimestamp(0L),
        )
        assertEquals(
            "02:05",
            formatTimestamp(125_000L),
        )
        assertEquals(
            "1:01:09",
            formatTimestamp(3_669_000L),
        )
    }

    @Test
    fun `abLoopPoints validates B after A and resets B if A passes B`() {
        val initial = AbLoopPoints()
        assertFalse(initial.isActive)
        assertNull(initial.withPointB(5_000L))

        val withA = initial.withPointA(10_000L)
        assertNull(withA.withPointB(10_000L))
        assertNull(withA.withPointB(8_000L))

        val active = withA.withPointB(20_000L)!!
        assertTrue(active.isActive)
        assertEquals(
            10_000L,
            active.pointAMs,
        )
        assertEquals(
            20_000L,
            active.pointBMs,
        )

        val movedA = active.withPointA(25_000L)
        assertFalse(movedA.isActive)
        assertNull(movedA.pointBMs)
    }

    @Test
    fun `normalizeArabicCueText wraps Arabic lines with RTL marks and normalizes punctuation`() {
        val english = "Hello, how are you?"
        assertEquals(
            english,
            SubtitleArabicNormalizer.normalizeArabicCueText(english),
        )

        val arabic = "مرحبا كيف حالك?"
        val normalized = SubtitleArabicNormalizer.normalizeArabicCueText(arabic)
        assertTrue(normalized.contains('؟'))
        assertTrue(normalized.startsWith("\u202B\u200F"))
        assertTrue(normalized.endsWith("\u200F\u202C"))

        val mixed = "Hello!\nكيف حالك;"
        val lines = SubtitleArabicNormalizer.normalizeArabicCueText(mixed).split("\n")
        assertEquals(
            "Hello!",
            lines[0],
        )
        assertTrue(lines[1].contains('؛'))
    }
}

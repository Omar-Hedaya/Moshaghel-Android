package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import dev.anilbeesetti.nextplayer.core.common.MediaTagOverride
import dev.anilbeesetti.nextplayer.core.common.MediaTagsStore
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecializedPart2Test {

    @Test
    fun pixelShiftStaysWithinSafeOledBounds() {
        for (tick in 0..10) {
            val (dx, dy) = OledBurnInHelper.computePixelShiftDp(tick)
            assertTrue(abs(dx) <= 4f && abs(dy) <= 4f)
        }
    }

    @Test
    fun mediaTagsRoundTripJsonCleanly() {
        val raw = MediaTagsStore.serialize(
            MediaTagOverride(title = "Lecture 5", artist = "Dr. Omar", album = "Physics"),
        )
        val parsed = MediaTagsStore.parseJson(raw)
        assertEquals("Lecture 5", parsed.title)
        assertEquals("Dr. Omar", parsed.artist)
        assertEquals("Physics", parsed.album)
    }
}

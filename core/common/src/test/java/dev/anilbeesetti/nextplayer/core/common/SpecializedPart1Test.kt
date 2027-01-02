package dev.anilbeesetti.nextplayer.core.common

import dev.anilbeesetti.nextplayer.core.common.storage.CleanerItem
import dev.anilbeesetti.nextplayer.core.common.storage.CleanerItemReason
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageCleaner
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecializedPart1Test {

    @Test
    fun skipIntroOutroWindowsWorkAccurately() {
        val cfg = SkipIntroOutroConfig(introSeconds = 15, outroSeconds = 20)
        assertTrue(SkipIntroOutroStore.shouldShowSkipIntro(5_000L, cfg))
        assertFalse(SkipIntroOutroStore.shouldShowSkipIntro(20_000L, cfg))
        assertTrue(SkipIntroOutroStore.shouldShowSkipOutro(85_000L, 100_000L, cfg))
        assertFalse(SkipIntroOutroStore.shouldShowSkipOutro(50_000L, 100_000L, cfg))
    }

    @Test
    fun storageCleanerSumsReclaimableBytes() {
        val items = listOf(
            CleanerItem(File("a.part"), 1000L, CleanerItemReason.TEMP_OR_PARTIAL),
            CleanerItem(File("b.mp4"), 2500L, CleanerItemReason.DUPLICATE),
        )
        assertEquals(3500L, MoshaghelStorageCleaner.computeReclaimableBytes(items))
    }
}

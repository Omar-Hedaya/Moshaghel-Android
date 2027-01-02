package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaybackPresetStoreTest {

    @Test
    fun resolvesVideoThenFolderThenNull() {
        assertEquals(
            "v:content://1",
            FolderPlaybackPresetStore.resolveKey(
                videoUri = "content://1",
                folderPath = "/movies",
                hasVideoOverride = { it == "content://1" },
                hasFolderOverride = { true },
            ),
        )
        assertEquals(
            "f:/movies",
            FolderPlaybackPresetStore.resolveKey(
                videoUri = "content://2",
                folderPath = "/movies/",
                hasVideoOverride = { false },
                hasFolderOverride = { it == "/movies" },
            ),
        )
        assertNull(
            FolderPlaybackPresetStore.resolveKey(
                videoUri = "content://3",
                folderPath = "/other",
                hasVideoOverride = { false },
                hasFolderOverride = { false },
            ),
        )
    }

    @Test
    fun matchesOrientationFilterProperly() {
        assertTrue(FolderPlaybackPresetStore.matchesOrientation(1080, 1920, OrientationFilter.PORTRAIT))
        assertFalse(FolderPlaybackPresetStore.matchesOrientation(1920, 1080, OrientationFilter.PORTRAIT))
        assertTrue(FolderPlaybackPresetStore.matchesOrientation(1920, 1080, OrientationFilter.LANDSCAPE))
        assertTrue(FolderPlaybackPresetStore.matchesOrientation(0, 0, OrientationFilter.ALL))
    }
}

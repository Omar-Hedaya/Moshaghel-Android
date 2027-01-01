package dev.anilbeesetti.nextplayer.settings.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubAppUpdaterTest {

    @Test
    fun `isNewerVersion compares semantic versions numerically`() {
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v1.0.0",
                "0.23.0-nightly.2",
            ),
        )
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.1",
                "0.23.0",
            ),
        )
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v1.10.0",
                "1.2.0",
            ),
        )
        assertFalse(
            GitHubAppUpdater.isNewerVersion(
                "v1.2.0",
                "1.10.0",
            ),
        )
        assertFalse(
            GitHubAppUpdater.isNewerVersion(
                "v1.2.3",
                "1.2.3",
            ),
        )
        assertFalse(
            GitHubAppUpdater.isNewerVersion(
                "1.2.2",
                "1.2.3",
            ),
        )
    }

    @Test
    fun `isNewerVersion handles prerelease tags`() {
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.0",
                "0.23.0-nightly.2",
            ),
        )
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.0-nightly.3",
                "0.23.0-nightly.2",
            ),
        )
        assertTrue(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.0-nightly.10",
                "0.23.0-nightly.2",
            ),
        )
        assertFalse(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.0-nightly.2",
                "0.23.0-nightly.2",
            ),
        )
        assertFalse(
            GitHubAppUpdater.isNewerVersion(
                "v0.23.0-nightly.2",
                "0.23.0",
            ),
        )
    }

    @Test
    fun `selectApkAsset prefers arm64-v8a when supported`() {
        val assets = listOf(
            GitHubAsset(
                "moshaghel-v1.0.0-universal.apk",
                "https://example.com/universal.apk",
            ),
            GitHubAsset(
                "moshaghel-v1.0.0-armeabi-v7a.apk",
                "https://example.com/armv7.apk",
            ),
            GitHubAsset(
                "moshaghel-v1.0.0-arm64-v8a.apk",
                "https://example.com/arm64.apk",
            ),
            GitHubAsset(
                "checksums.txt",
                "https://example.com/checksums.txt",
            ),
        )

        val selected = GitHubAppUpdater.selectApkAsset(
            assets = assets,
            supportedAbis = listOf(
                "arm64-v8a",
                "armeabi-v7a",
            ),
        )

        assertEquals(
            "moshaghel-v1.0.0-arm64-v8a.apk",
            selected?.name,
        )
    }

    @Test
    fun `selectApkAsset falls back to universal then first apk`() {
        val universalAssets = listOf(
            GitHubAsset(
                "moshaghel-v1.0.0-x86_64.apk",
                "https://example.com/x86_64.apk",
            ),
            GitHubAsset(
                "moshaghel-v1.0.0-universal.apk",
                "https://example.com/universal.apk",
            ),
        )
        assertEquals(
            "moshaghel-v1.0.0-universal.apk",
            GitHubAppUpdater.selectApkAsset(
                universalAssets,
                listOf("arm64-v8a"),
            )?.name,
        )

        val onlyOtherApk = listOf(
            GitHubAsset(
                "notes.txt",
                "https://example.com/notes.txt",
            ),
            GitHubAsset(
                "moshaghel-release.apk",
                "https://example.com/release.apk",
            ),
        )
        assertEquals(
            "moshaghel-release.apk",
            GitHubAppUpdater.selectApkAsset(
                onlyOtherApk,
                listOf("arm64-v8a"),
            )?.name,
        )

        assertNull(
            GitHubAppUpdater.selectApkAsset(
                listOf(
                    GitHubAsset(
                        "notes.txt",
                        "https://example.com/notes.txt",
                    ),
                ),
                listOf("arm64-v8a"),
            ),
        )
    }
}

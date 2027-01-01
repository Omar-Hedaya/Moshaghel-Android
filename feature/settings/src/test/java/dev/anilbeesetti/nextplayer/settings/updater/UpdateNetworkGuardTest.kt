package dev.anilbeesetti.nextplayer.settings.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNetworkGuardTest {
    @Test
    fun meteredAutoDownloadBlockedWhenWifiOnlyEnabled() {
        assertFalse(
            UpdateNetworkGuard.shouldAllowDownload(
                wifiOnlyEnabled = true,
                isMetered = true,
                isManualTrigger = false,
            ),
        )
        assertTrue(
            UpdateNetworkGuard.shouldAllowDownload(
                wifiOnlyEnabled = true,
                isMetered = false,
                isManualTrigger = false,
            ),
        )
        assertTrue(
            UpdateNetworkGuard.shouldAllowDownload(
                wifiOnlyEnabled = true,
                isMetered = true,
                isManualTrigger = true,
            ),
        )
    }
}

package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerUserPart2Test {

    @Test
    fun gestureRemapParsesAndFallsBack() {
        assertEquals(
            GestureAction.PLAYBACK_SPEED,
            GestureRemapStore.parseAction("PLAYBACK_SPEED", GestureAction.SEEK),
        )
        assertEquals(
            GestureAction.VOLUME,
            GestureRemapStore.parseAction("UNKNOWN", GestureAction.VOLUME),
        )
    }

    @Test
    fun bluetoothDelayClampsToRange() {
        assertEquals(-500, BluetoothAudioDelayStore.clampDelayMs(-900))
        assertEquals(500, BluetoothAudioDelayStore.clampDelayMs(900))
        assertEquals(120, BluetoothAudioDelayStore.clampDelayMs(120))
    }
}

package dev.anilbeesetti.nextplayer.core.common

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * Stores per-Bluetooth-device audio delay compensation (-500ms..+500ms)
 * so lip-sync stays accurate on wireless earbuds and speakers.
 */
object BluetoothAudioDelayStore {
    private const val PREFS_NAME = "moshaghel_bt_audio_delay"
    const val DEFAULT_DEVICE_KEY = "default_bluetooth"
    const val MIN_DELAY_MS = -500
    const val MAX_DELAY_MS = 500

    fun clampDelayMs(value: Int): Int = value.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

    fun detectActiveBluetoothDeviceKey(context: Context): String? = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return@runCatching null
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bt = devices.firstOrNull { info ->
            when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                -> true

                else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                    )
            }
        } ?: return@runCatching null
        val name = bt.productName?.toString()?.trim().orEmpty()
        val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bt.address.trim()
        } else {
            ""
        }
        when {
            addr.isNotEmpty() && name.isNotEmpty() -> "$name ($addr)"
            name.isNotEmpty() -> name
            addr.isNotEmpty() -> addr
            else -> DEFAULT_DEVICE_KEY
        }
    }.getOrNull()

    fun loadDelayMs(
        context: Context,
        deviceKey: String = DEFAULT_DEVICE_KEY,
    ): Int {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(deviceKey, 0)
        return clampDelayMs(raw)
    }

    fun saveDelayMs(
        context: Context,
        deviceKey: String = DEFAULT_DEVICE_KEY,
        delayMs: Int,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(deviceKey, clampDelayMs(delayMs))
            .apply()
    }

    fun resetDelay(
        context: Context,
        deviceKey: String = DEFAULT_DEVICE_KEY,
    ) {
        saveDelayMs(context, deviceKey, 0)
    }
}

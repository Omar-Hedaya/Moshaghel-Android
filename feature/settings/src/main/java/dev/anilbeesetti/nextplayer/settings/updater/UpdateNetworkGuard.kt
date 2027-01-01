package dev.anilbeesetti.nextplayer.settings.updater

import android.content.Context
import android.net.ConnectivityManager

object UpdateNetworkGuard {
    private const val PREFS_NAME = "moshaghel_update_prefs"
    private const val KEY_WIFI_ONLY_AUTO = "wifi_only_auto_download"

    fun isWifiOnlyAutoDownloadEnabled(context: Context): Boolean = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getBoolean(
            KEY_WIFI_ONLY_AUTO,
            true,
        )

    fun setWifiOnlyAutoDownloadEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_WIFI_ONLY_AUTO,
                enabled,
            )
            .apply()
    }

    fun isMeteredConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
    }

    fun shouldAllowDownload(
        wifiOnlyEnabled: Boolean,
        isMetered: Boolean,
        isManualTrigger: Boolean,
    ): Boolean {
        if (isManualTrigger) return true
        return !(wifiOnlyEnabled && isMetered)
    }

    fun canAutoDownload(
        context: Context,
        isManualTrigger: Boolean,
    ): Boolean = shouldAllowDownload(
        wifiOnlyEnabled = isWifiOnlyAutoDownloadEnabled(context),
        isMetered = isMeteredConnection(context),
        isManualTrigger = isManualTrigger,
    )
}

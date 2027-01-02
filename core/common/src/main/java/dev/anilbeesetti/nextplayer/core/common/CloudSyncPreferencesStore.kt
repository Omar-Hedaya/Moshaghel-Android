package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

/**
 * Optional SAF / Google Drive folder configuration for private cloud sync
 * of settings, playlists, and resume timestamps via the existing JSON backup format.
 */
object CloudSyncPreferencesStore {
    private const val PREFS_NAME = "moshaghel_cloud_sync"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_FOLDER_URI = "folder_uri"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

    fun isEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, false)

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun getFolderUri(context: Context): String? = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_FOLDER_URI, null)

    fun setFolderUri(
        context: Context,
        uriString: String?,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FOLDER_URI, uriString)
            .putBoolean(KEY_ENABLED, !uriString.isNullOrBlank())
            .apply()
    }

    fun getLastSyncMs(context: Context): Long = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getLong(KEY_LAST_SYNC_MS, 0L)

    fun setLastSyncMs(
        context: Context,
        timestampMs: Long,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SYNC_MS, timestampMs)
            .apply()
    }
}

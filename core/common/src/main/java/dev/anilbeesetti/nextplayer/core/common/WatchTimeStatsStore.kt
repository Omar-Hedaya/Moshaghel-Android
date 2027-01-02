package dev.anilbeesetti.nextplayer.core.common

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/**
 * Strictly offline watch time statistics store tracking daily duration,
 * per-folder totals, and most-used playback speed.
 */
object WatchTimeStatsStore {
    private const val PREFS_NAME = "moshaghel_watch_stats"
    private const val KEY_DAILY = "daily_seconds_json"
    private const val KEY_FOLDERS = "folder_seconds_json"
    private const val KEY_SPEEDS = "speed_counts_json"

    fun todayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(nowMs))

    fun recordSession(
        context: Context,
        secondsWatched: Long,
        folderName: String?,
        speed: Float = 1.0f,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (secondsWatched <= 0L) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val daily = parseLongMap(prefs.getString(KEY_DAILY, null)).toMutableMap()
        val day = todayKey(nowMs)
        daily[day] = (daily[day] ?: 0L) + secondsWatched

        val folders = parseLongMap(prefs.getString(KEY_FOLDERS, null)).toMutableMap()
        val cleanFolder = folderName?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanFolder != null) {
            folders[cleanFolder] = (folders[cleanFolder] ?: 0L) + secondsWatched
        }

        val speeds = parseLongMap(prefs.getString(KEY_SPEEDS, null)).toMutableMap()
        val speedKey = "%.2fx".format(Locale.ROOT, speed)
        speeds[speedKey] = (speeds[speedKey] ?: 0L) + 1L

        prefs.edit()
            .putString(KEY_DAILY, toJsonString(daily))
            .putString(KEY_FOLDERS, toJsonString(folders))
            .putString(KEY_SPEEDS, toJsonString(speeds))
            .apply()
    }

    fun totalRecentSeconds(
        dailyMap: Map<String, Long>,
        days: Int,
    ): Long = dailyMap.entries
        .sortedByDescending { it.key }
        .take(days.coerceAtLeast(1))
        .sumOf { it.value.coerceAtLeast(0L) }

    fun topFolders(
        folderMap: Map<String, Long>,
        limit: Int = 5,
    ): List<Pair<String, Long>> = folderMap.entries
        .sortedByDescending { it.value }
        .take(limit.coerceAtLeast(1))
        .map { it.key to it.value }

    fun mostUsedSpeed(speedMap: Map<String, Long>): String =
        speedMap.maxByOrNull { it.value }?.key ?: "1.00x"

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    fun loadSummary(context: Context): WatchStatsSummary {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val daily = parseLongMap(prefs.getString(KEY_DAILY, null))
        val folders = parseLongMap(prefs.getString(KEY_FOLDERS, null))
        val speeds = parseLongMap(prefs.getString(KEY_SPEEDS, null))
        return WatchStatsSummary(
            weeklySeconds = totalRecentSeconds(daily, 7),
            monthlySeconds = totalRecentSeconds(daily, 30),
            topFolders = topFolders(folders, 5),
            mostUsedSpeed = mostUsedSpeed(speeds),
        )
    }

    private fun parseLongMap(raw: String?): Map<String, Long> = runCatching {
        if (raw.isNullOrBlank()) return emptyMap()
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, Long>()
        for (k in obj.keys()) {
            out[k] = obj.optLong(k, 0L)
        }
        out
    }.getOrDefault(emptyMap())

    private fun toJsonString(map: Map<String, Long>): String = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }.toString()
}

data class WatchStatsSummary(
    val weeklySeconds: Long,
    val monthlySeconds: Long,
    val topFolders: List<Pair<String, Long>>,
    val mostUsedSpeed: String,
)

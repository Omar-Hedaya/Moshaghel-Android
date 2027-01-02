package dev.anilbeesetti.nextplayer.core.common

import android.content.Context

/**
 * Lightweight bucketed local replay heatmap store per video URI.
 */
object ReplayHeatmapStore {
    private const val PREFS_NAME = "moshaghel_replay_heatmap"
    private const val KEY_ENABLED = "heatmap_enabled"
    const val DEFAULT_BUCKETS = 32

    fun bucketIndex(
        positionMs: Long,
        durationMs: Long,
        bucketCount: Int = DEFAULT_BUCKETS,
    ): Int {
        if (durationMs <= 0L || bucketCount <= 0) return 0
        val ratio = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 0.9999f)
        return (ratio * bucketCount).toInt().coerceIn(0, bucketCount - 1)
    }

    fun normalizeBuckets(counts: List<Int>): List<Float> {
        val maxVal = counts.maxOrNull() ?: 0
        if (maxVal <= 0) return List(counts.size) { 0f }
        return counts.map { (it.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) }
    }

    fun isEnabled(context: Context): Boolean = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY_ENABLED, true)

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun recordReplay(
        context: Context,
        mediaUri: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        val key = mediaUri?.takeIf { it.isNotBlank() } ?: return
        val counts = loadCounts(context, key).toMutableList()
        val idx = bucketIndex(positionMs, durationMs, counts.size)
        counts[idx] = counts[idx] + 1
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("h:$key", counts.joinToString(","))
            .apply()
    }

    fun loadCounts(
        context: Context,
        mediaUri: String?,
    ): List<Int> {
        val key = mediaUri?.takeIf { it.isNotBlank() } ?: return List(DEFAULT_BUCKETS) { 0 }
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("h:$key", null) ?: return List(DEFAULT_BUCKETS) { 0 }
        val parsed = raw.split(',').mapNotNull { it.toIntOrNull() }
        return if (parsed.size == DEFAULT_BUCKETS) parsed else List(DEFAULT_BUCKETS) { 0 }
    }
}

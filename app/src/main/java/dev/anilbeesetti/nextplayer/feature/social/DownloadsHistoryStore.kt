package dev.anilbeesetti.nextplayer.feature.social

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class DownloadEntryStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class DownloadHistoryEntry(
    val id: String,
    val title: String,
    val url: String,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val status: DownloadEntryStatus = DownloadEntryStatus.COMPLETED,
    val errorMessage: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Lightweight SharedPreferences-backed download history for SocialLinkActivity.
 */
object DownloadsHistoryStore {
    private const val PREFS_NAME = "moshaghel_downloads_history"
    private const val KEY_ITEMS = "items_json"
    private const val MAX_ITEMS = 30

    fun load(context: Context): List<DownloadHistoryEntry> = runCatching {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]")
            .orEmpty()
        val arr = JSONArray(raw)
        val out = ArrayList<DownloadHistoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val statusRaw = o.optString("status", DownloadEntryStatus.COMPLETED.name)
            val status = DownloadEntryStatus.entries.firstOrNull { it.name == statusRaw }
                ?: DownloadEntryStatus.COMPLETED
            out.add(
                DownloadHistoryEntry(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    url = o.optString("url"),
                    filePath = o.optString("filePath").takeIf { it.isNotBlank() },
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    status = status,
                    errorMessage = o.optString("errorMessage").takeIf { it.isNotBlank() },
                    timestampMs = o.optLong("timestampMs", 0L),
                ),
            )
        }
        out.sortedByDescending { it.timestampMs }
    }.getOrDefault(emptyList())

    fun upsert(
        context: Context,
        entry: DownloadHistoryEntry,
    ): List<DownloadHistoryEntry> {
        val updated = (listOf(entry) + load(context).filterNot { it.id == entry.id })
            .take(MAX_ITEMS)
        save(context, updated)
        return updated
    }

    fun remove(
        context: Context,
        id: String,
    ): List<DownloadHistoryEntry> {
        val updated = load(context).filterNot { it.id == id }
        save(context, updated)
        return updated
    }

    private fun save(
        context: Context,
        items: List<DownloadHistoryEntry>,
    ) {
        runCatching {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("url", item.url)
                        .put("filePath", item.filePath.orEmpty())
                        .put("sizeBytes", item.sizeBytes)
                        .put("status", item.status.name)
                        .put("errorMessage", item.errorMessage.orEmpty())
                        .put("timestampMs", item.timestampMs),
                )
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ITEMS, arr.toString())
                .apply()
        }
    }
}

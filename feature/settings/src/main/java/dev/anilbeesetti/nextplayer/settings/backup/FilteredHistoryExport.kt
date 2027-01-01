package dev.anilbeesetti.nextplayer.settings.backup

import android.content.Context
import android.content.Intent
import dev.anilbeesetti.nextplayer.core.model.Video
import org.json.JSONArray
import org.json.JSONObject

object FilteredHistoryExport {
    fun filterHistory(
        history: List<Video>,
        folderSubstring: String? = null,
        minPlayedAtMs: Long? = null,
    ): List<Video> {
        val folder = folderSubstring?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()
        return history.filter { video ->
            val folderMatch = folder == null || video.path.lowercase().contains(folder)
            val dateMatch = minPlayedAtMs == null ||
                (video.lastPlayedAt?.time ?: 0L) >= minPlayedAtMs
            folderMatch && dateMatch
        }
    }

    fun formatAsJson(
        history: List<Video>,
        folderSubstring: String? = null,
        minPlayedAtMs: Long? = null,
    ): String {
        val filtered = filterHistory(
            history = history,
            folderSubstring = folderSubstring,
            minPlayedAtMs = minPlayedAtMs,
        )
        val array = JSONArray()
        filtered.forEach { video ->
            array.put(
                JSONObject().apply {
                    put(
                        "title",
                        video.displayName,
                    )
                    put(
                        "uri",
                        video.uriString,
                    )
                    put(
                        "path",
                        video.path,
                    )
                    put(
                        "positionMs",
                        video.playbackPosition ?: 0L,
                    )
                    put(
                        "durationMs",
                        video.duration,
                    )
                    put(
                        "lastPlayedAt",
                        video.lastPlayedAt?.time ?: 0L,
                    )
                },
            )
        }
        return JSONObject().apply {
            put(
                "version",
                1,
            )
            put(
                "folderFilter",
                folderSubstring.orEmpty(),
            )
            put(
                "count",
                filtered.size,
            )
            put(
                "items",
                array,
            )
        }.toString(2)
    }

    fun shareExport(
        context: Context,
        jsonContent: String,
    ) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(
                Intent.EXTRA_TEXT,
                jsonContent,
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(
            intent,
            "Moshaghel History",
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}

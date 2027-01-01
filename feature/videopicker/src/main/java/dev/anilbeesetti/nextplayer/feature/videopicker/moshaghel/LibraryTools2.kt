package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import android.content.Context
import dev.anilbeesetti.nextplayer.core.model.Video
import org.json.JSONObject

// --- Feature 4: Per-Folder Rewatched List ---

object RewatchTrackerStore {
    private const val PREFS_NAME = "moshaghel_rewatch_counts"

    fun recordPlay(
        context: Context,
        videoUri: String,
    ) {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val count = prefs.getInt(
            videoUri,
            0,
        )
        prefs.edit()
            .putInt(
                videoUri,
                count + 1,
            )
            .apply()
    }

    fun getTopRewatchedInFolder(
        context: Context,
        folderVideos: List<Video>,
        limit: Int = 5,
    ): List<Pair<Video, Int>> {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        return folderVideos.mapNotNull { video ->
            val count = prefs.getInt(
                video.uriString,
                0,
            )
            if (count >= 2) video to count else null
        }
            .sortedByDescending { it.second }
            .take(limit)
    }
}

// --- Feature 5: Natural Numeric Sorting ---

private val NATURAL_TOKEN_REGEX = Regex("""(\d+|\D+)""")

internal fun naturalCompare(
    a: String,
    b: String,
): Int {
    val tokensA = NATURAL_TOKEN_REGEX.findAll(a.lowercase()).map { it.value }.toList()
    val tokensB = NATURAL_TOKEN_REGEX.findAll(b.lowercase()).map { it.value }.toList()
    val count = minOf(
        tokensA.size,
        tokensB.size,
    )
    for (i in 0 until count) {
        val ta = tokensA[i]
        val tb = tokensB[i]
        if (ta == tb) continue
        val numA = ta.toLongOrNull()
        val numB = tb.toLongOrNull()
        val cmp = if (numA != null && numB != null) {
            numA.compareTo(numB)
        } else {
            ta.compareTo(tb)
        }
        if (cmp != 0) return cmp
    }
    return tokensA.size.compareTo(tokensB.size)
}

object NaturalNumericComparator : Comparator<String> {
    override fun compare(
        a: String,
        b: String,
    ): Int = naturalCompare(
        a = a,
        b = b,
    )
}

// --- Feature 8: Compact vs. Detailed Folder Rows ---

enum class FolderRowDensity {
    COMPACT,
    DETAILED,
}

object FolderRowDensityStore {
    private const val PREFS_NAME = "moshaghel_prefs"
    private const val KEY_DENSITY = "folder_row_density"

    fun load(context: Context): FolderRowDensity {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            KEY_DENSITY,
            FolderRowDensity.DETAILED.name,
        )
        return FolderRowDensity.entries.firstOrNull { it.name == raw }
            ?: FolderRowDensity.DETAILED
    }

    fun save(
        context: Context,
        density: FolderRowDensity,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_DENSITY,
                density.name,
            )
            .apply()
    }
}

// Helper for exporting metadata safely
internal fun rewatchSnapshotJson(context: Context): JSONObject {
    val prefs = context.getSharedPreferences(
        "moshaghel_rewatch_counts",
        Context.MODE_PRIVATE,
    )
    return JSONObject().apply {
        prefs.all.forEach { (k, v) ->
            if (v is Int) {
                put(
                    k,
                    v,
                )
            }
        }
    }
}

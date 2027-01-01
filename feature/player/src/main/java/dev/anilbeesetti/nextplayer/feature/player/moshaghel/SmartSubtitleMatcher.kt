package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

data class MatchedSubtitle(
    val fileName: String,
    val uri: Uri,
    val score: Int,
)

object SmartSubtitleMatcher {
    private val SUBTITLE_EXTENSIONS = setOf(
        "srt",
        "ass",
        "ssa",
        "vtt",
        "sub",
    )
    private val EPISODE_PATTERNS = listOf(
        Regex("""(?i)[sS]\d{1,2}[eE](\d{1,3})"""),
        Regex("""(?i)(?:ep|episode|lec|lecture|محاضرة|درس|حلقة)[\s._-]*(\d{1,3})"""),
        Regex("""(?<!\d)(\d{1,3})(?!\d)"""),
    )

    fun findMatches(
        context: Context,
        videoUri: Uri?,
    ): List<MatchedSubtitle> {
        videoUri ?: return emptyList()
        val videoPath = resolveLocalPath(
            context = context,
            uri = videoUri,
        ) ?: return emptyList()
        val videoFile = File(videoPath)
        val parentDir = videoFile.parentFile ?: return emptyList()
        val siblings = parentDir.listFiles() ?: return emptyList()
        val candidateNames = siblings
            .filter {
                it.isFile && it.extension.lowercase() in SUBTITLE_EXTENSIONS
            }
        if (candidateNames.isEmpty()) return emptyList()

        val matches = scoreCandidates(
            videoBaseName = videoFile.nameWithoutExtension,
            candidateNames = candidateNames.map { it.name },
        )
        return matches.mapNotNull { (name, score) ->
            val file = File(
                parentDir,
                name,
            )
            if (file.exists()) {
                MatchedSubtitle(
                    fileName = name,
                    uri = Uri.fromFile(file),
                    score = score,
                )
            } else {
                null
            }
        }
    }

    internal fun scoreCandidates(
        videoBaseName: String,
        candidateNames: List<String>,
    ): List<Pair<String, Int>> {
        val normVideo = normalizeName(videoBaseName)
        val videoNumber = extractEpisodeNumber(videoBaseName)
        val videoTokens = normVideo.split(" ").filter { it.length >= 2 }.toSet()

        return candidateNames.mapNotNull { fileName ->
            val subBase = fileName.substringBeforeLast('.')
            val normSub = normalizeName(subBase)
            var score = 0

            if (normSub == normVideo) {
                score += 100
            } else if (normSub.startsWith(normVideo) || normVideo.startsWith(normSub)) {
                score += 70
            }

            val subNumber = extractEpisodeNumber(subBase)
            if (videoNumber != null && subNumber != null && videoNumber == subNumber) {
                score += 50
            }

            val subTokens = normSub.split(" ").filter { it.length >= 2 }.toSet()
            val overlap = videoTokens.intersect(subTokens).size
            score += overlap * 10

            if (score > 0) {
                fileName to score
            } else {
                null
            }
        }.sortedByDescending { it.second }
    }

    private fun normalizeName(raw: String): String = raw
        .lowercase()
        .replace(
            Regex("""[._\-\[\]()]+"""),
            " ",
        )
        .replace(
            Regex("""\s+"""),
            " ",
        )
        .trim()

    internal fun extractEpisodeNumber(raw: String): Int? {
        for (pattern in EPISODE_PATTERNS) {
            val match = pattern.find(raw)
            val number = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (number != null) return number
        }
        return null
    }

    private fun resolveLocalPath(
        context: Context,
        uri: Uri,
    ): String? {
        if (uri.scheme == "file") return uri.path
        if (uri.scheme != "content") return null
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}

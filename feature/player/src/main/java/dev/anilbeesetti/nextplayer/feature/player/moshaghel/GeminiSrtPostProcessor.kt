package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class GeminiSrtTask {
    POLISH_ARABIC,
    TRANSLATE_TO_ARABIC,
}

/**
 * Lightweight text-only Gemini API (BYOK) post-processor for `.srt` subtitles.
 * Never uploads video or audio — sends only cue text in small chunks while strictly
 * preserving every SRT cue index and timestamp locally.
 */
object GeminiSrtPostProcessor {
    private const val MODEL_ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent"
    private const val DEFAULT_CHUNK_SIZE = 25

    fun cachedAiFileName(videoBaseName: String): String {
        val safeBase = videoBaseName
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .trim()
            .ifEmpty { "subtitle" }
            .take(80)
        return "$safeBase.ai.ar.srt"
    }

    fun findCachedAiSubtitle(
        context: Context,
        videoBaseName: String,
    ): File? = runCatching {
        val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
        val file = File(subsDir, cachedAiFileName(videoBaseName))
        if (file.exists() && file.length() > 0L) file else null
    }.getOrNull()

    fun chunkCuesForAi(
        cues: List<SrtCueBlock>,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): List<List<SrtCueBlock>> {
        if (cues.isEmpty()) return emptyList()
        return cues.chunked(chunkSize.coerceAtLeast(1))
    }

    fun buildPrompt(
        cues: List<SrtCueBlock>,
        task: GeminiSrtTask,
    ): String {
        val instruction = when (task) {
            GeminiSrtTask.POLISH_ARABIC ->
                "Clean up and polish these Arabic subtitle lines: fix spelling, punctuation, " +
                    "Egyptian/natural Arabic phrasing, and keep English technical terms accurate " +
                    "inside Arabic sentences."

            GeminiSrtTask.TRANSLATE_TO_ARABIC ->
                "Translate these subtitle lines into clear, natural Arabic while keeping " +
                    "technical terms accurate."
        }
        val lines = cues.mapIndexed { idx, cue ->
            "[${idx + 1}] ${cue.text.replace('\n', ' ').trim()}"
        }.joinToString("\n")
        return "$instruction\nReturn ONLY the numbered lines in the exact format [N] text, " +
            "with no extra commentary and the same count (${cues.size}):\n$lines"
    }

    /**
     * Parses Gemini's `[N] text` response and merges back onto the original cues so
     * SRT indices and timestamps can never be corrupted.
     */
    fun mergeAiResponse(
        originalCues: List<SrtCueBlock>,
        responseText: String,
    ): List<SrtCueBlock> {
        val lineMap = mutableMapOf<Int, String>()
        val lineRegex = Regex("""^\[(\d+)]\s*(.+)$""")
        for (rawLine in responseText.lines()) {
            val match = lineRegex.matchEntire(rawLine.trim()) ?: continue
            val num = match.groupValues[1].toIntOrNull() ?: continue
            val text = match.groupValues[2].trim()
            if (text.isNotEmpty()) {
                lineMap[num] = text
            }
        }
        return originalCues.mapIndexed { idx, cue ->
            val updated = lineMap[idx + 1]
            if (updated.isNullOrBlank()) cue else cue.copy(text = updated)
        }
    }

    suspend fun processSrtFile(
        context: Context,
        sourceSrtFile: File,
        videoBaseName: String,
        task: GeminiSrtTask,
        normalizeRtl: Boolean = true,
        onProgress: (Float) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = PlaybackAdvancedSettingsStore.getGeminiApiKey(context)
            if (apiKey.isBlank()) {
                error("يرجى إضافة مفتاح Gemini API من إعدادات الترجمة أولاً")
            }

            val raw = sourceSrtFile.readText(Charsets.UTF_8)
            val cues = ArabicSubtitleFallback.parseSrtBlocks(raw)
            if (cues.isEmpty()) {
                error("ملف الترجمة فارغ أو غير صالح")
            }

            val chunks = chunkCuesForAi(cues)
            val mergedAll = mutableListOf<SrtCueBlock>()

            chunks.forEachIndexed { idx, chunk ->
                coroutineContext.ensureActive()
                val prompt = buildPrompt(chunk, task)
                val aiText = callGeminiTextOnly(apiKey, prompt)
                mergedAll.addAll(mergeAiResponse(chunk, aiText))
                onProgress(((idx + 1).toFloat() / chunks.size.toFloat()).coerceIn(0f, 0.99f))
            }

            val outputSrt = ArabicSubtitleFallback.formatSrtBlocks(
                blocks = mergedAll,
                normalizeArabic = normalizeRtl,
            )
            val fileName = cachedAiFileName(videoBaseName)
            val saved = MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.SUBTITLES,
                desiredName = fileName,
                mimeType = "application/x-subrip",
            ) { out ->
                out.write(outputSrt.toByteArray(Charsets.UTF_8))
            }.getOrThrow()

            val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
            onProgress(1f)
            File(subsDir, saved.fileName)
        }
    }

    private fun callGeminiTextOnly(
        apiKey: String,
        prompt: String,
    ): String {
        val url = URL("$MODEL_ENDPOINT?key=$apiKey")
        val bodyJson = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", prompt)),
                ),
            ),
        ).toString()

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respStr = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                error("Gemini API HTTP $code")
            }
            val root = JSONObject(respStr)
            return root
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text", "")
                .orEmpty()
        } finally {
            runCatching { conn.disconnect() }
        }
    }
}

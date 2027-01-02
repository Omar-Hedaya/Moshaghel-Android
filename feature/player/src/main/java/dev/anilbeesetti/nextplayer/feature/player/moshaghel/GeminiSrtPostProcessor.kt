package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient
import dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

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
            val modelId = PlaybackAdvancedSettingsStore.getGeminiModel(context)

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
                val aiText = GeminiModelsClient.generateTextSync(
                    apiKey = apiKey,
                    modelId = modelId,
                    prompt = prompt,
                )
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

    suspend fun translateSrtToLanguage(
        context: Context,
        sourceSrtFile: File,
        videoBaseName: String,
        targetLangCode: String,
        targetLangName: String,
        normalizeRtl: Boolean = (targetLangCode == "ar"),
        onProgress: (Float) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = PlaybackAdvancedSettingsStore.getGeminiApiKey(context)
            if (apiKey.isBlank()) {
                error("يرجى إضافة مفتاح Gemini API من إعدادات الترجمة أولاً")
            }
            val modelId = PlaybackAdvancedSettingsStore.getGeminiModel(context)
            val raw = sourceSrtFile.readText(Charsets.UTF_8)
            val cues = ArabicSubtitleFallback.parseSrtBlocks(raw)
            if (cues.isEmpty()) {
                error("ملف الترجمة فارغ أو غير صالح")
            }

            val chunks = chunkCuesForAi(cues)
            val mergedAll = mutableListOf<SrtCueBlock>()
            chunks.forEachIndexed { idx, chunk ->
                coroutineContext.ensureActive()
                val lines = chunk.mapIndexed { lineIdx, cue ->
                    "[${lineIdx + 1}] ${cue.text.replace('\n', ' ').trim()}"
                }.joinToString("\n")
                val prompt = "Translate these subtitle lines into clear, natural $targetLangName " +
                    "while keeping technical terms accurate.\n" +
                    "Return ONLY the numbered lines in the exact format [N] text, " +
                    "with no extra commentary and the same count (${chunk.size}):\n$lines"
                val aiText = GeminiModelsClient.generateTextSync(
                    apiKey = apiKey,
                    modelId = modelId,
                    prompt = prompt,
                )
                mergedAll.addAll(mergeAiResponse(chunk, aiText))
                onProgress(((idx + 1).toFloat() / chunks.size.toFloat()).coerceIn(0f, 0.99f))
            }

            val outputSrt = ArabicSubtitleFallback.formatSrtBlocks(
                blocks = mergedAll,
                normalizeArabic = normalizeRtl,
            )
            val safeBase = videoBaseName
                .replace(Regex("""[\\/:*?"<>|]+"""), "_")
                .trim()
                .ifEmpty { "subtitle" }
                .take(80)
            val fileName = "$safeBase.ai.$targetLangCode.srt"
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

    suspend fun summarizeSrtFile(
        context: Context,
        sourceSrtFile: File,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = PlaybackAdvancedSettingsStore.getGeminiApiKey(context)
            if (apiKey.isBlank()) {
                error("يرجى إضافة مفتاح Gemini API من إعدادات الترجمة أولاً")
            }
            val modelId = PlaybackAdvancedSettingsStore.getGeminiModel(context)
            val raw = sourceSrtFile.readText(Charsets.UTF_8)
            val cues = ArabicSubtitleFallback.parseSrtBlocks(raw)
            val cleanTranscript = cues.joinToString(" ") {
                it.text.replace('\n', ' ').trim()
            }.trim()
            if (cleanTranscript.isEmpty()) {
                error("ملف الترجمة فارغ أو غير صالح للتلخيص")
            }
            val prompt = buildString {
                appendLine("لخّص النص التالي من محاضرة أو فيديو في نقاط عربية واضحة ومختصرة (5 إلى 8 نقاط رئيسية).")
                appendLine("اكتب نصاً عربياً عادياً بدون أي رموز Markdown مثل * أو ** أو # (استخدم شرطة بسيطة - لبداية كل نقطة).")
                appendLine()
                appendLine(cleanTranscript.take(18_000))
            }
            val response = GeminiModelsClient.generateTextSync(
                apiKey = apiKey,
                modelId = modelId,
                prompt = prompt,
            )
            val cleaned = response
                .replace("**", "")
                .replace("__", "")
                .replace("*", "")
                .replace("`", "")
                .replace(Regex("(?m)^#{1,6}\\s+"), "")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
            if (cleaned.isBlank()) {
                error("لم يُرجع النموذج ملخصاً، حاول مرة أخرى")
            }
            cleaned
        }
    }
}

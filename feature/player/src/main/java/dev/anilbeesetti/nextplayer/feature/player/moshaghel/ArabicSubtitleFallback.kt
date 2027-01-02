package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

enum class SubtitleFallbackSource {
    LOCAL_ARABIC,
    EMBEDDED_ARABIC,
    ENGLISH_FOR_TRANSLATION,
    NONE,
}

data class SubtitleFallbackResolution(
    val source: SubtitleFallbackSource,
    val localFileName: String? = null,
    val embeddedLanguage: String? = null,
)

data class SrtCueBlock(
    val index: Int,
    val timingLine: String,
    val text: String,
)

/**
 * Automatic Arabic Subtitle Fallback & On-Device Translation pipeline.
 *
 * Priority order:
 * 1. Local matching Arabic file (.srt/.vtt/.ass) next to video or in Download/Moshaghel/Subtitles/
 * 2. Embedded Arabic subtitle track in the media container
 * 3. Local or embedded English subtitle track (cached translation to .ar.srt via ML Kit)
 * 4. NONE -> UI can show a subtle non-intrusive "توليد ترجمة عربي" pill for offline STT
 */
object ArabicSubtitleFallback {
    private val ARABIC_CHAR_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]")
    private val ARABIC_FILE_TAG_REGEX = Regex("""(?i)(?:^|[._\-\s\[(])(?:ar|ara|arabic|عربي|عربى)(?:[._\-\s\])]|$)""")
    private val ENGLISH_FILE_TAG_REGEX = Regex("""(?i)(?:^|[._\-\s\[(])(?:en|eng|english)(?:[._\-\s\])]|$)""")
    private val SUBTITLE_EXTS = setOf("srt", "vtt", "ass", "ssa")

    fun isArabicFileName(fileName: String): Boolean {
        val base = fileName.substringBeforeLast('.')
        return ARABIC_CHAR_REGEX.containsMatchIn(base) ||
            ARABIC_FILE_TAG_REGEX.containsMatchIn(base)
    }

    fun isEnglishFileName(fileName: String): Boolean {
        val base = fileName.substringBeforeLast('.')
        return ENGLISH_FILE_TAG_REGEX.containsMatchIn(base)
    }

    fun isArabicLanguageTag(lang: String?): Boolean {
        val norm = lang?.trim()?.lowercase().orEmpty()
        return norm == "ar" ||
            norm == "ara" ||
            norm.startsWith("ar-") ||
            norm.startsWith("ar_") ||
            norm.contains("arabic")
    }

    fun isEnglishLanguageTag(lang: String?): Boolean {
        val norm = lang?.trim()?.lowercase().orEmpty()
        return norm == "en" ||
            norm == "eng" ||
            norm.startsWith("en-") ||
            norm.startsWith("en_") ||
            norm.contains("english")
    }

    fun resolvePriorityOrder(
        localFileNames: List<String>,
        embeddedLanguages: List<String>,
    ): SubtitleFallbackResolution {
        // 1. Local Arabic subtitle file
        localFileNames.firstOrNull { isArabicFileName(it) }?.let { arFile ->
            return SubtitleFallbackResolution(
                source = SubtitleFallbackSource.LOCAL_ARABIC,
                localFileName = arFile,
            )
        }

        // 2. Embedded Arabic subtitle track
        embeddedLanguages.firstOrNull { isArabicLanguageTag(it) }?.let { arLang ->
            return SubtitleFallbackResolution(
                source = SubtitleFallbackSource.EMBEDDED_ARABIC,
                embeddedLanguage = arLang,
            )
        }

        // 3. Local or embedded English subtitle track (eligible for on-device translation)
        localFileNames.firstOrNull { isEnglishFileName(it) }?.let { enFile ->
            return SubtitleFallbackResolution(
                source = SubtitleFallbackSource.ENGLISH_FOR_TRANSLATION,
                localFileName = enFile,
            )
        }
        embeddedLanguages.firstOrNull { isEnglishLanguageTag(it) }?.let { enLang ->
            return SubtitleFallbackResolution(
                source = SubtitleFallbackSource.ENGLISH_FOR_TRANSLATION,
                embeddedLanguage = enLang,
            )
        }

        // 4. No subtitle track available
        return SubtitleFallbackResolution(source = SubtitleFallbackSource.NONE)
    }

    fun cachedArabicFileName(videoBaseName: String): String {
        val safeBase = videoBaseName
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .trim()
            .ifEmpty { "subtitle" }
            .take(80)
        return "$safeBase.ar.srt"
    }

    fun findCachedArabicTranslation(
        context: Context,
        videoBaseName: String,
    ): File? = runCatching {
        val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
        val candidate = File(subsDir, cachedArabicFileName(videoBaseName))
        if (candidate.exists() && candidate.length() > 0L) candidate else null
    }.getOrNull()

    fun findMoshaghelSubtitleMatches(
        context: Context,
        videoBaseName: String,
    ): List<MatchedSubtitle> = runCatching {
        val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
        val candidates = subsDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in SUBTITLE_EXTS }
            ?: return@runCatching emptyList()
        val scored = SmartSubtitleMatcher.scoreCandidates(
            videoBaseName = videoBaseName,
            candidateNames = candidates.map { it.name },
        )
        scored.mapNotNull { (name, score) ->
            val file = File(subsDir, name)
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
    }.getOrDefault(emptyList())

    fun parseSrtBlocks(rawSrt: String): List<SrtCueBlock> {
        val normalized = rawSrt
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()
        if (normalized.isEmpty()) return emptyList()

        val blocks = mutableListOf<SrtCueBlock>()
        val rawChunks = normalized.split(Regex("""\n{2,}"""))
        var nextIndex = 1
        for (chunk in rawChunks) {
            val lines = chunk.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timingIdx = lines.indexOfFirst { it.contains("-->") }
            if (timingIdx < 0) continue
            val idx = if (timingIdx > 0) lines[0].trim().toIntOrNull() ?: nextIndex else nextIndex
            val timing = lines[timingIdx].trim()
            val body = lines.drop(timingIdx + 1).joinToString("\n").trim()
            if (body.isNotEmpty()) {
                blocks.add(
                    SrtCueBlock(
                        index = idx,
                        timingLine = timing,
                        text = body,
                    ),
                )
                nextIndex = idx + 1
            }
        }
        return blocks
    }

    fun formatSrtBlocks(
        blocks: List<SrtCueBlock>,
        normalizeArabic: Boolean = true,
    ): String = buildString {
        blocks.forEachIndexed { idx, cue ->
            if (idx > 0) append("\n\n")
            append(cue.index)
            append('\n')
            append(cue.timingLine)
            append('\n')
            val outText = if (normalizeArabic) {
                SubtitleArabicNormalizer.normalizeArabicCueText(cue.text)
            } else {
                cue.text
            }
            append(outText)
        }
        if (blocks.isNotEmpty()) append('\n')
    }

    /**
     * Translates an English SRT string to Arabic on-device using ML Kit Translation.
     * The ~30 MB model is only downloaded when the user explicitly opts in or triggers translation.
     * Output is cached under Download/Moshaghel/Subtitles/<baseName>.ar.srt.
     */
    suspend fun translateSrtEnToAr(
        context: Context,
        sourceSrtText: String,
        videoBaseName: String,
        wifiOnly: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<MoshaghelSaveResult> = withContext(Dispatchers.IO) {
        val cues = parseSrtBlocks(sourceSrtText)
        if (cues.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No valid SRT cues found"))
        }

        var translator: com.google.mlkit.nl.translate.Translator? = null
        try {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.ARABIC)
                .build()
            val client = Translation.getClient(options)
            translator = client
            val conditionsBuilder = DownloadConditions.Builder()
            if (wifiOnly) conditionsBuilder.requireWifi()
            client.downloadModelIfNeeded(conditionsBuilder.build()).awaitTask()

            val translated = mutableListOf<SrtCueBlock>()
            cues.forEachIndexed { index, cue ->
                val arText = runCatching {
                    client.translate(cue.text).awaitTask()
                }.getOrDefault(cue.text)
                translated.add(cue.copy(text = arText))
                onProgress(index + 1, cues.size)
            }

            val outputSrt = formatSrtBlocks(translated, normalizeArabic = true)
            val fileName = cachedArabicFileName(videoBaseName)
            MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.SUBTITLES,
                desiredName = fileName,
                mimeType = "application/x-subrip",
            ) { out ->
                out.write(outputSrt.toByteArray(Charsets.UTF_8))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { translator?.close() }
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}

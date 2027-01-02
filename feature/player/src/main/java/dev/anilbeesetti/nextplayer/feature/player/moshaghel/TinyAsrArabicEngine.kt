package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray

enum class TinyAsrLanguagePack(
    val id: String,
    val langCode: String,
    val fileName: String,
    val approxSizeMb: Int,
    val downloadUrls: List<String>,
) {
    ARABIC(
        id = "ar",
        langCode = "ar",
        fileName = "ar.tzf",
        approxSizeMb = 32,
        downloadUrls = listOf(
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz",
            "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/ar.tzf.gz",
        ),
    ),
    ENGLISH(
        id = "en",
        langCode = "en",
        fileName = "en-es-it-pt.tzf",
        approxSizeMb = 33,
        downloadUrls = listOf(
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-es-it-pt.tzf.gz",
            "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/en-es-it-pt.tzf.gz",
        ),
    ),
    OTHER_FR_DE(
        id = "fr",
        langCode = "fr",
        fileName = "fr-de.tzf",
        approxSizeMb = 33,
        downloadUrls = listOf(
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/fr-de.tzf.gz",
            "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/fr-de.tzf.gz",
        ),
    ),
}

data class TinyAsrWord(
    val text: String,
    val startSec: Double,
    val endSec: Double,
)

/**
 * Pure-JVM text cleanup, word-grouping, and SRT formatting helpers for tinyasr output.
 */
object TinyAsrTranscriptProcessor {
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("""\s+([،؛؟.,!?])""")

    fun cleanTranscriptText(raw: String): String {
        val collapsed = raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        if (collapsed.isEmpty()) return ""

        // Remove obvious consecutive duplicate words (e.g., "في في في" -> "في")
        val tokens = collapsed.split(" ")
        val deduped = ArrayList<String>(tokens.size)
        for (token in tokens) {
            val prev = deduped.lastOrNull()
            if (prev != null && prev.equals(token, ignoreCase = true) && token.length <= 16) {
                continue
            }
            deduped.add(token)
        }
        return deduped.joinToString(" ")
            .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
            .trim()
    }

    fun groupWordsIntoCues(
        words: List<TinyAsrWord>,
        maxChars: Int = 68,
        maxDurationSec: Double = 4.5,
        maxGapSec: Double = 0.85,
    ): List<SrtCueBlock> {
        val valid = words.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) return emptyList()

        val cues = mutableListOf<SrtCueBlock>()
        val bucket = mutableListOf<TinyAsrWord>()
        var currentLen = 0

        fun flush() {
            if (bucket.isEmpty()) return
            val cleaned = cleanTranscriptText(bucket.joinToString(" ") { it.text.trim() })
            if (cleaned.isNotEmpty()) {
                val startMs = (bucket.first().startSec.coerceAtLeast(0.0) * 1000.0).toLong()
                val rawEndMs = (bucket.last().endSec.coerceAtLeast(bucket.first().startSec) * 1000.0).toLong()
                val endMs = rawEndMs.coerceAtLeast(startMs + 400L)
                cues.add(
                    SrtCueBlock(
                        index = cues.size + 1,
                        timingLine = "${formatSrtTimestamp(startMs)} --> ${formatSrtTimestamp(endMs)}",
                        text = cleaned,
                    ),
                )
            }
            bucket.clear()
            currentLen = 0
        }

        for (w in valid) {
            val wordText = w.text.trim()
            if (bucket.isNotEmpty()) {
                val gap = w.startSec - bucket.last().endSec
                val dur = w.endSec - bucket.first().startSec
                val projected = currentLen + 1 + wordText.length
                val endsSentence = bucket.last().text.trimEnd().let {
                    it.endsWith('.') || it.endsWith('؟') || it.endsWith('!') || it.endsWith('?')
                }
                if (gap > maxGapSec || dur > maxDurationSec || projected > maxChars || endsSentence) {
                    flush()
                }
            }
            bucket.add(w)
            currentLen += if (currentLen == 0) wordText.length else wordText.length + 1
        }
        flush()
        return cues
    }

    fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun subtitleFileNameFor(
        videoBaseName: String,
        pack: TinyAsrLanguagePack,
    ): String {
        val safeBase = videoBaseName
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .trim()
            .ifEmpty { "subtitle" }
            .take(80)
        return "$safeBase.${pack.langCode}.srt"
    }

    fun parseWordEventsJson(json: String): List<TinyAsrWord> = runCatching {
        val arr = JSONArray(json)
        val out = ArrayList<TinyAsrWord>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val text = obj.optString("text", "")
            val start = obj.optDouble("start", 0.0)
            val end = obj.optDouble("end", start)
            if (text.isNotBlank()) {
                out.add(TinyAsrWord(text = text, startSec = start, endSec = end))
            }
        }
        out
    }.getOrDefault(emptyList())
}

/**
 * On-demand manager for dkaraush/tinyasr quantized INT4 language packs + shared Silero VAD (~1.9 MiB).
 * Downloads are gzip-decompressed and validated against the TZF1..TZF7 magic header before being marked ready.
 */
object TinyAsrModelManager {
    private const val PREFS_NAME = "moshaghel_tinyasr"
    private const val KEY_NOTICE_SHOWN = "tinyasr_notice_shown"
    private const val DIR_NAME = "tinyasr_models"
    private const val VAD_FILE_NAME = "silero_vad.onnx"
    const val APPROX_DOWNLOAD_MB = 32

    private val VAD_URLS = listOf(
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz",
        "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/silero_vad.onnx.gz",
    )

    fun modelsDir(context: Context): File = File(context.filesDir, DIR_NAME).apply {
        runCatching { mkdirs() }
    }

    fun modelFile(
        context: Context,
        pack: TinyAsrLanguagePack,
    ): File = File(modelsDir(context), pack.fileName)

    fun arabicModelFile(context: Context): File = modelFile(context, TinyAsrLanguagePack.ARABIC)

    fun vadModelFile(context: Context): File = File(modelsDir(context), VAD_FILE_NAME)

    internal fun hasValidTzfHeader(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 1_000_000L) return@runCatching false
        val header = ByteArray(4)
        FileInputStream(file).use { input ->
            if (input.read(header) != 4) return@runCatching false
        }
        val magic = String(header, Charsets.US_ASCII)
        magic.startsWith("TZF") && magic[3] in '1'..'7'
    }.getOrDefault(false)

    private fun isGzipFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 2L) return@runCatching false
        val magic = ByteArray(2)
        FileInputStream(file).use { input ->
            if (input.read(magic) != 2) return@runCatching false
        }
        (magic[0].toInt() and 0xFF) == 0x1F && (magic[1].toInt() and 0xFF) == 0x8B
    }.getOrDefault(false)

    fun isReady(
        context: Context,
        pack: TinyAsrLanguagePack = TinyAsrLanguagePack.ARABIC,
    ): Boolean = runCatching {
        val mFile = modelFile(context, pack)
        val vFile = vadModelFile(context)
        if (!hasValidTzfHeader(mFile)) {
            if (mFile.exists()) runCatching { mFile.delete() }
            return@runCatching false
        }
        if (!vFile.exists() || vFile.length() < 100_000L || isGzipFile(vFile)) {
            return@runCatching false
        }
        true
    }.getOrDefault(false)

    fun cachedSizeBytes(context: Context): Long = runCatching {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) return@runCatching 0L
        dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }.getOrDefault(0L)

    fun clearPack(
        context: Context,
        pack: TinyAsrLanguagePack,
    ): Long = runCatching {
        val file = modelFile(context, pack)
        val size = if (file.exists()) file.length() else 0L
        if (file.exists()) file.delete()
        size
    }.getOrDefault(0L)

    fun clearModels(context: Context): Long = runCatching {
        val freed = cachedSizeBytes(context)
        val dir = File(context.filesDir, DIR_NAME)
        if (dir.exists()) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        freed
    }.getOrDefault(0L)

    fun hasShownNotice(context: Context): Boolean = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_NOTICE_SHOWN, false)
    }.getOrDefault(false)

    fun markNoticeShown(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTICE_SHOWN, true)
                .apply()
        }
    }

    suspend fun downloadPack(
        context: Context,
        pack: TinyAsrLanguagePack,
        onProgress: (Float) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // Remove any stale legacy .gz files from older app versions
            runCatching {
                File(modelsDir(context), "${pack.fileName}.gz").takeIf { it.exists() }?.delete()
                File(modelsDir(context), "$VAD_FILE_NAME.gz").takeIf { it.exists() }?.delete()
            }

            val dest = modelFile(context, pack)
            val vadDest = vadModelFile(context)
            if (!vadDest.exists() || vadDest.length() < 100_000L || isGzipFile(vadDest)) {
                downloadAndDecompress(
                    urls = VAD_URLS,
                    destination = vadDest,
                    validateTzf = false,
                ) { p ->
                    onProgress(p * 0.08f)
                }
            }
            if (!hasValidTzfHeader(dest)) {
                downloadAndDecompress(
                    urls = pack.downloadUrls,
                    destination = dest,
                    validateTzf = true,
                ) { p ->
                    onProgress(0.08f + p * 0.92f)
                }
            }
            onProgress(1f)
        }
    }

    suspend fun downloadArabicPack(
        context: Context,
        onProgress: (Float) -> Unit,
    ): Result<Unit> = downloadPack(context, TinyAsrLanguagePack.ARABIC, onProgress)

    private suspend fun downloadAndDecompress(
        urls: List<String>,
        destination: File,
        validateTzf: Boolean,
        onProgress: (Float) -> Unit,
    ) {
        var lastError: Throwable? = null
        for (urlStr in urls) {
            val rawTmp = File(destination.parentFile, "${destination.name}.dl.part")
            val outTmp = File(destination.parentFile, "${destination.name}.out.part")
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    error("HTTP $code downloading ${destination.name}")
                }
                val contentType = conn.contentType?.lowercase().orEmpty()
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
                    error("ملف غير صالح من الخادم ($contentType)")
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(rawTmp).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (total > 0L) {
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.95f))
                            }
                        }
                    }
                }

                // Decompress if gzip-compressed (ar.tzf.gz / silero_vad.onnx.gz -> raw TZF / ONNX)
                if (isGzipFile(rawTmp)) {
                    GZIPInputStream(FileInputStream(rawTmp)).use { gz ->
                        FileOutputStream(outTmp).use { out ->
                            gz.copyTo(out)
                        }
                    }
                    runCatching { rawTmp.delete() }
                } else {
                    if (outTmp.exists()) outTmp.delete()
                    if (!rawTmp.renameTo(outTmp)) {
                        rawTmp.copyTo(outTmp, overwrite = true)
                        rawTmp.delete()
                    }
                }

                if (validateTzf && !hasValidTzfHeader(outTmp)) {
                    runCatching { outTmp.delete() }
                    error("الملف المحمّل تالف أو ليس نموذج TinyASR صالحاً (TZF1–TZF7)")
                }
                if (!validateTzf && outTmp.length() < 100_000L) {
                    runCatching { outTmp.delete() }
                    error("ملف Silero VAD المحمّل غير مكتمل")
                }

                if (destination.exists()) destination.delete()
                if (!outTmp.renameTo(destination)) {
                    outTmp.copyTo(destination, overwrite = true)
                    outTmp.delete()
                }
                onProgress(1f)
                return
            } catch (t: CancellationException) {
                runCatching { rawTmp.delete() }
                runCatching { outTmp.delete() }
                throw t
            } catch (t: Throwable) {
                runCatching { rawTmp.delete() }
                runCatching { outTmp.delete() }
                runCatching { destination.delete() }
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("تعذّر تحميل نموذج ${destination.name}")
    }
}

/**
 * Runs dkaraush/tinyasr WASM inside a lightweight headless local WebView.
 * Feeds 16 kHz mono WAV audio in bounded chunks and emits SRT cues in the selected language.
 */
object TinyAsrWebViewRunner {
    private const val MODEL_B64_CHUNK_BYTES = 128 * 1024
    private const val PCM_CHUNK_SAMPLES = 80_000 // 5s @ 16 kHz
    private const val VIRTUAL_ORIGIN = "https://tinyasr.local/"

    suspend fun transcribeWavToArabicSrt(
        context: Context,
        wavFile: File,
        videoBaseName: String,
        normalizeRtl: Boolean = true,
        onProgress: (Float) -> Unit = {},
    ): Result<File> = transcribeWavToSrt(
        context = context,
        wavFile = wavFile,
        videoBaseName = videoBaseName,
        languagePack = TinyAsrLanguagePack.ARABIC,
        normalizeRtl = normalizeRtl,
        onProgress = onProgress,
    )

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun transcribeWavToSrt(
        context: Context,
        wavFile: File,
        videoBaseName: String,
        languagePack: TinyAsrLanguagePack = TinyAsrLanguagePack.ARABIC,
        normalizeRtl: Boolean = true,
        onProgress: (Float) -> Unit = {},
    ): Result<File> {
        val modelFile = TinyAsrModelManager.modelFile(context, languagePack)
        val vadFile = TinyAsrModelManager.vadModelFile(context)
        if (!TinyAsrModelManager.isReady(context, languagePack)) {
            return Result.failure(IllegalStateException("TinyASR model (${languagePack.langCode}) is not downloaded"))
        }

        val readySignal = CompletableDeferred<Unit>()
        val sessionSignal = CompletableDeferred<Unit>()
        val finishSignal = CompletableDeferred<Unit>()
        val collectedWords = mutableListOf<TinyAsrWord>()
        var webView: WebView? = null

        try {
            val wv = withContext(Dispatchers.Main) {
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() {
                                readySignal.complete(Unit)
                            }

                            @JavascriptInterface
                            fun onSessionStarted() {
                                sessionSignal.complete(Unit)
                            }

                            @JavascriptInterface
                            fun onWords(json: String) {
                                val words = TinyAsrTranscriptProcessor.parseWordEventsJson(json)
                                synchronized(collectedWords) {
                                    collectedWords.addAll(words)
                                }
                            }

                            @JavascriptInterface
                            fun onProgress(fraction: Double) {
                                onProgress(fraction.toFloat().coerceIn(0f, 0.99f))
                            }

                            @JavascriptInterface
                            fun onChunkDone(roughFraction: Double) {
                                onProgress(roughFraction.toFloat().coerceIn(0f, 0.99f))
                            }

                            @JavascriptInterface
                            fun onFinished() {
                                finishSignal.complete(Unit)
                            }

                            @JavascriptInterface
                            fun onError(message: String) {
                                val ex = IllegalStateException(message)
                                readySignal.completeExceptionally(ex)
                                sessionSignal.completeExceptionally(ex)
                                finishSignal.completeExceptionally(ex)
                            }
                        },
                        "MoshaghelAsr",
                    )
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val path = request?.url?.path?.trimStart('/') ?: return null
                            if (path == "bridge.html" || path == "tinyasr.wasm") {
                                val mime = if (path.endsWith(".wasm")) "application/wasm" else "text/html"
                                return runCatching {
                                    WebResourceResponse(
                                        mime,
                                        "UTF-8",
                                        context.assets.open("tinyasr/$path"),
                                    )
                                }.getOrNull()
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript("window.tinyAsrInit()", null)
                        }
                    }
                    loadUrl("${VIRTUAL_ORIGIN}bridge.html")
                }
            }
            webView = wv

            readySignal.await()

            withContext(Dispatchers.IO) {
                streamFileAsBase64(modelFile, MODEL_B64_CHUNK_BYTES) { b64 ->
                    withContext(Dispatchers.Main) {
                        wv.evaluateJavascript("window.tinyAsrAppendModelChunk('$b64')", null)
                    }
                }
                streamFileAsBase64(vadFile, MODEL_B64_CHUNK_BYTES) { b64 ->
                    withContext(Dispatchers.Main) {
                        wv.evaluateJavascript("window.tinyAsrAppendVadChunk('$b64')", null)
                    }
                }
            }

            val pcmByteCount = (wavFile.length() - 44L).coerceAtLeast(0L)
            val totalSamples = pcmByteCount / 2L

            withContext(Dispatchers.Main) {
                wv.evaluateJavascript("window.tinyAsrStartSession($totalSamples, '${languagePack.langCode}')", null)
            }
            sessionSignal.await()

            withContext(Dispatchers.IO) {
                FileInputStream(wavFile).use { fis ->
                    fis.skip(44L)
                    val pcmBuf = ByteArray(PCM_CHUNK_SAMPLES * 2)
                    val floatBuf = ByteBuffer.allocate(PCM_CHUNK_SAMPLES * 4).order(ByteOrder.LITTLE_ENDIAN)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = fis.read(pcmBuf)
                        if (read <= 0) break
                        val samples = read / 2
                        floatBuf.clear()
                        val inBb = ByteBuffer.wrap(pcmBuf, 0, samples * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until samples) {
                            floatBuf.putFloat(inBb.short / 32768.0f)
                        }
                        val b64 = Base64.encodeToString(
                            floatBuf.array(),
                            0,
                            samples * 4,
                            Base64.NO_WRAP,
                        )
                        withContext(Dispatchers.Main) {
                            wv.evaluateJavascript("window.tinyAsrPushPcmChunk('$b64')", null)
                        }
                    }
                }
            }

            withContext(Dispatchers.Main) {
                wv.evaluateJavascript("window.tinyAsrFinish()", null)
            }
            finishSignal.await()
            onProgress(1f)

            val wordsSnapshot = synchronized(collectedWords) { collectedWords.toList() }
            val cues = TinyAsrTranscriptProcessor.groupWordsIntoCues(wordsSnapshot)
            if (cues.isEmpty()) {
                return Result.failure(IllegalStateException("لم يتم العثور على كلام واضح في الصوت"))
            }

            val srtText = ArabicSubtitleFallback.formatSrtBlocks(
                blocks = cues,
                normalizeArabic = normalizeRtl && languagePack == TinyAsrLanguagePack.ARABIC,
            )
            val fileName = TinyAsrTranscriptProcessor.subtitleFileNameFor(videoBaseName, languagePack)
            val saved = withContext(Dispatchers.IO) {
                MoshaghelStorageManager.writeAtomicallyWithResult(
                    context = context,
                    folder = MoshaghelFolder.SUBTITLES,
                    desiredName = fileName,
                    mimeType = "application/x-subrip",
                ) { out ->
                    out.write(srtText.toByteArray(Charsets.UTF_8))
                }
            }.getOrThrow()

            val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
            val outFile = File(subsDir, saved.fileName)
            return Result.success(outFile)
        } catch (t: CancellationException) {
            withContext(Dispatchers.Main) {
                runCatching { webView?.evaluateJavascript("window.tinyAsrCancel()", null) }
            }
            throw t
        } catch (t: Throwable) {
            return Result.failure(t)
        } finally {
            withContext(Dispatchers.Main) {
                runCatching {
                    webView?.evaluateJavascript("window.tinyAsrCancel()", null)
                    webView?.stopLoading()
                    webView?.destroy()
                }
            }
        }
    }

    private suspend fun streamFileAsBase64(
        file: File,
        chunkSize: Int,
        send: suspend (String) -> Unit,
    ) {
        FileInputStream(file).use { fis ->
            val buf = ByteArray(chunkSize)
            while (true) {
                coroutineContext.ensureActive()
                val n = fis.read(buf)
                if (n <= 0) break
                val b64 = Base64.encodeToString(buf, 0, n, Base64.NO_WRAP)
                send(b64)
            }
        }
    }
}

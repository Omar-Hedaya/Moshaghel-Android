package dev.anilbeesetti.nextplayer.core.common

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared lightweight REST helper for listing valid Gemini models, testing an API key + model,
 * and sending text-only generateContent requests with real HTTP error messages.
 */
object GeminiModelsClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

    val PRESET_MODELS: List<String> = listOf(
        PlaybackAdvancedSettingsStore.DEFAULT_GEMINI_MODEL,
        "gemini-2.5-flash",
        "gemini-2.5-pro",
    )

    fun normalizeModelId(raw: String): String = raw
        .trim()
        .removePrefix("models/")
        .ifBlank { PlaybackAdvancedSettingsStore.DEFAULT_GEMINI_MODEL }

    fun buildGenerateContentUrl(
        modelId: String,
        apiKey: String,
    ): String {
        val safeModel = normalizeModelId(modelId)
        val encodedKey = URLEncoder.encode(apiKey.trim(), "UTF-8")
        return "$BASE_URL/models/$safeModel:generateContent?key=$encodedKey"
    }

    fun parseModelsResponse(json: String): List<String> = runCatching {
        val root = JSONObject(json)
        val arr = root.optJSONArray("models") ?: return@runCatching emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
            var supportsGenerate = false
            for (j in 0 until methods.length()) {
                if (methods.optString(j) == "generateContent") {
                    supportsGenerate = true
                    break
                }
            }
            if (!supportsGenerate) continue
            val name = obj.optString("name", "").removePrefix("models/").trim()
            if (name.isNotBlank()) {
                out.add(name)
            }
        }
        out.distinct().sorted()
    }.getOrDefault(emptyList())

    fun extractErrorMessage(
        httpCode: Int,
        body: String,
    ): String {
        val apiMsg = runCatching {
            JSONObject(body)
                .optJSONObject("error")
                ?.optString("message", "")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val detail = apiMsg ?: body.trim().take(240).ifBlank { "No response body" }
        return "Gemini API HTTP $httpCode: $detail"
    }

    suspend fun fetchAvailableModels(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val key = apiKey.trim()
            if (key.isEmpty()) error("يرجى إدخال مفتاح Gemini API أولاً")
            val encodedKey = URLEncoder.encode(key, "UTF-8")
            val conn = (URL("$BASE_URL/models?key=$encodedKey").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    error(extractErrorMessage(code, resp))
                }
                val models = parseModelsResponse(resp)
                if (models.isEmpty()) {
                    error("لم يتم العثور على موديلات تدعم generateContent لهذا المفتاح")
                }
                models
            } finally {
                runCatching { conn.disconnect() }
            }
        }
    }

    fun generateTextSync(
        apiKey: String,
        modelId: String,
        prompt: String,
    ): String = generateMultimodalSync(
        apiKey = apiKey,
        modelId = modelId,
        prompt = prompt,
        imageBase64 = null,
        imageMimeType = null,
    )

    fun generateMultimodalSync(
        apiKey: String,
        modelId: String,
        prompt: String,
        imageBase64: String? = null,
        imageMimeType: String? = null,
    ): String {
        val key = apiKey.trim()
        if (key.isEmpty()) error("يرجى إدخال مفتاح Gemini API أولاً")
        val url = URL(buildGenerateContentUrl(modelId, key))
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        if (!imageBase64.isNullOrBlank() && !imageMimeType.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", imageMimeType)
                        .put("data", imageBase64),
                ),
            )
        }
        val bodyJson = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", parts)),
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
            val resp = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                error(extractErrorMessage(code, resp))
            }
            return JSONObject(resp)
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

    suspend fun testConnection(
        apiKey: String,
        modelId: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeModel = normalizeModelId(modelId)
            val reply = generateTextSync(
                apiKey = apiKey,
                modelId = safeModel,
                prompt = "Reply with OK only.",
            )
            "تم الاتصال بنجاح باستخدام $safeModel" + if (reply.isNotBlank()) " ✓" else ""
        }
    }
}

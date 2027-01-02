package dev.anilbeesetti.nextplayer.feature.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachmentLabel: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class AiPendingAttachment(
    val displayName: String,
    val mimeType: String,
    val isImage: Boolean,
    val textContent: String? = null,
    val imageBase64: String? = null,
)

/**
 * Lightweight local JSON persistence for AI Assistant chat history in filesDir.
 */
object AiChatHistoryStore {
    private const val FILE_NAME = "ai_assistant_chat.json"
    private const val MAX_MESSAGES = 60

    private fun storeFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context): List<AiChatMessage> = runCatching {
        val file = storeFile(context)
        if (!file.exists() || file.length() == 0L) return@runCatching emptyList()
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    AiChatMessage(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        isUser = obj.optBoolean("isUser", false),
                        text = obj.optString("text", ""),
                        attachmentLabel = obj.optString("attachmentLabel", "").takeIf { it.isNotBlank() },
                        timestampMs = obj.optLong("timestampMs", 0L),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    fun save(
        context: Context,
        messages: List<AiChatMessage>,
    ) = runCatching {
        val trimmed = messages.takeLast(MAX_MESSAGES)
        val arr = JSONArray()
        for (msg in trimmed) {
            arr.put(
                JSONObject()
                    .put("id", msg.id)
                    .put("isUser", msg.isUser)
                    .put("text", msg.text)
                    .put("attachmentLabel", msg.attachmentLabel.orEmpty())
                    .put("timestampMs", msg.timestampMs),
            )
        }
        storeFile(context).writeText(arr.toString(), Charsets.UTF_8)
    }

    fun clear(context: Context) = runCatching {
        val file = storeFile(context)
        if (file.exists()) file.delete()
    }
}

object AiAttachmentReader {
    private const val MAX_TEXT_CHARS = 18_000
    private const val MAX_IMAGE_DIM = 1280

    fun readFromUri(
        context: Context,
        uri: Uri,
    ): Result<AiPendingAttachment> = runCatching {
        val resolver = context.contentResolver
        val displayName = resolveDisplayName(context, uri)
        val mime = resolver.getType(uri)?.lowercase().orEmpty()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val isImage = mime.startsWith("image/") ||
            ext in setOf("png", "jpg", "jpeg", "webp")

        if (isImage) {
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Cannot read image")
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: error("Unsupported image format")
            val scaled = scaleDownIfNeeded(bitmap, MAX_IMAGE_DIM)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            AiPendingAttachment(
                displayName = displayName,
                mimeType = "image/jpeg",
                isImage = true,
                imageBase64 = encoded,
            )
        } else {
            val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }?.take(MAX_TEXT_CHARS)?.trim().orEmpty()
            if (text.isEmpty()) error("الملف المرفق فارغ")
            AiPendingAttachment(
                displayName = displayName,
                mimeType = mime.ifBlank { "text/plain" },
                isImage = false,
                textContent = text,
            )
        }
    }

    private fun resolveDisplayName(
        context: Context,
        uri: Uri,
    ): String = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"

    private fun scaleDownIfNeeded(
        src: Bitmap,
        maxDim: Int,
    ): Bitmap {
        val w = src.width
        val h = src.height
        val largest = maxOf(w, h)
        if (largest <= maxDim) return src
        val ratio = maxDim.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }
}

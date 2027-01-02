package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.net.Uri
import dev.anilbeesetti.nextplayer.core.common.SubtitleEncodingMode
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Pure-JVM & Android helper for decoding Arabic subtitles encoded in UTF-8 or
 * legacy Windows-1256 (CP1256) into clean UTF-8 temp files under Download/Moshaghel/Temp/.
 */
object SubtitleEncodingHelper {
    private val WINDOWS_1256: Charset = Charset.forName("windows-1256")
    private val UTF8: Charset = Charsets.UTF_8

    /**
     * Checks whether [bytes] are strictly valid UTF-8 (handles UTF-8 BOM gracefully).
     */
    fun isValidUtf8(bytes: ByteArray): Boolean {
        val start = if (
            bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            3
        } else {
            0
        }
        return runCatching {
            UTF8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, start, bytes.size - start))
            true
        }.getOrDefault(false)
    }

    /**
     * Decodes raw subtitle [bytes] using [mode].
     * In AUTO mode, strict UTF-8 is preferred; invalid byte sequences fall back to Windows-1256.
     */
    fun decodeSubtitleBytes(
        bytes: ByteArray,
        mode: SubtitleEncodingMode,
    ): String {
        val charset = when (mode) {
            SubtitleEncodingMode.UTF_8 -> UTF8
            SubtitleEncodingMode.WINDOWS_1256 -> WINDOWS_1256
            SubtitleEncodingMode.AUTO -> if (isValidUtf8(bytes)) UTF8 else WINDOWS_1256
        }
        return String(bytes, charset).removePrefix("\uFEFF")
    }

    /**
     * Reads [sourceUri] and writes a UTF-8 re-decoded copy into Download/Moshaghel/Temp/
     * so Media3 renders legacy Arabic Windows-1256 subtitles cleanly without mojibake.
     */
    fun convertSubtitleToTempUtf8(
        context: Context,
        sourceUri: Uri,
        mode: SubtitleEncodingMode,
        extension: String = "srt",
    ): Uri? = runCatching {
        val bytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: return null
        val decoded = decodeSubtitleBytes(bytes, mode)
        val tempDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.TEMP)
        val safeExt = extension.lowercase().ifBlank { "srt" }
        val outFile = File(tempDir, "sub_${System.currentTimeMillis()}.$safeExt")
        outFile.writeText(decoded, UTF8)
        Uri.fromFile(outFile)
    }.getOrNull()
}

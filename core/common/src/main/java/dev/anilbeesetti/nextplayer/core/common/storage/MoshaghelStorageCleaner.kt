package dev.anilbeesetti.nextplayer.core.common.storage

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

enum class CleanerItemReason {
    TEMP_OR_PARTIAL,
    DUPLICATE,
}

data class CleanerItem(
    val file: File,
    val sizeBytes: Long,
    val reason: CleanerItemReason,
)

/**
 * Lightweight scanner for Download/Moshaghel/ finding incomplete .part/.tmp/.ytdl files,
 * stale Temp/ items, and exact duplicate media files (size + fast partial SHA-256 hash).
 */
object MoshaghelStorageCleaner {
    private const val HASH_SAMPLE_BYTES = 64 * 1024

    fun computeReclaimableBytes(items: List<CleanerItem>): Long =
        items.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    fun scan(context: Context): List<CleanerItem> = runCatching {
        val results = mutableListOf<CleanerItem>()
        val candidatesBySize = mutableMapOf<Long, MutableList<File>>()

        for (folder in MoshaghelFolder.entries) {
            val dir = MoshaghelStorageManager.ensureFolder(context, folder)
            val files = dir.listFiles().orEmpty()
            for (file in files) {
                if (!file.isFile || file.name == ".nomedia") continue
                val size = file.length()
                val lower = file.name.lowercase()
                val isTempOrPartial = folder == MoshaghelFolder.TEMP ||
                    lower.endsWith(".part") ||
                    lower.endsWith(".tmp") ||
                    lower.endsWith(".ytdl")
                if (isTempOrPartial) {
                    results.add(CleanerItem(file = file, sizeBytes = size, reason = CleanerItemReason.TEMP_OR_PARTIAL))
                } else if (size > 0L) {
                    candidatesBySize.getOrPut(size) { mutableListOf() }.add(file)
                }
            }
        }

        // Confirm duplicates with a fast head+tail SHA-256 hash (keeps first copy, flags extras).
        for ((size, group) in candidatesBySize) {
            if (group.size < 2) continue
            val seenHashes = mutableSetOf<String>()
            for (file in group.sortedBy { it.lastModified() }) {
                val hash = quickFileHash(file) ?: continue
                if (!seenHashes.add(hash)) {
                    results.add(CleanerItem(file = file, sizeBytes = size, reason = CleanerItemReason.DUPLICATE))
                }
            }
        }
        results
    }.getOrDefault(emptyList())

    fun deleteItems(items: List<CleanerItem>): Long {
        var reclaimed = 0L
        for (item in items) {
            if (runCatching { item.file.delete() }.getOrDefault(false)) {
                reclaimed += item.sizeBytes
            }
        }
        return reclaimed
    }

    internal fun quickFileHash(file: File): String? = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        val len = file.length()
        val buf = ByteArray(HASH_SAMPLE_BYTES)
        RandomAccessFile(file, "r").use { raf ->
            val headRead = raf.read(buf)
            if (headRead > 0) md.update(buf, 0, headRead)
            if (len > HASH_SAMPLE_BYTES) {
                raf.seek((len - HASH_SAMPLE_BYTES).coerceAtLeast(0L))
                val tailRead = raf.read(buf)
                if (tailRead > 0) md.update(buf, 0, tailRead)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

package dev.anilbeesetti.nextplayer.feature.tools

import android.content.Context
import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

// --- Tool 1: Duplicate File Finder (Size + Partial SHA-256) ---

data class DuplicateGroup(
    val hashKey: String,
    val sizeBytes: Long,
    val files: List<File>,
)

object DuplicateFinderHelper {
    private const val PARTIAL_BYTES = 64 * 1024
    private val MEDIA_EXTENSIONS = setOf(
        "mp4",
        "mkv",
        "avi",
        "mov",
        "webm",
        "m4v",
    )

    fun scanForDuplicates(rootDirs: List<File>): List<DuplicateGroup> {
        val bySize = mutableMapOf<Long, MutableList<File>>()
        rootDirs.forEach { dir ->
            if (!dir.exists() || !dir.isDirectory) return@forEach
            dir.walkTopDown().maxDepth(4).forEach { file ->
                if (file.isFile &&
                    file.length() > 0L &&
                    file.extension.lowercase() in MEDIA_EXTENSIONS
                ) {
                    bySize.getOrPut(file.length()) { mutableListOf() }.add(file)
                }
            }
        }
        val groups = mutableListOf<DuplicateGroup>()
        bySize.filterValues { it.size >= 2 }.forEach { (size, candidates) ->
            val byHash = candidates.groupBy { partialSha256(it) }
            byHash.filterValues { it.size >= 2 }.forEach { (hash, dupes) ->
                if (hash.isNotEmpty()) {
                    groups.add(
                        DuplicateGroup(
                            hashKey = hash,
                            sizeBytes = size,
                            files = dupes.sortedBy { it.absolutePath },
                        ),
                    )
                }
            }
        }
        return groups.sortedByDescending { it.sizeBytes * it.files.size }
    }

    internal fun partialSha256(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(PARTIAL_BYTES)
        RandomAccessFile(file, "r").use { raf ->
            val headRead = raf.read(buf)
            if (headRead > 0) {
                digest.update(
                    buf,
                    0,
                    headRead,
                )
            }
            if (raf.length() > PARTIAL_BYTES) {
                raf.seek(raf.length() - PARTIAL_BYTES)
                val tailRead = raf.read(buf)
                if (tailRead > 0) {
                    digest.update(
                        buf,
                        0,
                        tailRead,
                    )
                }
            }
        }
        digest.digest().joinToString("") { b ->
            String.format(
                Locale.ROOT,
                "%02x",
                b,
            )
        }
    }.getOrDefault("")
}

// --- Tool 2: Visual Storage Analyzer ---

data class FolderStorageStat(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val fileCount: Int,
)

object StorageAnalyzerHelper {
    fun analyzeFolders(roots: List<File>): List<FolderStorageStat> = roots
        .filter { it.exists() && it.isDirectory }
        .map { dir ->
            var bytes = 0L
            var count = 0
            dir.walkTopDown().maxDepth(3).forEach { file ->
                if (file.isFile) {
                    bytes += file.length()
                    count++
                }
            }
            FolderStorageStat(
                name = dir.name,
                path = dir.absolutePath,
                sizeBytes = bytes,
                fileCount = count,
            )
        }
        .sortedByDescending { it.sizeBytes }

    fun clearAppTempAndCache(context: Context): Long {
        var freed = 0L
        listOf(
            File(
                context.cacheDir,
                "capture_tmp",
            ),
            File(
                context.cacheDir,
                "asr_audio",
            ),
            File(
                context.cacheDir,
                "clips",
            ),
        ).forEach { dir ->
            if (dir.exists()) {
                freed += dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                dir.deleteRecursively()
            }
        }
        return freed
    }
}

// --- Tool 3: Batch Renamer ---

data class BatchRenameRule(
    val prefix: String = "",
    val suffix: String = "",
    val replaceFrom: String = "",
    val replaceTo: String = "",
    val addNumbering: Boolean = false,
)

object BatchRenamerHelper {
    fun previewNewName(
        originalFileName: String,
        index: Int,
        rule: BatchRenameRule,
    ): String {
        val ext = originalFileName.substringAfterLast(
            '.',
            "",
        )
        var stem = originalFileName.substringBeforeLast('.')
        if (rule.replaceFrom.isNotEmpty()) {
            stem = stem.replace(
                rule.replaceFrom,
                rule.replaceTo,
            )
        }
        val numPrefix = if (rule.addNumbering) {
            String.format(
                Locale.ROOT,
                "%02d_",
                index + 1,
            )
        } else {
            ""
        }
        val combined = "$numPrefix${rule.prefix}$stem${rule.suffix}".trim()
        return if (ext.isNotEmpty()) "$combined.$ext" else combined
    }

    fun applyToFiles(
        files: List<File>,
        rule: BatchRenameRule,
    ): Int {
        var renamed = 0
        files.forEachIndexed { idx, file ->
            if (!file.exists()) return@forEachIndexed
            val newName = previewNewName(
                originalFileName = file.name,
                index = idx,
                rule = rule,
            )
            val target = File(
                file.parentFile ?: return@forEachIndexed,
                newName,
            )
            if (target.absolutePath != file.absolutePath &&
                !target.exists() &&
                file.renameTo(target)
            ) {
                renamed++
            }
        }
        return renamed
    }
}

// --- Tool 4: Study Scratchpad ---

data class ScratchpadItem(
    val id: String,
    val subject: String,
    val text: String,
    val isDone: Boolean = false,
)

object StudyScratchpadStore {
    private const val PREFS_NAME = "moshaghel_scratchpad"
    private const val KEY_ITEMS = "items"

    fun load(context: Context): List<ScratchpadItem> {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            KEY_ITEMS,
            null,
        ) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ScratchpadItem(
                            id = obj.getString("id"),
                            subject = obj.optString(
                                "subject",
                                "General",
                            ),
                            text = obj.getString("text"),
                            isDone = obj.optBoolean(
                                "isDone",
                                false,
                            ),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        subject: String,
        text: String,
    ): List<ScratchpadItem> {
        val item = ScratchpadItem(
            id = UUID.randomUUID().toString(),
            subject = subject.trim().ifBlank { "General" },
            text = text.trim(),
        )
        val updated = listOf(item) + load(context)
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    fun toggleDone(
        context: Context,
        id: String,
    ): List<ScratchpadItem> {
        val updated = load(context).map { item ->
            if (item.id == id) item.copy(isDone = !item.isDone) else item
        }
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    fun delete(
        context: Context,
        id: String,
    ): List<ScratchpadItem> {
        val updated = load(context).filterNot { it.id == id }
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    private fun save(
        context: Context,
        items: List<ScratchpadItem>,
    ) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put(
                        "id",
                        item.id,
                    )
                    put(
                        "subject",
                        item.subject,
                    )
                    put(
                        "text",
                        item.text,
                    )
                    put(
                        "isDone",
                        item.isDone,
                    )
                },
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_ITEMS,
                array.toString(),
            )
            .apply()
    }
}

// --- Tool 8: Safe Recycle Bin (App-Local Trash + Auto-Purge) ---

object AppLocalRecycleBin {
    private const val PREFS_NAME = "moshaghel_recycle_bin"
    private const val KEY_PURGE_DAYS = "auto_purge_days"

    fun trashDir(context: Context): File = File(
        context.filesDir,
        "local_trash",
    ).apply { mkdirs() }

    fun loadPurgeDays(context: Context): Int = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getInt(
            KEY_PURGE_DAYS,
            15,
        )

    fun savePurgeDays(
        context: Context,
        days: Int,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putInt(
                KEY_PURGE_DAYS,
                days,
            )
            .apply()
    }

    fun purgeExpired(context: Context): Int {
        val days = loadPurgeDays(context).coerceAtLeast(1)
        val cutoff = System.currentTimeMillis() - (days * 24L * 60L * 60L * 1000L)
        var removed = 0
        trashDir(context).listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff && file.delete()) {
                removed++
            }
        }
        return removed
    }
}

// --- Tool 9: Auto-Folder Rules ---

data class AutoFolderRule(
    val id: String,
    val keyword: String,
    val targetFolder: String,
)

object AutoFolderRulesStore {
    private const val PREFS_NAME = "moshaghel_auto_folder_rules"
    private const val KEY_RULES = "rules"

    fun load(context: Context): List<AutoFolderRule> {
        val raw = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        ).getString(
            KEY_RULES,
            null,
        ) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        AutoFolderRule(
                            id = obj.getString("id"),
                            keyword = obj.getString("keyword"),
                            targetFolder = obj.getString("targetFolder"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        keyword: String,
        targetFolder: String,
    ): List<AutoFolderRule> {
        val rule = AutoFolderRule(
            id = UUID.randomUUID().toString(),
            keyword = keyword.trim(),
            targetFolder = targetFolder.trim(),
        )
        val updated = load(context) + rule
        save(
            context = context,
            rules = updated,
        )
        return updated
    }

    fun delete(
        context: Context,
        id: String,
    ): List<AutoFolderRule> {
        val updated = load(context).filterNot { it.id == id }
        save(
            context = context,
            rules = updated,
        )
        return updated
    }

    fun matchTargetFolder(
        fileName: String,
        rules: List<AutoFolderRule>,
    ): String? {
        val lower = fileName.lowercase()
        return rules.firstOrNull { rule ->
            rule.keyword.isNotBlank() && lower.contains(rule.keyword.lowercase())
        }?.targetFolder
    }

    private fun save(
        context: Context,
        rules: List<AutoFolderRule>,
    ) {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put(
                        "id",
                        rule.id,
                    )
                    put(
                        "keyword",
                        rule.keyword,
                    )
                    put(
                        "targetFolder",
                        rule.targetFolder,
                    )
                },
            )
        }
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_RULES,
                array.toString(),
            )
            .apply()
    }
}

// --- Tool 10: Pomodoro Focus Timer Store ---

object PomodoroStore {
    private const val PREFS_NAME = "moshaghel_pomodoro"
    private const val KEY_COUNT = "daily_sessions"
    private const val KEY_DAY = "last_day"

    private fun todayKey(): String = SimpleDateFormat(
        "yyyy-MM-dd",
        Locale.ROOT,
    ).format(Date())

    fun getTodaySessions(context: Context): Int {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val storedDay = prefs.getString(
            KEY_DAY,
            null,
        )
        return if (storedDay == todayKey()) {
            prefs.getInt(
                KEY_COUNT,
                0,
            )
        } else {
            0
        }
    }

    fun incrementTodaySession(context: Context): Int {
        val today = todayKey()
        val next = getTodaySessions(context) + 1
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_DAY,
                today,
            )
            .putInt(
                KEY_COUNT,
                next,
            )
            .apply()
        return next
    }
}

fun defaultMediaRootDirs(): List<File> = listOf(
    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
)

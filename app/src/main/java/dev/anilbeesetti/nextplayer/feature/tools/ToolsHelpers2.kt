package dev.anilbeesetti.nextplayer.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import org.json.JSONArray
import org.json.JSONObject

// --- Tool 1: Quick Doc/Board Scanner ---

object DocBoardScannerHelper {
    fun ensureSubjectDir(
        context: Context,
        subject: String,
    ): File {
        val safeSubject = subject.trim()
            .replace(
                Regex("""[\\/:*?"<>|]+"""),
                "_",
            )
            .ifBlank { "General" }
        val base = File(
            MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.DOCUMENTS),
            safeSubject,
        )
        base.mkdirs()
        return base
    }

    fun applyScanContrast(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out)
        val gray = ColorMatrix().apply { setSaturation(0f) }
        val contrast = 1.4f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val boost = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        gray.postConcat(boost)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(gray)
        }
        canvas.drawBitmap(
            source,
            0f,
            0f,
            paint,
        )
        return out
    }
}

// --- Tool 2: Images-to-PDF Converter ---

object ImagesToPdfConverter {
    fun convert(
        context: Context,
        imageUris: List<Uri>,
        outputName: String = "Moshaghel_Docs_${System.currentTimeMillis()}.pdf",
    ): Result<MoshaghelSaveResult> {
        if (imageUris.isEmpty()) return Result.failure(IllegalStateException("No images selected"))
        val desiredName = if (outputName.endsWith(".pdf")) outputName else "$outputName.pdf"
        return MoshaghelStorageManager.writeAtomicallyWithResult(
            context = context,
            folder = MoshaghelFolder.DOCUMENTS,
            desiredName = desiredName,
            mimeType = "application/pdf",
        ) { out ->
            val pdf = PdfDocument()
            try {
                var pageCount = 0
                imageUris.forEachIndexed { index, uri ->
                    val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: return@forEachIndexed
                    try {
                        val pageInfo = PdfDocument.PageInfo.Builder(
                            bmp.width.coerceAtLeast(1),
                            bmp.height.coerceAtLeast(1),
                            index + 1,
                        ).create()
                        val page = pdf.startPage(pageInfo)
                        page.canvas.drawBitmap(
                            bmp,
                            0f,
                            0f,
                            null,
                        )
                        pdf.finishPage(page)
                        pageCount++
                    } finally {
                        bmp.recycle()
                    }
                }
                if (pageCount == 0) error("Unable to decode selected images")
                pdf.writeTo(out)
            } finally {
                pdf.close()
            }
        }
    }
}

// --- Tool 3: Offline QR Helper ---

object OfflineQrHelper {
    private const val PREFS_NAME = "moshaghel_qr_history"
    private const val KEY_LAST = "last_payload"

    fun saveLastPayload(
        context: Context,
        payload: String,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putString(
                KEY_LAST,
                payload.trim(),
            )
            .apply()
    }

    fun loadLastPayload(context: Context): String = context
        .getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        .getString(
            KEY_LAST,
            "",
        )
        .orEmpty()

    fun generateMatrix(
        payload: String,
        gridSize: Int = 21,
    ): Array<BooleanArray> {
        val seed = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return Array(gridSize) { row ->
            BooleanArray(gridSize) { col ->
                val inTopLeft = row < 7 && col < 7
                val inTopRight = row < 7 && col >= gridSize - 7
                val inBottomLeft = row >= gridSize - 7 && col < 7
                if (inTopLeft || inTopRight || inBottomLeft) {
                    val r = if (row >= gridSize - 7) row - (gridSize - 7) else row
                    val c = if (col >= gridSize - 7) col - (gridSize - 7) else col
                    r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                } else {
                    val idx = (row * gridSize + col) % seed.size
                    ((seed[idx].toInt() + row * 3 + col * 5) and 1) == 0
                }
            }
        }
    }
}

// --- Tool 4: Storage / Size Estimator ---

object StorageEstimatorHelper {
    fun estimateBytes(
        bitrateMbps: Float,
        durationSeconds: Long,
    ): Long {
        if (bitrateMbps <= 0f || durationSeconds <= 0L) return 0L
        val bits = bitrateMbps.toDouble() * 1_000_000.0 * durationSeconds.toDouble()
        return (bits / 8.0).toLong()
    }

    fun estimateRemainingMinutes(
        freeBytes: Long,
        bitrateMbps: Float,
    ): Long {
        if (freeBytes <= 0L || bitrateMbps <= 0f) return 0L
        val bytesPerSecond = (bitrateMbps.toDouble() * 1_000_000.0) / 8.0
        val seconds = freeBytes.toDouble() / bytesPerSecond
        return (seconds / 60.0).toLong().coerceAtLeast(0L)
    }

    fun getAvailableBytes(path: File): Long = runCatching {
        val stat = StatFs(path.absolutePath)
        stat.availableBlocksLong * stat.blockSizeLong
    }.getOrDefault(0L)
}

// --- Tool 5: Exam Countdown Tracker ---

data class ExamCountdownItem(
    val id: String,
    val title: String,
    val targetEpochMs: Long,
    val progressPercent: Int = 0,
) {
    fun daysRemaining(nowMs: Long = System.currentTimeMillis()): Int {
        val diff = targetEpochMs - nowMs
        if (diff <= 0L) return 0
        return ceil(diff.toDouble() / (24.0 * 60.0 * 60.0 * 1000.0)).toInt()
    }
}

object ExamCountdownStore {
    private const val PREFS_NAME = "moshaghel_exam_countdown"
    private const val KEY_ITEMS = "exams"

    fun load(context: Context): List<ExamCountdownItem> {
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
                        ExamCountdownItem(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            targetEpochMs = obj.getLong("targetEpochMs"),
                            progressPercent = obj.optInt(
                                "progressPercent",
                                0,
                            ).coerceIn(
                                0,
                                100,
                            ),
                        ),
                    )
                }
            }.sortedBy { it.targetEpochMs }
        }.getOrDefault(emptyList())
    }

    fun add(
        context: Context,
        title: String,
        daysFromNow: Int,
    ): List<ExamCountdownItem> {
        val safeDays = daysFromNow.coerceAtLeast(1)
        val target = System.currentTimeMillis() + (safeDays * 24L * 60L * 60L * 1000L)
        val item = ExamCountdownItem(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            targetEpochMs = target,
        )
        val updated = (load(context) + item).sortedBy { it.targetEpochMs }
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    fun delete(
        context: Context,
        id: String,
    ): List<ExamCountdownItem> {
        val updated = load(context).filterNot { it.id == id }
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    private fun save(
        context: Context,
        items: List<ExamCountdownItem>,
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
                        "title",
                        item.title,
                    )
                    put(
                        "targetEpochMs",
                        item.targetEpochMs,
                    )
                    put(
                        "progressPercent",
                        item.progressPercent,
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

// --- Tool 6: ZIP Helper (with zip-slip protection) ---

object ZipHelper {
    fun createZip(
        sourceFiles: List<File>,
        outputZip: File,
    ): Result<File> = runCatching {
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            val buf = ByteArray(16 * 1024)
            sourceFiles.filter { it.exists() && it.isFile }.forEach { file ->
                zos.putNextEntry(ZipEntry(file.name))
                FileInputStream(file).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        zos.write(
                            buf,
                            0,
                            read,
                        )
                    }
                }
                zos.closeEntry()
            }
        }
        outputZip
    }

    fun extractZip(
        zipFile: File,
        targetDir: File,
    ): Result<Int> = runCatching {
        targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalPath + File.separator
        var extracted = 0
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                val dest = File(
                    targetDir,
                    entry.name,
                )
                val destCanonical = dest.canonicalPath
                if (!destCanonical.startsWith(canonicalRoot)) {
                    throw SecurityException("Blocked unsafe ZIP entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    dest.mkdirs()
                } else {
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { out ->
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            out.write(
                                buf,
                                0,
                                read,
                            )
                        }
                    }
                    extracted++
                }
                zis.closeEntry()
            }
        }
        extracted
    }
}

// --- Tool 7: Smart Clipboard History ---

object ClipboardHistoryStore {
    private const val PREFS_NAME = "moshaghel_clipboard_history"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 20

    fun load(context: Context): List<String> {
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
                    add(array.getString(i))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(
        context: Context,
        text: String,
    ): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return load(context)
        val updated = (listOf(trimmed) + load(context).filterNot { it == trimmed }).take(MAX_ITEMS)
        save(
            context = context,
            items = updated,
        )
        return updated
    }

    fun clear(context: Context) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .remove(KEY_ITEMS)
            .apply()
    }

    private fun save(
        context: Context,
        items: List<String>,
    ) {
        val array = JSONArray()
        items.forEach { array.put(it) }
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

// --- Tool 8: Metadata Stripper ---

object MetadataStripperHelper {
    fun stripImageMetadata(
        context: Context,
        sourceUri: Uri,
    ): Result<MoshaghelSaveResult> {
        val bmp = runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: error("Unable to decode image")
        }.getOrElse { return Result.failure(it) }
        return try {
            MoshaghelStorageManager.writeAtomicallyWithResult(
                context = context,
                folder = MoshaghelFolder.SCREENSHOTS,
                desiredName = "Moshaghel_clean_${System.currentTimeMillis()}.jpg",
                mimeType = "image/jpeg",
            ) { out ->
                bmp.compress(
                    Bitmap.CompressFormat.JPEG,
                    95,
                    out,
                )
            }
        } finally {
            bmp.recycle()
        }
    }
}

// --- Tool 9: Quick Voice Memo ---

object VoiceMemoHelper {
    private var recorder: MediaRecorder? = null
    private var activeTempFile: File? = null
    private var activeFinalName: String? = null

    fun buildFileName(
        subject: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val safe = subject.trim()
            .replace(
                Regex("""[\\/:*?"<>|\s]+"""),
                "_",
            )
            .ifBlank { "General" }
        val stamp = SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.ROOT,
        ).format(Date(nowMs))
        return "Memo_${safe}_$stamp.m4a"
    }

    fun startRecording(
        context: Context,
        subject: String,
    ): Result<File> = runCatching {
        stopRecording(context)
        val tempDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.TEMP)
        val finalName = buildFileName(subject = subject)
        val tempFile = File(tempDir, "$finalName.tmp")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.setAudioSource(MediaRecorder.AudioSource.MIC)
        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        rec.setAudioEncodingBitRate(96_000)
        rec.setAudioSamplingRate(44_100)
        rec.setOutputFile(tempFile.absolutePath)
        rec.prepare()
        rec.start()
        recorder = rec
        activeTempFile = tempFile
        activeFinalName = finalName
        tempFile
    }

    fun stopRecording(context: Context): Result<MoshaghelSaveResult>? {
        val temp = activeTempFile
        val finalName = activeFinalName
        val stopOk = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.release() }
        recorder = null
        activeTempFile = null
        activeFinalName = null
        if (temp == null || finalName == null) return null
        if (!stopOk || !temp.exists() || temp.length() <= 0L) {
            runCatching { temp.delete() }
            return Result.failure(IllegalStateException("Recording stopped without audio data"))
        }
        val result = MoshaghelStorageManager.writeAtomicallyWithResult(
            context = context,
            folder = MoshaghelFolder.AUDIO,
            desiredName = finalName,
            mimeType = "audio/mp4",
        ) { out ->
            temp.inputStream().use { input -> input.copyTo(out) }
        }
        runCatching { temp.delete() }
        return result
    }
}

// --- Tool 10: File SHA-256 Checker ---

object FileSha256Checker {
    fun computeHex(inputStream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        BufferedInputStream(inputStream).use { stream ->
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                digest.update(
                    buf,
                    0,
                    read,
                )
            }
        }
        return digest.digest().joinToString("") { byte ->
            String.format(
                Locale.ROOT,
                "%02x",
                byte,
            )
        }
    }

    fun computeForUri(
        context: Context,
        uri: Uri,
    ): Result<String> = runCatching {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("Unable to open selected file")
        computeHex(stream)
    }

    fun matchesExpected(
        actualHex: String,
        expectedHex: String,
    ): Boolean {
        val a = actualHex.trim().lowercase(Locale.ROOT)
        val e = expectedHex.trim().lowercase(Locale.ROOT)
        return a.isNotEmpty() && e.isNotEmpty() && a == e
    }
}

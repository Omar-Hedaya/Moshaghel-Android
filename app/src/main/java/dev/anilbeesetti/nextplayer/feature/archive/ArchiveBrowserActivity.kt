package dev.anilbeesetti.nextplayer.feature.archive

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.image.ImageViewerActivity
import dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
import java.io.File
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ArchiveEntryKind {
    VIDEO,
    AUDIO,
    IMAGE,
}

data class ArchiveMediaEntry(
    val entryName: String,
    val displayName: String,
    val kind: ArchiveEntryKind,
    val sizeBytes: Long,
)

object ArchiveMediaHelper {
    private val VIDEO_EXT = setOf("mp4", "m4v", "mkv", "avi", "mov", "webm", "ts", "flv", "wmv")
    private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")

    fun isZipFileName(name: String): Boolean =
        name.substringAfterLast('.', "").equals("zip", ignoreCase = true)

    fun isUnsupportedArchive(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext == "rar" || ext == "7z"
    }

    fun classifyEntry(entryName: String): ArchiveEntryKind? {
        if (entryName.endsWith("/") || entryName.contains("__MACOSX/")) return null
        val ext = entryName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in VIDEO_EXT -> ArchiveEntryKind.VIDEO
            in AUDIO_EXT -> ArchiveEntryKind.AUDIO
            in IMAGE_EXT -> ArchiveEntryKind.IMAGE
            else -> null
        }
    }
}

/**
 * Lightweight ZIP archive media browser using Java's built-in ZipInputStream.
 * Streams only the selected entry into Download/Moshaghel/Temp/ and cleans up on exit.
 */
class ArchiveBrowserActivity : ComponentActivity() {
    private val streamedTempFiles = mutableListOf<File>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            NextPlayerTheme(
                darkTheme = true,
                highContrastDarkTheme = true,
            ) {
                ArchiveBrowserScreen(
                    onRegisterTempFile = { streamedTempFiles.add(it) },
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        streamedTempFiles.forEach { file ->
            runCatching { file.delete() }
        }
        streamedTempFiles.clear()
        super.onDestroy()
    }
}

@Composable
private fun ArchiveBrowserScreen(
    onRegisterTempFile: (File) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var archiveUri by remember { mutableStateOf<Uri?>(null) }
    var entries by remember { mutableStateOf<List<ArchiveMediaEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = uri.lastPathSegment.orEmpty()
        if (ArchiveMediaHelper.isUnsupportedArchive(name)) {
            errorText = context.getString(R.string.archive_unsupported_format)
            entries = emptyList()
            return@rememberLauncherForActivityResult
        }
        archiveUri = uri
        isLoading = true
        errorText = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val found = mutableListOf<ArchiveMediaEntry>()
                    context.contentResolver.openInputStream(uri)?.use { raw ->
                        ZipInputStream(raw).use { zis ->
                            while (true) {
                                val entry = zis.nextEntry ?: break
                                val kind = ArchiveMediaHelper.classifyEntry(entry.name)
                                if (kind != null) {
                                    found.add(
                                        ArchiveMediaEntry(
                                            entryName = entry.name,
                                            displayName = entry.name.substringAfterLast('/'),
                                            kind = kind,
                                            sizeBytes = entry.size.coerceAtLeast(0L),
                                        ),
                                    )
                                }
                                zis.closeEntry()
                            }
                        }
                    } ?: error("Cannot open archive")
                    found
                }
            }
            isLoading = false
            result.onSuccess { list ->
                entries = list
                if (list.isEmpty()) {
                    errorText = context.getString(R.string.archive_empty_media)
                }
            }.onFailure {
                errorText = context.getString(R.string.archive_unsupported_format)
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.archive_browser_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                TextButton(onClick = onClose) {
                    Text(text = stringResource(R.string.close))
                }
            }

            Button(
                onClick = { picker.launch(arrayOf("application/zip", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.archive_pick_zip))
            }

            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            }

            errorText?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(entries, key = { it.entryName }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val src = archiveUri ?: return@clickable
                                scope.launch {
                                    val tempResult = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val tempDir = MoshaghelStorageManager.ensureFolder(
                                                context,
                                                MoshaghelFolder.TEMP,
                                            )
                                            val safeName = MoshaghelStorageManager.sanitizeFileName(
                                                "arc_${item.displayName}",
                                            )
                                            val outFile = File(tempDir, safeName)
                                            context.contentResolver.openInputStream(src)?.use { raw ->
                                                ZipInputStream(raw).use { zis ->
                                                    while (true) {
                                                        val e = zis.nextEntry ?: break
                                                        if (e.name == item.entryName) {
                                                            outFile.outputStream().use { out ->
                                                                zis.copyTo(out)
                                                            }
                                                            break
                                                        }
                                                        zis.closeEntry()
                                                    }
                                                }
                                            }
                                            outFile
                                        }
                                    }
                                    tempResult.onSuccess { file ->
                                        onRegisterTempFile(file)
                                        val contentUri = runCatching {
                                            FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file,
                                            )
                                        }.getOrElse { Uri.fromFile(file) }
                                        val targetClass = if (item.kind == ArchiveEntryKind.IMAGE) {
                                            ImageViewerActivity::class.java
                                        } else {
                                            PlayerActivity::class.java
                                        }
                                        val viewIntent = Intent(
                                            Intent.ACTION_VIEW,
                                            contentUri,
                                            context,
                                            targetClass,
                                        ).addFlags(
                                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                Intent.FLAG_ACTIVITY_NEW_TASK,
                                        )
                                        runCatching { context.startActivity(viewIntent) }
                                    }.onFailure {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.archive_unsupported_format),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = item.displayName,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = item.kind.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

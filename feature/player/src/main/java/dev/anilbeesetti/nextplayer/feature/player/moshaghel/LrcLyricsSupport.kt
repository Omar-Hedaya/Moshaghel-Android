package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File

data class LrcLine(
    val timestampMs: Long,
    val text: String,
)

/**
 * Pure-JVM parser & lookup helper for synced .lrc lyric files.
 */
object LrcParser {
    private val TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(content: String): List<LrcLine> {
        val result = mutableListOf<LrcLine>()
        for (rawLine in content.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val matches = TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue
            val lyricText = TAG_REGEX.replace(trimmed, "").trim()
            if (lyricText.isEmpty()) continue
            for (m in matches) {
                val minutes = m.groupValues[1].toLongOrNull() ?: continue
                val seconds = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = minutes * 60_000L + seconds * 1_000L + millis
                result.add(LrcLine(timestampMs = totalMs, text = lyricText))
            }
        }
        return result.sortedBy { it.timestampMs }
    }

    fun activeLineIndex(
        lines: List<LrcLine>,
        positionMs: Long,
    ): Int {
        if (lines.isEmpty()) return -1
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs) {
                idx = i
            } else {
                break
            }
        }
        return idx
    }

    fun loadFromUri(
        context: Context,
        uri: Uri,
    ): List<LrcLine> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use {
            it.bufferedReader(Charsets.UTF_8).readText()
        }.orEmpty()
        parseLrc(text)
    }.getOrDefault(emptyList())

    fun findMatchingLrcInSubtitles(
        context: Context,
        audioTitleOrName: String?,
    ): File? = runCatching {
        val stem = audioTitleOrName?.substringBeforeLast('.')?.trim().orEmpty()
        if (stem.isEmpty()) return null
        val subsDir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
        val exact = File(subsDir, "$stem.lrc")
        if (exact.exists() && exact.isFile) return exact
        subsDir.listFiles()?.firstOrNull {
            it.isFile && it.extension.equals("lrc", ignoreCase = true) &&
                it.nameWithoutExtension.equals(stem, ignoreCase = true)
        }
    }.getOrNull()
}

@Composable
fun SyncedLyricsDialog(
    lines: List<LrcLine>,
    currentPositionMs: Long,
    onSeekTo: (Long) -> Unit,
    onPickLrcFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeIdx = LrcParser.activeLineIndex(lines, currentPositionMs)
    val listState = rememberLazyListState()

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && activeIdx < lines.size) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.lyrics_lrc_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (lines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.lyrics_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val isActive = index == activeIdx
                            Text(
                                text = line.text,
                                style = if (isActive) {
                                    MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSeekTo(line.timestampMs) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onPickLrcFile) {
                Text(text = stringResource(R.string.lyrics_pick_lrc))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

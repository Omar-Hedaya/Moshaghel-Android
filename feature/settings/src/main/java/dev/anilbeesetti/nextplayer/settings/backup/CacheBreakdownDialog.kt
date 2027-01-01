package dev.anilbeesetti.nextplayer.settings.backup

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import java.io.File

data class CacheCategoryUsage(
    val id: String,
    val labelRes: Int,
    val sizeBytes: Long,
    val dirs: List<File>,
)

object CacheBreakdownHelper {
    fun loadCategories(context: Context): List<CacheCategoryUsage> {
        val thumbnailDirs = listOf(
            File(
                context.cacheDir,
                "image_cache",
            ),
            File(
                context.cacheDir,
                "coil3_disk_cache",
            ),
        )
        val subtitleDirs = listOf(
            File(
                context.filesDir,
                "auto_subtitles",
            ),
            File(
                context.cacheDir,
                "asr_audio",
            ),
        )
        val updateDirs = listOf(
            File(
                context.cacheDir,
                "updates",
            ),
        )
        val modelDirs = listOf(
            File(
                context.filesDir,
                "asr_models",
            ),
        )
        return listOf(
            CacheCategoryUsage(
                id = "thumbnails",
                labelRes = R.string.cache_cat_thumbnails,
                sizeBytes = totalSize(thumbnailDirs),
                dirs = thumbnailDirs,
            ),
            CacheCategoryUsage(
                id = "subtitles",
                labelRes = R.string.cache_cat_subtitles,
                sizeBytes = totalSize(subtitleDirs),
                dirs = subtitleDirs,
            ),
            CacheCategoryUsage(
                id = "updates",
                labelRes = R.string.cache_cat_updates,
                sizeBytes = totalSize(updateDirs),
                dirs = updateDirs,
            ),
            CacheCategoryUsage(
                id = "models",
                labelRes = R.string.cache_cat_models,
                sizeBytes = totalSize(modelDirs),
                dirs = modelDirs,
            ),
        )
    }

    fun clearCategory(category: CacheCategoryUsage) {
        category.dirs.forEach { dir ->
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    private fun totalSize(dirs: List<File>): Long = dirs.sumOf { directorySize(it) }

    internal fun directorySize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { directorySize(it) } ?: 0L
    }
}

@Composable
fun CacheBreakdownDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var categories by remember {
        mutableStateOf(CacheBreakdownHelper.loadCategories(context))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.cache_breakdown_title))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categories.forEach { category ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(category.labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = Formatter.formatShortFileSize(
                                    context,
                                    category.sizeBytes,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            enabled = category.sizeBytes > 0L,
                            onClick = {
                                CacheBreakdownHelper.clearCategory(category)
                                categories = CacheBreakdownHelper.loadCategories(context)
                            },
                        ) {
                            Text(text = stringResource(R.string.delete))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

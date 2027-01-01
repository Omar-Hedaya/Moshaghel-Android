package dev.anilbeesetti.nextplayer.feature.tools

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ActiveUtilityDialog {
    DUPLICATES,
    STORAGE,
    BATCH_RENAME,
    SCRATCHPAD,
    COMPRESSOR,
    RECYCLE_BIN,
    AUTO_RULES,
    POMODORO,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsSection(
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
) {
    val context = LocalContext.current
    var activeDialog by remember { mutableStateOf<ActiveUtilityDialog?>(null) }
    var selectedPdfUri by remember { mutableStateOf<Uri?>(null) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) selectedPdfUri = uri
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.tools_section_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolChipButton(
                label = stringResource(R.string.tool_duplicates),
                onClick = { activeDialog = ActiveUtilityDialog.DUPLICATES },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_storage_analyzer),
                onClick = { activeDialog = ActiveUtilityDialog.STORAGE },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_batch_renamer),
                onClick = { activeDialog = ActiveUtilityDialog.BATCH_RENAME },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_scratchpad),
                onClick = { activeDialog = ActiveUtilityDialog.SCRATCHPAD },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_compressor),
                onClick = { activeDialog = ActiveUtilityDialog.COMPRESSOR },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_pdf_viewer),
                onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
            )
            ToolChipButton(
                label = stringResource(R.string.vault),
                onClick = onOpenVault,
            )
            ToolChipButton(
                label = stringResource(R.string.tool_recycle_bin),
                onClick = { activeDialog = ActiveUtilityDialog.RECYCLE_BIN },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_auto_rules),
                onClick = { activeDialog = ActiveUtilityDialog.AUTO_RULES },
            )
            ToolChipButton(
                label = stringResource(R.string.tool_pomodoro),
                onClick = { activeDialog = ActiveUtilityDialog.POMODORO },
            )
        }
        ToolsExtraSection()
    }

    selectedPdfUri?.let { uri ->
        OledPdfViewerDialog(
            pdfUri = uri,
            onDismiss = { selectedPdfUri = null },
        )
    }

    when (activeDialog) {
        ActiveUtilityDialog.DUPLICATES -> DuplicateFinderDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.STORAGE -> StorageAnalyzerDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.BATCH_RENAME -> BatchRenamerDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.SCRATCHPAD -> ScratchpadDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.COMPRESSOR -> VideoCompressorDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.RECYCLE_BIN -> RecycleBinConfigDialog(
            onOpenTrash = {
                activeDialog = null
                onOpenTrash()
            },
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.AUTO_RULES -> AutoFolderRulesDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveUtilityDialog.POMODORO -> PomodoroTimerDialog(
            onDismiss = { activeDialog = null },
        )

        null -> Unit
    }
}

@Composable
private fun ToolChipButton(
    label: String,
    onClick: () -> Unit,
) {
    FilledTonalButton(onClick = onClick) {
        Text(text = label)
    }
}

@Composable
private fun DuplicateFinderDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var scanning by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        groups = withContext(Dispatchers.IO) {
            DuplicateFinderHelper.scanForDuplicates(defaultMediaRootDirs())
        }
        scanning = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_duplicates)) },
        text = {
            when {
                scanning -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                groups.isEmpty() -> Text(text = stringResource(R.string.tool_duplicates_empty))
                else -> LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(
                        items = groups,
                        key = { it.hashKey },
                    ) { group ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(
                                text = "${group.files.size}× • ${
                                    Formatter.formatShortFileSize(
                                        context,
                                        group.sizeBytes,
                                    )
                                }",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            group.files.drop(1).forEach { file ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = file.name,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    IconButton(
                                        onClick = {
                                            file.delete()
                                            scope.launch {
                                                groups = withContext(Dispatchers.IO) {
                                                    DuplicateFinderHelper.scanForDuplicates(
                                                        defaultMediaRootDirs(),
                                                    )
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = NextIcons.Delete,
                                            contentDescription = stringResource(R.string.delete),
                                        )
                                    }
                                }
                            }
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

@Composable
private fun StorageAnalyzerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var stats by remember { mutableStateOf<List<FolderStorageStat>>(emptyList()) }

    LaunchedEffect(Unit) {
        stats = withContext(Dispatchers.IO) {
            StorageAnalyzerHelper.analyzeFolders(defaultMediaRootDirs())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_storage_analyzer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                    items(
                        items = stats,
                        key = { it.path },
                    ) { stat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${stat.name} (${stat.fileCount})",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = Formatter.formatShortFileSize(
                                    context,
                                    stat.sizeBytes,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val freed = StorageAnalyzerHelper.clearAppTempAndCache(context)
                        Toast.makeText(
                            context,
                            Formatter.formatShortFileSize(
                                context,
                                freed,
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Text(text = stringResource(R.string.tool_clean_temp))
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

@Composable
private fun BatchRenamerDialog(onDismiss: () -> Unit) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var replaceFrom by remember { mutableStateOf("") }
    var replaceTo by remember { mutableStateOf("") }
    var numbered by remember { mutableStateOf(true) }

    val preview = BatchRenamerHelper.previewNewName(
        originalFileName = "Lecture_01.mp4",
        index = 0,
        rule = BatchRenameRule(
            prefix = prefix,
            suffix = suffix,
            replaceFrom = replaceFrom,
            replaceTo = replaceTo,
            addNumbering = numbered,
        ),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_batch_renamer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it },
                    label = { Text(text = stringResource(R.string.tool_prefix)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = suffix,
                    onValueChange = { suffix = it },
                    label = { Text(text = stringResource(R.string.tool_suffix)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = replaceFrom,
                    onValueChange = { replaceFrom = it },
                    label = { Text(text = stringResource(R.string.tool_replace_from)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = replaceTo,
                    onValueChange = { replaceTo = it },
                    label = { Text(text = stringResource(R.string.tool_replace_to)) },
                    singleLine = true,
                )
                FilterChip(
                    selected = numbered,
                    onClick = { numbered = !numbered },
                    label = { Text(text = stringResource(R.string.tool_numbering)) },
                )
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
private fun ScratchpadDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(StudyScratchpadStore.load(context)) }
    var subject by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_scratchpad)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text(text = stringResource(R.string.tool_subject)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(text = stringResource(R.string.tool_note_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                FilledTonalButton(
                    enabled = noteText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        items = StudyScratchpadStore.add(
                            context = context,
                            subject = subject,
                            text = noteText,
                        )
                        noteText = ""
                    },
                ) {
                    Text(text = stringResource(R.string.add))
                }
                LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                    items(
                        items = items,
                        key = { it.id },
                    ) { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = item.isDone,
                                onCheckedChange = {
                                    items = StudyScratchpadStore.toggleDone(
                                        context = context,
                                        id = item.id,
                                    )
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.subject,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    textDecoration = if (item.isDone) {
                                        TextDecoration.LineThrough
                                    } else {
                                        TextDecoration.None
                                    },
                                )
                            }
                            IconButton(
                                onClick = {
                                    items = StudyScratchpadStore.delete(
                                        context = context,
                                        id = item.id,
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = NextIcons.Delete,
                                    contentDescription = stringResource(R.string.delete),
                                )
                            }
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

@Composable
private fun VideoCompressorDialog(onDismiss: () -> Unit) {
    var target by remember { mutableStateOf("720p") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_compressor)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.tool_compressor_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "720p",
                        "480p",
                    ).forEach { preset ->
                        FilterChip(
                            selected = target == preset,
                            onClick = { target = preset },
                            label = { Text(text = preset) },
                        )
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

@Composable
private fun OledPdfViewerDialog(
    pdfUri: Uri,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var invertOled by remember { mutableStateOf(true) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(
        pdfUri,
        pageIndex,
    ) {
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            val idx = pageIndex.coerceIn(
                                0,
                                renderer.pageCount - 1,
                            )
                            renderer.openPage(idx).use { page ->
                                val bmp = Bitmap.createBitmap(
                                    page.width.coerceAtLeast(1),
                                    page.height.coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888,
                                )
                                page.render(
                                    bmp,
                                    null,
                                    null,
                                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                                )
                                pageBitmap = bmp
                            }
                        }
                    }
                }
            }
        }
    }

    val invertMatrix = ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = "${stringResource(R.string.tool_pdf_viewer)} (${pageIndex + 1}/$pageCount)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pageBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (invertOled) {
                            ColorFilter.colorMatrix(invertMatrix)
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        enabled = pageIndex > 0,
                        onClick = { pageIndex-- },
                    ) {
                        Text(text = "◀")
                    }
                    FilterChip(
                        selected = invertOled,
                        onClick = { invertOled = !invertOled },
                        label = { Text(text = stringResource(R.string.tool_pdf_oled_invert)) },
                    )
                    TextButton(
                        enabled = pageIndex < pageCount - 1,
                        onClick = { pageIndex++ },
                    ) {
                        Text(text = "▶")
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

@Composable
private fun RecycleBinConfigDialog(
    onOpenTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var purgeDays by remember { mutableIntStateOf(AppLocalRecycleBin.loadPurgeDays(context)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_recycle_bin)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.tool_auto_purge_days,
                        purgeDays,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        7,
                        15,
                    ).forEach { days ->
                        FilterChip(
                            selected = purgeDays == days,
                            onClick = {
                                purgeDays = days
                                AppLocalRecycleBin.savePurgeDays(
                                    context = context,
                                    days = days,
                                )
                                AppLocalRecycleBin.purgeExpired(context)
                            },
                            label = { Text(text = "${days}d") },
                        )
                    }
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenTrash,
                ) {
                    Text(text = stringResource(R.string.trash))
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

@Composable
private fun AutoFolderRulesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var rules by remember { mutableStateOf(AutoFolderRulesStore.load(context)) }
    var keyword by remember { mutableStateOf("") }
    var targetFolder by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_auto_rules)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    label = { Text(text = stringResource(R.string.tool_rule_keyword)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = targetFolder,
                    onValueChange = { targetFolder = it },
                    label = { Text(text = stringResource(R.string.tool_rule_folder)) },
                    singleLine = true,
                )
                FilledTonalButton(
                    enabled = keyword.isNotBlank() && targetFolder.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        rules = AutoFolderRulesStore.add(
                            context = context,
                            keyword = keyword,
                            targetFolder = targetFolder,
                        )
                        keyword = ""
                        targetFolder = ""
                    },
                ) {
                    Text(text = stringResource(R.string.add))
                }
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(
                        items = rules,
                        key = { it.id },
                    ) { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${rule.keyword} → ${rule.targetFolder}",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            IconButton(
                                onClick = {
                                    rules = AutoFolderRulesStore.delete(
                                        context = context,
                                        id = rule.id,
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = NextIcons.Delete,
                                    contentDescription = stringResource(R.string.delete),
                                )
                            }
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

@Composable
private fun PomodoroTimerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var remainingSec by remember { mutableIntStateOf(25 * 60) }
    var sessionsToday by remember { mutableIntStateOf(PomodoroStore.getTodaySessions(context)) }

    LaunchedEffect(running) {
        while (running && remainingSec > 0) {
            delay(1000L)
            remainingSec--
            if (remainingSec == 0) {
                running = false
                sessionsToday = PomodoroStore.incrementTodaySession(context)
            }
        }
    }

    val mins = remainingSec / 60
    val secs = remainingSec % 60
    val formatted = String.format(
        Locale.ROOT,
        "%02d:%02d",
        mins,
        secs,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_pomodoro)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.tool_pomodoro_today,
                        sessionsToday,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            running = false
                            remainingSec = 25 * 60
                        },
                        label = { Text(text = "25m") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            running = false
                            remainingSec = 50 * 60
                        },
                        label = { Text(text = "50m") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            running = false
                            remainingSec = 5 * 60
                        },
                        label = { Text(text = "5m") },
                    )
                }
                Button(
                    onClick = { running = !running },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            if (running) R.string.capture_pause else R.string.capture_start,
                        ),
                    )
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

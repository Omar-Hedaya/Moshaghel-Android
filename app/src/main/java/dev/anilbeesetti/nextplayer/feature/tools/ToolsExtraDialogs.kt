package dev.anilbeesetti.nextplayer.feature.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Environment
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelSaveResult
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ActiveExtraToolDialog {
    DOC_SCANNER,
    QR_HELPER,
    SIZE_ESTIMATOR,
    EXAM_COUNTDOWN,
    ZIP_HELPER,
    CLIPBOARD_HISTORY,
    VOICE_MEMO,
    SHA256_CHECKER,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsExtraSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeDialog by remember { mutableStateOf<ActiveExtraToolDialog?>(null) }
    var lastSaved by remember { mutableStateOf<MoshaghelSaveResult?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            MoshaghelStorageManager.ensureAllSubfolders(context)
        }
    }

    val imagesToPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    ImagesToPdfConverter.convert(
                        context = context,
                        imageUris = uris,
                    )
                }
                val saved = res.getOrNull()
                if (saved != null) {
                    lastSaved = saved
                    Toast.makeText(
                        context,
                        context.getString(R.string.storage_saved_to, saved.relativePath),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.message ?: "Error",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    val metadataPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    MetadataStripperHelper.stripImageMetadata(
                        context = context,
                        sourceUri = uri,
                    )
                }
                val saved = res.getOrNull()
                if (saved != null) {
                    lastSaved = saved
                    Toast.makeText(
                        context,
                        context.getString(R.string.storage_saved_to, saved.relativePath),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.message ?: "Error",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    lastSaved?.let { saved ->
        AlertDialog(
            onDismissRequest = { lastSaved = null },
            containerColor = MaterialTheme.colorScheme.background,
            title = { Text(text = saved.fileName) },
            text = {
                Text(
                    text = stringResource(R.string.storage_saved_to, saved.relativePath),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        lastSaved = null
                        runCatching {
                            context.startActivity(
                                MoshaghelStorageManager.buildOpenFolderIntent(
                                    context = context,
                                    folder = saved.folder,
                                ),
                            )
                        }
                    },
                ) {
                    Text(text = stringResource(R.string.storage_open_folder))
                }
            },
            dismissButton = {
                TextButton(onClick = { lastSaved = null }) {
                    Text(text = stringResource(R.string.close))
                }
            },
        )
    }

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.DOC_SCANNER }) {
            Text(text = stringResource(R.string.tool_doc_scanner))
        }
        FilledTonalButton(onClick = { imagesToPdfPicker.launch(arrayOf("image/*")) }) {
            Text(text = stringResource(R.string.tool_images_to_pdf))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.QR_HELPER }) {
            Text(text = stringResource(R.string.tool_qr_helper))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.SIZE_ESTIMATOR }) {
            Text(text = stringResource(R.string.tool_size_estimator))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.EXAM_COUNTDOWN }) {
            Text(text = stringResource(R.string.tool_exam_countdown))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.ZIP_HELPER }) {
            Text(text = stringResource(R.string.tool_zip_helper))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.CLIPBOARD_HISTORY }) {
            Text(text = stringResource(R.string.tool_clipboard_history))
        }
        FilledTonalButton(onClick = { metadataPicker.launch(arrayOf("image/*")) }) {
            Text(text = stringResource(R.string.tool_metadata_stripper))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.VOICE_MEMO }) {
            Text(text = stringResource(R.string.tool_voice_memo))
        }
        FilledTonalButton(onClick = { activeDialog = ActiveExtraToolDialog.SHA256_CHECKER }) {
            Text(text = stringResource(R.string.tool_sha256_checker))
        }
    }

    when (activeDialog) {
        ActiveExtraToolDialog.DOC_SCANNER -> DocScannerDialog(
            onSaved = { result ->
                activeDialog = null
                lastSaved = result
            },
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.QR_HELPER -> OfflineQrDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.SIZE_ESTIMATOR -> SizeEstimatorDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.EXAM_COUNTDOWN -> ExamCountdownDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.ZIP_HELPER -> ZipHelperDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.CLIPBOARD_HISTORY -> ClipboardHistoryDialog(
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.VOICE_MEMO -> VoiceMemoDialog(
            onSaved = { result ->
                activeDialog = null
                lastSaved = result
            },
            onDismiss = { activeDialog = null },
        )

        ActiveExtraToolDialog.SHA256_CHECKER -> Sha256CheckerDialog(
            onDismiss = { activeDialog = null },
        )

        null -> Unit
    }
}

@Composable
private fun DocScannerDialog(
    onSaved: (MoshaghelSaveResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var subject by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bmp = context.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it)
                        } ?: error("Unable to open image")
                        val scanned = DocBoardScannerHelper.applyScanContrast(bmp)
                        val safeSubject = subject.trim()
                            .replace(
                                Regex("""[\\/:*?"<>|\s]+"""),
                                "_",
                            )
                            .ifBlank { "General" }
                        try {
                            MoshaghelStorageManager.writeAtomicallyWithResult(
                                context = context,
                                folder = MoshaghelFolder.DOCUMENTS,
                                desiredName = "Scan_${safeSubject}_${System.currentTimeMillis()}.png",
                                mimeType = "image/png",
                            ) { out ->
                                scanned.compress(
                                    android.graphics.Bitmap.CompressFormat.PNG,
                                    100,
                                    out,
                                )
                            }.getOrThrow()
                        } finally {
                            scanned.recycle()
                            bmp.recycle()
                        }
                    }
                }
                val saved = res.getOrNull()
                if (saved != null) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.storage_saved_to, saved.relativePath),
                        Toast.LENGTH_LONG,
                    ).show()
                    onSaved(saved)
                } else {
                    Toast.makeText(
                        context,
                        res.exceptionOrNull()?.message ?: "Error",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_doc_scanner)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text(text = stringResource(R.string.tool_subject)) },
                    singleLine = true,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { picker.launch(arrayOf("image/*")) },
                ) {
                    Text(text = stringResource(R.string.tool_doc_scanner_pick))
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
private fun OfflineQrDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var payload by remember { mutableStateOf(OfflineQrHelper.loadLastPayload(context)) }
    val matrix = remember(payload) {
        if (payload.isBlank()) null else OfflineQrHelper.generateMatrix(payload)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_qr_helper)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = payload,
                    onValueChange = {
                        payload = it
                        OfflineQrHelper.saveLastPayload(
                            context = context,
                            payload = it,
                        )
                    },
                    label = { Text(text = stringResource(R.string.tool_qr_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                matrix?.let { grid ->
                    Canvas(modifier = Modifier.size(180.dp)) {
                        drawRect(color = Color.White)
                        val cell = size.width / grid.size.toFloat()
                        for (r in grid.indices) {
                            for (c in grid[r].indices) {
                                if (grid[r][c]) {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(
                                            x = c * cell,
                                            y = r * cell,
                                        ),
                                        size = Size(
                                            width = cell,
                                            height = cell,
                                        ),
                                    )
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
private fun SizeEstimatorDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var bitrateText by remember { mutableStateOf("8") }
    var minutesText by remember { mutableStateOf("30") }
    val bitrate = bitrateText.toFloatOrNull() ?: 0f
    val minutes = minutesText.toLongOrNull() ?: 0L
    val estBytes = StorageEstimatorHelper.estimateBytes(
        bitrateMbps = bitrate,
        durationSeconds = minutes * 60L,
    )
    val freeBytes = remember {
        StorageEstimatorHelper.getAvailableBytes(
            MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.RECORDINGS),
        )
    }
    val remMins = StorageEstimatorHelper.estimateRemainingMinutes(
        freeBytes = freeBytes,
        bitrateMbps = bitrate,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_size_estimator)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = bitrateText,
                    onValueChange = { bitrateText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(text = "Mbps") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { c -> c.isDigit() } },
                    label = { Text(text = stringResource(R.string.sleep_timer_custom)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Text(
                    text = stringResource(
                        R.string.tool_size_estimated,
                        Formatter.formatShortFileSize(
                            context,
                            estBytes,
                        ),
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.tool_remaining_capacity,
                        remMins,
                    ),
                    style = MaterialTheme.typography.bodySmall,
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
private fun ExamCountdownDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(ExamCountdownStore.load(context)) }
    var title by remember { mutableStateOf("") }
    var daysText by remember { mutableStateOf("7") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_exam_countdown)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(text = stringResource(R.string.tool_exam_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { daysText = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text(text = stringResource(R.string.tool_exam_days)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                FilledTonalButton(
                    enabled = title.isNotBlank() && (daysText.toIntOrNull() ?: 0) > 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        items = ExamCountdownStore.add(
                            context = context,
                            title = title,
                            daysFromNow = daysText.toIntOrNull() ?: 1,
                        )
                        title = ""
                    },
                ) {
                    Text(text = stringResource(R.string.add))
                }
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(
                        items = items,
                        key = { it.id },
                    ) { exam ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exam.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.tool_exam_days_left,
                                        exam.daysRemaining(),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            IconButton(
                                onClick = {
                                    items = ExamCountdownStore.delete(
                                        context = context,
                                        id = exam.id,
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
private fun ZipHelperDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_zip_helper)) },
        text = {
            Text(
                text = stringResource(R.string.tool_zip_desc),
                style = MaterialTheme.typography.bodySmall,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
private fun ClipboardHistoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    var items by remember {
        val currentClip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        val updated = if (currentClip.isNotBlank()) {
            ClipboardHistoryStore.record(
                context = context,
                text = currentClip,
            )
        } else {
            ClipboardHistoryStore.load(context)
        }
        mutableStateOf(updated)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_clipboard_history)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.isEmpty()) {
                    Text(text = stringResource(R.string.tool_clipboard_empty))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(items = items) { entry ->
                            TextButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    cm?.setPrimaryClip(
                                        ClipData.newPlainText(
                                            "Moshaghel",
                                            entry,
                                        ),
                                    )
                                },
                            ) {
                                Text(
                                    text = entry,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            ClipboardHistoryStore.clear(context)
                            items = emptyList()
                        },
                    ) {
                        Text(text = stringResource(R.string.delete))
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
private fun VoiceMemoDialog(
    onSaved: (MoshaghelSaveResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var subject by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }

    val micPerm = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val res = VoiceMemoHelper.startRecording(
                context = context,
                subject = subject,
            )
            isRecording = res.isSuccess
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (isRecording) VoiceMemoHelper.stopRecording(context)
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_voice_memo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text(text = stringResource(R.string.tool_subject)) },
                    singleLine = true,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (isRecording) {
                            val res = VoiceMemoHelper.stopRecording(context)
                            isRecording = false
                            val saved = res?.getOrNull()
                            if (saved != null) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.storage_saved_to, saved.relativePath),
                                    Toast.LENGTH_LONG,
                                ).show()
                                onSaved(saved)
                            } else if (res != null && res.isFailure) {
                                Toast.makeText(
                                    context,
                                    res.exceptionOrNull()?.message ?: "Error",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } else if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            micPerm.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            val res = VoiceMemoHelper.startRecording(
                                context = context,
                                subject = subject,
                            )
                            isRecording = res.isSuccess
                        }
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isRecording) R.string.capture_stop else R.string.capture_start,
                        ),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isRecording) VoiceMemoHelper.stopRecording(context)
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

@Composable
private fun Sha256CheckerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var actualHash by remember { mutableStateOf("") }
    var expectedHash by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    FileSha256Checker.computeForUri(
                        context = context,
                        uri = uri,
                    )
                }
                actualHash = res.getOrElse { it.message ?: "Error" }
            }
        }
    }

    val matchState = if (actualHash.isNotEmpty() && expectedHash.isNotBlank()) {
        FileSha256Checker.matchesExpected(
            actualHex = actualHash,
            expectedHex = expectedHash,
        )
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.tool_sha256_checker)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                ) {
                    Text(text = stringResource(R.string.pick_file))
                }
                OutlinedTextField(
                    value = expectedHash,
                    onValueChange = { expectedHash = it },
                    label = { Text(text = "SHA-256") },
                    singleLine = true,
                )
                if (actualHash.isNotEmpty()) {
                    Text(
                        text = actualHash,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (matchState != null) {
                    Text(
                        text = stringResource(
                            if (matchState) {
                                R.string.tool_sha256_match
                            } else {
                                R.string.tool_sha256_mismatch
                            },
                        ),
                        color = if (matchState) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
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

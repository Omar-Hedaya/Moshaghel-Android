package dev.anilbeesetti.nextplayer.feature.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.core.content.ContextCompat
import dev.anilbeesetti.nextplayer.core.common.GeminiModelsClient
import dev.anilbeesetti.nextplayer.core.common.GlobalErrorBus
import dev.anilbeesetti.nextplayer.core.common.PlaybackAdvancedSettingsStore
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiAssistantScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val navBottomPadding = LocalNavigationBottomPadding.current

    var messages by remember { mutableStateOf(AiChatHistoryStore.load(context)) }
    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var pendingAttachment by remember { mutableStateOf<AiPendingAttachment?>(null) }

    val latestError by GlobalErrorBus.latestError.collectAsState()
    val openRequest by GlobalErrorBus.openAssistantRequest.collectAsState()
    val activeModel = remember { PlaybackAdvancedSettingsStore.getGeminiModel(context) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(messages.lastIndex) }
        }
    }

    val voiceUnavailableToast = stringResource(R.string.ai_voice_unavailable)
    val voiceOfflineToast = stringResource(R.string.ai_voice_offline_notice)
    val micPermissionDeniedToast = stringResource(R.string.ai_mic_permission_denied)
    val attachFailedToast = stringResource(R.string.ai_attach_failed)
    val missingKeyMessage = stringResource(R.string.gemini_api_key_missing_prompt)
    val clearedToast = stringResource(R.string.ai_chat_cleared)

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
            }
        }
    }

    fun launchVoiceInput() {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val isOnline = cm?.activeNetwork != null
        if (!isOnline) {
            Toast.makeText(context, voiceOfflineToast, Toast.LENGTH_LONG).show()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
        }
        runCatching {
            speechLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(context, voiceUnavailableToast, Toast.LENGTH_SHORT).show()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchVoiceInput()
        } else {
            Toast.makeText(context, micPermissionDeniedToast, Toast.LENGTH_SHORT).show()
        }
    }

    val attachLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AiAttachmentReader.readFromUri(context, uri)
                }
                res.onSuccess { pendingAttachment = it }
                    .onFailure {
                        Toast.makeText(
                            context,
                            it.message ?: attachFailedToast,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
            }
        }
    }

    fun sendMessage(overridePrompt: String? = null) {
        val rawPrompt = (overridePrompt ?: inputText).trim()
        val attachment = pendingAttachment
        if (rawPrompt.isEmpty() && attachment == null) return
        if (isSending) return

        val apiKey = PlaybackAdvancedSettingsStore.getGeminiApiKey(context)
        if (apiKey.isBlank()) {
            val botMsg = AiChatMessage(isUser = false, text = missingKeyMessage)
            messages = messages + botMsg
            scope.launch(Dispatchers.IO) { AiChatHistoryStore.save(context, messages) }
            return
        }

        val displayUserText = rawPrompt.ifBlank { attachment?.displayName.orEmpty() }
        val userMsg = AiChatMessage(
            isUser = true,
            text = displayUserText,
            attachmentLabel = attachment?.displayName,
        )
        val historyContext = messages.takeLast(6).joinToString("\n") { msg ->
            val role = if (msg.isUser) "User" else "Assistant"
            "$role: ${msg.text.take(600)}"
        }
        val promptForModel = buildString {
            appendLine("أنت المساعد الذكي داخل تطبيق مشغّل (Moshaghel). أجب باللغة العربية بأسلوب واضح ومنظّم، واستخدم Markdown نظيف عند الحاجة.")
            if (historyContext.isNotBlank()) {
                appendLine("سياق المحادثة السابقة:")
                appendLine(historyContext)
            }
            if (attachment != null && !attachment.isImage && !attachment.textContent.isNullOrBlank()) {
                appendLine("محتوى الملف المرفق (${attachment.displayName}):")
                appendLine(attachment.textContent)
            }
            appendLine("طلب المستخدم:")
            appendLine(displayUserText)
        }

        inputText = ""
        pendingAttachment = null
        messages = messages + userMsg
        isSending = true
        scope.launch(Dispatchers.IO) { AiChatHistoryStore.save(context, messages) }

        scope.launch {
            val modelId = PlaybackAdvancedSettingsStore.getGeminiModel(context)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    GeminiModelsClient.generateMultimodalSync(
                        apiKey = apiKey,
                        modelId = modelId,
                        prompt = promptForModel,
                        imageBase64 = attachment?.imageBase64,
                        imageMimeType = attachment?.mimeType?.takeIf { attachment.isImage },
                    ).trim().ifBlank { "لم يُرجع النموذج إجابة." }
                }
            }
            isSending = false
            val replyText = result.getOrElse { err ->
                "تعذّر الاتصال بالنموذج:\n${err.message ?: "خطأ غير معروف"}"
            }
            val aiMsg = AiChatMessage(isUser = false, text = replyText)
            messages = messages + aiMsg
            withContext(Dispatchers.IO) { AiChatHistoryStore.save(context, messages) }
        }
    }

    fun attachLatestSubtitleAndSummarize() {
        scope.launch {
            val latestSrt = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = MoshaghelStorageManager.ensureFolder(context, MoshaghelFolder.SUBTITLES)
                    dir.listFiles()
                        ?.filter { it.isFile && it.name.endsWith(".srt", ignoreCase = true) }
                        ?.maxByOrNull { it.lastModified() }
                }.getOrNull()
            }
            if (latestSrt != null) {
                val text = withContext(Dispatchers.IO) {
                    runCatching { latestSrt.readText(Charsets.UTF_8).take(16_000) }.getOrDefault("")
                }
                if (text.isNotBlank()) {
                    pendingAttachment = AiPendingAttachment(
                        displayName = latestSrt.name,
                        mimeType = "application/x-subrip",
                        isImage = false,
                        textContent = text,
                    )
                    sendMessage(context.getString(R.string.ai_chip_summarize_prompt))
                    return@launch
                }
            }
            sendMessage(context.getString(R.string.ai_chip_summarize_prompt))
        }
    }

    LaunchedEffect(openRequest, latestError) {
        val snapshot = latestError
        if (openRequest > 0L && snapshot != null && !isSending) {
            GlobalErrorBus.consumeOpenRequest()
            sendMessage(snapshot.buildAiPrompt())
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        color = Color.Black,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = navBottomPadding)
                .imePadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.ai_assistant_tab),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = activeModel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9AA0A6),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    enabled = messages.isNotEmpty() && !isSending,
                    onClick = {
                        messages = emptyList()
                        pendingAttachment = null
                        scope.launch(Dispatchers.IO) { AiChatHistoryStore.clear(context) }
                        Toast.makeText(context, clearedToast, Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.ai_clear_chat),
                        tint = Color.White,
                    )
                }
            }
            HorizontalDivider(color = Color(0xFF1F2225))

            // Messages list
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (messages.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(R.string.ai_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = stringResource(R.string.ai_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9AA0A6),
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            val align = if (msg.isUser) Alignment.CenterEnd else Alignment.CenterStart
                            val bubbleColor = if (msg.isUser) Color(0xFF1A252C) else Color(0xFF121212)
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = align,
                            ) {
                                Surface(
                                    color = bubbleColor,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.widthIn(max = 310.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        msg.attachmentLabel?.let { label ->
                                            Text(
                                                text = "📎 $label",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (msg.isUser) {
                                            Text(
                                                text = msg.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White,
                                            )
                                        } else {
                                            AiMarkdownText(markdown = msg.text)
                                        }
                                    }
                                }
                            }
                        }
                        if (isSending) {
                            item {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_thinking),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF9AA0A6),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick context chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { attachLatestSubtitleAndSummarize() },
                    label = { Text(text = stringResource(R.string.ai_chip_summarize)) },
                )
                AssistChip(
                    onClick = {
                        val snap = latestError
                        if (snap != null) {
                            sendMessage(snap.buildAiPrompt())
                        } else {
                            inputText = context.getString(R.string.ai_chip_explain_error_prompt)
                        }
                    },
                    label = { Text(text = stringResource(R.string.ai_chip_explain_error)) },
                )
                AssistChip(
                    onClick = { inputText = context.getString(R.string.ai_chip_translate_prompt) },
                    label = { Text(text = stringResource(R.string.ai_chip_translate)) },
                )
            }

            // Pending attachment chip
            pendingAttachment?.let { att ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                ) {
                    InputChip(
                        selected = true,
                        onClick = { pendingAttachment = null },
                        label = {
                            Text(
                                text = att.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.close),
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }

            // Input bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    enabled = !isSending,
                    onClick = {
                        attachLauncher.launch(
                            arrayOf("text/*", "application/json", "application/x-subrip", "image/*", "*/*"),
                        )
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = stringResource(R.string.ai_attach_file),
                        tint = Color.White,
                    )
                }
                IconButton(
                    enabled = !isSending,
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            launchVoiceInput()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.ai_voice_input),
                        tint = Color.White,
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(text = stringResource(R.string.ai_input_hint)) },
                    modifier = Modifier.weight(1f),
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF121212),
                        unfocusedContainerColor = Color(0xFF121212),
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color(0xFF2C2F33),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                )
                Spacer(modifier = Modifier.size(2.dp))
                IconButton(
                    enabled = !isSending && (inputText.isNotBlank() || pendingAttachment != null),
                    onClick = { sendMessage() },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Send,
                        contentDescription = stringResource(R.string.ai_send),
                        tint = if (inputText.isNotBlank() || pendingAttachment != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color(0xFF5F6368)
                        },
                    )
                }
            }
        }
    }
}

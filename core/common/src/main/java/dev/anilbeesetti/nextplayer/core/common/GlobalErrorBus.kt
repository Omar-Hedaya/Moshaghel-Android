package dev.anilbeesetti.nextplayer.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AiErrorSnapshot(
    val sourceScreen: String,
    val errorMessage: String,
    val extraContext: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun formatReport(): String = buildString {
        appendLine("=== Moshaghel Error Report ===")
        appendLine("Source: $sourceScreen")
        if (extraContext.isNotBlank()) {
            appendLine("Context: $extraContext")
        }
        appendLine("Error: $errorMessage")
    }.trim()

    fun buildAiPrompt(): String = buildString {
        appendLine("اشرح سبب الخطأ التالي في تطبيق مشغّل (Moshaghel) باللغة العربية باستخدام Markdown منظم، وقدّم خطوات عملية واضحة لحله:")
        appendLine("المصدر: $sourceScreen")
        if (extraContext.isNotBlank()) {
            appendLine("السياق: $extraContext")
        }
        appendLine("الخطأ:")
        appendLine(errorMessage.take(2_500))
    }.trim()
}

/**
 * Lightweight singleton bus storing the latest error snapshot across screens so
 * any error card can hand context straight to the AI Assistant ("المساعد الذكي") tab.
 */
object GlobalErrorBus {
    private val _latestError = MutableStateFlow<AiErrorSnapshot?>(null)
    val latestError: StateFlow<AiErrorSnapshot?> = _latestError.asStateFlow()

    private val _openAssistantRequest = MutableStateFlow(0L)
    val openAssistantRequest: StateFlow<Long> = _openAssistantRequest.asStateFlow()

    fun report(
        sourceScreen: String,
        errorMessage: String,
        extraContext: String = "",
        requestOpenAssistant: Boolean = false,
    ) {
        val cleanMsg = errorMessage.trim()
        if (cleanMsg.isEmpty()) return
        _latestError.value = AiErrorSnapshot(
            sourceScreen = sourceScreen,
            errorMessage = cleanMsg.take(3_000),
            extraContext = extraContext.trim().take(1_000),
        )
        if (requestOpenAssistant) {
            _openAssistantRequest.value = System.currentTimeMillis()
        }
    }

    fun requestOpenAssistantForLatest() {
        if (_latestError.value != null) {
            _openAssistantRequest.value = System.currentTimeMillis()
        }
    }

    fun consumeOpenRequest() {
        _openAssistantRequest.value = 0L
    }

    fun clear() {
        _latestError.value = null
        _openAssistantRequest.value = 0L
    }
}

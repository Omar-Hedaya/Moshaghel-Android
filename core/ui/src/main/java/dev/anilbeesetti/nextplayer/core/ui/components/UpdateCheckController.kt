package dev.anilbeesetti.nextplayer.core.ui.components

import androidx.compose.runtime.compositionLocalOf

data class UpdateCheckController(
    val isChecking: Boolean,
    val checkForUpdates: () -> Unit,
)

val LocalUpdateChecker = compositionLocalOf<UpdateCheckController?> { null }

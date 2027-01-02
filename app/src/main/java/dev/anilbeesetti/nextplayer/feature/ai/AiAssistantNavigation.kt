package dev.anilbeesetti.nextplayer.feature.ai

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
object AiAssistantRoute : NavKey

fun EntryProviderScope<NavKey>.aiAssistantEntry() {
    entry<AiAssistantRoute> {
        AiAssistantScreen()
    }
}

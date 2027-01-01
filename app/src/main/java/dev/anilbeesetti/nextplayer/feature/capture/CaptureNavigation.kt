package dev.anilbeesetti.nextplayer.feature.capture

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
object CaptureRoute : NavKey

fun EntryProviderScope<NavKey>.captureEntry(
    onPlayVideo: (String) -> Unit,
) {
    entry<CaptureRoute> {
        CaptureScreen(onPlayVideo = onPlayVideo)
    }
}

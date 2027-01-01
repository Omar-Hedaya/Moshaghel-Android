package dev.anilbeesetti.nextplayer.core.ui.components

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TabVisibility(
    val showPlaylists: Boolean = true,
    val showNetwork: Boolean = true,
    val showCapture: Boolean = true,
    val showMore: Boolean = true,
)

object TabVisibilityStore {
    private const val PREFS_NAME = "moshaghel_tab_visibility"
    private const val KEY_PLAYLISTS = "show_playlists"
    private const val KEY_NETWORK = "show_network"
    private const val KEY_CAPTURE = "show_capture"
    private const val KEY_MORE = "show_more"

    private val stateInternal = MutableStateFlow(TabVisibility())
    val state: StateFlow<TabVisibility> = stateInternal.asStateFlow()
    private var initialized = false

    fun load(context: Context): TabVisibility {
        val prefs = context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val loaded = TabVisibility(
            showPlaylists = prefs.getBoolean(
                KEY_PLAYLISTS,
                true,
            ),
            showNetwork = prefs.getBoolean(
                KEY_NETWORK,
                true,
            ),
            showCapture = prefs.getBoolean(
                KEY_CAPTURE,
                true,
            ),
            showMore = prefs.getBoolean(
                KEY_MORE,
                true,
            ),
        )
        stateInternal.value = loaded
        initialized = true
        return loaded
    }

    fun current(context: Context): TabVisibility = if (initialized) {
        stateInternal.value
    } else {
        load(context)
    }

    fun save(
        context: Context,
        visibility: TabVisibility,
    ) {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE,
        )
            .edit()
            .putBoolean(
                KEY_PLAYLISTS,
                visibility.showPlaylists,
            )
            .putBoolean(
                KEY_NETWORK,
                visibility.showNetwork,
            )
            .putBoolean(
                KEY_CAPTURE,
                visibility.showCapture,
            )
            .putBoolean(
                KEY_MORE,
                visibility.showMore,
            )
            .apply()
        stateInternal.value = visibility
        initialized = true
    }
}

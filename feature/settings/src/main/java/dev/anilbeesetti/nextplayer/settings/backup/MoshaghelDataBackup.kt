package dev.anilbeesetti.nextplayer.settings.backup

import android.content.Context
import android.net.Uri
import dev.anilbeesetti.nextplayer.core.data.repository.MediaRepository
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object MoshaghelDataBackup {
    private const val BOOKMARKS_PREFS_NAME = "moshaghel_player_bookmarks"
    private const val BACKUP_VERSION = 1

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        mediaRepository: MediaRepository,
        playlistRepository: PlaylistRepository,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject().apply {
                put(
                    "app",
                    "Moshaghel",
                )
                put(
                    "version",
                    BACKUP_VERSION,
                )
                put(
                    "exportedAt",
                    System.currentTimeMillis(),
                )
                put(
                    "bookmarks",
                    exportBookmarksJson(context),
                )
                put(
                    "history",
                    exportHistoryJson(mediaRepository),
                )
                put(
                    "playlists",
                    exportPlaylistsJson(playlistRepository),
                )
            }

            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Unable to open destination URI for writing")
        }
    }

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        mediaRepository: MediaRepository,
        playlistRepository: PlaylistRepository,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: error("Unable to read backup file")
            val root = JSONObject(raw)

            root.optJSONObject("bookmarks")?.let { bookmarksObj ->
                importBookmarksJson(
                    context = context,
                    bookmarksObj = bookmarksObj,
                )
            }
            root.optJSONArray("history")?.let { historyArray ->
                importHistoryJson(
                    mediaRepository = mediaRepository,
                    historyArray = historyArray,
                )
            }
            root.optJSONArray("playlists")?.let { playlistsArray ->
                importPlaylistsJson(
                    playlistRepository = playlistRepository,
                    playlistsArray = playlistsArray,
                )
            }
            Unit
        }
    }

    private fun exportBookmarksJson(context: Context): JSONObject {
        val prefs = context.getSharedPreferences(
            BOOKMARKS_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val obj = JSONObject()
        prefs.all.forEach { (key, value) ->
            val raw = value as? String ?: return@forEach
            runCatching {
                obj.put(
                    key,
                    JSONArray(raw),
                )
            }
        }
        return obj
    }

    private suspend fun exportHistoryJson(mediaRepository: MediaRepository): JSONArray {
        val history = mediaRepository.observePlaybackHistory().first()
        return JSONArray().apply {
            history.forEach { video ->
                put(
                    JSONObject().apply {
                        put(
                            "uri",
                            video.uriString,
                        )
                        put(
                            "positionMs",
                            video.playbackPosition,
                        )
                        put(
                            "lastPlayedTime",
                            video.lastPlayedTime ?: 0L,
                        )
                        put(
                            "duration",
                            video.duration,
                        )
                    },
                )
            }
        }
    }

    private suspend fun exportPlaylistsJson(playlistRepository: PlaylistRepository): JSONArray {
        val summaries = playlistRepository.observePlaylists().first()
        return JSONArray().apply {
            summaries.forEach { summary ->
                val record = playlistRepository.getPlaylist(summary.id) ?: return@forEach
                val urisArray = JSONArray().apply {
                    record.items.forEach { item -> put(item.uriString) }
                }
                put(
                    JSONObject().apply {
                        put(
                            "name",
                            record.name,
                        )
                        put(
                            "videoUris",
                            urisArray,
                        )
                    },
                )
            }
        }
    }

    private fun importBookmarksJson(
        context: Context,
        bookmarksObj: JSONObject,
    ) {
        val editor = context.getSharedPreferences(
            BOOKMARKS_PREFS_NAME,
            Context.MODE_PRIVATE,
        ).edit()
        val keys = bookmarksObj.keys()
        while (keys.hasNext()) {
            val mediaKey = keys.next()
            val array = bookmarksObj.optJSONArray(mediaKey) ?: continue
            editor.putString(
                mediaKey,
                array.toString(),
            )
        }
        editor.apply()
    }

    private suspend fun importHistoryJson(
        mediaRepository: MediaRepository,
        historyArray: JSONArray,
    ) {
        for (i in 0 until historyArray.length()) {
            val obj = historyArray.optJSONObject(i) ?: continue
            val uri = obj.optString("uri").takeIf { it.isNotBlank() } ?: continue
            val positionMs = obj.optLong(
                "positionMs",
                0L,
            )
            val lastPlayedTime = obj.optLong(
                "lastPlayedTime",
                0L,
            )
            val duration = obj.optLong(
                "duration",
                0L,
            ).takeIf { it > 0L }
            runCatching {
                mediaRepository.updateMediumPosition(
                    uri = uri,
                    position = positionMs,
                )
                if (lastPlayedTime > 0L) {
                    mediaRepository.updateMediumLastPlayedTime(
                        uri = uri,
                        lastPlayedTime = lastPlayedTime,
                        duration = duration,
                    )
                }
            }
        }
    }

    private suspend fun importPlaylistsJson(
        playlistRepository: PlaylistRepository,
        playlistsArray: JSONArray,
    ) {
        for (i in 0 until playlistsArray.length()) {
            val obj = playlistsArray.optJSONObject(i) ?: continue
            val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
            val urisArray = obj.optJSONArray("videoUris") ?: JSONArray()
            val uris = buildList {
                for (j in 0 until urisArray.length()) {
                    val uri = urisArray.optString(j)
                    if (uri.isNotBlank()) add(uri)
                }
            }
            runCatching {
                playlistRepository.create(
                    name = name,
                    videoUris = uris,
                )
            }
        }
    }
}

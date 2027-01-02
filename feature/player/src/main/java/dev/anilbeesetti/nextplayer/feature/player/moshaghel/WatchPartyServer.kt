package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.common.SkipIntroOutroConfig
import dev.anilbeesetti.nextplayer.core.ui.R
import fi.iki.elonen.NanoHTTPD
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random
import org.json.JSONObject

data class WatchPartyState(
    val roomCode: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val updatedAtMs: Long,
) {
    fun toJson(): String = JSONObject().apply {
        put("roomCode", roomCode)
        put("isPlaying", isPlaying)
        put("positionMs", positionMs)
        put("updatedAtMs", updatedAtMs)
    }.toString()

    companion object {
        fun parseJson(raw: String): WatchPartyState? = runCatching {
            val obj = JSONObject(raw)
            WatchPartyState(
                roomCode = obj.getString("roomCode"),
                isPlaying = obj.getBoolean("isPlaying"),
                positionMs = obj.getLong("positionMs"),
                updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            )
        }.getOrNull()
    }
}

/**
 * Lightweight on-demand LAN Watch Party host server using existing NanoHTTPD.
 * Synchronizes Play, Pause, and Seek timestamps across devices on the same Wi-Fi.
 */
class WatchPartyServer(
    val roomCode: String = generateRoomCode(),
    private val getPlaybackState: () -> Pair<Boolean, Long>,
    private val onRemoteCommand: (isPlaying: Boolean?, seekPosMs: Long?) -> Unit,
    port: Int = 8091,
) : NanoHTTPD(port) {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val providedCode = session.parameters["code"]?.firstOrNull().orEmpty()
        return try {
            when {
                uri == "/party/state" -> {
                    if (providedCode != roomCode) {
                        return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "invalid code")
                    }
                    val (playing, pos) = getPlaybackState()
                    val payload = WatchPartyState(
                        roomCode = roomCode,
                        isPlaying = playing,
                        positionMs = pos,
                        updatedAtMs = System.currentTimeMillis(),
                    ).toJson()
                    newFixedLengthResponse(Response.Status.OK, "application/json", payload)
                }

                uri == "/party/control" && session.method == Method.POST -> {
                    if (providedCode != roomCode) {
                        return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "invalid code")
                    }
                    val action = session.parameters["action"]?.firstOrNull()
                    val posMs = session.parameters["posMs"]?.firstOrNull()?.toLongOrNull()
                    mainHandler.post {
                        when (action) {
                            "play" -> onRemoteCommand(true, posMs)
                            "pause" -> onRemoteCommand(false, posMs)
                            "seek" -> onRemoteCommand(null, posMs)
                        }
                    }
                    newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
                }

                else -> newFixedLengthResponse(
                    Response.Status.OK,
                    "text/plain; charset=utf-8",
                    "Moshaghel Watch Party Room: $roomCode",
                )
            }
        } catch (t: Throwable) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", t.message ?: "error")
        }
    }

    companion object {
        fun generateRoomCode(): String = Random.nextInt(1000, 9999).toString()

        fun fetchState(
            hostUrl: String,
            roomCode: String,
        ): WatchPartyState? = runCatching {
            val base = hostUrl.trim().trimEnd('/')
            val conn = URL("$base/party/state?code=$roomCode").openConnection() as HttpURLConnection
            conn.connectTimeout = 2500
            conn.readTimeout = 2500
            try {
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    WatchPartyState.parseJson(body)
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}

@Composable
fun WatchPartyDialog(
    hostUrl: String?,
    roomCode: String?,
    isJoined: Boolean,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onJoinRoom: (url: String, code: String) -> Unit,
    onLeaveRoom: () -> Unit,
    onDismiss: () -> Unit,
) {
    var joinUrl by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.watch_party_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hostUrl != null && roomCode != null) {
                    Text(
                        text = stringResource(R.string.watch_party_host_active),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "\u200E$hostUrl\u200E",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${stringResource(R.string.watch_party_code)}: \u200E$roomCode\u200E",
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(onClick = onStopHost, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.watch_party_stop))
                    }
                } else if (isJoined) {
                    Text(text = stringResource(R.string.watch_party_joined))
                    OutlinedButton(onClick = onLeaveRoom, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.watch_party_stop))
                    }
                } else {
                    Button(onClick = onStartHost, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.watch_party_host_start))
                    }
                    OutlinedTextField(
                        value = joinUrl,
                        onValueChange = { joinUrl = it },
                        label = { Text(text = stringResource(R.string.watch_party_host_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { joinCode = it },
                        label = { Text(text = stringResource(R.string.watch_party_code)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { onJoinRoom(joinUrl, joinCode) },
                        enabled = joinUrl.isNotBlank() && joinCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.watch_party_join))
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
fun SkipIntroOutroDialog(
    initial: SkipIntroOutroConfig,
    onSave: (SkipIntroOutroConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var config by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.skip_intro_outro_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${stringResource(R.string.skip_intro_label)}: \u200E${config.introSeconds}s\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = config.introSeconds.toFloat(),
                    onValueChange = { config = config.copy(introSeconds = it.toInt()).clamped() },
                    valueRange = 0f..180f,
                )
                Text(
                    text = "${stringResource(R.string.skip_outro_label)}: \u200E${config.outroSeconds}s\u200E",
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = config.outroSeconds.toFloat(),
                    onValueChange = { config = config.copy(outroSeconds = it.toInt()).clamped() },
                    valueRange = 0f..180f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = config.autoSkip,
                        onClick = { config = config.copy(autoSkip = !config.autoSkip) },
                        label = { Text(text = stringResource(R.string.skip_intro_auto)) },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(config.clamped())
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

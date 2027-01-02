package dev.anilbeesetti.nextplayer.feature.player.moshaghel

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelFolder
import dev.anilbeesetti.nextplayer.core.common.storage.MoshaghelStorageManager
import dev.anilbeesetti.nextplayer.core.ui.R
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Lightweight, user-triggered embedded HTTP remote control server (NanoHTTPD).
 * Only runs while explicitly enabled; serves a minimal dark RTL remote page
 * with Play/Pause, Seek, Volume controls, and LAN file upload into Download/Moshaghel/.
 */
class WifiRemoteServer(
    private val context: Context,
    private val onPlayPause: () -> Unit,
    private val onSeekDeltaMs: (Long) -> Unit,
    private val onVolumeDelta: (Float) -> Unit,
    port: Int = 8080,
) : NanoHTTPD(port) {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val method = session.method
        return try {
            when {
                method == Method.GET && uri == "/" -> newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    REMOTE_HTML,
                )

                method == Method.POST && uri == "/api/playpause" -> {
                    mainHandler.post { runCatching { onPlayPause() } }
                    newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
                }

                method == Method.POST && uri == "/api/seek" -> {
                    val delta = session.parameters["deltaMs"]?.firstOrNull()?.toLongOrNull() ?: 0L
                    mainHandler.post { runCatching { onSeekDeltaMs(delta) } }
                    newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
                }

                method == Method.POST && uri == "/api/volume" -> {
                    val delta = session.parameters["delta"]?.firstOrNull()?.toFloatOrNull() ?: 0f
                    mainHandler.post { runCatching { onVolumeDelta(delta) } }
                    newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
                }

                method == Method.POST && uri == "/upload" -> handleUpload(session)

                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "not found")
            }
        } catch (t: Throwable) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "text/plain",
                t.message ?: "error",
            )
        }
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        session.parseBody(files)
        val tmpPath = files["file"] ?: return newFixedLengthResponse(
            Response.Status.BAD_REQUEST,
            "text/plain",
            "missing file",
        )
        val originalName = session.parameters["file"]?.firstOrNull()
            ?.substringAfterLast('/')
            ?.ifBlank { "upload_${System.currentTimeMillis()}" }
            ?: "upload_${System.currentTimeMillis()}"
        val tmpFile = File(tmpPath)
        val targetFolder = resolveUploadFolder(originalName)
        val saved = MoshaghelStorageManager.writeAtomicallyWithResult(
            context = context,
            folder = targetFolder,
            desiredName = originalName,
            mimeType = "application/octet-stream",
        ) { out ->
            tmpFile.inputStream().use { it.copyTo(out) }
        }
        return if (saved.isSuccess) {
            val path = saved.getOrThrow().let {
                MoshaghelStorageManager.displaySavedPath(it.folder, it.fileName)
            }
            newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "Saved: $path")
        } else {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "save failed")
        }
    }

    companion object {
        fun resolveUploadFolder(fileName: String): MoshaghelFolder {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "srt", "vtt", "ass", "ssa" -> MoshaghelFolder.SUBTITLES
                "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav" -> MoshaghelFolder.AUDIO
                "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif" -> MoshaghelFolder.SCREENSHOTS
                "mp4", "mkv", "avi", "mov", "webm", "m4v", "ts" -> MoshaghelFolder.RECORDINGS
                else -> MoshaghelFolder.DOCUMENTS
            }
        }

        fun findLocalIpAddress(): String = runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching "127.0.0.1"
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return@runCatching addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")

        fun createForPlayer(
            context: Context,
            player: Player,
            port: Int = 8080,
        ): WifiRemoteServer = WifiRemoteServer(
            context = context.applicationContext,
            onPlayPause = {
                if (player.isPlaying) player.pause() else player.play()
            },
            onSeekDeltaMs = { delta ->
                if (player.isCurrentMediaItemSeekable) {
                    val target = (player.currentPosition + delta)
                        .coerceIn(0L, player.duration.coerceAtLeast(0L))
                    player.seekTo(target)
                }
            },
            onVolumeDelta = { delta ->
                player.volume = (player.volume + delta).coerceIn(0f, 1f)
            },
            port = port,
        )

        private val REMOTE_HTML = """
            <!doctype html>
            <html dir="rtl" lang="ar">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>مشغّل — تحكم عن بُعد</title>
            <style>
            body{background:#000;color:#fff;font-family:sans-serif;text-align:center;padding:24px}
            button{background:#161618;color:#fff;border:1px solid #2dd4bf;border-radius:14px;padding:14px 20px;margin:6px;font-size:16px}
            form{margin-top:24px;padding:16px;border:1px solid #333;border-radius:14px}
            </style>
            </head>
            <body>
            <h2>تحكم عن بُعد — مشغّل</h2>
            <div>
            <button onclick="fetch('/api/seek?deltaMs=-10000',{method:'POST'})">-10ث</button>
            <button onclick="fetch('/api/playpause',{method:'POST'})">تشغيل / إيقاف</button>
            <button onclick="fetch('/api/seek?deltaMs=10000',{method:'POST'})">+10ث</button>
            </div>
            <div>
            <button onclick="fetch('/api/volume?delta=-0.1',{method:'POST'})">صوت -</button>
            <button onclick="fetch('/api/volume?delta=0.1',{method:'POST'})">صوت +</button>
            </div>
            <form action="/upload" method="post" enctype="multipart/form-data">
            <p>رفع ملف إلى Download/Moshaghel</p>
            <input type="file" name="file" required/>
            <br/><button type="submit">رفع</button>
            </form>
            </body>
            </html>
        """.trimIndent()
    }
}

@Composable
fun WifiRemoteDialog(
    serverUrl: String?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.background,
        title = { Text(text = stringResource(R.string.wifi_remote_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (serverUrl != null) {
                        stringResource(R.string.wifi_remote_running_desc)
                    } else {
                        stringResource(R.string.wifi_remote_idle_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (serverUrl != null) {
                    Text(
                        text = "\u200E$serverUrl\u200E",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            if (serverUrl != null) {
                Button(onClick = onStop) {
                    Text(text = stringResource(R.string.wifi_remote_stop))
                }
            } else {
                Button(onClick = onStart) {
                    Text(text = stringResource(R.string.wifi_remote_start))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.close))
            }
        },
    )
}

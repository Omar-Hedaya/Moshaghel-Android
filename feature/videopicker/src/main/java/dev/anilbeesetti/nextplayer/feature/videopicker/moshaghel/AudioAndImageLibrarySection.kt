package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.composables.PermissionMissingView
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MediaTypeFilterChipsRow(
    selected: MediaTypeFilter,
    onSelect: (MediaTypeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        MediaTypeFilter.ALL to R.string.media_type_all,
        MediaTypeFilter.VIDEO to R.string.media_type_video,
        MediaTypeFilter.AUDIO to R.string.media_type_audio,
        MediaTypeFilter.IMAGE to R.string.media_type_images,
    )
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { (filter, labelRes) ->
            item(key = "media_type_${filter.name}") {
                FilterChip(
                    selected = selected == filter,
                    onClick = { onSelect(filter) },
                    label = { Text(text = stringResource(labelRes)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
internal fun AudioLibraryPane(
    folderPath: String?,
    contentPadding: PaddingValues,
    onPlayAudio: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val audioPermState = rememberPermissionState(permission = audioStoragePermission)
    var audioItems by remember { mutableStateOf<List<AudioMediaItem>?>(null) }

    if (!audioPermState.status.isGranted) {
        PermissionMissingView(
            isGranted = false,
            showRationale = audioPermState.status.shouldShowRationale,
            permission = audioPermState.permission,
            launchPermissionRequest = { audioPermState.launchPermissionRequest() },
        ) {}
        return
    }

    LaunchedEffect(folderPath, audioPermState.status.isGranted) {
        audioItems = withContext(Dispatchers.IO) {
            MediaLibraryCatalog.scanAudioItems(
                context = context,
                folderPath = folderPath,
            )
        }
    }

    val list = audioItems
    when {
        list == null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        list.isEmpty() -> Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Audio,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.media_audio_empty),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            itemsIndexed(
                items = list,
                key = { _, item -> "audio_${item.id}" },
            ) { index, item ->
                AudioRowItem(
                    item = item,
                    onClick = {
                        val queue = ArrayList(list.drop(index).map { it.uri } + list.take(index).map { it.uri })
                        val launched = runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, item.uri).apply {
                                setClassName(
                                    context.packageName,
                                    "dev.anilbeesetti.nextplayer.feature.player.PlayerActivity",
                                )
                                putExtra("video_list_is_explicit", true)
                                putParcelableArrayListExtra("video_list", queue)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(intent)
                        }.isSuccess
                        if (!launched) {
                            onPlayAudio(item.uri)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AudioRowItem(
    item: AudioMediaItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val subtitleParts = buildList {
        item.artist?.let { add(it) }
        if (item.folderName.isNotBlank()) add(item.folderName)
        add(Formatter.formatShortFileSize(context, item.sizeBytes))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = NextIcons.Audio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (item.extension.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = item.extension.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (item.durationMs > 0L) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "\u200E${MediaLibraryCatalog.formatDurationMs(item.durationMs)}\u200E",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
internal fun ImageLibraryPane(
    folderPath: String?,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val imagePermState = rememberPermissionState(permission = imageStoragePermission)
    var imageItems by remember { mutableStateOf<List<ImageMediaItem>?>(null) }

    if (!imagePermState.status.isGranted) {
        PermissionMissingView(
            isGranted = false,
            showRationale = imagePermState.status.shouldShowRationale,
            permission = imagePermState.permission,
            launchPermissionRequest = { imagePermState.launchPermissionRequest() },
        ) {}
        return
    }

    LaunchedEffect(folderPath, imagePermState.status.isGranted) {
        imageItems = withContext(Dispatchers.IO) {
            MediaLibraryCatalog.scanImageItems(
                context = context,
                folderPath = folderPath,
            )
        }
    }

    val list = imageItems
    when {
        list == null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        list.isEmpty() -> Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = NextIcons.Image,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.media_images_empty),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            itemsIndexed(
                items = list,
                key = { _, item -> "img_${item.id}" },
            ) { index, item ->
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable {
                            val folderUris = ArrayList(
                                list.filter { it.folderPath == item.folderPath }.map { it.uri },
                            )
                            val initialIdx = folderUris.indexOf(item.uri).coerceAtLeast(0)
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, item.uri).apply {
                                    setClassName(
                                        context.packageName,
                                        "dev.anilbeesetti.nextplayer.feature.image.ImageViewerActivity",
                                    )
                                    putParcelableArrayListExtra("extra_image_uris", folderUris)
                                    putExtra("extra_initial_index", initialIdx)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(intent)
                            }
                        },
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(item.uri)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (item.extension in setOf("gif", "heic", "heif", "avif")) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = item.extension.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

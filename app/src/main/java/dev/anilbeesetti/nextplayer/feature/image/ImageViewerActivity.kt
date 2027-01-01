package dev.anilbeesetti.nextplayer.feature.image

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.format.Formatter
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.anilbeesetti.nextplayer.core.common.ZoomPreferencesStore
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class ImageViewerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val initialUri: Uri? = intent?.data
        val listExtras: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableArrayListExtra(EXTRA_IMAGE_URIS, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableArrayListExtra(EXTRA_IMAGE_URIS)
        }.orEmpty()

        val uris: List<Uri> = when {
            listExtras.isNotEmpty() -> listExtras
            initialUri != null -> listOf(initialUri)
            else -> emptyList()
        }
        val startIndex = intent?.getIntExtra(EXTRA_INITIAL_INDEX, 0)
            ?.coerceIn(0, (uris.size - 1).coerceAtLeast(0))
            ?: 0

        if (uris.isEmpty()) {
            finish()
            return
        }

        setContent {
            NextPlayerTheme(
                darkTheme = true,
                highContrastDarkTheme = true,
            ) {
                ImageViewerScreen(
                    uris = uris,
                    initialIndex = startIndex,
                    onClose = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_IMAGE_URIS = "extra_image_uris"
        const val EXTRA_INITIAL_INDEX = "extra_initial_index"
    }
}

private data class ImageFileInfo(
    val displayName: String,
    val path: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)

@Composable
private fun ImageViewerScreen(
    uris: List<Uri>,
    initialIndex: Int,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { uris.size },
    )
    var showChrome by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var slideshowActive by remember { mutableStateOf(false) }
    var slideshowIntervalSec by remember { mutableIntStateOf(5) }
    var showSlideshowDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var infoData by remember { mutableStateOf<ImageFileInfo?>(null) }

    val activeUri = uris.getOrNull(pagerState.currentPage) ?: uris.first()

    LaunchedEffect(showChrome) {
        val window = (context as? ComponentActivity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (showChrome) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(slideshowActive, slideshowIntervalSec, uris.size) {
        if (!slideshowActive || uris.size <= 1) return@LaunchedEffect
        while (slideshowActive) {
            delay(slideshowIntervalSec * 1000L)
            if (slideshowActive && !currentPageZoomed) {
                val next = (pagerState.currentPage + 1) % uris.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    LaunchedEffect(activeUri, showInfoDialog) {
        if (!showInfoDialog) return@LaunchedEffect
        infoData = withContext(Dispatchers.IO) {
            loadImageInfo(context, activeUri)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = !currentPageZoomed,
                key = { index -> "${uris[index]}_$index" },
            ) { page ->
                val uri = uris[page]
                ZoomableImagePage(
                    uri = uri,
                    onTap = { showChrome = !showChrome },
                    onZoomChanged = { zoomed ->
                        if (page == pagerState.currentPage) {
                            currentPageZoomed = zoomed
                        }
                    },
                )
            }

            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = NextIcons.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_up),
                            tint = Color.White,
                        )
                    }
                    Text(
                        text = "\u200E${pagerState.currentPage + 1} / ${uris.size}\u200E",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uris.size > 1) {
                        IconButton(
                            onClick = {
                                if (slideshowActive) {
                                    slideshowActive = false
                                } else {
                                    showSlideshowDialog = true
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (slideshowActive) NextIcons.Close else NextIcons.Timer,
                                contentDescription = stringResource(R.string.image_viewer_slideshow),
                                tint = if (slideshowActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.White
                                },
                            )
                        }
                    }
                    IconButton(onClick = { showInfoDialog = true }) {
                        Icon(
                            imageVector = NextIcons.Info,
                            contentDescription = stringResource(R.string.image_viewer_info),
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "image/*"
                                putExtra(Intent.EXTRA_STREAM, activeUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(shareIntent, null),
                                )
                            }
                        },
                    ) {
                        Icon(
                            imageVector = NextIcons.Share,
                            contentDescription = stringResource(R.string.share),
                            tint = Color.White,
                        )
                    }
                }
            }

            if (slideshowActive && showChrome) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.image_viewer_slideshow_running,
                            slideshowIntervalSec,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    TextButton(onClick = { slideshowActive = false }) {
                        Text(text = stringResource(R.string.cancel))
                    }
                }
            }
        }
    }

    if (showSlideshowDialog) {
        AlertDialog(
            onDismissRequest = { showSlideshowDialog = false },
            containerColor = Color.Black,
            title = { Text(text = stringResource(R.string.image_viewer_slideshow)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = stringResource(R.string.image_viewer_slideshow_interval))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 10).forEach { seconds ->
                            FilterChip(
                                selected = slideshowIntervalSec == seconds,
                                onClick = { slideshowIntervalSec = seconds },
                                label = { Text(text = "\u200E${seconds}s\u200E") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSlideshowDialog = false
                        slideshowActive = true
                    },
                ) {
                    Text(text = stringResource(R.string.play))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSlideshowDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showInfoDialog) {
        val info = infoData
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            containerColor = Color.Black,
            title = { Text(text = stringResource(R.string.image_viewer_info)) },
            text = {
                if (info == null) {
                    Text(text = "…")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = info.displayName,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (info.width > 0 && info.height > 0) {
                            Text(
                                text = stringResource(
                                    R.string.image_viewer_dimensions,
                                    info.width,
                                    info.height,
                                ),
                            )
                        }
                        if (info.sizeBytes > 0L) {
                            Text(
                                text = stringResource(
                                    R.string.image_viewer_size,
                                    Formatter.formatShortFileSize(context, info.sizeBytes),
                                ),
                            )
                        }
                        if (info.mimeType.isNotBlank()) {
                            Text(text = info.mimeType)
                        }
                        if (info.path.isNotBlank()) {
                            Text(
                                text = info.path,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text(text = stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun ZoomableImagePage(
    uri: Uri,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val maxZoom = remember { ZoomPreferencesStore.loadMaxZoom(context) }
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showZoomBadge by remember(uri) { mutableStateOf(false) }
    val isGif = remember(uri) {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        mime.equals("image/gif", ignoreCase = true) ||
            uri.toString().substringBefore('?').endsWith(".gif", ignoreCase = true)
    }

    LaunchedEffect(scale) {
        onZoomChanged(scale > ZoomPreferencesStore.RESET_VISIBILITY_THRESHOLD)
        if (scale > 1.01f) {
            showZoomBadge = true
            delay(900L)
            showZoomBadge = false
        } else {
            showZoomBadge = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            )
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > ZoomPreferencesStore.RESET_VISIBILITY_THRESHOLD) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f.coerceAtMost(maxZoom)
                        }
                    },
                )
            }
            .pointerInput(uri, containerSize, maxZoom) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, maxZoom)
                    val (clampedX, clampedY) = ZoomPreferencesStore.clampPanOffset(
                        offsetX = offset.x + pan.x,
                        offsetY = offset.y + pan.y,
                        scale = nextScale,
                        containerWidth = containerSize.width.toFloat(),
                        containerHeight = containerSize.height.toFloat(),
                    )
                    scale = nextScale
                    offset = Offset(x = clampedX, y = clampedY)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val imageModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }

        if (isGif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            AnimatedGifView(
                uri = uri,
                modifier = imageModifier,
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(uri)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = imageModifier,
            )
        }

        AnimatedVisibility(
            visible = showZoomBadge,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.65f),
            ) {
                Text(
                    text = "\u200E${(scale * 100).toInt()}%\u200E",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = scale > ZoomPreferencesStore.RESET_VISIBILITY_THRESHOLD,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.clickable {
                    scale = 1f
                    offset = Offset.Zero
                },
            ) {
                Text(
                    text = stringResource(R.string.zoom_reset_pill),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AnimatedGifView(
    uri: Uri,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        },
        update = { imageView ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && imageView.tag != uri) {
                imageView.tag = uri
                runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val drawable = ImageDecoder.decodeDrawable(source)
                    imageView.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        drawable.start()
                    }
                }.onFailure {
                    imageView.setImageURI(uri)
                }
            }
        },
        modifier = modifier,
    )
}

private fun loadImageInfo(
    context: android.content.Context,
    uri: Uri,
): ImageFileInfo {
    var name = uri.lastPathSegment.orEmpty()
    var path = uri.path.orEmpty()
    var mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
    var width = 0
    var height = 0
    var sizeBytes = 0L

    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.MediaColumns.SIZE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val pIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val mIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val wIdx = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val hIdx = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val sIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                if (nIdx >= 0) name = cursor.getString(nIdx) ?: name
                if (pIdx >= 0) path = cursor.getString(pIdx) ?: path
                if (mIdx >= 0) mime = cursor.getString(mIdx) ?: mime
                if (wIdx >= 0) width = cursor.getInt(wIdx)
                if (hIdx >= 0) height = cursor.getInt(hIdx)
                if (sIdx >= 0) sizeBytes = cursor.getLong(sIdx)
            }
        }
    }

    if (width <= 0 || height <= 0) {
        runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                width = opts.outWidth
                height = opts.outHeight
            }
        }
    }

    return ImageFileInfo(
        displayName = name.ifBlank { "Image" },
        path = path,
        mimeType = mime,
        width = width,
        height = height,
        sizeBytes = sizeBytes,
    )
}

package dev.anilbeesetti.nextplayer.feature.videopicker.screens.mediapicker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.common.storagePermission
import dev.anilbeesetti.nextplayer.core.domain.MediaHolder
import dev.anilbeesetti.nextplayer.core.model.ApplicationPreferences
import dev.anilbeesetti.nextplayer.core.model.Folder
import dev.anilbeesetti.nextplayer.core.model.MediaLayoutMode
import dev.anilbeesetti.nextplayer.core.model.MediaViewMode
import dev.anilbeesetti.nextplayer.core.model.Video
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.base.DataState
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelBottomBarVisible
import dev.anilbeesetti.nextplayer.core.ui.components.BindTopLevelFab
import dev.anilbeesetti.nextplayer.core.ui.components.LocalNavigationBottomPadding
import dev.anilbeesetti.nextplayer.core.ui.components.LocalUpdateChecker
import dev.anilbeesetti.nextplayer.core.ui.components.NextTopAppBar
import dev.anilbeesetti.nextplayer.core.ui.components.TextIconToggleButton
import dev.anilbeesetti.nextplayer.core.ui.components.TopLevelFabKey
import dev.anilbeesetti.nextplayer.core.ui.components.rememberRestorableFocusState
import dev.anilbeesetti.nextplayer.core.ui.components.tvFocusRing
import dev.anilbeesetti.nextplayer.core.ui.composables.PermissionMissingView
import dev.anilbeesetti.nextplayer.core.ui.designsystem.NextIcons
import dev.anilbeesetti.nextplayer.core.ui.extensions.copy
import dev.anilbeesetti.nextplayer.core.ui.preview.DayNightPreview
import dev.anilbeesetti.nextplayer.core.ui.preview.VideoPickerPreviewParameterProvider
import dev.anilbeesetti.nextplayer.core.ui.theme.NextPlayerTheme
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.CenterCircularProgressBar
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.MediaView
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.NoVideosFound
import dev.anilbeesetti.nextplayer.feature.videopicker.composables.QuickSettingsDialog
import dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel.AudioLibraryPane
import dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel.ImageLibraryPane
import dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel.MediaTypeFilter
import dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel.MediaTypeFilterChipsRow
import dev.anilbeesetti.nextplayer.feature.videopicker.state.SelectionItem
import dev.anilbeesetti.nextplayer.feature.videopicker.state.rememberSelectionManager
import dev.anilbeesetti.nextplayer.feature.videopicker.state.toSelectedFolder
import dev.anilbeesetti.nextplayer.feature.videopicker.state.toSelectedVideo
import kotlinx.coroutines.delay

@Composable
fun MediaPickerScreen(viewModel: MediaPickerViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    MediaPickerScreenContent(
        state = state,
        onAction = viewModel::onAction,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalPermissionsApi::class,
)
@Composable
internal fun MediaPickerScreenContent(
    state: MediaPickerUiState,
    onAction: (MediaPickerAction) -> Unit = {},
) {
    val selectionManager = rememberSelectionManager()
    val context = LocalContext.current
    val isTv = remember { context.isTelevision }
    val focusState = rememberRestorableFocusState()
    val hasMedia = (state.mediaDataState as? DataState.Success)?.value
        ?.let { it.folders.isNotEmpty() || it.videos.isNotEmpty() } == true
    val navigationBottomPadding = LocalNavigationBottomPadding.current

    // Re-enter the content region so its previously focused item is restored.
    val topBarDownModifier = if (isTv && hasMedia) {
        Modifier.focusProperties { down = focusState.requester }
    } else {
        Modifier
    }
    val permissionState = rememberPermissionState(permission = storagePermission)
    var wasPermissionGranted by remember { mutableStateOf(permissionState.status.isGranted) }

    LaunchedEffect(permissionState.status.isGranted) {
        val isPermissionGranted = permissionState.status.isGranted
        if (isPermissionGranted && !wasPermissionGranted) {
            onAction(MediaPickerAction.OnPermissionAccepted)
        }
        wasPermissionGranted = isPermissionGranted
    }
    val lazyGridState = rememberLazyGridState()
    val selectVideoFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri -> uri?.let { onAction(MediaPickerAction.OnPlayVideo(uri = it)) } },
    )

    var showQuickSettingsDialog by rememberSaveable { mutableStateOf(value = false) }
    var selectedMediaType by rememberSaveable { mutableStateOf(value = MediaTypeFilter.ALL) }
    val mediaHolder = (state.mediaDataState as? DataState.Success)?.value
    val onFabClick = {
        val selectedItem = state.recentlyPlayedVideo?.toSelectedVideo()
            ?: mediaHolder?.folders?.firstOrNull()?.toSelectedFolder()
            ?: mediaHolder?.videos?.firstOrNull()?.toSelectedVideo()

        when (selectedItem) {
            is SelectionItem.Video -> onAction(
                MediaPickerAction.OnPlayVideo(selectedItem.uriString.toUri()),
            )

            is SelectionItem.Folder -> onAction(
                MediaPickerAction.PlaySelectedItems(selectionItems = setOf(element = selectedItem)),
            )

            null -> selectVideoFileLauncher.launch(input = "video/*")
        }
    }

    BindTopLevelBottomBarVisible(
        visible =
            state.folderName != null || !selectionManager.isInSelectionMode,
    )

    if (state.folderName == null) {
        BindTopLevelFab(
            key = TopLevelFabKey.MEDIA,
            icon = NextIcons.Play,
            onClick = onFabClick,
        )
    }

    MediaSelectionScaffold(
        state = state,
        mediaHolder = mediaHolder,
        selectionManager = selectionManager,
        contentFocusRequester = focusState.requester,
        topBarDownModifier = topBarDownModifier.tvFocusRing(isTv = isTv),
        onAction = onAction,
        topBar = {
            NextTopAppBar(
                title = {
                    Text(
                        text = state.folderName ?: stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold.takeIf { state.folderName == null },
                    )
                },
                navigationIcon = {
                    if (state.folderName != null) {
                        FilledTonalIconButton(
                            onClick = { onAction(MediaPickerAction.OnNavigateUpClick) },
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            Icon(
                                imageVector = NextIcons.ArrowBack,
                                contentDescription = stringResource(id = R.string.navigate_up),
                            )
                        }
                    }
                },
                actions = {
                    val updateChecker = LocalUpdateChecker.current
                    if (
                        updateChecker != null &&
                        state.folderName == null &&
                        !selectionManager.isInSelectionMode
                    ) {
                        IconButton(
                            onClick = updateChecker.checkForUpdates,
                            enabled = !updateChecker.isChecking,
                            modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                        ) {
                            if (updateChecker.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = NextIcons.Update,
                                    contentDescription = stringResource(
                                        id = R.string.check_for_updates,
                                    ),
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { onAction(MediaPickerAction.OnSearchClick) },
                        modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                    ) {
                        Icon(
                            imageVector = NextIcons.Search,
                            contentDescription = stringResource(id = R.string.search),
                        )
                    }
                    IconButton(
                        onClick = { showQuickSettingsDialog = true },
                        modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                    ) {
                        Icon(
                            imageVector = NextIcons.DashBoard,
                            contentDescription = stringResource(id = R.string.menu),
                        )
                    }
                    IconButton(
                        onClick = { onAction(MediaPickerAction.OnSettingsClick) },
                        modifier = topBarDownModifier.tvFocusRing(isTv = isTv),
                    ) {
                        Icon(
                            imageVector = NextIcons.Settings,
                            contentDescription = stringResource(id = R.string.settings),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (state.folderName != null && !selectionManager.isInSelectionMode) {
                FloatingActionButton(
                    onClick = onFabClick,
                    modifier = Modifier
                        .tvFocusRing(shape = MaterialTheme.shapes.large)
                        .focusProperties { if (isTv && hasMedia) up = focusState.requester },
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(
                        imageVector = NextIcons.Play,
                        contentDescription = stringResource(R.string.play),
                    )
                }
            }
        },
    ) { scaffoldPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(scaffoldPadding.copy(bottom = 0.dp))
                .clip(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                    ),
                )
                .background(MaterialTheme.colorScheme.background),
        ) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.folderName == null) {
                    MediaTypeFilterChipsRow(
                        selected = selectedMediaType,
                        onSelect = { selectedMediaType = it },
                    )
                }
                val panePadding = scaffoldPadding.copy(
                    top = 0.dp,
                    start = 0.dp,
                    bottom = scaffoldPadding.calculateBottomPadding() + navigationBottomPadding,
                )
                when (selectedMediaType) {
                    MediaTypeFilter.AUDIO -> {
                        AudioLibraryPane(
                            folderPath = null,
                            contentPadding = panePadding,
                            onPlayAudio = { uri ->
                                onAction(MediaPickerAction.OnPlayVideo(uri = uri))
                            },
                        )
                    }

                    MediaTypeFilter.IMAGE -> {
                        ImageLibraryPane(
                            folderPath = null,
                            contentPadding = panePadding,
                        )
                    }

                    MediaTypeFilter.ALL, MediaTypeFilter.VIDEO -> {
                        if (!permissionState.status.isGranted) {
                            PermissionMissingView(
                                isGranted = permissionState.status.isGranted,
                                showRationale = permissionState.status.shouldShowRationale,
                                permission = permissionState.permission,
                                launchPermissionRequest = { permissionState.launchPermissionRequest() },
                            ) {}
                            return@Column
                        }
                        when (state.mediaDataState) {
                is DataState.Error -> {
                }

                is DataState.Loading -> {
                    var showProgress by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        delay(150)
                        showProgress = true
                    }
                    if (showProgress) CenterCircularProgressBar()
                }

                is DataState.Success -> {
                    val successContent: @Composable () -> Unit = {
                        val updatedScaffoldPadding = scaffoldPadding.copy(
                            top = 0.dp,
                            start = 0.dp,
                            bottom =
                                scaffoldPadding.calculateBottomPadding() + navigationBottomPadding,
                        )
                        val mediaHolder = state.mediaDataState.value
                        val activeFilter = state.activeFilter
                        val isAllEmpty = mediaHolder == null ||
                            (mediaHolder.folders.isEmpty() && mediaHolder.videos.isEmpty())
                        if (isAllEmpty && activeFilter ==
                            dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                .QuickFilter.ALL
                        ) {
                            NoVideosFound(contentPadding = updatedScaffoldPadding)
                        } else if (mediaHolder != null) {
                            val favContext = LocalContext.current
                            var favoritePaths by remember {
                                mutableStateOf(
                                    dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                        .FavoritesStore.load(favContext),
                                )
                            }
                            val currentFolderPath = mediaHolder.videos.firstOrNull()?.path
                                ?.substringBeforeLast('/')
                            val filteredHolder = remember(
                                mediaHolder,
                                favoritePaths,
                                activeFilter,
                            ) {
                                dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                    .applyQuickFiltersAndFavorites(
                                        holder = mediaHolder,
                                        favoriteFolderPaths = favoritePaths,
                                        filter = activeFilter,
                                    )
                            }
                            androidx.compose.foundation.layout.Column(
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 4.dp,
                                    ),
                                    horizontalArrangement = androidx.compose.foundation.layout
                                        .Arrangement.spacedBy(8.dp),
                                ) {
                                    if (state.folderName != null && currentFolderPath != null) {
                                        val isPinned = currentFolderPath in favoritePaths
                                        item(key = "pin_current") {
                                            androidx.compose.material3.FilterChip(
                                                selected = isPinned,
                                                onClick = {
                                                    favoritePaths =
                                                        dev.anilbeesetti.nextplayer.feature
                                                            .videopicker.moshaghel.FavoritesStore
                                                            .toggle(
                                                                context = favContext,
                                                                folderPath = currentFolderPath,
                                                            )
                                                },
                                                label = {
                                                    Text(
                                                        text = stringResource(
                                                            if (isPinned) {
                                                                R.string.unpin_favorite
                                                            } else {
                                                                R.string.pin_favorite
                                                            },
                                                        ),
                                                    )
                                                },
                                            )
                                        }
                                    } else if (favoritePaths.isNotEmpty()) {
                                        val favFolders = mediaHolder.folders.filter {
                                            it.path in favoritePaths
                                        }
                                        favFolders.forEach { folder ->
                                            item(key = "fav_${folder.path}") {
                                                androidx.compose.material3.AssistChip(
                                                    onClick = {
                                                        onAction(
                                                            MediaPickerAction.OnFolderClick(
                                                                folderPath = folder.path,
                                                            ),
                                                        )
                                                    },
                                                    label = { Text(text = "★ ${folder.name}") },
                                                )
                                            }
                                        }
                                    }
                                    if (state.folderName == null && state.recentlyPlayedVideo != null) {
                                        val lastVideo = state.recentlyPlayedVideo
                                        item(key = "instant_resume") {
                                            androidx.compose.material3.AssistChip(
                                                onClick = {
                                                    onAction(
                                                        MediaPickerAction.OnPlayVideo(
                                                            uri = android.net.Uri.parse(
                                                                lastVideo.uriString,
                                                            ),
                                                        ),
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = stringResource(
                                                            R.string.instant_resume,
                                                        ),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                    val filterItems = listOf(
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.ALL to R.string.filter_all,
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.IN_PROGRESS to R.string.filter_in_progress,
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.REVIEW_QUEUE to R.string.review_queue,
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.MIN_5M to R.string.filter_5m,
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.MIN_15M to R.string.filter_15m,
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.MIN_30M to R.string.filter_30m,
                                    )
                                    filterItems.forEach { (filter, labelRes) ->
                                        item(key = "flt_${filter.name}") {
                                            androidx.compose.material3.FilterChip(
                                                selected = activeFilter == filter,
                                                onClick = {
                                                    onAction(
                                                        MediaPickerAction.UpdateQuickFilter(filter),
                                                    )
                                                },
                                                label = { Text(text = stringResource(labelRes)) },
                                            )
                                        }
                                    }
                                    listOf(
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.MKV to "MKV",
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .QuickFilter.MP4 to "MP4",
                                    ).forEach { (filter, label) ->
                                        item(key = "flt_${filter.name}") {
                                            androidx.compose.material3.FilterChip(
                                                selected = activeFilter == filter,
                                                onClick = {
                                                    onAction(
                                                        MediaPickerAction.UpdateQuickFilter(filter),
                                                    )
                                                },
                                                label = { Text(text = label) },
                                            )
                                        }
                                    }
                                    item(key = "row_density_toggle") {
                                        var density by remember {
                                            mutableStateOf(
                                                dev.anilbeesetti.nextplayer.feature.videopicker
                                                    .moshaghel.FolderRowDensityStore
                                                    .load(favContext),
                                            )
                                        }
                                        val isCompact = density ==
                                            dev.anilbeesetti.nextplayer.feature.videopicker
                                                .moshaghel.FolderRowDensity.COMPACT
                                        androidx.compose.material3.FilterChip(
                                            selected = isCompact,
                                            onClick = {
                                                val next = if (isCompact) {
                                                    dev.anilbeesetti.nextplayer.feature.videopicker
                                                        .moshaghel.FolderRowDensity.DETAILED
                                                } else {
                                                    dev.anilbeesetti.nextplayer.feature.videopicker
                                                        .moshaghel.FolderRowDensity.COMPACT
                                                }
                                                density = next
                                                dev.anilbeesetti.nextplayer.feature.videopicker
                                                    .moshaghel.FolderRowDensityStore.save(
                                                        context = favContext,
                                                        density = next,
                                                    )
                                            },
                                            label = {
                                                Text(
                                                    text = stringResource(
                                                        if (isCompact) {
                                                            R.string.folder_density_compact
                                                        } else {
                                                            R.string.folder_density_detailed
                                                        },
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                                if (isAllEmpty) {
                                    NoVideosFound(contentPadding = updatedScaffoldPadding)
                                } else {
                                    if (state.folderName == null) {
                                        dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel
                                            .ContinueWatchingStrip(
                                                videos = mediaHolder.videos,
                                                onResumeVideo = { uri ->
                                                    onAction(
                                                        MediaPickerAction.OnPlayVideo(uri = uri),
                                                    )
                                                },
                                            )
                                    }
                                    MediaView(
                                        recentlyPlayedVideo = state.recentlyPlayedVideo,
                                        recentlyPlayedFolder = state.recentlyPlayedFolder,
                                        mediaHolder = filteredHolder,
                                        preferences = state.preferences,
                                        onFolderClick = {
                                            onAction(
                                                MediaPickerAction.OnFolderClick(folderPath = it),
                                            )
                                        },
                                        onVideoClick = {
                                            onAction(MediaPickerAction.OnPlayVideo(uri = it))
                                        },
                                        selectionManager = selectionManager,
                                        lazyGridState = lazyGridState,
                                        focusState = focusState,
                                        contentPadding = updatedScaffoldPadding,
                                    )
                                }
                            }
                        }
                    }
                    if (isTv) {
                        successContent()
                    } else {
                        PullToRefreshBox(
                            isRefreshing = state.refreshing,
                            onRefresh = { onAction(MediaPickerAction.Refresh) },
                        ) { successContent() }
                    }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickSettingsDialog) {
        QuickSettingsDialog(
            applicationPreferences = state.preferences,
            onDismiss = { showQuickSettingsDialog = false },
            updatePreferences = { onAction(MediaPickerAction.UpdateMenu(preferences = it)) },
        )
    }
}

@PreviewScreenSizes
@PreviewLightDark
@Composable
private fun MediaPickerScreenPreview(
    @PreviewParameter(VideoPickerPreviewParameterProvider::class)
    videos: List<Video>,
) {
    NextPlayerTheme {
        MediaPickerScreenContent(
            state = MediaPickerUiState(
                folderName = null,
                mediaDataState = DataState.Success(
                    value = MediaHolder(
                        folders = listOf(
                            Folder(
                                name = "Folder 1",
                                path = "/root/folder1",
                                dateModified = System.currentTimeMillis(),
                            ),
                            Folder(
                                name = "Folder 2",
                                path = "/root/folder2",
                                dateModified = System.currentTimeMillis(),
                            ),
                        ),
                        videos = videos,
                    ),
                ),
                preferences = ApplicationPreferences().copy(
                    mediaViewMode = MediaViewMode.FOLDER_TREE,
                    mediaLayoutMode = MediaLayoutMode.GRID,
                ),
            ),
        )
    }
}

@Preview
@Composable
private fun ButtonPreview() {
    Surface {
        TextIconToggleButton(
            text = "Title",
            icon = NextIcons.Title,
            onClick = {},
        )
    }
}

@DayNightPreview
@Composable
private fun MediaPickerNoVideosFoundPreview() {
    NextPlayerTheme {
        Surface {
            MediaPickerScreenContent(
                state = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Success(value = null),
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

@DayNightPreview
@Composable
private fun MediaPickerLoadingPreview() {
    NextPlayerTheme {
        Surface {
            MediaPickerScreenContent(
                state = MediaPickerUiState(
                    folderName = null,
                    mediaDataState = DataState.Loading,
                    preferences = ApplicationPreferences(),
                ),
            )
        }
    }
}

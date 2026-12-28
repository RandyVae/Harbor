package com.junkfood.seal.ui.page.downloadv2

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.R
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.LocalFixedColorRoles
import com.junkfood.seal.ui.common.LocalWindowHeightState
import com.junkfood.seal.ui.common.LocalWindowWidthState
import com.junkfood.seal.ui.component.SealModalBottomSheet
import com.junkfood.seal.ui.component.SelectionGroupDefaults
import com.junkfood.seal.ui.component.SelectionGroupItem
import com.junkfood.seal.ui.component.SelectionGroupRow
import com.junkfood.seal.ui.page.downloadv2.configure.Config
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialog
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.page.downloadv2.configure.FormatPage
import com.junkfood.seal.ui.page.downloadv2.configure.PlaylistSelectionPage
import com.junkfood.seal.ui.page.downloadv2.configure.PreferencesMock
import com.junkfood.seal.ui.svg.drawablevectors.download
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.AUTO_CLIPBOARD
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.ObserveClipboard
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.copyHarborText
import com.junkfood.seal.util.getErrorReport
import com.junkfood.seal.util.makeToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private const val TAG = "DownloadPageV2"

enum class Filter {
    All,
    Downloading,
    Canceled,
    Finished;

    @Composable
    @ReadOnlyComposable
    fun label(): String =
        when (this) {
            All -> stringResource(R.string.all)
            Downloading -> stringResource(R.string.status_downloading)
            Canceled -> stringResource(R.string.status_canceled)
            Finished -> stringResource(R.string.status_completed)
        }

    internal fun matches(state: Task.DownloadState): Boolean {
        return when (this) {
            Downloading -> {
                when (state) {
                    is FetchingInfo,
                    Idle,
                    ReadyWithInfo,
                    is Running -> true
                    else -> false
                }
            }
            Canceled -> {
                state is Error || state is Task.DownloadState.Canceled
            }
            Finished -> {
                state is Completed
            }
            else -> {
                true
            }
        }
    }
}

internal data class QueueMediaCounts(val video: Int, val audio: Int, val image: Int, val gif: Int)

internal fun visibleQueueTasks(entries: Map<Task, Task.State>, filter: Filter): List<Task> =
    entries.entries
        .asSequence()
        .filter { (_, state) -> filter.matches(state.downloadState) }
        .sortedBy { (_, state) -> state.downloadState }
        .map { (task, _) -> task }
        .toList()

internal fun queueMediaCounts(tasks: List<Task>, states: Map<Task, Task.State>): QueueMediaCounts {
    var videos = 0
    var images = 0
    var gifs = 0
    tasks.forEach { task ->
        val viewState = states[task]?.viewState ?: return@forEach
        when {
            viewState.mediaKind == XMediaKind.IMAGE -> images++
            viewState.mediaKind == XMediaKind.GIF -> gifs++
            viewState.mediaKind == XMediaKind.VIDEO || !viewState.videoFormats.isNullOrEmpty() ->
                videos++
        }
    }
    return QueueMediaCounts(
        video = videos,
        audio = tasks.size - videos - images - gifs,
        image = images,
        gif = gifs,
    )
}

sealed interface UiAction {
    data class OpenFile(val filePath: String?) : UiAction

    data class ShareFile(val filePath: String?) : UiAction

    data class OpenThumbnailURL(val url: String) : UiAction

    data object CopyVideoURL : UiAction

    data class OpenVideoURL(val url: String) : UiAction

    data object Cancel : UiAction

    data object Delete : UiAction

    data object Resume : UiAction

    data class CopyErrorReport(val throwable: Throwable) : UiAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadPageV2(
    modifier: Modifier = Modifier,
    onMenuOpen: (() -> Unit) = {},
    dialogViewModel: DownloadDialogViewModel,
    downloader: DownloaderV2 = koinInject(),
) {
    val view = LocalView.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }

    var autoDownload by remember { mutableStateOf(AUTO_CLIPBOARD.getBoolean(default = true)) }
    var automaticTask by remember { mutableStateOf(0) }
    val sheetValue by dialogViewModel.sheetValueFlow.collectAsStateWithLifecycle()
    val selectionState = dialogViewModel.selectionStateFlow.collectAsStateWithLifecycle().value
    ObserveClipboard(
        enabled =
            autoDownload &&
                sheetValue == DownloadDialogViewModel.SheetValue.Hidden &&
                selectionState == DownloadDialogViewModel.SelectionState.Idle
    ) { url ->
        automaticTask++
        dialogViewModel.postAction(Action.AutoDownload(url))
    }

    LaunchedEffect(automaticTask) {
        if (automaticTask > 0) {
            snackbarHostState.showSnackbar(resources.getString(R.string.clipboard_link_detected))
        }
    }

    DownloadPageImplV2(
        modifier = modifier,
        autoDownload = autoDownload,
        automaticTask = automaticTask,
        snackbarHostState = snackbarHostState,
        onAutoDownloadChange = {
            AUTO_CLIPBOARD.updateBoolean(it)
            autoDownload = it
        },
        taskDownloadStateMap = downloader.getTaskStateMap(),
        downloadCallback = {
            view.slightHapticFeedback()
            dialogViewModel.postAction(Action.ShowSheet())
        },
        onMenuOpen = onMenuOpen,
    ) { task, action ->
        view.slightHapticFeedback()
        when (action) {
            UiAction.Cancel -> downloader.cancel(task)
            UiAction.Delete -> downloader.remove(task)
            UiAction.Resume -> downloader.restart(task)
            is UiAction.CopyErrorReport -> {
                copyHarborText(getErrorReport(action.throwable, task.url))
                context.makeToast(R.string.error_copied)
            }
            UiAction.CopyVideoURL -> {
                copyHarborText(task.url)
                context.makeToast(R.string.link_copied)
            }
            is UiAction.OpenFile -> {
                action.filePath?.let {
                    FileUtil.openFile(path = it) { context.makeToast(R.string.file_unavailable) }
                }
            }
            is UiAction.OpenThumbnailURL -> {
                uriHandler.openUri(action.url)
            }
            is UiAction.OpenVideoURL -> {
                uriHandler.openUri(action.url)
            }
            is UiAction.ShareFile -> {
                val shareTitle = resources.getString(R.string.share)
                FileUtil.createIntentForSharingFile(action.filePath)?.let {
                    context.startActivity(Intent.createChooser(it, shareTitle))
                }
            }
        }
    }

    var preferences by remember {
        mutableStateOf(DownloadUtil.DownloadPreferences.createFromPreferences())
    }
    val state by dialogViewModel.sheetStateFlow.collectAsStateWithLifecycle()

    var showDialog by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(sheetValue) {
        if (sheetValue == DownloadDialogViewModel.SheetValue.Expanded) {
            // A new share can arrive while the previous dialog is still sliding out.
            if (showDialog) sheetState.show() else showDialog = true
        } else if (showDialog) {
            sheetState.hide()
            if (!sheetState.isVisible && dialogViewModel.sheetValueFlow.value == sheetValue) {
                showDialog = false
            }
        }
    }

    if (showDialog) {

        DownloadDialog(
            state = state,
            sheetState = sheetState,
            config = Config(),
            preferences = preferences,
            onPreferencesUpdate = { preferences = it },
            onActionPost = { dialogViewModel.postAction(it) },
        )
    }
    when (selectionState) {
        is DownloadDialogViewModel.SelectionState.FormatSelection ->
            FormatPage(
                state = selectionState,
                onDismissRequest = { dialogViewModel.postAction(Action.Reset) },
            )

        is DownloadDialogViewModel.SelectionState.PlaylistSelection -> {
            PlaylistSelectionPage(
                state = selectionState,
                onDismissRequest = { dialogViewModel.postAction(Action.Reset) },
            )
        }

        DownloadDialogViewModel.SelectionState.Idle -> {}
    }
}

@Composable
private operator fun PaddingValues.plus(other: PaddingValues): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        top = calculateTopPadding() + other.calculateTopPadding(),
        bottom = calculateBottomPadding() + other.calculateBottomPadding(),
        start =
            calculateStartPadding(layoutDirection) + other.calculateStartPadding(layoutDirection),
        end = calculateEndPadding(layoutDirection) + other.calculateEndPadding(layoutDirection),
    )
}

private const val HeaderSpacingDp = 14

// Reopening even the same task needs its own sheet and dismissal coroutine.
private class ActionSheetRequest(val task: Task)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadPageImplV2(
    modifier: Modifier = Modifier,
    taskDownloadStateMap: SnapshotStateMap<Task, Task.State>,
    autoDownload: Boolean = true,
    automaticTask: Int = 0,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onAutoDownloadChange: (Boolean) -> Unit = {},
    downloadCallback: () -> Unit = {},
    onMenuOpen: (() -> Unit) = {},
    onActionPost: (Task, UiAction) -> Unit,
) {
    var activeFilter by rememberSaveable(automaticTask) { mutableStateOf(Filter.All) }
    // Queue structure and counts stay stable as the active rows report progress.
    val visibleTasks by
        remember(taskDownloadStateMap, activeFilter) {
            derivedStateOf(structuralEqualityPolicy()) {
                visibleQueueTasks(taskDownloadStateMap, activeFilter)
            }
        }
    val mediaCounts by
        remember(taskDownloadStateMap, visibleTasks) {
            derivedStateOf(structuralEqualityPolicy()) {
                queueMediaCounts(visibleTasks, taskDownloadStateMap)
            }
        }
    val scope = rememberCoroutineScope()
    val compactHeight = LocalWindowHeightState.current == WindowHeightSizeClass.Compact
    val largeText = LocalDensity.current.fontScale > 1.3f
    val hasQueueItems = taskDownloadStateMap.isNotEmpty()
    val showFab = visibleTasks.isNotEmpty() || compactHeight

    var selectedSheet by remember { mutableStateOf<ActionSheetRequest?>(null) }
    val view = LocalView.current

    fun showActionSheet(task: Task) {
        view.slightHapticFeedback()
        selectedSheet = ActionSheetRequest(task)
    }

    Scaffold(
        modifier = modifier.fillMaxSize().statusBarsPadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        floatingActionButton = { if (showFab) FABs(downloadCallback = downloadCallback) },
    ) { windowInsetsPadding ->
        val lazyListState = rememberLazyGridState()
        val windowWidthSizeClass = LocalWindowWidthState.current
        val spacerHeight =
            with(LocalDensity.current) {
                if (windowWidthSizeClass != WindowWidthSizeClass.Compact || largeText) 0f
                else HeaderSpacingDp.dp.toPx()
            }
        var headerOffset by remember(spacerHeight) { mutableFloatStateOf(spacerHeight) }
        var isGridView by rememberSaveable { mutableStateOf(true) }

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (windowWidthSizeClass != WindowWidthSizeClass.Compact) Modifier
                        else
                            Modifier.nestedScroll(
                                connection =
                                    TopBarNestedScrollConnection(
                                        maxOffset = spacerHeight,
                                        flingAnimationSpec = rememberSplineBasedDecay(),
                                        offset = { headerOffset },
                                        onOffsetUpdate = { headerOffset = it },
                                    )
                            )
                    )
        ) {
            CompositionLocalProvider(LocalOverscrollFactory provides null) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                ) {
                    Spacer(Modifier.height(with(LocalDensity.current) { headerOffset.toDp() }))
                    Header(onMenuOpen)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ClipboardAutomationCard(
                            enabled = autoDownload,
                            onEnabledChange = onAutoDownloadChange,
                            largeText = largeText,
                        )
                    }
                    if (hasQueueItems) {
                        Surface(
                            modifier =
                                Modifier.padding(horizontal = if (largeText) 8.dp else 16.dp)
                                    .align(Alignment.CenterHorizontally),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 1.dp,
                        ) {
                            SelectionGroupRow(modifier = Modifier.padding(4.dp)) {
                                Filter.entries.forEach { filter ->
                                    SelectionGroupItem(
                                        contentPadding =
                                            PaddingValues(
                                                horizontal = if (largeText) 6.dp else 16.dp,
                                                vertical = 8.dp,
                                            ),
                                        colors =
                                            SelectionGroupDefaults.colors(
                                                activeContainerColor =
                                                    LocalFixedColorRoles.current.primaryFixed,
                                                activeContentColor =
                                                    LocalFixedColorRoles.current.onPrimaryFixed,
                                            ),
                                        selected = activeFilter == filter,
                                        onClick = {
                                            if (activeFilter == filter) {
                                                scope.launch {
                                                    lazyListState.animateScrollToItem(0)
                                                }
                                                scope.launch {
                                                    val initialValue = headerOffset
                                                    AnimationState(initialValue = initialValue)
                                                        .animateTo(spacerHeight) {
                                                            headerOffset = value
                                                        }
                                                }
                                            } else {
                                                activeFilter = filter
                                            }
                                        },
                                    ) {
                                        Text(filter.label())
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Spacer(Modifier.height(12.dp))
                    }
                    if (headerOffset <= 0.1f && spacerHeight > 0f) {
                        HorizontalDivider(thickness = Dp.Hairline)
                    }
                }

                AnimatedContent(
                    targetState = visibleTasks.isNotEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "download queue content",
                ) { hasTasks ->
                    if (!hasTasks) {
                        // Keep the empty state below the filters and clear of the floating button.
                        val buttonSpace =
                            if (compactHeight) PaddingValues(end = 88.dp)
                            else PaddingValues(bottom = if (largeText) 0.dp else 24.dp)
                        if (hasQueueItems) {
                            FilteredQueuePlaceholder(
                                modifier =
                                    Modifier.fillMaxSize()
                                        .padding(windowInsetsPadding + buttonSpace)
                            )
                        } else {
                            DownloadQueuePlaceholder(
                                modifier =
                                    Modifier.fillMaxSize()
                                        .padding(windowInsetsPadding + buttonSpace),
                                autoDownload = autoDownload,
                                showButton = !showFab,
                                onDownload = downloadCallback,
                            )
                        }
                        return@AnimatedContent
                    }

                    LazyVerticalGrid(
                        modifier = Modifier.fillMaxSize(),
                        state = lazyListState,
                        columns = GridCells.Adaptive(240.dp),
                        contentPadding =
                            windowInsetsPadding +
                                PaddingValues(start = 20.dp, end = 20.dp, bottom = 80.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SubHeader(
                                modifier = Modifier,
                                videoCount = mediaCounts.video,
                                audioCount = mediaCounts.audio,
                                imageCount = mediaCounts.image,
                                gifCount = mediaCounts.gif,
                                isGridView = isGridView,
                                onToggleView = { isGridView = !isGridView },
                            )
                        }

                        if (isGridView) {
                            items(
                                items = visibleTasks,
                                key = { task -> task.id },
                                contentType = { "grid" },
                            ) { task ->
                                val state =
                                    rememberQueueState(task, taskDownloadStateMap) ?: return@items
                                with(state.viewState) {
                                    VideoCardV2(
                                        modifier = Modifier.animateItem().padding(bottom = 20.dp),
                                        viewState = this,
                                        actionButton = {
                                            ActionButton(
                                                modifier = Modifier,
                                                downloadState = state.downloadState,
                                            ) {
                                                onActionPost(task, it)
                                            }
                                        },
                                        stateIndicator = {
                                            CardStateIndicator(
                                                modifier = Modifier,
                                                downloadState = state.downloadState,
                                            )
                                        },
                                        onButtonClick = { showActionSheet(task) },
                                    )
                                }
                            }
                        } else {
                            items(
                                items = visibleTasks,
                                key = { task -> task.id },
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = { "list" },
                            ) { task ->
                                val state =
                                    rememberQueueState(task, taskDownloadStateMap) ?: return@items
                                VideoListItem(
                                    modifier = Modifier.animateItem().padding(bottom = 16.dp),
                                    viewState = state.viewState,
                                    stateIndicator = {
                                        ListItemStateText(
                                            modifier = Modifier.padding(top = 3.dp),
                                            downloadState = state.downloadState,
                                        )
                                    },
                                    onButtonClick = { showActionSheet(task) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    val request = selectedSheet ?: return
    key(request) {
        val task = request.task
        val state = rememberQueueState(task, taskDownloadStateMap)
        if (state == null) {
            LaunchedEffect(Unit) { if (selectedSheet === request) selectedSheet = null }
        } else {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            val sheetScope = rememberCoroutineScope()
            val dismiss: () -> Unit = {
                sheetScope.launch {
                    sheetState.hide()
                    if (!sheetState.isVisible && selectedSheet === request) selectedSheet = null
                }
            }
            SealModalBottomSheet(
                sheetState = sheetState,
                contentPadding = PaddingValues(),
                onDismissRequest = dismiss,
            ) {
                SheetContent(
                    task = task,
                    downloadState = state.downloadState,
                    viewState = state.viewState,
                    onDismissRequest = dismiss,
                    onActionPost = onActionPost,
                )
            }
        }
    }
}

@Composable
private fun rememberQueueState(
    task: Task,
    states: SnapshotStateMap<Task, Task.State>,
): Task.State? =
    remember(task, states) { derivedStateOf(structuralEqualityPolicy()) { states[task] } }.value

@Composable
private fun Header(onMenuOpen: () -> Unit) {
    val expanded = LocalWindowWidthState.current == WindowWidthSizeClass.Expanded
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = if (expanded) 20.dp else 4.dp, end = 20.dp)
                .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!expanded) {
            IconButton(onClick = onMenuOpen) {
                Icon(Icons.Outlined.Menu, stringResource(R.string.show_navigation_drawer))
            }
        }
        Text(
            text = stringResource(R.string.download_queue),
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ClipboardAutomationCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    largeText: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val toggleLabel = stringResource(R.string.auto_clipboard_label)
    val statusText =
        stringResource(
            if (enabled) R.string.clipboard_auto_download_summary
            else R.string.clipboard_auto_download_paused
        )
    Surface(
        modifier =
            Modifier.fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = if (largeText) 12.dp else 20.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(46.dp),
                shape = MaterialTheme.shapes.large,
                color = colors.surface.copy(alpha = 0.72f),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.padding(11.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = stringResource(R.string.clipboard_auto_download_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                androidx.compose.animation.AnimatedContent(
                    targetState = statusText,
                    transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                    label = "clipboard status",
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSecondaryContainer.copy(alpha = 0.82f),
                    )
                }
            }
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                modifier = Modifier.semantics { contentDescription = toggleLabel },
            )
        }
    }
}

@Composable
fun FABs(modifier: Modifier = Modifier, downloadCallback: () -> Unit = {}) {
    val expanded =
        LocalWindowWidthState.current != WindowWidthSizeClass.Compact &&
            LocalWindowHeightState.current != WindowHeightSizeClass.Compact
    Column(modifier = modifier.padding(6.dp), horizontalAlignment = Alignment.End) {
        FloatingActionButton(
            onClick = downloadCallback,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation =
                androidx.compose.material3.FloatingActionButtonDefaults.elevation(
                    defaultElevation = 6.dp
                ),
            content = {
                if (expanded) {
                    Row(
                        modifier = Modifier.widthIn(min = 80.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.download))
                    }
                } else {
                    Icon(
                        Icons.Outlined.FileDownload,
                        contentDescription = stringResource(R.string.download),
                    )
                }
            },
            modifier = Modifier.padding(vertical = 12.dp),
        )
    }
}

@Composable
@Preview
private fun DownloadQueuePlaceholder(
    modifier: Modifier = Modifier,
    autoDownload: Boolean = true,
    showButton: Boolean = true,
    onDownload: () -> Unit = {},
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val short = maxHeight < 360.dp || LocalDensity.current.fontScale > 1.5f
        val colors = MaterialTheme.colorScheme
        Column(
            modifier =
                Modifier.widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (short) 16.dp else 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surfaceContainerLow,
                tonalElevation = 1.dp,
            ) {
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = if (short) 24.dp else 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(if (short) 92.dp else 124.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(36.dp, 54.dp, 36.dp, 54.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ) {
                            Icon(
                                painter = painterResource(R.mipmap.ic_launcher_monochrome),
                                contentDescription = null,
                                modifier = Modifier.padding(if (short) 19.dp else 24.dp),
                            )
                        }
                        Surface(
                            modifier =
                                Modifier.align(Alignment.BottomEnd)
                                    .offset(x = 5.dp, y = 5.dp)
                                    .size(if (short) 40.dp else 48.dp),
                            shape = CircleShape,
                            color = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                        ) {
                            Icon(
                                Icons.Outlined.Link,
                                contentDescription = null,
                                modifier = Modifier.padding(11.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(if (short) 18.dp else 24.dp))
                    Text(
                        text = stringResource(R.string.you_ll_find_your_downloads_here),
                        style =
                            if (short) MaterialTheme.typography.titleLarge
                            else MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text =
                            stringResource(
                                if (autoDownload) R.string.download_hint
                                else R.string.clipboard_off_hint
                            ),
                        modifier = Modifier.padding(top = 8.dp).widthIn(max = 440.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (showButton) {
                        Button(
                            onClick = onDownload,
                            modifier =
                                Modifier.padding(top = if (short) 18.dp else 24.dp)
                                    .heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.add_link_manually))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilteredQueuePlaceholder(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Outlined.FileDownload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(R.string.no_downloads_match_filter),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.try_another_queue_filter),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SubHeader(
    modifier: Modifier = Modifier,
    containerColor: Color =
        MaterialTheme.colorScheme.run {
            if (LocalDarkTheme.current.isDarkTheme()) surfaceContainer else surfaceContainerLowest
        },
    videoCount: Int = 0,
    audioCount: Int = 0,
    imageCount: Int = 0,
    gifCount: Int = 0,
    isGridView: Boolean = true,
    onToggleView: () -> Unit,
) {
    val text = buildString {
        if (videoCount > 0) {
            append(pluralStringResource(R.plurals.video_count, videoCount).format(videoCount))
            if (audioCount > 0) {
                append(", ")
            }
        }
        if (audioCount > 0) {
            append(pluralStringResource(R.plurals.audio_count, audioCount).format(audioCount))
        }
        if (imageCount > 0) {
            if (isNotEmpty()) append(", ")
            append(pluralStringResource(R.plurals.image_count, imageCount).format(imageCount))
        }
        if (gifCount > 0) {
            if (isNotEmpty()) append(", ")
            append(gifCount).append(" ").append(stringResource(R.string.gif))
        }
    }

    Surface(
        modifier = modifier.padding(top = 12.dp, bottom = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledIconButton(
                onClick = onToggleView,
                colors =
                    IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
            ) {
                Icon(
                    imageVector =
                        if (isGridView) Icons.AutoMirrored.Outlined.List
                        else Icons.Outlined.GridView,
                    contentDescription =
                        stringResource(
                            if (isGridView) R.string.show_as_list else R.string.show_as_grid
                        ),
                )
            }
        }
    }
}

internal class DownloadPageV2Test {
    private val mockDownloader =
        object : DownloaderV2 {
            private val map = mutableStateMapOf<Task, Task.State>()

            init {
                val viewState =
                    Task.ViewState(title = "Sample title", uploader = "dummy video uploader")
                val list =
                    listOf(
                        Task.State(Idle, null, viewState),
                        Task.State(Canceled(Task.RestartableAction.Download), null, viewState),
                        Task.State(Completed(null), null, viewState),
                    )
                map.run {
                    repeat(9) {
                        put(Task(url = "$it", preferences = PreferencesMock), list[it % 3])
                    }
                }
                val scope = CoroutineScope(SupervisorJob())

                scope.launch(Dispatchers.Default) {
                    while (true) {
                        delay(1000)
                        val newEntries =
                            map.toMap().map { (task, state) ->
                                val newDownloadState =
                                    when (state.downloadState) {
                                        is Canceled -> Idle
                                        is Completed -> Idle
                                        is Error -> Idle
                                        is FetchingInfo -> ReadyWithInfo
                                        Idle -> FetchingInfo(Job(), task.id)
                                        ReadyWithInfo -> Running(Job(), task.id)
                                        is Running -> {
                                            val preState: Running = state.downloadState
                                            if (preState.progress >= 1f) Completed(null)
                                            else preState.copy(progress = preState.progress + 0.1f)
                                        }
                                    }
                                task to state.copy(downloadState = newDownloadState)
                            }
                        Snapshot.withMutableSnapshot {
                            newEntries.forEach { (task, state) ->
                                delay(100)
                                map[task] = state
                            }
                        }
                    }
                }
            }

            override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> {
                return map
            }

            override fun cancel(task: Task): Boolean {
                return false
            }

            override fun restart(task: Task) {}

            override fun enqueue(task: Task) {}

            override fun enqueue(task: Task, state: Task.State) {}

            override fun remove(task: Task): Boolean {
                return true
            }
        }

    @Composable
    @Preview(name = "Light", uiMode = Configuration.UI_MODE_NIGHT_NO)
    @Preview(name = "Tablet", device = "spec:width=600dp,height=800dp,dpi=240")
    private fun Preview() {

        val downloader: DownloaderV2 = mockDownloader
        SealTheme {
            Column() {
                DownloadPageImplV2(
                    taskDownloadStateMap = downloader.getTaskStateMap(),
                    onActionPost = { task, state -> },
                    onMenuOpen = {},
                )
            }
        }
    }
}

package com.junkfood.seal.ui.page.downloadv2.configure

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.Task
import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.PlaylistResult
import com.junkfood.seal.util.VideoInfo
import com.junkfood.seal.util.XMediaResolver
import com.junkfood.seal.util.findURLsFromString
import com.junkfood.seal.util.xPostUrlFromText
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val TAG = "DownloadDialogViewModel"

internal sealed interface XMediaDownloadRoute {
    data class YtDlp(val url: String) : XMediaDownloadRoute {
        fun videoPreset(preferences: DownloadUtil.DownloadPreferences) =
            DownloadDialogViewModel.Action.DownloadWithPreset(
                urlList = listOf(url),
                preferences = preferences.copy(extractAudio = false),
            )
    }

    data class ResolveDirectMedia(val url: String, val mediaKind: XMediaKind) : XMediaDownloadRoute
}

/** Selects a deterministic media path for an X permalink copied from a browser. */
internal fun autoClipboardXMediaKind(url: String): XMediaKind? =
    if (!XMediaResolver.isXStatusUrl(url)) null
    else
        when (
            url.toHttpUrlOrNull()
                ?.pathSegments
                ?.dropLastWhile { it.isEmpty() }
                ?.takeLast(2)
                ?.firstOrNull()
        ) {
            "photo" -> XMediaKind.IMAGE
            "video" -> XMediaKind.VIDEO
            else -> null
        }

internal fun mediaInputAction(url: String, choice: XMediaKind?): DownloadDialogViewModel.Action =
    if (choice != null && XMediaResolver.isXStatusUrl(url))
        DownloadDialogViewModel.Action.DownloadXMedia(url, choice)
    else DownloadDialogViewModel.Action.DetectMedia(url)

internal fun submitInputUrlAction(
    rawInput: String,
    selectedXMediaKind: XMediaKind?,
): DownloadDialogViewModel.Action? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    val xPostUrl = xPostUrlFromText(trimmed)
    if (xPostUrl != null) {
        return mediaInputAction(xPostUrl, selectedXMediaKind)
    }
    val extracted = findURLsFromString(trimmed)
    return when {
        extracted.size == 1 -> mediaInputAction(extracted.single(), null)
        extracted.size > 1 -> DownloadDialogViewModel.Action.ProceedWithURLs(extracted)
        else -> mediaInputAction(trimmed, null)
    }
}

internal fun xMediaDownloadRoute(action: DownloadDialogViewModel.Action.DownloadXMedia) =
    if (action.mediaKind == XMediaKind.VIDEO) {
        XMediaDownloadRoute.YtDlp(action.url)
    } else {
        XMediaDownloadRoute.ResolveDirectMedia(action.url, action.mediaKind)
    }

class DownloadDialogViewModel(private val downloader: DownloaderV2) : ViewModel() {

    sealed interface SelectionState {
        data object Idle : SelectionState

        data class PlaylistSelection(val result: PlaylistResult) : SelectionState

        data class FormatSelection(val info: VideoInfo) : SelectionState
    }

    sealed interface SheetState {
        data object InputUrl : SheetState

        data class Configure(val urlList: List<String>, val detectOnSubmit: Boolean = true) :
            SheetState

        data class Loading(val taskKey: String, val job: Job) : SheetState

        data class Error(val action: Action, val throwable: Throwable) : SheetState
    }

    sealed interface SheetValue {
        data object Expanded : SheetValue

        data object Hidden : SheetValue
    }

    sealed interface Action {
        data object HideSheet : Action

        data class ShowSheet(val urlList: List<String>? = null) : Action

        data class ProceedWithURLs(val urlList: List<String>) : Action

        data object Reset : Action

        data class FetchPlaylist(
            val url: String,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action

        data class FetchFormats(
            val url: String,
            val audioOnly: Boolean,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action

        data class DownloadWithPreset(
            val urlList: List<String>,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action

        /** Enqueues clipboard or share URLs without opening the configuration sheet. */
        data class AutoDownload(val url: String) : Action

        /** Explicit confirmation from the shared or pasted link sheet. */
        data class DetectMedia(val url: String) : Action

        data class DownloadXMedia(val url: String, val mediaKind: XMediaKind) : Action

        data class RunCommand(
            val url: String,
            val template: CommandTemplate,
            val preferences: DownloadUtil.DownloadPreferences,
        ) : Action

        data object Cancel : Action
    }

    private val mSelectionStateFlow: MutableStateFlow<SelectionState> =
        MutableStateFlow(SelectionState.Idle)
    private val mSheetStateFlow: MutableStateFlow<SheetState> =
        MutableStateFlow(SheetState.InputUrl)
    private val mSheetValueFlow: MutableStateFlow<SheetValue> = MutableStateFlow(SheetValue.Hidden)
    private val mDraftUrlFlow: MutableStateFlow<String> = MutableStateFlow("")
    private val mDraftXMediaKindFlow: MutableStateFlow<XMediaKind?> = MutableStateFlow(null)
    private var requestGeneration = 0L

    val selectionStateFlow = mSelectionStateFlow.asStateFlow()
    val sheetStateFlow = mSheetStateFlow.asStateFlow()
    val sheetValueFlow = mSheetValueFlow.asStateFlow()
    val draftUrlFlow = mDraftUrlFlow.asStateFlow()
    val draftXMediaKindFlow = mDraftXMediaKindFlow.asStateFlow()

    fun updateDraftUrl(url: String) {
        val prevPost = xPostUrlFromText(mDraftUrlFlow.value.trim())
        val nextPost = xPostUrlFromText(url.trim())
        if (prevPost != nextPost) {
            mDraftXMediaKindFlow.value = null
        }
        mDraftUrlFlow.value = url
    }

    fun updateDraftXMediaKind(kind: XMediaKind?) {
        mDraftXMediaKindFlow.value = kind
    }

    private fun clearInputDraft() {
        mDraftUrlFlow.value = ""
        mDraftXMediaKindFlow.value = null
    }

    private val sheetState
        get() = sheetStateFlow.value

    fun postAction(action: Action) {
        with(action) {
            when (this) {
                is Action.ProceedWithURLs -> proceedWithUrls(this)
                is Action.FetchFormats -> fetchFormat(this)
                is Action.FetchPlaylist -> fetchPlaylist(this)
                is Action.DownloadWithPreset -> downloadWithPreset(urlList, preferences)
                is Action.AutoDownload -> autoDownload(url)
                is Action.DetectMedia -> detectAndQueue(url, fromInput = true)
                is Action.DownloadXMedia -> downloadXMedia(this)
                is Action.RunCommand -> runCommand(url, template, preferences)
                Action.HideSheet -> hideDialog()
                is Action.ShowSheet -> showDialog(this)
                Action.Cancel -> cancel()
                Action.Reset -> resetSelectionState()
            }
        }
    }

    private fun proceedWithUrls(action: Action.ProceedWithURLs) {
        cancel()
        clearInputDraft()
        mSheetStateFlow.update { SheetState.Configure(action.urlList) }
    }

    private fun fetchPlaylist(action: Action.FetchPlaylist) {
        val (url, preferences) = action

        startLoading(taskKey = "FetchPlaylist_$url") { generation ->
            DownloadUtil.getPlaylistOrVideoInfo(
                    playlistURL = url,
                    downloadPreferences = preferences,
                )
                .onSuccess { info ->
                    withContext(Dispatchers.Main) {
                        if (!isCurrentRequest(generation)) return@withContext
                        when (info) {
                            is PlaylistResult -> {
                                mSelectionStateFlow.update {
                                    SelectionState.PlaylistSelection(result = info)
                                }
                            }

                            is VideoInfo -> {
                                mSelectionStateFlow.update {
                                    SelectionState.FormatSelection(info = info)
                                }
                            }
                        }
                        finishLoadingRequest(generation)
                    }
                }
                .onFailure { th -> showRequestError(generation, action, th) }
        }
    }

    private fun fetchFormat(action: Action.FetchFormats) {
        val (url, audioOnly, preferences) = action

        startLoading(taskKey = "FetchFormat_$url") { generation ->
            DownloadUtil.fetchVideoInfoFromUrl(
                    url = url,
                    preferences = preferences.copy(extractAudio = audioOnly),
                    taskKey = "FetchFormat_$url",
                )
                .onSuccess { info ->
                    withContext(Dispatchers.Main) {
                        if (!isCurrentRequest(generation)) return@withContext
                        mSelectionStateFlow.update { SelectionState.FormatSelection(info = info) }
                        finishLoadingRequest(generation)
                    }
                }
                .onFailure { th -> showRequestError(generation, action, th) }
        }
    }

    private fun downloadWithPreset(
        urlList: List<String>,
        preferences: DownloadUtil.DownloadPreferences,
    ) {
        cancel()
        clearInputDraft()
        urlList.forEach { downloader.enqueue(Task(url = it, preferences = preferences)) }
        mSheetValueFlow.update { SheetValue.Hidden }
    }

    private fun autoDownload(url: String) {
        // Clipboard events must never replace a share, a format picker, or a manual request.
        if (
            sheetValueFlow.value != SheetValue.Hidden ||
                selectionStateFlow.value != SelectionState.Idle
        )
            return
        detectAndQueue(url, fromInput = false)
    }

    private fun detectAndQueue(url: String, fromInput: Boolean) {
        val preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
        if (XMediaResolver.isXStatusUrl(url)) {
            autoDownloadXPost(url, preferences)
            return
        }

        startLoading(taskKey = "AutoMedia:$url") { generation ->
            val detection = detectAutoMedia(url)
            withContext(Dispatchers.Main) {
                if (!isCurrentRequest(generation)) return@withContext
                if (detection != null) {
                    val parsed = url.toHttpUrlOrNull()
                    val id = url.hashCode().toUInt().toString(16)
                    val media =
                        Task.TypeInfo.XMedia(
                            mediaUrl = url,
                            mediaKind = detection.kind,
                            statusId = "direct-$id",
                            author = parsed?.host.orEmpty(),
                            isDirectMedia = detection.isDirectMedia,
                        )
                    downloader.enqueue(Task(url = url, type = media, preferences = preferences))
                } else if (fromInput) {
                    // Keep the format and preset selector for ordinary web pages.
                    mSheetStateFlow.value =
                        SheetState.Configure(listOf(url), detectOnSubmit = false)
                    return@withContext
                } else {
                    downloader.enqueue(Task(url = url, preferences = preferences))
                }
                finishLoadingRequest(generation)
            }
        }
    }

    private fun autoDownloadXPost(url: String, preferences: DownloadUtil.DownloadPreferences) {
        val explicitKind = autoClipboardXMediaKind(url)
        startLoading(taskKey = "AutoX:$url") { generation ->
            val resolution = runCatching {
                explicitKind
                    ?.takeIf { it == XMediaKind.IMAGE }
                    ?.let {
                        XMediaResolver.resolve(
                            url,
                            it,
                            proxyEnabled = preferences.proxy,
                            proxyUrl = preferences.proxyUrl,
                        )
                    }
                    ?: XMediaResolver.resolveAll(
                        url,
                        proxyEnabled = preferences.proxy,
                        proxyUrl = preferences.proxyUrl,
                    )
            }
            if (explicitKind == XMediaKind.IMAGE && resolution.isFailure) {
                withContext(Dispatchers.Main) {
                    if (!isCurrentRequest(generation)) return@withContext
                    mSheetValueFlow.update { SheetValue.Expanded }
                    showRequestError(
                        generation,
                        Action.DownloadXMedia(url, XMediaKind.IMAGE),
                        requireNotNull(resolution.exceptionOrNull()),
                    )
                }
                return@startLoading
            }
            val media = resolution.getOrNull()
            withContext(Dispatchers.Main) {
                if (!isCurrentRequest(generation)) return@withContext
                val videoPreferences = preferences.copy(extractAudio = false)
                if (media.isNullOrEmpty()) {
                    // Keep the existing yt-dlp route available if public media metadata is blocked.
                    downloader.enqueue(Task(url = url, preferences = videoPreferences))
                } else {
                    media
                        .filter { it.mediaKind != XMediaKind.VIDEO }
                        .forEach { item ->
                            downloader.enqueue(
                                Task(url = url, type = item, preferences = preferences)
                            )
                        }
                    val videos = media.filter { it.mediaKind == XMediaKind.VIDEO }
                    if (videos.size > 1) {
                        val videoIndex = com.junkfood.seal.download.xVideoIndexFromPath(url)
                        val selected =
                            if (videoIndex != null && videoIndex in 1..videos.size) {
                                listOf(videos[videoIndex - 1])
                            } else {
                                videos
                            }
                        selected.forEach { item ->
                            downloader.enqueue(
                                Task(url = url, type = item, preferences = videoPreferences)
                            )
                        }
                    } else if (videos.size == 1) {
                        downloader.enqueue(Task(url = url, preferences = videoPreferences))
                    }
                }
                finishLoadingRequest(generation)
            }
        }
    }

    private fun downloadXMedia(action: Action.DownloadXMedia) {
        val preferences = DownloadUtil.DownloadPreferences.createFromPreferences()
        when (val route = xMediaDownloadRoute(action)) {
            is XMediaDownloadRoute.YtDlp -> postAction(route.videoPreset(preferences))

            is XMediaDownloadRoute.ResolveDirectMedia -> {
                resolveAndQueueXMedia(route, preferences, action)
            }
        }
    }

    private fun resolveAndQueueXMedia(
        route: XMediaDownloadRoute.ResolveDirectMedia,
        preferences: DownloadUtil.DownloadPreferences,
        action: Action.DownloadXMedia,
    ) {
        startLoading(taskKey = "XMedia:${action.url}") { generation ->
            try {
                val media = XMediaResolver.resolve(route.url, route.mediaKind)
                withContext(Dispatchers.Main) {
                    if (!isCurrentRequest(generation)) return@withContext
                    media.forEach { item ->
                        downloader.enqueue(
                            Task(url = route.url, type = item, preferences = preferences)
                        )
                    }
                    finishLoadingRequest(generation)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                showRequestError(generation, action, exception)
            }
        }
    }

    private fun runCommand(
        url: String,
        template: CommandTemplate,
        preferences: DownloadUtil.DownloadPreferences,
    ) {
        cancel()
        clearInputDraft()
        val task =
            Task(
                url = url,
                type = Task.TypeInfo.CustomCommand(template = template),
                preferences = preferences,
            )
        downloader.enqueue(task)
        mSheetValueFlow.update { SheetValue.Hidden }
    }

    private fun hideDialog() {
        cancel()
        clearInputDraft()
        mSheetValueFlow.update { SheetValue.Hidden }
    }

    private fun showDialog(action: Action.ShowSheet) {
        resetSelectionState()
        val urlList = action.urlList
        if (!urlList.isNullOrEmpty()) {
            mDraftUrlFlow.value = urlList.first()
            mDraftXMediaKindFlow.value = null
            mSheetStateFlow.update { SheetState.Configure(urlList) }
        } else {
            if (mSheetValueFlow.value != SheetValue.Expanded) {
                clearInputDraft()
            }
            mSheetStateFlow.update { SheetState.InputUrl }
        }
        mSheetValueFlow.update { SheetValue.Expanded }
    }

    private fun cancel(): Boolean {
        requestGeneration += 1
        val loading = sheetState as? SheetState.Loading ?: return false
        val processStopped =
            loading.taskKey.startsWith("XMedia:") ||
                loading.taskKey.startsWith("AutoMedia:") ||
                loading.taskKey.startsWith("AutoX:") ||
                YoutubeDL.destroyProcessById(id = loading.taskKey)
        loading.job.cancel()
        return processStopped
    }

    private fun startLoading(taskKey: String, request: suspend (Long) -> Unit) {
        cancel()
        val generation = requestGeneration
        val job =
            viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                request(generation)
            }
        mSheetStateFlow.update { SheetState.Loading(taskKey = taskKey, job = job) }
        job.start()
    }

    private fun isCurrentRequest(generation: Long): Boolean = generation == requestGeneration

    private suspend fun showRequestError(generation: Long, action: Action, throwable: Throwable) {
        if (throwable is CancellationException) throw throwable
        withContext(Dispatchers.Main) {
            if (isCurrentRequest(generation)) {
                mSheetStateFlow.update { SheetState.Error(action, throwable) }
            }
        }
    }

    private fun finishLoadingRequest(generation: Long) {
        if (!isCurrentRequest(generation)) return
        requestGeneration += 1
        clearInputDraft()
        mSheetValueFlow.update { SheetValue.Hidden }
    }

    private fun resetSelectionState() {
        cancel()
        mSelectionStateFlow.update { SelectionState.Idle }
    }
}

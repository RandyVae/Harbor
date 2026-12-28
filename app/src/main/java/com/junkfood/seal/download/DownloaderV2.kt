package com.junkfood.seal.download

import android.app.PendingIntent
import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.download.Task.DownloadState
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Error
import com.junkfood.seal.download.Task.DownloadState.FetchingInfo
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.ReadyWithInfo
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.Task.RestartableAction.FetchInfo
import com.junkfood.seal.download.Task.TypeInfo
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDL
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.set
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent

private const val TAG = "DownloaderV2"

private const val MAX_CONCURRENCY = 3

interface DownloaderV2 {
    fun getTaskStateMap(): SnapshotStateMap<Task, Task.State>

    fun cancel(task: Task): Boolean

    fun cancel(taskId: String): Boolean {
        return getTaskStateMap().keys.find { it.id == taskId }?.let { cancel(it) } ?: false
    }

    fun restart(task: Task)

    /** Enqueue a [Task] with an empty [Task.State] */
    fun enqueue(task: Task)

    fun enqueue(task: Task, state: Task.State)

    fun enqueue(taskWithState: TaskFactory.TaskWithState) {
        val (task, state) = taskWithState
        enqueue(task, state)
    }

    fun remove(task: Task): Boolean
}

internal object FakeDownloaderV2 : DownloaderV2 {
    override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> {
        return mutableStateMapOf()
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

/**
 * TODO:
 *     - Notification
 *     - Custom commands
 *     - States for ViewModels
 */
@OptIn(FlowPreview::class)
class DownloaderV2Impl(private val appContext: Context) : DownloaderV2, KoinComponent {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val taskStateMap = mutableStateMapOf<Task, Task.State>()
    private val taskStateLock = Any()
    private val snapshotFlow = snapshotFlow { taskStateMap.toMap() }

    private inline fun updateTrackedTask(
        task: Task,
        update: (Task.State) -> Task.State?,
    ): Task.State? =
        synchronized(taskStateLock) {
            val current = taskStateMap[task] ?: return@synchronized null
            val next = update(current) ?: return@synchronized null
            taskStateMap[task] = next
            next
        }

    init {
        scope.launch(Dispatchers.Default) {
            snapshotFlow
                .onEach { doYourWork() }
                .map { it.countRunning() }
                .distinctUntilChanged()
                .collect { if (it > 0) App.startService() else App.stopService() }
        }

        scope.launch(Dispatchers.IO) {
            // don't write before we read
            enqueueFromBackup()

            snapshotFlow
                .map { it.filter { it.value.downloadState !is Completed } }
                .distinctUntilChanged()
                .collect {
                    it.forEach { Log.d(TAG, it.value.viewState.title) }
                    PreferenceUtil.encodeTaskListBackup(it)
                }
        }
    }

    private fun enqueueFromBackup() {
        val taskList =
            PreferenceUtil.decodeTaskListBackup()
                // Re-key saved X media tasks because their previous 32-bit URL hash could collide.
                .mapKeys { (task, _) -> task.withStableId() }
                .filter { it.value.downloadState !is Completed }
                .mapValues { (_, state) ->
                    val preState = state.downloadState
                    val downloadState =
                        when (preState) {
                            is FetchingInfo,
                            Idle -> {
                                Canceled(action = FetchInfo)
                            }
                            is Running -> {
                                Canceled(action = Download, progress = preState.progress)
                            }

                            ReadyWithInfo -> {
                                Canceled(action = Download, progress = null)
                            }
                            else -> {
                                preState
                            }
                        }
                    state.copy(downloadState = downloadState)
                }
        taskList.forEach(::enqueue)
    }

    private fun Map<Task, Task.State>.countRunning(): Int = count { (_, state) ->
        state.downloadState is Running || state.downloadState is FetchingInfo
    }

    override fun getTaskStateMap(): SnapshotStateMap<Task, Task.State> {
        return taskStateMap
    }

    override fun enqueue(task: Task) {
        // Sharing the same post again must not reset an in-flight request to Idle.
        synchronized(taskStateLock) {
            val existing = taskStateMap[task]?.downloadState
            if (existing is DownloadState.Cancelable || existing == ReadyWithInfo) return
            val media = task.type as? TypeInfo.XMedia
            val viewState =
                media?.let { Task.ViewState.fromXMedia(task, it) }
                    ?: Task.ViewState(url = task.url, title = task.url)
            taskStateMap += task to Task.State(Idle, null, viewState)
        }
    }

    override fun enqueue(task: Task, state: Task.State) {
        synchronized(taskStateLock) { taskStateMap += task to state }
    }

    /**
     * Noted the caller is responsible for stopping the [task] before removing it
     *
     * @return true if the task was removed
     */
    override fun remove(task: Task): Boolean {
        return synchronized(taskStateLock) {
            if (taskStateMap.contains(task)) {
                taskStateMap.remove(task)
                true
            } else {
                false
            }
        }
    }

    override fun cancel(task: Task): Boolean = task.cancelImpl()

    override fun restart(task: Task) {
        task.restartImpl()
    }

    private var Task.state: Task.State
        get() = synchronized(taskStateLock) { taskStateMap[this]!! }
        set(value) {
            synchronized(taskStateLock) {
                if (taskStateMap.containsKey(this)) taskStateMap[this] = value
            }
        }

    private var Task.downloadState: DownloadState
        get() = state.downloadState
        set(value) {
            updateTrackedTask(this) { it.copy(downloadState = value) }
        }

    private var Task.info: VideoInfo?
        get() = state.videoInfo
        set(value) {
            updateTrackedTask(this) { it.copy(videoInfo = value) }
        }

    private var Task.viewState: Task.ViewState
        get() = state.viewState
        set(value) {
            updateTrackedTask(this) { it.copy(viewState = value) }
        }

    private val Task.notificationId: Int
        get() = id.hashCode()

    /** Processes pending tasks, prioritizing downloads. */
    private fun doYourWork() {
        if (taskStateMap.countRunning() >= MAX_CONCURRENCY) return

        taskStateMap.entries
            .sortedBy { (_, state) -> state.downloadState }
            .firstOrNull { (_, state) ->
                state.downloadState == ReadyWithInfo || state.downloadState == Idle
            }
            ?.let { (task, state) ->
                when (state.downloadState) {
                    Idle -> task.prepare()
                    ReadyWithInfo -> task.download()
                    else -> {
                        throw IllegalStateException()
                    }
                }
            }
    }

    private fun Task.prepare() {
        check(downloadState == Idle)
        if (type is TypeInfo.CustomCommand) {
            execute()
        } else {
            fetchInfo()
        }
    }

    private fun Task.fetchInfo() {
        check(downloadState == Idle)
        val xMedia = type as? TypeInfo.XMedia
        if (xMedia != null) {
            info = null
            viewState = Task.ViewState.fromXMedia(this, xMedia)
            downloadState = ReadyWithInfo
            return
        }
        val task = this
        val taskInfo = task.type
        val playlistIndex = if (taskInfo is TypeInfo.Playlist) taskInfo.index else null
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val metadata =
                    DownloadUtil.fetchVideoInfoFromUrl(
                        url = url,
                        playlistIndex = playlistIndex,
                        preferences = preferences,
                        taskKey = id,
                    )
                ensureActive()
                val result = task.readyVideoState(metadata)
                ensureActive()
                // A canceled resolver may finish after a retry or removal.
                val owner = taskStateMap[task]?.downloadState as? FetchingInfo
                if (owner?.job !== coroutineContext.job) return@launch
                result
                    .onSuccess { task.state = it }
                    .onFailure { throwable ->
                        if (
                            throwable is YoutubeDL.CanceledException ||
                                throwable is CancellationException ||
                                downloadState is Canceled
                        ) {
                            return@onFailure
                        }
                        task.downloadState = Error(throwable = throwable, action = FetchInfo)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = throwable.stackTraceToString(),
                        )
                    }
            }
        downloadState = FetchingInfo(job = job, taskId = id)
        job.start()
    }

    private fun Task.download() {
        check(downloadState == ReadyWithInfo)
        val xMedia = type as? TypeInfo.XMedia ?: state.fallbackVideo
        check(xMedia != null || info != null)
        if (type is TypeInfo.CustomCommand) {
            execute()
            return
        }
        val task = this
        scope
            .launch(Dispatchers.Default) {
                val progressCallback: (Float, Long, String) -> Unit =
                    progress@{ progressPercentage, _, text ->
                        val progress = progressPercentage / 100f
                        val updatedState =
                            updateTrackedTask(task) { current ->
                                val running =
                                    current.downloadState as? Running
                                        ?: return@updateTrackedTask null
                                current.copy(
                                    downloadState =
                                        running.copy(progress = progress, progressText = text)
                                )
                            } ?: return@progress
                        NotificationUtil.notifyProgress(
                            notificationId = notificationId,
                            progress = progressPercentage.toInt(),
                            text = text,
                            title = updatedState.viewState.title,
                            taskId = id,
                        )
                    }
                val downloadResult =
                    if (xMedia != null) {
                        DownloadUtil.downloadXMedia(
                            media = xMedia,
                            taskId = id,
                            preferences = preferences,
                            progressCallback = progressCallback,
                        )
                    } else {
                        DownloadUtil.downloadVideo(
                            videoInfo = info,
                            taskId = id,
                            downloadPreferences = preferences,
                            progressCallback = progressCallback,
                        )
                    }
                downloadResult
                    .onSuccess { pathList ->
                        val completedPath = pathList.firstOrNull()
                        val completedFileSize =
                            completedPath?.let { FileUtil.run { it.getFileSize() }.toDouble() }
                        val completedState =
                            updateTrackedTask(task) { current ->
                                val updatedViewState =
                                    if (completedFileSize == null) current.viewState
                                    else current.viewState.copy(fileSizeApprox = completedFileSize)
                                current.copy(
                                    downloadState = Completed(completedPath),
                                    viewState = updatedViewState,
                                )
                            } ?: return@onSuccess

                        val text =
                            appContext.getString(
                                if (pathList.isEmpty()) R.string.status_completed
                                else R.string.download_finish_notification
                            )
                        FileUtil.createIntentForOpeningFile(pathList.firstOrNull()).run {
                            NotificationUtil.finishNotification(
                                notificationId,
                                title = completedState.viewState.title,
                                text = text,
                                intent =
                                    if (this != null)
                                        PendingIntent.getActivity(
                                            appContext,
                                            0,
                                            this,
                                            PendingIntent.FLAG_IMMUTABLE,
                                        )
                                    else null,
                            )
                        }
                    }
                    .onFailure { throwable ->
                        if (
                            throwable is YoutubeDL.CanceledException ||
                                throwable is CancellationException
                        ) {
                            return@onFailure
                        }
                        val errorState =
                            updateTrackedTask(task) { current ->
                                if (current.downloadState is Canceled) return@updateTrackedTask null
                                current.copy(
                                    downloadState = Error(throwable = throwable, action = Download)
                                )
                            } ?: return@onFailure
                        NotificationUtil.notifyError(
                            title = errorState.viewState.title,
                            textId = R.string.fetch_info_error_msg,
                            notificationId = notificationId,
                            report = throwable.stackTraceToString(),
                        )
                    }
            }
            .also { job -> downloadState = Running(job = job, taskId = id) }
    }

    private fun Task.cancelImpl(): Boolean {
        when (val preState = downloadState) {
            is DownloadState.Cancelable -> {
                val res =
                    YoutubeDL.destroyProcessById(preState.taskId) ||
                        DownloadUtil.cancelXMedia(preState.taskId) ||
                        // The public metadata resolver runs without a yt-dlp process.
                        (preState is FetchingInfo && allowsPublicVideoFallback())
                if (res) {
                    preState.job.cancel()
                    val progress = if (preState is Running) preState.progress else null
                    NotificationUtil.cancelNotification(notificationId)
                    downloadState =
                        DownloadState.Canceled(action = preState.action, progress = progress)
                }
                return res
            }
            Idle -> {
                downloadState = DownloadState.Canceled(action = FetchInfo)
            }
            ReadyWithInfo -> {
                downloadState = DownloadState.Canceled(action = Download)
            }

            else -> {
                return false
            }
        }
        return true
    }

    private fun Task.restartImpl() {
        when (val preState = downloadState) {
            is DownloadState.Restartable -> {
                // The media URL might have expired. Retry the post, not a stale CDN URL.
                if (state.fallbackVideo != null) {
                    state = state.copy(downloadState = Idle, fallbackVideo = null)
                    return
                }
                downloadState =
                    when (preState.action) {
                        Download -> ReadyWithInfo
                        FetchInfo -> Idle
                    }
            }
            else -> {
                throw IllegalStateException()
            }
        }
    }

    /**
     * Execute a custom command task
     *
     * @see Task.TypeInfo.CustomCommand
     */
    private fun Task.execute() {
        check(downloadState == Idle)
        check(type is TypeInfo.CustomCommand)
        val template = type.template
        scope
            .launch {
                DownloadUtil.executeCustomCommandTask(url, id, template, preferences) {
                        progressPercentage,
                        _,
                        text ->
                        val progress = progressPercentage / 100f
                        when (val preState = downloadState) {
                            is Running -> {
                                downloadState =
                                    preState.copy(progress = progress, progressText = text)
                                NotificationUtil.makeNotificationForCustomCommand(
                                    notificationId = notificationId,
                                    taskId = id,
                                    progress = progressPercentage.toInt(),
                                    templateName = template.name,
                                    taskUrl = url,
                                    text = text,
                                )
                            }
                            else -> {}
                        }
                    }
                    .onFailure { throwable ->
                        if (throwable is YoutubeDL.CanceledException) {
                            return@onFailure
                        }
                        downloadState = Error(throwable = throwable, action = Download)
                        NotificationUtil.notifyError(
                            title = viewState.title,
                            textId = R.string.fetch_info_error_msg,
                            notificationId = notificationId,
                            report = throwable.stackTraceToString(),
                        )
                    }
                    .onSuccess {
                        downloadState = Completed(null)

                        val text = appContext.getString(R.string.status_completed)

                        NotificationUtil.finishNotification(
                            notificationId = notificationId,
                            title = viewState.title,
                            text = text,
                            intent = null,
                        )
                    }
            }
            .also { downloadState = Running(job = it, taskId = id) }
    }
}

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
private const val UI_PROGRESS_INTERVAL_MS = 100L
private const val NOTIFICATION_PROGRESS_INTERVAL_MS = 500L

internal class ProgressThrottle(
    private val uiIntervalMs: Long = UI_PROGRESS_INTERVAL_MS,
    private val notificationIntervalMs: Long = NOTIFICATION_PROGRESS_INTERVAL_MS,
) {
    private var lastUiMs = -uiIntervalMs
    private var lastNotificationMs = -notificationIntervalMs
    private var sawDeterminate = false

    fun shouldUpdateUi(nowMs: Long, progressPercentage: Float): Boolean {
        val isFirstDeterminate = !sawDeterminate && progressPercentage >= 0f
        if (progressPercentage >= 0f) sawDeterminate = true
        if (isFirstDeterminate || progressPercentage >= 100f || nowMs - lastUiMs >= uiIntervalMs) {
            lastUiMs = nowMs
            return true
        }
        return false
    }

    fun shouldUpdateNotification(nowMs: Long, progressPercentage: Float): Boolean {
        if (progressPercentage >= 100f || nowMs - lastNotificationMs >= notificationIntervalMs) {
            lastNotificationMs = nowMs
            return true
        }
        return false
    }
}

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
                .map { map ->
                    map.filterValues { it.downloadState !is Completed }
                        .mapValues { (_, state) ->
                            val ds = state.downloadState
                            if (ds is Running) {
                                state.copy(
                                    downloadState =
                                        ds.copy(progress = -1f, progressText = "")
                                )
                            } else {
                                state
                            }
                        }
                }
                .distinctUntilChanged()
                .collect {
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
        synchronized(taskStateLock) {
            taskList.forEach { (task, state) ->
                if (!taskStateMap.containsKey(task)) {
                    taskStateMap[task] = state
                }
            }
        }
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
        synchronized(taskStateLock) {
            val existing = taskStateMap[task]?.downloadState
            if (existing is DownloadState.Cancelable) return
            taskStateMap += task to state
        }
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

    private var Task.state: Task.State?
        get() = synchronized(taskStateLock) { taskStateMap[this] }
        set(value) {
            synchronized(taskStateLock) {
                if (value != null && taskStateMap.containsKey(this)) taskStateMap[this] = value
            }
        }

    private var Task.downloadState: DownloadState?
        get() = state?.downloadState
        set(value) {
            if (value != null) {
                updateTrackedTask(this) { it.copy(downloadState = value) }
            }
        }

    private var Task.info: VideoInfo?
        get() = state?.videoInfo
        set(value) {
            updateTrackedTask(this) { it.copy(videoInfo = value) }
        }

    private var Task.viewState: Task.ViewState?
        get() = state?.viewState
        set(value) {
            if (value != null) {
                updateTrackedTask(this) { it.copy(viewState = value) }
            }
        }

    private val Task.notificationId: Int
        get() = id.hashCode()

    /** Processes pending tasks, prioritizing downloads. */
    private fun doYourWork() {
        val toStart =
            synchronized(taskStateLock) {
                val running = taskStateMap.countRunning()
                val available = MAX_CONCURRENCY - running
                if (available <= 0) return@synchronized emptyList()
                taskStateMap.entries
                    .sortedBy { (_, state) -> state.downloadState }
                    .filter { (_, state) ->
                        state.downloadState == ReadyWithInfo || state.downloadState == Idle
                    }
                    .take(available)
                    .map { (task, state) -> task to state.downloadState }
            }
        toStart.forEach { (task, state) ->
            when (state) {
                Idle -> task.prepare()
                ReadyWithInfo -> task.download()
                else -> Unit
            }
        }
    }

    private fun Task.prepare() {
        if (downloadState != Idle) return
        if (type is TypeInfo.CustomCommand) {
            execute()
        } else {
            fetchInfo()
        }
    }

    private fun Task.fetchInfo() {
        if (downloadState != Idle) return
        val xMedia = type as? TypeInfo.XMedia
        if (xMedia != null) {
            updateTrackedTask(this) {
                it.copy(
                    videoInfo = null,
                    viewState = Task.ViewState.fromXMedia(this, xMedia),
                    downloadState = ReadyWithInfo,
                )
            }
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
                synchronized(taskStateLock) {
                    val current = taskStateMap[task] ?: return@launch
                    val owner = current.downloadState as? FetchingInfo
                    if (owner?.job !== coroutineContext.job) return@launch
                    result.onSuccess { taskStateMap[task] = it }
                }
                result.onFailure { throwable ->
                    if (
                        throwable is YoutubeDL.CanceledException ||
                            throwable is CancellationException
                    ) {
                        return@onFailure
                    }
                    val errorState =
                        updateTrackedTask(task) { current ->
                            val owner = current.downloadState as? FetchingInfo
                            if (owner?.job !== coroutineContext.job) return@updateTrackedTask null
                            current.copy(
                                downloadState = Error(throwable = throwable, action = FetchInfo)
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
        val attached =
            updateTrackedTask(this) { current ->
                if (current.downloadState != Idle) return@updateTrackedTask null
                current.copy(downloadState = FetchingInfo(job = job, taskId = id))
            }
        if (attached != null) job.start() else job.cancel()
    }

    private fun Task.download() {
        val snapshot = state ?: return
        if (snapshot.downloadState != ReadyWithInfo) return
        val xMedia = type as? TypeInfo.XMedia ?: snapshot.fallbackVideo
        val videoInfo = snapshot.videoInfo
        if (xMedia == null && videoInfo == null) return
        if (type is TypeInfo.CustomCommand) {
            execute()
            return
        }
        val task = this
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val throttle = ProgressThrottle()
                val progressCallback: (Float, Long, String) -> Unit =
                    progress@{ progressPercentage, _, text ->
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (!throttle.shouldUpdateUi(now, progressPercentage)) return@progress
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
                        if (throttle.shouldUpdateNotification(now, progressPercentage)) {
                            NotificationUtil.notifyProgress(
                                notificationId = notificationId,
                                progress = progressPercentage.toInt(),
                                text = text,
                                title = updatedState.viewState.title,
                                taskId = id,
                            )
                        }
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
                        val primaryResult =
                            DownloadUtil.downloadVideo(
                                videoInfo = videoInfo,
                                taskId = id,
                                downloadPreferences = preferences,
                                progressCallback = progressCallback,
                            )
                        val primaryErr = primaryResult.exceptionOrNull()
                        if (
                            primaryErr != null &&
                                primaryErr is Exception &&
                                primaryErr !is YoutubeDL.CanceledException &&
                                primaryErr !is CancellationException
                        ) {
                            val fallback =
                                runCatching { task.resolveDownloadFallback() }.getOrNull()
                            if (fallback != null) {
                                updateTrackedTask(task) { current ->
                                    if (current.downloadState is Canceled) null
                                    else current.copy(fallbackVideo = fallback)
                                }
                                DownloadUtil.downloadXMedia(
                                    media = fallback,
                                    taskId = id,
                                    preferences = preferences,
                                    progressCallback = progressCallback,
                                )
                            } else {
                                primaryResult
                            }
                        } else {
                            primaryResult
                        }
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
                                            notificationId,
                                            this,
                                            PendingIntent.FLAG_IMMUTABLE or
                                                PendingIntent.FLAG_UPDATE_CURRENT,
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
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = throwable.stackTraceToString(),
                        )
                    }
            }
        val attached =
            updateTrackedTask(this) { current ->
                if (current.downloadState != ReadyWithInfo) return@updateTrackedTask null
                current.copy(downloadState = Running(job = job, taskId = id))
            }
        if (attached != null) job.start() else job.cancel()
    }

    private fun Task.cancelImpl(): Boolean {
        return when (val preState = downloadState) {
            is DownloadState.Cancelable -> {
                YoutubeDL.destroyProcessById(preState.taskId)
                DownloadUtil.cancelXMedia(preState.taskId)
                preState.job.cancel()
                val progress = if (preState is Running) preState.progress else null
                NotificationUtil.cancelNotification(notificationId)
                updateTrackedTask(this) {
                    it.copy(
                        downloadState =
                            DownloadState.Canceled(action = preState.action, progress = progress)
                    )
                }
                true
            }
            Idle -> {
                downloadState = DownloadState.Canceled(action = FetchInfo)
                true
            }
            ReadyWithInfo -> {
                downloadState = DownloadState.Canceled(action = Download)
                true
            }

            else -> {
                false
            }
        }
    }

    private fun Task.restartImpl() {
        updateTrackedTask(this) { current ->
            when (val preState = current.downloadState) {
                is DownloadState.Restartable -> {
                    // The media URL might have expired. Retry the post, not a stale CDN URL.
                    if (current.fallbackVideo != null) {
                        current.copy(downloadState = Idle, fallbackVideo = null)
                    } else {
                        current.copy(
                            downloadState =
                                when (preState.action) {
                                    Download -> ReadyWithInfo
                                    FetchInfo -> Idle
                                }
                        )
                    }
                }
                else -> null
            }
        }
    }

    /**
     * Execute a custom command task
     *
     * @see Task.TypeInfo.CustomCommand
     */
    private fun Task.execute() {
        if (downloadState != Idle) return
        val template = (type as? TypeInfo.CustomCommand)?.template ?: return
        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val throttle = ProgressThrottle()
                DownloadUtil.executeCustomCommandTask(url, id, template, preferences) {
                        progressPercentage,
                        _,
                        text ->
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (!throttle.shouldUpdateUi(now, progressPercentage)) return@executeCustomCommandTask
                        val progress = progressPercentage / 100f
                        updateTrackedTask(this@execute) { current ->
                            val preState =
                                current.downloadState as? Running
                                    ?: return@updateTrackedTask null
                            if (throttle.shouldUpdateNotification(now, progressPercentage)) {
                                NotificationUtil.makeNotificationForCustomCommand(
                                    notificationId = notificationId,
                                    taskId = id,
                                    progress = progressPercentage.toInt(),
                                    templateName = template.name,
                                    taskUrl = url,
                                    text = text,
                                )
                            }
                            current.copy(
                                downloadState =
                                    preState.copy(progress = progress, progressText = text)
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
                            updateTrackedTask(this@execute) { current ->
                                if (current.downloadState is Canceled) return@updateTrackedTask null
                                current.copy(
                                    downloadState = Error(throwable = throwable, action = Download)
                                )
                            } ?: return@onFailure
                        NotificationUtil.notifyError(
                            title = errorState.viewState.title,
                            textId = R.string.download_error_msg,
                            notificationId = notificationId,
                            report = throwable.stackTraceToString(),
                        )
                    }
                    .onSuccess {
                        val completedState =
                            updateTrackedTask(this@execute) { current ->
                                current.copy(downloadState = Completed(null))
                            } ?: return@onSuccess

                        val text = appContext.getString(R.string.status_completed)

                        NotificationUtil.finishNotification(
                            notificationId = notificationId,
                            title = completedState.viewState.title,
                            text = text,
                            intent = null,
                        )
                    }
            }
        val attached =
            updateTrackedTask(this) { current ->
                if (current.downloadState != Idle) return@updateTrackedTask null
                current.copy(downloadState = Running(job = job, taskId = id))
            }
        if (attached != null) job.start() else job.cancel()
    }
}

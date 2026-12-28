package com.junkfood.seal.ui.page.downloadv2

import com.junkfood.seal.download.Task
import com.junkfood.seal.download.Task.DownloadState.Canceled
import com.junkfood.seal.download.Task.DownloadState.Completed
import com.junkfood.seal.download.Task.DownloadState.Idle
import com.junkfood.seal.download.Task.DownloadState.Running
import com.junkfood.seal.download.Task.RestartableAction.Download
import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.util.DownloadUtil
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadQueueTasksTest {
    private val preferences = DownloadUtil.DownloadPreferences.EMPTY

    @Test
    fun queueFiltersKeepOnlyTasksForTheSelectedStatus() {
        val downloading = task("downloading")
        val canceled = task("canceled")
        val completed = task("completed")
        val states =
            linkedMapOf(
                downloading to state(Running(Job(), downloading.id, 0.3f)),
                canceled to state(Canceled(Download)),
                completed to state(Completed(null)),
            )

        assertEquals(listOf(downloading), visibleQueueTasks(states, Filter.Downloading))
        assertEquals(listOf(canceled), visibleQueueTasks(states, Filter.Canceled))
        assertEquals(listOf(completed), visibleQueueTasks(states, Filter.Finished))
        assertEquals(3, visibleQueueTasks(states, Filter.All).size)
    }

    @Test
    fun progressUpdatesDoNotChangeTheOrderOfRunningTasks() {
        val first = task("first")
        val second = task("second")
        val initial =
            linkedMapOf(
                first to state(Running(Job(), first.id, 0.1f)),
                second to state(Running(Job(), second.id, 0.8f)),
            )
        val updated =
            linkedMapOf(
                first to state(Running(Job(), first.id, 0.9f)),
                second to state(Running(Job(), second.id, 0.2f)),
            )

        assertEquals(visibleQueueTasks(initial, Filter.All), visibleQueueTasks(updated, Filter.All))
    }

    @Test
    fun queueMediaCountsGroupImagesAndVideosCorrectly() {
        val video = task("video")
        val gif = task("gif")
        val image = task("image")
        val audio = task("audio", preferences.copy(extractAudio = true))
        val pending = task("pending")
        val states =
            linkedMapOf(
                video to state(Idle, Task.ViewState(mediaKind = XMediaKind.VIDEO)),
                gif to state(Idle, Task.ViewState(mediaKind = XMediaKind.GIF)),
                image to state(Idle, Task.ViewState(mediaKind = XMediaKind.IMAGE)),
                audio to state(Idle),
                pending to state(Idle),
            )

        assertEquals(
            QueueMediaCounts(video = 1, audio = 1, image = 1, gif = 1),
            queueMediaCounts(states.keys.toList(), states),
        )
    }

    @Test
    fun unknownOrOutOfRangeProgressNeverFeedsAnInvalidRing() {
        assertNull(queueProgress(-1f))
        assertNull(queueProgress(Float.NaN))
        assertNull(queueProgress(Float.POSITIVE_INFINITY))
        assertEquals(0.4f, queueProgress(0.4f))
        assertEquals(1f, queueProgress(1.25f))
    }

    private fun task(
        name: String,
        taskPreferences: DownloadUtil.DownloadPreferences = preferences,
    ) = Task(url = "https://example.com/$name", preferences = taskPreferences, id = name)

    private fun state(
        downloadState: Task.DownloadState,
        viewState: Task.ViewState = Task.ViewState(),
    ) = Task.State(downloadState = downloadState, videoInfo = null, viewState = viewState)
}

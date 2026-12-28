package com.junkfood.seal.download

import com.junkfood.seal.database.objects.CommandTemplate
import com.junkfood.seal.util.DownloadUtil
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskSerializationTest {
    private val json = Json {
        ignoreUnknownKeys = true
        allowStructuredMapKeys = true
    }

    @Test
    fun polymorphicTaskStatesUseStableSerialNames() {
        val urlTask =
            Task(
                url = "https://x.com/SpaceX/status/2080826996490199070",
                type = Task.TypeInfo.URL,
                preferences = DownloadUtil.DownloadPreferences.EMPTY,
            )
        val xTask =
            Task(
                url = "https://x.com/kuyacoy/status/1581185279376838657",
                type =
                    Task.TypeInfo.XMedia(
                        mediaUrl = "https://pbs.twimg.com/media/sample.jpg",
                        mediaKind = XMediaKind.IMAGE,
                        statusId = "1581185279376838657",
                        author = "kuyacoy",
                        index = 1,
                    ),
                preferences = DownloadUtil.DownloadPreferences.EMPTY,
            )
        val map =
            linkedMapOf(
                urlTask to
                    Task.State(
                        downloadState = Task.DownloadState.Canceled(Task.RestartableAction.Download),
                        videoInfo = null,
                        viewState = Task.ViewState(title = "video"),
                    ),
                xTask to
                    Task.State(
                        downloadState = Task.DownloadState.Completed("/storage/emulated/0/Download/Harbor/a.jpg"),
                        videoInfo = null,
                        viewState = Task.ViewState.fromXMedia(xTask, xTask.type as Task.TypeInfo.XMedia),
                    ),
            )

        val encodedUrlType = json.encodeToString<Task.TypeInfo>(Task.TypeInfo.URL)
        val encodedXType = json.encodeToString<Task.TypeInfo>(xTask.type)
        assertEquals("""{"type":"url"}""", encodedUrlType)
        assertTrue(encodedXType.startsWith("""{"type":"x_media","""))

        val encoded = json.encodeToString<Map<Task, Task.State>>(map)
        assertTrue(encoded.contains(""""type":"canceled""""))
        assertTrue(encoded.contains(""""type":"completed""""))
        assertTrue(encoded.contains(""""action":{"type":"download"}"""))

        val decoded = json.decodeFromString<Map<Task, Task.State>>(encoded)
        assertEquals(2, decoded.size)
        assertEquals(map.keys, decoded.keys)
    }

    @Test
    fun backupTemplateDeduplicationKeepsOnlyNewTemplates() {
        val existing = listOf(CommandTemplate(id = 1, name = "A", template = "-f best"))
        val backup =
            listOf(
                CommandTemplate(id = 1, name = "A", template = "-f best"),
                CommandTemplate(id = 2, name = "B", template = "-x"),
            )
        val toInsert = backup.filterNot { existing.contains(it) }.map { it.copy(id = 0) }
        assertEquals(1, toInsert.size)
        assertEquals("B", toInsert.first().name)
        assertEquals(0, toInsert.first().id)
    }
}

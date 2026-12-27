package com.junkfood.seal.download

import com.junkfood.seal.download.Task.TypeInfo.XMedia
import com.junkfood.seal.util.DownloadUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

class TaskIdTest {
    @Test
    fun distinctMediaUrlsWithCollidingJvmHashesKeepDistinctQueueIds() {
        val firstUrl = "Aa"
        val secondUrl = "BB"
        assertEquals(firstUrl.hashCode(), secondUrl.hashCode())

        val first =
            Task(
                url = "https://x.com/alice/status/123/photo/1",
                type =
                    XMedia(
                        mediaUrl = firstUrl,
                        mediaKind = XMediaKind.IMAGE,
                        statusId = "123",
                        index = 1,
                    ),
                preferences = DownloadUtil.DownloadPreferences.EMPTY,
            )
        val second =
            Task(
                url = first.url,
                type =
                    XMedia(
                        mediaUrl = secondUrl,
                        mediaKind = XMediaKind.IMAGE,
                        statusId = "123",
                        index = 1,
                    ),
                preferences = DownloadUtil.DownloadPreferences.EMPTY,
            )

        assertNotEquals(first.id, second.id)
        assertEquals(2, setOf(first, second).size)
        assertEquals(first.id, first.copy().id)

        val firstSavedWithOldId = first.copy(id = "legacy-colliding-id")
        val secondSavedWithOldId = second.copy(id = "legacy-colliding-id")
        val migrated = listOf(firstSavedWithOldId, secondSavedWithOldId).map(Task::withStableId)

        assertNotSame(migrated[0], migrated[1])
        assertNotEquals(migrated[0].id, migrated[1].id)
    }
}

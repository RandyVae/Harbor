package com.junkfood.seal.download

import com.junkfood.seal.download.Task.TypeInfo.XMedia
import com.junkfood.seal.util.DownloadUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

        val differentPreferences =
            Task(
                url = first.url,
                type = first.type,
                preferences = DownloadUtil.DownloadPreferences.EMPTY.copy(extractAudio = true),
            )
        assertNotEquals(first.id, differentPreferences.id)

        val firstSavedWithOldId = first.copy(id = "legacy-colliding-id")
        val secondSavedWithOldId = second.copy(id = "legacy-colliding-id")
        val migrated =
            linkedMapOf(firstSavedWithOldId to Unit, secondSavedWithOldId to Unit).mapKeys {
                (task, _) ->
                task.withStableId()
            }

        assertEquals(2, migrated.size)
        assertNotEquals(migrated.keys.first().id, migrated.keys.last().id)

        val sameMediaWithDifferentMetadata =
            first.copy(
                id = "legacy-colliding-id",
                type =
                    XMedia(
                        mediaUrl = firstUrl,
                        mediaKind = XMediaKind.IMAGE,
                        statusId = "123",
                        author = "different author",
                        index = 1,
                    ),
            )
        val migratedMetadata =
            linkedMapOf(firstSavedWithOldId to Unit, sameMediaWithDifferentMetadata to Unit)
                .mapKeys { (task, _) -> task.withStableId() }

        assertEquals(2, migratedMetadata.size)
        assertNotEquals(migratedMetadata.keys.first().id, migratedMetadata.keys.last().id)
    }
}

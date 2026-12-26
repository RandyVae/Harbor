package com.junkfood.seal.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class XMediaOutputFileTest {
    @Test
    fun videoKeepsOnlyActualMergedPathsInsideTheDownloadDirectory() {
        val root = kotlin.io.path.createTempDirectory("harbor").toFile()
        try {
            val directory = File(root, "Harbor").apply { mkdir() }
            val merged = File(directory, "中文标题 [123].mp4").apply { writeText("video") }
            val outside = File(root, "other.mp4").apply { writeText("outside") }
            val output = listOf(
                "[download] 100%",
                "HarborFile=$merged",
                "HarborFile=$merged",
                "HarborFile=$directory/../${outside.name}",
                "HarborFile=$directory/missing.mp4",
            ).joinToString("\n")
            assertEquals(listOf(merged.path), DownloadUtil.completedXVideoPaths(output, directory))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun differentMediaTypesCanShareAStatusBasename() {
        assertEquals(
            "harbor-123.gif",
            DownloadUtil.xMediaOutputFileName(
                baseName = "harbor-123",
                extension = "gif",
                existingNames = setOf("harbor-123.jpg", "harbor-123.mp4"),
            ),
        )
    }

    @Test
    fun completedDownloadsArePreservedWhenTheSameMediaIsSavedAgain() {
        assertEquals(
            "harbor-123 (2).jpg",
            DownloadUtil.xMediaOutputFileName(
                baseName = "harbor-123",
                extension = "jpg",
                existingNames = setOf("harbor-123.jpg"),
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidFileExtensionsAreRejected() {
        DownloadUtil.xMediaOutputFileName(
            baseName = "harbor-123",
            extension = "../jpg",
            existingNames = emptySet(),
        )
    }
}

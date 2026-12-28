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

    @Test
    fun duplicateXVideoFromStagingMovesToNewDisambiguatedMp4Path() {
        val root = kotlin.io.path.createTempDirectory("harbor-dup-video").toFile()
        try {
            val outputDir = File(root, "Harbor").apply { mkdir() }
            val stagingDir = File(outputDir, ".harbor-x-staging/run2").apply { mkdirs() }
            val existing = File(outputDir, "SpaceX [2080826996490199070].mp4").apply {
                writeText("first")
            }
            val staged = File(stagingDir, "SpaceX [2080826996490199070].mp4").apply {
                writeText("second")
            }

            val moved =
                DownloadUtil.moveCompletedXMedia(
                    downloadedFile = staged,
                    outputDirectory = outputDir,
                    baseName = staged.nameWithoutExtension,
                )

            assertEquals("SpaceX [2080826996490199070] (2).mp4", moved.name)
            assertEquals("first", existing.readText())
            assertEquals("second", moved.readText())
        } finally {
            root.deleteRecursively()
        }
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

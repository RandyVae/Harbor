package com.junkfood.seal.download

import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FORMAT_COMPATIBILITY
import com.junkfood.seal.util.FORMAT_QUALITY
import com.junkfood.seal.util.RES_1080P
import com.junkfood.seal.util.VideoClip
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class XVideoFallbackTest {
    private val url = "https://x.com/author/status/123456789"
    private val defaults =
        DownloadUtil.DownloadPreferences.EMPTY.copy(
            outputTemplate = DownloadUtil.OUTPUT_TEMPLATE_ID,
            videoFormat = FORMAT_QUALITY,
            embedMetadata = true,
            concurrentFragments = 8,
        )
    private val task = Task(url = url, preferences = defaults)
    private val media =
        Task.TypeInfo.XMedia(
            mediaUrl = "https://video.twimg.com/ext_tw_video/100/vid/clip.mp4?tag=1",
            mediaKind = XMediaKind.VIDEO,
            statusId = "123456789",
        )
    private val biliMedia =
        Task.TypeInfo.XMedia(
            mediaUrl = "https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/clip.m4s",
            mediaKind = XMediaKind.VIDEO,
            statusId = "BV1ZNfwYWEvZ",
            author = "Dancer",
            title = "Dance Clip",
            isDirectMedia = true,
            referer = "https://www.bilibili.com/video/BV1ZNfwYWEvZ/",
            useChunkedRange = true,
        )
    private val failure = IllegalStateException("X metadata unavailable")

    @Test
    fun successfulMetadataKeepsTheOriginalVideoAndSkipsTheResolver() {
        val info = VideoInfo(originalUrl = url)
        val state =
            task.readyVideoState(Result.success(info)) { error("Already resolved") }.getOrThrow()

        assertSame(info, state.videoInfo)
        assertNull(state.fallbackVideo)
    }

    @Test
    fun failedMetadataUsesDirectVideoWithRelaxedUserPreferences() {
        val relaxedCases =
            listOf(
                task,
                task.copy(url = "$url/video/1"),
                task.copy(preferences = defaults.copy(proxy = true, proxyUrl = "http://127.0.0.1:7890")),
                task.copy(preferences = defaults.copy(videoResolution = RES_1080P)),
                task.copy(preferences = defaults.copy(videoFormat = FORMAT_COMPATIBILITY)),
                task.copy(preferences = defaults.copy(privateMode = true)),
                task.copy(preferences = defaults.copy(embedThumbnail = true)),
                task.copy(preferences = defaults.copy(aria2c = true)),
            )
        for (candidate in relaxedCases) {
            var calls = 0
            val state =
                candidate.readyVideoState(
                    Result.failure(failure),
                    resolve = {
                        calls++
                        listOf(media)
                    },
                ).getOrThrow()

            assertEquals(1, calls)
            assertEquals(Task.DownloadState.ReadyWithInfo, state.downloadState)
            assertEquals(XMediaKind.VIDEO, state.viewState.mediaKind)
            assertEquals(media, state.fallbackVideo)
        }
    }

    @Test
    fun indexedVideoUrlSelectsMatchingVideoFromMultiVideoPost() {
        val second = media.copy(mediaUrl = "https://video.twimg.com/amplify_video/200/vid/second.mp4", index = 2)
        val indexedTask = task.copy(url = "$url/video/2")
        val state =
            indexedTask.readyVideoState(
                Result.failure(failure),
                resolve = { listOf(media, second) },
            ).getOrThrow()

        assertEquals(second, state.fallbackVideo)
    }

    @Test
    fun bilibiliFailureFallsBackToNativeProgressiveResolver() {
        val biliTask = Task(url = "https://www.bilibili.com/video/BV1ZNfwYWEvZ/", preferences = defaults)
        var biliCalls = 0
        val state =
            biliTask.readyVideoState(
                Result.failure(IllegalStateException("HTTP 412")),
                resolve = { error("Should not call X resolver") },
                resolveBilibili = {
                    biliCalls++
                    biliMedia
                },
            ).getOrThrow()

        assertEquals(1, biliCalls)
        assertEquals(biliMedia, state.fallbackVideo)
        assertEquals("BiliBili", state.viewState.extractorKey)
        assertEquals("Dance Clip", state.viewState.title)
    }

    @Test
    fun cancellationAndIncompatibleTasksNeverContactPublicResolvers() {
        var calls = 0
        listOf(CancellationException(), YoutubeDL.CanceledException()).forEach { cancel ->
            val canceled = task.readyVideoState(
                Result.failure(cancel),
                resolve = {
                    calls++
                    listOf(media)
                },
            )
            assertSame(cancel, canceled.exceptionOrNull())
        }

        val ineligible =
            listOf(
                task.copy(url = "https://example.com/name/status/123"),
                task.copy(url = "$url/photo/1"),
                task.copy(type = Task.TypeInfo.Playlist(1)),
                task.copy(preferences = defaults.copy(cookies = true)),
                task.copy(preferences = defaults.copy(extractAudio = true)),
                task.copy(preferences = defaults.copy(formatIdString = "manual")),
                task.copy(preferences = defaults.copy(videoClips = listOf(VideoClip(1, 2)))),
                task.copy(preferences = defaults.copy(useDownloadArchive = true)),
                task.copy(preferences = defaults.copy(downloadSubtitle = true)),
                task.copy(preferences = defaults.copy(mergeToMkv = true)),
            )
        ineligible.forEach { candidate ->
            val result = candidate.readyVideoState(
                Result.failure(failure),
                resolve = {
                    calls++
                    listOf(media)
                },
                resolveBilibili = {
                    calls++
                    biliMedia
                },
            )
            assertSame(failure, result.exceptionOrNull())
        }
        assertEquals(0, calls)
    }

    @Test
    fun ambiguousOrUnrelatedResultsDoNotReplaceTheOriginalError() {
        listOf(
                emptyList(),
                listOf(media, media.copy(index = 2)),
                listOf(media.copy(statusId = "999")),
                listOf(media.copy(mediaKind = XMediaKind.GIF)),
                listOf(media.copy(mediaUrl = "https://video.twimg.com/tweet_video/loop.mp4")),
                listOf(media.copy(mediaUrl = "https://elsewhere.test/movie.mp4")),
            )
            .forEach { candidates ->
                val result = task.readyVideoState(
                    Result.failure(failure),
                    resolve = { candidates },
                )
                assertSame(failure, result.exceptionOrNull())
            }
        assertTrue(biliMedia.useChunkedRange)
    }

    @Test
    fun resolverFailurePreservesBothErrors() {
        val secondary = IllegalStateException("No public media")
        val result = task.readyVideoState(
            Result.failure(failure),
            resolve = { throw secondary },
        )

        assertSame(failure, result.exceptionOrNull())
        assertSame(secondary, failure.suppressed.single())
    }
}

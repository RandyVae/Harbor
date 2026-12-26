package com.junkfood.seal.download

import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FORMAT_QUALITY
import com.junkfood.seal.util.VideoClip
import com.junkfood.seal.util.VideoInfo
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun failedMetadataUsesOneDirectVideoOnTheOriginalPost() {
        var calls = 0
        val state =
            task.readyVideoState(Result.failure(failure)) {
                assertEquals(url, it)
                calls++
                listOf(media)
            }.getOrThrow()

        assertEquals(1, calls)
        assertEquals(Task.DownloadState.ReadyWithInfo, state.downloadState)
        assertEquals(url, state.viewState.url)
        assertEquals(XMediaKind.VIDEO, state.viewState.mediaKind)
        assertEquals(media, state.fallbackVideo)
    }

    @Test
    fun cancellationAndNonDefaultTasksNeverContactPublicResolvers() {
        var calls = 0
        listOf(CancellationException(), YoutubeDL.CanceledException()).forEach { cancel ->
            val canceled = task.readyVideoState(Result.failure(cancel)) {
                calls++
                listOf(media)
            }
            assertSame(cancel, canceled.exceptionOrNull())
        }

        val ineligible =
            listOf(
                task.copy(url = "https://example.com/name/status/123"),
                task.copy(url = "$url/video/2"),
                task.copy(url = "$url/photo/1"),
                task.copy(type = Task.TypeInfo.Playlist(1)),
                task.copy(preferences = defaults.copy(cookies = true)),
                task.copy(preferences = defaults.copy(proxy = true)),
                task.copy(preferences = defaults.copy(privateMode = true)),
                task.copy(preferences = defaults.copy(extractAudio = true)),
                task.copy(preferences = defaults.copy(formatIdString = "manual")),
                task.copy(preferences = defaults.copy(videoClips = listOf(VideoClip(1, 2)))),
                task.copy(preferences = defaults.copy(useDownloadArchive = true)),
            )
        ineligible.forEach { candidate ->
            val result = candidate.readyVideoState(Result.failure(failure)) {
                calls++
                listOf(media)
            }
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
                val result = task.readyVideoState(Result.failure(failure)) { candidates }
                assertSame(failure, result.exceptionOrNull())
            }
    }

    @Test
    fun resolverFailurePreservesBothErrors() {
        val secondary = IllegalStateException("No public media")
        val result = task.readyVideoState(Result.failure(failure)) { throw secondary }

        assertSame(failure, result.exceptionOrNull())
        assertSame(secondary, failure.suppressed.single())
    }
}

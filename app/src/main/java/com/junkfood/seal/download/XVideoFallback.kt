package com.junkfood.seal.download

import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.FORMAT_QUALITY
import com.junkfood.seal.util.NOT_SPECIFIED
import com.junkfood.seal.util.VideoInfo
import com.junkfood.seal.util.XMediaResolver
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// An indexed X URL counts photos as well as videos. Filtered video results lose those positions.
private val unindexedPost = Regex("^/(?:[A-Za-z0-9_]{1,15}|i/web)/status/[0-9]{1,20}/?$")

internal fun Task.allowsPublicVideoFallback(): Boolean {
    if (type != Task.TypeInfo.URL || !XMediaResolver.isXStatusUrl(url)) return false
    val post = url.toHttpUrlOrNull() ?: return false
    if (!post.isHttps || post.port != 443 || !unindexedPost.matches(post.encodedPath)) return false
    return with(preferences) {
        !extractAudio && !downloadPlaylist && !cookies && !proxy && !privateMode &&
            !privateDirectory && !useDownloadArchive && !splitByChapter && videoClips.isEmpty() &&
            formatIdString.isBlank() && !mergeToMkv && !mergeAudioStream && !downloadSubtitle &&
            !createThumbnail && !embedThumbnail && !rateLimit && !sponsorBlock && !formatSorting &&
            !subdirectoryExtractor && !restrictFilenames && !aria2c && newTitle.isBlank() &&
            videoResolution == NOT_SPECIFIED &&
            (videoFormat == NOT_SPECIFIED || videoFormat == FORMAT_QUALITY) &&
            (outputTemplate.isEmpty() || outputTemplate == DownloadUtil.OUTPUT_TEMPLATE_ID)
    }
}

/** Resolve metadata for the existing queue entry. Never retry a download that has started. */
internal fun Task.readyVideoState(
    metadata: Result<VideoInfo>,
    resolve: (String) -> List<Task.TypeInfo.XMedia> = {
        XMediaResolver.resolve(it, XMediaKind.VIDEO)
    },
): Result<Task.State> {
    val failure = metadata.exceptionOrNull()
    if (failure == null) {
        val info = metadata.getOrThrow()
        return Result.success(
            Task.State(Task.DownloadState.ReadyWithInfo, info, Task.ViewState.fromVideoInfo(info))
        )
    }
    if (
        failure !is Exception ||
            failure is CancellationException ||
            failure is YoutubeDL.CanceledException ||
            !allowsPublicVideoFallback()
    ) return Result.failure(failure)

    val video =
        try {
            resolve(url).singleOrNull()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (secondary: Exception) {
            if (secondary !== failure) failure.addSuppressed(secondary)
            return Result.failure(failure)
        }
    if (video == null || video.statusId != XMediaResolver.statusId(url) || !video.isPublicVideo()) {
        return Result.failure(failure)
    }
    return Result.success(
        Task.State(
            downloadState = Task.DownloadState.ReadyWithInfo,
            videoInfo = null,
            viewState = Task.ViewState.fromXMedia(this, video),
            fallbackVideo = video,
        )
    )
}

private fun Task.TypeInfo.XMedia.isPublicVideo(): Boolean {
    val media = mediaUrl.toHttpUrlOrNull() ?: return false
    // Some public metadata APIs also put animated GIF previews in their video collection.
    return mediaKind == XMediaKind.VIDEO &&
        media.isHttps && media.host == "video.twimg.com" && media.port == 443 &&
        media.pathSegments.firstOrNull() in setOf("ext_tw_video", "amplify_video") &&
        media.encodedPath.endsWith(".mp4", ignoreCase = true)
}

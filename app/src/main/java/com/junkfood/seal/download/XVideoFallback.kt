package com.junkfood.seal.download

import com.junkfood.seal.util.BilibiliMediaResolver
import com.junkfood.seal.util.DownloadUtil
import com.junkfood.seal.util.VideoInfo
import com.junkfood.seal.util.XMediaResolver
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val fallbackPostPath =
    Regex("^/(?:[A-Za-z0-9_]{1,15}|i/web|i)/status/[0-9]{1,20}(?:/video/([0-9]{1,2}))?/?$")

internal fun xVideoIndexFromPath(url: String): Int? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    return fallbackPostPath.matchEntire(parsed.encodedPath)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

private fun DownloadUtil.DownloadPreferences.allowsDirectFallback(): Boolean =
    !extractAudio &&
        !downloadPlaylist &&
        !cookies &&
        !useDownloadArchive &&
        !splitByChapter &&
        videoClips.isEmpty() &&
        formatIdString.isBlank() &&
        !mergeToMkv &&
        !mergeAudioStream &&
        !downloadSubtitle

internal fun Task.allowsPublicVideoFallback(): Boolean {
    if (type != Task.TypeInfo.URL || !XMediaResolver.isXStatusUrl(url)) return false
    val post = url.toHttpUrlOrNull() ?: return false
    if (!post.isHttps || post.port != 443 || !fallbackPostPath.matches(post.encodedPath)) return false
    return preferences.allowsDirectFallback()
}

internal fun Task.allowsBilibiliFallback(): Boolean {
    if (type != Task.TypeInfo.URL || !DownloadUtil.isBilibiliRequest(url)) return false
    return preferences.allowsDirectFallback()
}

/** Resolve direct-stream fallback for X or Bilibili when yt-dlp metadata fetch or download fails. */
internal fun Task.resolveDownloadFallback(
    resolveX: (String) -> List<Task.TypeInfo.XMedia> = {
        XMediaResolver.resolve(
            it,
            XMediaKind.VIDEO,
            proxyEnabled = preferences.proxy,
            proxyUrl = preferences.proxyUrl,
        )
    },
    resolveBilibili: (String) -> Task.TypeInfo.XMedia = {
        BilibiliMediaResolver.resolve(
            it,
            proxyEnabled = preferences.proxy,
            proxyUrl = preferences.proxyUrl,
        )
    },
): Task.TypeInfo.XMedia? {
    if (allowsPublicVideoFallback()) {
        val videoIndex = xVideoIndexFromPath(url)
        val candidates = resolveX(url)
        val video =
            if (videoIndex != null && videoIndex >= 1) {
                candidates.getOrNull(videoIndex - 1)
            } else {
                candidates.singleOrNull()
            }
        if (video != null && video.statusId == XMediaResolver.statusId(url) && video.isPublicVideo()) {
            return video
        }
        return null
    }
    if (allowsBilibiliFallback()) {
        return resolveBilibili(url)
    }
    return null
}

/** Resolve metadata for the existing queue entry. Never retry a download that has started. */
internal fun Task.readyVideoState(
    metadata: Result<VideoInfo>,
    resolve: (String) -> List<Task.TypeInfo.XMedia> = {
        XMediaResolver.resolve(
            it,
            XMediaKind.VIDEO,
            proxyEnabled = preferences.proxy,
            proxyUrl = preferences.proxyUrl,
        )
    },
    resolveBilibili: (String) -> Task.TypeInfo.XMedia = {
        BilibiliMediaResolver.resolve(
            it,
            proxyEnabled = preferences.proxy,
            proxyUrl = preferences.proxyUrl,
        )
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
            (!allowsPublicVideoFallback() && !allowsBilibiliFallback())
    ) return Result.failure(failure)

    val fallback =
        try {
            resolveDownloadFallback(resolveX = resolve, resolveBilibili = resolveBilibili)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (secondary: Exception) {
            if (secondary !== failure) failure.addSuppressed(secondary)
            return Result.failure(failure)
        } ?: return Result.failure(failure)

    return Result.success(
        Task.State(
            downloadState = Task.DownloadState.ReadyWithInfo,
            videoInfo = null,
            viewState = Task.ViewState.fromXMedia(this, fallback),
            fallbackVideo = fallback,
        )
    )
}

private fun Task.TypeInfo.XMedia.isPublicVideo(): Boolean {
    val media = mediaUrl.toHttpUrlOrNull() ?: return false
    // Exclude animated GIF previews under `/tweet_video/`.
    val path = media.encodedPath.lowercase()
    return mediaKind == XMediaKind.VIDEO &&
        media.isHttps &&
        media.host == "video.twimg.com" &&
        media.port == 443 &&
        media.pathSegments.firstOrNull() != "tweet_video" &&
        (path.endsWith(".mp4") || path.endsWith(".m3u8"))
}

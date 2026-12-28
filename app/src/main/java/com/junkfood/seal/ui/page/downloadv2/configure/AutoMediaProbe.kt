package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.util.NetworkUtil
import com.junkfood.seal.util.isBilibiliPageHost
import com.junkfood.seal.util.isPublicMediaHost
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

internal data class AutoMediaDetection(val kind: XMediaKind, val isDirectMedia: Boolean)

private val autoMediaProbeClient =
    NetworkUtil.sharedClient
        .newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(6, TimeUnit.SECONDS)
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

/** Prefer successful response metadata over misleading URL suffixes. */
internal suspend fun detectAutoMedia(url: String): AutoMediaDetection? =
    withContext(Dispatchers.IO) {
        val parsed = url.toHttpUrlOrNull() ?: return@withContext null
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return@withContext null
        }
        if (!isPublicMediaHost(parsed.host)) return@withContext null
        if (isBilibiliPageHost(parsed.host)) return@withContext null

        val contentType = responseContentType(url)
        autoMediaDetection(url, contentType)
    }

internal fun autoMediaDetection(url: String, contentType: String? = null): AutoMediaDetection? {
    val kind = autoMediaKind(url, contentType) ?: return null
    return detection(url, kind, contentType)
}

private fun detection(url: String, kind: XMediaKind, contentType: String?): AutoMediaDetection {
    val parsed = requireNotNull(url.toHttpUrlOrNull())
    val animatedGifVideo =
        parsed.host == "video.twimg.com" &&
            parsed.port == 443 &&
            contentType?.startsWith("image/", ignoreCase = true) != true &&
            parsed.pathSegments.firstOrNull() == "tweet_video" &&
            parsed.pathSegments.lastOrNull()?.endsWith(".mp4", ignoreCase = true) == true
    val isDirectMedia =
        kind == XMediaKind.IMAGE ||
            (kind == XMediaKind.GIF && !animatedGifVideo) ||
            kind == XMediaKind.VIDEO
    return AutoMediaDetection(kind = kind, isDirectMedia = isDirectMedia)
}

private fun responseContentType(url: String): String? {
    val head = Request.Builder().url(url).head().header("Accept-Encoding", "identity").build()
    val headResponse = runCatching { autoMediaProbeClient.newCall(head).execute() }.getOrNull()
    if (headResponse != null) {
        headResponse.use { response ->
            val type = response.body.contentType()?.toString()
            if (
                response.isSuccessful &&
                    !type.isNullOrBlank() &&
                    !type.substringBefore(';').equals("application/octet-stream", ignoreCase = true)
            )
                return type
            if (response.isRedirect) return null
        }
    }

    val rangedGet =
        Request.Builder()
            .url(url)
            .get()
            .header("Range", "bytes=0-0")
            .header("Accept-Encoding", "identity")
            .build()
    return runCatching {
            autoMediaProbeClient.newCall(rangedGet).execute().use { response ->
                if (response.isSuccessful) response.body.contentType()?.toString() else null
            }
        }
        .getOrNull()
}

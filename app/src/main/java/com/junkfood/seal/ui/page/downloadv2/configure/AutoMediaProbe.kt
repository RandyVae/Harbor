package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class AutoMediaDetection(val kind: XMediaKind, val isDirectMedia: Boolean)

private val autoMediaProbeClient =
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(12, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

/** Checks a recognizable URL first, then asks the origin for its response media type. */
internal suspend fun detectAutoMedia(url: String): AutoMediaDetection? =
    withContext(Dispatchers.IO) {
        val knownDetection = autoMediaDetection(url)
        if (knownDetection != null) return@withContext knownDetection

        val parsed = url.toHttpUrlOrNull() ?: return@withContext null
        if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return@withContext null
        }
        if (!isProbeHostAllowed(parsed.host)) return@withContext null

        val contentType = responseContentType(url) ?: return@withContext null
        autoMediaDetection(url, contentType)
    }

internal fun autoMediaDetection(url: String, contentType: String? = null): AutoMediaDetection? {
    val kind = autoMediaKind(url, contentType) ?: return null
    return detection(url, kind)
}

private fun isProbeHostAllowed(host: String): Boolean {
    val normalized = host.lowercase().trimEnd('.')
    if (
        normalized == "localhost" ||
            normalized.endsWith(".localhost") ||
            normalized.endsWith(".local") ||
            normalized.endsWith(".internal")
    )
        return false
    val isAddressLiteral =
        normalized.startsWith("[") ||
            normalized.contains(':') ||
            (normalized.any(Char::isDigit) && normalized.all { it.isDigit() || it == '.' })
    if (!isAddressLiteral) return true
    return runCatching {
            val address =
                java.net.InetAddress.getByName(normalized.removePrefix("[").removeSuffix("]"))
            !address.isAnyLocalAddress &&
                !address.isLoopbackAddress &&
                !address.isLinkLocalAddress &&
                !address.isSiteLocalAddress
        }
        .getOrDefault(false)
}

private fun detection(url: String, kind: XMediaKind): AutoMediaDetection {
    val parsed = requireNotNull(url.toHttpUrlOrNull())
    val animatedGifVideo =
        parsed.host == "video.twimg.com" &&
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
            if (response.code !in setOf(405, 501) && !type.isNullOrBlank()) return type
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
                response.body.contentType()?.toString()
            }
        }
        .getOrNull()
}

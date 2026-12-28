package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Classifies direct media only. Post URLs still need the site's metadata extractor. */
internal fun autoMediaKind(url: String, contentType: String? = null): XMediaKind? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    if (!parsed.isHttps || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null

    val mime = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    val file = parsed.pathSegments.last().lowercase()
    // X serves looping GIF animations as MP4, even when Content-Type is video/mp4.
    val gifVideo =
        parsed.host == "video.twimg.com" &&
            parsed.port == 443 &&
            parsed.pathSegments.first() == "tweet_video" &&
            file.endsWith(".mp4")

    return when {
        mime == "image/gif" -> XMediaKind.GIF
        mime.startsWith("image/") && mime.length > 6 -> XMediaKind.IMAGE
        gifVideo && mime in setOf("", "video/mp4", "application/octet-stream") -> XMediaKind.GIF
        mime.startsWith("video/") && mime.length > 6 -> XMediaKind.VIDEO
        mime.isNotEmpty() && mime != "application/octet-stream" -> null
        else -> {
            val name = if (parsed.host == "pbs.twimg.com") file.substringBefore(':') else file
            val extension = name.substringAfterLast('.', "")
            val format = parsed.queryParameter("format")?.lowercase()
            when (extension.ifEmpty { format.orEmpty() }) {
                "gif" -> XMediaKind.GIF
                "jpg",
                "jpeg",
                "png",
                "webp",
                "avif",
                "heic",
                "heif",
                "bmp",
                "tif",
                "tiff" -> XMediaKind.IMAGE
                "mp4",
                "mov",
                "webm",
                "m4v",
                "mkv",
                "avi",
                "3gp",
                "mpeg",
                "mpg" -> XMediaKind.VIDEO
                else -> null
            }
        }
    }
}

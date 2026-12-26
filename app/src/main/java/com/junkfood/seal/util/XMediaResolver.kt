package com.junkfood.seal.util

import com.junkfood.seal.download.Task
import com.junkfood.seal.download.XMediaKind
import java.lang.Math.floor
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

object XMediaResolver {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).build()
    private val statusPath = Regex("/(?:[^/]+/status|i/web/status)/([0-9]+)(?:/|$)")

    fun isXStatusUrl(url: String): Boolean = statusId(url) != null

    fun statusId(url: String): String? {
        val parsed = runCatching { url.toHttpUrl() }.getOrNull() ?: return null
        val host = parsed.host.lowercase()
        if (host !in X_HOSTS) return null
        return statusPath.find(parsed.encodedPath)?.groupValues?.getOrNull(1)
    }

    fun resolve(url: String, mediaKind: XMediaKind): List<Task.TypeInfo.XMedia> {
        val id = statusId(url) ?: error("Enter a public X or Twitter post URL.")
        val requestUrl =
            "https://cdn.syndication.twimg.com/tweet-result" +
                "?id=$id&lang=en&token=${syndicationToken(id)}"
        val request = Request.Builder().url(requestUrl).header("User-Agent", "Googlebot").build()
        val body =
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "X media details are unavailable (HTTP ${response.code})."
                }
                response.body?.string() ?: error("X returned an empty media response.")
            }
        return parseMedia(url, id, body, mediaKind)
    }

    internal fun parseMedia(
        statusUrl: String,
        statusId: String,
        body: String,
        mediaKind: XMediaKind,
    ): List<Task.TypeInfo.XMedia> {
        val root = json.parseToJsonElement(body).jsonObject
        val author = root.authorName()
        val urls =
            when (mediaKind) {
                XMediaKind.IMAGE -> root.photoUrls()
                XMediaKind.VIDEO -> root.videoUrls(includeGif = false)
                XMediaKind.GIF -> root.videoUrls(includeGif = true)
            }.distinct()

        check(urls.isNotEmpty()) {
            "No public ${mediaKind.name.lowercase()} media was found in this X post."
        }
        return urls.mapIndexed { index, mediaUrl ->
            Task.TypeInfo.XMedia(
                mediaUrl = mediaUrl,
                mediaKind = mediaKind,
                statusId = statusId,
                author = author,
                index = index + 1,
                thumbnailUrl = root.videoPosterUrl().orEmpty(),
            )
        }
    }

    internal fun syndicationToken(statusId: String): String {
        val numericValue = (statusId.toDouble() / 1_000_000_000_000_000.0) * PI
        var integerPart = floor(numericValue).toLong()
        var fraction = numericValue - integerPart
        var delta = maxOf(Double.MIN_VALUE, Math.ulp(numericValue) / 2.0)
        val fractionDigits = mutableListOf<Int>()
        if (fraction >= delta) fractionDigits += DOT
        while (fraction >= delta) {
            delta *= RADIX
            val scaledFraction = fraction * RADIX
            val digit = floor(scaledFraction).toInt()
            fraction = scaledFraction - digit
            fractionDigits += digit
            val shouldRoundUp = fraction > 0.5 || (fraction == 0.5 && digit % 2 == 1)
            if (shouldRoundUp && fraction + delta > 1.0) {
                var carry = true
                for (index in fractionDigits.lastIndex downTo 1) {
                    if (fractionDigits[index] + 1 < RADIX) {
                        fractionDigits[index] += 1
                        carry = false
                        break
                    }
                    fractionDigits.removeAt(index)
                }
                if (carry) integerPart += 1
                break
            }
        }
        val integerDigits = mutableListOf<Int>()
        do {
            integerDigits.add(0, (integerPart % RADIX).toInt())
            integerPart /= RADIX
        } while (integerPart > 0)
        val encoded =
            buildString {
                integerDigits.forEach { append(BASE36[it]) }
                fractionDigits.forEach { digit ->
                    if (digit == DOT) append('.') else append(BASE36[digit])
                }
            }
        return encoded.filterNot { it == '0' || it == '.' }
    }

    private fun JsonObject.authorName(): String =
        sequenceOf(
                this["user"]?.jsonObject?.get("screen_name"),
                this["author"]?.jsonObject?.get("screen_name"),
                this["author"]?.jsonObject?.get("name"),
            )
            .mapNotNull { it?.jsonPrimitive?.contentOrNull }
            .firstOrNull()
            .orEmpty()

    private fun JsonObject.photoUrls(): List<String> {
        val rootPhotos =
            this["photos"].asArray().orEmpty().mapNotNull { photo ->
                photo.jsonObjectOrNull()?.let { item ->
                    (item["url"] ?: item["media_url_https"] ?: item["media_url"])
                        ?.jsonPrimitive
                        ?.contentOrNull
                }
            }
        val detailPhotos =
            mediaDetails().mapNotNull { detail ->
                if (detail.mediaType() != "photo") return@mapNotNull null
                detail.mediaUrl()
            }
        return (rootPhotos + detailPhotos).mapNotNull(::originalImageUrl)
    }

    private fun JsonObject.videoPosterUrl(): String? {
        val poster = this["video"]?.jsonObjectOrNull()?.get("poster")?.jsonPrimitive?.contentOrNull
        return poster?.let(::originalImageUrl)
    }

    private fun JsonObject.videoUrls(includeGif: Boolean): List<String> {
        val results = mutableListOf<String>()
        this["video"]?.bestVideoVariant()?.let(results::add)
        if (includeGif) this["animatedGif"]?.bestVideoVariant()?.let(results::add)
        mediaDetails().forEach { detail ->
            val type = detail.mediaType()
            val isGif = type == "animated_gif" || type == "animatedgif"
            if (type == "video" || (includeGif && isGif)) {
                detail["video_info"]?.bestVideoVariant()?.let(results::add)
            }
        }
        return results.mapNotNull(::supportedVideoUrl).distinct()
    }

    private fun JsonObject.mediaDetails(): List<JsonObject> =
        listOf("mediaDetails", "extended_entities", "quoted_tweet")
            .flatMap { key ->
                val element = this[key]
                when (key) {
                    "extended_entities" ->
                        element?.jsonObjectOrNull()?.get("media").asArray().orEmpty()
                    "quoted_tweet" ->
                        element?.jsonObjectOrNull()?.get("mediaDetails").asArray().orEmpty()
                    else -> element.asArray().orEmpty()
                }
            }
            .mapNotNull { element -> element.jsonObjectOrNull() }

    private fun JsonObject.mediaType(): String =
        (this["type"] ?: this["media_type"])?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()

    private fun JsonObject.mediaUrl(): String? =
        sequenceOf("media_url_https", "media_url", "url")
            .mapNotNull { key -> this[key]?.jsonPrimitive?.contentOrNull }
            .firstOrNull()

    private fun JsonElement?.bestVideoVariant(): String? {
        val mediaObject = this?.jsonObjectOrNull() ?: return null
        val variants =
            mediaObject["variants"]
                .asArray()
                .orEmpty()
                .mapNotNull { element ->
                    val variant = element.jsonObjectOrNull() ?: return@mapNotNull null
                    val url = variant["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val bitrate =
                        variant["bitrate"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                    url to bitrate
                }
                .filter { supportedVideoUrl(it.first) != null }
        val bestVariant = variants.maxByOrNull { it.second }?.first
        return bestVariant
            ?: mediaObject["video"]?.bestVideoVariant()
            ?: mediaObject["video_info"]?.bestVideoVariant()
            ?: mediaObject["url"]?.jsonPrimitive?.contentOrNull
    }

    private fun JsonElement?.asArray(): JsonArray? = runCatching { this?.jsonArray }.getOrNull()

    private fun JsonElement.jsonObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()

    private fun originalImageUrl(rawUrl: String): String? {
        val url = allowedMediaUrl(rawUrl) ?: return null
        if (url.host != "pbs.twimg.com") return null
        val builder = url.newBuilder().removeAllQueryParameters("name")
        if (url.queryParameter("format").isNullOrBlank()) {
            builder.addQueryParameter("format", "jpg")
        }
        return builder.addQueryParameter("name", "orig").build().toString()
    }

    private fun supportedVideoUrl(rawUrl: String): String? {
        val url = allowedMediaUrl(rawUrl) ?: return null
        if (url.host != "video.twimg.com") return null
        return url.toString()
    }

    private fun allowedMediaUrl(rawUrl: String) =
        runCatching { rawUrl.toHttpUrl() }.getOrNull()?.takeIf { it.isHttps }

    private val X_HOSTS =
        setOf(
            "x.com",
            "www.x.com",
            "mobile.x.com",
            "m.x.com",
            "twitter.com",
            "www.twitter.com",
            "mobile.twitter.com",
            "m.twitter.com",
        )
    private const val RADIX = 36
    private const val BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val DOT = -2
}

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
    private val client =
        NetworkUtil.sharedClient
            .newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .build()
    private val statusPath = Regex("/(?:[^/]+/status|i/web/status)/([0-9]+)(?:/|$)")
    private const val CACHE_TTL_MS = 60_000L
    private const val CACHE_MAX_ENTRIES = 64

    private data class CachedMedia(val timestampMs: Long, val items: List<Task.TypeInfo.XMedia>)

    private val resolveAllCache =
        object : LinkedHashMap<String, CachedMedia>(CACHE_MAX_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, CachedMedia>?
            ): Boolean = size > CACHE_MAX_ENTRIES
        }

    internal fun clearCache() {
        synchronized(resolveAllCache) { resolveAllCache.clear() }
    }

    private fun getCachedAll(statusId: String): List<Task.TypeInfo.XMedia>? =
        synchronized(resolveAllCache) {
            val entry = resolveAllCache[statusId] ?: return@synchronized null
            if (System.currentTimeMillis() - entry.timestampMs > CACHE_TTL_MS) {
                resolveAllCache.remove(statusId)
                null
            } else {
                entry.items
            }
        }

    private fun putCachedAll(statusId: String, items: List<Task.TypeInfo.XMedia>) {
        if (items.isEmpty()) return
        synchronized(resolveAllCache) {
            resolveAllCache[statusId] = CachedMedia(System.currentTimeMillis(), items)
        }
    }

    private data class MediaCandidate(val url: String, val thumbnailUrl: String? = null)

    fun isXStatusUrl(url: String): Boolean = statusId(url) != null

    fun statusId(url: String): String? {
        val parsed = runCatching { url.toHttpUrl() }.getOrNull() ?: return null
        val host = parsed.host.lowercase()
        if (host !in X_HOSTS) return null
        return statusPath.find(parsed.encodedPath)?.groupValues?.getOrNull(1)
    }

    fun resolve(
        url: String,
        mediaKind: XMediaKind,
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
    ): List<Task.TypeInfo.XMedia> {
        val id = statusId(url) ?: error("Enter a public X or Twitter post URL.")
        val httpClient =
            NetworkUtil.clientFor(
                proxyEnabled = proxyEnabled,
                proxyUrl = proxyUrl,
                connectTimeoutSec = 5,
                readTimeoutSec = 8,
                callTimeoutSec = 10,
            )
        var lastError: Exception? = null
        for ((sourceName, requestUrl) in mediaRequests(id, mediaKind)) {
            try {
                return parseMedia(url, id, fetchJson(sourceName, requestUrl, httpClient), mediaKind)
            } catch (exception: Exception) {
                lastError = exception
            }
        }
        throw lastError ?: IllegalStateException("X media details are unavailable.")
    }

    /** Resolves every public photo, video, and animated GIF in a copied X post. */
    fun resolveAll(
        url: String,
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
    ): List<Task.TypeInfo.XMedia> {
        val id = statusId(url) ?: error("Enter a public X or Twitter post URL.")
        getCachedAll(id)?.let { return it }
        val httpClient =
            NetworkUtil.clientFor(
                proxyEnabled = proxyEnabled,
                proxyUrl = proxyUrl,
                connectTimeoutSec = 5,
                readTimeoutSec = 8,
                callTimeoutSec = 10,
            )
        var lastError: Exception? = null
        val sources =
            mediaRequests(id, XMediaKind.IMAGE).distinctBy { (sourceName, _) -> sourceName }
        for ((sourceName, requestUrl) in sources) {
            try {
                val body = fetchJson(sourceName, requestUrl, httpClient)
                val media = parseAllMedia(url, id, body)
                if (media.isNotEmpty()) {
                    putCachedAll(id, media)
                    return media
                }
            } catch (exception: Exception) {
                lastError = exception
            }
        }
        throw lastError ?: IllegalStateException("No public media was found in this X post.")
    }

    internal fun parseAllMedia(
        statusUrl: String,
        statusId: String,
        body: String,
    ): List<Task.TypeInfo.XMedia> {
        val items =
            XMediaKind.entries
                .flatMap { kind ->
                    runCatching { parseMedia(statusUrl, statusId, body, kind) }
                        .getOrDefault(emptyList())
                }
                .distinctBy { it.mediaKind to it.mediaUrl }
        // Some sources repeat animated MP4s in the video list and the GIF list.
        val gifs = items.filter { it.mediaKind == XMediaKind.GIF }.map { it.mediaUrl }.toSet()
        return items.filterNot { it.mediaKind == XMediaKind.VIDEO && it.mediaUrl in gifs }
    }

    private fun mediaRequests(statusId: String, mediaKind: XMediaKind): List<Pair<String, String>> {
        val syndicationUrl =
            "https://cdn.syndication.twimg.com/tweet-result" +
                "?id=$statusId&lang=en&token=${syndicationToken(statusId)}"
        val fxTwitterUrl = "https://api.fxtwitter.com/Twitter/status/$statusId"
        val vxTwitterUrl = "https://api.vxtwitter.com/Twitter/status/$statusId"
        return when (mediaKind) {
            XMediaKind.GIF ->
                listOf(
                    "VxTwitter" to vxTwitterUrl,
                    "FxTwitter" to fxTwitterUrl,
                    "X syndication" to syndicationUrl,
                )
            XMediaKind.IMAGE,
            XMediaKind.VIDEO ->
                listOf(
                    "FxTwitter" to fxTwitterUrl,
                    "VxTwitter" to vxTwitterUrl,
                    "X syndication" to syndicationUrl,
                )
        }
    }

    private fun fetchJson(
        sourceName: String,
        requestUrl: String,
        httpClient: OkHttpClient = client,
    ): String {
        val request = Request.Builder().url(requestUrl).header("User-Agent", "Harbor/2.x").build()
        return httpClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) {
                "$sourceName media details are unavailable (HTTP ${response.code})."
            }
            response.body.string().ifEmpty {
                error("$sourceName returned an empty media response.")
            }
        }
    }

    internal fun parseMedia(
        statusUrl: String,
        statusId: String,
        body: String,
        mediaKind: XMediaKind,
    ): List<Task.TypeInfo.XMedia> {
        val root = json.parseToJsonElement(body).jsonObject
        val author = root.authorName()
        val candidates =
            when {
                root["tweet"]?.jsonObjectOrNull() != null -> root.fxTwitterMedia(mediaKind)
                root["media_extended"].asArray() != null -> root.vxTwitterMedia(mediaKind)
                else -> root.syndicationMedia(mediaKind)
            }.distinctBy { it.url }

        check(candidates.isNotEmpty()) {
            "No public ${mediaKind.name.lowercase()} media was found in this X post."
        }
        return candidates.mapIndexed { index, candidate ->
            Task.TypeInfo.XMedia(
                mediaUrl = candidate.url,
                mediaKind = mediaKind,
                statusId = statusId,
                author = author,
                index = index + 1,
                thumbnailUrl = candidate.thumbnailUrl ?: root.videoPosterUrl().orEmpty(),
            )
        }
    }

    private fun JsonObject.syndicationMedia(mediaKind: XMediaKind): List<MediaCandidate> =
        when (mediaKind) {
            XMediaKind.IMAGE -> photoUrls().map { MediaCandidate(it) }
            XMediaKind.VIDEO -> videoUrls(includeGif = false).map { MediaCandidate(it) }
            XMediaKind.GIF -> videoUrls(includeGif = true).map { MediaCandidate(it) }
        }

    private fun JsonObject.fxTwitterMedia(mediaKind: XMediaKind): List<MediaCandidate> {
        val tweet = this["tweet"]?.jsonObjectOrNull() ?: return emptyList()
        val primary = tweet["media"]?.jsonObjectOrNull()
        val primaryCandidates = primary?.fxMediaItems(mediaKind).orEmpty()
        if (primaryCandidates.isNotEmpty()) return primaryCandidates
        val quoteMedia = tweet["quote"]?.jsonObjectOrNull()?.get("media")?.jsonObjectOrNull()
        return quoteMedia?.fxMediaItems(mediaKind).orEmpty()
    }

    private fun JsonObject.fxMediaItems(mediaKind: XMediaKind): List<MediaCandidate> {
        val items =
            when (mediaKind) {
                XMediaKind.IMAGE -> this["photos"].asArray().orEmpty()
                XMediaKind.VIDEO ->
                    this["videos"].asArray().orEmpty().filterNot {
                        it.jsonObjectOrNull()?.mediaType() in GIF_TYPES
                    }
                XMediaKind.GIF ->
                    (this["all"].asArray().orEmpty() + this["videos"].asArray().orEmpty())
                        .filter { item -> item.jsonObjectOrNull()?.mediaType() in GIF_TYPES }
            }
        return items.mapNotNull { element ->
            val item = element.jsonObjectOrNull() ?: return@mapNotNull null
            val url =
                if (mediaKind == XMediaKind.IMAGE) {
                    val rawUrl = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    originalImageUrl(rawUrl)
                } else {
                    val best = item.bestVideoVariant() ?: item["url"]?.jsonPrimitive?.contentOrNull
                    best?.let(::supportedVideoUrl)
                }
            url?.let {
                MediaCandidate(
                    url = it,
                    thumbnailUrl = item["thumbnail_url"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }
    }

    private fun JsonObject.vxTwitterMedia(mediaKind: XMediaKind): List<MediaCandidate> {
        val primary = vxMediaItems(this["media_extended"].asArray().orEmpty(), mediaKind)
        if (primary.isNotEmpty()) return primary
        val qrtItems = this["qrt"]?.jsonObjectOrNull()?.get("media_extended").asArray().orEmpty()
        return vxMediaItems(qrtItems, mediaKind)
    }

    private fun vxMediaItems(items: List<JsonElement>, mediaKind: XMediaKind): List<MediaCandidate> =
        items.mapNotNull { element ->
            val item = element.jsonObjectOrNull() ?: return@mapNotNull null
            val type = item.mediaType()
            val matchesKind =
                when (mediaKind) {
                    XMediaKind.IMAGE -> type == "photo" || type == "image"
                    XMediaKind.VIDEO -> type == "video"
                    XMediaKind.GIF -> type == "gif" || type == "animated_gif"
                }
            if (!matchesKind) return@mapNotNull null
            val rawUrl = item["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url =
                if (mediaKind == XMediaKind.IMAGE) originalImageUrl(rawUrl)
                else supportedVideoUrl(rawUrl)
            url?.let {
                MediaCandidate(
                    url = it,
                    thumbnailUrl = item["thumbnail_url"]?.jsonPrimitive?.contentOrNull,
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
        val encoded = buildString {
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
                this["tweet"]?.jsonObjectOrNull()?.get("author")?.jsonObjectOrNull()?.get("name"),
                this["user_name"],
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
        val poster =
            this["video"]?.jsonObjectOrNull()?.get("poster")?.jsonPrimitive?.contentOrNull
                ?: this["animatedGif"]
                    ?.jsonObjectOrNull()
                    ?.get("poster")
                    ?.jsonPrimitive
                    ?.contentOrNull
                ?: mediaDetails().firstNotNullOfOrNull { it.mediaUrl() }
        return poster?.let(::originalImageUrl)
    }

    private fun JsonObject.videoUrls(includeGif: Boolean): List<String> {
        val results = mutableListOf<String>()
        if (includeGif) {
            this["animatedGif"]?.bestVideoVariant()?.let(results::add)
        } else {
            this["video"]?.bestVideoVariant()?.let(results::add)
        }
        mediaDetails().forEach { detail ->
            val type = detail.mediaType()
            val isGif = type in GIF_TYPES
            if ((includeGif && isGif) || (!includeGif && type == "video")) {
                detail["video_info"]?.bestVideoVariant()?.let(results::add)
            }
        }
        return results.mapNotNull(::supportedVideoUrl).distinct()
    }

    private fun JsonObject.mediaDetails(): List<JsonObject> {
        val primary =
            listOf("mediaDetails", "extended_entities")
                .flatMap { key ->
                    val element = this[key]
                    when (key) {
                        "extended_entities" ->
                            element?.jsonObjectOrNull()?.get("media").asArray().orEmpty()
                        else -> element.asArray().orEmpty()
                    }
                }
                .mapNotNull { element -> element.jsonObjectOrNull() }
        if (primary.isNotEmpty()) return primary
        return this["quoted_tweet"]
            ?.jsonObjectOrNull()
            ?.get("mediaDetails")
            .asArray()
            .orEmpty()
            .mapNotNull { element -> element.jsonObjectOrNull() }
    }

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
                    val url =
                        (variant["url"] ?: variant["src"])?.jsonPrimitive?.contentOrNull
                            ?: return@mapNotNull null
                    if (supportedVideoUrl(url) == null) return@mapNotNull null
                    val bitrate =
                        variant["bitrate"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                    val contentType =
                        (variant["content_type"] ?: variant["type"])
                            ?.jsonPrimitive
                            ?.contentOrNull
                            .orEmpty()
                            .lowercase()
                    val isMp4 =
                        contentType.contains("mp4") ||
                            url.substringBefore('?').endsWith(".mp4", ignoreCase = true)
                    Triple(url, bitrate, isMp4)
                }
        val bestMp4 = variants.filter { it.third }.maxByOrNull { it.second }?.first
        val bestAny = variants.maxByOrNull { it.second }?.first
        return bestMp4
            ?: bestAny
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
            "fxtwitter.com",
            "www.fxtwitter.com",
            "vxtwitter.com",
            "www.vxtwitter.com",
            "fixupx.com",
            "www.fixupx.com",
            "fixvx.com",
            "www.fixvx.com",
        )
    private val GIF_TYPES = setOf("gif", "animated_gif", "animatedgif")
    private const val RADIX = 36
    private const val BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val DOT = -2
}

package com.junkfood.seal.util

import com.junkfood.seal.download.Task
import com.junkfood.seal.download.XMediaKind
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

object BilibiliMediaResolver {
    internal const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val CACHE_TTL_MS = 30 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }

    private val MIXIN_KEY_ENC_TAB =
        intArrayOf(
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
        )

    private val BV_REGEX = Regex("""/(BV[0-9A-Za-z]+)""", RegexOption.IGNORE_CASE)
    private val AV_REGEX = Regex("""/av([0-9]+)""", RegexOption.IGNORE_CASE)
    private val TRUSTED_MEDIA_DOMAINS =
        listOf("bilivideo.com", "bilivideo.cn", "akamaized.net", "hdslb.com")

    private data class CachedPair(val timestampMs: Long, val first: String, val second: String)

    @Volatile private var cachedBuvid: CachedPair? = null
    @Volatile private var cachedWbiKey: CachedPair? = null

    internal data class VideoIdentity(val bvid: String?, val aid: String?, val page: Int = 1)

    internal data class ViewMetadata(
        val bvid: String,
        val cid: Long,
        val title: String,
        val author: String,
        val thumbnailUrl: String,
        val durationSeconds: Double,
        val page: Int,
    )

    internal fun extractVideoIdentity(url: String): VideoIdentity? {
        val normalized = normalizeBilibiliUrl(url)
        val parsed = normalized.toHttpUrlOrNull() ?: return null
        if (!isBilibiliPageHost(parsed.host)) return null
        val page = parsed.queryParameter("p")?.toIntOrNull()?.takeIf { it >= 1 } ?: 1
        val bvid =
            BV_REGEX.find(parsed.encodedPath)?.groupValues?.getOrNull(1)
                ?: parsed.queryParameter("bvid")?.takeIf { it.startsWith("BV", ignoreCase = true) }
        val aid =
            AV_REGEX.find(parsed.encodedPath)?.groupValues?.getOrNull(1)
                ?: parsed.queryParameter("aid")?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
        if (bvid.isNullOrBlank() && aid.isNullOrBlank()) return null
        return VideoIdentity(bvid = bvid, aid = aid, page = page)
    }

    internal fun wbiMixinKey(imgUrl: String, subUrl: String): String {
        val imgKey = imgUrl.substringAfterLast('/').substringBefore('.')
        val subKey = subUrl.substringAfterLast('/').substringBefore('.')
        val raw = imgKey + subKey
        if (raw.length < 64) return raw.take(32)
        return buildString(32) {
            for (i in 0 until 32) {
                append(raw[MIXIN_KEY_ENC_TAB[i]])
            }
        }
    }

    internal fun signWbiParams(
        params: Map<String, String>,
        mixinKey: String,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
    ): String {
        val sorted =
            params
                .toMutableMap()
                .apply { put("wts", timestampSec.toString()) }
                .toSortedMap()
        val encoded =
            sorted.entries.joinToString("&") { (key, value) ->
                val filtered = value.filterNot { it in "!'()*" }
                "${encodeComponent(key)}=${encodeComponent(filtered)}"
            }
        val wRid = md5Hex(encoded + mixinKey)
        return "$encoded&w_rid=$wRid"
    }

    internal fun parseViewResponse(body: String, requestedPage: Int): ViewMetadata? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if ((root["code"]?.jsonPrimitive?.intOrNull ?: -1) != 0) return null
        val data = root["data"]?.jsonObjectOrNull() ?: return null
        val bvid = data["bvid"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val pages = data["pages"]?.jsonArrayOrNull().orEmpty().mapNotNull { it.jsonObjectOrNull() }
        val chosenPageObj =
            if (requestedPage in 1..pages.size) pages[requestedPage - 1] else pages.firstOrNull()
        val cid =
            chosenPageObj?.get("cid")?.jsonPrimitive?.longOrNull
                ?: data["cid"]?.jsonPrimitive?.longOrNull
                ?: return null
        val baseTitle = data["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val partTitle = chosenPageObj?.get("part")?.jsonPrimitive?.contentOrNull.orEmpty()
        val fullTitle =
            if (pages.size > 1 && partTitle.isNotBlank()) {
                "$baseTitle p${requestedPage.toString().padStart(2, '0')} $partTitle"
            } else {
                baseTitle.ifBlank { bvid }
            }
        val author = data["owner"]?.jsonObjectOrNull()?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
        val thumb = data["pic"]?.jsonPrimitive?.contentOrNull.toHttpsUrl()
        val duration =
            chosenPageObj?.get("duration")?.jsonPrimitive?.doubleOrNull
                ?: data["duration"]?.jsonPrimitive?.doubleOrNull
                ?: 0.0
        return ViewMetadata(
            bvid = bvid,
            cid = cid,
            title = fullTitle,
            author = author,
            thumbnailUrl = thumb,
            durationSeconds = duration,
            page = if (pages.size > 1) requestedPage.coerceIn(1, pages.size) else 1,
        )
    }

    internal fun parsePlayUrlResponse(body: String): Pair<String, List<String>>? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if ((root["code"]?.jsonPrimitive?.intOrNull ?: -1) != 0) return null
        val data = root["data"]?.jsonObjectOrNull() ?: return null
        val durl = data["durl"]?.jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull() ?: return null
        val candidates = buildList {
            durl["url"]?.jsonPrimitive?.contentOrNull?.let(::add)
            durl["backup_url"]?.jsonArrayOrNull()?.forEach { elem ->
                elem.jsonPrimitive.contentOrNull?.let(::add)
            }
        }
        val trusted = candidates.filter(::isTrustedMediaUrl).distinct()
        if (trusted.isEmpty()) return null
        return trusted.first() to trusted.drop(1)
    }

    /** Resolves `b23.tv` / `bili2233.cn` redirects and strips tracking parameters on Bilibili URLs. */
    fun resolveCanonicalUrl(
        url: String,
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
    ): String {
        val normalized = normalizeBilibiliUrl(url)
        val parsed = normalized.toHttpUrlOrNull() ?: return normalized
        if (!isBilibiliShortHost(parsed.host)) return normalized

        val client =
            NetworkUtil.clientFor(
                proxyEnabled = proxyEnabled,
                proxyUrl = proxyUrl,
                connectTimeoutSec = 5,
                readTimeoutSec = 8,
                callTimeoutSec = 10,
                followRedirects = false,
            )
        var current = normalized
        repeat(3) {
            val currentUrl = current.toHttpUrlOrNull() ?: return normalizeBilibiliUrl(current)
            if (!isBilibiliShortHost(currentUrl.host)) return normalizeBilibiliUrl(current)
            val location =
                runCatching {
                        val req =
                            Request.Builder()
                                .url(currentUrl)
                                .header("User-Agent", DESKTOP_USER_AGENT)
                                .get()
                                .build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.code in 300..399) resp.header("Location") else null
                        }
                    }
                    .getOrNull() ?: return normalizeBilibiliUrl(current)
            val resolved = currentUrl.resolve(location)?.toString() ?: return normalizeBilibiliUrl(current)
            current = resolved
        }
        return normalizeBilibiliUrl(current)
    }

    /** Native fallback resolving a progressive H.264+AAC MP4 stream via Bilibili's WBI playurl API. */
    fun resolve(
        url: String,
        proxyEnabled: Boolean = false,
        proxyUrl: String = "",
    ): Task.TypeInfo.XMedia {
        val canonicalUrl = resolveCanonicalUrl(url, proxyEnabled, proxyUrl)
        val identity =
            extractVideoIdentity(canonicalUrl)
                ?: error("Unsupported Bilibili URL for native fallback.")
        val client =
            NetworkUtil.clientFor(
                proxyEnabled = proxyEnabled,
                proxyUrl = proxyUrl,
                connectTimeoutSec = 6,
                readTimeoutSec = 12,
                callTimeoutSec = 18,
            )

        val (buvid3, buvid4) = fetchBuvid(client)
        val cookieHeader = "buvid3=$buvid3; buvid4=$buvid4"
        val refererBase =
            if (!identity.bvid.isNullOrBlank()) "https://www.bilibili.com/video/${identity.bvid}/"
            else "https://www.bilibili.com/"

        val viewQuery =
            if (!identity.bvid.isNullOrBlank()) "bvid=${identity.bvid}"
            else "aid=${identity.aid}"
        val viewBody =
            getJson(
                client = client,
                url = "https://api.bilibili.com/x/web-interface/view?$viewQuery",
                referer = refererBase,
                cookie = cookieHeader,
            )
        val metadata =
            parseViewResponse(viewBody, identity.page)
                ?: error("Could not parse Bilibili video metadata.")

        val referer = "https://www.bilibili.com/video/${metadata.bvid}/"
        val mixinKey = fetchWbiMixinKey(client, referer, cookieHeader)
        val signedQuery =
            signWbiParams(
                params =
                    mapOf(
                        "bvid" to metadata.bvid,
                        "cid" to metadata.cid.toString(),
                        "qn" to "80",
                        "fnval" to "1",
                        "platform" to "html5",
                        "high_quality" to "1",
                    ),
                mixinKey = mixinKey,
            )
        val playUrlBody =
            getJson(
                client = client,
                url = "https://api.bilibili.com/x/player/wbi/playurl?$signedQuery",
                referer = referer,
                cookie = cookieHeader,
            )
        val (primaryUrl, backupUrls) =
            parsePlayUrlResponse(playUrlBody)
                ?: error("Bilibili playurl API returned no downloadable MP4 stream.")

        val statusId =
            if (metadata.page > 1) "${metadata.bvid}_p${metadata.page}" else metadata.bvid
        val historyUrl =
            if (metadata.page > 1) "$referer?p=${metadata.page}" else referer

        return Task.TypeInfo.XMedia(
            mediaUrl = primaryUrl,
            mediaKind = XMediaKind.VIDEO,
            statusId = statusId,
            author = metadata.author,
            index = 1,
            thumbnailUrl = metadata.thumbnailUrl,
            isDirectMedia = true,
            title = metadata.title,
            backupMediaUrls = backupUrls,
            referer = historyUrl,
            useChunkedRange = true,
        )
    }

    private fun fetchBuvid(client: okhttp3.OkHttpClient): Pair<String, String> {
        val now = System.currentTimeMillis()
        cachedBuvid?.takeIf { now - it.timestampMs < CACHE_TTL_MS }?.let {
            return it.first to it.second
        }
        val body =
            getJson(
                client = client,
                url = "https://api.bilibili.com/x/frontend/finger/spi",
                referer = "https://www.bilibili.com/",
            )
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"]?.jsonObjectOrNull() ?: error("Bilibili SPI response missing data.")
        val b3 = data["b_3"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: ""
        val b4 = data["b_4"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: ""
        if (b3.isNotBlank() && b4.isNotBlank()) {
            cachedBuvid = CachedPair(now, b3, b4)
        }
        return b3 to b4
    }

    private fun fetchWbiMixinKey(
        client: okhttp3.OkHttpClient,
        referer: String,
        cookie: String,
    ): String {
        val now = System.currentTimeMillis()
        cachedWbiKey?.takeIf { now - it.timestampMs < CACHE_TTL_MS }?.let { return it.first }
        val body =
            getJson(
                client = client,
                url = "https://api.bilibili.com/x/web-interface/nav",
                referer = referer,
                cookie = cookie,
            )
        val root = json.parseToJsonElement(body).jsonObject
        val wbi =
            root["data"]?.jsonObjectOrNull()?.get("wbi_img")?.jsonObjectOrNull()
                ?: error("Bilibili nav response missing wbi_img.")
        val imgUrl = wbi["img_url"]?.jsonPrimitive?.contentOrNull ?: error("Missing WBI img_url.")
        val subUrl = wbi["sub_url"]?.jsonPrimitive?.contentOrNull ?: error("Missing WBI sub_url.")
        val mixin = wbiMixinKey(imgUrl, subUrl)
        cachedWbiKey = CachedPair(now, mixin, "")
        return mixin
    }

    private fun getJson(
        client: okhttp3.OkHttpClient,
        url: String,
        referer: String,
        cookie: String? = null,
    ): String {
        val builder =
            Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Referer", referer)
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
        }
        return client.newCall(builder.build()).execute().use { response ->
            check(response.isSuccessful) {
                "Bilibili API returned HTTP ${response.code}."
            }
            response.body.string()
        }
    }

    private fun isTrustedMediaUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase().trimEnd('.')
        return TRUSTED_MEDIA_DOMAINS.any { host == it || host.endsWith(".$it") }
    }

    private fun encodeComponent(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun md5Hex(input: String): String =
        MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun JsonElement.jsonObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()

    private fun JsonElement.jsonArrayOrNull(): JsonArray? = runCatching { jsonArray }.getOrNull()
}

package com.junkfood.seal.util

import android.content.Context
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.text.isDigitsOnly
import com.junkfood.seal.App
import com.junkfood.seal.App.Companion.applicationScope
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.R
import com.junkfood.seal.util.XMediaResolver.isXStatusUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.regex.Pattern
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Deprecated("Use extension functions of Context to show a toast")
object ToastUtil {
    fun makeToast(text: String) {
        Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).show()
    }

    fun makeToastSuspend(text: String) {
        applicationScope.launch(Dispatchers.Main) { makeToast(text) }
    }

    fun makeToast(stringId: Int) {
        Toast.makeText(context.applicationContext, context.getString(stringId), Toast.LENGTH_SHORT)
            .show()
    }
}

@MainThread
fun Context.makeToast(stringId: Int) {
    Toast.makeText(applicationContext, getString(stringId), Toast.LENGTH_SHORT).show()
}

@MainThread
fun Context.makeToast(message: String) {
    Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
}

private const val GIGA_BYTES = 1024f * 1024f * 1024f
private const val MEGA_BYTES = 1024f * 1024f

@Composable
fun Number?.toFileSizeText(): String {
    if (this == null) return stringResource(id = R.string.unknown)

    return this.toFloat().run {
        if (this > GIGA_BYTES) stringResource(R.string.filesize_gb).format(this / GIGA_BYTES)
        else stringResource(R.string.filesize_mb).format(this / MEGA_BYTES)
    }
}

/** Convert time in **seconds** to `hh:mm:ss` or `mm:ss` */
fun Int.toDurationText(): String =
    this.run {
        if (this > 3600) "%d:%02d:%02d".format(this / 3600, (this % 3600) / 60, this % 60)
        else "%02d:%02d".format(this / 60, this % 60)
    }

fun String.isNumberInRange(start: Int, end: Int): Boolean {
    return this.isNotEmpty() &&
        this.isDigitsOnly() &&
        this.length < 10 &&
        this.toInt() >= start &&
        this.toInt() <= end
}

private const val URL_REGEX_PATTERN =
    "(http|https)://[\\w\\-_]+(\\.[\\w\\-_]+)+([\\w\\-.,@?^=%&:/~+#]*[\\w\\-@?^=%&/~+#])?"

private val X_STATUS_PATH_PATTERN =
    Regex("^/((?:i/(?:web/)?status)|(?:[^/]+/status))/([0-9]+)(?:/(photo|video)/([0-9]+))?/?$")

private val BARE_X_URL_PATTERN =
    Regex(
        "(?<![\\w@./:=?&])(?:(?:www|mobile|m)\\.)?(?:x|twitter|fxtwitter|vxtwitter|fixupx|fixvx)\\.com/[^\\s<>\\\"']+",
        RegexOption.IGNORE_CASE,
    )

private val BARE_BILIBILI_URL_PATTERN =
    Regex(
        "(?<![\\w@./:=?&])(?:(?:www|m)\\.)?(?:bilibili\\.com|b23\\.tv|bili2233\\.cn)/[^\\s<>\\\"']+",
        RegexOption.IGNORE_CASE,
    )

private fun String.matchesDomain(domain: String): Boolean {
    val normalized = lowercase().trimEnd('.')
    return normalized == domain || normalized.endsWith(".$domain")
}

private val BILIBILI_TRACKING_PARAMS =
    setOf(
        "buvid",
        "share_source",
        "share_medium",
        "share_plat",
        "share_session_id",
        "share_tag",
        "share_from",
        "vd_source",
        "spm_id_from",
        "from_spmid",
        "unique_k",
        "mid",
        "up_id",
        "timestamp",
        "plat_id",
        "is_story_h5",
        "bbid",
        "ts",
        "share_times",
        "csource",
    )

internal fun isBilibiliShortHost(host: String): Boolean =
    host.matchesDomain("b23.tv") || host.matchesDomain("bili2233.cn")

internal fun isBilibiliPageHost(host: String): Boolean =
    host.matchesDomain("bilibili.com") ||
        host.matchesDomain("b23.tv") ||
        host.matchesDomain("bili2233.cn") ||
        host.matchesDomain("bilibili.tv")

internal fun isBilibiliMediaHost(host: String): Boolean =
    isBilibiliPageHost(host) ||
        host.matchesDomain("bilivideo.com") ||
        host.matchesDomain("bilivideo.cn")

internal fun isBilibiliUrl(candidate: String): Boolean {
    val url = candidate.toHttpUrlOrNull() ?: return false
    return url.scheme in setOf("http", "https") && isBilibiliMediaHost(url.host)
}

internal fun isBilibiliShareUrl(candidate: String): Boolean {
    val url = candidate.toHttpUrlOrNull() ?: return false
    return url.isHttps &&
        url.port == 443 &&
        isBilibiliPageHost(url.host) &&
        url.encodedPath.length > 1
}

internal fun normalizeBilibiliUrl(candidate: String): String {
    val url = candidate.toHttpUrlOrNull() ?: return candidate
    val host = url.host.lowercase().trimEnd('.')
    if (!isBilibiliPageHost(host)) return candidate
    val targetHost =
        when (host) {
            "bilibili.com",
            "m.bilibili.com" -> "www.bilibili.com"
            "bilibili.tv",
            "m.bilibili.tv" -> "www.bilibili.tv"
            else -> host
        }
    val upgradeToHttps = url.scheme == "http" && url.port == 80
    val targetScheme = if (upgradeToHttps) "https" else url.scheme
    val targetPort = if (upgradeToHttps) 443 else url.port
    val stripTracking =
        (targetHost == "www.bilibili.com" || targetHost == "www.bilibili.tv") &&
            url.queryParameterNames.any { it.lowercase() in BILIBILI_TRACKING_PARAMS }
    if (
        targetScheme == url.scheme &&
            targetHost == url.host &&
            targetPort == url.port &&
            !stripTracking
    ) {
        return candidate
    }
    val builder =
        url.newBuilder().scheme(targetScheme).host(targetHost).port(targetPort)
    if (stripTracking) {
        url.queryParameterNames
            .filter { it.lowercase() in BILIBILI_TRACKING_PARAMS }
            .forEach { builder.removeAllQueryParameters(it) }
    }
    return builder.build().toString()
}

fun String.isNumberInRange(range: IntRange): Boolean = this.isNumberInRange(range.first, range.last)

fun ClosedFloatingPointRange<Float>.toIntRange() =
    IntRange(start.roundToInt(), endInclusive.roundToInt())

fun String?.toHttpsUrl(): String =
    this?.run { if (matches(Regex("^(http:).*"))) replaceFirst("http", "https") else this } ?: ""

fun matchUrlFromClipboard(string: String, isMatchingMultiLink: Boolean = false): String {
    findURLsFromString(string, !isMatchingMultiLink).joinToString(separator = "\n").run {
        if (isEmpty()) ToastUtil.makeToast(R.string.paste_fail_msg)
        else ToastUtil.makeToast(R.string.paste_msg)
        return this
    }
}

fun matchUrlFromSharedText(s: String): String {
    sharedUrlFromText(s).orEmpty().run {
        if (isEmpty()) ToastUtil.makeToast(R.string.share_fail_msg)
        //            else makeToast(R.string.share_success_msg)
        return this
    }
}

/** Returns the first shared link, preferring a recognized X post over unrelated caption links. */
fun sharedUrlFromText(text: String): String? {
    val urls = findURLsFromString(text)
    return urls.firstOrNull(::isXStatusUrl) ?: urls.firstOrNull()
}

/** Finds and canonicalizes X status URLs while retaining a video or photo index when present. */
fun xPostUrlFromText(text: String): String? = findURLsFromString(text).firstOrNull(::isXStatusUrl)

fun Number?.toBitrateText(): String {
    val br = this?.toFloat() ?: return ""
    return when {
        br <= 0f -> "" // i don't care
        br < 1024f -> "%.1f Kbps".format(br)

        else -> "%.2f Mbps".format(br / 1024f)
    }
}

fun getErrorReport(th: Throwable, url: String): String =
    App.getVersionReport() + "\nURL: ${url}\n${th.message}"

@Deprecated(
    "Use findURLsFromString instead",
    ReplaceWith("findURLsFromString(s, !isMatchingMultiLink).joinToString(separator = \"\\n\")"),
)
fun matchUrlFromString(s: String, isMatchingMultiLink: Boolean = false): String =
    findURLsFromString(s, !isMatchingMultiLink).joinToString(separator = "\n")

fun findURLsFromString(input: String, firstMatchOnly: Boolean = false): List<String> {
    val result = mutableListOf<Pair<Int, String>>()
    val pattern = Pattern.compile(URL_REGEX_PATTERN)

    with(pattern.matcher(input)) {
        while (find()) {
            result += start() to group()
        }
    }
    BARE_X_URL_PATTERN.findAll(input).forEach { match ->
        val bareUrl = match.value.trimEnd('.', ',', '!', '?', ')', ']', '}', '，', '。', '！', '？', '）')
        result += match.range.first to "https://$bareUrl"
    }
    BARE_BILIBILI_URL_PATTERN.findAll(input).forEach { match ->
        val bareUrl =
            match.value.trimEnd(
                '.',
                ',',
                '!',
                '?',
                ')',
                ']',
                '}',
                '，',
                '。',
                '！',
                '？',
                '）',
                '】',
                '」',
                '》',
            )
        result += match.range.first to "https://$bareUrl"
    }
    val normalized =
        result
            .sortedBy { it.first }
            .map { normalizeBilibiliUrl(normalizeXStatusUrl(it.second)) }
            .distinct()
    return if (firstMatchOnly) normalized.take(1) else normalized
}

private fun normalizeXStatusUrl(candidate: String): String {
    val url = candidate.toHttpUrlOrNull() ?: return candidate
    if (!isXStatusUrl(candidate)) return candidate
    val pathMatch = X_STATUS_PATH_PATTERN.matchEntire(url.encodedPath) ?: return candidate
    val prefix = pathMatch.groupValues[1]
    val statusId = pathMatch.groupValues[2]
    val mediaType = pathMatch.groupValues[3]
    val mediaIndex = pathMatch.groupValues[4]
    val normalizedPath =
        "/$prefix/$statusId" + if (mediaType.isNotEmpty()) "/$mediaType/$mediaIndex" else ""
    return url
        .newBuilder()
        .scheme("https")
        .host("x.com")
        .encodedPath(normalizedPath)
        .query(null)
        .fragment(null)
        .build()
        .toString()
}

fun connectWithDelimiter(vararg strings: String?, delimiter: String): String =
    strings
        .toList()
        .filter { !it.isNullOrBlank() }
        .joinToString(separator = delimiter) { it.toString() }

fun connectWithBlank(s1: String, s2: String): String {
    val blank = if (s1.isEmpty() || s2.isEmpty()) "" else " "
    return s1 + blank + s2
}

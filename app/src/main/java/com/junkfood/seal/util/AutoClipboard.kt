package com.junkfood.seal.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import android.text.Spanned
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.junkfood.seal.App
import com.junkfood.seal.util.PreferenceUtil.getLong
import com.junkfood.seal.util.PreferenceUtil.updateLong
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val AUTO_CLIPBOARD = "auto_clipboard_download"
private const val LAST_CLIP = "last_auto_clip_timestamp"
private const val OWN_CLIP = "com.harbor.downloader.OWN_CLIP"

/** Mark copies made by Harbor so copying a task URL never restarts the task. */
internal fun copyHarborText(text: String) {
    val clip = ClipData.newPlainText("Harbor", text)
    clip.description.extras = PersistableBundle().apply { putBoolean(OWN_CLIP, true) }
    App.clipboard.setPrimaryClip(clip)
}

internal data class ClipboardLink(val url: String, val writeBack: Boolean)

/** Keep captions intact and only clean a standalone X post URL. */
internal fun clipboardLink(text: String): ClipboardLink? {
    if (text.length !in 1..8192 || text.startsWith("App version: ")) return null
    val input = text.trim()
    val url = findURLsFromString(input).singleOrNull() ?: return null
    val parsed = url.toHttpUrlOrNull() ?: return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
    val isPost = XMediaResolver.isXStatusUrl(url)
    val isBilibiliShare = isBilibiliShareUrl(url)
    // Never submit a partial match (e.g. a URL cut off at a delimiter) to a downloader.
    if (!isPost && !isBilibiliShare && input != url) return null
    if (!parsed.isHttps || parsed.port != 443) return null
    val standalone = input.matches(standalonePost)
    return ClipboardLink(url, isPost && standalone && input != url)
}

private val standalonePost = Regex(
    """(?:https?://)?(?:(?:www|mobile|m)\.)?(?:x|twitter)\.com/(?:[a-zA-Z0-9_]+/status|i/web/status)/[0-9]+(?:/(?:photo|video)/[0-9]+)?/?(?:[?#][a-zA-Z0-9_.,~%&=+#?-]*)?""",
    RegexOption.IGNORE_CASE,
)

internal class ClipboardDeduplicator {
    private var lastUrl: String? = null

    fun accept(url: String): Boolean {
        if (url == lastUrl) return false
        lastUrl = url
        return true
    }
}

private val recentLinks = ClipboardDeduplicator()

private fun checkClipboard(onDownload: (String) -> Unit) {
    val clipboard = App.clipboard
    val clip = clipboard.primaryClip ?: return
    val extras = clip.description.extras
    if (clip.itemCount != 1 || extras?.getBoolean(OWN_CLIP) == true ||
        extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return
    val timestamp = if (Build.VERSION.SDK_INT >= 26) clip.description.timestamp else 0L
    if (timestamp > 0 && timestamp == LAST_CLIP.getLong()) return

    // Never coerce a content URI or an Intent into text on the UI thread.
    val item = clip.getItemAt(0)
    val text = item.text ?: return
    if (text.length > 8192 || item.uri != null || item.intent != null) return
    val link = clipboardLink(text.toString()) ?: return
    if (!recentLinks.accept(link.url)) return
    onDownload(link.url)
    if (timestamp > 0) LAST_CLIP.updateLong(timestamp)
    if (link.writeBack && item.htmlText == null && text !is Spanned &&
        clipboard.primaryClip?.let { current ->
            current.itemCount == 1 && current.getItemAt(0).text == text &&
                current.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) != true &&
                (Build.VERSION.SDK_INT < 26 || current.description.timestamp == timestamp)
        } == true) {
        copyHarborText(link.url)
    }
}

/** The home destination must be resumed and focused before Android allows a clip read. */
@Composable
internal fun ObserveClipboard(enabled: Boolean, onDownload: (String) -> Unit) {
    val window = LocalWindowInfo.current
    if (!enabled || !window.isWindowFocused) return
    LifecycleResumeEffect(Unit) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            if (window.isWindowFocused) {
                try {
                    checkClipboard(onDownload)
                } catch (denied: SecurityException) {
                    Log.w("AutoClipboard", "Clipboard access denied", denied)
                }
            }
        }
        App.clipboard.addPrimaryClipChangedListener(listener)
        listener.onPrimaryClipChanged()
        onPauseOrDispose { App.clipboard.removePrimaryClipChangedListener(listener) }
    }
}

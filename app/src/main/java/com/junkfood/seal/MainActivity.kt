package com.junkfood.seal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import com.junkfood.seal.App.Companion.context
import com.junkfood.seal.ui.common.LocalDarkTheme
import com.junkfood.seal.ui.common.SettingsProvider
import com.junkfood.seal.ui.page.AppEntry
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.makeToast
import com.junkfood.seal.util.matchUrlFromSharedText
import com.junkfood.seal.util.setLanguage
import com.junkfood.seal.util.sharedUrlFromText
import kotlinx.coroutines.runBlocking
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.KoinContext

class MainActivity : AppCompatActivity() {
    private val dialogViewModel: DownloadDialogViewModel by viewModel()
    private var lastClipboardText: String? = null
    private var lastAutoDownloadedUrl: String? = null
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        inspectClipboardAndAutoDownload()
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT < 33) {
            runBlocking { setLanguage(PreferenceUtil.getLocaleFromPreference()) }
        }
        enableEdgeToEdge()

        context = this.baseContext
        setContent {
            KoinContext {
                val windowSizeClass = calculateWindowSizeClass(this)
                SettingsProvider(
                    windowWidthSizeClass = windowSizeClass.widthSizeClass,
                    windowHeightSizeClass = windowSizeClass.heightSizeClass,
                ) {
                    SealTheme(
                        darkTheme = LocalDarkTheme.current.isDarkTheme(),
                        isHighContrastModeEnabled = LocalDarkTheme.current.isHighContrastModeEnabled,
                    ) {
                        AppEntry(dialogViewModel = dialogViewModel)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Android only exposes clipboard contents to a foreground activity. Check
        // on resume as a fallback for clipboard changes made while Harbor was paused.
        App.clipboard.addPrimaryClipChangedListener(clipboardListener)
        // onResume can run before the window reaches RESUMED. Post the first read
        // so an existing link is handled once the activity is visibly foregrounded.
        window.decorView.post { inspectClipboardAndAutoDownload() }
    }

    override fun onPause() {
        super.onPause()
        // The listener is kept only while this activity is visible, avoiding
        // background clipboard reads and Android 13 clipboard privacy noise.
        App.clipboard.removePrimaryClipChangedListener(clipboardListener)
    }

    override fun onDestroy() {
        App.clipboard.removePrimaryClipChangedListener(clipboardListener)
        super.onDestroy()
    }

    private fun inspectClipboardAndAutoDownload() {
        if (
            isFinishing ||
                isDestroyed ||
                !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        )
            return
        val clip = App.clipboard.primaryClip ?: return
        val text = clip.readText() ?: return
        if (text == lastClipboardText) return
        lastClipboardText = text
        val url = sharedUrlFromText(text) ?: return
        if (url == lastAutoDownloadedUrl) return
        lastAutoDownloadedUrl = url
        dialogViewModel.postAction(DownloadDialogViewModel.Action.AutoDownload(url))
        makeToast(R.string.task_added)
    }

    private fun ClipData.readText(): String? =
        (0 until itemCount)
            .asSequence()
            .mapNotNull { getItemAt(it).coerceToText(this@MainActivity)?.toString() }
            .joinToString("\n")
            .takeIf(String::isNotBlank)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.getSharedURL()
        if (url != null) {
            dialogViewModel.postAction(DownloadDialogViewModel.Action.ShowSheet(listOf(url)))
        }
    }

    private fun Intent.getSharedURL(): String? {
        val intent = this

        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.dataString
            }

            Intent.ACTION_SEND -> {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedContent ->
                    intent.removeExtra(Intent.EXTRA_TEXT)
                    matchUrlFromSharedText(sharedContent).also { matchedUrl ->
                        if (sharedUrlCached != matchedUrl) {
                            sharedUrlCached = matchedUrl
                        }
                    }
                }
            }

            else -> {
                null
            }
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private var sharedUrlCached = ""
    }
}

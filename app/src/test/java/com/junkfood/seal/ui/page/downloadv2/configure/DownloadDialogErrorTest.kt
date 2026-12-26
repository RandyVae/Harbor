package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.Configure
import com.junkfood.seal.util.DownloadUtil.DownloadPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadDialogErrorTest {

    @Test
    fun xMediaFailureKeepsThePostUrlInTheErrorReport() {
        val postUrl = "https://x.com/example/status/1234567890123456789"

        val result = errorReportUrl(Action.DownloadXMedia(postUrl, XMediaKind.VIDEO))

        assertEquals(postUrl, result)
    }

    @Test
    fun unsupportedErrorActionDoesNotCrashTheErrorPage() {
        assertEquals("", errorReportUrl(Action.Reset))
    }

    @Test
    fun xVideoUsesTheYtDlpExtractor() {
        val postUrl = "https://x.com/example/status/1234567890123456789"

        val route = xMediaDownloadRoute(Action.DownloadXMedia(postUrl, XMediaKind.VIDEO))

        assertEquals(XMediaDownloadRoute.YtDlp(postUrl), route)
    }

    @Test
    fun onlyASingleSharedXPostOpensTheMediaPicker() {
        val post = "https://x.com/i/status/1234567890123456789/video/2"
        val otherUrl = "https://example.org/video"

        assertEquals(post, Configure(listOf("$post?s=46")).singleXPost())
        assertNull(Configure(listOf(otherUrl)).singleXPost())
        assertNull(Configure(listOf(post, otherUrl)).singleXPost())
    }

    @Test
    fun choosingXVideoOverridesOnlyTheSavedAudioOnlySetting() {
        val post = "https://x.com/example/status/1234567890123456789"
        val saved = DownloadPreferences.EMPTY.copy(extractAudio = true, videoResolution = 1080)
        val route = xMediaDownloadRoute(Action.DownloadXMedia(post, XMediaKind.VIDEO))

        val preset = (route as XMediaDownloadRoute.YtDlp).videoPreset(saved)

        assertEquals(listOf(post), preset.urlList)
        assertEquals(saved.copy(extractAudio = false), preset.preferences)
    }

    @Test
    fun xImagesAndGifsUseDirectMediaResolution() {
        val postUrl = "https://x.com/example/status/1234567890123456789"

        val imageRoute = xMediaDownloadRoute(Action.DownloadXMedia(postUrl, XMediaKind.IMAGE))
        val gifRoute = xMediaDownloadRoute(Action.DownloadXMedia(postUrl, XMediaKind.GIF))

        assertEquals(XMediaDownloadRoute.ResolveDirectMedia(postUrl, XMediaKind.IMAGE), imageRoute)
        assertEquals(XMediaDownloadRoute.ResolveDirectMedia(postUrl, XMediaKind.GIF), gifRoute)
    }
}

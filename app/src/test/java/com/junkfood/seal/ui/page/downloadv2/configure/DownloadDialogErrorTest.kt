package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action
import org.junit.Assert.assertEquals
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
    fun xImagesAndGifsUseDirectMediaResolution() {
        val postUrl = "https://x.com/example/status/1234567890123456789"

        val imageRoute = xMediaDownloadRoute(Action.DownloadXMedia(postUrl, XMediaKind.IMAGE))
        val gifRoute = xMediaDownloadRoute(Action.DownloadXMedia(postUrl, XMediaKind.GIF))

        assertEquals(XMediaDownloadRoute.ResolveDirectMedia(postUrl, XMediaKind.IMAGE), imageRoute)
        assertEquals(XMediaDownloadRoute.ResolveDirectMedia(postUrl, XMediaKind.GIF), gifRoute)
    }
}

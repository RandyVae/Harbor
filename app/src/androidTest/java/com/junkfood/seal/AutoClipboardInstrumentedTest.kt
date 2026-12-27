package com.junkfood.seal

import android.content.ClipData
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.download.DownloaderV2
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.GlobalContext

class AutoClipboardInstrumentedTest {
    @Test
    fun foregroundClipboardUrlIsEnqueuedOnce() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val url = "https://example.com/harbor-clipboard-${System.nanoTime()}.mp4"
        val downloader = GlobalContext.get().get<DownloaderV2>()

        try {
            App.clipboard.setPrimaryClip(ClipData.newPlainText("Harbor test", ""))
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
                App.clipboard.setPrimaryClip(ClipData.newPlainText("Harbor test", "copied notes"))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                assertTrue(downloader.getTaskStateMap().keys.none { it.url == url })

                App.clipboard.setPrimaryClip(ClipData.newPlainText("Harbor test", url))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                Thread.sleep(500)
                assertTrue(downloader.getTaskStateMap().keys.any { it.url == url })

                val firstCount = downloader.getTaskStateMap().keys.count { it.url == url }
                App.clipboard.setPrimaryClip(ClipData.newPlainText("Harbor test", url))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                Thread.sleep(300)
                assertTrue(downloader.getTaskStateMap().keys.count { it.url == url } == firstCount)
            }
        } finally {
            App.clipboard.setPrimaryClip(ClipData.newPlainText("Harbor test", ""))
            downloader.getTaskStateMap().keys.filter { it.url == url }.toList().forEach(downloader::remove)
        }
    }
}

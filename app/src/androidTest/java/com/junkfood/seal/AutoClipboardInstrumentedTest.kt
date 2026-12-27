package com.junkfood.seal

import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.util.AUTO_CLIPBOARD
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.copyHarborText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.GlobalContext

class AutoClipboardInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val downloader = GlobalContext.get().get<DownloaderV2>()
    private val url = "https://example.com/harbor-clipboard-${System.nanoTime()}.mp4"

    private fun withHome(enabled: Boolean = true, test: (ActivityScenario<MainActivity>) -> Unit) {
        val previous = AUTO_CLIPBOARD.getBoolean(true)
        try {
            AUTO_CLIPBOARD.updateBoolean(enabled)
            setClip("notes")
            ActivityScenario.launch<MainActivity>(
                Intent(instrumentation.targetContext, MainActivity::class.java)
            ).use {
                instrumentation.waitForIdleSync()
                test(it)
            }
        } finally {
            setClip("")
            AUTO_CLIPBOARD.updateBoolean(previous)
            downloader.getTaskStateMap().keys.filter { it.url == url }.toList().forEach {
                downloader.cancel(it)
                downloader.remove(it)
            }
        }
    }

    private fun setClip(text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText("Harbor test", text)
        if (sensitive) clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        App.clipboard.setPrimaryClip(clip)
        instrumentation.waitForIdleSync()
    }

    private fun assertNotQueued() {
        SystemClock.sleep(350)
        assertTrue(downloader.getTaskStateMap().keys.none { it.url == url })
    }

    @Test
    fun foregroundClipboardUrlIsEnqueuedOnce() = withHome { scenario ->
        assertNotQueued()
        setClip(url)
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (downloader.getTaskStateMap().keys.none { it.url == url } &&
            SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
        assertEquals(1, downloader.getTaskStateMap().keys.count { it.url == url })

        // Remove the first task so replacing the same map key cannot mask a second enqueue.
        val task = downloader.getTaskStateMap().keys.first { it.url == url }
        downloader.cancel(task)
        downloader.remove(task)
        scenario.recreate()
        setClip(url)
        assertNotQueued()
    }

    @Test
    fun ignorePrivateAndAppGeneratedCopies() = withHome {
        setClip(url, sensitive = true)
        assertNotQueued()
        copyHarborText(url)
        assertNotQueued()
    }

    @Test
    fun disabledClipboardDoesNotStartDownloads() = withHome(enabled = false) {
        setClip(url)
        assertNotQueued()
    }
}

package com.junkfood.seal

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.harbor.downloader.debug", appContext.packageName)
    }

    @Test
    fun onlyQuickDownloadActivityHandlesSharedText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
        val matchingActivities = context.packageManager.queryIntentActivities(intent, 0)
        val harborTargets =
            matchingActivities
                .mapNotNull { it.activityInfo }
                .filter { it.packageName == context.packageName }

        assertEquals(1, harborTargets.size)
        assertEquals(QuickDownloadActivity::class.java.name, harborTargets.single().name)
    }

    @Test
    fun downloadForegroundServiceIsDeclaredForAndroid17() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, DownloadService::class.java)
        val serviceInfo = context.packageManager.getServiceInfo(component, 0)

        assertTrue(
            serviceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE !=
                0
        )
    }

    @Test
    fun coldShareOpensTheExactPostUrl() {
        val postUrl = "https://x.com/harbor_test/status/1234567890123456789"
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        ActivityScenario.launch<QuickDownloadActivity>(shareIntent(context, postUrl)).use {
            it.onActivity { activity ->
                assertEquals(postUrl, activity.currentSharedUrl)
                assertEquals(
                    DownloadDialogViewModel.SheetState.Configure(listOf(postUrl)),
                    activity.shareViewModel.sheetStateFlow.value,
                )
            }
        }
    }

    @Test
    fun laterShareReplacesTheCurrentPostUrlAndSheet() {
        val firstPost = "https://x.com/harbor_test/status/1234567890123456789"
        val secondPost = "https://x.com/harbor_test/status/2234567890123456789"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scenario =
            ActivityScenario.launch<QuickDownloadActivity>(shareIntent(context, firstPost))

        scenario.use {
            it.onActivity { activity -> assertEquals(firstPost, activity.currentSharedUrl) }

            it.onActivity { activity ->
                activity.handleIncomingShare(shareIntent(context, secondPost))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            it.onActivity { activity ->
                assertEquals(secondPost, activity.currentSharedUrl)
                assertEquals(
                    DownloadDialogViewModel.SheetState.Configure(listOf(secondPost)),
                    activity.shareViewModel.sheetStateFlow.value,
                )
            }
        }
    }

    private fun shareIntent(context: android.content.Context, postUrl: String) =
        Intent(Intent.ACTION_SEND)
            .setClass(context, QuickDownloadActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Watch this public post $postUrl")
}

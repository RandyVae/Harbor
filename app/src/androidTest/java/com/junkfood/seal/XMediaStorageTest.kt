package com.junkfood.seal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.util.DownloadUtil
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XMediaStorageTest {
    @Test
    fun standalonePhotosAndAnimationsKeepTheirExactQueuePath() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "x-media-test").apply { mkdirs() }
        try {
            val files = listOf("jpg", "png", "gif").map { File(directory, "post.$it") }
            files.forEach { it.writeBytes(byteArrayOf(1)) }
            files.forEach { file ->
                assertEquals(listOf(file.absolutePath), DownloadUtil.scanCompletedXMedia(file))
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}

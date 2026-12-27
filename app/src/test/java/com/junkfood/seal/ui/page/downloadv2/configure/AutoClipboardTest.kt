package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoClipboardTest {
    @Test
    fun xPhotoPermalinkSelectsImageResolver() {
        assertEquals(
            XMediaKind.IMAGE,
            autoClipboardXMediaKind("https://x.com/user/status/42/photo/1"),
        )
    }

    @Test
    fun xVideoPermalinkSelectsVideo() {
        assertEquals(
            XMediaKind.VIDEO,
            autoClipboardXMediaKind("https://twitter.com/user/status/42/video/1"),
        )
    }

    @Test
    fun regularPostUsesSavedDownloadPreset() {
        assertNull(autoClipboardXMediaKind("https://x.com/user/status/42"))
    }
}

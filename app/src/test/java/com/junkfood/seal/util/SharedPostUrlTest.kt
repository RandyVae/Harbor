package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedPostUrlTest {
    @Test
    fun shareCaptionAndTrackingParametersDoNotBecomePartOfThePost() {
        val caption = "来自 X：\nhttps://x.com/i/status/1234567890123456789?s=46&t=share。"

        assertEquals("https://x.com/i/status/1234567890123456789", xPostUrlFromText(caption))
    }

    @Test
    fun keepsTheRequestedMediaIndexForTwitterAndMobileAddresses() {
        val share = "https://mobile.twitter.com/i/web/status/123456789/video/2?s=20"

        assertEquals("https://x.com/i/web/status/123456789/video/2", xPostUrlFromText(share))
        assertEquals("https://x.com/user/status/42/photo/1", xPostUrlFromText("x.com/user/status/42/photo/1"))
    }

    @Test
    fun clipboardSelectionKeepsOtherLinksAndTheirQueryStrings() {
        val regular = "https://example.org/post?name=test&format=mp4"
        val clipboard = "$regular\nhttps://X.COM/user/status/123?s=20"

        assertEquals(listOf(regular, "https://x.com/user/status/123"), findURLsFromString(clipboard))
        assertEquals(listOf(regular), findURLsFromString(clipboard, firstMatchOnly = true))
    }

    @Test
    fun doesNotPromoteNonPostOrEmbeddedHostnamesToX() {
        assertNull(xPostUrlFromText("https://example.org/x.com/user/status/42"))
        assertNull(xPostUrlFromText("https://notx.com/user/status/42"))
        assertNull(xPostUrlFromText("https://x.com/user"))
    }
}

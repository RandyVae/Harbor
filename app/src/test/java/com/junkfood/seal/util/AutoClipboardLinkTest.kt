package com.junkfood.seal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoClipboardLinkTest {
    private val post = "https://x.com/harbor/status/123/photo/2"

    @Test
    fun standalonePostDropsTrackingButKeepsPhotoIndex() {
        assertEquals(ClipboardLink(post, true), clipboardLink("twitter.com/harbor/status/123/photo/2?s=20&t=test"))
        assertEquals(ClipboardLink(post, false), clipboardLink(post))
    }

    @Test
    fun captionsAreNeverReplaced() {
        assertEquals(ClipboardLink(post, false), clipboardLink("看看这张图 $post?s=20"))
        assertEquals(ClipboardLink(post, false), clipboardLink("$post。"))
    }

    @Test
    fun keepStandaloneHttpsMediaLinksIntact() {
        val media = "https://example.com/media.mp4?format=720&option=1"
        assertEquals(ClipboardLink(media, false), clipboardLink(media))
    }

    @Test
    fun ignoreUnrelatedOrAmbiguousClips() {
        for (input in listOf("notes", "mailto:hello@example.com", "ftp://example.com",
            "https://me:pass@example.com/page", "$post https://example.org",
            "App version: 2.0.1\nURL: $post", "a".repeat(8200) + post)) {
            assertNull(input, clipboardLink(input))
        }
    }

    @Test
    fun postAndCleanedCopyTriggerOnlyOneDownload() {
        val recent = ClipboardDeduplicator()
        assertTrue(recent.accept(clipboardLink("$post?s=20")!!.url))
        assertFalse(recent.accept(clipboardLink(post)!!.url))
        assertTrue(recent.accept("https://x.com/harbor/status/124"))
    }
}

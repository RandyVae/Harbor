package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind.GIF
import com.junkfood.seal.download.XMediaKind.IMAGE
import com.junkfood.seal.download.XMediaKind.VIDEO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoMediaKindTest {
    @Test
    fun usesOnlyTheLastPathSegmentAndIgnoresSignedParameters() {
        assertEquals(IMAGE, autoMediaKind("https://example.org/photo.JpEg?token=abc.mp4#x.gif"))
        assertEquals(GIF, autoMediaKind("https://example.org/loop.GIF?v=2"))
        assertEquals(VIDEO, autoMediaKind("https://example.org/clip.webm?download=1"))
        assertNull(autoMediaKind("https://example.org/video.mp4/watch?url=picture.jpg"))
    }

    @Test
    fun supportsPictureFormatParametersAndXImageSizes() {
        assertEquals(IMAGE, autoMediaKind("https://pbs.twimg.com/media/id?format=png&name=orig"))
        assertEquals(IMAGE, autoMediaKind("https://pbs.twimg.com/media/id.jpg:large"))
        assertEquals(GIF, autoMediaKind("https://example.org/resource?format=GIF"))
    }

    @Test
    fun usesResponseTypeForExtensionlessAndMislabeledFiles() {
        val url = "https://example.org/file"
        assertEquals(IMAGE, autoMediaKind(url, "image/webp"))
        assertEquals(GIF, autoMediaKind(url, "IMAGE/GIF; charset=binary"))
        assertEquals(VIDEO, autoMediaKind(url, "video/mp4"))
        assertEquals(GIF, autoMediaKind("$url.mp4", "image/gif"))
        assertEquals(IMAGE, autoMediaKind("$url.avif", "application/octet-stream"))
        assertNull(autoMediaKind("$url.jpg", "text/html; charset=utf-8"))
    }

    @Test
    fun separatesXAnimatedMp4FromOrdinaryVideos() {
        val url = "https://video.twimg.com/tweet_video/abc.mp4?tag=12"
        assertEquals(GIF, autoMediaKind(url))
        assertEquals(GIF, autoMediaKind(url, "video/mp4"))
        assertEquals(VIDEO, autoMediaKind("https://video.twimg.com/ext_tw_video/abc.mp4"))
        assertEquals(VIDEO, autoMediaKind("https://example.org/tweet_video/abc.mp4"))
    }

    @Test
    fun declinesPostsNonMediaAndInvalidInput() {
        assertNull(autoMediaKind("https://x.com/user/status/123/video/1"))
        assertNull(autoMediaKind("https://example.org/download", "application/pdf"))
        assertNull(autoMediaKind("https://example.org/watch"))
        assertNull(autoMediaKind("file:///private/example.jpg"))
        assertNull(autoMediaKind("malformed.gif", "image/gif"))
    }
}

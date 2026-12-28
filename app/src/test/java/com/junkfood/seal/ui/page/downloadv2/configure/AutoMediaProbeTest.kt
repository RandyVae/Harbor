package com.junkfood.seal.ui.page.downloadv2.configure

import com.junkfood.seal.download.XMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMediaProbeTest {
    @Test
    fun marksDirectImagesAndGifFilesForImageStreaming() {
        val image = autoMediaDetection("https://cdn.example.org/photo", "image/jpeg")
        val gif = autoMediaDetection("https://cdn.example.org/animation.gif")

        assertEquals(XMediaKind.IMAGE, image?.kind)
        assertTrue(image?.isDirectMedia == true)
        assertEquals(XMediaKind.GIF, gif?.kind)
        assertTrue(gif?.isDirectMedia == true)
    }

    @Test
    fun keepsXAnimatedGifVideoOnTheConversionPath() {
        val gif =
            autoMediaDetection(
                "https://video.twimg.com/tweet_video/animated.mp4?tag=12",
                "video/mp4",
            )

        assertEquals(XMediaKind.GIF, gif?.kind)
        assertFalse(gif?.isDirectMedia == true)
    }

    @Test
    fun doesNotRouteOrdinaryVideosThroughImageDownloader() {
        val video = autoMediaDetection("https://cdn.example.org/clip.mp4")

        assertEquals(XMediaKind.VIDEO, video?.kind)
        assertTrue(video?.isDirectMedia == true)
        assertNull(autoMediaDetection("https://x.com/user/status/42/video/1"))
    }
}

package com.junkfood.seal.util

import com.junkfood.seal.download.XMediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XMediaResolverTest {

    @Test
    fun recognizesXAndTwitterStatusLinks() {
        assertEquals(
            "1234567890123456789",
            XMediaResolver.statusId("https://x.com/user/status/1234567890123456789/photo/1"),
        )
        assertEquals(
            "1234567890123456789",
            XMediaResolver.statusId("https://mobile.twitter.com/i/web/status/1234567890123456789"),
        )
        assertTrue(XMediaResolver.isXStatusUrl("https://m.x.com/user/status/1234567890123456789"))
    }

    @Test
    fun rejectsNonXHostsAndNonStatusUrls() {
        assertNull(XMediaResolver.statusId("https://example.com/user/status/1234567890123456789"))
        assertNull(XMediaResolver.statusId("https://x.com/user/1234567890123456789"))
        assertFalse(XMediaResolver.isXStatusUrl("not a link"))
    }

    @Test
    fun extractsAllPhotosAndRequestsOriginalImageSize() {
        val response =
            """
            {
              "user": {"screen_name": "harbor_test"},
              "photos": [
                {"url": "https://pbs.twimg.com/media/one?format=jpg&name=small"},
                {"url": "https://pbs.twimg.com/media/two?format=png&name=small"}
              ]
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.IMAGE,
            )

        assertEquals(2, media.size)
        assertEquals("harbor_test", media.first().author)
        assertEquals("https://pbs.twimg.com/media/one?format=jpg&name=orig", media.first().mediaUrl)
        assertEquals(2, media.last().index)
    }

    @Test
    fun picksHighestBitrateVideoVariant() {
        val response =
            """
            {
              "video": {
                "poster": "https://pbs.twimg.com/ext_tw_video_thumb/123/pu/img/cover.jpg?name=small",
                "variants": [
                  {"bitrate": 256000, "url": "https://video.twimg.com/clip-360.mp4"},
                  {"bitrate": 832000, "url": "https://video.twimg.com/clip-720.mp4"}
                ]
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.VIDEO,
            )

        assertEquals(1, media.size)
        assertEquals("https://video.twimg.com/clip-720.mp4", media.single().mediaUrl)
        assertEquals(
            "https://pbs.twimg.com/ext_tw_video_thumb/123/pu/img/cover.jpg?format=jpg&name=orig",
            media.single().thumbnailUrl,
        )
    }

    @Test
    fun extractsAnimatedGifAsVideoSourceForLaterConversion() {
        val response =
            """
            {
              "mediaDetails": [{
                "type": "animated_gif",
                "video_info": {
                  "variants": [
                    {"bitrate": 0, "url": "https://video.twimg.com/gif.mp4?tag=12"}
                  ]
                }
              }]
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.GIF,
            )

        assertEquals(XMediaKind.GIF, media.single().mediaKind)
        assertEquals("https://video.twimg.com/gif.mp4?tag=12", media.single().mediaUrl)
    }

    @Test
    fun fxTwitterFallbackExtractsOriginalPhotos() {
        val response =
            """
            {
              "tweet": {
                "author": {"name": "Harbor Test"},
                "media": {
                  "photos": [
                    {"type": "photo", "url": "https://pbs.twimg.com/media/photo?format=jpg&name=small"}
                  ],
                  "videos": []
                }
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.IMAGE,
            )

        assertEquals(1, media.size)
        assertEquals("Harbor Test", media.single().author)
        assertEquals(
            "https://pbs.twimg.com/media/photo?format=jpg&name=orig",
            media.single().mediaUrl,
        )
    }

    @Test
    fun fxTwitterPhotoSelectionSkipsVideoInMixedMediaPost() {
        val response =
            """
            {
              "tweet": {
                "author": {"name": "Harbor Test"},
                "media": {
                  "photos": [
                    {"type": "photo", "url": "https://pbs.twimg.com/media/photo?format=jpg&name=small"}
                  ],
                  "videos": [
                    {"type": "video", "url": "https://video.twimg.com/ext_tw_video/video.mp4"}
                  ]
                }
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.IMAGE,
            )

        assertEquals(1, media.size)
        assertEquals(XMediaKind.IMAGE, media.single().mediaKind)
        assertEquals(
            "https://pbs.twimg.com/media/photo?format=jpg&name=orig",
            media.single().mediaUrl,
        )
    }

    @Test
    fun automaticResolutionKeepsPhotosVideosAndAnimatedGifsDistinct() {
        val response =
            """
            {
              "tweet": {
                "media": {
                  "photos": [{"type": "photo", "url": "https://pbs.twimg.com/media/photo.jpg"}],
                  "videos": [{"type": "video", "url": "https://video.twimg.com/ext_tw_video/video.mp4"}],
                  "all": [{"type": "gif", "url": "https://video.twimg.com/tweet_video/animated.mp4"}]
                }
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseAllMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
            )

        assertEquals(
            setOf(XMediaKind.IMAGE, XMediaKind.VIDEO, XMediaKind.GIF),
            media.map { it.mediaKind }.toSet(),
        )
        assertEquals(3, media.size)
    }

    @Test
    fun vxTwitterPhotoSelectionSkipsVideoInMixedMediaPost() {
        val response =
            """
            {
              "user_name": "Harbor Test",
              "media_extended": [
                {
                  "type": "image",
                  "url": "https://pbs.twimg.com/media/photo.png?format=png&name=small"
                },
                {
                  "type": "video",
                  "url": "https://video.twimg.com/ext_tw_video/video.mp4"
                }
              ]
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.IMAGE,
            )

        assertEquals(1, media.size)
        assertEquals(XMediaKind.IMAGE, media.single().mediaKind)
        assertEquals(
            "https://pbs.twimg.com/media/photo.png?format=png&name=orig",
            media.single().mediaUrl,
        )
    }

    @Test
    fun fxTwitterGifSelectionUsesOnlyAnimatedGifItems() {
        val response =
            """
            {
              "tweet": {
                "media": {
                  "all": [
                    {
                      "type": "video",
                      "url": "https://video.twimg.com/ext_tw_video/regular.mp4"
                    },
                    {
                      "type": "gif",
                      "url": "https://video.twimg.com/tweet_video/animated.mp4"
                    }
                  ]
                }
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.GIF,
            )

        assertEquals(1, media.size)
        assertEquals(XMediaKind.GIF, media.single().mediaKind)
        assertEquals("https://video.twimg.com/tweet_video/animated.mp4", media.single().mediaUrl)
    }

    @Test
    fun vxTwitterFallbackExtractsAnimatedGifMp4() {
        val response =
            """
            {
              "user_name": "Harbor Test",
              "media_extended": [{
                "type": "gif",
                "url": "https://video.twimg.com/tweet_video/animated.mp4",
                "thumbnail_url": "https://pbs.twimg.com/tweet_video_thumb/animated.jpg"
              }]
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.GIF,
            )

        assertEquals(XMediaKind.GIF, media.single().mediaKind)
        assertEquals("Harbor Test", media.single().author)
        assertEquals("https://video.twimg.com/tweet_video/animated.mp4", media.single().mediaUrl)
    }

    @Test
    fun gifSelectionDoesNotIncludeRegularVideo() {
        val response =
            """
            {
              "video": {
                "variants": [{"url": "https://video.twimg.com/regular-video.mp4"}]
              },
              "animatedGif": {
                "variants": [{"url": "https://video.twimg.com/animated-gif.mp4"}]
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/harbor_test/status/1234567890123456789",
                statusId = "1234567890123456789",
                body = response,
                mediaKind = XMediaKind.GIF,
            )

        assertEquals("https://video.twimg.com/animated-gif.mp4", media.single().mediaUrl)
    }

    @Test
    fun generatesTheSyndicationTokenUsedByYtDlp() {
        assertEquals("3vmksnaiclg", XMediaResolver.syndicationToken("1600009362759733248"))
    }

    @Test
    fun sameAnimatedClipInBothFieldsQueuesOnlyOneGif() {
        val body =
            """{"tweet":{"media":{"videos":[{"type":"gif","url":"https://video.twimg.com/tweet_video/loop.mp4"}],"all":[{"type":"gif","url":"https://video.twimg.com/tweet_video/loop.mp4"}]}}}"""
        val media = XMediaResolver.parseAllMedia("https://x.com/demo/status/42", "42", body)
        org.junit.Assert.assertEquals(
            listOf(com.junkfood.seal.download.XMediaKind.GIF),
            media.map { it.mediaKind },
        )
    }

    @Test
    fun fxTwitterPrefersHighestBitrateMp4VariantAndReadsQuoteTweetMedia() {
        val body =
            """
            {
              "tweet": {
                "author": {"screen_name": "quoter"},
                "media": {},
                "quote": {
                  "media": {
                    "videos": [{
                      "type": "video",
                      "url": "https://video.twimg.com/amplify_video/55/pl/master.m3u8",
                      "variants": [
                        {"bitrate": 0, "content_type": "application/x-mpegURL", "url": "https://video.twimg.com/amplify_video/55/pl/master.m3u8"},
                        {"bitrate": 832000, "content_type": "video/mp4", "url": "https://video.twimg.com/amplify_video/55/vid/640x360/low.mp4"},
                        {"bitrate": 2176000, "content_type": "video/mp4", "url": "https://video.twimg.com/amplify_video/55/vid/1280x720/high.mp4"}
                      ]
                    }]
                  }
                }
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://x.com/quoter/status/55",
                statusId = "55",
                body = body,
                mediaKind = XMediaKind.VIDEO,
            )

        assertEquals(
            "https://video.twimg.com/amplify_video/55/vid/1280x720/high.mp4",
            media.single().mediaUrl,
        )
    }

    @Test
    fun vxTwitterReadsQuotedTweetMediaAndRecognizesMirrorDomains() {
        val body =
            """
            {
              "user_name": "Quoter",
              "media_extended": [],
              "qrt": {
                "media_extended": [
                  {"type": "video", "url": "https://video.twimg.com/ext_tw_video/77/vid/dance.mp4"}
                ]
              }
            }
            """
                .trimIndent()

        val media =
            XMediaResolver.parseMedia(
                statusUrl = "https://fxtwitter.com/quoter/status/77",
                statusId = "77",
                body = body,
                mediaKind = XMediaKind.VIDEO,
            )
        assertEquals(
            "https://video.twimg.com/ext_tw_video/77/vid/dance.mp4",
            media.single().mediaUrl,
        )
        assertTrue(XMediaResolver.isXStatusUrl("https://fxtwitter.com/user/status/77"))
        assertTrue(XMediaResolver.isXStatusUrl("https://vxtwitter.com/user/status/77"))
        assertTrue(XMediaResolver.isXStatusUrl("https://fixupx.com/user/status/77"))
    }
}

package com.junkfood.seal.util

import com.junkfood.seal.download.XMediaKind
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.ui.page.downloadv2.configure.submitInputUrlAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliDownloadOptionsTest {
    @Test
    fun detectsAllBilibiliHostsAndExtractorFallbacks() {
        val positiveUrls =
            listOf(
                "https://www.bilibili.com/video/BV1Fs2WzTEqC/",
                "https://bilibili.com/video/BV1Fs2WzTEqC",
                "https://m.bilibili.com/video/BV1Fs2WzTEqC",
                "https://b23.tv/BV1Fs2WzTEqC",
                "https://bili2233.cn/AbCdEf",
                "https://www.bilibili.tv/en/video/2045730385",
                "https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/11/82/44845828211-1-30280.m4s",
            )
        for (url in positiveUrls) {
            assertTrue("Expected Bilibili request for $url", DownloadUtil.isBilibiliRequest(url))
        }

        assertTrue(
            DownloadUtil.isBilibiliRequest(
                url = "https://example.org/redirect/123",
                extractorKey = "BiliBili",
            )
        )
        assertTrue(
            DownloadUtil.isBilibiliRequest(
                url = "https://example.org/redirect/123",
                extractorKey = "BiliBiliBangumi",
            )
        )
        assertTrue(
            DownloadUtil.isBilibiliRequest(
                url = "https://example.org/redirect/123",
                extractorKey = "BiliIntl",
            )
        )
        assertTrue(
            DownloadUtil.isBilibiliRequest(
                url = "https://example.org/redirect/123",
                webpageUrl = "https://www.bilibili.com/video/BV1Fs2WzTEqC",
            )
        )

        val negativeUrls =
            listOf(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                "https://x.com/SpaceX/status/2080826996490199070",
                "https://notbilibili.com/video/BV1Fs2WzTEqC",
                "https://example.org/bilibili.com/video/BV1Fs2WzTEqC",
            )
        for (url in negativeUrls) {
            assertFalse("Unexpected Bilibili match for $url", DownloadUtil.isBilibiliRequest(url))
        }
    }

    @Test
    fun bilibiliForcesBoundedHttpChunkSizeAndDisablesAria2c() {
        assertEquals("10M", DownloadUtil.bilibiliHttpChunkSize(isBilibiliRequest = true))
        assertNull(DownloadUtil.bilibiliHttpChunkSize(isBilibiliRequest = false))

        assertFalse(DownloadUtil.shouldUseAria2c(aria2cEnabled = true, isBilibiliRequest = true))
        assertFalse(DownloadUtil.shouldUseAria2c(aria2cEnabled = false, isBilibiliRequest = true))
        assertTrue(DownloadUtil.shouldUseAria2c(aria2cEnabled = true, isBilibiliRequest = false))
        assertFalse(DownloadUtil.shouldUseAria2c(aria2cEnabled = false, isBilibiliRequest = false))
    }

    @Test
    fun normalizesBareBilibiliHostsAndUpgradesHttp() {
        assertEquals(
            "https://www.bilibili.com/video/BV1Fs2WzTEqC",
            normalizeBilibiliUrl("https://bilibili.com/video/BV1Fs2WzTEqC"),
        )
        assertEquals(
            "https://www.bilibili.com/video/BV1Fs2WzTEqC?p=2",
            normalizeBilibiliUrl("http://bilibili.com/video/BV1Fs2WzTEqC?p=2"),
        )
        assertEquals(
            "https://b23.tv/BV1Fs2WzTEqC",
            normalizeBilibiliUrl("http://b23.tv/BV1Fs2WzTEqC"),
        )
        assertEquals(
            "https://www.bilibili.com/video/BV1Fs2WzTEqC",
            normalizeBilibiliUrl("https://m.bilibili.com/video/BV1Fs2WzTEqC"),
        )
        assertEquals(
            "https://www.bilibili.com/video/BV1Fs2WzTEqC?p=2",
            normalizeBilibiliUrl(
                "https://m.bilibili.com/video/BV1Fs2WzTEqC?share_source=copy_web&buvid=TEST&p=2"
            ),
        )
        assertEquals(
            "https://www.bilibili.tv/en/video/2045730385",
            normalizeBilibiliUrl("https://bilibili.tv/en/video/2045730385"),
        )
        assertEquals(
            "https://example.org/video?from=bilibili.com",
            normalizeBilibiliUrl("https://example.org/video?from=bilibili.com"),
        )
    }

    @Test
    fun extractsAndNormalizesBilibiliShareCaptionsAndBareLinks() {
        assertEquals(
            listOf("https://b23.tv/BV1Fs2WzTEqC"),
            findURLsFromString("【《医闹失败》】 https://b23.tv/BV1Fs2WzTEqC"),
        )
        assertEquals(
            listOf("https://www.bilibili.com/video/BV1Fs2WzTEqC/"),
            findURLsFromString(
                "【标题】 https://bilibili.com/video/BV1Fs2WzTEqC/?share_source=copy_web"
            ),
        )
        assertEquals(
            listOf("https://b23.tv/BV1Fs2WzTEqC"),
            findURLsFromString("看这个 b23.tv/BV1Fs2WzTEqC】"),
        )
        assertEquals(
            listOf("https://www.bilibili.com/video/BV1Fs2WzTEqC"),
            findURLsFromString("bilibili.com/video/BV1Fs2WzTEqC"),
        )
        assertEquals(
            emptyList<String>(),
            findURLsFromString("notbilibili.com/video/BV1Fs2WzTEqC"),
        )
    }

    @Test
    fun clipboardLinkAcceptsBilibiliShareCaptionsWithoutWriteBack() {
        assertEquals(
            ClipboardLink("https://b23.tv/BV1Fs2WzTEqC", writeBack = false),
            clipboardLink("【《医闹失败》】 https://b23.tv/BV1Fs2WzTEqC"),
        )
        assertEquals(
            ClipboardLink("https://www.bilibili.com/video/BV1Fs2WzTEqC", writeBack = false),
            clipboardLink("https://bilibili.com/video/BV1Fs2WzTEqC"),
        )
        assertNull(clipboardLink("去逛逛 https://www.bilibili.com/"))
        assertNull(clipboardLink("App version: 2.1.4\nURL: https://www.bilibili.com/video/BV1Fs2WzTEqC"))
    }

    @Test
    fun submitInputUrlActionExtractsCaptionsAndHandlesMultipleUrls() {
        assertEquals(
            DownloadDialogViewModel.Action.DetectMedia("https://b23.tv/BV1Fs2WzTEqC"),
            submitInputUrlAction("【《医闹失败》】 https://b23.tv/BV1Fs2WzTEqC", null),
        )
        assertEquals(
            DownloadDialogViewModel.Action.ProceedWithURLs(
                listOf(
                    "https://www.bilibili.com/video/BV1Fs2WzTEqC",
                    "https://b23.tv/BV1VB2WztE1U",
                )
            ),
            submitInputUrlAction(
                "https://bilibili.com/video/BV1Fs2WzTEqC\nhttps://b23.tv/BV1VB2WztE1U",
                null,
            ),
        )
        assertEquals(
            DownloadDialogViewModel.Action.DownloadXMedia(
                "https://x.com/user/status/42",
                XMediaKind.IMAGE,
            ),
            submitInputUrlAction("https://x.com/user/status/42", XMediaKind.IMAGE),
        )
        assertNull(submitInputUrlAction("   ", null))
    }

    @Test
    fun jsonFormatDecodesBilibiliInlineSubtitlesAndExplicitNullMaps() {
        val inlineSubtitleJson =
            """
            {
              "id": "BV1Fs2WzTEqC",
              "title": "Bilibili Test",
              "extractor_key": "BiliBili",
              "ext": "mp4",
              "subtitles": {
                "zh-CN": [
                  {
                    "ext": "srt",
                    "data": "1\n00:00:00,000 --> 00:00:01,000\nhello"
                  }
                ]
              },
              "automatic_captions": null
            }
            """
                .trimIndent()
        val parsedInline = DownloadUtil.jsonFormat.decodeFromString<VideoInfo>(inlineSubtitleJson)
        assertEquals("BV1Fs2WzTEqC", parsedInline.id)
        assertEquals("srt", parsedInline.subtitles["zh-CN"]?.single()?.ext)
        assertEquals("", parsedInline.subtitles["zh-CN"]?.single()?.url)
        assertTrue(parsedInline.automaticCaptions.isEmpty())

        val nullSubtitlesJson =
            """
            {
              "id": "BV1Fs2WzTEqC",
              "title": "Null Subs",
              "extractor_key": "BiliBili",
              "ext": "mp4",
              "subtitles": null,
              "automatic_captions": null
            }
            """
                .trimIndent()
        val parsedNull = DownloadUtil.jsonFormat.decodeFromString<VideoInfo>(nullSubtitlesJson)
        assertTrue(parsedNull.subtitles.isEmpty())
        assertTrue(parsedNull.automaticCaptions.isEmpty())
    }

    @Test
    fun bilibiliMediaResolverExtractsIdentitySignsWbiAndParsesPlayUrl() {
        val bv = BilibiliMediaResolver.extractVideoIdentity("https://m.bilibili.com/video/BV15gSjz5Eh5?p=2&share_source=copy")
        assertEquals("BV15gSjz5Eh5", bv?.bvid)
        assertEquals(2, bv?.page)

        val av = BilibiliMediaResolver.extractVideoIdentity("https://www.bilibili.com/video/av170001/")
        assertEquals("170001", av?.aid)
        assertEquals(1, av?.page)

        val mixin =
            BilibiliMediaResolver.wbiMixinKey(
                "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
                "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png",
            )
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin)

        val signed =
            BilibiliMediaResolver.signWbiParams(
                mapOf("bvid" to "BV1ZNfwYWEvZ", "cid" to "12345"),
                mixinKey = mixin,
                timestampSec = 1700000000L,
            )
        assertTrue(signed.contains("bvid=BV1ZNfwYWEvZ"))
        assertTrue(signed.contains("w_rid="))

        val viewJson =
            """
            {
              "code": 0,
              "data": {
                "bvid": "BV15gSjz5Eh5",
                "cid": 100,
                "title": "Dance",
                "owner": {"name": "UP"},
                "pic": "http://i0.hdslb.com/cover.jpg",
                "duration": 180,
                "pages": [
                  {"cid": 101, "part": "Part1", "duration": 90},
                  {"cid": 102, "part": "Part2", "duration": 90}
                ]
              }
            }
            """
                .trimIndent()
        val view = BilibiliMediaResolver.parseViewResponse(viewJson, requestedPage = 2)
        assertEquals(102L, view?.cid)
        assertEquals(2, view?.page)
        assertEquals("https://i0.hdslb.com/cover.jpg", view?.thumbnailUrl)
        assertEquals("Dance p02 Part2", view?.title)

        val playJson =
            """
            {
              "code": 0,
              "data": {
                "durl": [{
                  "url": "https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/video.mp4",
                  "backup_url": [
                    "https://upos-hz-mirrorakam.akamaized.net/upgcxcode/video.mp4",
                    "http://evil.example.com/bad.mp4"
                  ]
                }]
              }
            }
            """
                .trimIndent()
        val parsed = BilibiliMediaResolver.parsePlayUrlResponse(playJson)
        assertEquals("https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/video.mp4", parsed?.first)
        assertEquals(
            listOf("https://upos-hz-mirrorakam.akamaized.net/upgcxcode/video.mp4"),
            parsed?.second,
        )
    }

    @Test
    fun networkUtilParsesHttpAndSocksProxies() {
        val http = NetworkUtil.parseProxy("http://127.0.0.1:7890")
        assertEquals(java.net.Proxy.Type.HTTP, http?.type())

        val socks = NetworkUtil.parseProxy("socks5://127.0.0.1:1080")
        assertEquals(java.net.Proxy.Type.SOCKS, socks?.type())

        assertNull(NetworkUtil.parseProxy("ftp://127.0.0.1:21"))
        assertNull(NetworkUtil.parseProxy(""))
    }
}

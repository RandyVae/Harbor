import Foundation
import HarborCore
import Testing

@Suite("BilibiliMediaResolver")
struct BilibiliMediaResolverTests {
    @Test func normalizesBareAndMobileHostsAndStripsTrackingParams() {
        #expect(
            BilibiliMediaResolver.normalizeURL("https://bilibili.com/video/BV1ZNfwYWEvZ")
                == "https://www.bilibili.com/video/BV1ZNfwYWEvZ"
        )
        #expect(
            BilibiliMediaResolver.normalizeURL(
                "http://m.bilibili.com/video/BV15gSjz5Eh5?share_source=copy_web&buvid=TEST&p=2"
            ) == "https://www.bilibili.com/video/BV15gSjz5Eh5?p=2"
        )
        #expect(
            BilibiliMediaResolver.normalizeURL("http://b23.tv/BV1ZNfwYWEvZ")
                == "https://b23.tv/BV1ZNfwYWEvZ"
        )
    }

    @Test func extractsVideoIdentityFromBVAndAVLinks() {
        let bv = BilibiliMediaResolver.extractVideoIdentity(from: "https://m.bilibili.com/video/BV15gSjz5Eh5?p=2&share_source=copy")
        #expect(bv?.bvid == "BV15gSjz5Eh5")
        #expect(bv?.page == 2)

        let av = BilibiliMediaResolver.extractVideoIdentity(from: "https://www.bilibili.com/video/av170001/")
        #expect(av?.aid == "170001")
        #expect(av?.page == 1)
    }

    @Test func signsWbiParametersDeterministically() {
        let mixin = BilibiliMediaResolver.wbiMixinKey(
            imgURL: "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
            subURL: "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"
        )
        #expect(mixin == "ea1db124af3c7062474693fa704f4ff8")
        let signed = BilibiliMediaResolver.signWbiParams(
            ["bvid": "BV1ZNfwYWEvZ", "cid": "12345"],
            mixinKey: mixin,
            timestamp: 1_700_000_000
        )
        #expect(signed.contains("bvid=BV1ZNfwYWEvZ"))
        #expect(signed.contains("w_rid="))
    }

    @Test func parsesViewAndPlayURLResponses() {
        let viewData = """
        {
          "code": 0,
          "data": {
            "bvid": "BV15gSjz5Eh5",
            "cid": 100,
            "title": "Dance",
            "owner": { "name": "UP" },
            "pic": "http://i0.hdslb.com/cover.jpg",
            "duration": 180,
            "pages": [
              { "cid": 101, "part": "Part1", "duration": 90 },
              { "cid": 102, "part": "Part2", "duration": 90 }
            ]
          }
        }
        """.data(using: .utf8)!
        let meta = BilibiliMediaResolver.parseViewResponse(viewData, requestedPage: 2)
        #expect(meta?.cid == 102)
        #expect(meta?.page == 2)
        #expect(meta?.thumbnailURL == "https://i0.hdslb.com/cover.jpg")
        #expect(meta?.title == "Dance p02 Part2")

        let playData = """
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
        """.data(using: .utf8)!
        let parsed = BilibiliMediaResolver.parsePlayURLResponse(playData)
        #expect(parsed?.primary == "https://upos-sz-mirrorcosov.bilivideo.com/upgcxcode/video.mp4")
        #expect(parsed?.backups == ["https://upos-hz-mirrorakam.akamaized.net/upgcxcode/video.mp4"])
    }
}

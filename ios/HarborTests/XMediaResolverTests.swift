import Foundation
import HarborCore
import Testing

@Suite("XMediaResolver")
struct XMediaResolverTests {
    @Test func extractsStatusIDFromVariants() {
        #expect(XMediaResolver.statusID(from: "https://x.com/SpaceX/status/2080826996490199070?s=20&t=abc") == "2080826996490199070")
        #expect(XMediaResolver.statusID(from: "https://mobile.twitter.com/i/web/status/1581185279376838657") == "1581185279376838657")
        #expect(XMediaResolver.statusID(from: "https://example.com/status/12345") == nil)
        #expect(XMediaResolver.isXStatusURL("https://www.x.com/user/status/2017012886430769609"))
    }

    @Test func canonicalizesAndStripsTrackingParams() {
        let canonical = XMediaResolver.canonicalStatusURL(from: "https://mobile.twitter.com/kuyacoy/status/1581185279376838657?s=46&t=xyz#frag")
        #expect(canonical == "https://x.com/kuyacoy/status/1581185279376838657")
    }

    @Test func generatesNonEmptySyndicationToken() {
        let token = XMediaResolver.syndicationToken(for: "1581185279376838657")
        #expect(!token.isEmpty)
        #expect(!token.contains("0"))
        #expect(!token.contains("."))
    }

    @Test func parsesSyndicationPhotosAndVideos() throws {
        let json = """
        {
          "text": "Launch photo https://t.co/abc",
          "user": { "screen_name": "SpaceX" },
          "photos": [
            { "url": "https://pbs.twimg.com/media/ABC123.jpg?name=small" }
          ],
          "mediaDetails": [
            {
              "type": "video",
              "media_url_https": "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/thumb.jpg",
              "video_info": {
                "variants": [
                  { "bitrate": 832000, "url": "https://video.twimg.com/ext_tw_video/1/pu/vid/640x360/low.mp4" },
                  { "bitrate": 2176000, "url": "https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/high.mp4" }
                ]
              }
            }
          ]
        }
        """.data(using: .utf8)!

        let all = try XMediaResolver.parseAllMedia(statusURL: "https://x.com/SpaceX/status/1", statusID: "1", data: json)
        #expect(all.count == 2)
        let photo = all.first { $0.mediaKind == .image }
        let video = all.first { $0.mediaKind == .video }
        #expect(photo?.mediaURL.contains("name=orig") == true)
        #expect(video?.mediaURL.contains("1280x720/high.mp4") == true)
        #expect(photo?.author == "@SpaceX")
    }

    @Test func parsesFxTwitterAndDeduplicatesGifFromVideo() throws {
        let json = """
        {
          "tweet": {
            "text": "Looping GIF",
            "author": { "screen_name": "pdxdylan" },
            "media": {
              "videos": [
                { "type": "gif", "url": "https://video.twimg.com/tweet_video/LOOP.mp4", "thumbnail_url": "https://pbs.twimg.com/tweet_video_thumb/LOOP.jpg" }
              ],
              "all": [
                { "type": "gif", "url": "https://video.twimg.com/tweet_video/LOOP.mp4" }
              ]
            }
          }
        }
        """.data(using: .utf8)!

        let all = try XMediaResolver.parseAllMedia(statusURL: "https://x.com/pdxdylan/status/2", statusID: "2", data: json)
        #expect(all.count == 1)
        #expect(all.first?.mediaKind == .gif)
        #expect(all.first?.isAnimatedGifMP4 == true)
    }

    @Test func parsesVxTwitterMediaExtended() throws {
        let json = """
        {
          "user_name": "HarborTester",
          "media_extended": [
            { "type": "image", "url": "https://pbs.twimg.com/media/XYZ.png" },
            { "type": "video", "url": "https://video.twimg.com/amplify_video/99/vid/avc1/1080.mp4" }
          ]
        }
        """.data(using: .utf8)!

        let images = try XMediaResolver.parseMedia(statusURL: "https://x.com/test/status/9", statusID: "9", data: json, kind: .image)
        let videos = try XMediaResolver.parseMedia(statusURL: "https://x.com/test/status/9", statusID: "9", data: json, kind: .video)
        #expect(images.first?.mediaURL.contains("name=orig") == true)
        #expect(videos.first?.mediaKind == .video)
    }

    @Test func parsesQuoteTweetVideoAndPrefersMp4Variants() throws {
        let fxJson = """
        {
          "tweet": {
            "author": { "screen_name": "quoter" },
            "media": {},
            "quote": {
              "media": {
                "videos": [{
                  "type": "video",
                  "url": "https://video.twimg.com/amplify_video/55/pl/master.m3u8",
                  "variants": [
                    { "bitrate": 0, "content_type": "application/x-mpegURL", "url": "https://video.twimg.com/amplify_video/55/pl/master.m3u8" },
                    { "bitrate": 832000, "content_type": "video/mp4", "url": "https://video.twimg.com/amplify_video/55/vid/640x360/low.mp4" },
                    { "bitrate": 2176000, "content_type": "video/mp4", "url": "https://video.twimg.com/amplify_video/55/vid/1280x720/high.mp4" }
                  ]
                }]
              }
            }
          }
        }
        """.data(using: .utf8)!
        let fxVideos = try XMediaResolver.parseMedia(statusURL: "https://x.com/quoter/status/55", statusID: "55", data: fxJson, kind: .video)
        #expect(fxVideos.first?.mediaURL == "https://video.twimg.com/amplify_video/55/vid/1280x720/high.mp4")

        let vxJson = """
        {
          "user_name": "Quoter",
          "media_extended": [],
          "qrt": {
            "media_extended": [
              { "type": "video", "url": "https://video.twimg.com/ext_tw_video/77/vid/dance.mp4" }
            ]
          }
        }
        """.data(using: .utf8)!
        let vxVideos = try XMediaResolver.parseMedia(statusURL: "https://fxtwitter.com/quoter/status/77", statusID: "77", data: vxJson, kind: .video)
        #expect(vxVideos.first?.mediaURL == "https://video.twimg.com/ext_tw_video/77/vid/dance.mp4")
        #expect(XMediaResolver.isXStatusURL("https://fxtwitter.com/user/status/77"))
        #expect(XMediaResolver.isXStatusURL("https://vxtwitter.com/user/status/77"))
        #expect(XMediaResolver.isXStatusURL("https://fixupx.com/user/status/77"))
    }
}

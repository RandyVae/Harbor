import Foundation
import HarborCore
import Testing

@Suite("AutoClipboard & MediaKind")
struct AutoClipboardAndKindTests {
    @Test func stripsTrackingOnStandaloneXPost() {
        let link = AutoClipboardEngine.extractClipboardLink(from: "https://x.com/SpaceX/status/2080826996490199070?s=20&t=foo")
        #expect(link?.url == "https://x.com/SpaceX/status/2080826996490199070")
        #expect(link?.shouldWriteBackCleaned == true)
    }

    @Test func preservesCaptionAndDoesNotWriteBack() {
        let link = AutoClipboardEngine.extractClipboardLink(from: "Cool launch! https://x.com/SpaceX/status/2080826996490199070?s=20")
        #expect(link?.url == "https://x.com/SpaceX/status/2080826996490199070")
        #expect(link?.shouldWriteBackCleaned == false)
    }

    @Test func rejectsUnsafeOrMultipleLinks() {
        #expect(AutoClipboardEngine.extractClipboardLink(from: "http://example.com/a.mp4") == nil)
        #expect(AutoClipboardEngine.extractClipboardLink(from: "https://a.com/1.mp4 https://b.com/2.mp4") == nil)
        #expect(AutoClipboardEngine.extractClipboardLink(from: "App version: 2.1.3") == nil)
        #expect(AutoClipboardEngine.extractClipboardLink(from: "https://user:pass@example.com/a.mp4") == nil)
    }

    @Test func deduplicatorPreventsSelfTriggerAndDuplicates() {
        let dedup = ClipboardDeduplicator()
        dedup.markOwnCopy("https://x.com/a/status/1")
        #expect(dedup.isOwnCopy("https://x.com/a/status/1"))
        #expect(dedup.accept(url: "https://x.com/a/status/1") == true)
        #expect(dedup.accept(url: "https://x.com/a/status/1") == false)
        #expect(dedup.accept(url: "https://x.com/a/status/2") == true)
    }

    @Test func classifiesDirectMediaAndTweetGifVideo() {
        #expect(AutoMediaKind.classify(urlString: "https://video.twimg.com/tweet_video/abc.mp4", contentType: "video/mp4") == .gif)
        #expect(AutoMediaKind.classify(urlString: "https://cdn.example.com/photo?format=png") == .image)
        #expect(AutoMediaKind.classify(urlString: "https://cdn.example.com/song.m4a") == .audio)
        #expect(AutoMediaKind.classify(urlString: "https://cdn.example.com/clip.mp4") == .video)
        #expect(AutoMediaKind.classify(urlString: "https://cdn.example.com/file", contentType: "image/gif") == .gif)
        #expect(AutoMediaKind.detectSourceKind(urlString: "【跳舞视频】 https://b23.tv/BV1ZNfwYWEvZ") == .bilibili)
        let biliClip = AutoClipboardEngine.extractClipboardLink(from: "【跳舞视频】 https://b23.tv/BV1ZNfwYWEvZ")
        #expect(biliClip?.url == "https://b23.tv/BV1ZNfwYWEvZ")
        #expect(biliClip?.shouldWriteBackCleaned == false)
    }
}

@Suite("FilenameAllocator & Releases")
struct FilenameAndReleaseTests {
    @Test func allocatesSequentialDuplicateNames() {
        let existing: Set<String> = ["Clip.mp4", "Clip (2).mp4"]
        let next = FilenameAllocator.uniqueFileName(baseName: "Clip", extension: "mp4", existingNames: existing)
        #expect(next == "Clip (3).mp4")
    }

    @Test func sanitizesInvalidCharactersAndTruncates() {
        let dirty = String(repeating: "a/b:c", count: 40)
        let clean = FilenameAllocator.sanitizeBaseName(dirty)
        #expect(!clean.contains("/"))
        #expect(!clean.contains(":"))
        #expect(clean.count <= FilenameAllocator.maxBaseNameLength)
    }

    @Test func evaluatesGitHubReleasesCorrectly() {
        let releases = [
            GitHubReleaseInfo(tagName: "v2.1.3", name: "2.1.3", htmlURL: "https://example.com/213", body: "Current", draft: false, prerelease: false, publishedAt: nil),
            GitHubReleaseInfo(tagName: "v2.2.0-beta.1", name: "beta", htmlURL: "https://example.com/220b", body: "Beta", draft: false, prerelease: true, publishedAt: nil),
            GitHubReleaseInfo(tagName: "v3.0.0", name: "draft", htmlURL: "https://example.com/300", body: "Draft", draft: true, prerelease: false, publishedAt: nil),
        ]
        #expect(GitHubReleaseChecker.evaluate(releases: releases, currentVersion: "2.1.3", includePrerelease: false) == .upToDate(current: "2.1.3"))
        if case .updateAvailable(let latest, _, _) = GitHubReleaseChecker.evaluate(releases: releases, currentVersion: "2.1.3", includePrerelease: true) {
            #expect(latest == "2.2.0")
        } else {
            Issue.record("Expected prerelease update 2.2.0 when includePrerelease is true")
        }
    }

    @Test func parsesDeepLinks() {
        let url = SharedInboxStore.makeDeepLink(url: "https://x.com/SpaceX/status/123", choice: .video, autoStart: false)!
        let parsed = SharedInboxStore.parseDeepLink(url)
        #expect(parsed?.targetURL == "https://x.com/SpaceX/status/123")
        #expect(parsed?.choice == .video)
        #expect(parsed?.autoStart == false)
    }

    @MainActor
    @Test func libraryStoreFiltersSortsAndDeletes() throws {
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent("harbor_test_\(UUID().uuidString)")
        let mediaDir = tempDir.appendingPathComponent("media")
        let thumbDir = tempDir.appendingPathComponent("thumbs")
        let indexURL = tempDir.appendingPathComponent("library.json")
        defer { try? FileManager.default.removeItem(at: tempDir) }

        try FileManager.default.createDirectory(at: mediaDir, withIntermediateDirectories: true)
        let f1 = mediaDir.appendingPathComponent("a.mp4")
        let f2 = mediaDir.appendingPathComponent("b.gif")
        try Data("video".utf8).write(to: f1)
        try Data("gifdata".utf8).write(to: f2)

        let store = MediaLibraryStore(mediaDirectory: mediaDir, thumbnailsDirectory: thumbDir, indexURL: indexURL)
        #expect(store.count(for: nil) == 2)
        #expect(store.count(for: .video) == 1)
        #expect(store.count(for: .gif) == 1)

        if let gifItem = store.filtered(kind: .gif).first {
            #expect(gifItem.formattedDuration == nil)
            store.delete(gifItem)
        }
        #expect(store.count(for: nil) == 1)
    }
}

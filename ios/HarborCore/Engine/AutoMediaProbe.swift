import Foundation

/// Port of Harbor Android's `AutoMediaKind.kt` with first-class audio and HLS support.
public enum AutoMediaKind {
    private static let gifExtensions: Set<String> = ["gif"]
    private static let imageExtensions: Set<String> = ["jpg", "jpeg", "png", "webp", "avif", "heic", "heif", "bmp", "tif", "tiff"]
    private static let videoExtensions: Set<String> = ["mp4", "mov", "webm", "m4v", "mkv", "avi", "3gp", "mpeg", "mpg"]
    private static let audioExtensions: Set<String> = ["mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus"]

    public static func classify(urlString: String, contentType: String? = nil) -> MediaKind? {
        guard let components = URLComponents(string: urlString),
              components.scheme?.lowercased() == "https",
              components.user == nil,
              components.password == nil,
              let host = components.host?.lowercased(), !host.isEmpty else {
            return nil
        }
        if let port = components.port, port != 443 {
            return nil
        }

        let mime = contentType?
            .split(separator: ";")
            .first?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased() ?? ""

        let segments = components.path.split(separator: "/").map { String($0).lowercased() }
        let file = segments.last ?? ""

        // X serves looping GIF animations as MP4 under `/tweet_video/`, even when Content-Type is `video/mp4`.
        let isTweetGifVideo = host == "video.twimg.com"
            && segments.first == "tweet_video"
            && file.hasSuffix(".mp4")

        if mime == "image/gif" { return .gif }
        if mime.hasPrefix("image/"), mime.count > 6 { return .image }
        if isTweetGifVideo, ["", "video/mp4", "application/octet-stream"].contains(mime) { return .gif }
        if mime.hasPrefix("audio/"), mime.count > 6 { return .audio }
        if mime.hasPrefix("video/"), mime.count > 6 { return .video }
        if mime.contains("mpegurl") { return .video }
        if !mime.isEmpty && mime != "application/octet-stream" { return nil }

        let cleanedName = host == "pbs.twimg.com" ? String(file.split(separator: ":").first ?? "") : file
        let ext = cleanedName.contains(".") ? String(cleanedName.split(separator: ".").last ?? "") : ""
        let formatQuery = components.queryItems?.first(where: { $0.name.lowercased() == "format" })?.value?.lowercased() ?? ""
        let candidateExt = ext.isEmpty ? formatQuery : ext

        if gifExtensions.contains(candidateExt) { return .gif }
        if imageExtensions.contains(candidateExt) { return .image }
        if audioExtensions.contains(candidateExt) { return .audio }
        if videoExtensions.contains(candidateExt) || candidateExt == "m3u8" { return .video }
        return nil
    }

    /// Classifies a URL for instant UI feedback while typing or pasting.
    public static func detectSourceKind(urlString: String) -> LinkSourceKind {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        let candidate = AutoClipboardEngine.extractClipboardLink(from: trimmed)?.url
            ?? AutoClipboardEngine.extractURLs(from: trimmed).first
            ?? trimmed
        guard let components = URLComponents(string: candidate),
              components.scheme?.lowercased() == "https",
              let host = components.host?.lowercased(), !host.isEmpty else {
            return .invalid
        }
        if XMediaResolver.isXStatusURL(candidate) {
            return .xPost
        }
        if BilibiliMediaResolver.isBilibiliURL(candidate) {
            return .bilibili
        }
        if components.path.lowercased().hasSuffix(".m3u8") {
            return .hlsStream
        }
        if let kind = classify(urlString: candidate) {
            switch kind {
            case .video: return .directVideo
            case .audio: return .directAudio
            case .image: return .directImage
            case .gif: return .directGif
            }
        }
        return .webPage
    }

    public static func isPublicMediaHost(_ host: String) -> Bool {
        let lower = host.lowercased()
        if lower == "localhost" || lower.hasSuffix(".local") || lower == "127.0.0.1" || lower == "::1" {
            return false
        }
        if lower.hasPrefix("10.") || lower.hasPrefix("192.168.") {
            return false
        }
        if lower.hasPrefix("172.") {
            let parts = lower.split(separator: ".")
            if parts.count == 4, let second = Int(parts[1]), (16...31).contains(second) {
                return false
            }
        }
        return !lower.isEmpty
    }
}

public struct AutoMediaDetection: Sendable, Equatable {
    public let kind: MediaKind
    public let isDirectMedia: Bool
    public let isAnimatedGifMP4: Bool
    public let isHLS: Bool
}

public actor AutoMediaProbe {
    public static let shared = AutoMediaProbe()
    private let session: URLSession

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 4
            config.timeoutIntervalForResource = 6
            self.session = URLSession(configuration: config)
        }
    }

    public func probe(urlString: String) async -> AutoMediaDetection? {
        guard let url = URL(string: urlString),
              let host = url.host?.lowercased(),
              url.scheme?.lowercased() == "https",
              AutoMediaKind.isPublicMediaHost(host),
              !BilibiliMediaResolver.isBilibiliPageHost(host) else {
            return nil
        }

        let contentType = await fetchContentType(for: url)
        guard let kind = AutoMediaKind.classify(urlString: urlString, contentType: contentType) else {
            return nil
        }
        let segments = url.path.split(separator: "/").map { String($0).lowercased() }
        let isAnimatedGifMP4 = host == "video.twimg.com"
            && !(contentType?.lowercased().hasPrefix("image/") ?? false)
            && segments.first == "tweet_video"
            && (segments.last?.hasSuffix(".mp4") ?? false)
        let isHLS = url.path.lowercased().hasSuffix(".m3u8") || (contentType?.lowercased().contains("mpegurl") ?? false)
        return AutoMediaDetection(kind: kind, isDirectMedia: true, isAnimatedGifMP4: isAnimatedGifMP4, isHLS: isHLS)
    }

    private func fetchContentType(for url: URL) async -> String? {
        var headRequest = URLRequest(url: url)
        headRequest.httpMethod = "HEAD"
        headRequest.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        if let (_, response) = try? await session.data(for: headRequest),
           let http = response as? HTTPURLResponse,
           (200..<300).contains(http.statusCode),
           let type = http.value(forHTTPHeaderField: "Content-Type"),
           !type.lowercased().hasPrefix("application/octet-stream") {
            return type
        }

        var rangeRequest = URLRequest(url: url)
        rangeRequest.httpMethod = "GET"
        rangeRequest.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        rangeRequest.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        if let (_, response) = try? await session.data(for: rangeRequest),
           let http = response as? HTTPURLResponse,
           (200..<300).contains(http.statusCode) {
            return http.value(forHTTPHeaderField: "Content-Type")
        }
        return nil
    }
}

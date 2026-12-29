import Foundation

/// Swift 6 actor port of Harbor Android's `XMediaResolver.kt`.
/// Resolves public X/Twitter photos, videos, and animated GIFs with a 3-source cascade
/// (`cdn.syndication.twimg.com` -> `api.fxtwitter.com` -> `api.vxtwitter.com`)
/// and a 60-second LRU cache.
public actor XMediaResolver {
    public static let shared = XMediaResolver()

    private static let allowedXHosts: Set<String> = [
        "x.com", "www.x.com", "mobile.x.com", "m.x.com",
        "twitter.com", "www.twitter.com", "mobile.twitter.com", "m.twitter.com",
        "fxtwitter.com", "www.fxtwitter.com",
        "vxtwitter.com", "www.vxtwitter.com",
        "fixupx.com", "www.fixupx.com",
        "fixvx.com", "www.fixvx.com",
    ]
    private static let gifTypes: Set<String> = ["gif", "animated_gif", "animatedgif"]
    private static let base36Chars = Array("0123456789abcdefghijklmnopqrstuvwxyz")
    private static let statusPathRegex = try! NSRegularExpression(pattern: "/(?:[^/]+/status|i/web/status)/([0-9]+)(?:/|$)")

    private let session: URLSession
    private let cacheTTL: TimeInterval = 60
    private let cacheCapacity = 64

    private struct CacheEntry {
        let timestamp: Date
        let items: [ResolvedMediaCandidate]
    }

    private var cache: [String: CacheEntry] = [:]
    private var cacheOrder: [String] = []

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 7
            config.timeoutIntervalForResource = 10
            config.httpAdditionalHeaders = ["User-Agent": "Harbor-iOS/2.1.5"]
            self.session = URLSession(configuration: config)
        }
    }

    // MARK: - URL Utilities

    public static func isXStatusURL(_ urlString: String) -> Bool {
        statusID(from: urlString) != nil
    }

    public static func statusID(from urlString: String) -> String? {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: trimmed),
              let host = url.host?.lowercased(),
              allowedXHosts.contains(host) else {
            return nil
        }
        let path = url.path
        let nsRange = NSRange(path.startIndex..<path.endIndex, in: path)
        guard let match = statusPathRegex.firstMatch(in: path, range: nsRange),
              match.numberOfRanges >= 2,
              let idRange = Range(match.range(at: 1), in: path) else {
            return nil
        }
        return String(path[idRange])
    }

    public static func canonicalStatusURL(from urlString: String) -> String? {
        guard let id = statusID(from: urlString),
              let url = URL(string: urlString.trimmingCharacters(in: .whitespacesAndNewlines)),
              var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else {
            return nil
        }
        let host = components.host?.lowercased() ?? "x.com"
        let normalizedHost = host.contains("twitter.com") ? "x.com" : (host.hasPrefix("mobile.") || host.hasPrefix("m.") ? "x.com" : host)
        components.scheme = "https"
        components.host = normalizedHost == "www.x.com" ? "x.com" : normalizedHost
        components.port = nil
        components.query = nil
        components.fragment = nil
        if components.path.isEmpty {
            components.path = "/i/web/status/\(id)"
        }
        return components.string
    }

    /// Exact port of Android `XMediaResolver.syndicationToken(statusId:)`.
    public static func syndicationToken(for statusID: String) -> String {
        guard let numericID = Double(statusID) else { return "" }
        let numericValue = (numericID / 1_000_000_000_000_000.0) * Double.pi
        var integerPart = Int64(floor(numericValue))
        var fraction = numericValue - Double(integerPart)
        var delta = max(Double.leastNonzeroMagnitude, numericValue.ulp / 2.0)

        let dotSentinel = -2
        var fractionDigits: [Int] = []
        if fraction >= delta {
            fractionDigits.append(dotSentinel)
        }

        while fraction >= delta {
            delta *= 36.0
            let scaled = fraction * 36.0
            let digit = Int(floor(scaled))
            fraction = scaled - Double(digit)
            fractionDigits.append(min(max(digit, 0), 35))
            let shouldRoundUp = fraction > 0.5 || (fraction == 0.5 && digit % 2 == 1)
            if shouldRoundUp && fraction + delta > 1.0 {
                var carry = true
                if fractionDigits.count > 1 {
                    for idx in stride(from: fractionDigits.count - 1, through: 1, by: -1) {
                        if fractionDigits[idx] + 1 < 36 {
                            fractionDigits[idx] += 1
                            carry = false
                            break
                        }
                        fractionDigits.remove(at: idx)
                    }
                }
                if carry {
                    integerPart += 1
                }
                break
            }
        }

        var integerDigits: [Int] = []
        var remaining = max(integerPart, 0)
        repeat {
            integerDigits.insert(Int(remaining % 36), at: 0)
            remaining /= 36
        } while remaining > 0

        var encoded = ""
        encoded.reserveCapacity(integerDigits.count + fractionDigits.count)
        for digit in integerDigits {
            encoded.append(base36Chars[digit])
        }
        for digit in fractionDigits {
            if digit == dotSentinel {
                encoded.append(".")
            } else {
                encoded.append(base36Chars[digit])
            }
        }
        return String(encoded.filter { $0 != "0" && $0 != "." })
    }

    // MARK: - Network Resolution

    public func clearCache() {
        cache.removeAll()
        cacheOrder.removeAll()
    }

    public func resolveAll(url: String) async throws -> [ResolvedMediaCandidate] {
        guard let id = Self.statusID(from: url) else {
            throw HarborError.noMediaFound("Enter a public X or Twitter post URL.")
        }
        if let cached = cachedItems(for: id) {
            return cached
        }

        var lastError: Error?
        let requests = Self.mediaRequests(statusID: id, preferredKind: .image)
        var seenSources = Set<String>()
        for (sourceName, requestURL) in requests where seenSources.insert(sourceName).inserted {
            do {
                let data = try await fetchData(sourceName: sourceName, url: requestURL)
                let items = try Self.parseAllMedia(statusURL: url, statusID: id, data: data)
                if !items.isEmpty {
                    storeCached(items: items, for: id)
                    return items
                }
            } catch {
                lastError = error
            }
        }
        throw lastError ?? HarborError.noMediaFound("No public media was found in this X post.")
    }

    public func resolve(url: String, kind: MediaKind) async throws -> [ResolvedMediaCandidate] {
        guard let id = Self.statusID(from: url) else {
            throw HarborError.noMediaFound("Enter a public X or Twitter post URL.")
        }
        var lastError: Error?
        for (sourceName, requestURL) in Self.mediaRequests(statusID: id, preferredKind: kind) {
            do {
                let data = try await fetchData(sourceName: sourceName, url: requestURL)
                let items = try Self.parseMedia(statusURL: url, statusID: id, data: data, kind: kind)
                if !items.isEmpty {
                    return items
                }
            } catch {
                lastError = error
            }
        }
        throw lastError ?? HarborError.noMediaFound("No public \(kind.rawValue) media was found in this X post.")
    }

    private func cachedItems(for statusID: String) -> [ResolvedMediaCandidate]? {
        guard let entry = cache[statusID] else { return nil }
        if Date().timeIntervalSince(entry.timestamp) > cacheTTL {
            cache.removeValue(forKey: statusID)
            cacheOrder.removeAll { $0 == statusID }
            return nil
        }
        cacheOrder.removeAll { $0 == statusID }
        cacheOrder.append(statusID)
        return entry.items
    }

    private func storeCached(items: [ResolvedMediaCandidate], for statusID: String) {
        guard !items.isEmpty else { return }
        cache[statusID] = CacheEntry(timestamp: Date(), items: items)
        cacheOrder.removeAll { $0 == statusID }
        cacheOrder.append(statusID)
        while cacheOrder.count > cacheCapacity {
            let evicted = cacheOrder.removeFirst()
            cache.removeValue(forKey: evicted)
        }
    }

    private func fetchData(sourceName: String, url: URL) async throws -> Data {
        var request = URLRequest(url: url)
        request.setValue("Harbor-iOS/2.1.5", forHTTPHeaderField: "User-Agent")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw HarborError.networkFailure("\(sourceName) returned an invalid response.")
        }
        guard (200..<300).contains(http.statusCode) else {
            throw HarborError.invalidResponse(http.statusCode, sourceName)
        }
        guard !data.isEmpty else {
            throw HarborError.networkFailure("\(sourceName) returned an empty response.")
        }
        return data
    }

    private static func mediaRequests(statusID: String, preferredKind: MediaKind) -> [(String, URL)] {
        let token = syndicationToken(for: statusID)
        let syndication = URL(string: "https://cdn.syndication.twimg.com/tweet-result?id=\(statusID)&lang=en&token=\(token)")!
        let fxTwitter = URL(string: "https://api.fxtwitter.com/Twitter/status/\(statusID)")!
        let vxTwitter = URL(string: "https://api.vxtwitter.com/Twitter/status/\(statusID)")!

        switch preferredKind {
        case .gif:
            return [("VxTwitter", vxTwitter), ("FxTwitter", fxTwitter), ("X syndication", syndication)]
        case .video, .image, .audio:
            return [("FxTwitter", fxTwitter), ("VxTwitter", vxTwitter), ("X syndication", syndication)]
        }
    }

    // MARK: - Pure JSON Parsing (Unit-Testable)

    public static func parseAllMedia(
        statusURL: String,
        statusID: String,
        data: Data
    ) throws -> [ResolvedMediaCandidate] {
        var combined: [ResolvedMediaCandidate] = []
        var seenKeys = Set<String>()
        for kind in [MediaKind.image, .video, .gif] {
            if let parsed = try? parseMedia(statusURL: statusURL, statusID: statusID, data: data, kind: kind) {
                for item in parsed {
                    let key = "\(item.mediaKind.rawValue)|\(item.mediaURL)"
                    if seenKeys.insert(key).inserted {
                        combined.append(item)
                    }
                }
            }
        }
        // Some sources list animated GIF MP4s in both `videos` and `gifs`.
        let gifURLs = Set(combined.filter { $0.mediaKind == .gif }.map(\.mediaURL))
        return combined.filter { !($0.mediaKind == .video && gifURLs.contains($0.mediaURL)) }
    }

    public static func parseMedia(
        statusURL: String,
        statusID: String,
        data: Data,
        kind: MediaKind
    ) throws -> [ResolvedMediaCandidate] {
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw HarborError.noMediaFound("Unexpected JSON format from X metadata source.")
        }

        let author = extractAuthor(from: root)
        let title = extractTitle(from: root, author: author, statusID: statusID, kind: kind)
        let candidates: [(url: String, thumbnailURL: String?)]

        if let tweet = root["tweet"] as? [String: Any] {
            candidates = parseFxTwitter(tweet: tweet, kind: kind)
        } else if root["media_extended"] is [[String: Any]] {
            candidates = parseVxTwitter(root: root, kind: kind)
        } else {
            candidates = parseSyndication(root: root, kind: kind)
        }

        var unique: [(url: String, thumbnailURL: String?)] = []
        var seen = Set<String>()
        for candidate in candidates where seen.insert(candidate.url).inserted {
            unique.append(candidate)
        }

        guard !unique.isEmpty else {
            throw HarborError.noMediaFound("No public \(kind.rawValue) media was found in this X post.")
        }

        let fallbackPoster = extractSyndicationPoster(from: root)
        return unique.enumerated().map { offset, item in
            let isGifMP4 = kind == .gif && item.url.lowercased().contains(".mp4")
            let index = offset + 1
            let indexedTitle = unique.count > 1 ? "\(title) (\(index))" : title
            return ResolvedMediaCandidate(
                id: "\(statusID)_\(kind.rawValue)_\(index)",
                sourceURL: statusURL,
                mediaURL: item.url,
                mediaKind: kind,
                title: indexedTitle,
                author: author,
                statusID: statusID,
                index: index,
                thumbnailURL: item.thumbnailURL ?? fallbackPoster,
                isAnimatedGifMP4: isGifMP4,
                isHLS: item.url.lowercased().contains(".m3u8"),
                suggestedExtension: kind == .image ? originalImageExtension(from: item.url) : "mp4",
                httpHeaders: ["Referer": "https://x.com/"]
            )
        }
    }

    private static func parseSyndication(root: [String: Any], kind: MediaKind) -> [(String, String?)] {
        switch kind {
        case .image:
            let rootPhotos = (root["photos"] as? [[String: Any]] ?? []).compactMap { photo -> String? in
                (photo["url"] as? String) ?? (photo["media_url_https"] as? String) ?? (photo["media_url"] as? String)
            }
            let detailPhotos = syndicationMediaDetails(root: root).compactMap { detail -> String? in
                guard mediaType(of: detail) == "photo" else { return nil }
                return (detail["media_url_https"] as? String) ?? (detail["media_url"] as? String) ?? (detail["url"] as? String)
            }
            return (rootPhotos + detailPhotos).compactMap { originalImageURL($0) }.map { ($0, nil) }

        case .video:
            return syndicationVideoURLs(root: root, includeGif: false).map { ($0, nil) }

        case .gif:
            return syndicationVideoURLs(root: root, includeGif: true).map { ($0, nil) }

        case .audio:
            return []
        }
    }

    private static func parseFxTwitter(tweet: [String: Any], kind: MediaKind) -> [(String, String?)] {
        if let media = tweet["media"] as? [String: Any] {
            let primary = parseFxMediaItems(media: media, kind: kind)
            if !primary.isEmpty { return primary }
        }
        if let quote = tweet["quote"] as? [String: Any],
           let quoteMedia = quote["media"] as? [String: Any] {
            return parseFxMediaItems(media: quoteMedia, kind: kind)
        }
        return []
    }

    private static func parseFxMediaItems(media: [String: Any], kind: MediaKind) -> [(String, String?)] {
        let items: [[String: Any]]
        switch kind {
        case .image:
            items = media["photos"] as? [[String: Any]] ?? []
        case .video:
            items = (media["videos"] as? [[String: Any]] ?? []).filter { !gifTypes.contains(mediaType(of: $0)) }
        case .gif:
            let all = media["all"] as? [[String: Any]] ?? []
            let videos = media["videos"] as? [[String: Any]] ?? []
            items = (all + videos).filter { gifTypes.contains(mediaType(of: $0)) }
        case .audio:
            items = []
        }
        return items.compactMap { item in
            let resolved: String?
            if kind == .image {
                guard let rawURL = item["url"] as? String else { return nil }
                resolved = originalImageURL(rawURL)
            } else {
                let candidate = bestVideoVariant(in: item) ?? (item["url"] as? String)
                resolved = candidate.flatMap { supportedVideoURL($0) }
            }
            guard let resolved else { return nil }
            let thumb = item["thumbnail_url"] as? String
            return (resolved, thumb)
        }
    }

    private static func parseVxTwitter(root: [String: Any], kind: MediaKind) -> [(String, String?)] {
        if let primaryItems = root["media_extended"] as? [[String: Any]] {
            let primary = parseVxMediaItems(items: primaryItems, kind: kind)
            if !primary.isEmpty { return primary }
        }
        if let qrt = root["qrt"] as? [String: Any],
           let qrtItems = qrt["media_extended"] as? [[String: Any]] {
            return parseVxMediaItems(items: qrtItems, kind: kind)
        }
        return []
    }

    private static func parseVxMediaItems(items: [[String: Any]], kind: MediaKind) -> [(String, String?)] {
        items.compactMap { item in
            let type = mediaType(of: item)
            let matches: Bool
            switch kind {
            case .image: matches = (type == "photo" || type == "image")
            case .video: matches = (type == "video")
            case .gif: matches = gifTypes.contains(type)
            case .audio: matches = false
            }
            guard matches, let rawURL = item["url"] as? String else { return nil }
            let resolved = kind == .image ? originalImageURL(rawURL) : supportedVideoURL(rawURL)
            guard let resolved else { return nil }
            return (resolved, item["thumbnail_url"] as? String)
        }
    }

    private static func syndicationMediaDetails(root: [String: Any]) -> [[String: Any]] {
        var primary = root["mediaDetails"] as? [[String: Any]] ?? []
        if let extended = root["extended_entities"] as? [String: Any],
           let media = extended["media"] as? [[String: Any]] {
            primary.append(contentsOf: media)
        }
        if !primary.isEmpty { return primary }
        if let quoted = root["quoted_tweet"] as? [String: Any],
           let quotedDetails = quoted["mediaDetails"] as? [[String: Any]] {
            return quotedDetails
        }
        return []
    }

    private static func syndicationVideoURLs(root: [String: Any], includeGif: Bool) -> [String] {
        var results: [String] = []
        if includeGif {
            if let gifObj = root["animatedGif"] as? [String: Any], let best = bestVideoVariant(in: gifObj) {
                results.append(best)
            }
        } else {
            if let videoObj = root["video"] as? [String: Any], let best = bestVideoVariant(in: videoObj) {
                results.append(best)
            }
        }
        for detail in syndicationMediaDetails(root: root) {
            let type = mediaType(of: detail)
            let isGif = gifTypes.contains(type)
            if (includeGif && isGif) || (!includeGif && type == "video") {
                if let info = detail["video_info"] as? [String: Any], let best = bestVideoVariant(in: info) {
                    results.append(best)
                }
            }
        }
        var unique: [String] = []
        var seen = Set<String>()
        for raw in results {
            if let valid = supportedVideoURL(raw), seen.insert(valid).inserted {
                unique.append(valid)
            }
        }
        return unique
    }

    private static func bestVideoVariant(in object: [String: Any]) -> String? {
        if let variants = object["variants"] as? [[String: Any]] {
            let valid = variants.compactMap { variant -> (url: String, bitrate: Int64, isMP4: Bool)? in
                guard let rawURL = (variant["url"] as? String) ?? (variant["src"] as? String),
                      supportedVideoURL(rawURL) != nil else { return nil }
                let bitrate: Int64
                if let num = variant["bitrate"] as? NSNumber {
                    bitrate = num.int64Value
                } else if let str = variant["bitrate"] as? String, let parsed = Int64(str) {
                    bitrate = parsed
                } else {
                    bitrate = 0
                }
                let contentType = ((variant["content_type"] as? String) ?? (variant["type"] as? String) ?? "").lowercased()
                let pathOnly = rawURL.split(separator: "?").first.map(String.init) ?? rawURL
                let isMP4 = contentType.contains("mp4") || pathOnly.lowercased().hasSuffix(".mp4")
                return (rawURL, bitrate, isMP4)
            }
            if let bestMP4 = valid.filter(\.isMP4).max(by: { $0.bitrate < $1.bitrate })?.url {
                return bestMP4
            }
            if let bestAny = valid.max(by: { $0.bitrate < $1.bitrate })?.url {
                return bestAny
            }
        }
        if let nestedVideo = object["video"] as? [String: Any], let best = bestVideoVariant(in: nestedVideo) {
            return best
        }
        if let nestedInfo = object["video_info"] as? [String: Any], let best = bestVideoVariant(in: nestedInfo) {
            return best
        }
        return object["url"] as? String
    }

    private static func mediaType(of object: [String: Any]) -> String {
        ((object["type"] as? String) ?? (object["media_type"] as? String) ?? "").lowercased()
    }

    private static func extractAuthor(from root: [String: Any]) -> String {
        if let user = root["user"] as? [String: Any], let handle = user["screen_name"] as? String, !handle.isEmpty {
            return "@\(handle)"
        }
        if let author = root["author"] as? [String: Any] {
            if let handle = author["screen_name"] as? String, !handle.isEmpty { return "@\(handle)" }
            if let name = author["name"] as? String, !name.isEmpty { return name }
        }
        if let tweet = root["tweet"] as? [String: Any], let author = tweet["author"] as? [String: Any] {
            if let handle = author["screen_name"] as? String, !handle.isEmpty { return "@\(handle)" }
            if let name = author["name"] as? String, !name.isEmpty { return name }
        }
        if let name = root["user_name"] as? String, !name.isEmpty {
            return name
        }
        return ""
    }

    private static func extractTitle(from root: [String: Any], author: String, statusID: String, kind: MediaKind) -> String {
        let rawText = (root["text"] as? String)
            ?? ((root["tweet"] as? [String: Any])?["text"] as? String)
            ?? ""
        let cleaned = rawText
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"https?://t\.co/\S+"#, with: "", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleaned.isEmpty {
            return String(cleaned.prefix(80))
        }
        if !author.isEmpty {
            return "\(author) · \(kind.rawValue.capitalized)"
        }
        return "X Post \(statusID)"
    }

    private static func extractSyndicationPoster(from root: [String: Any]) -> String? {
        if let video = root["video"] as? [String: Any], let poster = video["poster"] as? String {
            return originalImageURL(poster)
        }
        if let gif = root["animatedGif"] as? [String: Any], let poster = gif["poster"] as? String {
            return originalImageURL(poster)
        }
        for detail in syndicationMediaDetails(root: root) {
            if let raw = (detail["media_url_https"] as? String) ?? (detail["media_url"] as? String) ?? (detail["url"] as? String),
               let normalized = originalImageURL(raw) {
                return normalized
            }
        }
        return nil
    }

    static func originalImageURL(_ rawURL: String) -> String? {
        guard let url = allowedHTTPSURL(rawURL),
              url.host?.lowercased() == "pbs.twimg.com",
              var components = URLComponents(url: url, resolvingAgainstBaseURL: false) else {
            return nil
        }
        var items = (components.queryItems ?? []).filter { $0.name.lowercased() != "name" }
        let hasFormat = items.contains { $0.name.lowercased() == "format" && !($0.value ?? "").isEmpty }
        if !hasFormat {
            let ext = url.pathExtension.lowercased()
            let inferred = ["jpg", "jpeg", "png", "webp"].contains(ext) ? (ext == "jpeg" ? "jpg" : ext) : "jpg"
            items.append(URLQueryItem(name: "format", value: inferred))
        }
        items.append(URLQueryItem(name: "name", value: "orig"))
        components.queryItems = items
        return components.string
    }

    private static func originalImageExtension(from rawURL: String) -> String {
        guard let components = URLComponents(string: rawURL),
              let fmt = components.queryItems?.first(where: { $0.name.lowercased() == "format" })?.value?.lowercased(),
              !fmt.isEmpty else {
            return "jpg"
        }
        return fmt == "jpeg" ? "jpg" : fmt
    }

    static func supportedVideoURL(_ rawURL: String) -> String? {
        guard let url = allowedHTTPSURL(rawURL),
              url.host?.lowercased() == "video.twimg.com" else {
            return nil
        }
        return url.absoluteString
    }

    private static func allowedHTTPSURL(_ rawURL: String) -> URL? {
        guard let url = URL(string: rawURL),
              url.scheme?.lowercased() == "https" else {
            return nil
        }
        return url
    }
}

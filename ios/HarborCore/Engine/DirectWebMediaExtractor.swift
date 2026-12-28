import Foundation

/// Extracts public direct media links (`og:video`, `twitter:player:stream`, `<video>`, `<audio>`, `.m3u8`, `og:image`).
public actor DirectWebMediaExtractor {
    public static let shared = DirectWebMediaExtractor()
    private let session: URLSession

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 8
            config.timeoutIntervalForResource = 12
            config.httpAdditionalHeaders = [
                "User-Agent": "Mozilla/5.0 (iPhone; CPU iPhone OS 27_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/27.0 Mobile/15E148 Safari/604.1"
            ]
            self.session = URLSession(configuration: config)
        }
    }

    public func extract(from urlString: String, preferredChoice: XMediaChoice) async throws -> [ResolvedMediaCandidate] {
        guard let pageURL = URL(string: urlString),
              let host = pageURL.host,
              pageURL.scheme?.lowercased() == "https",
              AutoMediaKind.isPublicMediaHost(host) else {
            throw HarborError.insecureScheme
        }

        let (data, response) = try await session.data(from: pageURL)
        guard let http = response as? HTTPURLResponse else {
            throw HarborError.networkFailure("Invalid server response.")
        }
        guard (200..<300).contains(http.statusCode) else {
            throw HarborError.invalidResponse(http.statusCode, host)
        }

        let contentType = http.value(forHTTPHeaderField: "Content-Type")
        if let directKind = AutoMediaKind.classify(urlString: pageURL.absoluteString, contentType: contentType) {
            return [
                ResolvedMediaCandidate(
                    sourceURL: urlString,
                    mediaURL: pageURL.absoluteString,
                    mediaKind: preferredChoice.targetMediaKind ?? directKind,
                    title: pageURL.deletingPathExtension().lastPathComponent.isEmpty ? host : pageURL.deletingPathExtension().lastPathComponent,
                    author: host,
                    isHLS: pageURL.path.lowercased().hasSuffix(".m3u8")
                )
            ]
        }

        guard let html = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) else {
            throw HarborError.noMediaFound("Could not read webpage content.")
        }

        return try Self.parseHTML(html: html, pageURL: pageURL, preferredChoice: preferredChoice)
    }

    public static func parseHTML(
        html: String,
        pageURL: URL,
        preferredChoice: XMediaChoice
    ) throws -> [ResolvedMediaCandidate] {
        let title = firstMatch(pattern: #"<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']"#, in: html)
            ?? firstMatch(pattern: #"<title[^>]*>([^<]+)</title>"#, in: html)
            ?? pageURL.host
            ?? "Web Media"

        let cleanedTitle = decodeHTMLEntities(title).trimmingCharacters(in: .whitespacesAndNewlines)
        let host = pageURL.host ?? ""

        let videoPatterns = [
            #"<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']"#,
            #"<meta[^>]+name=["']twitter:player:stream["'][^>]+content=["']([^"']+)["']"#,
            #"<video[^>]+src=["']([^"']+)["']"#,
            #"<source[^>]+type=["']video/[^"']+["'][^>]+src=["']([^"']+)["']"#,
            #"<source[^>]+src=["']([^"']+\.(?:mp4|m3u8|webm|mov)(?:\?[^"']*)?)["']"#,
        ]

        let audioPatterns = [
            #"<meta[^>]+property=["']og:audio(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']"#,
            #"<audio[^>]+src=["']([^"']+)["']"#,
            #"<source[^>]+src=["']([^"']+\.(?:mp3|m4a|aac|wav|ogg|flac)(?:\?[^"']*)?)["']"#,
        ]

        let imagePatterns = [
            #"<meta[^>]+property=["']og:image(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']"#,
            #"<meta[^>]+name=["']twitter:image(?::src)?["'][^>]+content=["']([^"']+)["']"#,
        ]

        let posterURL = resolveRelative(firstMatchAny(patterns: imagePatterns, in: html), base: pageURL)?.absoluteString

        var found: [ResolvedMediaCandidate] = []
        var seen = Set<String>()

        func appendMatches(patterns: [String], kind: MediaKind) {
            for pattern in patterns {
                for raw in allMatches(pattern: pattern, in: html) {
                    let unescaped = decodeHTMLEntities(raw)
                    guard let resolved = resolveRelative(unescaped, base: pageURL),
                          resolved.scheme?.lowercased() == "https" else { continue }
                    let abs = resolved.absoluteString
                    guard seen.insert(abs).inserted else { continue }
                    let isGif = kind == .image && resolved.path.lowercased().hasSuffix(".gif")
                    let actualKind: MediaKind = isGif ? .gif : kind
                    found.append(
                        ResolvedMediaCandidate(
                            sourceURL: pageURL.absoluteString,
                            mediaURL: abs,
                            mediaKind: actualKind,
                            title: String(cleanedTitle.prefix(80)),
                            author: host,
                            thumbnailURL: actualKind == .image || actualKind == .gif ? abs : posterURL,
                            isHLS: resolved.path.lowercased().hasSuffix(".m3u8")
                        )
                    )
                }
            }
        }

        switch preferredChoice {
        case .image, .gif:
            appendMatches(patterns: imagePatterns, kind: preferredChoice == .gif ? .gif : .image)
            if found.isEmpty { appendMatches(patterns: videoPatterns, kind: .video) }
        case .video:
            appendMatches(patterns: videoPatterns, kind: .video)
        case .auto:
            appendMatches(patterns: videoPatterns, kind: .video)
            appendMatches(patterns: audioPatterns, kind: .audio)
            if found.isEmpty {
                appendMatches(patterns: imagePatterns, kind: .image)
            }
        }

        guard !found.isEmpty else {
            throw HarborError.noMediaFound("No direct downloadable media was found on this page. You can configure an optional remote yt-dlp/Cobalt server in Settings for complex sites.")
        }
        return Array(found.prefix(12))
    }

    private static func resolveRelative(_ raw: String?, base: URL) -> URL? {
        guard let raw, !raw.isEmpty else { return nil }
        if let url = URL(string: raw), url.scheme != nil {
            return url
        }
        return URL(string: raw, relativeTo: base)?.absoluteURL
    }

    private static func firstMatchAny(patterns: [String], in text: String) -> String? {
        for pattern in patterns {
            if let hit = firstMatch(pattern: pattern, in: text) {
                return hit
            }
        }
        return nil
    }

    private static func firstMatch(pattern: String, in text: String) -> String? {
        allMatches(pattern: pattern, in: text).first
    }

    private static func allMatches(pattern: String, in text: String) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else {
            return []
        }
        let range = NSRange(text.startIndex..<text.endIndex, in: text)
        return regex.matches(in: text, range: range).compactMap { match in
            guard match.numberOfRanges >= 2,
                  let r = Range(match.range(at: 1), in: text) else { return nil }
            return String(text[r])
        }
    }

    private static func decodeHTMLEntities(_ text: String) -> String {
        text
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&quot;", with: "\"")
            .replacingOccurrences(of: "&#39;", with: "'")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
    }
}

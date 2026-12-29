import Foundation

public struct ClipboardLink: Sendable, Equatable {
    public let url: String
    public let shouldWriteBackCleaned: Bool

    public init(url: String, shouldWriteBackCleaned: Bool) {
        self.url = url
        self.shouldWriteBackCleaned = shouldWriteBackCleaned
    }
}

/// Port of Android Harbor's `AutoClipboard.kt` link extraction and deduplication rules.
public enum AutoClipboardEngine {
    private static let standalonePostRegex = try! NSRegularExpression(
        pattern: #"^(?:https?://)?(?:(?:www|mobile|m)\.)?(?:x|twitter)\.com/(?:[a-zA-Z0-9_]+/status|i/web/status)/[0-9]+(?:/(?:photo|video)/[0-9]+)?/?(?:[?#][a-zA-Z0-9_.,~%&=+#?-]*)?$"#,
        options: [.caseInsensitive]
    )

    private static let bareBilibiliRegex = try! NSRegularExpression(
        pattern: #"(?<![\w@./:=?&])(?:(?:www|m)\.)?(?:bilibili\.com|b23\.tv|bili2233\.cn)/[^\s<>"']+"#,
        options: [.caseInsensitive]
    )

    private static let trailingPunctuation = CharacterSet(charactersIn: ".,!?)]}，。！？）】」》")

    private static let urlFinder = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue)

    /// Extracts a single safe HTTPS link from clipboard or shared text.
    /// Keeps captions intact while stripping tracking parameters from standalone X links.
    public static func extractClipboardLink(from text: String) -> ClipboardLink? {
        guard !text.isEmpty, text.count <= 8192, !text.hasPrefix("App version: ") else {
            return nil
        }
        let input = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !input.isEmpty else { return nil }

        let urls = extractURLs(from: input)
        guard urls.count == 1, let rawURL = urls.first else {
            return nil
        }
        let normalizedURL = BilibiliMediaResolver.normalizeURL(rawURL)
        guard let components = URLComponents(string: normalizedURL),
              components.scheme?.lowercased() == "https",
              components.user == nil,
              components.password == nil,
              let host = components.host, !host.isEmpty else {
            return nil
        }
        if let port = components.port, port != 443 {
            return nil
        }

        let isXPost = XMediaResolver.isXStatusURL(normalizedURL)
        let isBilibiliShare = BilibiliMediaResolver.isBilibiliShareURL(normalizedURL)
        if !isXPost && !isBilibiliShare && input != rawURL && input != normalizedURL {
            return nil
        }

        let nsRange = NSRange(input.startIndex..<input.endIndex, in: input)
        let isStandalone = standalonePostRegex.firstMatch(in: input, range: nsRange) != nil
        if isXPost, let canonical = XMediaResolver.canonicalStatusURL(from: normalizedURL) {
            return ClipboardLink(url: canonical, shouldWriteBackCleaned: isStandalone && input != canonical)
        }
        return ClipboardLink(url: normalizedURL, shouldWriteBackCleaned: false)
    }

    public static func extractURLs(from text: String) -> [String] {
        var matches: [(Int, String)] = []
        let range = NSRange(text.startIndex..<text.endIndex, in: text)

        if let detector = urlFinder {
            detector.enumerateMatches(in: text, options: [], range: range) { match, _, _ in
                guard let match, let url = match.url else { return }
                let scheme = url.scheme?.lowercased() ?? ""
                if scheme == "https" || scheme == "http" {
                    let raw = Range(match.range, in: text).map { String(text[$0]) } ?? url.absoluteString
                    let trimmed = raw.trimmingCharacters(in: trailingPunctuation)
                    matches.append((match.range.location, BilibiliMediaResolver.normalizeURL(trimmed)))
                }
            }
        }

        bareBilibiliRegex.enumerateMatches(in: text, options: [], range: range) { match, _, _ in
            guard let match, let r = Range(match.range, in: text) else { return }
            let raw = String(text[r]).trimmingCharacters(in: trailingPunctuation)
            let normalized = BilibiliMediaResolver.normalizeURL("https://\(raw)")
            matches.append((match.range.location, normalized))
        }

        var results: [String] = []
        for (_, candidate) in matches.sorted(by: { $0.0 < $1.0 }) {
            if !results.contains(candidate) {
                results.append(candidate)
            }
        }
        return results
    }
}

/// Thread-safe deduplicator that prevents repeated clipboard triggers and ignores Harbor's own copies.
public final class ClipboardDeduplicator: @unchecked Sendable {
    private let lock = NSLock()
    private var lastAcceptedURL: String?
    private var ownCopiedText: String?

    public init() {}

    public func markOwnCopy(_ text: String) {
        lock.lock()
        ownCopiedText = text.trimmingCharacters(in: .whitespacesAndNewlines)
        lock.unlock()
    }

    public func isOwnCopy(_ text: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return ownCopiedText == text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    public func accept(url: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if lastAcceptedURL == url {
            return false
        }
        lastAcceptedURL = url
        return true
    }

    public func reset() {
        lock.lock()
        lastAcceptedURL = nil
        ownCopiedText = nil
        lock.unlock()
    }
}

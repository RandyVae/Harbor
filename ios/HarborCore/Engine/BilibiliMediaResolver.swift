import CryptoKit
import Foundation

/// Native Swift 6 Bilibili video resolver using `finger/spi` (`buvid3`/`buvid4`),
/// `x/web-interface/view`, and WBI-signed `x/player/wbi/playurl` progressive MP4 streams
/// downloaded in bounded 8 MB HTTP `Range` chunks.
public actor BilibiliMediaResolver {
    public static let shared = BilibiliMediaResolver()

    public static let desktopUserAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private static let cacheTTL: TimeInterval = 30 * 60
    private static let mixinKeyEncTab: [Int] = [
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
    ]
    private static let trackingParams: Set<String> = [
        "buvid", "share_source", "share_medium", "share_plat", "share_session_id",
        "share_tag", "share_from", "vd_source", "spm_id_from", "from_spmid",
        "unique_k", "mid", "up_id", "timestamp", "plat_id", "is_story_h5",
        "bbid", "ts", "share_times", "csource",
    ]
    private static let trustedMediaDomains = ["bilivideo.com", "bilivideo.cn", "akamaized.net", "hdslb.com"]
    private static let bvRegex = try! NSRegularExpression(pattern: "/(BV[0-9A-Za-z]+)", options: [.caseInsensitive])
    private static let avRegex = try! NSRegularExpression(pattern: "/av([0-9]+)", options: [.caseInsensitive])

    public struct VideoIdentity: Sendable, Equatable {
        public let bvid: String?
        public let aid: String?
        public let page: Int

        public init(bvid: String?, aid: String?, page: Int = 1) {
            self.bvid = bvid
            self.aid = aid
            self.page = page
        }
    }

    public struct ViewMetadata: Sendable, Equatable {
        public let bvid: String
        public let cid: Int64
        public let title: String
        public let author: String
        public let thumbnailURL: String?
        public let durationSeconds: Double
        public let page: Int

        public init(
            bvid: String,
            cid: Int64,
            title: String,
            author: String,
            thumbnailURL: String?,
            durationSeconds: Double,
            page: Int
        ) {
            self.bvid = bvid
            self.cid = cid
            self.title = title
            self.author = author
            self.thumbnailURL = thumbnailURL
            self.durationSeconds = durationSeconds
            self.page = page
        }
    }

    private struct CachedPair {
        let timestamp: Date
        let first: String
        let second: String
    }

    private final class NoRedirectDelegate: NSObject, URLSessionTaskDelegate, Sendable {
        func urlSession(
            _ session: URLSession,
            task: URLSessionTask,
            willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest,
            completionHandler: @escaping (URLRequest?) -> Void
        ) {
            completionHandler(nil)
        }
    }

    private let session: URLSession
    private let noRedirectSession: URLSession
    private var cachedBuvid: CachedPair?
    private var cachedWbiKey: CachedPair?

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
            self.noRedirectSession = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 10
            config.timeoutIntervalForResource = 18
            self.session = URLSession(configuration: config)

            let nrConfig = URLSessionConfiguration.ephemeral
            nrConfig.timeoutIntervalForRequest = 8
            nrConfig.timeoutIntervalForResource = 10
            self.noRedirectSession = URLSession(configuration: nrConfig, delegate: NoRedirectDelegate(), delegateQueue: nil)
        }
    }

    // MARK: - URL Classification & Normalization

    private static func matchesDomain(_ host: String, domain: String) -> Bool {
        let normalized = host.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
        return normalized == domain || normalized.hasSuffix(".\(domain)")
    }

    public static func isBilibiliShortHost(_ host: String) -> Bool {
        matchesDomain(host, domain: "b23.tv") || matchesDomain(host, domain: "bili2233.cn")
    }

    public static func isBilibiliPageHost(_ host: String) -> Bool {
        matchesDomain(host, domain: "bilibili.com")
            || matchesDomain(host, domain: "b23.tv")
            || matchesDomain(host, domain: "bili2233.cn")
            || matchesDomain(host, domain: "bilibili.tv")
    }

    public static func isBilibiliURL(_ raw: String) -> Bool {
        guard let url = URL(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https",
              let host = url.host else {
            return false
        }
        return isBilibiliPageHost(host)
            || matchesDomain(host, domain: "bilivideo.com")
            || matchesDomain(host, domain: "bilivideo.cn")
    }

    public static func isBilibiliShareURL(_ raw: String) -> Bool {
        guard let components = URLComponents(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              components.scheme?.lowercased() == "https",
              let host = components.host,
              isBilibiliPageHost(host),
              components.path.count > 1 else {
            return false
        }
        if let port = components.port, port != 443 {
            return false
        }
        return true
    }

    public static func normalizeURL(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard var components = URLComponents(string: trimmed),
              let rawHost = components.host else {
            return trimmed
        }
        let host = rawHost.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
        guard isBilibiliPageHost(host) else {
            return trimmed
        }
        let targetHost: String
        switch host {
        case "bilibili.com", "m.bilibili.com": targetHost = "www.bilibili.com"
        case "bilibili.tv", "m.bilibili.tv": targetHost = "www.bilibili.tv"
        default: targetHost = host
        }
        components.host = targetHost
        if components.scheme?.lowercased() == "http" && (components.port == nil || components.port == 80) {
            components.scheme = "https"
            components.port = nil
        }
        if (targetHost == "www.bilibili.com" || targetHost == "www.bilibili.tv"),
           let items = components.queryItems {
            let filtered = items.filter { !trackingParams.contains($0.name.lowercased()) }
            components.queryItems = filtered.isEmpty ? nil : filtered
        }
        return components.string ?? trimmed
    }

    public static func extractVideoIdentity(from urlString: String) -> VideoIdentity? {
        let normalized = normalizeURL(urlString)
        guard let components = URLComponents(string: normalized),
              let host = components.host,
              isBilibiliPageHost(host) else {
            return nil
        }
        let path = components.path
        let nsRange = NSRange(path.startIndex..<path.endIndex, in: path)
        var bvid: String?
        if let match = bvRegex.firstMatch(in: path, range: nsRange),
           match.numberOfRanges >= 2,
           let range = Range(match.range(at: 1), in: path) {
            bvid = String(path[range])
        } else if let qBvid = components.queryItems?.first(where: { $0.name.lowercased() == "bvid" })?.value,
                  qBvid.lowercased().hasPrefix("bv") {
            bvid = qBvid
        }

        var aid: String?
        if let match = avRegex.firstMatch(in: path, range: nsRange),
           match.numberOfRanges >= 2,
           let range = Range(match.range(at: 1), in: path) {
            aid = String(path[range])
        } else if let qAid = components.queryItems?.first(where: { $0.name.lowercased() == "aid" })?.value,
                  !qAid.isEmpty, qAid.allSatisfy(\.isNumber) {
            aid = qAid
        }

        guard bvid != nil || aid != nil else { return nil }
        let page = components.queryItems?.first(where: { $0.name.lowercased() == "p" })?.value
            .flatMap { Int($0) }
            .flatMap { $0 >= 1 ? $0 : nil } ?? 1
        return VideoIdentity(bvid: bvid, aid: aid, page: page)
    }

    // MARK: - WBI Signing & Pure Parsers

    public static func wbiMixinKey(imgURL: String, subURL: String) -> String {
        let imgKey = imgURL.split(separator: "/").last.map { String($0.split(separator: ".").first ?? "") } ?? ""
        let subKey = subURL.split(separator: "/").last.map { String($0.split(separator: ".").first ?? "") } ?? ""
        let raw = Array(imgKey + subKey)
        guard raw.count >= 64 else { return String(raw.prefix(32)) }
        return String(mixinKeyEncTab.prefix(32).map { raw[$0] })
    }

    public static func signWbiParams(_ params: [String: String], mixinKey: String, timestamp: Int) -> String {
        var all = params
        all["wts"] = String(timestamp)
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-._~"))
        let query = all.keys.sorted().map { key -> String in
            let filtered = (all[key] ?? "").filter { !"!'()*".contains($0) }
            let encKey = key.addingPercentEncoding(withAllowedCharacters: allowed) ?? key
            let encVal = filtered.addingPercentEncoding(withAllowedCharacters: allowed) ?? filtered
            return "\(encKey)=\(encVal)"
        }.joined(separator: "&")

        let digest = Insecure.MD5.hash(data: Data((query + mixinKey).utf8))
        let wRid = digest.map { String(format: "%02x", $0) }.joined()
        return "\(query)&w_rid=\(wRid)"
    }

    public static func parseViewResponse(_ data: Data, requestedPage: Int) -> ViewMetadata? {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              (root["code"] as? Int) == 0,
              let payload = root["data"] as? [String: Any],
              let bvid = payload["bvid"] as? String, !bvid.isEmpty else {
            return nil
        }
        let pages = payload["pages"] as? [[String: Any]] ?? []
        let chosenPage: [String: Any]? = (requestedPage >= 1 && requestedPage <= pages.count) ? pages[requestedPage - 1] : pages.first
        guard let cidNum = (chosenPage?["cid"] as? NSNumber) ?? (payload["cid"] as? NSNumber) else {
            return nil
        }
        let baseTitle = (payload["title"] as? String) ?? bvid
        let partTitle = (chosenPage?["part"] as? String) ?? ""
        let fullTitle: String
        if pages.count > 1 && !partTitle.isEmpty {
            fullTitle = String(format: "%@ p%02d %@", baseTitle, requestedPage, partTitle)
        } else {
            fullTitle = baseTitle.isEmpty ? bvid : baseTitle
        }
        let author = ((payload["owner"] as? [String: Any])?["name"] as? String) ?? "BiliBili"
        let rawPic = payload["pic"] as? String
        let thumb = rawPic.map { $0.hasPrefix("http://") ? "https://" + $0.dropFirst(7) : $0 }
        let duration = ((chosenPage?["duration"] as? NSNumber) ?? (payload["duration"] as? NSNumber))?.doubleValue ?? 0
        let resolvedPage = pages.count > 1 ? min(max(requestedPage, 1), pages.count) : 1
        return ViewMetadata(
            bvid: bvid,
            cid: cidNum.int64Value,
            title: fullTitle,
            author: author,
            thumbnailURL: thumb,
            durationSeconds: duration,
            page: resolvedPage
        )
    }

    public static func parsePlayURLResponse(_ data: Data) -> (primary: String, backups: [String])? {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              (root["code"] as? Int) == 0,
              let payload = root["data"] as? [String: Any],
              let durlList = payload["durl"] as? [[String: Any]],
              let first = durlList.first else {
            return nil
        }
        var rawCandidates: [String] = []
        if let primary = first["url"] as? String {
            rawCandidates.append(primary)
        }
        if let backups = first["backup_url"] as? [String] {
            rawCandidates.append(contentsOf: backups)
        }
        var uniqueTrusted: [String] = []
        var seen = Set<String>()
        for candidate in rawCandidates where isTrustedMediaURL(candidate) && seen.insert(candidate).inserted {
            uniqueTrusted.append(candidate)
        }
        guard let primary = uniqueTrusted.first else { return nil }
        return (primary, Array(uniqueTrusted.dropFirst()))
    }

    private static func isTrustedMediaURL(_ rawURL: String) -> Bool {
        guard let url = URL(string: rawURL),
              url.scheme?.lowercased() == "https",
              let host = url.host?.lowercased() else {
            return false
        }
        return trustedMediaDomains.contains { matchesDomain(host, domain: $0) }
    }

    // MARK: - Network Resolution

    public func resolveCanonicalURL(_ urlString: String) async -> String {
        var current = Self.normalizeURL(urlString)
        for _ in 0..<3 {
            guard let url = URL(string: current),
                  let host = url.host,
                  Self.isBilibiliShortHost(host) else {
                return Self.normalizeURL(current)
            }
            var request = URLRequest(url: url)
            request.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
            request.httpMethod = "GET"
            guard let (_, response) = try? await noRedirectSession.data(for: request),
                  let http = response as? HTTPURLResponse,
                  (300..<400).contains(http.statusCode),
                  let location = http.value(forHTTPHeaderField: "Location"),
                  let resolved = URL(string: location, relativeTo: url)?.absoluteURL else {
                return Self.normalizeURL(current)
            }
            current = resolved.absoluteString
        }
        return Self.normalizeURL(current)
    }

    public func resolve(url rawURL: String) async throws -> [ResolvedMediaCandidate] {
        let canonical = await resolveCanonicalURL(rawURL)
        guard let identity = Self.extractVideoIdentity(from: canonical) else {
            throw HarborError.noMediaFound("Unsupported Bilibili link. Paste a BV/av video URL or b23.tv share link.")
        }

        let (b3, b4) = try await fetchBuvid()
        let cookieHeader = "buvid3=\(b3); buvid4=\(b4)"
        let refererBase = identity.bvid.map { "https://www.bilibili.com/video/\($0)/" } ?? "https://www.bilibili.com/"
        let viewQuery = identity.bvid.map { "bvid=\($0)" } ?? "aid=\(identity.aid ?? "")"
        let viewData = try await getJSON(
            urlString: "https://api.bilibili.com/x/web-interface/view?\(viewQuery)",
            referer: refererBase,
            cookie: cookieHeader
        )
        guard let metadata = Self.parseViewResponse(viewData, requestedPage: identity.page) else {
            throw HarborError.noMediaFound("Could not load Bilibili video details.")
        }

        let referer = "https://www.bilibili.com/video/\(metadata.bvid)/"
        let mixinKey = try await fetchWbiMixinKey(referer: referer, cookie: cookieHeader)
        let signed = Self.signWbiParams(
            [
                "bvid": metadata.bvid,
                "cid": String(metadata.cid),
                "qn": "80",
                "fnval": "1",
                "platform": "html5",
                "high_quality": "1",
            ],
            mixinKey: mixinKey,
            timestamp: Int(Date().timeIntervalSince1970)
        )
        let playData = try await getJSON(
            urlString: "https://api.bilibili.com/x/player/wbi/playurl?\(signed)",
            referer: referer,
            cookie: cookieHeader
        )
        guard let parsed = Self.parsePlayURLResponse(playData) else {
            throw HarborError.noMediaFound("No downloadable Bilibili MP4 stream was returned.")
        }

        let statusID = metadata.page > 1 ? "\(metadata.bvid)_p\(metadata.page)" : metadata.bvid
        let sourceURL = metadata.page > 1 ? "\(referer)?p=\(metadata.page)" : referer
        return [
            ResolvedMediaCandidate(
                id: "bili_\(statusID)",
                sourceURL: sourceURL,
                mediaURL: parsed.primary,
                mediaKind: .video,
                title: metadata.title,
                author: metadata.author,
                statusID: statusID,
                index: 1,
                thumbnailURL: metadata.thumbnailURL,
                isAnimatedGifMP4: false,
                isHLS: false,
                suggestedExtension: "mp4",
                backupMediaURLs: parsed.backups,
                httpHeaders: [
                    "User-Agent": Self.desktopUserAgent,
                    "Referer": sourceURL,
                ],
                requiresChunkedRange: true
            )
        ]
    }

    private func fetchBuvid() async throws -> (String, String) {
        if let cached = cachedBuvid, Date().timeIntervalSince(cached.timestamp) < Self.cacheTTL {
            return (cached.first, cached.second)
        }
        let data = try await getJSON(
            urlString: "https://api.bilibili.com/x/frontend/finger/spi",
            referer: "https://www.bilibili.com/"
        )
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let payload = root["data"] as? [String: Any] else {
            throw HarborError.networkFailure("Bilibili session initialization failed.")
        }
        let b3 = (payload["b_3"] as? String) ?? ""
        let b4 = (payload["b_4"] as? String) ?? ""
        if !b3.isEmpty && !b4.isEmpty {
            cachedBuvid = CachedPair(timestamp: Date(), first: b3, second: b4)
        }
        return (b3, b4)
    }

    private func fetchWbiMixinKey(referer: String, cookie: String) async throws -> String {
        if let cached = cachedWbiKey, Date().timeIntervalSince(cached.timestamp) < Self.cacheTTL {
            return cached.first
        }
        let data = try await getJSON(
            urlString: "https://api.bilibili.com/x/web-interface/nav",
            referer: referer,
            cookie: cookie
        )
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let payload = root["data"] as? [String: Any],
              let wbi = payload["wbi_img"] as? [String: Any],
              let imgURL = wbi["img_url"] as? String,
              let subURL = wbi["sub_url"] as? String else {
            throw HarborError.networkFailure("Bilibili WBI signature key is unavailable.")
        }
        let mixin = Self.wbiMixinKey(imgURL: imgURL, subURL: subURL)
        cachedWbiKey = CachedPair(timestamp: Date(), first: mixin, second: "")
        return mixin
    }

    private func getJSON(urlString: String, referer: String, cookie: String? = nil) async throws -> Data {
        guard let url = URL(string: urlString) else {
            throw HarborError.invalidURL
        }
        var request = URLRequest(url: url)
        request.setValue(Self.desktopUserAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        request.setValue("zh-CN,zh;q=0.9,en;q=0.8", forHTTPHeaderField: "Accept-Language")
        request.setValue(referer, forHTTPHeaderField: "Referer")
        if let cookie, !cookie.isEmpty {
            request.setValue(cookie, forHTTPHeaderField: "Cookie")
        }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw HarborError.networkFailure("Bilibili returned an invalid response.")
        }
        guard (200..<300).contains(http.statusCode) else {
            throw HarborError.invalidResponse(http.statusCode, "Bilibili")
        }
        return data
    }
}

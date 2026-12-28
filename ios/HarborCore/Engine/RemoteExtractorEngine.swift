import Foundation

/// Optional user-configured HTTPS bridge supporting Cobalt-style or custom yt-dlp JSON endpoints.
public actor RemoteExtractorEngine {
    public static let shared = RemoteExtractorEngine()
    private let session: URLSession

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 15
            config.timeoutIntervalForResource = 25
            self.session = URLSession(configuration: config)
        }
    }

    public func testConnection(endpoint: String) async throws -> String {
        let url = try validatedEndpoint(endpoint)
        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.setValue("Harbor-iOS/2.1.3", forHTTPHeaderField: "User-Agent")
        let (_, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw HarborError.networkFailure("Remote server returned an invalid response.")
        }
        guard (200..<500).contains(http.statusCode) else {
            throw HarborError.invalidResponse(http.statusCode, url.host ?? "Remote server")
        }
        return "Connected to \(url.host ?? endpoint) (HTTP \(http.statusCode))."
    }

    public func resolve(url targetURL: String, endpoint: String, choice: XMediaChoice) async throws -> [ResolvedMediaCandidate] {
        let apiURL = try validatedEndpoint(endpoint)
        var request = URLRequest(url: apiURL)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("Harbor-iOS/2.1.3", forHTTPHeaderField: "User-Agent")

        let payload: [String: Any] = [
            "url": targetURL,
            "downloadMode": choice == .image ? "auto" : (choice == .gif ? "auto" : "auto"),
        ]
        request.httpBody = try JSONSerialization.data(withJSONObject: payload)

        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw HarborError.networkFailure("Remote extractor returned an invalid response.")
        }
        guard (200..<300).contains(http.statusCode) else {
            throw HarborError.invalidResponse(http.statusCode, apiURL.host ?? "Remote extractor")
        }
        guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw HarborError.noMediaFound("Remote extractor returned unexpected JSON.")
        }

        if let direct = json["url"] as? String {
            let filename = (json["filename"] as? String) ?? "Remote Media"
            let kind = choice.targetMediaKind ?? AutoMediaKind.classify(urlString: direct) ?? .video
            return [
                ResolvedMediaCandidate(
                    sourceURL: targetURL,
                    mediaURL: direct,
                    mediaKind: kind,
                    title: URL(fileURLWithPath: filename).deletingPathExtension().lastPathComponent,
                    author: apiURL.host ?? "Remote",
                    isHLS: direct.lowercased().contains(".m3u8")
                )
            ]
        }

        if let picker = json["picker"] as? [[String: Any]], !picker.isEmpty {
            let candidates = picker.enumerated().compactMap { offset, item -> ResolvedMediaCandidate? in
                guard let mediaURL = item["url"] as? String else { return nil }
                let typeStr = (item["type"] as? String)?.lowercased() ?? ""
                let kind: MediaKind = typeStr == "photo" ? .image : (typeStr == "gif" ? .gif : .video)
                return ResolvedMediaCandidate(
                    sourceURL: targetURL,
                    mediaURL: mediaURL,
                    mediaKind: kind,
                    title: "Remote Media (\(offset + 1))",
                    author: apiURL.host ?? "Remote",
                    index: offset + 1,
                    thumbnailURL: item["thumb"] as? String
                )
            }
            if !candidates.isEmpty { return candidates }
        }

        throw HarborError.noMediaFound("Remote extractor did not return any downloadable media.")
    }

    private func validatedEndpoint(_ raw: String) throws -> URL {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { throw HarborError.remoteNotConfigured }
        guard let url = URL(string: trimmed),
              url.scheme?.lowercased() == "https",
              url.host != nil else {
            throw HarborError.insecureScheme
        }
        return url
    }
}

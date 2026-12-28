import Foundation

public struct SemanticVersion: Comparable, Sendable, Equatable {
    public let major: Int
    public let minor: Int
    public let patch: Int

    public init?(_ raw: String) {
        let cleaned = raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: #"^[vV]"#, with: "", options: .regularExpression)
        let core = cleaned.split(separator: "-", maxSplits: 1).first.map(String.init) ?? cleaned
        let parts = core.split(separator: ".").compactMap { Int($0) }
        guard parts.count >= 2 else { return nil }
        self.major = parts[0]
        self.minor = parts[1]
        self.patch = parts.count >= 3 ? parts[2] : 0
    }

    public static func < (lhs: SemanticVersion, rhs: SemanticVersion) -> Bool {
        if lhs.major != rhs.major { return lhs.major < rhs.major }
        if lhs.minor != rhs.minor { return lhs.minor < rhs.minor }
        return lhs.patch < rhs.patch
    }

    public var displayString: String {
        "\(major).\(minor).\(patch)"
    }
}

public struct GitHubReleaseInfo: Codable, Sendable, Equatable {
    public let tagName: String
    public let name: String?
    public let htmlURL: String
    public let body: String?
    public let draft: Bool?
    public let prerelease: Bool?
    public let publishedAt: String?

    public init(
        tagName: String,
        name: String? = nil,
        htmlURL: String,
        body: String? = nil,
        draft: Bool? = false,
        prerelease: Bool? = false,
        publishedAt: String? = nil
    ) {
        self.tagName = tagName
        self.name = name
        self.htmlURL = htmlURL
        self.body = body
        self.draft = draft
        self.prerelease = prerelease
        self.publishedAt = publishedAt
    }

    enum CodingKeys: String, CodingKey {
        case tagName = "tag_name"
        case name
        case htmlURL = "html_url"
        case body
        case draft
        case prerelease
        case publishedAt = "published_at"
    }
}

public enum UpdateCheckResult: Sendable, Equatable {
    case upToDate(current: String)
    case updateAvailable(latest: String, releaseURL: String, notes: String)
}

public actor GitHubReleaseChecker {
    public static let shared = GitHubReleaseChecker()
    public static let releasesAPIURL = URL(string: "https://api.github.com/repos/RandyVae/Harbor/releases")!

    private let session: URLSession

    public init(session: URLSession? = nil) {
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.timeoutIntervalForRequest = 8
            self.session = URLSession(configuration: config)
        }
    }

    public func checkForUpdate(currentVersion: String, includePrerelease: Bool = false) async throws -> UpdateCheckResult {
        var request = URLRequest(url: Self.releasesAPIURL)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("Harbor-iOS/\(currentVersion)", forHTTPHeaderField: "User-Agent")

        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            throw HarborError.invalidResponse(code, "GitHub")
        }
        let releases = try JSONDecoder().decode([GitHubReleaseInfo].self, from: data)
        return Self.evaluate(releases: releases, currentVersion: currentVersion, includePrerelease: includePrerelease)
    }

    public static func evaluate(
        releases: [GitHubReleaseInfo],
        currentVersion: String,
        includePrerelease: Bool = false
    ) -> UpdateCheckResult {
        guard let current = SemanticVersion(currentVersion) else {
            return .upToDate(current: currentVersion)
        }
        let latest = releases
            .filter { $0.draft != true }
            .filter { includePrerelease || $0.prerelease != true }
            .compactMap { release -> (SemanticVersion, GitHubReleaseInfo)? in
                guard let ver = SemanticVersion(release.tagName) ?? release.name.flatMap(SemanticVersion.init) else {
                    return nil
                }
                return (ver, release)
            }
            .max { $0.0 < $1.0 }

        guard let (latestVersion, release) = latest, latestVersion > current else {
            return .upToDate(current: current.displayString)
        }
        return .updateAvailable(
            latest: latestVersion.displayString,
            releaseURL: release.htmlURL,
            notes: release.body ?? ""
        )
    }
}

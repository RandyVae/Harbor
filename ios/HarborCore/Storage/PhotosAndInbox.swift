import Foundation
import Photos

/// Saves videos, photos, and animated GIFs into Apple Photos while preserving original bytes.
public enum PhotosLibraryExporter {
    public static func save(fileURL: URL, kind: MediaKind) async throws {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            throw HarborError.photosPermissionDenied
        }

        try await PHPhotoLibrary.shared().performChanges {
            let request = PHAssetCreationRequest.forAsset()
            let options = PHAssetResourceCreationOptions()
            options.originalFilename = fileURL.lastPathComponent
            let resourceType: PHAssetResourceType = (kind == .video) ? .video : .photo
            request.addResource(with: resourceType, fileURL: fileURL, options: options)
        }
    }
}

/// Shared inbox & deep-link parser used by `Harbor` and `HarborShareExtension`.
/// Falls back cleanly to `UserDefaults.standard` when App Group entitlements aren't provisioned (e.g., unsigned simulator builds).
public struct SharedInboxItem: Codable, Sendable, Equatable, Identifiable {
    public let id: UUID
    public let url: String
    public let choice: XMediaChoice
    public let createdAt: Date

    public init(id: UUID = UUID(), url: String, choice: XMediaChoice = .auto, createdAt: Date = Date()) {
        self.id = id
        self.url = url
        self.choice = choice
        self.createdAt = createdAt
    }
}

public enum SharedInboxStore {
    public static let appGroupID = "group.com.harbor.downloader"
    private static let inboxKey = "harbor.sharedInbox.items"

    private static var defaults: UserDefaults {
        UserDefaults(suiteName: appGroupID) ?? .standard
    }

    public static func enqueue(url: String, choice: XMediaChoice = .auto) {
        var existing = peekAll()
        existing.append(SharedInboxItem(url: url, choice: choice))
        if let data = try? JSONEncoder().encode(existing) {
            defaults.set(data, forKey: inboxKey)
        }
    }

    public static func peekAll() -> [SharedInboxItem] {
        guard let data = defaults.data(forKey: inboxKey),
              let items = try? JSONDecoder().decode([SharedInboxItem].self, from: data) else {
            return []
        }
        return items
    }

    public static func drainAll() -> [SharedInboxItem] {
        let items = peekAll()
        if !items.isEmpty {
            defaults.removeObject(forKey: inboxKey)
        }
        return items
    }

    public static func makeDeepLink(url: String, choice: XMediaChoice = .auto, autoStart: Bool = true) -> URL? {
        var components = URLComponents()
        components.scheme = "harbor"
        components.host = "download"
        components.queryItems = [
            URLQueryItem(name: "url", value: url),
            URLQueryItem(name: "choice", value: choice.rawValue),
            URLQueryItem(name: "autostart", value: autoStart ? "1" : "0"),
        ]
        return components.url
    }

    public struct ParsedDeepLink: Sendable, Equatable {
        public let targetURL: String
        public let choice: XMediaChoice
        public let autoStart: Bool
    }

    public static func parseDeepLink(_ url: URL) -> ParsedDeepLink? {
        guard url.scheme?.lowercased() == "harbor",
              url.host?.lowercased() == "download",
              let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
              let rawTarget = components.queryItems?.first(where: { $0.name == "url" })?.value,
              !rawTarget.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        let choiceRaw = components.queryItems?.first(where: { $0.name == "choice" })?.value ?? "auto"
        let choice = XMediaChoice(rawValue: choiceRaw.lowercased()) ?? .auto
        let autoStartRaw = components.queryItems?.first(where: { $0.name == "autostart" })?.value ?? "1"
        let autoStart = autoStartRaw != "0" && autoStartRaw.lowercased() != "false"
        return ParsedDeepLink(targetURL: rawTarget, choice: choice, autoStart: autoStart)
    }
}

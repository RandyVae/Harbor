import Foundation

/// High-level media category used across queue badges, library filters, and export handling.
public enum MediaKind: String, CaseIterable, Codable, Sendable, Identifiable {
    case video
    case audio
    case image
    case gif

    public var id: String { rawValue }

    public var systemImage: String {
        switch self {
        case .video: "film"
        case .audio: "waveform"
        case .image: "photo"
        case .gif: "sparkles.rectangle.stack"
        }
    }

    public var showsDuration: Bool {
        self == .video || self == .audio
    }
}

/// User-selectable media override for X/Twitter posts and direct links.
public enum XMediaChoice: String, CaseIterable, Codable, Sendable, Identifiable {
    case auto
    case video
    case image
    case gif

    public var id: String { rawValue }

    public var targetMediaKind: MediaKind? {
        switch self {
        case .auto: nil
        case .video: .video
        case .image: .image
        case .gif: .gif
        }
    }

    public var systemImage: String {
        switch self {
        case .auto: "wand.and.stars"
        case .video: "film"
        case .image: "photo"
        case .gif: "sparkles.rectangle.stack"
        }
    }
}

/// Source classification badge shown live as the user pastes or edits a link.
public enum LinkSourceKind: String, Sendable, Equatable {
    case xPost
    case bilibili
    case directVideo
    case directAudio
    case directImage
    case directGif
    case hlsStream
    case webPage
    case invalid

    public var systemImage: String {
        switch self {
        case .xPost: "at"
        case .bilibili: "play.tv"
        case .directVideo: "film"
        case .directAudio: "waveform"
        case .directImage: "photo"
        case .directGif: "sparkles.rectangle.stack"
        case .hlsStream: "dot.radiowaves.left.and.right"
        case .webPage: "globe"
        case .invalid: "exclamationmark.triangle"
        }
    }
}

/// Appearance override persisted in user settings.
public enum AppAppearanceMode: String, CaseIterable, Codable, Sendable, Identifiable {
    case system
    case light
    case dark

    public var id: String { rawValue }
}

/// Sort options for the downloaded media library.
public enum LibrarySortOrder: String, CaseIterable, Codable, Sendable, Identifiable {
    case newest
    case oldest
    case largest
    case name

    public var id: String { rawValue }

    public var systemImage: String {
        switch self {
        case .newest: "clock.arrow.circlepath"
        case .oldest: "clock"
        case .largest: "internaldrive"
        case .name: "textformat.abc"
        }
    }
}

/// Queue filter chips matching the Android Harbor experience.
public enum QueueFilter: String, CaseIterable, Codable, Sendable, Identifiable {
    case all
    case active
    case completed
    case failed

    public var id: String { rawValue }
}

/// A resolved downloadable media item before it is saved to disk.
public struct ResolvedMediaCandidate: Identifiable, Codable, Sendable, Equatable, Hashable {
    public let id: String
    public let sourceURL: String
    public let mediaURL: String
    public let mediaKind: MediaKind
    public let title: String
    public let author: String
    public let statusID: String?
    public let index: Int
    public let thumbnailURL: String?
    public let isAnimatedGifMP4: Bool
    public let isHLS: Bool
    public let suggestedExtension: String
    public let backupMediaURLs: [String]
    public let httpHeaders: [String: String]
    public let requiresChunkedRange: Bool

    public init(
        id: String? = nil,
        sourceURL: String,
        mediaURL: String,
        mediaKind: MediaKind,
        title: String,
        author: String = "",
        statusID: String? = nil,
        index: Int = 1,
        thumbnailURL: String? = nil,
        isAnimatedGifMP4: Bool = false,
        isHLS: Bool = false,
        suggestedExtension: String? = nil,
        backupMediaURLs: [String] = [],
        httpHeaders: [String: String] = [:],
        requiresChunkedRange: Bool = false
    ) {
        self.id = id ?? "\(statusID ?? "direct")_\(mediaKind.rawValue)_\(index)_\(mediaURL.hashValue)"
        self.sourceURL = sourceURL
        self.mediaURL = mediaURL
        self.mediaKind = mediaKind
        self.title = title
        self.author = author
        self.statusID = statusID
        self.index = index
        self.thumbnailURL = thumbnailURL
        self.isAnimatedGifMP4 = isAnimatedGifMP4
        self.isHLS = isHLS
        self.suggestedExtension = suggestedExtension ?? Self.defaultExtension(for: mediaURL, kind: mediaKind, isAnimatedGifMP4: isAnimatedGifMP4)
        self.backupMediaURLs = backupMediaURLs
        self.httpHeaders = httpHeaders
        self.requiresChunkedRange = requiresChunkedRange
    }

    private enum CodingKeys: String, CodingKey {
        case id, sourceURL, mediaURL, mediaKind, title, author, statusID, index
        case thumbnailURL, isAnimatedGifMP4, isHLS, suggestedExtension
        case backupMediaURLs, httpHeaders, requiresChunkedRange
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        sourceURL = try c.decode(String.self, forKey: .sourceURL)
        mediaURL = try c.decode(String.self, forKey: .mediaURL)
        mediaKind = try c.decode(MediaKind.self, forKey: .mediaKind)
        title = try c.decode(String.self, forKey: .title)
        author = try c.decode(String.self, forKey: .author)
        statusID = try c.decodeIfPresent(String.self, forKey: .statusID)
        index = try c.decode(Int.self, forKey: .index)
        thumbnailURL = try c.decodeIfPresent(String.self, forKey: .thumbnailURL)
        isAnimatedGifMP4 = try c.decode(Bool.self, forKey: .isAnimatedGifMP4)
        isHLS = try c.decode(Bool.self, forKey: .isHLS)
        suggestedExtension = try c.decode(String.self, forKey: .suggestedExtension)
        backupMediaURLs = try c.decodeIfPresent([String].self, forKey: .backupMediaURLs) ?? []
        httpHeaders = try c.decodeIfPresent([String: String].self, forKey: .httpHeaders) ?? [:]
        requiresChunkedRange = try c.decodeIfPresent(Bool.self, forKey: .requiresChunkedRange) ?? false
    }

    private static func defaultExtension(for mediaURL: String, kind: MediaKind, isAnimatedGifMP4: Bool) -> String {
        if let url = URL(string: mediaURL) {
            let ext = url.pathExtension.lowercased()
            if !ext.isEmpty, ext.count <= 5, ext != "m3u8" {
                return ext
            }
            if let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
               let format = components.queryItems?.first(where: { $0.name.lowercased() == "format" })?.value?.lowercased(),
               !format.isEmpty, format.count <= 5 {
                return format
            }
        }
        if isAnimatedGifMP4 {
            return "mp4"
        }
        switch kind {
        case .video: return "mp4"
        case .audio: return "m4a"
        case .image: return "jpg"
        case .gif: return "gif"
        }
    }
}

/// Live lifecycle status of a queued download task.
public enum DownloadStatus: Codable, Sendable, Equatable {
    case queued
    case resolving
    case downloading(progress: Double, bytesWritten: Int64, totalBytes: Int64?, bytesPerSecond: Double)
    case converting(progress: Double)
    case completed(fileName: String, savedToPhotos: Bool)
    case canceled
    case failed(message: String)

    public var isActive: Bool {
        switch self {
        case .queued, .resolving, .downloading, .converting: true
        case .completed, .canceled, .failed: false
        }
    }

    public var isCompleted: Bool {
        if case .completed = self { return true }
        return false
    }

    public var isFailed: Bool {
        if case .failed = self { return true }
        return false
    }

    public var isCanceled: Bool {
        if case .canceled = self { return true }
        return false
    }

    public var progressValue: Double {
        switch self {
        case .queued: 0
        case .resolving: 0.08
        case .downloading(let progress, _, _, _): min(max(progress, 0), 1)
        case .converting(let progress): min(max(progress, 0), 1)
        case .completed: 1
        case .canceled, .failed: 0
        }
    }

    public func matches(filter: QueueFilter) -> Bool {
        switch filter {
        case .all: true
        case .active: isActive
        case .completed: isCompleted
        case .failed: isFailed || isCanceled
        }
    }
}

/// A task record displayed in the Download Queue.
public struct DownloadTaskRecord: Identifiable, Codable, Sendable, Equatable {
    public let id: UUID
    public var sourceURL: String
    public var mediaURL: String?
    public var mediaKind: MediaKind
    public var choice: XMediaChoice
    public var title: String
    public var author: String
    public var statusID: String?
    public var thumbnailURL: String?
    public var isAnimatedGifMP4: Bool
    public var isHLS: Bool
    public var suggestedExtension: String
    public var status: DownloadStatus
    public var createdAt: Date
    public var completedAt: Date?
    public var libraryItemID: UUID?
    public var backupMediaURLs: [String]
    public var httpHeaders: [String: String]
    public var requiresChunkedRange: Bool

    public init(
        id: UUID = UUID(),
        sourceURL: String,
        mediaURL: String? = nil,
        mediaKind: MediaKind = .video,
        choice: XMediaChoice = .auto,
        title: String,
        author: String = "",
        statusID: String? = nil,
        thumbnailURL: String? = nil,
        isAnimatedGifMP4: Bool = false,
        isHLS: Bool = false,
        suggestedExtension: String = "mp4",
        status: DownloadStatus = .queued,
        createdAt: Date = Date(),
        completedAt: Date? = nil,
        libraryItemID: UUID? = nil,
        backupMediaURLs: [String] = [],
        httpHeaders: [String: String] = [:],
        requiresChunkedRange: Bool = false
    ) {
        self.id = id
        self.sourceURL = sourceURL
        self.mediaURL = mediaURL
        self.mediaKind = mediaKind
        self.choice = choice
        self.title = title
        self.author = author
        self.statusID = statusID
        self.thumbnailURL = thumbnailURL
        self.isAnimatedGifMP4 = isAnimatedGifMP4
        self.isHLS = isHLS
        self.suggestedExtension = suggestedExtension
        self.status = status
        self.createdAt = createdAt
        self.completedAt = completedAt
        self.libraryItemID = libraryItemID
        self.backupMediaURLs = backupMediaURLs
        self.httpHeaders = httpHeaders
        self.requiresChunkedRange = requiresChunkedRange
    }

    private enum CodingKeys: String, CodingKey {
        case id, sourceURL, mediaURL, mediaKind, choice, title, author, statusID
        case thumbnailURL, isAnimatedGifMP4, isHLS, suggestedExtension
        case status, createdAt, completedAt, libraryItemID
        case backupMediaURLs, httpHeaders, requiresChunkedRange
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(UUID.self, forKey: .id)
        sourceURL = try c.decode(String.self, forKey: .sourceURL)
        mediaURL = try c.decodeIfPresent(String.self, forKey: .mediaURL)
        mediaKind = try c.decode(MediaKind.self, forKey: .mediaKind)
        choice = try c.decode(XMediaChoice.self, forKey: .choice)
        title = try c.decode(String.self, forKey: .title)
        author = try c.decode(String.self, forKey: .author)
        statusID = try c.decodeIfPresent(String.self, forKey: .statusID)
        thumbnailURL = try c.decodeIfPresent(String.self, forKey: .thumbnailURL)
        isAnimatedGifMP4 = try c.decode(Bool.self, forKey: .isAnimatedGifMP4)
        isHLS = try c.decode(Bool.self, forKey: .isHLS)
        suggestedExtension = try c.decode(String.self, forKey: .suggestedExtension)
        status = try c.decode(DownloadStatus.self, forKey: .status)
        createdAt = try c.decode(Date.self, forKey: .createdAt)
        completedAt = try c.decodeIfPresent(Date.self, forKey: .completedAt)
        libraryItemID = try c.decodeIfPresent(UUID.self, forKey: .libraryItemID)
        backupMediaURLs = try c.decodeIfPresent([String].self, forKey: .backupMediaURLs) ?? []
        httpHeaders = try c.decodeIfPresent([String: String].self, forKey: .httpHeaders) ?? [:]
        requiresChunkedRange = try c.decodeIfPresent(Bool.self, forKey: .requiresChunkedRange) ?? false
    }
}

/// A persisted media file saved in the Harbor library (`Documents/Harbor/`).
public struct LibraryMediaItem: Identifiable, Codable, Sendable, Equatable, Hashable {
    public let id: UUID
    public var fileName: String
    public var title: String
    public var author: String
    public var sourceURL: String
    public var mediaKind: MediaKind
    public var fileSizeBytes: Int64
    public var durationSeconds: Double?
    public var pixelWidth: Int?
    public var pixelHeight: Int?
    public var createdAt: Date
    public var thumbnailFileName: String?
    public var savedToPhotos: Bool

    public init(
        id: UUID = UUID(),
        fileName: String,
        title: String,
        author: String = "",
        sourceURL: String = "",
        mediaKind: MediaKind,
        fileSizeBytes: Int64 = 0,
        durationSeconds: Double? = nil,
        pixelWidth: Int? = nil,
        pixelHeight: Int? = nil,
        createdAt: Date = Date(),
        thumbnailFileName: String? = nil,
        savedToPhotos: Bool = false
    ) {
        self.id = id
        self.fileName = fileName
        self.title = title
        self.author = author
        self.sourceURL = sourceURL
        self.mediaKind = mediaKind
        self.fileSizeBytes = fileSizeBytes
        self.durationSeconds = durationSeconds
        self.pixelWidth = pixelWidth
        self.pixelHeight = pixelHeight
        self.createdAt = createdAt
        self.thumbnailFileName = thumbnailFileName
        self.savedToPhotos = savedToPhotos
    }

    public var formattedDuration: String? {
        guard mediaKind.showsDuration, let durationSeconds, durationSeconds.isFinite, durationSeconds > 0 else {
            return nil
        }
        let total = Int(durationSeconds.rounded())
        let hours = total / 3600
        let minutes = (total % 3600) / 60
        let seconds = total % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%02d:%02d", minutes, seconds)
    }

    public var formattedFileSize: String {
        ByteCountFormatter.string(fromByteCount: fileSizeBytes, countStyle: .file)
    }
}

/// Persisted user configuration.
public struct HarborSettings: Codable, Sendable, Equatable {
    public var autoClipboardEnabled: Bool
    public var stripTrackingParameters: Bool
    public var autoSaveToPhotos: Bool
    public var convertXAnimatedGifToGif: Bool
    public var maxConcurrentDownloads: Int
    public var wifiOnlyDownloads: Bool
    public var hapticsEnabled: Bool
    public var highContrastSurfaces: Bool
    public var appearanceMode: AppAppearanceMode
    public var remoteExtractorEndpoint: String

    public init(
        autoClipboardEnabled: Bool = true,
        stripTrackingParameters: Bool = true,
        autoSaveToPhotos: Bool = false,
        convertXAnimatedGifToGif: Bool = true,
        maxConcurrentDownloads: Int = 3,
        wifiOnlyDownloads: Bool = false,
        hapticsEnabled: Bool = true,
        highContrastSurfaces: Bool = false,
        appearanceMode: AppAppearanceMode = .system,
        remoteExtractorEndpoint: String = ""
    ) {
        self.autoClipboardEnabled = autoClipboardEnabled
        self.stripTrackingParameters = stripTrackingParameters
        self.autoSaveToPhotos = autoSaveToPhotos
        self.convertXAnimatedGifToGif = convertXAnimatedGifToGif
        self.maxConcurrentDownloads = min(max(maxConcurrentDownloads, 1), 6)
        self.wifiOnlyDownloads = wifiOnlyDownloads
        self.hapticsEnabled = hapticsEnabled
        self.highContrastSurfaces = highContrastSurfaces
        self.appearanceMode = appearanceMode
        self.remoteExtractorEndpoint = remoteExtractorEndpoint
    }
}

/// User-facing typed errors from HarborCore.
public enum HarborError: LocalizedError, Sendable {
    case invalidURL
    case insecureScheme
    case noMediaFound(String)
    case networkFailure(String)
    case invalidResponse(Int, String)
    case transcodeFailed(String)
    case fileIO(String)
    case photosPermissionDenied
    case remoteNotConfigured
    case canceled

    public var errorDescription: String? {
        switch self {
        case .invalidURL:
            "Enter a valid HTTPS link."
        case .insecureScheme:
            "Only secure HTTPS links on port 443 are supported."
        case .noMediaFound(let detail):
            detail
        case .networkFailure(let detail):
            detail
        case .invalidResponse(let code, let source):
            "\(source) returned HTTP \(code)."
        case .transcodeFailed(let detail):
            "Media conversion failed: \(detail)"
        case .fileIO(let detail):
            "File error: \(detail)"
        case .photosPermissionDenied:
            "Photos permission is required to save media to your library."
        case .remoteNotConfigured:
            "Configure a remote yt-dlp or Cobalt HTTPS endpoint in Settings first."
        case .canceled:
            "Download canceled."
        }
    }
}

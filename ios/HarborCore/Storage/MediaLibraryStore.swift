import Foundation

/// Central directory layout for Harbor iOS storage.
/// Downloaded files live inside `Documents/Harbor/` so they appear in Apple's Files app.
public enum HarborPaths {
    public static var documentsDirectory: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first!
    }

    public static var mediaDirectory: URL {
        let dir = documentsDirectory.appendingPathComponent("Harbor", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static var stagingDirectory: URL {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first!
        let dir = caches.appendingPathComponent("HarborStaging", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static var thumbnailsDirectory: URL {
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first!
        let dir = caches.appendingPathComponent("HarborThumbnails", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static var appSupportDirectory: URL {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let dir = support.appendingPathComponent("Harbor", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    public static var libraryIndexURL: URL {
        appSupportDirectory.appendingPathComponent("library.json")
    }

    public static var queueIndexURL: URL {
        appSupportDirectory.appendingPathComponent("queue.json")
    }

    public static var settingsURL: URL {
        appSupportDirectory.appendingPathComponent("settings.json")
    }
}

/// Persisted list of downloaded files inside `Documents/Harbor/` with filtering, sorting, and reconciliation.
@MainActor
@Observable
public final class MediaLibraryStore {
    public private(set) var items: [LibraryMediaItem] = []

    private let mediaDirectory: URL
    private let thumbnailsDirectory: URL
    private let indexURL: URL
    private let decoder = JSONDecoder()
    private let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.prettyPrinted, .sortedKeys]
        return e
    }()

    public init(
        mediaDirectory: URL = HarborPaths.mediaDirectory,
        thumbnailsDirectory: URL = HarborPaths.thumbnailsDirectory,
        indexURL: URL = HarborPaths.libraryIndexURL
    ) {
        self.mediaDirectory = mediaDirectory
        self.thumbnailsDirectory = thumbnailsDirectory
        self.indexURL = indexURL
        try? FileManager.default.createDirectory(at: mediaDirectory, withIntermediateDirectories: true)
        try? FileManager.default.createDirectory(at: thumbnailsDirectory, withIntermediateDirectories: true)
        load()
        reconcileWithDisk()
    }

    public func fileURL(for item: LibraryMediaItem) -> URL {
        mediaDirectory.appendingPathComponent(item.fileName, isDirectory: false)
    }

    public func thumbnailURL(for item: LibraryMediaItem) -> URL? {
        guard let name = item.thumbnailFileName else { return nil }
        let url = thumbnailsDirectory.appendingPathComponent(name, isDirectory: false)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    public func add(_ item: LibraryMediaItem) {
        items.removeAll { $0.fileName == item.fileName }
        items.insert(item, at: 0)
        save()
    }

    public func markSavedToPhotos(id: UUID) {
        guard let index = items.firstIndex(where: { $0.id == id }) else { return }
        items[index].savedToPhotos = true
        save()
    }

    public func delete(_ item: LibraryMediaItem) {
        let file = fileURL(for: item)
        try? FileManager.default.removeItem(at: file)
        if let thumbName = item.thumbnailFileName {
            let thumb = thumbnailsDirectory.appendingPathComponent(thumbName)
            try? FileManager.default.removeItem(at: thumb)
        }
        items.removeAll { $0.id == item.id }
        save()
    }

    public func deleteAll() {
        for item in items {
            try? FileManager.default.removeItem(at: fileURL(for: item))
            if let thumb = item.thumbnailFileName {
                try? FileManager.default.removeItem(at: thumbnailsDirectory.appendingPathComponent(thumb))
            }
        }
        items.removeAll()
        save()
    }

    public func filtered(
        kind: MediaKind? = nil,
        searchText: String = "",
        sort: LibrarySortOrder = .newest
    ) -> [LibraryMediaItem] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let matches = items.filter { item in
            if let kind, item.mediaKind != kind { return false }
            if query.isEmpty { return true }
            return item.title.lowercased().contains(query)
                || item.author.lowercased().contains(query)
                || item.fileName.lowercased().contains(query)
                || item.sourceURL.lowercased().contains(query)
        }
        switch sort {
        case .newest:
            return matches.sorted { $0.createdAt > $1.createdAt }
        case .oldest:
            return matches.sorted { $0.createdAt < $1.createdAt }
        case .largest:
            return matches.sorted { $0.fileSizeBytes > $1.fileSizeBytes }
        case .name:
            return matches.sorted { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        }
    }

    public func count(for kind: MediaKind?) -> Int {
        guard let kind else { return items.count }
        return items.filter { $0.mediaKind == kind }.count
    }

    public var totalStorageBytes: Int64 {
        items.reduce(0) { $0 + $1.fileSizeBytes }
    }

    public func cacheDirectorySizeBytes() -> Int64 {
        Self.directorySize(at: thumbnailsDirectory) + Self.directorySize(at: HarborPaths.stagingDirectory)
    }

    public func clearTemporaryCache() {
        let fm = FileManager.default
        if let staged = try? fm.contentsOfDirectory(at: HarborPaths.stagingDirectory, includingPropertiesForKeys: nil) {
            for url in staged {
                try? fm.removeItem(at: url)
            }
        }
    }

    public func reconcileWithDisk() {
        let fm = FileManager.default
        items.removeAll { !fm.fileExists(atPath: fileURL(for: $0).path) }
        let knownNames = Set(items.map(\.fileName))
        let diskFiles = (try? fm.contentsOfDirectory(at: mediaDirectory, includingPropertiesForKeys: [.fileSizeKey, .creationDateKey, .isRegularFileKey])) ?? []
        var changed = false
        for url in diskFiles {
            guard (try? url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true else { continue }
            let name = url.lastPathComponent
            guard !name.hasPrefix("."), !knownNames.contains(name) else { continue }
            let values = try? url.resourceValues(forKeys: [.fileSizeKey, .creationDateKey])
            let size = Int64(values?.fileSize ?? 0)
            let created = values?.creationDate ?? Date()
            let kind = FilenameAllocator.classifyPath(name)
            items.append(
                LibraryMediaItem(
                    fileName: name,
                    title: url.deletingPathExtension().lastPathComponent,
                    mediaKind: kind,
                    fileSizeBytes: size,
                    createdAt: created
                )
            )
            changed = true
        }
        if changed {
            items.sort { $0.createdAt > $1.createdAt }
            save()
        }
    }

    private func load() {
        guard let data = try? Data(contentsOf: indexURL),
              let decoded = try? decoder.decode([LibraryMediaItem].self, from: data) else {
            return
        }
        items = decoded
    }

    private func save() {
        try? FileManager.default.createDirectory(at: indexURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let data = try? encoder.encode(items) {
            try? data.write(to: indexURL, options: .atomic)
        }
    }

    private static func directorySize(at directory: URL) -> Int64 {
        let fm = FileManager.default
        guard let enumerator = fm.enumerator(at: directory, includingPropertiesForKeys: [.fileSizeKey]) else {
            return 0
        }
        var total: Int64 = 0
        for case let url as URL in enumerator {
            if let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) {
                total += Int64(size)
            }
        }
        return total
    }
}

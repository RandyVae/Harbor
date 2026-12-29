import AVFoundation
import Foundation

/// Persists `HarborSettings` in Application Support JSON.
@MainActor
@Observable
public final class HarborSettingsStore {
    public var settings: HarborSettings {
        didSet { save() }
    }

    private let url: URL
    private let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.prettyPrinted, .sortedKeys]
        return e
    }()

    public init(url: URL = HarborPaths.settingsURL) {
        self.url = url
        if let data = try? Data(contentsOf: url),
           let decoded = try? JSONDecoder().decode(HarborSettings.self, from: data) {
            self.settings = decoded
        } else {
            self.settings = HarborSettings()
        }
    }

    private func save() {
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let data = try? encoder.encode(settings) {
            try? data.write(to: url, options: .atomic)
        }
    }
}

/// Thread-safe delegate bridge converting `URLSessionDownloadDelegate` callbacks into Swift closures.
private final class DownloadProgressDelegate: NSObject, URLSessionDownloadDelegate, @unchecked Sendable {
    private struct TrackedDownload {
        let destination: URL
        let onProgress: @Sendable (Double, Int64, Int64?, Double) -> Void
        let continuation: CheckedContinuation<URL, Error>
        var lastSampleTime: CFAbsoluteTime
        var lastBytes: Int64
        var smoothedSpeed: Double
    }

    private let lock = NSLock()
    private var entries: [Int: TrackedDownload] = [:]

    func register(
        taskID: Int,
        destination: URL,
        onProgress: @escaping @Sendable (Double, Int64, Int64?, Double) -> Void,
        continuation: CheckedContinuation<URL, Error>
    ) {
        lock.lock()
        entries[taskID] = TrackedDownload(
            destination: destination,
            onProgress: onProgress,
            continuation: continuation,
            lastSampleTime: CFAbsoluteTimeGetCurrent(),
            lastBytes: 0,
            smoothedSpeed: 0
        )
        lock.unlock()
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        let now = CFAbsoluteTimeGetCurrent()
        lock.lock()
        guard var entry = entries[downloadTask.taskIdentifier] else {
            lock.unlock()
            return
        }
        let elapsed = now - entry.lastSampleTime
        if elapsed >= 0.12 || totalBytesWritten == totalBytesExpectedToWrite {
            let delta = Double(max(0, totalBytesWritten - entry.lastBytes))
            let instantSpeed = elapsed > 0 ? delta / elapsed : 0
            entry.smoothedSpeed = entry.smoothedSpeed == 0
                ? instantSpeed
                : (entry.smoothedSpeed * 0.65 + instantSpeed * 0.35)
            entry.lastSampleTime = now
            entry.lastBytes = totalBytesWritten
            entries[downloadTask.taskIdentifier] = entry
            let total = totalBytesExpectedToWrite > 0 ? totalBytesExpectedToWrite : nil
            let progress = total.map { min(max(Double(totalBytesWritten) / Double($0), 0), 1) } ?? 0
            let callback = entry.onProgress
            let speed = entry.smoothedSpeed
            lock.unlock()
            callback(progress, totalBytesWritten, total, speed)
        } else {
            lock.unlock()
        }
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didFinishDownloadingTo location: URL
    ) {
        lock.lock()
        guard let entry = entries.removeValue(forKey: downloadTask.taskIdentifier) else {
            lock.unlock()
            return
        }
        lock.unlock()

        if let http = downloadTask.response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            entry.continuation.resume(throwing: HarborError.invalidResponse(http.statusCode, downloadTask.originalRequest?.url?.host ?? "Server"))
            return
        }

        do {
            try? FileManager.default.removeItem(at: entry.destination)
            try FileManager.default.moveItem(at: location, to: entry.destination)
            entry.continuation.resume(returning: entry.destination)
        } catch {
            entry.continuation.resume(throwing: HarborError.fileIO(error.localizedDescription))
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error else { return }
        lock.lock()
        guard let entry = entries.removeValue(forKey: task.taskIdentifier) else {
            lock.unlock()
            return
        }
        lock.unlock()
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain && nsError.code == NSURLErrorCancelled {
            entry.continuation.resume(throwing: HarborError.canceled)
        } else {
            entry.continuation.resume(throwing: HarborError.networkFailure(error.localizedDescription))
        }
    }
}

/// Core `@Observable` download coordinator for Harbor iOS.
@MainActor
@Observable
public final class MediaDownloadEngine {
    public private(set) var tasks: [DownloadTaskRecord] = []

    private let libraryStore: MediaLibraryStore
    private let settingsStore: HarborSettingsStore
    private let xResolver: XMediaResolver
    private let bilibiliResolver: BilibiliMediaResolver
    private let webExtractor: DirectWebMediaExtractor
    private let remoteExtractor: RemoteExtractorEngine
    private let mediaProbe: AutoMediaProbe
    private let delegateBridge = DownloadProgressDelegate()
    private let downloadSession: URLSession
    private let queueURL: URL

    private var activeJobs: [UUID: Task<Void, Never>] = [:]
    private var activeURLTasks: [UUID: URLSessionDownloadTask] = [:]

    public var activeCount: Int {
        tasks.filter(\.status.isActive).count
    }

    public var primaryActiveTask: DownloadTaskRecord? {
        tasks.first { $0.status.isActive }
    }

    public var overallActiveProgress: Double {
        let active = tasks.filter(\.status.isActive)
        guard !active.isEmpty else { return 0 }
        return active.reduce(0) { $0 + $1.status.progressValue } / Double(active.count)
    }

    public init(
        libraryStore: MediaLibraryStore,
        settingsStore: HarborSettingsStore,
        xResolver: XMediaResolver = .shared,
        bilibiliResolver: BilibiliMediaResolver = .shared,
        webExtractor: DirectWebMediaExtractor = .shared,
        remoteExtractor: RemoteExtractorEngine = .shared,
        mediaProbe: AutoMediaProbe = .shared,
        queueURL: URL = HarborPaths.queueIndexURL
    ) {
        self.libraryStore = libraryStore
        self.settingsStore = settingsStore
        self.xResolver = xResolver
        self.bilibiliResolver = bilibiliResolver
        self.webExtractor = webExtractor
        self.remoteExtractor = remoteExtractor
        self.mediaProbe = mediaProbe
        self.queueURL = queueURL

        let config = URLSessionConfiguration.default
        config.httpMaximumConnectionsPerHost = 6
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 600
        config.httpAdditionalHeaders = ["User-Agent": "Harbor-iOS/2.1.5"]
        self.downloadSession = URLSession(configuration: config, delegate: delegateBridge, delegateQueue: nil)

        loadQueue()
    }

    // MARK: - Public Queue Actions

    private static func cleanInputURL(_ rawURL: String) -> String {
        let trimmed = rawURL.trimmingCharacters(in: .whitespacesAndNewlines)
        return AutoClipboardEngine.extractClipboardLink(from: trimmed)?.url
            ?? AutoClipboardEngine.extractURLs(from: trimmed).first
            ?? trimmed
    }

    /// Resolves a URL into previewable media candidates without starting downloads yet.
    public func preview(url rawURL: String, choice: XMediaChoice) async throws -> [ResolvedMediaCandidate] {
        let cleaned = Self.cleanInputURL(rawURL)
        guard let parsed = URL(string: cleaned), parsed.scheme?.lowercased() == "https", parsed.host != nil else {
            throw HarborError.invalidURL
        }
        return try await resolveCandidates(url: cleaned, choice: choice)
    }

    /// Resolves and enqueues one or more downloads for a URL.
    @discardableResult
    public func enqueueURL(_ rawURL: String, choice: XMediaChoice = .auto) -> UUID {
        let trimmed = Self.cleanInputURL(rawURL)
        let cleaned = settingsStore.settings.stripTrackingParameters
            ? (XMediaResolver.canonicalStatusURL(from: trimmed) ?? BilibiliMediaResolver.normalizeURL(trimmed))
            : trimmed

        let initialKind = choice.targetMediaKind ?? AutoMediaKind.classify(urlString: cleaned) ?? .video
        let placeholder = DownloadTaskRecord(
            sourceURL: cleaned,
            mediaURL: nil,
            mediaKind: initialKind,
            choice: choice,
            title: Self.displayTitle(for: cleaned),
            author: URL(string: cleaned)?.host ?? "",
            statusID: XMediaResolver.statusID(from: cleaned),
            status: .resolving
        )
        tasks.insert(placeholder, at: 0)
        saveQueue()

        let job = Task { [weak self] in
            guard let self else { return }
            await self.resolveAndStartPlaceholder(taskID: placeholder.id, url: cleaned, choice: choice)
        }
        activeJobs[placeholder.id] = job
        return placeholder.id
    }

    /// Enqueues already-resolved candidates (e.g., from the Add Download preview card).
    public func enqueueCandidates(_ candidates: [ResolvedMediaCandidate]) {
        for candidate in candidates {
            let record = DownloadTaskRecord(
                sourceURL: candidate.sourceURL,
                mediaURL: candidate.mediaURL,
                mediaKind: candidate.mediaKind,
                choice: .auto,
                title: candidate.title,
                author: candidate.author,
                statusID: candidate.statusID,
                thumbnailURL: candidate.thumbnailURL,
                isAnimatedGifMP4: candidate.isAnimatedGifMP4,
                isHLS: candidate.isHLS,
                suggestedExtension: candidate.suggestedExtension,
                status: .queued,
                backupMediaURLs: candidate.backupMediaURLs,
                httpHeaders: candidate.httpHeaders,
                requiresChunkedRange: candidate.requiresChunkedRange
            )
            tasks.insert(record, at: 0)
            saveQueue()
            scheduleIfCapacityAllows()
        }
    }

    public func cancel(taskID: UUID) {
        activeURLTasks.removeValue(forKey: taskID)?.cancel()
        activeJobs.removeValue(forKey: taskID)?.cancel()
        updateTask(id: taskID) { $0.status = .canceled }
        scheduleIfCapacityAllows()
    }

    public func retry(taskID: UUID) {
        guard let task = tasks.first(where: { $0.id == taskID }) else { return }
        if task.mediaURL != nil {
            updateTask(id: taskID) { $0.status = .queued }
            scheduleIfCapacityAllows()
        } else {
            updateTask(id: taskID) { $0.status = .resolving }
            let url = task.sourceURL
            let choice = task.choice
            let job = Task { [weak self] in
                guard let self else { return }
                await self.resolveAndStartPlaceholder(taskID: taskID, url: url, choice: choice)
            }
            activeJobs[taskID] = job
        }
    }

    public func remove(taskID: UUID) {
        activeURLTasks.removeValue(forKey: taskID)?.cancel()
        activeJobs.removeValue(forKey: taskID)?.cancel()
        tasks.removeAll { $0.id == taskID }
        saveQueue()
        scheduleIfCapacityAllows()
    }

    public func clearFinished() {
        tasks.removeAll { $0.status.isCompleted || $0.status.isCanceled }
        saveQueue()
    }

    // MARK: - Resolution & Scheduling

    private func resolveAndStartPlaceholder(taskID: UUID, url: String, choice: XMediaChoice) async {
        do {
            let candidates = try await resolveCandidates(url: url, choice: choice)
            guard !Task.isCancelled else { return }
            guard let first = candidates.first else {
                updateTask(id: taskID) { $0.status = .failed(message: "No downloadable media found.") }
                return
            }

            // Replace placeholder with the first candidate.
            updateTask(id: taskID) { task in
                task.mediaURL = first.mediaURL
                task.mediaKind = first.mediaKind
                task.title = first.title
                task.author = first.author
                task.statusID = first.statusID
                task.thumbnailURL = first.thumbnailURL
                task.isAnimatedGifMP4 = first.isAnimatedGifMP4
                task.isHLS = first.isHLS
                task.suggestedExtension = first.suggestedExtension
                task.backupMediaURLs = first.backupMediaURLs
                task.httpHeaders = first.httpHeaders
                task.requiresChunkedRange = first.requiresChunkedRange
                task.status = .queued
            }
            activeJobs.removeValue(forKey: taskID)

            // Queue any additional candidates (e.g., multi-photo X posts).
            if candidates.count > 1 {
                for extra in candidates.dropFirst() {
                    let record = DownloadTaskRecord(
                        sourceURL: extra.sourceURL,
                        mediaURL: extra.mediaURL,
                        mediaKind: extra.mediaKind,
                        choice: choice,
                        title: extra.title,
                        author: extra.author,
                        statusID: extra.statusID,
                        thumbnailURL: extra.thumbnailURL,
                        isAnimatedGifMP4: extra.isAnimatedGifMP4,
                        isHLS: extra.isHLS,
                        suggestedExtension: extra.suggestedExtension,
                        status: .queued,
                        backupMediaURLs: extra.backupMediaURLs,
                        httpHeaders: extra.httpHeaders,
                        requiresChunkedRange: extra.requiresChunkedRange
                    )
                    tasks.insert(record, at: 0)
                }
                saveQueue()
            }
            scheduleIfCapacityAllows()
        } catch is CancellationError {
            updateTask(id: taskID) { $0.status = .canceled }
            activeJobs.removeValue(forKey: taskID)
        } catch {
            updateTask(id: taskID) { $0.status = .failed(message: error.localizedDescription) }
            activeJobs.removeValue(forKey: taskID)
        }
    }

    private func resolveCandidates(url: String, choice: XMediaChoice) async throws -> [ResolvedMediaCandidate] {
        // 1. Public X/Twitter post cascade
        if XMediaResolver.isXStatusURL(url) {
            if let overrideKind = choice.targetMediaKind {
                return try await xResolver.resolve(url: url, kind: overrideKind)
            }
            return try await xResolver.resolveAll(url: url)
        }

        // 1b. Native Bilibili progressive MP4 resolver (with 8 MB Range chunked downloads)
        if BilibiliMediaResolver.isBilibiliURL(url) {
            return try await bilibiliResolver.resolve(url: url)
        }

        // 2. Direct HTTPS media URL or probe
        if let directKind = AutoMediaKind.classify(urlString: url) {
            let isHLS = url.lowercased().contains(".m3u8")
            let isTweetGif = url.lowercased().contains("video.twimg.com/tweet_video/") && url.lowercased().hasSuffix(".mp4")
            let name = URL(string: url)?.deletingPathExtension().lastPathComponent
            return [
                ResolvedMediaCandidate(
                    sourceURL: url,
                    mediaURL: url,
                    mediaKind: choice.targetMediaKind ?? directKind,
                    title: (name?.isEmpty == false ? name! : (URL(string: url)?.host ?? "Media")),
                    author: URL(string: url)?.host ?? "",
                    isAnimatedGifMP4: isTweetGif,
                    isHLS: isHLS
                )
            ]
        }

        if let probed = await mediaProbe.probe(urlString: url), probed.isDirectMedia {
            let name = URL(string: url)?.deletingPathExtension().lastPathComponent
            return [
                ResolvedMediaCandidate(
                    sourceURL: url,
                    mediaURL: url,
                    mediaKind: choice.targetMediaKind ?? probed.kind,
                    title: (name?.isEmpty == false ? name! : (URL(string: url)?.host ?? "Media")),
                    author: URL(string: url)?.host ?? "",
                    isAnimatedGifMP4: probed.isAnimatedGifMP4,
                    isHLS: probed.isHLS
                )
            ]
        }

        // 3. Optional remote yt-dlp/Cobalt server configured by user
        let remoteEndpoint = settingsStore.settings.remoteExtractorEndpoint.trimmingCharacters(in: .whitespacesAndNewlines)
        if !remoteEndpoint.isEmpty {
            if let remoteResults = try? await remoteExtractor.resolve(url: url, endpoint: remoteEndpoint, choice: choice),
               !remoteResults.isEmpty {
                return remoteResults
            }
        }

        // 4. Direct public webpage metadata extractor (`og:video`, `<video>`, `<audio>`, `og:image`)
        return try await webExtractor.extract(from: url, preferredChoice: choice)
    }

    private func scheduleIfCapacityAllows() {
        let running = tasks.filter {
            switch $0.status {
            case .downloading, .converting: true
            default: false
            }
        }.count
        let maxConcurrent = max(1, settingsStore.settings.maxConcurrentDownloads)
        guard running < maxConcurrent else { return }

        let queued = tasks.filter { $0.status == .queued }
        let slots = maxConcurrent - running
        for record in queued.prefix(slots) {
            guard activeJobs[record.id] == nil else { continue }
            let job = Task { [weak self] in
                guard let self else { return }
                await self.executeDownload(record: record)
            }
            activeJobs[record.id] = job
        }
    }

    private func executeDownload(record: DownloadTaskRecord) async {
        defer {
            activeURLTasks.removeValue(forKey: record.id)
            activeJobs.removeValue(forKey: record.id)
            scheduleIfCapacityAllows()
        }

        guard let mediaURLString = record.mediaURL,
              let mediaURL = URL(string: mediaURLString) else {
            updateTask(id: record.id) { $0.status = .failed(message: "Missing media URL.") }
            return
        }

        updateTask(id: record.id) {
            $0.status = .downloading(progress: 0, bytesWritten: 0, totalBytes: nil, bytesPerSecond: 0)
        }

        let stagingFile = HarborPaths.stagingDirectory.appendingPathComponent("\(UUID().uuidString).part")
        do {
            let finalTempURL: URL
            let finalExt: String
            if record.isHLS {
                let hlsTemp = HarborPaths.stagingDirectory.appendingPathComponent("\(UUID().uuidString).mp4")
                try await exportHLS(from: mediaURL, headers: record.httpHeaders, to: hlsTemp, taskID: record.id)
                finalTempURL = hlsTemp
                finalExt = "mp4"
            } else if record.requiresChunkedRange {
                let mirrorURLs = ([mediaURLString] + record.backupMediaURLs).compactMap { URL(string: $0) }
                finalTempURL = try await downloadChunkedWithProgress(
                    urls: mirrorURLs,
                    headers: record.httpHeaders,
                    to: stagingFile,
                    taskID: record.id
                )
                finalExt = record.suggestedExtension
            } else {
                finalTempURL = try await downloadWithProgress(
                    from: mediaURL,
                    headers: record.httpHeaders,
                    to: stagingFile,
                    taskID: record.id
                )
                finalExt = record.suggestedExtension
            }

            if Task.isCancelled {
                try? FileManager.default.removeItem(at: finalTempURL)
                updateTask(id: record.id) { $0.status = .canceled }
                return
            }

            var outputTempURL = finalTempURL
            var outputExt = finalExt
            var outputKind = record.mediaKind

            // Convert X looping MP4 GIF to true animated `.gif` when enabled.
            if record.isAnimatedGifMP4 && settingsStore.settings.convertXAnimatedGifToGif {
                updateTask(id: record.id) { $0.status = .converting(progress: 0) }
                // AVURLAsset requires a recognizable video container extension (not `.part`).
                let mp4InputURL: URL
                if finalTempURL.pathExtension.lowercased() == "mp4" {
                    mp4InputURL = finalTempURL
                } else {
                    let renamed = HarborPaths.stagingDirectory.appendingPathComponent("\(UUID().uuidString).mp4")
                    try? FileManager.default.removeItem(at: renamed)
                    try FileManager.default.moveItem(at: finalTempURL, to: renamed)
                    mp4InputURL = renamed
                }
                let gifTemp = HarborPaths.stagingDirectory.appendingPathComponent("\(UUID().uuidString).gif")
                do {
                    try await GifTranscoder.convertMP4ToGIF(sourceURL: mp4InputURL, destinationURL: gifTemp) { [weak self] pct in
                        Task { @MainActor [weak self] in
                            self?.updateTask(id: record.id) { $0.status = .converting(progress: pct) }
                        }
                    }
                    try? FileManager.default.removeItem(at: mp4InputURL)
                    outputTempURL = gifTemp
                    outputExt = "gif"
                    outputKind = .gif
                } catch {
                    // Graceful fallback: keep original MP4 if GIF conversion fails.
                    outputTempURL = mp4InputURL
                    outputExt = "mp4"
                }
            }

            let destination = FilenameAllocator.uniqueFileURL(
                in: HarborPaths.mediaDirectory,
                baseName: record.title,
                extension: outputExt
            )
            try FileManager.default.moveItem(at: outputTempURL, to: destination)

            let size = Int64((try? FileManager.default.attributesOfItem(atPath: destination.path)[.size] as? NSNumber)?.int64Value ?? 0)
            let metadata = await ThumbnailGenerator.inspectAndGenerateThumbnail(
                for: destination,
                kind: outputKind,
                thumbnailsDirectory: HarborPaths.thumbnailsDirectory
            )

            var savedToPhotos = false
            if settingsStore.settings.autoSaveToPhotos && outputKind != .audio {
                if (try? await PhotosLibraryExporter.save(fileURL: destination, kind: outputKind)) != nil {
                    savedToPhotos = true
                }
            }

            let libraryItem = LibraryMediaItem(
                fileName: destination.lastPathComponent,
                title: record.title,
                author: record.author,
                sourceURL: record.sourceURL,
                mediaKind: outputKind,
                fileSizeBytes: size,
                durationSeconds: metadata.durationSeconds,
                pixelWidth: metadata.pixelWidth,
                pixelHeight: metadata.pixelHeight,
                createdAt: Date(),
                thumbnailFileName: metadata.thumbnailFileName,
                savedToPhotos: savedToPhotos
            )
            libraryStore.add(libraryItem)

            updateTask(id: record.id) { task in
                task.mediaKind = outputKind
                task.status = .completed(fileName: destination.lastPathComponent, savedToPhotos: savedToPhotos)
                task.completedAt = Date()
                task.libraryItemID = libraryItem.id
            }
        } catch HarborError.canceled {
            try? FileManager.default.removeItem(at: stagingFile)
            updateTask(id: record.id) { $0.status = .canceled }
        } catch is CancellationError {
            try? FileManager.default.removeItem(at: stagingFile)
            updateTask(id: record.id) { $0.status = .canceled }
        } catch {
            try? FileManager.default.removeItem(at: stagingFile)
            updateTask(id: record.id) { $0.status = .failed(message: error.localizedDescription) }
        }
    }

    private func downloadChunkedWithProgress(
        urls: [URL],
        headers: [String: String],
        to destination: URL,
        taskID: UUID
    ) async throws -> URL {
        let chunkSize: Int64 = 8 * 1024 * 1024
        var lastError: Error?
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 180
        let chunkSession = URLSession(configuration: config)
        defer { chunkSession.finishTasksAndInvalidate() }

        for candidateURL in urls {
            try? FileManager.default.removeItem(at: destination)
            FileManager.default.createFile(atPath: destination.path, contents: nil)
            do {
                let handle = try FileHandle(forWritingTo: destination)
                defer { try? handle.close() }
                var offset: Int64 = 0
                var totalBytes: Int64?
                var lastSample = CFAbsoluteTimeGetCurrent()
                var lastBytes: Int64 = 0
                var smoothedSpeed: Double = 0

                while totalBytes == nil || offset < (totalBytes ?? 0) {
                    if Task.isCancelled { throw HarborError.canceled }
                    let end = totalBytes.map { min(offset + chunkSize - 1, $0 - 1) } ?? (offset + chunkSize - 1)
                    var request = URLRequest(url: candidateURL)
                    for (k, v) in headers { request.setValue(v, forHTTPHeaderField: k) }
                    request.setValue("bytes=\(offset)-\(end)", forHTTPHeaderField: "Range")

                    let (data, response) = try await chunkSession.data(for: request)
                    guard let http = response as? HTTPURLResponse else {
                        throw HarborError.networkFailure("Invalid chunked response.")
                    }
                    guard http.statusCode == 206 || http.statusCode == 200 else {
                        throw HarborError.invalidResponse(http.statusCode, candidateURL.host ?? "CDN")
                    }
                    if let contentRange = http.value(forHTTPHeaderField: "Content-Range"),
                       let totalStr = contentRange.split(separator: "/").last,
                       let parsedTotal = Int64(totalStr), parsedTotal > 0 {
                        totalBytes = parsedTotal
                    } else if http.statusCode == 200, http.expectedContentLength > 0 {
                        totalBytes = http.expectedContentLength
                    }
                    guard !data.isEmpty else {
                        throw HarborError.networkFailure("Received empty media chunk.")
                    }
                    try handle.write(contentsOf: data)
                    offset += Int64(data.count)
                    if http.statusCode == 200 && totalBytes == nil {
                        totalBytes = offset
                    }

                    let now = CFAbsoluteTimeGetCurrent()
                    let elapsed = now - lastSample
                    if elapsed >= 0.1 || offset == totalBytes {
                        let instant = elapsed > 0 ? Double(offset - lastBytes) / elapsed : 0
                        smoothedSpeed = smoothedSpeed == 0 ? instant : (smoothedSpeed * 0.6 + instant * 0.4)
                        lastSample = now
                        lastBytes = offset
                        let progress = totalBytes.map { min(max(Double(offset) / Double($0), 0), 1) } ?? 0
                        let writtenSnapshot = offset
                        let totalSnapshot = totalBytes
                        let speedSnapshot = smoothedSpeed
                        await MainActor.run {
                            self.updateTask(id: taskID) { task in
                                if case .downloading = task.status {
                                    task.status = .downloading(
                                        progress: progress,
                                        bytesWritten: writtenSnapshot,
                                        totalBytes: totalSnapshot,
                                        bytesPerSecond: speedSnapshot
                                    )
                                }
                            }
                        }
                    }
                }
                return destination
            } catch is CancellationError {
                try? FileManager.default.removeItem(at: destination)
                throw HarborError.canceled
            } catch HarborError.canceled {
                try? FileManager.default.removeItem(at: destination)
                throw HarborError.canceled
            } catch {
                lastError = error
                try? FileManager.default.removeItem(at: destination)
            }
        }
        throw lastError ?? HarborError.networkFailure("All Bilibili mirrors failed.")
    }

    private func downloadWithProgress(
        from url: URL,
        headers: [String: String] = [:],
        to destination: URL,
        taskID: UUID
    ) async throws -> URL {
        try await withCheckedThrowingContinuation { continuation in
            var request = URLRequest(url: url)
            for (k, v) in headers {
                request.setValue(v, forHTTPHeaderField: k)
            }
            let downloadTask = downloadSession.downloadTask(with: request)
            delegateBridge.register(
                taskID: downloadTask.taskIdentifier,
                destination: destination,
                onProgress: { [weak self] progress, written, total, speed in
                    Task { @MainActor [weak self] in
                        guard let self else { return }
                        self.updateTask(id: taskID) { task in
                            if case .downloading = task.status {
                                task.status = .downloading(
                                    progress: progress,
                                    bytesWritten: written,
                                    totalBytes: total,
                                    bytesPerSecond: speed
                                )
                            }
                        }
                    }
                },
                continuation: continuation
            )
            Task { @MainActor [weak self] in
                self?.activeURLTasks[taskID] = downloadTask
            }
            downloadTask.resume()
        }
    }

    private func exportHLS(
        from url: URL,
        headers: [String: String] = [:],
        to destination: URL,
        taskID: UUID
    ) async throws {
        let options: [String: Any] = headers.isEmpty ? [:] : ["AVURLAssetHTTPHeaderFieldsKey": headers]
        let asset = AVURLAsset(url: url, options: options)
        guard let exporter = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else {
            throw HarborError.transcodeFailed("HLS export session could not be created.")
        }
        try? FileManager.default.removeItem(at: destination)
        let pollTask = Task { @MainActor [weak self] in
            for await state in exporter.states(updateInterval: 0.2) {
                guard !Task.isCancelled else { break }
                if case .exporting(let progress) = state {
                    let pct = progress.fractionCompleted
                    self?.updateTask(id: taskID) { task in
                        if case .downloading = task.status {
                            task.status = .downloading(progress: pct, bytesWritten: 0, totalBytes: nil, bytesPerSecond: 0)
                        }
                    }
                }
            }
        }
        defer { pollTask.cancel() }
        try await exporter.export(to: destination, as: .mp4)
    }

    private func updateTask(id: UUID, mutate: (inout DownloadTaskRecord) -> Void) {
        guard let index = tasks.firstIndex(where: { $0.id == id }) else { return }
        mutate(&tasks[index])
        saveQueue()
    }

    private func loadQueue() {
        guard let data = try? Data(contentsOf: queueURL),
              var decoded = try? JSONDecoder().decode([DownloadTaskRecord].self, from: data) else {
            return
        }
        for idx in decoded.indices {
            if decoded[idx].status.isActive {
                decoded[idx].status = .canceled
            }
        }
        tasks = decoded
    }

    private func saveQueue() {
        try? FileManager.default.createDirectory(at: queueURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        if let data = try? JSONEncoder().encode(tasks) {
            try? data.write(to: queueURL, options: .atomic)
        }
    }

    private static func displayTitle(for urlString: String) -> String {
        if let id = XMediaResolver.statusID(from: urlString) {
            return "X Post \(id)"
        }
        if let url = URL(string: urlString) {
            let last = url.deletingPathExtension().lastPathComponent
            if !last.isEmpty && last != "/" {
                return last
            }
            return url.host ?? "Media Download"
        }
        return "Media Download"
    }
}

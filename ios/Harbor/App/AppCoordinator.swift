import Foundation
import HarborCore
import SwiftUI
import UIKit

public enum HarborTab: String, Hashable, CaseIterable, Identifiable, Sendable {
    case queue
    case library
    case settings
    case search

    public var id: String { rawValue }
}

/// Hoisted draft state so rotation (iPhone landscape) and iPad Split View resizing
/// never lose an uncommitted URL or X media override.
@MainActor
@Observable
public final class AddDownloadDraft {
    public var urlText: String = ""
    public var choice: XMediaChoice = .auto
    public var previewCandidates: [ResolvedMediaCandidate] = []
    public var isPreviewing: Bool = false
    public var previewError: String?

    public func reset() {
        urlText = ""
        choice = .auto
        previewCandidates = []
        isPreviewing = false
        previewError = nil
    }
}

/// Root `@Observable` coordinator managing services, tabs, clipboard detection, and deep links.
@MainActor
@Observable
public final class AppCoordinator {
    public static weak var shared: AppCoordinator?

    public let settingsStore: HarborSettingsStore
    public let libraryStore: MediaLibraryStore
    public let downloadEngine: MediaDownloadEngine
    public let draft = AddDownloadDraft()
    public let clipboardDeduplicator = ClipboardDeduplicator()

    public var selectedTab: HarborTab = .queue
    public var isAddSheetPresented: Bool = false
    public var detectedClipboardURL: Bool = false
    public var toastMessage: String?
    public var toastSystemImage: String = "checkmark.circle.fill"
    public var hapticsTick: Int = 0
    public var requestedLibraryItemID: UUID?

    private var toastDismissTask: Task<Void, Never>?

    public init() {
        let settings = HarborSettingsStore()
        let library = MediaLibraryStore()
        self.settingsStore = settings
        self.libraryStore = library
        self.downloadEngine = MediaDownloadEngine(libraryStore: library, settingsStore: settings)
        Self.shared = self
    }

    public func handleSceneBecameActive() {
        drainSharedInbox()
        checkClipboardPatternPrivately()
        libraryStore.reconcileWithDisk()
    }

    /// Uses iOS privacy-preserving `UIPasteboard.general.hasURLs` / pattern checks so opening the app
    /// NEVER triggers an intrusive "Harbor pasted from..." banner.
    public func checkClipboardPatternPrivately() {
        guard settingsStore.settings.autoClipboardEnabled else {
            detectedClipboardURL = false
            return
        }
        detectedClipboardURL = UIPasteboard.general.hasURLs
    }

    public func handlePastedText(_ rawText: String, autoStart: Bool = true) {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !clipboardDeduplicator.isOwnCopy(trimmed) else { return }

        if let link = AutoClipboardEngine.extractClipboardLink(from: trimmed) {
            if autoStart {
                if clipboardDeduplicator.accept(url: link.url) || !settingsStore.settings.autoClipboardEnabled {
                    enqueue(url: link.url, choice: .auto)
                } else {
                    enqueue(url: link.url, choice: .auto)
                }
                if link.shouldWriteBackCleaned {
                    copyWithoutSelfTrigger(link.url)
                }
            } else {
                draft.urlText = link.url
                draft.previewCandidates = []
                draft.previewError = nil
                isAddSheetPresented = true
            }
            detectedClipboardURL = false
        } else if let direct = URL(string: trimmed), direct.scheme?.lowercased() == "https" {
            if autoStart {
                enqueue(url: trimmed, choice: .auto)
            } else {
                draft.urlText = trimmed
                isAddSheetPresented = true
            }
            detectedClipboardURL = false
        } else {
            showToast("No valid HTTPS link found.", systemImage: "exclamationmark.triangle.fill")
        }
    }

    public func handleDeepLink(_ url: URL) {
        guard let parsed = SharedInboxStore.parseDeepLink(url) else { return }
        selectedTab = .queue
        if parsed.autoStart {
            enqueue(url: parsed.targetURL, choice: parsed.choice)
        } else {
            draft.urlText = parsed.targetURL
            draft.choice = parsed.choice
            draft.previewCandidates = []
            draft.previewError = nil
            isAddSheetPresented = true
        }
    }

    public func drainSharedInbox() {
        let items = SharedInboxStore.drainAll()
        guard !items.isEmpty else { return }
        selectedTab = .queue
        for item in items {
            downloadEngine.enqueueURL(item.url, choice: item.choice)
        }
        showToast("Added \(items.count) shared link(s) to queue.", systemImage: "arrow.down.circle.fill")
    }

    public func enqueue(url: String, choice: XMediaChoice) {
        let cleaned = url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return }
        selectedTab = .queue
        downloadEngine.enqueueURL(cleaned, choice: choice)
        hapticsTick &+= 1
        showToast("Added to download queue", systemImage: "arrow.down.circle.fill")
    }

    public func openAddSheet(prefillURL: String? = nil, choice: XMediaChoice = .auto) {
        if let prefillURL {
            draft.urlText = prefillURL
            draft.choice = choice
            draft.previewCandidates = []
            draft.previewError = nil
        }
        isAddSheetPresented = true
    }

    public func copyWithoutSelfTrigger(_ text: String) {
        clipboardDeduplicator.markOwnCopy(text)
        UIPasteboard.general.string = text
        showToast("Copied to clipboard", systemImage: "doc.on.doc.fill")
    }

    public func showToast(_ message: String, systemImage: String = "checkmark.circle.fill") {
        toastDismissTask?.cancel()
        withAnimation(HarborMotion.snappy) {
            toastMessage = message
            toastSystemImage = systemImage
        }
        toastDismissTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(2.4))
            guard !Task.isCancelled else { return }
            withAnimation(HarborMotion.smooth) {
                self?.toastMessage = nil
            }
        }
    }
}

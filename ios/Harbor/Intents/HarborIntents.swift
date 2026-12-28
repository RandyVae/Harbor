import AppIntents
import Foundation
import HarborCore

enum MediaChoiceAppEnum: String, AppEnum {
    case auto
    case video
    case image
    case gif

    static let typeDisplayRepresentation = TypeDisplayRepresentation(name: "Media Type")
    static let caseDisplayRepresentations: [MediaChoiceAppEnum: DisplayRepresentation] = [
        .auto: "Auto",
        .video: "Video",
        .image: "Images",
        .gif: "GIF",
    ]

    var coreChoice: XMediaChoice {
        switch self {
        case .auto: .auto
        case .video: .video
        case .image: .image
        case .gif: .gif
        }
    }
}

enum HarborTabAppEnum: String, AppEnum {
    case queue
    case library
    case settings
    case search

    static let typeDisplayRepresentation = TypeDisplayRepresentation(name: "Harbor Tab")
    static let caseDisplayRepresentations: [HarborTabAppEnum: DisplayRepresentation] = [
        .queue: "Queue",
        .library: "Library",
        .settings: "Settings",
        .search: "Search",
    ]

    var appTab: HarborTab {
        switch self {
        case .queue: .queue
        case .library: .library
        case .settings: .settings
        case .search: .search
        }
    }
}

struct DownloadMediaIntent: AppIntent {
    static let title: LocalizedStringResource = "Download Media with Harbor"
    static let description = IntentDescription("Adds a public X link or direct media URL to Harbor's download queue.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Link URL")
    var url: URL

    @Parameter(title: "Media Type", default: .auto)
    var mediaType: MediaChoiceAppEnum

    @MainActor
    func perform() async throws -> some IntentResult {
        if let coordinator = AppCoordinator.shared {
            coordinator.enqueue(url: url.absoluteString, choice: mediaType.coreChoice)
        } else {
            SharedInboxStore.enqueue(url: url.absoluteString, choice: mediaType.coreChoice)
        }
        return .result()
    }
}

struct OpenHarborTabIntent: AppIntent {
    static let title: LocalizedStringResource = "Open Harbor Section"
    static let description = IntentDescription("Opens Harbor directly to your Queue, Library, Settings, or Search tab.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Section", default: .queue)
    var tab: HarborTabAppEnum

    @MainActor
    func perform() async throws -> some IntentResult {
        AppCoordinator.shared?.selectedTab = tab.appTab
        return .result()
    }
}

struct HarborShortcutsProvider: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: DownloadMediaIntent(),
            phrases: [
                "Download media in \(.applicationName)",
                "Save a link with \(.applicationName)",
            ],
            shortTitle: "Download Media",
            systemImageName: "arrow.down.circle.fill"
        )
        AppShortcut(
            intent: OpenHarborTabIntent(),
            phrases: [
                "Open \(.applicationName) \(\.$tab)",
                "Show my \(.applicationName) \(\.$tab)",
            ],
            shortTitle: "Open Section",
            systemImageName: "rectangle.stack"
        )
    }
}

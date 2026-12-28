import SwiftUI
import HarborCore

@main
struct HarborApp: App {
    @State private var coordinator = AppCoordinator()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootTabView()
                .environment(coordinator)
                .environment(coordinator.downloadEngine)
                .environment(coordinator.libraryStore)
                .environment(coordinator.settingsStore)
                .preferredColorScheme(coordinator.settingsStore.settings.appearanceMode.colorScheme)
                .onOpenURL { url in
                    coordinator.handleDeepLink(url)
                }
                .onChange(of: scenePhase) { _, newPhase in
                    if newPhase == .active {
                        coordinator.handleSceneBecameActive()
                    }
                }
                .task {
                    coordinator.handleSceneBecameActive()
                }
        }
    }
}

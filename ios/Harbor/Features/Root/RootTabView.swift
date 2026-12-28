import SwiftUI
import HarborCore

/// Root iOS 27 navigation shell using native `.sidebarAdaptable` TabView:
/// - Floating Liquid Glass Tab Bar on iPhone with `.tabBarMinimizeBehavior(.onScrollDown)`
/// - Detached Liquid Glass Search orb via `Tab(role: .search)`
/// - Dynamic Liquid Glass floating sidebar on iPad
/// - Dynamic `.tabViewBottomAccessory` showing live download progress or clipboard quick-paste CTA
struct RootTabView: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var shouldShowAccessory: Bool {
        engine.activeCount > 0 || (coordinator.detectedClipboardURL && coordinator.selectedTab == .queue)
    }

    var body: some View {
        @Bindable var bindableCoordinator = coordinator

        TabView(selection: $bindableCoordinator.selectedTab) {
            Tab("Queue", systemImage: "arrow.down.circle", value: HarborTab.queue) {
                QueueView()
            }
            .badge(engine.activeCount)

            Tab("Library", systemImage: "rectangle.stack", value: HarborTab.library) {
                LibraryView()
            }

            Tab("Settings", systemImage: "gearshape", value: HarborTab.settings) {
                SettingsView()
            }

            Tab(value: HarborTab.search, role: .search) {
                SearchTabView()
            }
        }
        .tabViewStyle(.sidebarAdaptable)
        .tabBarMinimizeBehavior(.onScrollDown)
        .tabViewBottomAccessory(isEnabled: shouldShowAccessory) {
            HarborBottomAccessory()
        }
        .tint(HarborTheme.accent(for: colorScheme, highContrast: coordinator.settingsStore.settings.highContrastSurfaces))
        .sheet(isPresented: $bindableCoordinator.isAddSheetPresented) {
            AddDownloadSheet()
        }
        .overlay(alignment: .top) {
            if let message = coordinator.toastMessage {
                HarborToastBanner(message: message, systemImage: coordinator.toastSystemImage)
                    .padding(.top, 8)
                    .padding(.horizontal, 16)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .zIndex(100)
            }
        }
        .sensoryFeedback(.impact(weight: .light), trigger: coordinator.hapticsTick) { _, _ in
            coordinator.settingsStore.settings.hapticsEnabled
        }
        .animation(HarborMotion.preferred(HarborMotion.snappy, reduceMotion: reduceMotion), value: shouldShowAccessory)
    }
}

/// Adaptive iOS 27 `tabViewBottomAccessory` capsule reacting to `.inline` (minimized on scroll)
/// vs `.expanded` placement.
private struct HarborBottomAccessory: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(\.tabViewBottomAccessoryPlacement) private var placement
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if let active = engine.primaryActiveTask {
            activeDownloadAccessory(task: active)
        } else if coordinator.detectedClipboardURL {
            clipboardDetectedAccessory
        }
    }

    private func activeDownloadAccessory(task: DownloadTaskRecord) -> some View {
        Button {
            coordinator.selectedTab = .queue
        } label: {
            HStack(spacing: 10) {
                ZStack {
                    Circle()
                        .stroke(Color.primary.opacity(0.14), lineWidth: 2.5)
                    Circle()
                        .trim(from: 0, to: max(0.06, task.status.progressValue))
                        .stroke(
                            HarborTheme.accent(for: colorScheme),
                            style: StrokeStyle(lineWidth: 2.5, lineCap: .round)
                        )
                        .rotationEffect(.degrees(-90))
                        .animation(.linear(duration: 0.2), value: task.status.progressValue)
                }
                .frame(width: 20, height: 20)

                VStack(alignment: .leading, spacing: 1) {
                    Text(task.title)
                        .font(.caption.weight(.semibold))
                        .lineLimit(1)
                    if placement != .inline {
                        Text(statusSubtitle(for: task))
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                            .lineLimit(1)
                    }
                }

                Spacer(minLength: 4)

                Text("\(Int((task.status.progressValue * 100).rounded()))%")
                    .font(.caption.weight(.bold).monospacedDigit())
                    .foregroundStyle(HarborTheme.accent(for: colorScheme))
                    .contentTransition(.numericText())
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
        }
        .buttonStyle(.plain)
    }

    private var clipboardDetectedAccessory: some View {
        HStack(spacing: 10) {
            Image(systemName: "link.badge.plus")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(HarborTheme.accent(for: colorScheme))

            Text("Link ready on clipboard")
                .font(.caption.weight(.semibold))
                .lineLimit(1)

            Spacer(minLength: 4)

            if placement != .inline {
                PasteButton(payloadType: String.self) { strings in
                    if let first = strings.first {
                        Task { @MainActor in
                            coordinator.handlePastedText(first, autoStart: true)
                        }
                    }
                }
                .labelStyle(.titleOnly)
                .buttonBorderShape(.capsule)
                .controlSize(.mini)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
    }

    private func statusSubtitle(for task: DownloadTaskRecord) -> String {
        switch task.status {
        case .queued:
            return String(localized: "Queued")
        case .resolving:
            return String(localized: "Resolving media…")
        case .downloading(_, let written, let total, let speed):
            let writtenStr = ByteCountFormatter.string(fromByteCount: written, countStyle: .file)
            let speedStr = speed > 0 ? "\(ByteCountFormatter.string(fromByteCount: Int64(speed), countStyle: .file))/s" : ""
            if let total {
                let totalStr = ByteCountFormatter.string(fromByteCount: total, countStyle: .file)
                return speedStr.isEmpty ? "\(writtenStr) / \(totalStr)" : "\(writtenStr) / \(totalStr) · \(speedStr)"
            }
            return speedStr.isEmpty ? writtenStr : "\(writtenStr) · \(speedStr)"
        case .converting(let pct):
            return String(localized: "Converting GIF \(Int((pct * 100).rounded()))%")
        case .completed, .canceled, .failed:
            return ""
        }
    }
}

/// Floating Liquid Glass toast banner for non-blocking feedback.
struct HarborToastBanner: View {
    let message: String
    let systemImage: String
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: systemImage)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(HarborTheme.accent(for: colorScheme))
                .symbolEffect(.bounce, value: message)
            Text(LocalizedStringKey(message))
                .font(.subheadline.weight(.medium))
                .lineLimit(2)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .glassEffect(.regular, in: .capsule)
        .allowsHitTesting(false)
    }
}

import SwiftUI
import HarborCore

struct QueueView: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var selectedFilter: QueueFilter = .all

    private var filteredTasks: [DownloadTaskRecord] {
        engine.tasks.filter { $0.status.matches(filter: selectedFilter) }
    }

    var body: some View {
        NavigationStack {
            ZStack {
                HarborAmbientBackdrop()

                ScrollView {
                    LazyVStack(spacing: 14) {
                        ClipboardAutomationCard()
                            .padding(.horizontal, HarborTheme.horizontalPadding)

                        GlassPillFilterBar(
                            items: QueueFilter.allCases,
                            selection: $selectedFilter,
                            title: { $0.localizedTitleKey },
                            count: { filter in
                                let n = engine.tasks.filter { $0.status.matches(filter: filter) }.count
                                return filter == .all ? nil : (n > 0 ? n : nil)
                            }
                        )

                        if filteredTasks.isEmpty {
                            queueEmptyState
                                .padding(.top, 28)
                                .padding(.horizontal, HarborTheme.horizontalPadding)
                        } else {
                            LazyVStack(spacing: 12) {
                                ForEach(filteredTasks) { task in
                                    DownloadTaskRow(task: task)
                                        .transition(
                                            .asymmetric(
                                                insertion: .move(edge: .top).combined(with: .opacity),
                                                removal: .scale(scale: 0.96).combined(with: .opacity)
                                            )
                                        )
                                }
                            }
                            .padding(.horizontal, HarborTheme.horizontalPadding)
                        }
                    }
                    .padding(.top, 8)
                    .padding(.bottom, 120)
                }
                .scrollEdgeEffectStyle(.soft, for: .all)
            }
            .navigationTitle("Harbor")
            .navigationBarTitleDisplayMode(.large)
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    if engine.tasks.contains(where: { $0.status.isCompleted || $0.status.isCanceled }) {
                        Button {
                            withAnimation(HarborMotion.preferred(HarborMotion.smooth, reduceMotion: reduceMotion)) {
                                engine.clearFinished()
                            }
                        } label: {
                            Image(systemName: "trash")
                        }
                        .accessibilityLabel("Clear finished tasks")
                    }

                    Button {
                        coordinator.openAddSheet()
                    } label: {
                        Image(systemName: "plus")
                            .fontWeight(.semibold)
                    }
                    .accessibilityLabel("Add a link")
                }
            }
            .animation(HarborMotion.preferred(HarborMotion.smooth, reduceMotion: reduceMotion), value: filteredTasks.map(\.id))
        }
    }

    private var queueEmptyState: some View {
        VStack(spacing: 18) {
            Image("HarborBrandMark")
                .resizable()
                .scaledToFit()
                .frame(width: 96, height: 96)
                .shadow(color: HarborTheme.accent(for: colorScheme).opacity(0.18), radius: 18, y: 8)
                .accessibilityHidden(true)

            VStack(spacing: 6) {
                Text(selectedFilter == .all ? "Ready for Downloads" : "Nothing Here")
                    .font(.title3.weight(.semibold))
                Text(
                    selectedFilter == .all
                        ? "Paste a public X link, direct video, photo, audio, or GIF to start downloading."
                        : "Tasks matching this filter will appear here."
                )
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 320)
            }

            if selectedFilter == .all {
                GlassEffectContainer(spacing: 12) {
                    HStack(spacing: 12) {
                        Button {
                            coordinator.openAddSheet()
                        } label: {
                            Label("Add a Link", systemImage: "plus")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(HarborTheme.onAccent(for: colorScheme))
                                .padding(.horizontal, 6)
                        }
                        .buttonStyle(.glassProminent)
                        .controlSize(.large)

                        PasteButton(payloadType: String.self) { strings in
                            if let first = strings.first {
                                Task { @MainActor in
                                    coordinator.handlePastedText(first, autoStart: true)
                                }
                            }
                        }
                        .buttonBorderShape(.capsule)
                        .controlSize(.large)
                    }
                }
                .padding(.top, 4)
            }
        }
        .padding(.vertical, 32)
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity)
        .background(
            HarborTheme.cardSurface(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
            in: RoundedRectangle(cornerRadius: HarborTheme.cardCornerRadius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: HarborTheme.cardCornerRadius, style: .continuous)
                .strokeBorder(HarborTheme.cardBorder(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces))
        )
    }
}

/// Privacy-first clipboard automation card matching Android Harbor's visual rhythm.
/// Uses Apple's native `PasteButton` so pasting triggers zero intrusive system permission prompts.
private struct ClipboardAutomationCard: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        @Bindable var bindableSettings = settingsStore

        HStack(spacing: 14) {
            ZStack {
                Circle()
                    .fill(HarborTheme.accentSoft(for: colorScheme))
                Image(systemName: coordinator.detectedClipboardURL ? "link.badge.plus" : "doc.on.clipboard")
                    .font(.headline)
                    .foregroundStyle(HarborTheme.accent(for: colorScheme))
                    .symbolEffect(.pulse, isActive: coordinator.detectedClipboardURL)
            }
            .frame(width: 44, height: 44)

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text("Clipboard Capture")
                        .font(.subheadline.weight(.semibold))
                    if coordinator.detectedClipboardURL {
                        Text("Ready")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(HarborTheme.accent(for: colorScheme))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(HarborTheme.accentSoft(for: colorScheme), in: .capsule)
                    }
                }

                Text(
                    coordinator.detectedClipboardURL
                        ? "Link detected. Tap Paste to download immediately."
                        : "Cleanly strips X tracking parameters on paste."
                )
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(2)
            }

            Spacer(minLength: 4)

            VStack(alignment: .trailing, spacing: 8) {
                Toggle("Auto", isOn: $bindableSettings.settings.autoClipboardEnabled)
                    .labelsHidden()
                    .tint(HarborTheme.accent(for: colorScheme))
                    .accessibilityLabel("Auto-detect clipboard URLs")

                PasteButton(payloadType: String.self) { strings in
                    if let first = strings.first {
                        Task { @MainActor in
                            coordinator.handlePastedText(first, autoStart: true)
                        }
                    }
                }
                .labelStyle(.titleOnly)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
            }
        }
        .padding(16)
        .background(
            HarborTheme.cardSurface(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
            in: RoundedRectangle(cornerRadius: HarborTheme.cardCornerRadius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: HarborTheme.cardCornerRadius, style: .continuous)
                .strokeBorder(
                    coordinator.detectedClipboardURL
                        ? HarborTheme.accent(for: colorScheme).opacity(0.42)
                        : HarborTheme.cardBorder(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
                    lineWidth: coordinator.detectedClipboardURL ? 1.5 : 1
                )
        )
    }
}

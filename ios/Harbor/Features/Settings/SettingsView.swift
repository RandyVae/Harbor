import SwiftUI
import HarborCore

struct SettingsView: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(\.colorScheme) private var colorScheme

    @State private var cacheBytes: Int64 = 0
    @State private var isCheckingUpdate: Bool = false
    @State private var updateStatusText: String?
    @State private var availableReleaseURL: URL?
    @State private var isTestingRemote: Bool = false
    @State private var remoteStatusText: String?

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "2.1.3"
    }

    private var buildNumber: String {
        Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "21301"
    }

    var body: some View {
        @Bindable var bindableSettings = settingsStore

        NavigationStack {
            ZStack {
                HarborAmbientBackdrop()

                Form {
                    Section {
                        Toggle(isOn: $bindableSettings.settings.autoClipboardEnabled) {
                            Label("Auto-Detect Clipboard Links", systemImage: "doc.on.clipboard")
                        }
                        Toggle(isOn: $bindableSettings.settings.stripTrackingParameters) {
                            Label("Strip X Tracking Parameters", systemImage: "link.badge.plus")
                        }
                    } header: {
                        Text("Clipboard & Privacy")
                    } footer: {
                        Text("Harbor uses iOS privacy-preserving URL availability checks so opening the app never triggers intrusive paste banners.")
                    }

                    Section("Media & Photos") {
                        Toggle(isOn: $bindableSettings.settings.autoSaveToPhotos) {
                            Label("Auto-Save to Photos", systemImage: "photo.badge.arrow.down")
                        }
                        Toggle(isOn: $bindableSettings.settings.convertXAnimatedGifToGif) {
                            Label("Convert X Loops to GIF", systemImage: "sparkles.rectangle.stack")
                        }
                        Stepper(value: $bindableSettings.settings.maxConcurrentDownloads, in: 1...6) {
                            LabeledContent("Concurrent Downloads") {
                                Text("\(settingsStore.settings.maxConcurrentDownloads)")
                                    .monospacedDigit()
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }

                    Section {
                        TextField("https://your-cobalt-or-ytdlp.example", text: $bindableSettings.settings.remoteExtractorEndpoint)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)

                        Button {
                            Task { await testRemoteEndpoint() }
                        } label: {
                            HStack {
                                Label("Test Connection", systemImage: "network")
                                Spacer()
                                if isTestingRemote {
                                    ProgressView().controlSize(.small)
                                }
                            }
                        }
                        .disabled(settingsStore.settings.remoteExtractorEndpoint.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isTestingRemote)

                        if let remoteStatusText {
                            Text(remoteStatusText)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } header: {
                        Text("Remote Extractor (Optional)")
                    } footer: {
                        Text("Public X posts, direct media, and HTML5/HLS streams work natively on-device. Configure an HTTPS Cobalt or custom yt-dlp JSON server for additional sites.")
                    }

                    Section("Appearance & Feedback") {
                        Picker("Theme", selection: $bindableSettings.settings.appearanceMode) {
                            ForEach(AppAppearanceMode.allCases) { mode in
                                Text(mode.localizedTitleKey).tag(mode)
                            }
                        }
                        Toggle(isOn: $bindableSettings.settings.highContrastSurfaces) {
                            Label("High Contrast Surfaces", systemImage: "circle.lefthalf.filled.righthalf.striped.horizontal")
                        }
                        Toggle(isOn: $bindableSettings.settings.hapticsEnabled) {
                            Label("Haptic Feedback", systemImage: "hand.tap")
                        }
                    }

                    Section("Storage") {
                        LabeledContent("Saved Media") {
                            Text(ByteCountFormatter.string(fromByteCount: libraryStore.totalStorageBytes, countStyle: .file))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                        }
                        LabeledContent("Temporary Cache") {
                            Text(ByteCountFormatter.string(fromByteCount: cacheBytes, countStyle: .file))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                        }
                        Button {
                            libraryStore.clearTemporaryCache()
                            cacheBytes = libraryStore.cacheDirectorySizeBytes()
                            coordinator.showToast("Temporary cache cleared", systemImage: "checkmark.circle.fill")
                        } label: {
                            Label("Clear Temporary Cache", systemImage: "broom")
                        }
                    }

                    Section("About Harbor") {
                        HStack(spacing: 14) {
                            Image("HarborBrandMark")
                                .resizable()
                                .scaledToFit()
                                .frame(width: 48, height: 48)
                                .background(HarborTheme.accentSoft(for: colorScheme), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Harbor for iOS")
                                    .font(.headline)
                                Text("Version \(appVersion) (\(buildNumber)) · iOS 27 SDK")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 4)

                        Button {
                            Task { await checkUpdates() }
                        } label: {
                            HStack {
                                Label("Check for Updates", systemImage: "arrow.triangle.2.circlepath")
                                Spacer()
                                if isCheckingUpdate {
                                    ProgressView().controlSize(.small)
                                }
                            }
                        }
                        .disabled(isCheckingUpdate)

                        if let updateStatusText {
                            HStack {
                                Text(updateStatusText)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                Spacer()
                                if let availableReleaseURL {
                                    Link("Open", destination: availableReleaseURL)
                                        .font(.caption.weight(.semibold))
                                }
                            }
                        }

                        Link(destination: URL(string: "https://github.com/RandyVae/Harbor")!) {
                            Label("Source Code on GitHub", systemImage: "chevron.left.forwardslash.chevron.right")
                        }

                        LabeledContent("License", value: "GPL-3.0")
                        LabeledContent("Origin", value: "Derived from Seal")
                    }
                }
                .scrollContentBackground(.hidden)
                .scrollEdgeEffectStyle(.soft, for: .all)
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.large)
            .onAppear {
                cacheBytes = libraryStore.cacheDirectorySizeBytes()
            }
        }
    }

    private func testRemoteEndpoint() async {
        isTestingRemote = true
        defer { isTestingRemote = false }
        do {
            let msg = try await RemoteExtractorEngine.shared.testConnection(endpoint: settingsStore.settings.remoteExtractorEndpoint)
            remoteStatusText = msg
        } catch {
            remoteStatusText = error.localizedDescription
        }
    }

    private func checkUpdates() async {
        isCheckingUpdate = true
        availableReleaseURL = nil
        defer { isCheckingUpdate = false }
        do {
            let result = try await GitHubReleaseChecker.shared.checkForUpdate(currentVersion: appVersion)
            switch result {
            case .upToDate(let current):
                updateStatusText = "Harbor \(current) is up to date."
            case .updateAvailable(let latest, let releaseURL, _):
                updateStatusText = "Version \(latest) is available on GitHub."
                availableReleaseURL = URL(string: releaseURL)
            }
        } catch {
            updateStatusText = error.localizedDescription
        }
    }
}

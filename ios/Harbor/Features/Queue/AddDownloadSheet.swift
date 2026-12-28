import SwiftUI
import HarborCore

/// Bottom sheet for adding, inspecting, and overriding a download URL.
/// Draft state lives on `AppCoordinator.draft` so rotation never loses input.
struct AddDownloadSheet: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var choiceNamespace

    private var sourceKind: LinkSourceKind {
        let trimmed = coordinator.draft.urlText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return .invalid }
        return AutoMediaKind.detectSourceKind(urlString: trimmed)
    }

    private var canStart: Bool {
        sourceKind != .invalid
    }

    var body: some View {
        @Bindable var draft = coordinator.draft
        let accent = HarborTheme.accent(for: colorScheme)

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    urlInputSection(draft: draft, accent: accent)

                    mediaTypeSelector(draft: draft, accent: accent)

                    previewSection(draft: draft, accent: accent)

                    primaryActions(draft: draft, accent: accent)
                }
                .padding(.horizontal, 18)
                .padding(.top, 16)
                .padding(.bottom, 24)
            }
            .background { HarborAmbientBackdrop() }
            .scrollEdgeEffectStyle(.soft, for: .all)
            .navigationTitle("Add Download")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Download") {
                        startDownload()
                    }
                    .fontWeight(.semibold)
                    .disabled(!canStart)
                }
            }
        }
        .presentationDetents([.fraction(0.64), .large])
        .presentationDragIndicator(.visible)
        .presentationBackgroundInteraction(.disabled)
    }

    private func urlInputSection(draft: AddDownloadDraft, accent: Color) -> some View {
        @Bindable var bindableDraft = draft
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Media URL")
                    .font(.subheadline.weight(.semibold))
                Spacer()
                if !draft.urlText.isEmpty {
                    Label(sourceKind.localizedLabelKey, systemImage: sourceKind.systemImage)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(sourceKind == .invalid ? .red : accent)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(
                            (sourceKind == .invalid ? Color.red : accent).opacity(0.12),
                            in: .capsule
                        )
                        .transition(.scale(scale: 0.9).combined(with: .opacity))
                }
            }

            HStack(spacing: 10) {
                TextField("https://x.com/user/status/...", text: $bindableDraft.urlText, axis: .vertical)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                    .lineLimit(1...4)
                    .font(.body)
                    .onChange(of: draft.urlText) { _, _ in
                        draft.previewCandidates = []
                        draft.previewError = nil
                    }

                if !draft.urlText.isEmpty {
                    Button {
                        draft.urlText = ""
                        draft.previewCandidates = []
                        draft.previewError = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Clear URL")
                }
            }
            .padding(14)
            .background(HarborTheme.cardSurface(for: colorScheme), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(HarborTheme.cardBorder(for: colorScheme))
            )

            HStack(spacing: 10) {
                PasteButton(payloadType: String.self) { strings in
                    if let first = strings.first {
                        Task { @MainActor in
                            if let link = AutoClipboardEngine.extractClipboardLink(from: first) {
                                draft.urlText = link.url
                            } else {
                                draft.urlText = first.trimmingCharacters(in: .whitespacesAndNewlines)
                            }
                            draft.previewCandidates = []
                            draft.previewError = nil
                        }
                    }
                }
                .buttonBorderShape(.capsule)
                .controlSize(.small)

                if canStart {
                    Button {
                        Task { await loadPreview() }
                    } label: {
                        if draft.isPreviewing {
                            ProgressView()
                                .controlSize(.small)
                        } else {
                            Label("Inspect Media", systemImage: "sparkle.magnifyingglass")
                                .font(.caption.weight(.semibold))
                        }
                    }
                    .buttonStyle(.glass)
                    .controlSize(.small)
                    .disabled(draft.isPreviewing)
                }

                Spacer()
            }
        }
    }

    private func mediaTypeSelector(draft: AddDownloadDraft, accent: Color) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Media Type")
                .font(.subheadline.weight(.semibold))

            GlassEffectContainer(spacing: 8) {
                HStack(spacing: 8) {
                    ForEach(XMediaChoice.allCases) { option in
                        let isSelected = draft.choice == option
                        Button {
                            withAnimation(HarborMotion.preferred(HarborMotion.morph, reduceMotion: reduceMotion)) {
                                draft.choice = option
                                draft.previewCandidates = []
                                draft.previewError = nil
                            }
                        } label: {
                            VStack(spacing: 4) {
                                Image(systemName: option.systemImage)
                                    .font(.subheadline.weight(.semibold))
                                    .symbolVariant(isSelected ? .fill : .none)
                                Text(option.localizedTitleKey)
                                    .font(.caption.weight(isSelected ? .semibold : .medium))
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .foregroundStyle(isSelected ? HarborTheme.onAccent(for: colorScheme) : Color.primary)
                            .glassEffect(
                                isSelected ? .regular.tint(accent).interactive() : .regular.interactive(),
                                in: .rect(cornerRadius: 16)
                            )
                            .glassEffectID(isSelected ? "selected-choice" : "choice-\(option.rawValue)", in: choiceNamespace)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func previewSection(draft: AddDownloadDraft, accent: Color) -> some View {
        if let error = draft.previewError {
            HStack(spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(.red)
                Text(error)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.red.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        } else if !draft.previewCandidates.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text("Detected \(draft.previewCandidates.count) Item(s)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(accent)

                ForEach(draft.previewCandidates) { candidate in
                    HStack(spacing: 12) {
                        ZStack {
                            HarborTheme.accentSoft(for: colorScheme)
                            if let thumb = candidate.thumbnailURL, let url = URL(string: thumb) {
                                AsyncImage(url: url) { phase in
                                    if case .success(let image) = phase {
                                        image.resizable().scaledToFill()
                                    } else {
                                        Image(systemName: candidate.mediaKind.systemImage)
                                            .foregroundStyle(accent)
                                    }
                                }
                            } else {
                                Image(systemName: candidate.mediaKind.systemImage)
                                    .foregroundStyle(accent)
                            }
                        }
                        .frame(width: 52, height: 52)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                        VStack(alignment: .leading, spacing: 3) {
                            Text(candidate.title)
                                .font(.caption.weight(.semibold))
                                .lineLimit(2)
                            HStack(spacing: 6) {
                                MediaKindBadge(kind: candidate.mediaKind)
                                if !candidate.author.isEmpty {
                                    Text(candidate.author)
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                            }
                        }
                        Spacer()
                    }
                    .padding(10)
                    .background(HarborTheme.cardSurface(for: colorScheme), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(HarborTheme.cardBorder(for: colorScheme))
                    )
                }
            }
            .transition(.opacity.combined(with: .move(edge: .bottom)))
        }
    }

    private func primaryActions(draft: AddDownloadDraft, accent: Color) -> some View {
        Button {
            startDownload()
        } label: {
            Label(
                draft.previewCandidates.isEmpty ? "Start Download" : "Download \(draft.previewCandidates.count) Item(s)",
                systemImage: "arrow.down.circle.fill"
            )
            .font(.headline)
            .foregroundStyle(HarborTheme.onAccent(for: colorScheme))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
        }
        .buttonStyle(.glassProminent)
        .tint(accent)
        .controlSize(.large)
        .disabled(!canStart)
        .padding(.top, 4)
    }

    private func loadPreview() async {
        let draft = coordinator.draft
        draft.isPreviewing = true
        draft.previewError = nil
        do {
            let candidates = try await engine.preview(url: draft.urlText, choice: draft.choice)
            withAnimation(HarborMotion.smooth) {
                draft.previewCandidates = candidates
            }
        } catch {
            draft.previewError = error.localizedDescription
        }
        draft.isPreviewing = false
    }

    private func startDownload() {
        let draft = coordinator.draft
        if !draft.previewCandidates.isEmpty {
            engine.enqueueCandidates(draft.previewCandidates)
            coordinator.selectedTab = .queue
            coordinator.hapticsTick &+= 1
            coordinator.showToast("Added \(draft.previewCandidates.count) item(s) to queue", systemImage: "arrow.down.circle.fill")
        } else {
            coordinator.enqueue(url: draft.urlText, choice: draft.choice)
        }
        draft.reset()
        dismiss()
    }
}

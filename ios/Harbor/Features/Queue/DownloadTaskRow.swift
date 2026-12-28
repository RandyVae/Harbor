import SwiftUI
import HarborCore

struct DownloadTaskRow: View {
    let task: DownloadTaskRecord

    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let accent = HarborTheme.accent(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces)
        let cardRadius = HarborTheme.cardCornerRadius

        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                thumbnailView

                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .center, spacing: 6) {
                        MediaKindBadge(kind: task.mediaKind)

                        if !task.author.isEmpty {
                            Text(task.author)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }

                        Spacer(minLength: 0)

                        statusIcon(accent: accent)
                    }

                    Text(task.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)

                    statusLine(accent: accent)
                }
            }

            if task.status.isActive {
                progressBar(accent: accent)
            }

            actionBar(accent: accent)
        }
        .padding(14)
        .background(
            HarborTheme.cardSurface(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
            in: RoundedRectangle(cornerRadius: cardRadius, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: cardRadius, style: .continuous)
                .strokeBorder(HarborTheme.cardBorder(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces))
        )
        .contextMenu {
            Button {
                coordinator.copyWithoutSelfTrigger(task.sourceURL)
            } label: {
                Label("Copy Link", systemImage: "doc.on.doc")
            }

            if task.status.isActive {
                Button(role: .destructive) {
                    engine.cancel(taskID: task.id)
                } label: {
                    Label("Cancel", systemImage: "xmark.circle")
                }
            } else if task.status.isFailed || task.status.isCanceled {
                Button {
                    engine.retry(taskID: task.id)
                } label: {
                    Label("Retry", systemImage: "arrow.clockwise")
                }
            }

            if case .completed = task.status, let itemID = task.libraryItemID {
                Button {
                    coordinator.requestedLibraryItemID = itemID
                    coordinator.selectedTab = .library
                } label: {
                    Label("View in Library", systemImage: "rectangle.stack")
                }
            }

            Divider()

            Button(role: .destructive) {
                engine.remove(taskID: task.id)
            } label: {
                Label("Remove Task", systemImage: "trash")
            }
        }
    }

    @ViewBuilder
    private var thumbnailView: some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        ZStack {
            HarborTheme.accentSoft(for: colorScheme)
            if let thumbString = task.thumbnailURL, let url = URL(string: thumbString) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image
                            .resizable()
                            .scaledToFill()
                    default:
                        Image(systemName: task.mediaKind.systemImage)
                            .font(.title3)
                            .foregroundStyle(HarborTheme.accent(for: colorScheme))
                    }
                }
            } else {
                Image(systemName: task.mediaKind.systemImage)
                    .font(.title3)
                    .foregroundStyle(HarborTheme.accent(for: colorScheme))
            }
        }
        .frame(width: 68, height: 68)
        .clipShape(shape)
        .overlay(shape.strokeBorder(HarborTheme.cardBorder(for: colorScheme)))
    }

    @ViewBuilder
    private func statusIcon(accent: Color) -> some View {
        switch task.status {
        case .queued, .resolving:
            ProgressView()
                .controlSize(.mini)
        case .downloading, .converting:
            Image(systemName: "arrow.down.circle.fill")
                .foregroundStyle(accent)
                .symbolEffect(.pulse)
        case .completed:
            Image(systemName: "checkmark.circle.fill")
                .foregroundStyle(accent)
                .symbolEffect(.bounce, value: task.completedAt)
        case .canceled:
            Image(systemName: "stop.circle.fill")
                .foregroundStyle(.secondary)
        case .failed:
            Image(systemName: "exclamationmark.triangle.fill")
                .foregroundStyle(.red)
        }
    }

    @ViewBuilder
    private func statusLine(accent: Color) -> some View {
        switch task.status {
        case .queued:
            Text("Waiting in queue…")
                .font(.caption)
                .foregroundStyle(.secondary)
        case .resolving:
            Text("Resolving media metadata…")
                .font(.caption)
                .foregroundStyle(.secondary)
        case .downloading(let progress, let written, let total, let speed):
            HStack(spacing: 6) {
                Text("\(Int((progress * 100).rounded()))%")
                    .font(.caption.weight(.bold).monospacedDigit())
                    .foregroundStyle(accent)
                    .contentTransition(.numericText())
                Text(sizeSummary(written: written, total: total, speed: speed))
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
                    .contentTransition(.numericText())
                    .lineLimit(1)
            }
        case .converting(let progress):
            Text("Converting animated GIF · \(Int((progress * 100).rounded()))%")
                .font(.caption.monospacedDigit())
                .foregroundStyle(accent)
                .contentTransition(.numericText())
        case .completed(let fileName, let savedToPhotos):
            HStack(spacing: 6) {
                Text(fileName)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .truncationMode(.middle)
                if savedToPhotos {
                    Image(systemName: "photo.badge.checkmark")
                        .font(.caption2)
                        .foregroundStyle(accent)
                }
            }
        case .canceled:
            Text("Canceled")
                .font(.caption)
                .foregroundStyle(.secondary)
        case .failed(let message):
            Text(message)
                .font(.caption)
                .foregroundStyle(.red)
                .lineLimit(2)
        }
    }

    private func progressBar(accent: Color) -> some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(Color.primary.opacity(0.08))
                Capsule()
                    .fill(accent)
                    .frame(width: max(8, geo.size.width * task.status.progressValue))
                    .animation(.linear(duration: 0.18), value: task.status.progressValue)
            }
        }
        .frame(height: 5)
    }

    private func actionBar(accent: Color) -> some View {
        GlassEffectContainer(spacing: 8) {
            HStack(spacing: 8) {
                switch task.status {
                case .queued, .resolving, .downloading, .converting:
                    Button {
                        engine.cancel(taskID: task.id)
                    } label: {
                        Label("Cancel", systemImage: "xmark")
                            .font(.caption.weight(.semibold))
                    }
                    .buttonStyle(.glass)
                    .controlSize(.small)

                case .completed(let fileName, _):
                    if let itemID = task.libraryItemID {
                        Button {
                            coordinator.requestedLibraryItemID = itemID
                            coordinator.selectedTab = .library
                        } label: {
                            Label("Open", systemImage: "play.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(HarborTheme.onAccent(for: colorScheme))
                        }
                        .buttonStyle(.glassProminent)
                        .tint(accent)
                        .controlSize(.small)
                    }

                    let fileURL = HarborPaths.mediaDirectory.appendingPathComponent(fileName)
                    if FileManager.default.fileExists(atPath: fileURL.path) {
                        ShareLink(item: fileURL) {
                            Label("Share", systemImage: "square.and.arrow.up")
                                .font(.caption.weight(.semibold))
                        }
                        .buttonStyle(.glass)
                        .controlSize(.small)
                    }

                case .canceled, .failed:
                    Button {
                        engine.retry(taskID: task.id)
                    } label: {
                        Label("Retry", systemImage: "arrow.clockwise")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(HarborTheme.onAccent(for: colorScheme))
                    }
                    .buttonStyle(.glassProminent)
                    .tint(accent)
                    .controlSize(.small)
                }

                Spacer(minLength: 4)

                Button {
                    coordinator.copyWithoutSelfTrigger(task.sourceURL)
                } label: {
                    Image(systemName: "doc.on.doc")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.glass)
                .controlSize(.small)
                .accessibilityLabel("Copy Link")

                Button(role: .destructive) {
                    engine.remove(taskID: task.id)
                } label: {
                    Image(systemName: "trash")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(.glass)
                .controlSize(.small)
                .accessibilityLabel("Remove Task")
            }
        }
    }

    private func sizeSummary(written: Int64, total: Int64?, speed: Double) -> String {
        let writtenStr = ByteCountFormatter.string(fromByteCount: written, countStyle: .file)
        let speedStr = speed > 0 ? "\(ByteCountFormatter.string(fromByteCount: Int64(speed), countStyle: .file))/s" : ""
        if let total {
            let totalStr = ByteCountFormatter.string(fromByteCount: total, countStyle: .file)
            return speedStr.isEmpty ? "\(writtenStr)/\(totalStr)" : "\(writtenStr)/\(totalStr) · \(speedStr)"
        }
        return speedStr.isEmpty ? writtenStr : "\(writtenStr) · \(speedStr)"
    }
}

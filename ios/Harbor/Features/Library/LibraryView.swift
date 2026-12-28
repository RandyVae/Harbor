import SwiftUI
import HarborCore

private enum LibraryCategoryFilter: String, CaseIterable, Identifiable, Hashable {
    case all
    case video
    case audio
    case image
    case gif

    var id: String { rawValue }

    var mediaKind: MediaKind? {
        switch self {
        case .all: nil
        case .video: .video
        case .audio: .audio
        case .image: .image
        case .gif: .gif
        }
    }

    var titleKey: LocalizedStringKey {
        switch self {
        case .all: "All"
        case .video: "Video"
        case .audio: "Audio"
        case .image: "Images"
        case .gif: "GIF"
        }
    }

    var systemImage: String {
        switch self {
        case .all: "square.grid.2x2"
        case .video: "film"
        case .audio: "waveform"
        case .image: "photo"
        case .gif: "sparkles.rectangle.stack"
        }
    }
}

struct LibraryView: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var selectedCategory: LibraryCategoryFilter = .all
    @State private var sortOrder: LibrarySortOrder = .newest
    @State private var isGridView: Bool = true
    @State private var navigationPath: [LibraryMediaItem] = []
    @Namespace private var zoomNamespace

    private var filteredItems: [LibraryMediaItem] {
        libraryStore.filtered(kind: selectedCategory.mediaKind, sort: sortOrder)
    }

    private var gridColumns: [GridItem] {
        if sizeClass == .regular {
            return [GridItem(.adaptive(minimum: 185, maximum: 260), spacing: 14)]
        }
        return [
            GridItem(.flexible(), spacing: 12),
            GridItem(.flexible(), spacing: 12),
        ]
    }

    var body: some View {
        NavigationStack(path: $navigationPath) {
            ZStack {
                HarborAmbientBackdrop()

                ScrollView {
                    VStack(spacing: 14) {
                        GlassPillFilterBar(
                            items: LibraryCategoryFilter.allCases,
                            selection: $selectedCategory,
                            title: { $0.titleKey },
                            count: { filter in
                                let n = libraryStore.count(for: filter.mediaKind)
                                return filter == .all ? nil : (n > 0 ? n : nil)
                            },
                            systemImage: { $0.systemImage }
                        )

                        if filteredItems.isEmpty {
                            libraryEmptyState
                                .padding(.top, 36)
                                .padding(.horizontal, HarborTheme.horizontalPadding)
                        } else if isGridView {
                            LazyVGrid(columns: gridColumns, spacing: 14) {
                                ForEach(filteredItems) { item in
                                    NavigationLink(value: item) {
                                        LibraryGridTile(item: item)
                                            .matchedTransitionSource(id: item.id, in: zoomNamespace)
                                    }
                                    .buttonStyle(.plain)
                                    .contextMenu {
                                        itemContextMenu(for: item)
                                    }
                                }
                            }
                            .padding(.horizontal, HarborTheme.horizontalPadding)
                        } else {
                            LazyVStack(spacing: 10) {
                                ForEach(filteredItems) { item in
                                    NavigationLink(value: item) {
                                        LibraryListRow(item: item)
                                            .matchedTransitionSource(id: item.id, in: zoomNamespace)
                                    }
                                    .buttonStyle(.plain)
                                    .contextMenu {
                                        itemContextMenu(for: item)
                                    }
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
            .navigationTitle("Library")
            .navigationBarTitleDisplayMode(.large)
            .navigationDestination(for: LibraryMediaItem.self) { item in
                MediaDetailView(item: item)
                    .navigationTransition(.zoom(sourceID: item.id, in: zoomNamespace))
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Picker("Sort", selection: $sortOrder) {
                            ForEach(LibrarySortOrder.allCases) { order in
                                Label(order.localizedTitleKey, systemImage: order.systemImage)
                                    .tag(order)
                            }
                        }
                    } label: {
                        Image(systemName: "arrow.up.arrow.down")
                    }
                    .accessibilityLabel("Sort library")
                }

                ToolbarSpacer(.fixed, placement: .topBarTrailing)

                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        withAnimation(HarborMotion.preferred(HarborMotion.snappy, reduceMotion: reduceMotion)) {
                            isGridView.toggle()
                        }
                    } label: {
                        Image(systemName: isGridView ? "list.bullet" : "square.grid.2x2")
                    }
                    .accessibilityLabel(isGridView ? "Switch to list view" : "Switch to grid view")
                }
            }
            .onChange(of: coordinator.requestedLibraryItemID) { _, requestedID in
                guard let requestedID,
                      let item = libraryStore.items.first(where: { $0.id == requestedID }) else { return }
                coordinator.requestedLibraryItemID = nil
                navigationPath = [item]
            }
            .onAppear {
                if let requestedID = coordinator.requestedLibraryItemID,
                   let item = libraryStore.items.first(where: { $0.id == requestedID }) {
                    coordinator.requestedLibraryItemID = nil
                    navigationPath = [item]
                }
            }
            .animation(HarborMotion.preferred(HarborMotion.smooth, reduceMotion: reduceMotion), value: selectedCategory)
        }
    }

    private var libraryEmptyState: some View {
        ContentUnavailableView {
            Label(
                selectedCategory == .all ? "No Saved Media" : "No Matching Media",
                systemImage: selectedCategory.systemImage
            )
        } description: {
            Text(
                selectedCategory == .all
                    ? "Completed downloads appear here and inside Files under On My iPhone › Harbor."
                    : "Downloaded items in this category will appear here."
            )
        } actions: {
            if selectedCategory == .all {
                Button {
                    coordinator.openAddSheet()
                } label: {
                    Label("Add a Link", systemImage: "plus")
                }
                .buttonStyle(.glassProminent)
            }
        }
        .padding(.vertical, 24)
    }

    @ViewBuilder
    private func itemContextMenu(for item: LibraryMediaItem) -> some View {
        let url = libraryStore.fileURL(for: item)
        ShareLink(item: url) {
            Label("Share", systemImage: "square.and.arrow.up")
        }
        if item.mediaKind != .audio {
            Button {
                Task {
                    try? await PhotosLibraryExporter.save(fileURL: url, kind: item.mediaKind)
                    libraryStore.markSavedToPhotos(id: item.id)
                    coordinator.showToast("Saved to Photos", systemImage: "photo.badge.checkmark")
                }
            } label: {
                Label("Save to Photos", systemImage: "photo.badge.arrow.down")
            }
        }
        if !item.sourceURL.isEmpty {
            Button {
                coordinator.copyWithoutSelfTrigger(item.sourceURL)
            } label: {
                Label("Copy Source Link", systemImage: "doc.on.doc")
            }
        }
        Divider()
        Button(role: .destructive) {
            libraryStore.delete(item)
        } label: {
            Label("Delete", systemImage: "trash")
        }
    }
}

private struct LibraryGridTile: View {
    let item: LibraryMediaItem
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Color.clear
                .aspectRatio(4 / 3, contentMode: .fit)
                .overlay {
                    LibraryThumbnailImage(item: item)
                }
                .overlay(alignment: .bottom) {
                    HStack(spacing: 6) {
                        Text(item.mediaKind.localizedTitleKey)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(.black.opacity(0.58), in: .capsule)

                        Spacer(minLength: 4)

                        if let duration = item.formattedDuration {
                            Text(duration)
                                .font(.caption2.weight(.bold).monospacedDigit())
                                .foregroundStyle(.white)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 3)
                                .background(.black.opacity(0.58), in: .capsule)
                        }
                    }
                    .padding(8)
                }
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))

            VStack(alignment: .leading, spacing: 2) {
                Text(item.title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(2)

                HStack(spacing: 4) {
                    Text(item.formattedFileSize)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.secondary)
                    if item.savedToPhotos {
                        Image(systemName: "photo.badge.checkmark")
                            .font(.caption2)
                            .foregroundStyle(HarborTheme.accent(for: colorScheme))
                    }
                    Spacer()
                }
            }
            .padding(.horizontal, 4)
            .padding(.bottom, 4)

            Spacer(minLength: 0)
        }
        .padding(6)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(
            HarborTheme.cardSurface(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
            in: RoundedRectangle(cornerRadius: 20, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(HarborTheme.cardBorder(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces))
        )
    }
}

private struct LibraryListRow: View {
    let item: LibraryMediaItem
    @Environment(HarborSettingsStore.self) private var settingsStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        HStack(spacing: 12) {
            LibraryThumbnailImage(item: item)
                .frame(width: 64, height: 64)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    MediaKindBadge(kind: item.mediaKind)
                    if let duration = item.formattedDuration {
                        Text(duration)
                            .font(.caption2.weight(.semibold).monospacedDigit())
                            .foregroundStyle(.secondary)
                    }
                }
                Text(item.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                Text(item.formattedFileSize)
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
            }

            Spacer(minLength: 4)

            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.tertiary)
        }
        .padding(10)
        .background(
            HarborTheme.cardSurface(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces),
            in: RoundedRectangle(cornerRadius: 18, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(HarborTheme.cardBorder(for: colorScheme, highContrast: settingsStore.settings.highContrastSurfaces))
        )
    }
}

struct LibraryThumbnailImage: View {
    let item: LibraryMediaItem
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                HarborTheme.accentSoft(for: colorScheme)
                if let image = loadImage() {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                        .frame(width: proxy.size.width, height: proxy.size.height)
                        .clipped()
                } else {
                    Image(systemName: item.mediaKind.systemImage)
                        .font(.title2)
                        .foregroundStyle(HarborTheme.accent(for: colorScheme))
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
            .clipped()
        }
    }

    private func loadImage() -> UIImage? {
        if let thumbURL = libraryStore.thumbnailURL(for: item),
           let data = try? Data(contentsOf: thumbURL),
           let img = UIImage(data: data) {
            return img
        }
        if item.mediaKind == .image || item.mediaKind == .gif {
            let fileURL = libraryStore.fileURL(for: item)
            if let data = try? Data(contentsOf: fileURL), let img = UIImage(data: data) {
                return img
            }
        }
        return nil
    }
}

import SwiftUI
import HarborCore

/// Dedicated Search tab paired with iOS 27's detached floating Liquid Glass search orb (`Tab(role: .search)`).
struct SearchTabView: View {
    @Environment(AppCoordinator.self) private var coordinator
    @Environment(MediaDownloadEngine.self) private var engine
    @Environment(MediaLibraryStore.self) private var libraryStore
    @Environment(\.colorScheme) private var colorScheme

    @State private var query: String = ""

    private var trimmedQuery: String {
        query.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var queryLooksLikeURL: Bool {
        trimmedQuery.lowercased().hasPrefix("https://") && URL(string: trimmedQuery)?.host != nil
    }

    private var matchingLibrary: [LibraryMediaItem] {
        guard !trimmedQuery.isEmpty else { return Array(libraryStore.items.prefix(8)) }
        return libraryStore.filtered(searchText: trimmedQuery, sort: .newest)
    }

    private var matchingTasks: [DownloadTaskRecord] {
        guard !trimmedQuery.isEmpty else { return Array(engine.tasks.prefix(5)) }
        let q = trimmedQuery.lowercased()
        return engine.tasks.filter {
            $0.title.lowercased().contains(q)
                || $0.author.lowercased().contains(q)
                || $0.sourceURL.lowercased().contains(q)
        }
    }

    var body: some View {
        NavigationStack {
            ZStack {
                HarborAmbientBackdrop()

                List {
                    if queryLooksLikeURL {
                        Section("Direct Download") {
                            Button {
                                coordinator.enqueue(url: trimmedQuery, choice: .auto)
                                query = ""
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: "arrow.down.circle.fill")
                                        .font(.title2)
                                        .foregroundStyle(HarborTheme.accent(for: colorScheme))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Download This Link")
                                            .font(.subheadline.weight(.semibold))
                                        Text(trimmedQuery)
                                            .font(.caption)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(1)
                                            .truncationMode(.middle)
                                    }
                                }
                            }
                        }
                    }

                    if !matchingTasks.isEmpty {
                        Section(trimmedQuery.isEmpty ? "Recent Queue" : "Queue Matches") {
                            ForEach(matchingTasks) { task in
                                Button {
                                    coordinator.selectedTab = .queue
                                } label: {
                                    HStack(spacing: 12) {
                                        Image(systemName: task.mediaKind.systemImage)
                                            .foregroundStyle(HarborTheme.badgeColor(for: task.mediaKind, scheme: colorScheme))
                                            .frame(width: 28)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(task.title)
                                                .font(.subheadline.weight(.medium))
                                                .foregroundStyle(.primary)
                                                .lineLimit(1)
                                            Text(task.author.isEmpty ? task.sourceURL : task.author)
                                                .font(.caption)
                                                .foregroundStyle(.secondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.caption)
                                            .foregroundStyle(.tertiary)
                                    }
                                }
                            }
                        }
                    }

                    if !matchingLibrary.isEmpty {
                        Section(trimmedQuery.isEmpty ? "Recent Saved Media" : "Library Matches") {
                            ForEach(matchingLibrary) { item in
                                Button {
                                    coordinator.requestedLibraryItemID = item.id
                                    coordinator.selectedTab = .library
                                } label: {
                                    HStack(spacing: 12) {
                                        LibraryThumbnailImage(item: item)
                                            .frame(width: 44, height: 44)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(item.title)
                                                .font(.subheadline.weight(.medium))
                                                .foregroundStyle(.primary)
                                                .lineLimit(1)
                                            HStack(spacing: 6) {
                                                Text(item.mediaKind.localizedTitleKey)
                                                    .font(.caption2.weight(.semibold))
                                                    .foregroundStyle(HarborTheme.badgeColor(for: item.mediaKind, scheme: colorScheme))
                                                Text(item.formattedFileSize)
                                                    .font(.caption.monospacedDigit())
                                                    .foregroundStyle(.secondary)
                                            }
                                        }
                                        Spacer()
                                    }
                                }
                            }
                        }
                    }

                    if matchingTasks.isEmpty && matchingLibrary.isEmpty && !queryLooksLikeURL {
                        ContentUnavailableView.search(text: trimmedQuery)
                    }
                }
                .scrollContentBackground(.hidden)
                .scrollEdgeEffectStyle(.soft, for: .all)
            }
            .navigationTitle("Search")
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search media or paste HTTPS URL")
        }
    }
}

import SwiftUI
import HarborCore

/// Native iOS 27 spring motion presets with automatic Reduce Motion support.
enum HarborMotion {
    static let snappy: Animation = .spring(response: 0.30, dampingFraction: 0.78)
    static let smooth: Animation = .spring(response: 0.42, dampingFraction: 0.86)
    static let morph: Animation = .bouncy(duration: 0.36, extraBounce: 0.08)
    static let quick: Animation = .snappy(duration: 0.22)

    static func preferred(_ animation: Animation, reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : animation
    }
}

/// Reusable Liquid Glass morphing filter bar built on `GlassEffectContainer` + `glassEffectID`.
struct GlassPillFilterBar<Item: Identifiable & Hashable>: View {
    let items: [Item]
    @Binding var selection: Item
    let title: (Item) -> LocalizedStringKey
    let count: ((Item) -> Int?)?
    let systemImage: ((Item) -> String)?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var pillNamespace

    init(
        items: [Item],
        selection: Binding<Item>,
        title: @escaping (Item) -> LocalizedStringKey,
        count: ((Item) -> Int?)? = nil,
        systemImage: ((Item) -> String)? = nil
    ) {
        self.items = items
        self._selection = selection
        self.title = title
        self.count = count
        self.systemImage = systemImage
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            GlassEffectContainer(spacing: 8) {
                HStack(spacing: 8) {
                    ForEach(items) { item in
                        let isSelected = selection == item
                        Button {
                            withAnimation(HarborMotion.preferred(HarborMotion.morph, reduceMotion: reduceMotion)) {
                                selection = item
                            }
                        } label: {
                            HStack(spacing: 5) {
                                if let systemImage {
                                    Image(systemName: systemImage(item))
                                        .font(.caption.weight(.semibold))
                                        .symbolVariant(isSelected ? .fill : .none)
                                }
                                Text(title(item))
                                    .font(.subheadline.weight(isSelected ? .semibold : .medium))
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                if let badge = count?(item), badge > 0 {
                                    Text("\(badge)")
                                        .font(.caption2.weight(.bold).monospacedDigit())
                                        .padding(.horizontal, 5.5)
                                        .padding(.vertical, 1.5)
                                        .background(
                                            isSelected
                                                ? HarborTheme.onAccent(for: colorScheme).opacity(0.20)
                                                : Color.primary.opacity(0.08),
                                            in: .capsule
                                        )
                                        .contentTransition(.numericText())
                                }
                            }
                            .foregroundStyle(isSelected ? HarborTheme.onAccent(for: colorScheme) : Color.primary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .glassEffect(
                                isSelected
                                    ? .regular.tint(HarborTheme.accent(for: colorScheme)).interactive()
                                    : .regular.interactive(),
                                in: .capsule
                            )
                            .glassEffectID(isSelected ? "selected-pill" : "pill-\(item.id)", in: pillNamespace)
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
                    }
                }
                .padding(.horizontal, HarborTheme.horizontalPadding)
                .padding(.vertical, 4)
            }
        }
        .scrollClipDisabled()
    }
}

/// Clean media category pill badge used inside Queue and Library cards.
struct MediaKindBadge: View {
    let kind: MediaKind
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let color = HarborTheme.badgeColor(for: kind, scheme: colorScheme)
        Label {
            Text(kind.localizedTitleKey)
                .font(.caption2.weight(.semibold))
        } icon: {
            Image(systemName: kind.systemImage)
                .font(.caption2.weight(.semibold))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 8)
        .padding(.vertical, 3.5)
        .background(color.opacity(colorScheme == .dark ? 0.18 : 0.11), in: .capsule)
        .fixedSize(horizontal: true, vertical: false)
    }
}

extension MediaKind {
    var localizedTitleKey: LocalizedStringKey {
        switch self {
        case .video: "Video"
        case .audio: "Audio"
        case .image: "Image"
        case .gif: "GIF"
        }
    }
}

extension XMediaChoice {
    var localizedTitleKey: LocalizedStringKey {
        switch self {
        case .auto: "Auto"
        case .video: "Video"
        case .image: "Images"
        case .gif: "GIF"
        }
    }
}

extension QueueFilter {
    var localizedTitleKey: LocalizedStringKey {
        switch self {
        case .all: "All"
        case .active: "Active"
        case .completed: "Done"
        case .failed: "Failed"
        }
    }
}

extension LibrarySortOrder {
    var localizedTitleKey: LocalizedStringKey {
        switch self {
        case .newest: "Newest"
        case .oldest: "Oldest"
        case .largest: "Largest"
        case .name: "Name"
        }
    }
}

extension LinkSourceKind {
    var localizedLabelKey: LocalizedStringKey {
        switch self {
        case .xPost: "X Post"
        case .bilibili: "Bilibili"
        case .directVideo: "Direct Video"
        case .directAudio: "Direct Audio"
        case .directImage: "Direct Image"
        case .directGif: "Animated GIF"
        case .hlsStream: "HLS Stream"
        case .webPage: "Web Page"
        case .invalid: "Invalid URL"
        }
    }
}

extension AppAppearanceMode {
    var localizedTitleKey: LocalizedStringKey {
        switch self {
        case .system: "System"
        case .light: "Light"
        case .dark: "Dark"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

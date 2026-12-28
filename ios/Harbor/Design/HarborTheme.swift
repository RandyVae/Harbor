import HarborCore
import SwiftUI

/// Harbor iOS 27 design tokens — three adaptive color states (Light / Dark / High Contrast)
/// plus the signature mint atmospheric backdrop that enhances Liquid Glass refractions.
public enum HarborTheme {
    // Primary Harbor Mint accents (WCAG AA compliant contrast on surfaces)
    public static func accent(for scheme: ColorScheme, highContrast: Bool = false) -> Color {
        switch (scheme, highContrast) {
        case (.light, false): Color(red: 0.118, green: 0.420, blue: 0.322) // #1E6B52
        case (.light, true): Color(red: 0.055, green: 0.302, blue: 0.220)  // #0E4D38
        case (.dark, false): Color(red: 0.294, green: 0.831, blue: 0.647)  // #4BD4A5
        case (.dark, true): Color(red: 0.494, green: 0.941, blue: 0.784)   // #7EF0C8
        @unknown default: Color(red: 0.118, green: 0.420, blue: 0.322)
        }
    }

    public static func onAccent(for scheme: ColorScheme) -> Color {
        switch scheme {
        case .light: .white
        case .dark: Color(red: 0.03, green: 0.14, blue: 0.10) // High-contrast deep pine on luminous mint (#4BD4A5)
        @unknown default: .white
        }
    }

    public static func accentSoft(for scheme: ColorScheme) -> Color {
        switch scheme {
        case .light: Color(red: 0.784, green: 0.953, blue: 0.875) // #C8F3DF
        case .dark: Color(red: 0.110, green: 0.245, blue: 0.200)
        @unknown default: Color(red: 0.784, green: 0.953, blue: 0.875)
        }
    }

    public static func cardSurface(for scheme: ColorScheme, highContrast: Bool = false) -> Color {
        switch (scheme, highContrast) {
        case (.light, false): Color(.secondarySystemGroupedBackground)
        case (.light, true): Color(.systemBackground)
        case (.dark, false): Color(.secondarySystemGroupedBackground)
        case (.dark, true): Color(white: 0.11)
        @unknown default: Color(.secondarySystemGroupedBackground)
        }
    }

    public static func cardBorder(for scheme: ColorScheme, highContrast: Bool = false) -> Color {
        switch (scheme, highContrast) {
        case (.light, false): Color.black.opacity(0.06)
        case (.light, true): Color.black.opacity(0.24)
        case (.dark, false): Color.white.opacity(0.09)
        case (.dark, true): Color.white.opacity(0.26)
        @unknown default: Color.black.opacity(0.06)
        }
    }

    public static let cardCornerRadius: CGFloat = 22
    public static let innerCornerRadius: CGFloat = 14
    public static let horizontalPadding: CGFloat = 16
    public static let sectionSpacing: CGFloat = 16

    public static func badgeColor(for kind: MediaKind, scheme: ColorScheme) -> Color {
        switch kind {
        case .video:
            scheme == .dark ? Color(red: 0.44, green: 0.78, blue: 1.0) : Color(red: 0.08, green: 0.39, blue: 0.72)
        case .audio:
            scheme == .dark ? Color(red: 0.79, green: 0.64, blue: 1.0) : Color(red: 0.42, green: 0.22, blue: 0.75)
        case .image:
            accent(for: scheme)
        case .gif:
            scheme == .dark ? Color(red: 1.0, green: 0.74, blue: 0.36) : Color(red: 0.72, green: 0.36, blue: 0.02)
        }
    }
}

/// Subtle mint atmospheric gradient at the top of the window so floating Liquid Glass
/// toolbars, capsules, and tab bars refract rich color depth without hurting legibility.
struct HarborAmbientBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        ZStack(alignment: .top) {
            Color(.systemGroupedBackground)

            RadialGradient(
                colors: colorScheme == .dark
                    ? [
                        Color(red: 0.14, green: 0.42, blue: 0.33).opacity(0.32),
                        Color(red: 0.10, green: 0.28, blue: 0.36).opacity(0.14),
                        .clear,
                    ]
                    : [
                        Color(red: 0.74, green: 0.94, blue: 0.85).opacity(0.68),
                        Color(red: 0.78, green: 0.91, blue: 0.97).opacity(0.28),
                        .clear,
                    ],
                center: .topLeading,
                startRadius: 20,
                endRadius: 520
            )
            .frame(height: 440)

            RadialGradient(
                colors: colorScheme == .dark
                    ? [Color(red: 0.12, green: 0.34, blue: 0.44).opacity(0.20), .clear]
                    : [Color(red: 0.80, green: 0.95, blue: 0.89).opacity(0.45), .clear],
                center: .topTrailing,
                startRadius: 10,
                endRadius: 380
            )
            .frame(height: 360)
        }
        .ignoresSafeArea()
    }
}

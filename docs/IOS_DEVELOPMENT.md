# Harbor for iOS Development Guide

Harbor for iOS is a native **Swift 6** / **SwiftUI** companion built with the **iOS 27.3 SDK** (`Xcode 27.3`), featuring native **Liquid Glass** chrome, spring-driven motion, **iPadOS 27** `.sidebarAdaptable` navigation, a **Share Extension**, and **App Intents** for Siri, Shortcuts, and Spotlight.

## Toolchain & Baseline

| Component | Baseline |
| --- | --- |
| Xcode / SDK | Xcode 27.3 (`27C47`), `iphoneos27.3` & `iphonesimulator27.3` |
| Deployment Target | iOS 27.0+ (`TARGETED_DEVICE_FAMILY = 1,2`, iPhone & iPad) |
| Language & Concurrency | Swift 6.4.4 (`SWIFT_VERSION = 6.0`, `SWIFT_STRICT_CONCURRENCY = complete`) |
| Project Generator | [XcodeGen](https://github.com/yonaskolb/XcodeGen) 2.46.0 (`ios/project.yml`) |
| Bundle IDs | App: `com.harbor.downloader` · Core: `com.harbor.downloader.core` · Share Extension: `com.harbor.downloader.share` |
| Version | `2.1.3` (Build `21301`) |
| Localizations | English (`en`), Simplified Chinese (`zh-Hans`), Hong Kong Traditional Chinese (`zh-HK`) |

## Project Layout (`ios/`)

| Target / Path | Role |
| --- | --- |
| `HarborCore/` | Shared Swift 6 framework: `XMediaResolver` (3-source cascade + exact `syndicationToken` + 60s LRU cache), `AutoClipboardEngine`, `AutoMediaProbe` / `AutoMediaKind`, `DirectWebMediaExtractor`, `RemoteExtractorEngine`, `FilenameAllocator`, `GifTranscoder` (AVFoundation + ImageIO), `ThumbnailGenerator`, `MediaDownloadEngine` (atomic `.part` staging, HLS export via `states(updateInterval:)`), `MediaLibraryStore`, `PhotosLibraryExporter`, `SharedInboxStore`, and `GitHubReleaseChecker`. |
| `Harbor/` | Main iOS / iPadOS SwiftUI app: `HarborTheme` (Light / Dark / High Contrast + `onAccent`), `HarborMotion` (springs + Reduce Motion), `RootTabView` (`.sidebarAdaptable`, `.tabBarMinimizeBehavior(.onScrollDown)`, `Tab(role: .search)`, `.tabViewBottomAccessory`), `QueueView`, `DownloadTaskRow`, `AddDownloadSheet`, `LibraryView`, `MediaDetailView` (`.navigationTransition(.zoom)` + floating Liquid Glass HUD), `SearchTabView`, `SettingsView`, and `HarborIntents`. |
| `HarborShareExtension/` | Native SwiftUI Liquid Glass share sheet (`NSItemProvider.loadObject`) that extracts shared URLs/text, lets users choose `Auto | Video | Images | GIF`, and hands off via `SharedInboxStore` + `harbor://download`. |
| `HarborTests/` | Swift Testing (`import Testing`) unit tests covering `XMediaResolver`, `AutoClipboardEngine`, `AutoMediaKind`, `FilenameAllocator`, `MediaLibraryStore`, `SharedInboxStore`, and `GitHubReleaseChecker`. |
| `Harbor/Resources/` | 1024×1024 `AppIcon` (Light / Dark / Tinted), transparent `HarborBrandMark`, `AccentColor`, `PrivacyInfo.xcprivacy`, and `Localizable.xcstrings` (105 keys). |

## Liquid Glass & iOS 27 APIs

- **Floating chrome, crisp content**: Native `.glassEffect(_:in:)`, `GlassEffectContainer`, `.glassEffectID(_:in:)`, `.buttonStyle(.glass)`, `.buttonStyle(.glassProminent)`, and `ToolbarSpacer` are applied strictly to navigation, filter capsules, toolbars, and floating HUD controls while keeping scrolling cards crisp and WCAG-compliant.
- **Native motion**: `.tabBarMinimizeBehavior(.onScrollDown)`, `.scrollEdgeEffectStyle(.soft, for: .all)`, `.matchedTransitionSource` + `.navigationTransition(.zoom)`, `.contentTransition(.numericText())`, `.symbolEffect(.bounce/.pulse/.variableColor)`, and `.sensoryFeedback`, all honoring `@Environment(\.accessibilityReduceMotion)`.
- **iOS 27 API hygiene**: Uses `AVAssetExportSession.states(updateInterval:)` instead of deprecated `.progress`, `NSItemProvider.loadObject(ofClass:)` instead of deprecated `loadItem`, and privacy-safe `UIPasteboard.general.hasURLs` instead of intrusive paste triggers.

## On-Device Capabilities vs Optional Remote Bridge

- **Works natively on-device**: Public X (Twitter) photos (`name=orig`), videos (`video.twimg.com` highest-bitrate MP4), animated GIFs (looping MP4 transcoded on-device to true looping `.gif`), direct HTTPS video/audio/image/GIF links, HTML5/OpenGraph public media pages, and HLS (`.m3u8`) streams.
- **Optional remote server**: Configure an HTTPS Cobalt or custom `yt-dlp` JSON endpoint under **Settings → Remote Extractor (Optional)** for complex third-party sites requiring server-side extraction.

## Build, Test, and Release Commands

Always reuse the single derived data directory `ios/.build/DerivedData`.

```sh
cd ios
xcodegen generate

# Run Swift Testing unit tests on iPhone 18 Pro (iOS 27.2)
xcodebuild test \
  -project Harbor.xcodeproj \
  -scheme Harbor \
  -destination 'platform=iOS Simulator,id=1ECE38B9-26F1-410B-A57F-CB48C7F9CDD6' \
  -derivedDataPath .build/DerivedData

# Release device SDK verification (iphoneos27.3)
xcodebuild build \
  -project Harbor.xcodeproj \
  -scheme Harbor \
  -configuration Release \
  -sdk iphoneos27.3 \
  CODE_SIGNING_ALLOWED=NO \
  -derivedDataPath .build/DerivedData

# Release simulator build (iphonesimulator27.3)
xcodebuild build \
  -project Harbor.xcodeproj \
  -scheme Harbor \
  -configuration Release \
  -sdk iphonesimulator27.3 \
  -destination 'platform=iOS Simulator,id=1ECE38B9-26F1-410B-A57F-CB48C7F9CDD6' \
  -derivedDataPath .build/DerivedData
```

## Emulator / Simulator Hygiene

- Boot **at most 1 simulator at a time**, serially.
- Always verify the **Release** `Harbor.app` build, never debug-only checks.
- Shut down and delete any temporary iPad simulator (`xcrun simctl shutdown all && xcrun simctl delete "$IPAD_ID"`) right after verification so 0 simulators stay idle.

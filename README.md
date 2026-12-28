<div align="center">

<img src="docs/assets/harbor-hero.png" alt="Harbor Material 3 Android media downloader banner" width="100%" />

<br />

<p><strong>A Material 3 Android media downloader powered by yt-dlp, FFmpeg, Aria2c, and QuickJS, built with first-class support for public X (Twitter) videos, original photos, and animated GIFs.</strong></p>

<p>
  <strong>English</strong> ·
  <a href="README.zh-CN.md">简体中文</a> ·
  <a href="README.zh-HK.md">繁體中文（香港）</a>
</p>

<p>
  <a href="https://github.com/RandyVae/Harbor/releases/latest"><img src="https://img.shields.io/github/v/release/RandyVae/Harbor?label=Release&color=2E6B56" alt="Latest Release" /></a>
  <a href="https://github.com/RandyVae/Harbor/actions/workflows/android_ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/RandyVae/Harbor/android_ci.yml?branch=main&label=CI" alt="Android CI" /></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20%7C%20Target%20API%2037-1F4E3F" alt="Android 7.0+ Target API 37" />
  <img src="https://img.shields.io/badge/16%20KB%20Page%20Size-Ready-2E6B56" alt="16 KB Page Size Ready" />
  <a href="https://github.com/RandyVae/Harbor/releases"><img src="https://img.shields.io/github/downloads/RandyVae/Harbor/total?label=Downloads&color=3E5C53" alt="Total Downloads" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-4A5568" alt="GPL-3.0 License" /></a>
</p>

<p>
  <a href="#install">Install</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#why-harbor">Why Harbor</a> ·
  <a href="#supported-sources-and-boundaries">Sources</a> ·
  <a href="#build-from-source">Build</a> ·
  <a href="#contributing">Contributing</a>
</p>

</div>

Harbor is an open-source Android downloader derived from [Seal](https://github.com/JunkFood02/Seal). It pairs the power of `yt-dlp`, `FFmpeg`, `Aria2c`, and `QuickJS` with a quiet Material 3 interface, clipboard auto-queueing, and dedicated handling for public X (Twitter) posts. Harbor uses its own application ID (`com.harbor.downloader`), so it installs side-by-side with Seal without overwriting existing setups.

## Screenshots

Captured from the signed Release R8 build (`v2.1.2` / `v2.1.3`) running on a Pixel 9 Pro Android 17.2 emulator (`1280x2856`, `480 dpi`).

| Queue & Auto-Clipboard | X Media Picker | 4-Category History | Task Action Sheet |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-download-queue.png" alt="Harbor download queue and clipboard auto-download card" width="210" /> | <img src="docs/screenshots/02-x-media-sheet.png" alt="Harbor X media configure bottom sheet" width="210" /> | <img src="docs/screenshots/03-download-history.png" alt="Harbor download history filtered by Audio, Video, Images, and GIF" width="210" /> | <img src="docs/screenshots/04-task-actions.png" alt="Harbor task action sheet" width="210" /> |

<details>
<summary>More screenshots: Landscape adaptive layout and in-app updater</summary>

<br />

| Landscape Adaptive Layout (`ROTATION_90`) | In-App GitHub Release Updater |
| :---: | :---: |
| <img src="docs/screenshots/06-landscape-adaptive.png" alt="Harbor landscape adaptive layout preserving draft URL and X media choice" width="520" /> | <img src="docs/screenshots/05-auto-update.png" alt="Harbor built-in GitHub Release auto-update screen" width="210" /> |

</details>

## Why Harbor

- **First-class public X (Twitter) media engine.** Paste or share any public `x.com` or `twitter.com` link and Harbor detects photos, videos, and animated GIFs automatically. Tracking parameters (`?s=...&t=...`) are stripped cleanly from standalone links. A 1-tap selector (`Auto | Video | Images | GIF`) lets you override detection whenever needed. Standalone photos and GIFs save directly at original quality instead of being dropped as thumbnails, separate HLS video and audio streams mux into MP4, and repeated downloads create safe numbered copies (` (2).mp4`). When `yt-dlp` fails to resolve metadata for a single unindexed public video post, Harbor falls back to a validated direct MP4 sourced from public post metadata.
- **1,000+ sites with bundled `youtubedl-android 0.18.1`.** Harbor ships with embedded Python, `QuickJS` (`libqjs.so`) for JavaScript extractor challenges, `FFmpeg` for muxing and audio conversion, and `Aria2c` for multi-connection downloads. Playlist selection, subtitles, SponsorBlock, download directory templates, and full custom `yt-dlp` command templates are all built in.
- **Focus-aware clipboard and instant Share sheet.** Turn on the home screen **Auto** switch, copy a single HTTPS media link, and return to Harbor to start downloading immediately. Clipboard checks run only while the queue is focused in the foreground outside manual dialogs, skipping plain text, clips marked sensitive (`EXTRA_IS_SENSITIVE`), multi-link blobs, and consecutive duplicates. You can also share links from any app straight into the lightweight `QuickDownloadActivity` overlay.
- **Refined Material 3 and adaptive UI.** Dynamic Color (Monet), custom seed palettes, pure black OLED dark mode, high-contrast colors, edge-to-edge bars, and adaptive `Compact / Medium / Expanded` navigation layouts that keep your draft link and selected X media type intact across portrait/landscape rotation. Large font scales (`1.3x+`) reflow filter chips with `FlowRow` to prevent clipped text. Download history organizes saved files into `Audio`, `Video`, `Images`, and `GIF` with offline thumbnails.
- **Modern Android 17 engineering and privacy.** Compiled against Android 17 (`API 37.2`) and targeting `API 37` with 100% `16 KB` ELF page alignment (`0x4000`) across 64-bit native libraries while keeping 4 ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`). An ART Baseline Profile improves cold startup (`~300 ms` average across 3 runs on the hardware-accelerated Pixel 9 Pro emulator). Cookies live privately inside app-internal `filesDir/cookies/cookies.txt` and are excluded from cloud backup along with `mmkv/`. No ads, no analytics, and no account required.

## Install

### Option 1: Direct APK from GitHub Releases

Download the signed release APK (`Harbor-*-generic-arm64-v8a-release.apk`, ~61 MB for ARM64 devices) from the [latest Harbor GitHub Release](https://github.com/RandyVae/Harbor/releases/latest).

Once installed, Harbor checks `RandyVae/Harbor` Releases directly under **Settings -> About -> Auto update**, verifies the downloaded APK archive header before handing off to Android's package installer, and supports atomic `.part` downloads.

### Option 2: Track updates automatically with Obtainium

1. Install [Obtainium](https://github.com/ImranR98/Obtainium).
2. Add this repository URL: `https://github.com/RandyVae/Harbor`.
3. Obtainium tracks GitHub Releases and picks the matching APK architecture automatically.

### Package details and signature verification

| Property | Value |
| --- | --- |
| Package ID | `com.harbor.downloader` |
| Minimum Android | Android 7.0 (`minSdk 24`) |
| Compile / Target SDK | `compileSdk 37.2` / `targetSdk 37` (Android 17) |
| Supported ABIs | `arm64-v8a` (recommended), `armeabi-v7a`, `x86`, `x86_64` |
| 16 KB Page Alignment | Verified (`0x4000` on all 7 ARM64 `.so` libraries) |
| Signing Certificate SHA-256 | `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8` |

You can verify any downloaded Harbor APK with `apksigner` from Android Build Tools:

```sh
apksigner verify --print-certs Harbor-*-generic-arm64-v8a-release.apk
```

Confirm the reported `SHA-256 digest` matches the RSA-4096 certificate fingerprint above. Official Harbor releases are always signed with the same key so in-place upgrades work smoothly.

## Supported Sources and Boundaries

| Source / Scenario | Status | Notes |
| --- | --- | --- |
| 1,000+ sites supported by `yt-dlp` | Supported | Powered by `youtubedl-android 0.18.1`, `FFmpeg`, `Aria2c`, and `QuickJS`. |
| Public X (Twitter) videos | Supported | Downloads via `yt-dlp` (`bv*+ba/b`, merged to MP4). Single unindexed public video posts may fall back to validated public direct MP4 metadata. |
| Public X (Twitter) photos and animated GIFs | Supported | Original-resolution media via public syndication, FxTwitter, or VxTwitter metadata services. Explicit photo links show a retry option if metadata is unavailable. |
| Direct HTTPS media links | Supported | Classified by file path or response MIME type (`image/*`, `video/*`, `audio/*`, `gif`). |
| Login-required pages you have access to | Optional | Configure your own WebView cookie profile in **Settings -> Cookies**. |
| Private posts without access, DRM streams, ambiguous multi-video X fallback | Out of scope | Harbor does not bypass DRM, paywalls, or private account access controls. |

## Harbor for iOS (iOS 27 · Liquid Glass)

Harbor now ships a native **Swift 6 / SwiftUI** app under [`ios/`](ios/), built with **Xcode 27.3** and the **iOS 27.3 SDK** for iPhone and iPad (`com.harbor.downloader`).

- **Native Liquid Glass & Motion**: Built with `.glassEffect(_:in:)`, `GlassEffectContainer`, morphing `.glassEffectID` capsules, `.tabBarMinimizeBehavior(.onScrollDown)`, detached `Tab(role: .search)` orb, `.tabViewBottomAccessory`, zoom navigation transitions (`.navigationTransition(.zoom)`), `AVPlayer` + animated GIF viewer, and floating Liquid Glass HUD controls.
- **Adaptive iPhone & iPad Layout**: `.sidebarAdaptable` switches smoothly from the floating iPhone tab bar to an iPadOS 27 capsule/sidebar shell with an adaptive multi-column Library grid.
- **On-Device Media Engine & Extensions**: `HarborCore` provides the 3-source public X cascade (`name=orig` photos, 1080p MP4 videos, and on-device MP4→GIF transcoding), direct HTTPS/HTML5/HLS extraction, collision-safe ` (2)` naming, optional remote Cobalt/`yt-dlp` JSON bridge, a SwiftUI **Share Extension**, and **App Intents** for Siri, Shortcuts, and Spotlight.

| Queue (Light) | Queue (Dark) | Library Grid | Add Sheet | iPadOS 27 Adaptive |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/ios/01-ios-queue-light.png" alt="Harbor iOS 27 Queue light mode" width="160" /> | <img src="docs/screenshots/ios/02-ios-queue-dark.png" alt="Harbor iOS 27 Queue dark mode" width="160" /> | <img src="docs/screenshots/ios/03-ios-library.png" alt="Harbor iOS 27 Library grid" width="160" /> | <img src="docs/screenshots/ios/04-ios-add-sheet.png" alt="Harbor iOS 27 Add Download sheet" width="160" /> | <img src="docs/screenshots/ios/05-ipad-adaptive.png" alt="Harbor iPadOS 27 adaptive layout" width="210" /> |

See the [iOS Development Guide](docs/IOS_DEVELOPMENT.md) for XcodeGen setup, Swift Testing unit tests, and Release build commands.

## Build from Source

Requirements: **JDK 21**, **Android SDK Platform 37.2**, and **Build Tools 37.0.0**.

```sh
git clone https://github.com/RandyVae/Harbor.git
cd Harbor

# Run JVM unit tests
./gradlew :app:testGenericDebugUnitTest

# Build debug APK
./gradlew :app:assembleGenericDebug

# Run Release Lint
./gradlew :app:lintGenericRelease
```

Release builds read signing credentials from an ignored local `keystore.properties` file. Never commit keystores, passwords, or cookie files to source control. For architecture entry points, debugging tips, and release signing steps, read the [Development Guide](docs/DEVELOPMENT.md) and [Handover Notes](docs/HANDOVER.md).

## Contributing

Contributions are welcome whether you write Kotlin or help test real-world media links:

- **Report broken extractors or bugs** using the [Bug Report](https://github.com/RandyVae/Harbor/issues/new?template=bug_report.yml) template with your Harbor version, device/Android version, and copied error report.
- **Share ideas and device feedback** in [GitHub Discussions](https://github.com/RandyVae/Harbor/discussions) (especially across Pixel, One UI, HyperOS, ColorOS, and OriginOS).
- **Improve translations or UI polish** across the app's 58 `strings.xml` locale files, tablet/foldable layouts, and large-font accessibility.
- **Open a Pull Request** after reviewing [CONTRIBUTING.md](CONTRIBUTING.md) and running `./gradlew :app:testGenericDebugUnitTest :app:lintGenericRelease`.

If Harbor saves you time, starring the repository helps other Android users discover it.

## License and Attribution

Harbor is licensed under the [GNU General Public License v3.0](LICENSE).

Harbor is derived from [Seal](https://github.com/JunkFood02/Seal) by JunkFood02 and contributors. Original source notices and GPL-3.0 obligations are preserved alongside full credit in the app's **About -> Credits** screen. Harbor is made possible by open-source projects including [yt-dlp](https://github.com/yt-dlp/yt-dlp), [youtubedl-android](https://github.com/yausername/youtubedl-android), [FFmpeg](https://ffmpeg.org/), [aria2](https://aria2.github.io/), [QuickJS](https://bellard.org/quickjs/), and [MMKV](https://github.com/Tencent/MMKV).

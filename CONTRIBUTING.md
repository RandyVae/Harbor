# Contributing to Harbor

Thanks for helping improve Harbor. Harbor is an open-source Material 3 Android media downloader derived from [Seal](https://github.com/JunkFood02/Seal), powered by [yt-dlp](https://github.com/yt-dlp/yt-dlp), FFmpeg, Aria2c, and QuickJS, with first-class support for public X (Twitter) videos, photos, and animated GIFs.

Before opening a new issue, search existing open and closed issues on [RandyVae/Harbor](https://github.com/RandyVae/Harbor/issues). For questions, ideas, and real-device feedback across ROMs (Pixel, One UI, HyperOS, ColorOS, OriginOS), start a thread in [GitHub Discussions](https://github.com/RandyVae/Harbor/discussions).

## Scope

Harbor focuses on 2 connected areas:

1. **General `yt-dlp` GUI and custom command mode:** Clean Material 3 controls for downloading audio, video, subtitles, and playlists from 1,000+ sites supported by `yt-dlp`, plus full custom command templates for advanced flags.
2. **Public X (Twitter) and clipboard workflow:** Reliable detection and saving of public X videos, original-resolution photos, and animated GIFs, plus focus-aware clipboard queueing and system Share integration.

Requests to bypass DRM, paywalls, or private account access controls will not be accepted.

## Reporting Bugs

Use the [Bug Report](https://github.com/RandyVae/Harbor/issues/new?template=bug_report.yml) template and include:

- Harbor version (for example `v2.1.3`) and architecture (`arm64-v8a` / etc.).
- Device model and Android version.
- Source type (`X / Twitter post`, `General yt-dlp site`, `Direct HTTPS media link`, or `App UI / Auto-update / Other`).
- Steps to reproduce and the copied error report from Harbor (remove any personal cookies or tokens before posting).

## Pull Requests

1. Fork `https://github.com/RandyVae/Harbor` and create a feature or fix branch from `main`.
2. Keep changes focused and preserve GPL-3.0 headers and upstream Seal attribution.
3. For UI changes, check light/dark themes, large font scaling (`1.3x+`), and portrait/landscape layouts. Attach before/after screenshots when possible.
4. For download or parsing changes, add JVM unit tests under `app/src/test/java/com/junkfood/seal/` and verify no regression on existing media paths.
5. Never commit signing keys, `keystore.properties`, passwords, or real user cookie files.

### Local Build and Verification

Requirements: **JDK 21**, **Android SDK Platform 37.2**, and **Build Tools 37.0.0**.

```sh
./gradlew :app:testGenericDebugUnitTest
./gradlew :app:lintGenericRelease
./gradlew :app:assembleGenericDebug
```

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for code entry points, architecture notes, and Android emulator verification conventions.

## Good Ways to Start

- Check open issues and [GitHub Discussions](https://github.com/RandyVae/Harbor/discussions) for reproducible extractor or layout issues.
- Improve localization across the app's 58 `strings.xml` locale files.
- Share compatibility reports from physical devices running different Android skins and screen sizes.

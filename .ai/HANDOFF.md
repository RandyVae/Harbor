# Harbor · Tactical Session Handoff (`.ai/HANDOFF.md`)

> Last updated: 2026-12-28 by Antigravity (Gemini)
> Pair with [MEMORY.md](../MEMORY.md) (entry point) and [docs/HANDOVER.md](../docs/HANDOVER.md) (release baseline & evidence).

## 1. Current Snapshot

- **Active release binary**: `Harbor v2.1.5` (`com.harbor.downloader`, ARM64 `versionCode = 201050402`, ~61 MB) + iOS `2.1.5` (`21501`).
  - APK SHA-256: `a7b8e371b907eec216e722ea80126a57db216a095c0d83471456fb77abf412ff`
  - Cert SHA-256 (RSA-4096): `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8`
  - Verified serially: Android 17.2 Pixel 9 Pro (`87/87` unit tests, 0 Lint errors/target warnings, 7/7 ARM64 `.so` `0x4000`, 3 Bilibili dance/multi-part + X `/video/1`/image/GIF all decode-verified) and iOS 27 `iPhone 18 Pro` (`xcodebuild test` + `iphoneos`/`iphonesimulator` Release builds OK).
- **GitHub landing page**: Live on `RandyVae/Harbor` (`main` @ `21748b12`+):
  - Multilingual READMEs: `README.md` (EN), `README.zh-CN.md` (Simplified Chinese), `README.zh-HK.md` (Hong Kong Traditional Chinese).
  - Visual assets: `docs/assets/harbor-hero.png` (`1600x680`, `343 KB`), `docs/assets/harbor-icon.png`, and 6 Pixel 9 Pro Android 17.2 screenshots in `docs/screenshots/01..06-*.png`.
  - Community files: Harbor `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `.github/ISSUE_TEMPLATE/*`, `.github/PULL_REQUEST_TEMPLATE.md`, and 3-locale `fastlane/metadata/android/`.
  - Repo metadata: 17 topics, bilingual description, GitHub Discussions enabled.
- **Workstation hygiene**: 0 running Android emulators, 0 booted iOS simulators (temporary `harbor_ipad_temp` deleted), 0 saved AVDs, 1 installed system image (`system-images;android-37.2;google_apis_playstore;arm64-v8a`), working tree clean on `main`.
- **iOS 27 native client (NEW)**: Added under `ios/` (`Xcode 27.3`, `iOS 27.3 SDK`, `Swift 6.4.4`, `XcodeGen 2.46.0`), bundle ID `com.harbor.downloader`, version `2.1.3` (`21301`).
  - Targets: `HarborCore`, `Harbor` (SwiftUI Liquid Glass + App Intents), `HarborShareExtension`, `HarborTests` (Swift Testing).
  - Verified: `xcodebuild test` passed, `iphoneos27.3` Release build (`CODE_SIGNING_ALLOWED=NO`) passed, `iphonesimulator27.3` Release build passed, live X downloads verified with `ffprobe` on iPhone 18 Pro (`@pdxdylan · Gif.gif` 561 KB / 36 frames, `Starship...mp4` 5.6 MB / 1920×1080 + AAC, `ngl, I'm scared...jpg` 71 KB / 760×926), and adaptive layout verified on temporary iPad Pro 13-inch (M5) iOS 27.2.
  - Guide & screenshots: `docs/IOS_DEVELOPMENT.md`, `docs/screenshots/ios/01..05-*.png`.
- **In-flight work**: None.

## 2. Hot-Path File Map (Under `app/src/main/java/com/junkfood/seal/`)

| Feature / Area | Primary Files | Key Details |
| --- | --- | --- |
| Navigation & Drawer | `ui/page/AppEntry.kt`, `ui/page/NavigationDrawer.kt` | Single unified `ModalNavigationDrawer` tree keeps `InputUrlDialog` draft URL & X media type intact across `Compact <-> Expanded` rotation; outer `BackHandler` ensures 5/5 drawer dismissal. |
| Download Queue & Home Spacing | `ui/page/downloadv2/DownloadPageV2.kt`, `ui/component/SelectionGroupRow.kt` | `DistributedSelectionGroupRow` aligns filter bar width exactly with `ClipboardAutomationCard` (`20.0dp` @ `1.0x`, `16.0dp` @ `1.5x`) and enforces `14.0dp` vertical rhythm. |
| X Media Sheet & Draft State | `ui/page/downloadv2/configure/DownloadDialogV2.kt`, `DownloadDialogViewModel.kt`, `InputUrlDialog.kt` | Draft URL and selected `XMediaChoice` hoisted to ViewModel; `statusBar + 88dp` top clearance, `78%` max height ratio, `FlowRow` chips at `fontScale >= 1.3`. |
| X & Bilibili Parsing, Fallback & Staging | `util/BilibiliMediaResolver.kt`, `util/XMediaResolver.kt`, `download/XVideoFallback.kt`, `util/DownloadUtil.kt`, `util/NetworkUtil.kt`, `ios/HarborCore/Engine/{BilibiliMediaResolver,XMediaResolver,MediaDownloadEngine}.swift` | Dual-engine Bilibili (Android `yt-dlp` `--http-chunk-size 10M` + native `finger/spi`+WBI `playurl` 8 MB `Range` fallback; iOS native `BilibiliMediaResolver`); `m.bilibili.com`→`www.bilibili.com` + tracking strip; `App.ensureRuntimeReady()` + `ytDlpLock`; X cascade `FxTwitter`→`VxTwitter`→`syndication`, quote-tweet & `variants` MP4 preference, proxy support, multi-video split, fetch+download fallback. |
| Auto-Clipboard & Share Overlay | `util/AutoClipboard.kt`, `QuickDownloadActivity.kt` | Foreground + focused queue only; skips plain text, `EXTRA_IS_SENSITIVE`, multi-link blobs, and consecutive duplicates; `onNewIntent` cancels stale resolution. |
| File MIME & History | `util/FileUtil.kt`, `ui/page/videolist/VideoListPage.kt`, `ui/page/downloadv2/ActionSheet.kt` | Case-insensitive MIME resolution (`ACTION_SEND` uses `data=null` + `ClipData`; `ACTION_VIEW` uses `setDataAndType`); 4-category history (`Audio`, `Video`, `Images`, `GIF`) with offline thumbnails; hides `00:00` on images/GIFs. |
| In-App Auto-Update | `util/UpdateUtil.kt`, `ui/page/settings/about/UpdatePage.kt` | Checks `RandyVae/Harbor` Releases, filters draft/preRelease/assetless, exact `[-.]` ABI token matching (prevents `x86` matching `x86_64`), `.part` atomic download + APK header verification. |
| Native Stack & Version Bump | `buildSrc/src/main/kotlin/Version.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml` | `youtubedl-android 0.18.1` (includes `libqjs.so`), `mmkv 1.3.17`, all 7 ARM64 `.so` libs `PT_LOAD` aligned to `0x4000` (16 KB) across 4 ABIs. |

## 3. Emulator & UI Automation Pitfalls (Pixel 9 Pro Android 17.2)

1. **Software rendering trap**: `system-images;android-37.2;default;arm64-v8a` forces `lavapipe`/`swangle` (`50th gpu=4950ms`). Always use `google_apis_playstore` + `pixel_9_pro` + `-gpu host` (Apple Silicon Metal hardware acceleration; cold start avg `~300 ms`).
2. **Hardware keyboard trap**: `pixel_9_pro` AVD sets `hw.keyboard=yes`, so focusing `EditText` does NOT open the soft keyboard (`mInputShown=false`). Sending `KEYCODE_BACK` unconditionally closes the bottom sheet. Check `adb shell dumpsys input_method` for `mInputShown=true` before pressing back, or tap `"Cancel"`.
3. **Empty queue button label**: An empty queue renders `"Add a link"` rather than a bottom-right FAB.
4. **Drawer detection**: `"Download queue"` appears in the main top bar even when the drawer is closed; check drawer-only labels (`Cookies`, `Troubleshooting`, `Harbor 2.1.x`).
5. **Duplicate file counting**: Ignore the `tmp` subdirectory under `/sdcard/Download/Harbor/` when counting downloaded media files; filter by `.jpg`, `.gif`, `.mp4`.
6. **Signing verification parsing**: With `apksigner verify --print-certs`, use `awk '/SHA-256 digest/{print $NF; exit}'` rather than splitting on `": "`.

## 4. Next-Session Quickstart

```sh
git status --short --branch
git log -5 --oneline
git remote -v
./gradlew :app:testGenericDebugUnitTest
```

## 5. Open Backlog

1. Verify 120 Hz real-device frame pacing (`gfxinfo` tail latency) on a physical Android phone.
2. When releasing `v2.1.5+`, test the full end-to-end in-app self-update download -> signature check -> install flow on a physical device upgrading from `v2.1.4`.
3. Triage community feedback from `RandyVae/Harbor` Issues & Discussions (OEM ROM skins: HyperOS, ColorOS, OriginOS, One UI; upstream `yt-dlp` site breakages).

# Changelog

All notable changes (starting from v1.7.3) to stable releases will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Harbor 2.1.5] - 2026-12-29

### Fixed

- **Android & iOS Bilibili dual-engine reliability**:
  - Canonicalize `m.bilibili.com` → `www.bilibili.com` and `m.bilibili.tv` → `www.bilibili.tv`, strip mobile share tracking parameters (`buvid`, `share_*`, `vd_source`, `spm_id_from`, etc.) while keeping `p`/`bvid`/`aid`/`t`, and pre-resolve `b23.tv` / `bili2233.cn` redirects before invoking `yt-dlp`.
  - Add native `BilibiliMediaResolver` (both Android Kotlin and iOS Swift 6 actor) using `finger/spi` (`buvid3`/`buvid4`), `x/web-interface/view`, and WBI-signed `x/player/wbi/playurl` (`fnval=1&platform=html5&high_quality=1`) progressive MP4 streams with 8 MB bounded HTTP `Range` chunked downloads and automatic backup CDN mirror failover.
  - On Android, add `App.ensureRuntimeReady()` and a `ReentrantReadWriteLock` (`withYtDlpReadLock` / `withYtDlpWriteLock`) so downloads never race async `YoutubeDL.init()`/`FFmpeg.init()` or background `yt-dlp` updates; relax metadata fetch to `-R 3 --socket-timeout 15` and Bilibili downloads to `--retries 10 --fragment-retries 10 --socket-timeout 20`; trigger native Bilibili fallback on both metadata-fetch and download-stage failures.
  - On iOS, add native Bilibili URL detection (`LinkSourceKind.bilibili`), share caption extraction (without clipboard write-back), skip WAF `412` probes in `AutoMediaProbe`, and pass per-candidate HTTP headers (`Referer`, `User-Agent`) into both chunked/progressive downloads and `AVURLAsset` HLS exports.
- **Android & iOS X/Twitter reliability**:
  - Reorder X metadata cascade to `FxTwitter` → `VxTwitter` → `X syndication` (avoiding current `HTTP 403` on syndication), support `fxtwitter.com` / `vxtwitter.com` / `fixupx.com` / `fixvx.com` mirror hosts, parse quote-tweet media (`tweet.quote.media` / `qrt.media_extended`), and pick highest-bitrate MP4 from `variants` (preferring `.mp4` over `.m3u8`, supporting syndication `src`).
  - On Android, add proxy-aware `NetworkUtil.clientFor(...)` (supporting `http`/`https`/`socks5`/`socks4` proxies with optional auth) for X/Bilibili resolvers and direct media downloads; enqueue multi-video X posts individually in `autoDownloadXPost`; relax `XVideoFallback` to support `/video/N`, proxy, resolution/compatibility presets, and private mode; add download-stage fallback in `DownloaderV2` and direct OkHttp streaming for progressive `video.twimg.com` MP4s.

## [Harbor 2.1.4] - 2026-12-28

### Fixed

- **Bilibili CDN bounded chunk downloads (`HTTP 567` / `HTTP 403`)**: Force `--http-chunk-size 10M` and bypass `aria2c` for Bilibili page and CDN requests (`bilibili.com`, `b23.tv`, `bili2233.cn`, `bilibili.tv`, `bilivideo.com`, `bilivideo.cn`, and `Bili*` extractor fallbacks) so yt-dlp's native `HttpFD` sends bounded `Range` headers accepted by both Tencent EdgeOne (`HTTP 567` without `Range`) and Akamai (`HTTP 403` without `Range`, with open-ended `Range: bytes=0-`, or with oversized `100M` ranges).
- **Bare Bilibili host & HTTP normalization**: Canonicalize `bilibili.com` → `www.bilibili.com`, `bilibili.tv` → `www.bilibili.tv`, and upgrade `http://` (port 80) to `https://` for Bilibili page hosts to eliminate `HTTP 403` metadata failures on bundled `yt-dlp 2025.11.12`.
- **Bilibili share captions & clipboard extraction**: Add bare Bilibili link matching (`b23.tv`, `bilibili.com`, `bili2233.cn`) and trailing Chinese punctuation trimming in `findURLsFromString`; extract clean URLs in `InputUrlDialog` via `submitInputUrlAction` instead of passing captions verbatim to `yt-dlp`; allow Bilibili share captions in `AutoClipboard` without overwriting the user's clipboard (`writeBack = false`).
- **Multi-part Bilibili playlist selection**: Move `--no-playlist` into the `else` branch of `DownloadUtil.fetchVideoInfoFromUrl` so `--playlist-items <index>` is no longer overridden (fixing multi-part downloads that previously always fetched `p01`).
- **Inline subtitle & explicit-null JSON parsing**: Default `SubtitleFormat.ext` / `url` and `Thumbnail.url` to `""` and enable `coerceInputValues = true` on `DownloadUtil.jsonFormat` so Bilibili inline CC subtitles (missing `url`) and explicit `null` maps do not throw `SerializationException`.
- **Skip redundant WAF probes on Bilibili**: Bypass `AutoMediaProbe` `HEAD` / ranged `GET` calls for Bilibili page hosts to avoid triggering WAF `HTTP 412` before opening the download sheet.

## [Harbor 2.1.3] - 2026-12-28

### Changed

- **Full 16 KB ELF page alignment (all 4 ABIs retained)**: Upgraded `mmkv` (`1.3.12` → `1.3.17`) and `youtubedl-android` (`0.17.3` → `0.18.1`, adding `libqjs.so` QuickJS engine), eliminating all 4 `Aligned16KB` lint warnings while retaining `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64` support. Every ELF64 `.so` inside the ARM64 APK is verified aligned to `0x4000` (16 KB).
- **In-app auto-update enabled for `RandyVae/Harbor`**: Flipped `UpdateUtil.isReleaseChannelConfigured = true`, declared `REQUEST_INSTALL_PACKAGES` in `AndroidManifest.xml`, added `<external-files-path>` to `provider_paths.xml`, routed unconfigured/F-Droid builds to `AutoUpdateUnavailableDialog` on `AboutPage`, and removed the unused Seal `weblate` constant.
- **Resource & translation cleanup**: Deleted 3 unused legacy Seal drawables (`icons8_matrix.xml`, `icons8_telegram_app.xml`, `seal.xml`) and 68 unreferenced string keys (2,793 entries across 58 `strings.xml` files), and added missing `\n\n%1$s` directory placeholders to `clear_temp_files_info` in `si`, `nn`, `nl`, `nb`, `ms`, and `da` (`UnusedResources: 0`, `StringFormatCount: 0`).

### Fixed

- **Hardened `UpdateUtil`, `UpdateDialog`, and `AppUpdater`**: Filter out `draft` and `preRelease` (on Stable channel) releases and releases without `.apk` assets; parse `tagName` with fallback to `name`; match ABI tokens strictly on `[-.]` boundaries (preventing `x86` from matching `x86_64`) with universal APK fallback; validate HTTP status codes, chunked responses (`contentLength <= 0`), and downloaded APK archive headers via `.part` atomic rename; change `AssetsItem.size` to `Long?`; unify `canRequestPackageInstalls()` permission flows; fix `updateJob` cancellation in `AppUpdater` and `UpdateDialog`.

## [Harbor 2.1.2] - 2026-12-28

### Fixed

- **Rotation & draft URL preservation**: Unify `NavigationDrawer` into a single `ModalNavigationDrawer` structure so rotating across `Compact/Medium ↔ Expanded` no longer tears down the `NavHost` composition tree; hoist `InputUrlDialog` draft URL and selected X media kind into `DownloadDialogViewModel`; preserve edits in `TemplateEditPage` across lazy template emissions and rotation.
- **File opening & sharing MIME resolution**: Add case-insensitive extension-based MIME mapping and `MediaCategory` classification in `FileUtil`; pass `setDataAndType` on `ACTION_VIEW` intents; keep `data = null` with `type`, `EXTRA_STREAM`, and `ClipData` on `ACTION_SEND` intents (fixing broken sharing and invalid `"media/*"` fallback).
- **Remaining M2 bottom sheets**: Migrate `VideoDetailDrawer` and `TaskListPage` creator sheet to M3 `SealModalBottomSheet` (using `LocalWindowInfo` height for split-screen accuracy), remove dead `SealModalBottomSheetM2`/`rememberSheetState`, and synchronize `FormatPage` and `PlaylistSelectionPage` M2 variant dismissal when tapping the top scrim to prevent invisible UI wedges.
- **Downloads history accuracy**: Remove the `.sortedBy { info.filterByType() }` bug pushing new audio downloads to the bottom of history; add `Images` and `GIF` filter chips; replace hardcoded `"video/audio"` multi-select text with pluralized counts across all 4 categories; preserve multi-select state across background updates; save post URLs and local offline thumbnails for downloaded X images.
- **Queue ActionSheet & X GIF previews**: Hide `00:00` / `0.00 MB` metadata when absent, match the `Open file` icon to the media kind, hide open/share buttons when a completed task has no output file path, and extract `animatedGif.poster` / `mediaDetails` thumbnails in `XMediaResolver`.
- **Temp cleanup safety**: Restrict `cacheDir` cleanup to `config*.txt` (no longer wiping Coil image caches) and explicitly clean `.harbor-x-staging` inside `videoDownloadDir` and `privateDownloadDir`.
- **Reliability & leaks**: Destroy `WebView` on dispose, replace literal `"null"` page titles with `websiteUrl` + ellipsis, move `CookieManager.flush()` off the main thread, normalize schemeless URLs in `CookieGeneratorDialog`, close SQLite DB/cursor with `.use {}` and guard blank `hostKey` in `DownloadUtil.getCookieListFromDatabase`.
- **Notifications & settings**: Replace upstream `ic_stat_seal` cartoon icon with Harbor monochrome `ic_stat_harbor` (eliminating the `VectorPath` warning), update notification group ID to `harbor.download.notification`, attach default `MainActivity` `contentIntent` and per-notification `requestCode`, cap error report extras at `16 KB`, add empty state and blank-URL guard on `TaskListPage`, auto-navigate back on missing `TaskLogPage` task, show `AutoUpdateUnavailableDialog` on unconfigured `AboutPage` taps, remove upstream Seal Weblate hint from `LanguagesPage` and fix stale locale selection & loop bounds, add upstream `Seal (GPLv3)` to `CreditsPage`, and fix `auto_update_disabled_msg` format mismatches in `zh-rCN`/`zh-rTW`.

## [Harbor 2.1.1] - 2026-12-28

### Changed

- **Bottom sheet spacing & polish**: Cap `SealModalBottomSheet` height to keep generous top clearance above the sheet (`statusBar + 88dp` on portrait phones, `78%` max height ratio, `640dp` max width), compact the `Header` into a `36dp` icon badge with `titleLarge` SemiBold typography, align New Download Task controls on a single `24dp` gutter, switch `X media` options to `FlowRow` `FilterChip`s at `fontScale >= 1.3`, lift inner sheet cards to `surfaceContainerHigh`, remove redundant `imePadding()`, align `ExpandableTitle` and `ActionSheet` gutters, add `SizeTransform` across sheet state transitions, and replace the M2 `NavigationBarSpacer` dead layout and debug preview.
- **Home screen visual refinement**: Fix the mismatched status-bar background strip by keeping `Scaffold` full-bleed, make system navigation bars fully transparent without contrast scrims, unify the header menu icon, clipboard card, filter bar, summary header, and queue cards on a `20dp` grid (`16dp` at `fontScale >= 1.3`) with a consistent `14dp` vertical rhythm via `DistributedSelectionGroupRow` (wrapping cleanly across rows at large font scales), initialize `showDialog` from current sheet state, hide the empty quick-link row in `InputUrlDialog` when no link chips apply, increase `Preset`/`Custom` card spacing to `10dp`, drop extra FAB padding, move the empty state to a balanced upper-center position, give `SubHeader` a visible `surfaceContainerLow` background in light theme, unify card corner radii and corner badge insets (`8dp`), localize `gif_count` plurals, and remove the semantics override hiding the clipboard switch status from TalkBack.

### Fixed

- Fix `Video #1: null` / `Audio #1: null` labels in the task action sheet when `formatNote` is absent.
- Recompute stable task IDs when enqueuing playlist selections with updated preferences.
- Add `PendingIntent.FLAG_UPDATE_CURRENT` on progress notification cancel intents.
- Update `UpdateUtil` repository owner/name constants to `RandyVae/Harbor`.

### Performance

- **Startup**: Disable Koin logger in release builds, defer `mkdirs()` off the main thread, lazily initialize Room in `DatabaseUtil`, switch `templateListStateFlow` to `SharingStarted.Lazily` and remove blocking `getTemplate()` calls from `ConfigurePage`, avoid eager `CookiesViewModel` creation at launch, skip `setLanguage` when following system default, and ship ART `baseline-prof.txt` rules.
- **Downloads & resolution**: Introduce `NetworkUtil.sharedClient` connection pooling shared across `XMediaResolver`, `DownloadUtil`, `AutoMediaProbe`, and `UpdateUtil`; add a 60-second in-memory cache and tighter failover timeouts (`4s`/`7s`/`9s`) in `XMediaResolver`; tighten `AutoMediaProbe` timeouts; pass `--no-warnings` to yt-dlp metadata fetches; increase direct image streaming buffer to `128 KB`.
- **Runtime smoothness**: Isolate `CollapsibleHeaderSpacer` in the layout phase with `derivedStateOf` for the header divider to avoid full-page recompositions during scroll; throttle UI progress updates (`100ms`) and notification IPC updates (`500ms`) via `ProgressThrottle`.

## [Harbor 2.1.0] - 2026-12-28

### Security

- Remove the dead legacy sponsor module (`SponsorUtil`, `SponsorData`, `SponsorItem`, `SponsorPage`) and its embedded upstream GitHub token.
- Move generated `cookies.txt` out of shared `cacheDir` into `filesDir/cookies/cookies.txt`, write it only when cookies are enabled, and exclude cookies, Room database, and MMKV files from backup rules (`backup_rules.xml`, `data_extraction_rules.xml`).
- Remove unused `REQUEST_INSTALL_PACKAGES` permission, explicitly mark `NotificationActionReceiver` as `exported="false"`, and log full yt-dlp commands only in debug builds.
- Enforce a 100 MB size cap and reject `image/svg+xml` on direct image downloads.

### Fixed

- **Navigation drawer & smoothness**: Remove hardcoded `360.dp` width from `ModalDrawerSheet` so narrow screens retain a tappable scrim; remove the conflicting `BackHandler` shadowing Material 3 predictive back; track `drawerState.targetValue == Open` for gestures; run drawer item navigation strictly after dismissal completes; memoize `TonalPalettes`, theme color schemes, and Coil `ImageRequest`s; update status and navigation bar appearance via `WindowCompat.getInsetsController`.
- **Duplicate X video downloads**: Stage yt-dlp X video downloads in `.harbor-x-staging/<uuid>` and atomically move completed outputs with ` (2)` collision disambiguation so re-downloading the same post always produces a new file path without silently skipping.
- **Download engine concurrency & history**: Launch `download()` and `execute()` lazily on `Dispatchers.IO` before transitioning to `Running`; lock `doYourWork()` and safely guard task lookups; allow cancelling in-flight tasks before process registration; strip transient progress fields from MMKV backup snapshots; guard backup restore against overwriting newly enqueued tasks; fix swapped fetch/download error notification strings; record X images, GIFs, direct media, and fallback videos in Download History.
- **Other bugs**: Respect the Audio/Video toggle in playlist and multi-URL confirmation; preserve selected auto-generated captions; close `FormatPage` cleanly when formats are empty; fix `FormatItem.containsAudio()`; fix `DatabaseUtil` backup template import filtering; isolate concurrent custom command `config_*.txt` files; avoid `--download-archive` substring false positives; close streams and retain temp files on failed SD-card moves; remove `MainActivity` `App.context` overwrite and handle cold-start `ACTION_VIEW`; remove `QuickDownloadActivity` overlay window type and unconditional service bind; chain the previous `UncaughtExceptionHandler`; protect `YtdlpUpdater` while `DownloaderV2` tasks are active; fix `AppearancePreferences` initial pager index and `SavedUrlDialogImpl` dismissal; restore `SourceFile,LineNumberTable` in Release R8; add stable `@SerialName` annotations to serialized `Task` types; validate pre-release `build` numbers in `Version.kt`.

### Changed

- Unify X media selection into a 4-segment `Auto | Video | Images | GIF` control, enable IME Go submission, disable empty-URL submission, and preserve manual media choice when editing whitespace.
- Hide `0:00` / `0.00 MB` badges on media without duration or size, show completion icons matching the media type, improve light-mode card separation, clamp card titles, show percentages on grid cards, and allow direct row taps in queue list view.
- Refresh download preferences when opening the sheet, make the entire clipboard automation card toggleable, rename the duplicate drawer section to `Quick settings`, and stop counting unresolved tasks as audio.
- Add light-mode high-contrast tokens, restore TalkBack reachability on history menus and theme pickers, and enlarge sub-48dp touch targets.
- Point About and Troubleshooting links to `RandyVae/Harbor`, remove Seal community links, disable the unconfigured auto-update toggle, complete Traditional Chinese Harbor strings, and retire unreachable legacy v1 UI pages and harmful upstream GitHub workflows.

## [Harbor 2.0.5] - 2026-12-28

### Fixed

- Remove the legacy sponsor entry from the navigation drawer and let system back gestures dismiss the open drawer.
- Detect direct image, GIF, and video links from URL paths and response MIME types before starting an automatic clipboard download.
- Inspect X post media metadata on share, paste and clipboard downloads so photos and animated GIFs use their matching download paths.
- Show a separate GIF count and avoid duplicate video tasks for GIF attachments.
- Ignore late download callbacks after a task has been removed from the queue.

## [Harbor 2.0.4] - 2026-12-27

### Changed

- Redesign the download home with a clear clipboard automation card, a calmer empty state, and filters shown only when the queue has items.
- Explain automatic clipboard behavior and confirm when Harbor picks up a copied link.

### Fixed

- Include every task media and preference field in collision-resistant queue IDs, preventing multiple X photos or differing task settings from colliding.

## [Harbor 2.0.3] - 2026-12-27

### Fixed

- Generate collision-resistant IDs for direct X media tasks so multi-photo posts cannot give the download grid duplicate item keys.

## [Harbor 2.0.2] - 2026-12-27

### Fixed

- Show saved file sizes for completed direct X photos and GIFs in the queue.

## [Harbor 2.0.1] - 2026-12-27

### Added

- Start downloads automatically when the queue gains focus or a new supported link is copied. A persistent switch disables automatic clipboard access.
- Clean standalone X post links in the clipboard without replacing captions. Ignore sensitive clips, task copies, and repeated links.
- Route copied X photo permalinks through the direct image resolver and keep copied X video links playable even when audio-only was previously selected.

### Changed

- Refresh the Material 3 queue with the Harbor dove, a single manual action, and layouts adapted for large text, short windows and dark theme.
- Keep manual format selection active and show retry controls if automatic image resolution fails.

## [Harbor 2.0.0] - 2026-12-26

### Added

- Select video, image, or animated GIF from both shared X links and pasted X links.
- Recover eligible single-video X posts through validated public MP4 metadata when yt-dlp metadata lookup fails.

### Fixed

- Preserve separate X video audio regardless of a previously saved audio-only preference.
- Return real standalone image and video output paths to the download queue.
- Stage X media downloads before publishing each completed file, and avoid overwriting a previous download.
- Keep shared-link parsing, animation dismissal, and accessibility actions reliable across replacements and window recreation.
- Move X downloads to short UTF-8-safe filenames and capture merged output paths from yt-dlp.

### Changed

- Update Compose Material 3 dependencies and app UI to Android 17 API 37.2.
- Add Android 17 instrumentation coverage for share intent dispatch, activity recreation, and media output paths.

## [Harbor 2.0.0-alpha.14] - 2026-12-26

### Fixed

- Limit X video output filenames so HLS audio/video fragment suffixes remain within Android's per-file name limit.
- Cover the X-specific filename limit with a regression test while leaving other sites unchanged.

## [Harbor 2.0.0-alpha.13] - 2026-12-26

### Fixed

- Select the X video's separate audio HLS stream and merge it into MP4 when a manual format is not selected.
- Keep X video audio when merging manually selected X formats, while preserving the user's MKV output preference.
- Download X HLS fragments serially after Android reported missing fragments with the shared high-concurrency setting.
- Restore the foreground download service required to keep shared-link downloads running after the quick sheet closes.

### Tests

- Cover X format selection and merged output container decisions.
- Verify the Android 17 download foreground service declaration alongside X share routing.

## [Harbor 2.0.0-alpha.12] - 2026-12-26

### Changed

- Target Android 17 (API 37), wrap download filters at large font scales, resize the empty queue on short windows, and respect accessibility for grid/list actions.
- Add regression checks for app-bar fling physics, including cancelled bottom-sheet previews.

### Fixed

- Route incoming X text shares exclusively to the quick-download window so a first-time share launches the post sheet instead of Harbor's home screen.
- Refresh the URL and resolve sheet for repeated X shares instead of leaving the previously shared post in the single-instance window.
- Cancel the previous in-flight X resolution when a new shared post replaces it.

### Tests

- Add Android 17 instrumentation coverage for installed SEND routing, cold shares, and replacing an existing share with another X post.

## [Harbor 2.0.0-alpha.10] - 2026-12-26

### Fixed

- Fall back to FxTwitter and VxTwitter metadata when X syndication cannot provide photos or GIFs.
- Keep animated GIF selection separate from regular X videos.

## [Harbor 2.0.0-alpha.9] - 2026-12-26

### Fixed

- Route X video downloads through yt-dlp's Twitter extractor instead of the blocked syndication endpoint.

## [Harbor 2.0.0-alpha.8] - 2026-12-26

### Fixed

- Keep the download sheet open and show the error when X post metadata cannot be fetched.

## [Harbor 2.0.0-alpha.7] - 2026-12-26

### Changed

- Redesign the launcher icon around the original seated seal mascot, with a subtle download mark and adaptive monochrome artwork.

## [Harbor 2.0.0-alpha.6] - 2026-12-26

### Added

- Download public X/Twitter post videos, images, and animated GIFs.
- Select an X media type in the Material 3 download sheet.

### Changed

- Rebrand the Android app as Harbor and use a distinct application ID and download folder.
- Keep upstream Seal release checks disabled until a Harbor release channel is configured.
- Refresh the empty download queue and X media counters for Material 3.

## [v2.0.0][2.0.0] - unreleased

### Notable changes from v1.13

- Concurrent downloading
- Download queue
- User interface overhaul
- Large screen support
- Resume failed/canceled download
- Backup & restore unfinished tasks in the download queue
- Select from formats/playlists in Quick Download
- Predictive back animation support for Android 14+
- Bump up minimum API level to 24 (Android 7.0)

## [v1.13.0][1.13.0] - 2024-08-18

### Fixed

- Fix the issue where exported command templates could not be imported in v1.12.x
- Fix an unexpected behavior where multiple formats would be selected

### Change

- Update `youtubedl-android` to v0.16.1
- Update translations

## [v1.12.1][1.12.1] - 2024-04-17

### Added

* Add auto update interval for yt-dlp
* Cookies page now shows the current count of cookies stored in the database

### Fixed

* Intercept non-HTTP(s) URLs opened in WebView
* Videos are remuxed to mkv even when download subtitle is disabled
* Use MD2 ModalBottomSheetLayout in devices on API < 30
* Block downloads when updating yt-dlp

### Known issues

* TextFields(IME) fallback to plain character mode when showing a ModalBottomSheet
* yt-dlp might be broken if you tried to download something while it was
  updating (`bad local file header`). To fix it, you just need to update yt-dlp again

## [v1.12.0][1.12.0] - 2024-04-05

### Added

* Search from download history
* Search from subtitles in format selection page
* Export download history to file/clipboard
* Import download history from file/clipboard
* Re-download unavailable videos
* Download auto-translated subtitles
* Remember subtitle selection for next downloads
* Remux videos into mkv container for better compatibility
* Configuration for not using the download type in the last download
* Improve UI/UX for download error handling
* Add splash screen
* Haptic feedback BZZZTT!!1!

### Changed

* Long pressing on an item in download history now selects it
* Use nightly builds for yt-dlp by default
* Migrate `Slider` & `ProgressIndicator` to the new visual styles in MD3
* Use default display name from system for locales
* Metadata of videos is also embedded in the files now
* A few UI changes that I forgot

### Fixed

* Fix a permission issue when using Seal in a different user profile or private space
* Fix an issue where the text cannot be copied in the menu of the download history
* Display approximate file size for formats when there's no exact value available
* Fix an issue causes app to crash when the selected template is not available
* Custom command now ignore empty URLs, which means you can insert URLs along with arguments in
  command templates
* Fix an issue where some formats may be unavailable when downloading playlists

### Known issues

* TextFields(IME) fallback to plain character mode when showing a ModalBottomSheet
* ModalBottomSheet handles insets incorrectly on devices below API 30

## [v1.11.3][1.11.3] - 2024-01-22

### Added

* Merge multiple audio streams into a single file
* Allow downloading with cellular network temporarily

### Fixed

* App creates duplicated command templates on initialization
* Cannot make video clip in FormatPage

## [v1.11.2][1.11.2] - 2024-01-06

### Added

* Keep subtitles files after embedding into videos
* Force all connections via ipv4
* Prefer vp9.2 if av1 hardware decoding unavailable
* Add system locale settings for Android 13+

### Fixed

* User agent gets enabled when refreshing cookies
* Restrict filenames not working in custom commands

### Changed

* Transition animation should look more smooth now

## [v1.11.1][1.11.1] - 2023-12-16

### Added

* Add `--restrict-filenames` option in yt-dlp
* Add playlist title as an option for subdirectory
* Add more thanks to sponsors

### Fixed

* Fix some minor UI bugs
* Fix an issue causing error when parsing video info

## [v1.11.0][1.11.0] - 2023-11-18

### Added

* Custom output template (`-o` option in yt-dlp)
* Export cookies to a text file
* Make embed metadata in audio files optional
* Add the ability to record download archive, and skip duplicate downloads
* Add cancel button to the download page
* Add input chips for sponsorblock categories
* Add subtitle selection dialog in format page, make auto-translated subtitles available in subtitle
  selection
* Add more thanks to sponsors

### Changed

* Move the directory for storing temporary files to external storage (`Seal/tmp`)
* Change the default output template to `%(title)s.%(ext)s`
* Temporary directory now are enabled by default for downloads in general mode
* Move actions in format page to dropdown menu
* Download subtitles are now available when downloading audio files
* `android:enableOnBackInvokedCallback` is changed to `false` due to compatibility issues

### Fixed

* Fix an issue causes sharing videos to fail on certain devices
* Fix an issue causes uploader marked as null, make uploader_id as a fallback to uploader
* Fix an issue when a user performs multiple clicks causing duplicate navigating behaviors

### Removed

* Custom prefix for output template has been removed, please migrate to custom output template

## [v1.10.0][1.10.0] - 2023-08-30

### Added

**Subtitles**

* Convert subtitles to another format
* Select subtitle language in format selection

**Format selection**

* Display icons(video/audio) on `FormatItem`s
* Split video by chapters
* Select subtitle to download by language names/codes

**Custom commands**

* Create custom command tasks in the Running Tasks page
* Configure download directory separately for custom command tasks
* Select multiple command templates to export & remove

**Cookies**

* Add `CookiesQuickSettingsDialog` for refreshing & configuring cookies in configuration menu
* Add user agent header when downloading with cookies enabled

**Other New Features & UI Improvements**

* Show `PlainToolTip` when long-press on `PlaylistItem`
* Add monochrome theme
* Add proxy configuration for network connections
* Add translations in Swedish and Portuguese

### Fixed

* App crashes when being opened in the system share sheet
* Video not shown in YouTube playlist results
* Cookies cannot be disabled after clearing cookies
* Hide video only formats when save as audio enabled
* Parsing error with decimal value in width/height
* Audio codec preference not works as expected
* Could not fetch video info when `originalUrl` is null

### Changed

**Notable Changes**

* Upgrade target API level to 34 (Android 14)
* Preferred video format changed to two options: Legacy and Quality
* UI improvements to the configuration dialog

**Other Changes**

* Update `ColorScheme`s and components to reflect the new MD3 color roles
* Update youtubedl-android version, added pycryptodomex to the library
* Move Video formats to the bottom of the `FormatPage`
* Notifications now are enabled by default
* Minor UI improvements & changes

## [v1.9.2][1.9.2] - 2023-04-27

### Fixed

* Fix a bug causing Incognito mode not working in v1.9.1
* Fix misplaced quality tags in `AudioQuickSettingsDialog`
* Fix mismatched formats when using Save as audio & Download playlist

## [v1.9.1][1.9.1] - 2023-04-11

### Added

* Add Sponsor page: You can now support this app by sponsoring on GitHub!

### Fixed

* Fix a bug causing warnings not shown in logs of completed custom command tasks
* Fix a bug causing videos not scanned into media library when private mode is enabled

### Changed

* Move the directory for temporary files to `cacheDir`

## [v1.9.0][1.9.0] - 2023-03-12

### Added

* Add Preview channel for auto-updating
* Add an option to update to Nightly builds of yt-dlp
* Add a dialog for F-Droid builds in auto-update settings
* Add a switch for auto-updating yt-dlp
* Add the ability to share files in `VideoDetailDrawer`
* Add a badge to the icon to indicate the count of running processes
* Add a switch for disabling the temporary directory
* Add format & quality preference for audio
* Add custom format sorter
* Add the ability to clip video and audio in `FormatSelectionPage` (experimental)
* Add the ability to edit video titles in `FormatSelectionPage` before downloading
* Add the ability to share the thumbnail url in `FormatSelectionPage`
* Implement a new method to extract cookies from the `WebView` database

### Changed

- Change the operation of open link to long pressing the link button in `VideoDetailDrawer`
- Change the thread number range of multi-threaded download to 1-24
- Change the status bar icon to filled icon
- Change the quick settings for media format in the configuration dialog

### Fixed

- Fix a bug causing high-quality audio not downloaded with YT Premium cookies & YT Music URLs
- UI bug in `ShortcutChip` with long template
- Fix a bug causing empty subtitle language breaks downloads
- Fix an issue causing specific languages not visible in system settings on Android 13+
- Fix a UI bug in the format selection page
- Fix a bug causing app to crash when toasting in Android 5.0
- Fix a UI bug causing LTR texts to display incorrectly in RTL locale environment
- Add legacy app icon for API 21~25

### Known issues

- Cookies may not work as expected in some devices, please try to re-generate cookies after this
  occurs. File an issue on GitHub with your device info when experience errors.

## [v1.8.2][1.8.2] - 2023-02-10

### Fixed

- Trimmed ASCII characters filename
- Unexpected error when downloading multiple video to SD card with quick download
- Error when cropping vertical thumbnails as artwork
- ID conflicts when importing custom templates

### Changed

- Add `horizontalScroll` to `LogPage`
- Revert the URL intent filters

## [v1.8.1][1.8.1] - 2023-02-01

### Fixed

- App crashes when downloading in private mode
- Unexpected ImeActions in TextFields
- Disable SD card download when the directory is not set
- Localized strings for file size texts

## [v1.8.0][1.8.0] - 2023-01-29

### Added

- Download to SD card
- Quick download in parallel
- Task dashboard & log page for custom commands
- Custom shortcuts for command templates
- Subtitle preferences
- Apply `--embed-chapters` for video downloads by default
- New color schemes for UI theming

### Changed

- New transition animation between destinations
- Change `minSdkVersion` to 21 (Android 5.0)
- Accessibility improvements to components
- Revert playlist items limit in v1.7.3
- Scan the download directory to the system media library after running commands
- Change the LongClick operations of `FormatItem` to share the stream URLs

## [v1.7.3][1.7.3] - 2023-01-10

### Fixed

- `Webview` captures Cookies from wrong domains
- Notifications of custom commands remain unfinished status
- App crashes when fails to parse video info for format selection
- App crashes when parsing channel info for playlist download

### Added

- Tips about streams merging in `FormatSelectionPage`

### Changed

- Playlist results are limited to 200 videos

[1.7.3]: https://github.com/JunkFood02/Seal/releases/tag/v1.7.3

[1.8.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.8.0

[1.8.1]: https://github.com/JunkFood02/Seal/releases/tag/v1.8.1

[1.8.2]: https://github.com/JunkFood02/Seal/releases/tag/v1.8.2

[1.9.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.9.0

[1.9.1]: https://github.com/JunkFood02/Seal/releases/tag/v1.9.1

[1.9.2]: https://github.com/JunkFood02/Seal/releases/tag/v1.9.2

[1.10.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.10.0

[1.11.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.11.0

[1.11.1]: https://github.com/JunkFood02/Seal/releases/tag/v1.11.1

[1.11.2]: https://github.com/JunkFood02/Seal/releases/tag/v1.11.2

[1.11.3]: https://github.com/JunkFood02/Seal/releases/tag/v1.11.3

[1.12.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.12.0

[1.12.1]: https://github.com/JunkFood02/Seal/releases/tag/v1.12.1

[1.13.0]: https://github.com/JunkFood02/Seal/releases/tag/v1.13.0

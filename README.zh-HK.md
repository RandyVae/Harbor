<div align="center">

<img src="docs/assets/harbor-hero.png" alt="Harbor Material 3 Android 媒體下載器橫幅" width="100%" />

<br />

<p><strong>基於 yt-dlp、FFmpeg、Aria2c 與 QuickJS 的開源 Material 3 Android 媒體下載器，原生支援公開 X（Twitter）影片、原圖及 GIF 動圖儲存。</strong></p>

<p>
  <a href="README.md">English</a> ·
  <a href="README.zh-CN.md">简体中文</a> ·
  <strong>繁體中文（香港）</strong>
</p>

<p>
  <a href="https://github.com/RandyVae/Harbor/releases/latest"><img src="https://img.shields.io/github/v/release/RandyVae/Harbor?label=Release&color=2E6B56" alt="最新版本" /></a>
  <a href="https://github.com/RandyVae/Harbor/actions/workflows/android_ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/RandyVae/Harbor/android_ci.yml?branch=main&label=CI" alt="Android CI" /></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20%7C%20Target%20API%2037-1F4E3F" alt="Android 7.0+ Target API 37" />
  <img src="https://img.shields.io/badge/16%20KB%20Page%20Size-Ready-2E6B56" alt="支援 16 KB 頁大小" />
  <a href="https://github.com/RandyVae/Harbor/releases"><img src="https://img.shields.io/github/downloads/RandyVae/Harbor/total?label=Downloads&color=3E5C53" alt="總下載量" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-4A5568" alt="GPL-3.0 開源授權" /></a>
</p>

<p>
  <a href="#安裝與更新">安裝與更新</a> ·
  <a href="#介面預覽">介面預覽</a> ·
  <a href="#核心功能">核心功能</a> ·
  <a href="#支援範圍與邊界">支援範圍</a> ·
  <a href="#從原始碼建置">原始碼建置</a> ·
  <a href="#參與貢獻">參與貢獻</a>
</p>

</div>

Harbor 是衍生自開源項目 [Seal](https://github.com/JunkFood02/Seal) 的 Android 媒體下載軟件。它在保留 `yt-dlp` 多網站解析能力及 Material 3 介面設計的基礎上，重點加入 **X（Twitter）影片 / 原圖 / GIF 一體化下載**、**剪貼簿自動偵測排隊**、**Android 17 及 16 KB 頁大小對齊**，以及 **應用內 GitHub Release 自動更新**。

Harbor 採用獨立套裝 ID（`com.harbor.downloader`），可與原版 Seal 同時安裝而不會互相覆蓋。軟件不含廣告或追蹤分析，並以 GPL-3.0 開源發佈。

## 介面預覽

以下截圖均來自正式簽署的 Release R8 版本（`v2.1.2` / `v2.1.3`），於 Pixel 9 Pro Android 17.2 模擬器（`1280x2856`、`480 dpi`）實測擷取。

| 下載佇列與剪貼簿開關 | X 媒體類型選擇器 | 四分類下載紀錄 | 任務操作面板 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-download-queue.png" alt="Harbor 下載佇列與剪貼簿自動下載卡片" width="210" /> | <img src="docs/screenshots/02-x-media-sheet.png" alt="Harbor X 媒體設定彈層" width="210" /> | <img src="docs/screenshots/03-download-history.png" alt="Harbor 四分類下載紀錄頁" width="210" /> | <img src="docs/screenshots/04-task-actions.png" alt="Harbor 任務操作底欄" width="210" /> |

<details>
<summary>查看更多截圖：橫向自適應版面與應用內更新頁</summary>

<br />

| 橫向 / 平板自適應版面（保留草稿連結與媒體選項） | 應用內自動更新檢查 |
| :---: | :---: |
| <img src="docs/screenshots/06-landscape-adaptive.png" alt="Harbor 橫向自適應版面" width="520" /> | <img src="docs/screenshots/05-auto-update.png" alt="Harbor 應用內自動更新頁面" width="210" /> |

</details>

## 核心功能

- **X（Twitter）影片、原圖及 GIF 一體化下載**：分享或複製公開 `x.com` 或 `twitter.com` 帖文連結後，Harbor 會自動辨識媒體類型，並自動清除獨立連結內的 `?s=...&t=...` 追蹤參數；亦提供 `自動 | 影片 | 圖片 | GIF` 一鍵手動切換。相片與 GIF 動圖會以原始畫質直接儲存，不會被當成影片縮圖忽略；分離的 HLS 視訊與音軌會自動合併為 MP4；重複下載同一段影片時會建立 ` (2).mp4` 副本，避免覆蓋既有檔案。當 `yt-dlp` 無法解析個別未索引的公開影片帖文時，Harbor 會嘗試透過已校驗的公開中繼資料回退下載直連 MP4。
- **內置 `youtubedl-android 0.18.1`，支援逾 1,000 個網站**：軟件內嵌 Python、`QuickJS`（`libqjs.so` JavaScript 驗證引擎）、`FFmpeg` 音視訊封裝及轉檔，以及 `Aria2c` 多連線下載。支援播放清單選取、字幕下載、SponsorBlock、自訂檔名範本及完整 `yt-dlp` 命令範本。
- **謹慎克制的剪貼簿自動排隊與系統分享介面**：首頁設有 **剪貼簿自動下載** 開關（預設開啟，可隨時關閉）。只在下載佇列處於前景並取得焦點、且未開啟手動彈窗時檢查剪貼簿，自動略過純文字、系統標示為敏感的剪貼簿內容（`EXTRA_IS_SENSITIVE`）、混雜多條連結的文字及連續重複複製的連結。用戶亦可從任何應用程式直接分享連結至輕量的 `QuickDownloadActivity` 浮動介面快速加入佇列。
- **精細打磨的 Material 3 與大畫面 / 大字體適配**：支援 Monet 動態配色、多組自訂種子色盤、OLED 純黑深色模式、高對比模式及 Edge-to-Edge 沉浸欄。提供 `Compact / Medium / Expanded` 寬畫面及橫向自適應導覽，旋轉裝置時不會遺失正在輸入的連結或已選取的 X 媒體選項；字體放大至 `1.3x+` 時，篩選按鈕會透過 `FlowRow` 自動換行，避免文字被裁切或重疊。下載紀錄頁支援 `音訊 / 影片 / 圖片 / GIF` 四類篩選並顯示離線縮圖。
- **面向 Android 17 的現代架構與私隱保護**：採用 Android 17（`compileSdk 37.2`、`targetSdk 37`）建置，所有 64 位元原生程式庫均完成 `16 KB`（`0x4000`）ELF 頁大小對齊，同時保留 `arm64-v8a`、`armeabi-v7a`、`x86` 及 `x86_64` 四種架構。加入 ART Baseline Profile 加速冷啟動（Pixel 9 Pro 硬件加速模擬器實測 3 次平均約 `300 ms`）。Cookie 單獨存放於應用私人目錄 `filesDir/cookies/cookies.txt`，並與 `mmkv/` 一併排除於雲端備份之外。

## 安裝與更新

### 方法一：從 GitHub Releases 直接下載

前往 [Harbor 最新 Release 頁面](https://github.com/RandyVae/Harbor/releases/latest)，下載對應裝置架構的正式簽署安裝包（大部分 Android 手機請選用 `Harbor-*-generic-arm64-v8a-release.apk`，大小約 `61 MB`）。

安裝後可在 **設定 -> 關於 -> 自動更新** 直接檢查並下載 `RandyVae/Harbor` 的最新發佈版本。下載期間使用 `.part` 暫存檔，並在啟動系統安裝程式前校驗 APK 檔案標頭是否完整。

### 方法二：透過 Obtainium 自動追蹤更新

1. 安裝開源更新工具 [Obtainium](https://github.com/ImranR98/Obtainium)。
2. 新增項目網址：`https://github.com/RandyVae/Harbor`。
3. Obtainium 會自動偵測裝置架構並提示更新。

### 套裝資料與數碼簽署校驗

| 項目 | 數值 |
| --- | --- |
| 套裝 ID（Application ID） | `com.harbor.downloader` |
| 最低系統要求 | Android 7.0（`minSdk 24`） |
| 編譯 / 目標 SDK | `compileSdk 37.2` / `targetSdk 37`（Android 17） |
| 支援架構 | `arm64-v8a`（建議）、`armeabi-v7a`、`x86`、`x86_64` |
| 16 KB 頁大小對齊 | 已驗證（全部 7 個 ARM64 `.so` 均對齊 `0x4000`） |
| 官方簽署憑證 SHA-256 | `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8` |

可使用 Android Build Tools 的 `apksigner` 驗證安裝包簽署是否與官方一致：

```sh
apksigner verify --print-certs Harbor-*-generic-arm64-v8a-release.apk
```

只要輸出的 `SHA-256 digest` 與上表相同，即為 Harbor 官方 RSA-4096 簽署版本，可直接覆蓋升級。

## 支援範圍與邊界

| 來源 / 情況 | 狀態 | 說明 |
| --- | --- | --- |
| `yt-dlp` 支援的逾 1,000 個網站 | 支援 | 由 `youtubedl-android 0.18.1`、`FFmpeg`、`Aria2c` 及 `QuickJS` 驅動。 |
| 公開 X（Twitter）影片 | 支援 | 預設經由 `yt-dlp` 下載（`bv*+ba/b` 合併為 MP4）；個別未索引的公開影片帖文可在校驗後回退直連 MP4。 |
| 公開 X（Twitter）原圖與 GIF 動圖 | 支援 | 透過公開 syndication、FxTwitter 或 VxTwitter 伺服器中繼資料取得原畫質檔案；明確圖片連結解析失敗時提供重試選項。 |
| HTTPS 媒體直連網址 | 支援 | 依網址路徑或伺服器回應 MIME 類型自動分類（`image/*`、`video/*`、`audio/*`、`gif`）。 |
| 需要登入且用戶有權瀏覽的頁面 | 可選 | 用戶可於 **設定 -> Cookies** 自行設定內置 WebView Cookie。 |
| 無權限私密帖文、DRM 加密內容及多影片未索引帖文回退 | 不支援 | Harbor 不會繞過 DRM、付費牆或私密帳戶存取限制。 |

## Harbor iOS 版（iOS 27 · 液態玻璃）

Harbor 現已於 [`ios/`](ios/) 目錄提供原生 **Swift 6 / SwiftUI** iOS 及 iPadOS 軟件（`com.harbor.downloader`），採用 **Xcode 27.3** 與最新 **iOS 27.3 SDK** 建置。

- **原生液態玻璃與動效**：採用 `.glassEffect(_:in:)`、`GlassEffectContainer`、`.glassEffectID` 形變膠囊、`.tabBarMinimizeBehavior(.onScrollDown)`、分離式 `Tab(role: .search)` 搜尋球、`.tabViewBottomAccessory`、縮放轉場（`.navigationTransition(.zoom)`）、`AVPlayer` 影片與音訊播放、動態 GIF 播放及懸浮液態玻璃控制欄。
- **iPhone 與 iPad 雙端自適應**：透過 `.sidebarAdaptable` 於 iPhone 懸浮標籤欄與 iPadOS 27 懸浮膠囊／側邊欄之間流暢切換，媒體庫亦支援自適應多欄網格。
- **裝置端媒體引擎與系統延伸功能**：`HarborCore` 內置公開 X 三源級聯解析（原圖 `name=orig`、1080p MP4 影片、循環動圖於裝置端轉碼為真 `.gif`）、HTTPS 直連／HTML5／HLS 解析、重複下載 ` (2)` 命名、可選遠端 Cobalt／`yt-dlp` JSON 伺服器接入，並提供 **Share Extension** 及 **App Intents**（Siri、捷徑與 Spotlight）。

| 隊列（淺色） | 隊列（深色） | 媒體庫網格 | 加入下載彈層 | iPadOS 27 自適應 |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/ios/01-ios-queue-light.png" alt="Harbor iOS 27 淺色隊列" width="160" /> | <img src="docs/screenshots/ios/02-ios-queue-dark.png" alt="Harbor iOS 27 深色隊列" width="160" /> | <img src="docs/screenshots/ios/03-ios-library.png" alt="Harbor iOS 27 媒體庫網格" width="160" /> | <img src="docs/screenshots/ios/04-ios-add-sheet.png" alt="Harbor iOS 27 加入下載彈層" width="160" /> | <img src="docs/screenshots/ios/05-ipad-adaptive.png" alt="Harbor iPadOS 27 自適應介面" width="210" /> |

建置、單元測試與模擬器驗證步驟請參閱[iOS 開發指南](docs/IOS_DEVELOPMENT.md)。

## 從原始碼建置

系統需求：**JDK 21**、**Android SDK Platform 37.2** 及 **Build Tools 37.0.0**。

```sh
git clone https://github.com/RandyVae/Harbor.git
cd Harbor

# 執行 JVM 單元測試
./gradlew :app:testGenericDebugUnitTest

# 建置 Debug 安裝包
./gradlew :app:assembleGenericDebug

# 執行 Release Lint 檢查
./gradlew :app:lintGenericRelease
```

Release 建置會從已被 `.gitignore` 忽略的本機 `keystore.properties` 讀取簽署設定，切勿把任何密鑰、密碼或 Cookie 檔案提交至版本庫。原始碼入口、除錯步驟及發佈流程可參閱[開發指南](docs/DEVELOPMENT.md)及[交接紀錄](docs/HANDOVER.md)。

## 參與貢獻

無論你熟悉 Kotlin 開發或日常使用 Android 工具，都歡迎加入協助改善 Harbor：

- **回報錯誤或網站解析問題**：請使用 [Bug Report](https://github.com/RandyVae/Harbor/issues/new?template=bug_report.yml) 範本，並附上 Harbor 版本、裝置與系統版本及已複製的錯誤報告。
- **交流想法與裝置實測回饋**：歡迎前往 [GitHub Discussions](https://github.com/RandyVae/Harbor/discussions) 分享於 Pixel、One UI、HyperOS、ColorOS 及 OriginOS 等系統上的體驗。
- **改進翻譯與介面細節**：項目包含 58 套語言資源檔，亦歡迎提交摺疊機、平板適配及無障礙體驗相關的 Pull Request。
- **提交程式碼**：請先查閱 [CONTRIBUTING.md](CONTRIBUTING.md)，並確認 `:app:testGenericDebugUnitTest` 與 `:app:lintGenericRelease` 均已通過。

如果 Harbor 對你有幫助，歡迎為項目加上 **Star**，讓更多 Android 用戶認識這套開源軟件。

## 授權與鳴謝

Harbor 依據 [GNU General Public License v3.0](LICENSE) 開源授權。

本項目衍生自 JunkFood02 及一眾貢獻者維護的 [Seal](https://github.com/JunkFood02/Seal)，並完整保留原項目版權聲明、GPL-3.0 條款以及應用程式內 **關於 -> 致謝** 頁面的上游鳴謝。同時感謝 [yt-dlp](https://github.com/yt-dlp/yt-dlp)、[youtubedl-android](https://github.com/yausername/youtubedl-android)、[FFmpeg](https://ffmpeg.org/)、[aria2](https://aria2.github.io/)、[QuickJS](https://bellard.org/quickjs/) 及 [MMKV](https://github.com/Tencent/MMKV) 等開源項目。

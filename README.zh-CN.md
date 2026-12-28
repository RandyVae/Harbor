<div align="center">

<img src="docs/assets/harbor-hero.png" alt="Harbor Material 3 安卓媒体下载器横幅" width="100%" />

<br />

<p><strong>基于 yt-dlp、FFmpeg、Aria2c 与 QuickJS 的开源 Material 3 安卓媒体下载器，原生支持公开 X（Twitter）视频、原图与 GIF 动图保存。</strong></p>

<p>
  <a href="README.md">English</a> ·
  <strong>简体中文</strong> ·
  <a href="README.zh-HK.md">繁體中文（香港）</a>
</p>

<p>
  <a href="https://github.com/RandyVae/Harbor/releases/latest"><img src="https://img.shields.io/github/v/release/RandyVae/Harbor?label=Release&color=2E6B56" alt="最新版本" /></a>
  <a href="https://github.com/RandyVae/Harbor/actions/workflows/android_ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/RandyVae/Harbor/android_ci.yml?branch=main&label=CI" alt="Android CI" /></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20%7C%20Target%20API%2037-1F4E3F" alt="Android 7.0+ Target API 37" />
  <img src="https://img.shields.io/badge/16%20KB%20Page%20Size-Ready-2E6B56" alt="支持 16 KB 页大小" />
  <a href="https://github.com/RandyVae/Harbor/releases"><img src="https://img.shields.io/github/downloads/RandyVae/Harbor/total?label=Downloads&color=3E5C53" alt="总下载量" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-4A5568" alt="GPL-3.0 开源协议" /></a>
</p>

<p>
  <a href="#安装与更新">安装与更新</a> ·
  <a href="#界面预览">界面预览</a> ·
  <a href="#核心特性">核心特性</a> ·
  <a href="#支持范围与边界">支持范围</a> ·
  <a href="#从源码构建">源码构建</a> ·
  <a href="#参与贡献">参与贡献</a>
</p>

</div>

Harbor 是基于开源项目 [Seal](https://github.com/JunkFood02/Seal) 持续打磨的 Android 媒体下载器。它在保留 `yt-dlp` 全站解析能力与 Material 3 设计语言的基础上，重点补齐了 **X（Twitter）视频 / 原图 / GIF 一体化下载**、**剪贴板自动识别入队**、**Android 17 与 16 KB 页对齐**、以及**应用内 GitHub Release 自动更新**。

Harbor 使用独立包名 `com.harbor.downloader`，可与原版 Seal 同时安装、互不覆盖。无广告、无统计追踪、完全开源（GPL-3.0）。

## 界面预览

以下截图均来自签名 Release R8 正式包（`v2.1.2` / `v2.1.3`），在 Pixel 9 Pro Android 17.2 模拟器（`1280x2856`、`480 dpi`）实测截取。

| 下载队列与剪贴板开关 | X 媒体类型选择器 | 四分类历史记录 | 任务操作面板 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-download-queue.png" alt="Harbor 下载队列与剪贴板自动下载卡片" width="210" /> | <img src="docs/screenshots/02-x-media-sheet.png" alt="Harbor X 媒体配置弹层" width="210" /> | <img src="docs/screenshots/03-download-history.png" alt="Harbor 四分类历史记录页" width="210" /> | <img src="docs/screenshots/04-task-actions.png" alt="Harbor 任务操作底栏" width="210" /> |

<details>
<summary>查看更多截图：横屏自适应布局与应用内更新页</summary>

<br />

| 横屏 / 平板自适应布局（保留草稿链接与媒体选项） | 应用内自动更新检查 |
| :---: | :---: |
| <img src="docs/screenshots/06-landscape-adaptive.png" alt="Harbor 横屏自适应布局" width="520" /> | <img src="docs/screenshots/05-auto-update.png" alt="Harbor 应用内自动更新页面" width="210" /> |

</details>

## 核心特性

- **X（Twitter）视频、原图、GIF 一体化下载**：分享或复制公开 `x.com` / `twitter.com` 帖子链接即可自动识别媒体类型，独立链接自动清理 `?s=...&t=...` 追踪参数；支持 `自动 | 视频 | 图片 | GIF` 一键手动覆盖。单张或多张原图、GIF 动图直接以原生媒体格式保存，不会被误当成视频缩略图；分离的 HLS 视频与音轨自动合并为 MP4；重复下载同一视频会自动生成 ` (2).mp4` 副本而不覆盖。遇到 `yt-dlp` 暂未索引的单视频公开帖时，会自动尝试通过经过校验的公开元数据回退直链 MP4。
- **内置 `youtubedl-android 0.18.1`，覆盖 1,000+ 站点**：打包嵌入式 Python、`QuickJS`（`libqjs.so` JS 挑战引擎）、`FFmpeg` 音视频混流/音频提取以及 `Aria2c` 多线程下载。完整支持播放列表筛选、字幕下载、SponsorBlock、自定义文件名模板与自由 `yt-dlp` 命令模板。
- **更克制的剪贴板自动入队与系统分享面板**：首页内置 **剪贴板自动下载** 开关（默认开启，可一键关闭）。仅在队列处于前台且获得焦点、未打开手动弹窗时读取剪贴板，自动忽略纯文本、系统标记的敏感剪贴板内容（`EXTRA_IS_SENSITIVE`）、混杂多链接文本以及连续重复复制的同一链接。从任意 App 点击「分享 -> Harbor」即可唤起轻量级 `QuickDownloadActivity` 浮层快速入队。
- **打磨过的 Material 3 与大屏 / 大字号适配**：支持 Monet 动态取色、多套自定义主题色、OLED 纯黑深色模式、高对比度模式与 Edge-to-Edge 沉浸栏。支持 `Compact / Medium / Expanded` 宽屏与横屏自适应布局，旋转屏幕不丢失输入中的链接与已选 X 媒体类型；系统字号放大到 `1.3x+` 时筛选芯片自动 `FlowRow` 换行，无截断无重叠。历史记录页按 `音频 / 视频 / 图片 / GIF` 四类筛选并提供离线缩略图预览。
- **面向 Android 17 的现代工程标准与隐私保护**：基于 Android 17（`compileSdk 37.2`、`targetSdk 37`）构建，全部 64 位原生动态库实现 `16 KB`（`0x4000`）ELF 页对齐，同时完整保留 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` 四个架构。内置 ART Baseline Profile 优化冷启动（Pixel 9 Pro 硬件加速模拟器实测 3 次冷启动均值约 `300 ms`）。Cookie 单独存放在应用私有目录 `filesDir/cookies/cookies.txt`，并与 `mmkv/` 一同排除出云端备份。

## 安装与更新

### 方式一：从 GitHub Releases 直接下载

前往 [Harbor 最新 Release 页面](https://github.com/RandyVae/Harbor/releases/latest)，下载对应架构的正式签名包（绝大多数安卓手机选择 `Harbor-*-generic-arm64-v8a-release.apk`，约 `61 MB`）。

安装后可在应用内 **设置 -> 关于 -> 自动更新** 直接检查并下载 `RandyVae/Harbor` 新版本。下载过程使用 `.part` 原子临时文件，并在唤起安装前校验 APK 文件头完整性。

### 方式二：使用 Obtainium 自动追踪更新

1. 安装开源更新追踪工具 [Obtainium](https://github.com/ImranR98/Obtainium)。
2. 添加仓库地址：`https://github.com/RandyVae/Harbor`。
3. Obtainium 会自动匹配你的设备架构并推送新版本更新。

### 包名与签名校验信息

| 项目 | 数值 |
| --- | --- |
| 应用包名（Application ID） | `com.harbor.downloader` |
| 最低系统要求 | Android 7.0（`minSdk 24`） |
| 编译 / 目标版本 | `compileSdk 37.2` / `targetSdk 37`（Android 17） |
| 支持架构 | `arm64-v8a`（推荐）、`armeabi-v7a`、`x86`、`x86_64` |
| 16 KB 页大小对齐 | 已验证（全部 7 个 ARM64 `.so` 均对齐 `0x4000`） |
| 官方签名证书 SHA-256 | `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8` |

下载安装包后，可通过 Android Build Tools 的 `apksigner` 核验签名真伪：

```sh
apksigner verify --print-certs Harbor-*-generic-arm64-v8a-release.apk
```

只要输出的 `SHA-256 digest` 与上表一致，即为 Harbor 官方原版签名（RSA-4096），可放心覆盖升级。

## 支持范围与边界

| 来源 / 场景 | 状态 | 说明 |
| --- | --- | --- |
| `yt-dlp` 支持的 1,000+ 视频/音频站点 | 支持 | 内置 `youtubedl-android 0.18.1`、`FFmpeg`、`Aria2c` 与 `QuickJS`。 |
| 公开 X（Twitter）视频 | 支持 | 默认通过 `yt-dlp` 下载（`bv*+ba/b` 合并为 MP4）；未索引单视频公开帖在校验通过后可回退直链 MP4。 |
| 公开 X（Twitter）原图与 GIF 动图 | 支持 | 读取公开 syndication、FxTwitter 或 VxTwitter 元数据保存原画质文件；显式图片链接解析失败时提供重试按钮。 |
| HTTPS 媒体直链 | 支持 | 根据 URL 文件路径或响应 MIME 类型自动分类（`image/*`、`video/*`、`audio/*`、`gif`）。 |
| 需要登录且本人有权访问的页面 | 可选 | 可在 **设置 -> Cookies** 中自行导入或通过内置 WebView 登录配置。 |
| 无权限私密帖、DRM 加密内容、多视频未索引帖回退 | 不支持 | Harbor 不绕过 DRM、付费墙或私密账号访问限制。 |

## Harbor iOS 版（iOS 27 · 液态玻璃）

Harbor 现已在 [`ios/`](ios/) 目录提供原生 **Swift 6 / SwiftUI** iOS 与 iPadOS 客户端（`com.harbor.downloader`），基于 **Xcode 27.3** 与最新 **iOS 27.3 SDK** 构建。

- **原生液态玻璃与动效**：采用 `.glassEffect(_:in:)`、`GlassEffectContainer`、`.glassEffectID` 形变胶囊、`.tabBarMinimizeBehavior(.onScrollDown)`、分离式 `Tab(role: .search)` 搜索球、`.tabViewBottomAccessory`、缩放转场（`.navigationTransition(.zoom)`）、`AVPlayer` 视频/音频播放、GIF 动图播放与悬浮液态玻璃控制栏。
- **iPhone 与 iPad 双端自适应**：基于 `.sidebarAdaptable` 在 iPhone 浮动标签栏与 iPadOS 27 悬浮胶囊/侧栏之间无缝切换，媒体库支持自适应多列网格。
- **端侧媒体引擎与系统扩展**：`HarborCore` 内置公开 X 三源级联解析（原图 `name=orig`、1080p MP4 视频、循环动图端侧转码为真 `.gif`）、HTTPS 直链/HTML5/HLS 解析、重复下载 ` (2)` 防覆盖命名、可选远程 Cobalt/`yt-dlp` JSON 服务器接入，并配套 **Share Extension** 与 **App Intents**（Siri、快捷指令与聚焦搜索）。

| 队列（浅色） | 队列（深色） | 媒体库网格 | 添加下载弹层 | iPadOS 27 自适应 |
| :---: | :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/ios/01-ios-queue-light.png" alt="Harbor iOS 27 浅色队列" width="160" /> | <img src="docs/screenshots/ios/02-ios-queue-dark.png" alt="Harbor iOS 27 深色队列" width="160" /> | <img src="docs/screenshots/ios/03-ios-library.png" alt="Harbor iOS 27 媒体库网格" width="160" /> | <img src="docs/screenshots/ios/04-ios-add-sheet.png" alt="Harbor iOS 27 添加下载弹层" width="160" /> | <img src="docs/screenshots/ios/05-ipad-adaptive.png" alt="Harbor iPadOS 27 自适应界面" width="210" /> |

构建、单元测试与模拟器验收步骤详见[iOS 开发指南](docs/IOS_DEVELOPMENT.md)。

## 从源码构建

环境要求：**JDK 21**、**Android SDK Platform 37.2**、**Build Tools 37.0.0**。

```sh
git clone https://github.com/RandyVae/Harbor.git
cd Harbor

# 运行 JVM 单元测试
./gradlew :app:testGenericDebugUnitTest

# 构建 Debug 安装包
./gradlew :app:assembleGenericDebug

# 执行 Release Lint 检查
./gradlew :app:lintGenericRelease
```

Release 签名参数从已被 `.gitignore` 忽略的本地 `keystore.properties` 读取，请勿将任何签名文件、密码或真实 Cookie 提交到仓库。代码入口、调试方法与发版流程见[开发指南](docs/DEVELOPMENT.md)与[交接记录](docs/HANDOVER.md)。

## 参与贡献

不管你是 Kotlin 开发者，还是日常爱折腾工具的安卓玩家，都欢迎一起完善 Harbor：

- **反馈 Bug 或站点解析失败**：前往 [Bug Report](https://github.com/RandyVae/Harbor/issues/new?template=bug_report.yml)，附上 Harbor 版本、机型系统版本与报错日志即可。
- **讨论新想法与国产 ROM 实测反馈**：欢迎在 [GitHub Discussions](https://github.com/RandyVae/Harbor/discussions) 分享 Pixel、One UI、HyperOS、ColorOS、OriginOS 等系统上的使用体验。
- **补充翻译与 UI 细节**：项目包含 58 套语言资源文件，也欢迎提交折叠屏/平板适配与无障碍优化 PR。
- **提交代码**：请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，并在提交前确保 `:app:testGenericDebugUnitTest` 与 `:app:lintGenericRelease` 通过。

如果 Harbor 帮到了你，欢迎点一个 **Star**，让更多中文安卓用户看到这个开源项目。

## 开源协议与致谢

Harbor 基于 [GNU General Public License v3.0](LICENSE) 开源。

本项目衍生自 JunkFood02 及贡献者维护的 [Seal](https://github.com/JunkFood02/Seal)，完整保留原作者版权声明、GPL-3.0 协议义务以及应用内 **关于 -> 致谢** 页面中的上游署名。感谢 [yt-dlp](https://github.com/yt-dlp/yt-dlp)、[youtubedl-android](https://github.com/yausername/youtubedl-android)、[FFmpeg](https://ffmpeg.org/)、[aria2](https://aria2.github.io/)、[QuickJS](https://bellard.org/quickjs/) 与 [MMKV](https://github.com/Tencent/MMKV) 等优秀开源项目。

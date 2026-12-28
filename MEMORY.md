# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`main` @ `79f765e1`（2026-12-28），未提交 19 个文件
- 权威记忆文件：
  - `.ai/HANDOFF.md` — 最新交接，最后更新 2026-12-29（今天）
  - `docs/HANDOVER.md` — 项目交接（docs），最后更新 2026-12-28（今天）
  - `AGENTS.md` — Agent 协作规则（自动读取），最后更新 2026-12-28（今天）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-29 00:02 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：Android 基线仍为 Harbor `v2.1.3`（未改动 `app/`、`buildSrc/`、`color/`）；现已新增原生 **Harbor for iOS（iOS 27.3 SDK · Swift 6.4.4 · Liquid Glass）**，位于 `ios/`，含 `HarborCore`、`Harbor`（iPhone + iPad 自适应）、`HarborShareExtension`、`AppIntents` 与 Swift Testing 单元测试。
- 当前阶段：iOS 27 工程、三语本地化（`en` / `zh-Hans` / `zh-HK`）、三态 1024px 图标、单测、双端 Release 构建（`iphoneos27.3` + `iphonesimulator27.3`）以及串行 iPhone 18 Pro + 临时 iPad Pro 13-inch M5 Release 实测（含 3 项公开 X 真链解码校验）全部通过，待提交推送至 `harbor/main`。
- 进行中：无。
- 下一步：可在实体 iPhone / iPad 上签发个人开发证书后复核真机 ProMotion 120Hz 液态玻璃动效、Share Extension 系统菜单与保存到相册权限流程；Android 端后续继续跟进实体机 `gfxinfo` 与 `v2.1.4+` 自升级。
- 阻塞与边界：无阻塞。iOS 端在无 `yt-dlp` 二进制的沙盒下默认支持公开 X 三源解析（含端侧 MP4→GIF）、HTTPS 直链、HTML5/OpenGraph 与 HLS；复杂第三方站点可通过设置中的可选 HTTPS Cobalt/`yt-dlp` 远程服务器扩展。
- 最近一次更新：2026-12-29 by Antigravity (Gemini)。此工作区 `harbor` 为 RandyVae/Harbor，`origin` 为上游 Seal。

## 关键决策（日期 + 决定 + 原因；只追加）

- 2026-12-26：保留上游 Kotlin namespace 以缩小改动面，使用 Harbor 独立 applicationId、应用名称与下载目录；更新检查在 Harbor 发布渠道配置前关闭。
- 2026-12-26：启动器图标按用户指定改为简洁鸽子与穿身箭矢的非血腥线稿，保留薄荷绿底色并提供自适应单色层。
- 2026-12-26：普通 Git 文件将安装包限制在 100 MB 内，通用 APK 约 160 MB，故仓库提供 62 MB arm64 debug 预览包并在 README 标注签名和包名。
- 2026-12-26：错误页遗漏 X 媒体下载动作，X 元数据请求失败时执行异常导致闪退；增加动作到错误报告 URL 的回归测试，并通过模拟器验证 HTTP 403 展示为错误而非崩溃。
- 2026-12-28：完成全面审计整改并发布 Harbor v2.1.0：移除硬编码上游 PAT 的赞助死代码与自动关闭 twitter/403 的 `Issue-Handler.yaml`；X 视频改走 `.harbor-x-staging/<uuid>` 暂存搬移以支持重复下载生成 `(2).mp4`；暂保留 MMKV 1.3.12 以维持 32-bit ABI 构建，16 KB 对齐列为后续决策项。
- 2026-12-28：完成 GitHub 主页与社区门面重构：提供 `README.md`（英）、`README.zh-CN.md`（简中）、`README.zh-HK.md`（港繁）三语旗舰介绍，合成 `docs/assets/harbor-hero.png` 横幅与 6 张 Android 17.2 Pixel 9 Pro 优化截图；清理过时上游 `translations/README-*.md` 与 `fastlane/metadata/android/` 残留并更新为 Harbor 三语元数据；重写 `CONTRIBUTING.md`、`CODE_OF_CONDUCT.md`、`.github/ISSUE_TEMPLATE/*` 与 `PULL_REQUEST_TEMPLATE.md`；开启 GitHub Discussions 并配置 17 个检索 Topics。
- 2026-12-29：新增原生 iOS 27 / iPadOS 27 客户端（`ios/`，XcodeGen 2.46.0 + Xcode 27.3 + iOS 27.3 SDK + Swift 6.4.4 严格并发），完全独立于 Android 源码，采用原生 Liquid Glass、`.sidebarAdaptable`、`.tabViewBottomAccessory`、`.navigationTransition(.zoom)`、Share Extension 与 App Intents。

## 坑与教训（症状 → 原因 → 做法；只追加）

- 2026-12-27：Harbor 2.0.4 发布前通过本机私有配置恢复原 PKCS#12 keystore，Keychain 密码未输出，证书指纹匹配 v2.0.0。Release asset 回拉后的哈希与本地 APK 一致。

- 2026-12-27：2.0.4 通过 Android 17 测试与 R8 构建，但本地没有现有 Harbor keystore，GitHub Actions signing secrets 也为空。已发布 2.0.0 APK 有独立签名证书，因此不能用新 key 给同一 applicationId 做兼容更新，也不发布未签名包。

- 2026-12-26：X 第一次分享显示主页或反复使用旧链接 → MainActivity 和 singleInstance QuickDownloadActivity 同时注册 SEND，QuickDownloadActivity 缺 onNewIntent → 只保留 QuickDownloadActivity 的 text/plain ACTION_SEND 匹配，并在复用窗口时取消旧解析、显示新链接。
- 2026-12-26：API37 两倍字号横屏滤镜被空状态盖住、AppBar fling 无法滚动 → 测试遗漏字形放大窗口组合且 NestedScroll 先更新再计算位移 → 给当前菜单覆盖比自动截断测试，并新增 nested scroll fling 单元测试。
- 2026-12-26：公开 X 原链接 2080826996490199070 在主机 yt-dlp 和 Android 37 Harbor 都实测可解析下载。Android 输出为单视频轨，尚未确认 AAC 音轨是否为源内容所需。

- 2026-12-26：Android 模拟器采用单台串行验证，结束后执行 `adb emu kill`；X 接口 403 限制已记录，不能据单元测试宣称真实下载通过。
- 2026-12-26：公开 X 视频默认请求 `bv*+ba/b`、合并为 MP4，并将 HLS 并发分片限制为 1。Android 17 模拟器实测确认下载文件保留了音频和视频轨。
- 2026-12-26：Alpha.13 仍因长标题加 HLS 音轨 ID 超过 Android 单文件名长度上限而失败。yt-dlp `--trim-filenames` 仅针对 X 视频设置为 120 字符，并新增真实安装包下载回归。Alpha.14 实测通过，HLS 分片能写完，音视频合并后可完全解码。
- 2026-12-26：Harbor 2.0.0 由独立 RSA-4096 发布证书签名，发布 APK 在上传前和从 GitHub 下载后均验签通过，SHA-256 完全一致。签名凭据保存在本机受限权限文件与 Keychain，未纳入仓库或 Release。
- 2026-12-28：移除 `AppEntry.kt` 外层 `BackHandler` 依赖 `ModalDrawerSheet(drawerState)` 时，Android 17 模拟器实测左/右缘返回手势和系统返回键全部失败（2/5，仅遮罩和拖动通过）；改为移除 `ModalDrawerSheet` 重复 `drawerState` 参数并恢复 `BackHandler(enabled = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open)` 后复测 5/5 全通。
- 2026-12-28：API 37 模拟器强制开启 `lavapipe`/`swangle` 软件渲染（`50th gpu percentile: 4950ms`），故模拟器 `gfxinfo` 的高 Janky 比例不代表实体机帧率。
- 2026-12-28：Android `backup_rules.xml` / `data_extraction_rules.xml` 排除 MMKV 目录必须使用 `domain="file" path="mmkv/"` 而非 `sharedpref`。
- 2026-12-28：Android 17.2 `default` 裸 AOSP 镜像会强制启用软件渲染（`lavapipe`/`swangle`），改用 `system-images;android-37.2;google_apis_playstore;arm64-v8a` + `pixel_9_pro` + `hw.gpu.mode=host` 可启用 `Apple M3 Pro` Metal 硬件加速（`user/release-keys`）；另 `pixel_9_pro` AVD 默认 `hw.keyboard=yes`，聚焦输入框不会弹出软键盘，自动化脚本若无条件发送 `KEYCODE_BACK` 会直接关掉底部弹层，须先检查 `mInputShown=true`。
- 2026-12-28：Harbor `v2.1.1` Release R8 在 Pixel 9 Pro Android 17.2 实测冷启动 3 次为 `490 / 198 / 214 ms`（均值 `300 ms`）；X 图片（`72,274 B`）、GIF（`677,295 B`）、视频（`5,906,625 B`）与重复视频 `(2).mp4`（`5,906,625 B`）均正常落盘；ActionSheet 无 `: null`；侧边栏 5 种关闭手势 5/5 通过。
- 2026-12-28：首页 `ClipboardAutomationCard` 与筛选栏原为 `0px` 紧贴且筛选栏左右内缩至 `[67, 1213]`；新增 `DistributedSelectionGroupRow` 并在三处区间统一 `14.0dp`（`42px` @ 480dpi）垂直间距后，实测 `1.0×` 全部对齐 `[60, 1220]`（`20.0dp`）、`1.5×` 全部对齐 `[48, 1232]`（`16.0dp`）且 `Finished` 无截断换行。另实测真 `ROTATION_90`（`Compact ↔ Expanded`）仍会因 `NavigationDrawer` 分支切换清空 `InputUrlDialog` 未提交草稿链接，已记录为后续改进项。
- 2026-12-28：Harbor `v2.1.2` 将 `NavigationDrawer` 合并为单一 `ModalNavigationDrawer` 树并把草稿链接/X 媒体类型托管至 `DownloadDialogViewModel`，在 Pixel 9 Pro Android 17.2 真 `ROTATION_90`（`2856×1280`）及切回竖屏均验证 URL 与 `Video` 选项 100% 保留；同时完成 MIME 分享/打开修复、M2 弹层迁移、下载历史 4 类筛选与排序修正、`ic_stat_harbor` 替换及 `0` Lint 错误 / `0` `VectorPath` 告警（72/72 单测通过）。
- 2026-12-28：无需放弃 32-bit ABI 即可达成 16 KB 页对齐：`com.tencent:mmkv:1.3.17` 与 `io.github.junkfood02.youtubedl-android:0.18.1` 均保留 4 架构且全部 64 位 ELF `PT_LOAD` 对齐 `0x4000`；另 `containsAbiToken` 若将 `_` 作为边界会导致 `x86` 误匹配 `x86_64`，单测捕获后改为仅用 `[-.]` 边界。Harbor `v2.1.3` 单测 74/74 通过、Release Lint 四项目标告警全部归零、实测在线检查更新与 3 项 X 下载均正常。
- 2026-12-29：iOS 27.3 SDK 与 Liquid Glass 实测踩坑：1) `AVAssetExportSession.progress`、`NSItemProvider.loadItem`、`UIPasteboard.detectPatterns` 在 iOS 27 标记弃用，需分别改用 `states(updateInterval:)`、`loadObject(ofClass:)` 与 `hasURLs`；2) `ToolbarSpacer` 是 `ToolbarContent` 而非 `View`，不能放进 `ToolbarItemGroup`；3) `AVURLAsset` 不识别 `.part` 暂存扩展名，需在调用 `GifTranscoder` 前重命名为 `.mp4`（修复后实测生成 561 KB / 36 帧 `600×342` 真 GIF）；4) 深色模式亮薄荷绿 `#4BD4A5` 按钮配纯白文字对比度不足，新增 `HarborTheme.onAccent` 切为深墨绿字 `#07241B`；5) `LazyVGrid` 内的 `LibraryThumbnailImage` 需用 `Color.clear.aspectRatio(4/3)` + `GeometryReader` 严格裁剪防止大图撑歪网格。

## 权威来源（细节以这些文件为准）

| 文件 | 作用 | 最后更新 |
|---|---|---|
| [AGENTS.md](AGENTS.md) | 跨 Agent 自动加载协作规则、远程红线、签名与模拟器规范 | 2026-12-28 |
| [.ai/HANDOFF.md](.ai/HANDOFF.md) | 战术交接中枢、核心文件映射、模拟器自动化避坑与接力指令 | 2026-12-28 |
| [docs/HANDOVER.md](docs/HANDOVER.md) | `v2.1.3` 发布基线、历史问题闭环与验收证据 | 2026-12-28 |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | 代码入口、构建测试、验签与发布约定 | 2026-12-28 |

## 跨 Agent 规则

1. 开工：读本文件 → 按需读权威来源 → 用 `git status`、实际运行核验易变事实。
2. 收工：更新本文件「当前状态」+ 变化的权威记忆文件，然后运行 `python3 ~/.agent-memory/sync.py --project .`。
3. 只追加决策与教训，不改写历史；不写敏感信息；不覆盖未提交的用户成果。

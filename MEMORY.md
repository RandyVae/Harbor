# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`feat/harbor-2.1.0-audit-remediation` @ `b4a13972`（2026-12-28），未提交 61 个文件
- 权威记忆文件：
  - `docs/HANDOVER.md` — 项目交接（docs），最后更新 2026-12-28（今天）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-28 20:11 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：已完成 Harbor 全面代码审计（UI/架构/安全/工程）与阶段 1–3 全量整改，发布 Harbor v2.1.0（ARM64 `versionCode = 201000402`）。
- 当前阶段：已合并至 `main` 并完成 Android 17 (API 37) 模拟器 Release R8 实测与发版。
- 进行中：无。
- 下一步：在实体机复核高刷流畅度；决策是否放弃 32-bit APK 以升级 MMKV 2.x 并跟进 `youtubedl-android` 的 16 KB 内存页对齐版本；视需要清理已退役死代码暴露出的 68 条 `UnusedResources` 与剩余多语言 Seal 残留。
- 阻塞与边界：16 KB 对齐告警（`libaria2c.so`/`libffmpeg.so`/`libpython.so`/`libmmkv.so`）因保留 32-bit MMKV 1.3.12 约束暂未变更；模拟器 API 37 强制软件渲染（lavapipe/llvmpipe），无实体机帧率结论。
- 最近一次更新：2026-12-28 by Antigravity (Gemini)。此工作区 `harbor` 为 RandyVae/Harbor，`origin` 为上游 Seal。

## 关键决策（日期 + 决定 + 原因；只追加）

- 2026-12-26：保留上游 Kotlin namespace 以缩小改动面，使用 Harbor 独立 applicationId、应用名称与下载目录；更新检查在 Harbor 发布渠道配置前关闭。
- 2026-12-26：启动器图标按用户指定改为简洁鸽子与穿身箭矢的非血腥线稿，保留薄荷绿底色并提供自适应单色层。
- 2026-12-26：普通 Git 文件将安装包限制在 100 MB 内，通用 APK 约 160 MB，故仓库提供 62 MB arm64 debug 预览包并在 README 标注签名和包名。
- 2026-12-26：错误页遗漏 X 媒体下载动作，X 元数据请求失败时执行异常导致闪退；增加动作到错误报告 URL 的回归测试，并通过模拟器验证 HTTP 403 展示为错误而非崩溃。
- 2026-12-28：完成全面审计整改并发布 Harbor v2.1.0：移除硬编码上游 PAT 的赞助死代码与自动关闭 twitter/403 的 `Issue-Handler.yaml`；X 视频改走 `.harbor-x-staging/<uuid>` 暂存搬移以支持重复下载生成 `(2).mp4`；暂保留 MMKV 1.3.12 以维持 32-bit ABI 构建，16 KB 对齐列为后续决策项。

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

## 权威来源（细节以这些文件为准）

| 文件 | 作用 | 最后更新 |
|---|---|---|
| [docs/HANDOVER.md](docs/HANDOVER.md) | 发布基线、风险、复现步骤与历史验收证据 | 2026-12-28 |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | 代码入口、构建测试、验签与发布约定 | 2026-12-28 |

## 跨 Agent 规则

1. 开工：读本文件 → 按需读权威来源 → 用 `git status`、实际运行核验易变事实。
2. 收工：更新本文件「当前状态」+ 变化的权威记忆文件，然后运行 `python3 ~/.agent-memory/sync.py --project .`。
3. 只追加决策与教训，不改写历史；不写敏感信息；不覆盖未提交的用户成果。

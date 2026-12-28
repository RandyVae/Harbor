# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`fix/harbor-2.0.5-drawer-media` @ `5f6f3fb4`（2026-12-28），未提交 2 个文件
- 权威记忆文件：
  - 未发现既有记忆文件（本文件即首份记忆）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-28 13:13 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：维护 Harbor Android 17 下载器，提供稳定的 X 下载与清晰的剪贴板自动下载体验。
- 当前阶段：Harbor 2.0.5 的 Android 17 验收完成。发布状态以 GitHub PR #3 和 v2.0.5 Release 为准。
- 进行中：签名 ARM64 APK SHA-256 为 `780a11a1c00e5f3e0c84789fc1cedaccc9155dacb5987e8ddfa7bf272114e73e`，沿用 Harbor 原证书。编译 SDK 37.2，目标 37。67 项 JVM 与 12 项 Debug 仪器测试通过。Release lint 0 错误、183 警告、2 提示。
- 下一步：跟进实体机侧栏帧耗时和重复下载同名视频的表现。
- 阻塞与边界：R8 模拟器实测左右边缘、返回键、拖动、遮罩、横竖屏、窄宽窗口及 X 图片、GIF、视频文件解码。旧视频重复尝试未生成新路径，换新链接后验证。模拟器帧统计 Total frames rendered: 265 / Janky frames: 197 (74.34%)，受渲染方式影响，未承诺无掉帧。未穷举 yt-dlp 站点。整仓格式有存量问题，改动应用和测试文件已通过定向检查。
- 最近一次更新：2026-12-28，Codex。PR #3 的打包内存问题已修正，实测证据见 docs/verification/2.0.5。

## 关键决策（日期 + 决定 + 原因；只追加）

- 2026-12-26：保留上游 Kotlin namespace 以缩小改动面，使用 Harbor 独立 applicationId、应用名称与下载目录；更新检查在 Harbor 发布渠道配置前关闭。
- 2026-12-26：启动器图标按用户指定改为简洁鸽子与穿身箭矢的非血腥线稿，保留薄荷绿底色并提供自适应单色层。
- 2026-12-26：普通 Git 文件将安装包限制在 100 MB 内，通用 APK 约 160 MB，故仓库提供 62 MB arm64 debug 预览包并在 README 标注签名和包名。
- 2026-12-26：错误页遗漏 X 媒体下载动作，X 元数据请求失败时执行异常导致闪退；增加动作到错误报告 URL 的回归测试，并通过模拟器验证 HTTP 403 展示为错误而非崩溃。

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

## 权威来源（细节以这些文件为准）

| 文件 | 作用 | 最后更新 |
|---|---|---|
| （无） | 本文件即首份记忆 | — |

## 跨 Agent 规则

1. 开工：读本文件 → 按需读权威来源 → 用 `git status`、实际运行核验易变事实。
2. 收工：更新本文件「当前状态」+ 变化的权威记忆文件，然后运行 `python3 ~/.agent-memory/sync.py --project .`。
3. 只追加决策与教训，不改写历史；不写敏感信息；不覆盖未提交的用户成果。

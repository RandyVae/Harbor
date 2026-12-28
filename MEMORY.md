# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`fix/harbor-2.0.5-drawer-media` @ `00b4aa31`（2026-12-27），未提交 19 个文件
- 权威记忆文件：
  - 未发现既有记忆文件（本文件即首份记忆）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-28 12:39 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：维护 Harbor Android 17 下载器，提供稳定的 X 下载与清晰的剪贴板自动下载体验。
- 当前阶段：Harbor 2.0.5 侧栏清理、Android 系统返回手势和媒体自动分流已实现；JVM、Android 17 仪器测试、Release/R8 构建已通过，待 GitHub PR 与 Release 发布。
- 进行中：最终 Release ARM64 APK SHA-256 为 `29755da8c6a1cf1301cf33764822cfa6b2a0b43643dba465408c275daf02dd1b`；证书指纹与 Harbor 2.0.4 相同。APK 在 API 37.2 模拟器安装启动，侧栏无赞助入口，系统返回键和左边缘手势均能关闭侧栏。
- 下一步：推送功能分支、合并 PR、创建 v2.0.5 GitHub Release 并挂载 APK 与校验文件。
- 阻塞与边界：64 项 JVM 测试、12 项 Android 17 API 37.2 仪器测试、定向 ktfmt 检查、Release lint 和 R8 构建通过。尚未实测真实 X 图片、GIF、视频端点的全组合下载，也未做实体设备验收。整仓 ktfmt 检查仍报未修改文件格式问题。
- 最近一次更新：2026-12-28，Codex。Android 工程明确使用 compileSdk API 37.2、targetSdk 37。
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

# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`feature/harbor-x-media` @ `d519c445`（2026-12-26），未提交 8 个文件
- 权威记忆文件：
  - 未发现既有记忆文件（本文件即首份记忆）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-26 18:11 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：基于 GPL-3.0 的 Seal Android 项目构建 Harbor，改善 Material 3 界面并支持公开 X/Twitter 视频、图片和 GIF 下载。
- 当前阶段：Harbor 2.0.0-alpha.8 ARM64 debug 包已构建；完整单元测试通过，模拟器复现 HTTP 403 错误后不再闪退。源码和新 APK 待推送至公开仓库。
- 进行中：发布 Harbor 2.0.0-alpha.8 预览包到 `RandyVae/Harbor` 的 main 与 feature 分支。
- 下一步：X syndication 接口恢复可访问后测试公开贴文视频、图片与 GIF 下载；配置 Harbor 自有发布仓库及签名后再启用正式发布更新。
- 阻塞：模拟器与开发环境请求 X syndication 接口均收到 HTTP 403，因此真实帖文媒体下载尚未端到端验证；当前修复确保错误会在界面显示，不会退出应用。
- 最近一次更新：2026-12-26，Codex。修复 `DownloadDialogV2.ErrorPage` 未处理 `DownloadXMedia` 动作而崩溃的问题，新增回归测试，模拟器验证错误页可见且进程存活。APK 直链在当前环境仍可下载并逐字节核对；README 改为直接下载。Harbor 已推送到自己的 GitHub 仓库，没有推送到 Seal 上游仓库。

## 关键决策（日期 + 决定 + 原因；只追加）

- 2026-12-26：保留上游 Kotlin namespace 以缩小改动面，使用 Harbor 独立 applicationId、应用名称与下载目录；更新检查在 Harbor 发布渠道配置前关闭。
- 2026-12-26：启动器图标按用户指定改为简洁鸽子与穿身箭矢的非血腥线稿，保留薄荷绿底色并提供自适应单色层。
- 2026-12-26：普通 Git 文件将安装包限制在 100 MB 内，通用 APK 约 160 MB，故仓库提供 62 MB arm64 debug 预览包并在 README 标注签名和包名。
- 2026-12-26：错误页遗漏 X 媒体下载动作，X 元数据请求失败时执行异常导致闪退；增加动作到错误报告 URL 的回归测试，并通过模拟器验证 HTTP 403 展示为错误而非崩溃。

## 坑与教训（症状 → 原因 → 做法；只追加）

- 2026-12-26：Android 模拟器采用单台串行验证，结束后执行 `adb emu kill`；X 接口 403 限制已记录，不能据单元测试宣称真实下载通过。

## 权威来源（细节以这些文件为准）

| 文件 | 作用 | 最后更新 |
|---|---|---|
| （无） | 本文件即首份记忆 | — |

## 跨 Agent 规则

1. 开工：读本文件 → 按需读权威来源 → 用 `git status`、实际运行核验易变事实。
2. 收工：更新本文件「当前状态」+ 变化的权威记忆文件，然后运行 `python3 ~/.agent-memory/sync.py --project .`。
3. 只追加决策与教训，不改写历史；不写敏感信息；不覆盖未提交的用户成果。

# Harbor · 跨 Agent 记忆

> 本文件是所有 AI Agent（DSH / Codex / Claude / Hermes）进入本项目的统一入口。
> 开工先读本文件，再按「权威来源」读细节；收工前更新「当前状态」。
> 不写 Key、密码、服务器 IP、客户隐私。协议：`~/.agent-memory/PROTOCOL.md`

## 自动摘要（`sync.py` 维护，勿手改）

<!-- AUTO:START -->
- 项目路径：`/Users/itou/Documents/ChatGPT/seal`
- 技术栈：Kotlin / Android / Jetpack Compose / Gradle
- Git：`feature/harbor-x-media` @ `c502aefc`（2026-12-26），未提交 1 个文件
- 权威记忆文件：
  - 未发现既有记忆文件（本文件即首份记忆）
- Codex 全局记忆：该项目 cwd 暂无条目（`~/.codex/memories/` 仅覆盖少数目录）
- 最后同步：2026-12-26 18:34 by `sync.py`
<!-- AUTO:END -->

## 当前状态（Agent 收工前必须更新）

- 当前目标：基于 GPL-3.0 的 Seal Android 项目构建 Harbor，改善 Material 3 界面并支持公开 X/Twitter 视频、图片和 GIF 下载。
- 当前阶段：Harbor 2.0.0-alpha.9 ARM64 debug 包和 X 视频路由修复已推送至公开仓库；完整 12 项 JVM 单测通过，APK 本地与远程哈希一致。
- 进行中：无。
- 下一步：后续评估原需求中的 X 图片与 GIF API 连通性；配置 Harbor 自有发布仓库及签名后再启用正式发布更新。
- 阻塞：本次仅验证 yt-dlp 2026.10.21 对一条公开 X 帖文成功返回 3 个视频格式，未下载媒体文件；实际视频文件传输尚未端到端验证。X 图片/GIF 仍走 syndication resolver，当前环境返回 HTTP 403。
- 最近一次更新：2026-12-26，Codex。X 视频动作改走既有 yt-dlp 下载流水线。Alpha 9 APK 公开直链返回 HTTP 200，远程与本地哈希 `ccb8be62996e310ad43d4899572b6ddd68c4f6aadd9ecad58d03f1481af37097` 相同；提交 `c502aefc` 已推送至 `RandyVae/Harbor` 的 main 与 feature 分支。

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

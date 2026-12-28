# Harbor 交接记录 · Antegrative

**交接日期 2026-12-28。** 按用户要求，Codex 已停止软件开发。本次只整理文档，软件保持已发布的 v2.0.5。接手时请先读[开发指南](DEVELOPMENT.md)，确认当前分支和工作区，再按用户下一步安排开展工作。

## 可复核的发布基线

- [Harbor 仓库](https://github.com/RandyVae/Harbor) 的 main 在交接时为 [9d068560](https://github.com/RandyVae/Harbor/commit/9d0685605da10490613bdb2f9573af576f963c68)，对应 [PR #3](https://github.com/RandyVae/Harbor/pull/3) 和 [v2.0.5 Release](https://github.com/RandyVae/Harbor/releases/tag/v2.0.5)。若 main 后续前移，复现时以标签和发布包为准。
- [下载 v2.0.5 正式 ARM64 APK](https://github.com/RandyVae/Harbor/releases/download/v2.0.5/Harbor-2.0.5-generic-arm64-v8a-release.apk) · 42,178,893 字节 · `com.harbor.downloader` · versionCode `200050402`。发布时回下载文件的摘要与本地产物一致。
- 文件 SHA-256 为 `780a11a1c00e5f3e0c84789fc1cedaccc9155dacb5987e8ddfa7bf272114e73e`。
- 正式签名证书 SHA-256 为 `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8`。此前原签名已恢复。后续必须沿用原证书以保留直接更新能力，勿用 debug 包或新密钥替代。

## 用户关注的体验

- **导航与动效**。保留薄荷绿底、箭穿鸽子的线稿图标。侧栏已移除赞助入口。打开侧栏后，左右边缘返回都应先关闭侧栏，用户应能立即操作原页面。Android 17 的 SDK 配置已在工程中，实际流畅度仍待验证。
- **自动下载**。复制单条链接后回到前台队列，自动开关开启时应读取、识别并开始下载。关闭开关时不自动入队。保留手动粘贴、分享和类别覆盖。应用不会在后台持续读取剪贴板。
- **X 媒体**。图片、GIF、视频分别走对应下载逻辑。回归需检查实际文件类型和完整解码，尤其要防止把照片当成视频、把动图重复排成两项，以及解析失败时闪退。

## 优先排查的两个问题

### 1. 侧栏关闭与卡顿仍需复现

最终正式包的模拟器记录如下。第一轮五项关闭检测均未通过，第二轮均通过。检测时机、动画是否完成和设备渲染负载需要分开确认，现有记录不足以断定每次失败都发生了界面卡死。

| 运行 | 关闭检测 | gfxinfo 中的卡顿帧 |
|---|---|---|
| v2.0.5 正式包首轮 | 0/5 | 197 / 265，74.34% |
| 同包重试 | 5/5 | 113 / 285，39.65% |
| 较早候选包，降低分辨率、主机渲染暖机后 | 环境不同，单列参考 | 17 / 299，5.69% |

**建议复现步骤**

1. 在 Android 17 上确认系统设置已启用手势导航。原模拟器可用 `adb shell cmd overlay list` 检查 `com.android.internal.systemui.navbar.gestural` 是否启用。只设置 `navigation_mode=2` 可能没有真正切换。
2. 冷启动进入队列。每次重新展开侧栏，分别从屏幕左缘、右缘向内滑动，点击遮罩，拖动侧栏关闭，按系统返回键。每次检查侧栏是否收起、队列是否保留、输入是否恢复。再测中途取消返回手势。
3. 分开记录冷启动和暖机。每组操作前执行 `adb shell dumpsys gfxinfo com.harbor.downloader reset`，完成后执行 `adb shell dumpsys gfxinfo com.harbor.downloader`。同时记录屏幕尺寸、刷新率、渲染方式、系统动画倍率和交互录像。区分手势未触发、关闭耗时过长、自动化过早取样。
4. 优先在实体机复核，覆盖横竖屏、窄宽窗口、放大字体和关闭系统动画。观察抽屉状态与导航栈是否同步。历史[侧栏截图](verification/2.0.5/drawer.png)只能用于静态比对。

### 2. 同一 X 视频再次下载未观察到新路径

[复现帖子](https://x.com/MesoMax919/status/1575560063510810624)已有同名文件，再次尝试两次均未观察到新的文件路径。换用新链接后下载成功。是否跳过、复用、覆盖、失败或仍在排队尚未查明。

1. 在隔离测试目录先记录原文件路径、大小、时间和 SHA-256。保留原文件，重复粘贴同一链接，另测系统分享与自动剪贴板。
2. 对照连续复制相同链接的预期去重规则，记录每种入口是否产生新任务 ID。若已入队，检查队列状态、下载归档命中、输出文件名和最终写入结果。
3. 对比前后文件和 UI 提示。文件路径不变时需核对文件内容与修改时间。换链接成功不能关闭该问题。若帖子已不可用，另选公开可用样本，记录更换原因。

## 既有验收证据

以下均为 v2.0.5 开发与发布期间的记录。本次文档交接没有重跑构建、测试或模拟器。

| 范围 | 已有结果 |
|---|---|
| 本地 JVM / Debug 仪器测试 | 67 项 / 12 项通过 |
| Release lint / ktfmt | 0 错误、183 警告、2 提示。改动文件定向格式检查通过，整仓有存量格式问题 |
| GitHub Actions | [PR #3 的 Android CI 成功](https://github.com/RandyVae/Harbor/actions/runs/52229892657) |
| Android 17 API 37.2 模拟器，正式 R8 包 | 检查过横竖屏及窄宽窗口，保留[自动模式截图](verification/2.0.5/auto.png)和[侧栏截图](verification/2.0.5/drawer.png) |

正式包实测曾生成并完整解码以下公开样本。帖子可能下线或变更，复测时请注明日期、网络和入口。

| 样本 | 当时的文件结果 |
|---|---|
| [图片](https://x.com/kuyacoy/status/1581185279376838657) | JPEG，760 × 926 |
| [动图](https://x.com/pdxdylan/status/2017012886430769609) | GIF，600 × 342，75 帧 |
| [视频](https://x.com/SpaceX/status/2080826996490199070) | 复制粘贴后得到 MP4，1920 × 1080，H.264 视频 242 帧、AAC 音频 382 帧 |

后续复测可对每个样本分别使用系统分享、手动粘贴和自动剪贴板，核对任务数量、类型和文件。若主机已安装 FFmpeg，可将测试文件导出到本机，用以下命令查看轨道并完整解码。将 FILE 指向本次生成的文件。

```sh
ffprobe -v error -count_frames -show_entries stream=codec_name,width,height,nb_read_frames "$FILE"
ffmpeg -v error -xerror -i "$FILE" -map 0:v -map '0:a?' -f null -
```

**覆盖边界**。没有实体机流畅度结论，未穷举所有 yt-dlp 站点、X 混合媒体组合、登录受限内容或网络条件。此前用户同意按 Android 工程范围验收。临时日志与下载媒体未纳入仓库，长期可查的材料为本记录、仓库截图、CI 和发布产物。

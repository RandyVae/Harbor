# Harbor 项目交接记录

**更新日期：2026-12-29。** 当前代码基线与正式发布包均为 **Harbor v2.1.5**（Android 与 iOS 双端同步修复 B 站与推特/X 全场景下载）。新会话开工请依次阅读 [MEMORY.md](../MEMORY.md)、[.ai/HANDOFF.md](../.ai/HANDOFF.md)、本文档及[开发指南](DEVELOPMENT.md)。

## 当前可复核的发布基线（v2.1.5）

- **仓库与远程**：[RandyVae/Harbor](https://github.com/RandyVae/Harbor)（本机远程名 `harbor`）；`origin` 指向只读上游 Seal，严禁向 `origin` 推送。
- **发布版本**：[Harbor v2.1.5 Release](https://github.com/RandyVae/Harbor/releases/tag/v2.1.5)。
- **正式安装包**：`Harbor-2.1.5-generic-arm64-v8a-release.apk` · 约 `61 MB` · 包名 `com.harbor.downloader` · `versionCode = 201050402`。
- **APK SHA-256**：`a7b8e371b907eec216e722ea80126a57db216a095c0d83471456fb77abf412ff`。
- **RSA-4096 签名证书 SHA-256**：`03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8`。所有后续正式发布必须沿用本机忽略配置 `keystore.properties` 中的原密钥，确保用户可覆盖升级。

## 历史 v2.0.5 待查问题（均已闭环）

| 原问题 | 最终结论与根因 | 修复版本 |
| --- | --- | --- |
| 侧栏关闭手势不稳定与 `gfxinfo` 高卡顿 | `AppEntry.kt` 外层补回 `BackHandler` 并合并 `NavigationDrawer.kt` 为单一 `ModalNavigationDrawer` 树后，5/5 关闭手势全通，且真 `ROTATION_90` 不再丢失草稿；原 `74%` 卡顿帧源于裸 AOSP `default` 镜像强制使用 `lavapipe`/`swangle` 软件渲染（`50th gpu=4950ms`），改用 `google_apis_playstore` + `pixel_9_pro` + `-gpu host` 硬件加速后冷启动均值约 `300 ms`。 | `v2.1.0`–`v2.1.2` |
| 同一 X 视频重复下载未见新文件路径 | X 视频改为先写入 `.harbor-x-staging/<uuid>` 再经 `resolveUniqueXMediaTarget` 搬移落盘，重复下载稳定生成 ` (2).mp4` 副本（已在 Release R8 包实测验证）。 | `v2.1.0`–`v2.1.1` |

## 关键迭代记录（v2.1.0 → 当前）

| 版本 / 阶段 | 核心变更 |
| --- | --- |
| `v2.1.0` | 移除含上游 PAT 的赞助死代码与自动关闭 403/twitter 的 `Issue-Handler.yaml`；`cookies.txt` 移入 `filesDir/cookies/` 并修复 `backup_rules.xml` / `data_extraction_rules.xml`（`domain="file" path="mmkv/"`）；修复 X 重复视频下载、侧栏 5/5 返回手势与 `DownloaderV2` 并发取消。 |
| `v2.1.1` | 修复底部弹层顶部安全间距（`statusBar + 88dp`、`78%` 最大高度）与首页 `ClipboardAutomationCard` / 筛选栏 `0.0dp` 紧贴问题（统一 `14.0dp` 垂直间距与 `DistributedSelectionGroupRow` 对齐）；补齐 `baseline-prof.txt`、连接池、`XMediaResolver` 60s LRU 缓存与进度节流。 |
| `v2.1.2` | 统一 `NavigationDrawer` 树并将草稿链接/X 选项托管至 `DownloadDialogViewModel`，真 `ROTATION_90` 验证不丢状态；修复 `ACTION_SEND`/`ACTION_VIEW` MIME 映射；迁移 M2 弹层至 M3 `SealModalBottomSheet`；修复下载历史排序与 4 类筛选（`Audio / Video / Images / GIF`）；替换 `ic_stat_harbor` 单色通知图标并修复 `clearTempFiles` 误删缓存。 |
| `v2.1.3` | 升级 `mmkv 1.3.17` 与 `youtubedl-android 0.18.1`（含 `libqjs.so`），保留全部 4 架构并实现 7/7 ARM64 `.so` `16 KB`（`0x4000`）页对齐；打通 `RandyVae/Harbor` 应用内自动更新（含 `.part` 原子下载、APK 文件头校验与精确 `[-.]` ABI 匹配）；清零 3 个无用图标与 68 个无用字符串键。 |
| GitHub 门面改版（`21748b12`） | 新增 `README.md` / `README.zh-CN.md` / `README.zh-HK.md`、`docs/assets/harbor-hero.png` 横幅与 6 张优化实测截图；清理旧 `translations/README-*.md` 与旧 Seal `fastlane` 元数据；重写 `CONTRIBUTING.md`、`CODE_OF_CONDUCT.md`、`.github/ISSUE_TEMPLATE/*` 与 `PULL_REQUEST_TEMPLATE.md`；开启 GitHub Discussions 并配置 17 个 Topics。 |
| `v2.1.4` | 彻底修复 B 站视频下载：针对腾讯 EdgeOne（无 `Range` 返回 `HTTP 567`）与 Akamai（无/开放式/超大 `Range` 返回 `HTTP 403`）强制 `--http-chunk-size 10M` 并绕过 `aria2c`；裸域名 `bilibili.com` / `bilibili.tv` 规范化补齐 `www.` 并升级 `https://`；修复 B 站带文案 `b23.tv` 分享输入提取与剪贴板识别（不覆写剪贴板）；修复多 P 合集 `--playlist-items` 被 `--no-playlist` 覆盖永远只下 `p01`；放宽 `SubtitleFormat` / `Thumbnail` 默认值并启用 `coerceInputValues = true` 兼容内联 CC 字幕与显式 `null`；跳过 B 站页面 `AutoMediaProbe` `HEAD` 探测避免触发 `HTTP 412`。 |
| `v2.1.5` | Android + iOS 双端同步加固 B 站与推特/X 全场景下载：新增纯原生 `BilibiliMediaResolver`（`finger/spi` + `view` + WBI 签名 `playurl` 720P MP4 + 8 MB `Range` 分块下载与备用 CDN 切换），规范化 `m.bilibili.com` 并剥离追踪参数、预解析 `b23.tv`；Android 补齐 `App.ensureRuntimeReady()` + `ytDlpLock` 读写锁、代理感知 `NetworkUtil.clientFor(...)`、`XMediaResolver` 级联重排（`FxTwitter` → `VxTwitter` → `syndication`）、引用推文视频、`variants` 优先 MP4、多视频拆分入队、下载阶段自动回退及直连 `video.twimg.com` MP4；iOS 完整对齐 `v2.1.5`（含 `LinkSourceKind.bilibili`、分享文案提取、`httpHeaders` 透传至下载与 HLS 导出）。 |

## 最新验收证据（v2.1.5 Release R8 & iOS 27）

| 验证项 | 结果 |
| --- | --- |
| Android JVM 单元测试 | `87/87` 通过（0 失败 / 0 错误 / 0 跳过） |
| Android Release Lint | `Errors/Fatals: 0`、`Aligned16KB: 0`、`UnusedResources: 0`、`StringFormatCount: 0`、`VectorPath: 0` |
| 原生库 16 KB 对齐 | 全部 `7/7` ARM64 ELF64 `.so` `PT_LOAD` 对齐 `0x4000`，保留 4 架构 |
| Android 17.2 Pixel 9 Pro（B 站舞蹈 + 多 P） | `b23.tv` 舞蹈（`BV1ZNfwYWEvZ`，`11,523,318 B`）、`m.bilibili.com` 舞蹈带追踪参数（`BV1ocoQYpE84`，`2,287,988 B`）、多 P `?p=2`（`BV15gSjz5Eh5_p2`，`5,172,527 B`）全部 `ffmpeg -xerror` 解码 `0` 错误 |
| Android 17.2 Pixel 9 Pro（X 回归 & UI） | `/video/1`（`5,906,633 B`，`h264 1920×1080` + `aac`，`ffmpeg -xerror` `0` 错误）、图片（`72,274 B`）、GIF（`677,295 B`）；首页准确汇总 `4 videos, 1 image, 1 GIF` |
| iOS 27（`iPhone 18 Pro` + 双端 Release） | `xcodegen generate` + `xcodebuild test` 全量通过 + `iphoneos` / `iphonesimulator` Release 构建均成功 |

实测公开回归样本与 FFmpeg 解码校验命令（帖子可能随时间变动，复测请记录日期）：

- B 站标准：`https://www.bilibili.com/video/BV1Fs2WzTEqC/`
- B 站短链带文案：`[Bili] https://b23.tv/BV1VB2WztE1U`
- B 站裸域名多分块：`https://bilibili.com/video/BV1qo2LzGE4X`
- B 站多 P 合集（选 P2）：`https://www.bilibili.com/video/BV15gSjz5Eh5/`
- X 图片：`https://x.com/kuyacoy/status/1581185279376838657`
- X 动图：`https://x.com/pdxdylan/status/2017012886430769609`
- X 视频：`https://x.com/SpaceX/status/2080826996490199070`

```sh
ffprobe -v error -count_frames -show_entries stream=codec_name,width,height,nb_read_frames "$FILE"
ffmpeg -v error -xerror -i "$FILE" -map 0:v -map '0:a?' -f null -
```

历史 `v2.0.5` 静态截图仍归档于 `docs/verification/2.0.5/`；最新门面截图位于 `docs/screenshots/01..06-*.png`。

## 后续待办与边界

- **实体机复核**：在实体手机复核 120 Hz 高刷 `gfxinfo` 尾延迟与长列表滚动体感。
- **应用内自升级全流程**：后续发布 `v2.1.4+` 时，在实体机从 `v2.1.3` 完整走一遍应用内下载 -> 校验 -> 覆盖安装。
- **社区反馈跟进**：留意 `RandyVae/Harbor` 的 Issues 与 Discussions，重点关注各品牌国产 ROM（HyperOS / ColorOS / OriginOS / One UI）兼容性及上游 `yt-dlp` 站点变更。
- **覆盖边界**：未穷举全部 1,000+ `yt-dlp` 站点与登录受限/DRM 内容；X 回退仅覆盖校验通过的单视频公开帖。

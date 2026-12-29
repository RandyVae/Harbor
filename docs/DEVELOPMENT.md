# Harbor Android 开发指南

本文对应 [v2.1.5 源码](https://github.com/RandyVae/Harbor/tree/v2.1.5)。接手时先看[交接记录](HANDOVER.md)，了解已发布安装包、测试范围与尚未解决的问题。

## 识别工程与版本

| 项目 | v2.1.5 基线 |
|---|---|
| 应用 | Harbor，基于 [Seal](https://github.com/JunkFood02/Seal)，沿用 GPL-3.0 和上游署名 |
| 安装与源码 | 正式包 `com.harbor.downloader`，Kotlin 命名空间 `com.junkfood.seal` |
| Android | Android 17，compileSdk 37.2，targetSdk 37，minSdk 24 |
| 工具链 | JDK 21，Gradle Wrapper 9.6.0，AGP 9.4.0，Build Tools 37.0.0 |
| 核心依赖 | `youtubedl-android 0.18.1`（含 QuickJS 与新版 FFmpeg）、`MMKV 1.3.17`（64 位 ELF 全量 `16 KB` 对齐） |
| 界面 | Kotlin、Jetpack Compose、Compose BOM 2026.12.00、Material 3 1.5.0 |
| 分发 | generic Release，R8，基础 versionCode 201050400，ARM64 为 201050402 |

以上为该版本使用的配置。后续升级 SDK 时，分别核对编译平台、目标 API、依赖版本和设备系统。界面动效、返回手势和无障碍需要独立验收。

在仓库根目录确认工作区和远程。此工作区的 `harbor` 指向 [RandyVae/Harbor](https://github.com/RandyVae/Harbor)，`origin` 指向上游 Seal。新克隆的远程名称可能不同。推送前核对目标仓库的所有者。

```sh
git status --short --branch
git log -1 --oneline
git remote -v
git rev-parse 'v2.1.5^{commit}'
```

## 从入口跟到输出文件

源码根目录为 [app/src/main/java/com/junkfood/seal](../app/src/main/java/com/junkfood/seal/)。以下路径均相对此目录。

| 用户操作 | 优先阅读 | 观察点 |
|---|---|---|
| 展开或关闭侧栏 | `ui/page/AppEntry.kt`、`ui/page/NavigationDrawer.kt` | Drawer 状态、导航栈、返回手势与遮罩，侧栏不再显示赞助 |
| 查看下载队列 | `ui/page/downloadv2/DownloadPageV2.kt` | 自动下载开关、焦点、任务和 GIF 计数 |
| 从其他应用分享 | `QuickDownloadActivity.kt` | text/plain 的 ACTION_SEND、冷启动、onNewIntent、重建与替换旧请求 |
| 从剪贴板自动下载 | `util/AutoClipboard.kt` | 敏感内容过滤、链接去重与写回标记 |
| 粘贴或改类型 | `ui/page/downloadv2/configure/` 中的 `InputUrlDialog.kt`、`DownloadDialogV2.kt`、`DownloadDialogViewModel.kt` | 输入、解析状态、手动选择和重试 |
| 判断媒体类型 | 同目录的 `AutoMediaKind.kt`、`AutoMediaProbe.kt` 和 `util/XMediaResolver.kt` | 直链路径与 MIME、X 帖子元数据、混合媒体、GIF 去重 |
| 创建任务与回调 | `download/Task.kt`、`download/DownloaderV2.kt` | 任务 ID、排队、取消和旧请求回调 |
| 下载与写入 | `util/DownloadUtil.kt`、`download/XVideoFallback.kt` | 暂存文件、合并音轨、GIF 转码、回退条件与最终路径 |

### 输入与媒体选择规则

1. **剪贴板**。自动开关默认开启。队列位于前台、有焦点且未打开手动下载对话框时检查剪贴板。忽略敏感内容、无链接文本、多个不同链接和连续重复链接。单独的 X 链接清理追踪参数后才可能写回，带文案的内容保留原文。排查自动下载时先确认焦点与去重条件。
2. **分享与粘贴**。默认自动识别，可手动改为视频、图片或 GIF。连续分享两个帖子时要确认第二个请求已替换第一个，旧回调不能覆盖新链接。
3. **媒体解析**。直接 HTTPS 链接可按文件路径或响应 MIME 分类。X 帖子读取公开 syndication、FxTwitter 或 VxTwitter 元数据，按媒体项创建任务。显式照片链接解析失败时提供重试，其他帖子可能转交 yt-dlp。公开接口可用性会变化。
4. **文件输出**。图片直接保存。动图直接取 GIF 或将对应 MP4 转为 GIF。视频由 yt-dlp 处理，必要时合并音轨。公开帖子的视频元数据解析失败时，仅在符合条件且能唯一确定视频时尝试直连 MP4 回退。多视频、手动配置、登录限制等场景需单独检查。

## 本地构建与测试

先安装 JDK 21、Android SDK Platform 37.2、Build Tools 37.0.0、Platform Tools。下列环境变量适用于原开发机的 Homebrew 布局，在其他机器上请替换为实际路径。若 Gradle 选到 Java 17，先检查 `./gradlew --version` 和 IDE 的 Gradle JDK。

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/build-tools/37.0.0:$PATH"
./gradlew --version
./gradlew :app:testGenericDebugUnitTest :app:assembleGenericDebug
./gradlew :app:lintGenericRelease :app:assembleGenericRelease
```

[Android CI](../.github/workflows/android_ci.yml) 在面向 main 的 PR 上运行 JVM 测试、Release lint 与打包。曾遇到打包内存不足，工作流已使用单 worker 和 4 GB JVM 堆。CI 成功不能证明正式签名有效或设备下载成功。

- [JVM 测试](../app/src/test/java/com/junkfood/seal/)可从 AutoMediaKindTest、AutoMediaProbeTest、XMediaResolverTest、XVideoFallbackTest、AutoClipboardLinkTest 和 XMediaOutputFileTest 开始。
- [设备测试](../app/src/androidTest/java/com/junkfood/seal/)包括 AutoClipboardInstrumentedTest、XMediaStorageTest。仅连接一台测试设备时运行 `./gradlew :app:connectedGenericDebugAndroidTest`。正式 R8 包按[交接用例](HANDOVER.md)另测。
- 本机曾用 AVD `harbor_api37_temp`。先用 `adb devices` 和 `emulator -list-avds` 核对，最多运行一台，启动时用 `-no-snapshot`。完成后仅对自己启动并确认序列号的模拟器执行 `adb -s "$SERIAL" emu kill`。

## 正式签名、验包与后续发版

[应用构建脚本](../app/build.gradle.kts)从已忽略的仓库根目录 `keystore.properties` 加载正式签名配置。原证书对应的密钥由维护者通过本机私有配置与 Keychain 管理。不要将凭据、签名文件或含凭据的日志放进 Git、工单或发布附件。缺少原密钥时可继续调试，暂停正式分发。覆盖更新需要沿用原签名和应用 ID。

在上述环境中核对本地 ARM64 产物。检查包名、versionCode、签名证书和文件摘要，预期值见[交接记录](HANDOVER.md)。

```sh
APK=app/build/outputs/apk/generic/release/Harbor-2.0.5-generic-arm64-v8a-release.apk
aapt dump badging "$APK" | head -1
apksigner verify --verbose --print-certs "$APK"
shasum -a 256 "$APK"
```

比较文件摘要时应使用同一份发布产物。重新构建得到的文件可能不同，签名连续性应比较证书指纹。

下次软件发版时同步修改 [Version.kt](../buildSrc/src/main/kotlin/Version.kt) 的 currentVersion 与 [app/build.gradle.kts](../app/build.gradle.kts) 的基础 versionCode，检查 ABI 偏移后的实际构建号。通过 Harbor PR 合入，完成约定的 Android 验收后再创建带注释的版本标签和 GitHub Release。挂载已验签的 ARM64 包，重新下载并比对文件摘要和证书。保留上游许可证与署名。

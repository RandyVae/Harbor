# Harbor

Harbor is an Android media downloader derived from [Seal](https://github.com/JunkFood02/Seal), with a Material 3 interface and support for public X/Twitter video, image, and animated GIF posts.

## Features

- Download media from sites supported by yt-dlp.
- Select video, image, or GIF media from a public X/Twitter post.
- Convert X animated GIF posts to `.gif` with the bundled FFmpeg runtime.
- Use FxTwitter/VxTwitter public metadata APIs for X images or GIFs when X syndication cannot resolve them. These requests send the public post ID without account cookies.
- Use dynamic color, dark theme, and adaptive Compose layouts.

X media access depends on the availability of X's public syndication endpoint. Private posts and media that require account access are not supported by the X-specific image/GIF flow.

## Build

Requirements include JDK 21 and Android SDK Platform 37. The app compiles against Android 17 (API 37) and targets API 37.

```sh
./gradlew :app:testGenericDebugUnitTest
./gradlew :app:assembleGenericDebug
```

The APK is written under `app/build/outputs/apk/generic/debug/`.

## Install the preview build

[Download Harbor 2.0.0-alpha.14 for ARM64](https://github.com/RandyVae/Harbor/raw/refs/heads/feature/harbor-x-media/downloads/Harbor-2.0.0-alpha.14-arm64-debug.apk?download=1).

This is an API 37-targeted, debug-signed preview APK for ARM64 Android devices. Its application ID is `com.harbor.downloader.debug`, so it installs separately from a future release-signed Harbor build.

## License and attribution

Harbor retains the upstream project's GPL-3.0 license. Source code and notices from [JunkFood02/Seal](https://github.com/JunkFood02/Seal) remain attributed to their authors. Harbor uses a distinct application name and application ID.

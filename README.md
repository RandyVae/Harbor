# Harbor

Harbor is an Android media downloader derived from [Seal](https://github.com/JunkFood02/Seal), with a Material 3 interface and support for public X/Twitter video, image, and animated GIF posts.

## Features

- Download media from sites supported by yt-dlp.
- Select video, image, or GIF media from a public X/Twitter post.
- Convert X animated GIF posts to `.gif` with the bundled FFmpeg runtime.
- Use dynamic color, dark theme, and adaptive Compose layouts.

X media access depends on the availability of X's public syndication endpoint. Private posts and media that require account access are not supported by the X-specific image/GIF flow.

## Build

Requirements include JDK 21 and Android SDK Platform 35 or later.

```sh
./gradlew :app:testGenericDebugUnitTest
./gradlew :app:assembleGenericDebug
```

The APK is written under `app/build/outputs/apk/generic/debug/`.

## License and attribution

Harbor retains the upstream project's GPL-3.0 license. Source code and notices from [JunkFood02/Seal](https://github.com/JunkFood02/Seal) remain attributed to their authors. Harbor uses a distinct application name and application ID.

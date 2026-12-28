# Harbor

Harbor is an Android media downloader derived from [Seal](https://github.com/JunkFood02/Seal), with a Material 3 interface and support for public X/Twitter video, image, and animated GIF posts.

[开发指南](docs/DEVELOPMENT.md) · [Antegrative 交接记录](docs/HANDOVER.md)

## Features

- Download media from sites supported by yt-dlp.
- Copy a link, then open the download queue to start automatically. The **Auto** switch is on by default. Turn it off to use manual downloads only.
- Shared and pasted X links default to Auto. Select Video, Image, or GIF to override detection.
- Save standalone X photos and animated GIFs to the download queue without treating them as thumbnails.
- Download the selected X video with yt-dlp and its separate audio stream. If yt-dlp cannot resolve metadata for one unindexed public video post, Harbor can fall back to a validated direct MP4 from public post metadata.
- Use dynamic color, dark theme, edge-to-edge windows, and adaptive Compose layouts.

X video fallback and X photo/GIF support depend on X's public syndication service or public FxTwitter/VxTwitter metadata services. Private posts, account-required posts, ambiguous multi-video fallbacks, and custom video configurations outside the guarded fallback are not covered.

## Clipboard downloads

Copy a single HTTPS media link and open Harbor. The queue checks the clipboard only while it is focused, outside manual download dialogs. Plain text without a link, clips marked sensitive, and multiple different links are ignored. The queue skips consecutive copies of the same link.

A standalone X post link is cleaned of tracking parameters and written back to the clipboard when it changes. Captions are preserved. Automatic mode inspects public post metadata and queues each detected photo, video, or animated GIF with its corresponding downloader. Direct HTTPS media links are classified from their file path or response MIME type. When public metadata is unavailable, explicit photo links show a retry option. Other posts fall back to yt-dlp.

## Build

Requirements include JDK 21 and Android SDK Platform 37.2. The app compiles against Android 17 API 37.2 and targets API 37.

Run ./gradlew :app:testGenericDebugUnitTest, ./gradlew :app:assembleGenericDebug, or ./gradlew :app:lintGenericRelease :app:assembleGenericRelease.

A release build requires a Harbor keystore configured through the ignored local keystore.properties file. Never check that file or the signing key into source control.

## Install

Download the signed ARM64 APK from the [latest Harbor GitHub Release](https://github.com/RandyVae/Harbor/releases/latest). It uses the com.harbor.downloader application ID. Older alpha preview APKs used a separate debug application ID.

## License and attribution

Harbor retains the upstream project's GPL-3.0 license. Source code and notices from JunkFood02/Seal remain attributed to their authors. Harbor uses a distinct application name and application ID.

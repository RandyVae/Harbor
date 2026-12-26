# Harbor

Harbor is an Android media downloader derived from [Seal](https://github.com/JunkFood02/Seal), with a Material 3 interface and support for public X/Twitter video, image, and animated GIF posts.

## Features

- Download media from sites supported by yt-dlp.
- Choose video, photo, or GIF directly from a shared or pasted public X/Twitter post.
- Save standalone X photos and animated GIFs to the download queue without treating them as thumbnails.
- Download the selected X video with yt-dlp and its separate audio stream. If yt-dlp cannot resolve metadata for one unindexed public video post, Harbor can fall back to a validated direct MP4 from public post metadata.
- Use dynamic color, dark theme, edge-to-edge windows, and adaptive Compose layouts.

X video fallback and X photo/GIF support depend on X's public syndication service or public FxTwitter/VxTwitter metadata services. Private posts, account-required posts, ambiguous multi-video fallbacks, and custom video configurations outside the guarded fallback are not covered.

## Build

Requirements include JDK 21 and Android SDK Platform 37.2. The app compiles against Android 17 API 37.2 and targets API 37.

Run ./gradlew :app:testGenericDebugUnitTest, ./gradlew :app:assembleGenericDebug, or ./gradlew :app:lintGenericRelease :app:assembleGenericRelease.

A release build requires a Harbor keystore configured through the ignored local keystore.properties file. Never check that file or the signing key into source control.

## Install

Download the signed ARM64 APK from the [Harbor 2.0.0 GitHub Release](https://github.com/RandyVae/Harbor/releases/tag/v2.0.0). It uses the com.harbor.downloader application ID. Older alpha preview APKs used a separate debug application ID.

## License and attribution

Harbor retains the upstream project's GPL-3.0 license. Source code and notices from JunkFood02/Seal remain attributed to their authors. Harbor uses a distinct application name and application ID.

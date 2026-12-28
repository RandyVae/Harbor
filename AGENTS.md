# Harbor · Agent Collaboration Guide

This file is auto-loaded by coding agents (Antigravity, Codex, Claude Code, DSH, Hermes) when opening this repository. Keep it concise, factual, and free of any secrets.

## 1. Mandatory Onboarding Order

At the start of any new session, read in this order before modifying files:

1. `MEMORY.md` — cross-agent entry point, auto-summary, active status, decisions, and pitfalls.
2. `.ai/HANDOFF.md` — current tactical snapshot, file map for hot paths, and Pixel 9 Pro emulator/automation pitfalls.
3. `docs/HANDOVER.md` — current verified release baseline (`v2.1.3`), closed issues, and verification evidence.
4. `docs/DEVELOPMENT.md` — build commands, test targets, signing checks, and release process.

Then verify live state before trusting old notes:

```sh
git status --short --branch
git log -5 --oneline
git remote -v
```

## 2. Git Remote Redline

- `harbor` -> `https://github.com/RandyVae/Harbor.git` (**ALL pushes, tags, Releases, PRs, and `gh` CLI calls target ONLY `harbor`.**)
- `origin` -> `https://github.com/JunkFood02/Seal.git` (**Upstream read-only reference. NEVER push to `origin`.**)

## 3. Identity, Signing, and Versioning Invariants

- Application ID: `com.harbor.downloader` (installs side-by-side with upstream Seal).
- Kotlin namespace: `com.junkfood.seal` (kept intentionally to minimize diff vs upstream).
- Official RSA-4096 release signing certificate SHA-256: `03aae55426d72096cd51e6814a5febda1b264d294bbe927e652c67b9b82be6b8`.
- Release signing config is loaded from the gitignored local `keystore.properties`. NEVER commit keys, passwords, cookies, or publish re-keyed/unsigned APKs under `com.harbor.downloader`.
- When bumping a release version, update BOTH:
  - `buildSrc/src/main/kotlin/Version.kt` (`currentVersion`)
  - `app/build.gradle.kts` base `versionCode` (ABI splits add `+1` `armeabi-v7a`, `+2` `arm64-v8a`, `+3` `x86`, `+4` `x86_64`; e.g., `v2.1.3` base `201030400` -> ARM64 `201030402`).

## 4. Build, Quality Gates, and Emulator Hygiene

- Toolchain: **JDK 21**, **Android SDK Platform 37.2**, **Build Tools 37.0.0**.
- Required checks for any source change:
  - `./gradlew :app:testGenericDebugUnitTest :app:lintGenericRelease :app:assembleGenericRelease`
  - Verify 16 KB (`0x4000`) ELF `PT_LOAD` alignment on all 64-bit `.so` files in the release APK.
- Emulator testing rules:
  - Always test the **signed Release R8 APK** (never debug-only verification for release sign-off).
  - Run at most 1 emulator at a time, serially. Use `system-images;android-37.2;google_apis_playstore;arm64-v8a` with `pixel_9_pro` and `-gpu host -no-snapshot` (do NOT use bare `default` AOSP image, which forces `lavapipe`/`swangle` software rendering).
  - Stop (`adb emu kill`) and delete temporary AVDs right after verification so 0 emulators stay idle.

## 5. Multilingual Docs & Session Wrap-Up

- When changing user-facing features or release instructions, keep all 3 READMEs synchronized: `README.md` (English), `README.zh-CN.md` (Simplified Chinese), and `README.zh-HK.md` (Hong Kong Traditional Chinese: `軟件`、`網絡`、`項目`、`伺服器`、`記憶體`、`裏`、`着`; never Taiwan terms like `專案`、`軟體`、`網路`、`螢幕`).
- Before ending any substantive task:
  1. Update `MEMORY.md` (`当前状态`, and append new entries to `关键决策` / `坑与教训`).
  2. Update `.ai/HANDOFF.md` (and `docs/HANDOVER.md` / `docs/DEVELOPMENT.md` if the release baseline changed).
  3. Run `python3 ~/.agent-memory/sync.py --project .`.
  4. Commit and push to `harbor` (`main`).

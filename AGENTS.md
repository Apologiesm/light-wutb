# AGENTS.md — Light Wutb

Instructions for OpenCode (or any AI coding agent) to finish building, publishing, and fixing **Light Wutb**.

## What This Project Is
Ultra-light Android YouTube browser shell combining:
- `rust-adblock/` — Rust crate wrapping `adblock-rust` (`0.12`) via `jni` (`0.21`), compiled with `cargo-ndk` into `android/app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64,x86}/liblight_wutb_adblock.so`.
- `android/` — Kotlin + Jetpack Compose Android app using system `WebView` + `AdBlockBridge` JNI + `youtube_clean.js` + daily foreground screen time, videos watched, Shorts watched, and ads blocked tracker (`UsageStatsStore.kt`).
- UI direction: **2026 dark-first obsidian/cobalt — 4-tier tonal obsidian palette (`#04060A` base → `#0A0E16` elevated → `#101724` secondary → `#182233` overlay) separated by luminance shifts + hairline borders, `#2563EB`/`#60A5FA` cobalt accents, thumb-first bottom command dock (Home, Shield stats/blocked count/timer, Download, Reload, PiP) that tucks away in PiP and fullscreen video, sharp `0dp` corners, monospace tabular rolling numerals, physics spring motion (subtle spatial bounce for dock/sheet, zero-bounce effects for colors/opacity), haptic press-sink, cobalt beam loader.** Keep it ultra-light; no glassmorphism blur behind text, no rounded Material blobs, no heavy libraries.
- Fullscreen video: `WutbWebView` `WebChromeClient.onShowCustomView`/`onHideCustomView` → Compose fullscreen `FrameLayout` host in `LightWutbScreen.kt`, hidden system bars, `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` while fullscreen, restored on exit/Back.
- Background playback: `playback/PlaybackCoordinator.kt` (process-wide state + WebView command dispatch), `playback/PlaybackService.kt` (`mediaPlayback` foreground service + `MediaSessionCompat` + MediaStyle notification), `playback/PlaybackActionReceiver.kt` (notification actions), `web/WutbWebView.kt` `MediaJsBridge` (`LightWutbMedia`) and `assets/youtube_clean.js` (visibility override, media state reporting, `__lightWutbMediaCommand`, route reporting via `LightWutbTracker.onRouteChanged`). Setting lives in `data/AppSettings.kt` (`light_wutb_settings` / `background_play_enabled`, default `true`) and is toggled in the stats sheet.
- Downloads: `download/MediaDownloader.kt` resolves streams with NewPipeExtractor `v0.26.5` (JitPack, core-library desugared via `desugar_jdk_libs_nio`, Rhino rules in `proguard-rules.pro`) and enqueues them through `DownloadManager` into `Downloads/LightWutb/`. Download sheet + DOWNLOAD dock action live in `ui/LightWutbScreen.kt`. NewPipeExtractor is GPLv3 — keep the README license note.
- `.github/workflows/build-apk.yml` — Automated GitHub Actions build producing per-CPU APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and `app-universal-debug.apk`.

## Your Job (Agent Checklist)
1. **Verify repository layout:** Ensure `.github/workflows/build-apk.yml`, `rust-adblock/`, and `android/` are all present at the repo root.
2. **Initialize & push to GitHub:**
   - Check if `git` and `gh` (GitHub CLI) are installed.
   - If `git` is missing or the user isn't logged in, guide them or install `git` / `gh` cleanly (`winget install Git.Git GitHub.cli` on Windows) and authenticate (`gh auth login`).
   - Create a GitHub repo named `light-wutb` (if it doesn't exist yet) and push the entire folder including `.github/workflows/build-apk.yml` on branch `main`.
3. **Trigger & monitor GitHub Actions:**
   - Watch **Build Light Wutb APK** via `gh run list` / `gh run watch`.
   - If **any** step fails (Rust `adblock` API version mismatch, `cargo-ndk` flags, Gradle/AGP/Compose compiler mismatch, missing imports, R8 rule issues, etc.), read the exact error with `gh run view --log-failed`, fix the source file minimally, commit, push, and re-watch until the build turns **green**.
4. **Deliver the APKs:**
   - Once green, download the `Light-Wutb-APKs` artifact (`gh run download -n Light-Wutb-APKs`) so the user can install **`app-arm64-v8a-debug.apk`** on their Meizu Lucky 08 (Snapdragon 7s Gen 2) or **`app-universal-debug.apk`** for other phones.

## Key Constraints
- Keep APK tiny and startup fast (no GeckoView, no heavy runtime deps, no bloated libraries).
- Keep all 4 CPU ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) + `isUniversalApk = true`.
- Preserve `UsageStatsStore` (screen time, videos, Shorts, ads blocked), the Rust adblock pipeline, crash recovery, and the razor-sharp obsidian/cobalt UI.
- Emulator smoke test must stay cold-launch safe: never start the playback foreground service or show the notification permission dialog at launch, and keep all existing PASS markers/log lines in `.github/scripts/emulator-smoke-test.sh`. The debug-only `lightwutb_download_selftest` boolean extra runs a non-blocking NewPipeExtractor linkage check in the background.
- Launcher icon pipeline: `python design/prepare_icons.py` reads `design/light-wutb-icon.png` if present, otherwise `design/icon-concept.jpeg`; never edits the source. Regenerates the transparent master, legacy/round mipmaps, adaptive foregrounds, and verifies alpha/halo.

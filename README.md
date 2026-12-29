# Light Wutb

Ultra-light Android YouTube browser shell powered by **Kotlin + Jetpack Compose**, Android's built-in **WebView** (0 MB engine overhead), and Brave's **`adblock-rust`** compiled to a tiny native `.so` library via JNI.

## Supported Processors (ABIs)
The build outputs both ultra-light per-chip APKs and one universal APK:
- **`arm64-v8a`** — Best & smallest for modern 64-bit ARM phones (e.g., **Meizu Lucky 08 / Snapdragon 7s Gen 2**, newer Snapdragon, Dimensity, Exynos, Tensor).
- **`armeabi-v7a`** — Older 32-bit ARM phones.
- **`x86_64` / `x86`** — Intel/AMD emulators, tablets, and Chromebooks.
- **`universal`** — Single APK that works on any Android device above.

## Features Included
- **Rust `adblock-rust` Native Engine** (`rust-adblock/`) compiled for all 4 ABIs with `opt-level = "z"`, LTO, and symbol stripping.
- **YouTube Cleanup & Ad-Skip Script** (`youtube_clean.js`) for hiding mobile ad slots and skipping in-stream ads.
- **Daily Screen Time & Watch Tracker** (`UsageStatsStore.kt`) — locally tracks foreground screen time, unique videos watched (`/watch?v=...`), Shorts/Reels watched (`/shorts/...`), and ads blocked per day. Tap the shield/timer cluster in the bottom command dock to open the animated stats sheet (with a Reset button).
- **2026 Obsidian/Cobalt UI + Motion** — four-tier tonal obsidian palette (`#04060A` OLED base → elevated surfaces), sharp `0dp` corners, hairline borders, `#2563EB`/`#60A5FA` cobalt accents, and a thumb-first bottom command dock (Home, Shield stats with live blocked count + timer, Download, Reload, PiP) that tucks away in PiP and fullscreen video. Spring-physics dock/sheet transitions, haptic press-sink controls, rolling monospace tabular counters, animated cobalt beam loader, and functional Picture-in-Picture (PiP) with native fullscreen video hosting.
- **True Fullscreen Video** — `WebChromeClient.onShowCustomView` / `onHideCustomView` host the player in a full-screen overlay, hide the system bars (`WindowInsetsControllerCompat`), rotate to sensor-landscape, tuck the dock away, and restore everything on exit or Back.
- **Background Playback + Lock-Screen Controls** — a lightweight `mediaPlayback` foreground service publishes a `MediaSessionCompat` notification (Play/Pause/Close) and `youtube_clean.js` keeps YouTube from pausing itself when the page is hidden, so audio keeps playing with the screen off and from the lock screen / Bluetooth controls. Toggle **BACKGROUND PLAY** in the stats sheet (on by default); notification permission is requested lazily the first time playback starts.
- **Built-in Download (Video & Audio)** — the **DOWNLOAD** dock action lights up on `/watch?v=` and `/shorts/` pages and opens a sharp obsidian sheet with VIDEO (best muxed MP4 up to 1080p) and AUDIO (best M4A/M4A+ audio) choices. Streams are resolved on-device with [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (`v0.26.5`) and handed to Android's `DownloadManager`, which writes the finished file to `Downloads/LightWutb/` and shows progress/completion in the notification shade. No download is proxied through the app process.
  - **License note:** NewPipeExtractor is licensed under GPLv3; it is bundled as an unmodified Maven dependency from JitPack.
- **Generated Launcher Icon** — transparent obsidian prism + cobalt beam icon (`design/light-wutb-icon-transparent.png`) produced by `design/prepare_icons.py` using border-connected flood-fill background removal with alpha feathering and color bleed (zero black halo), plus adaptive foreground/background/monochrome layers, themed icon silhouette, and legacy mipmaps from `mdpi` to `xxxhdpi`.
- **Automated GitHub Actions APK Builder** (`.github/workflows/build-apk.yml`) — push to GitHub and download the signed release APKs straight from the **Actions** tab.

## Option 1: Build Automatically on GitHub (Easiest)
1. Push this folder (including `.github/workflows/build-apk.yml`) to a GitHub repo.
2. Open the **Actions** tab and wait for **Build Light Wutb APK** to finish.
3. Download **`Light-Wutb-v1.0.0-Release-APKs`** from Artifacts and install `app-arm64-v8a-release.apk` on your Meizu Lucky 08 (or `app-universal-release.apk` if sharing with unknown devices).

## Option 2: Build Locally
```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk
cd rust-adblock
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -t x86 -o ../android/app/src/main/jniLibs build --release
```
Then open `android/` in Android Studio or run `gradle assembleRelease`.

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
- **2026 Obsidian/Cobalt UI + Motion** — four-tier tonal obsidian palette (`#04060A` OLED base to elevated surfaces), sharp `0dp` corners, hairline borders, `#2563EB`/`#60A5FA` cobalt accents, and a thumb-first bottom command dock (Home, Shield stats with live blocked count + timer, Download, Reload, PiP) that tucks away in PiP and fullscreen video. Spring-physics dock/sheet transitions, haptic press-sink controls, rolling monospace tabular counters, animated cobalt beam loader, and native fullscreen/PiP video hosting.
- **True Fullscreen Video** — `WebChromeClient.onShowCustomView` / `onHideCustomView` host the player in a full-screen overlay, hide the system bars (`WindowInsetsControllerCompat`), rotate to sensor-landscape, tuck the dock away, and restore everything on exit or Back.
- **Native Auto Picture-in-Picture (PiP)** — `MainActivity` syncs `PictureInPictureParams` from live JS media state (`isPlaying`, video size/aspect, title/fullscreen). Android 12+ (API 31+) enables auto-enter PiP for active playback with seamless resize and a clamped aspect ratio (`1:2.39..2.39:1`, supporting 16:9 videos and 9:16 Shorts). Android 8–11 falls back to `enterPictureInPictureMode(...)` on user leave only when media is playing. PiP includes RemoteAction controls (Play/Pause and ±10s seek) routed back to the WebView media element; app chrome hides in PiP and the active video is forced to fill the PiP viewport.
- **Background Playback + Lock-Screen Controls** — a lightweight `mediaPlayback` foreground service publishes a `MediaSessionCompat` notification (Play/Pause/Prev/Next/Close) and `youtube_clean.js` keeps YouTube from pausing itself when the page is hidden, so audio keeps playing with the screen off and from the lock screen / Bluetooth controls. Toggle **BACKGROUND PLAY** in the stats sheet (on by default); notification permission is requested lazily the first time playback starts.
- **Built-in Download (Video & Audio)** — the **DOWNLOAD** dock action lights up on `/watch?v=`, `/shorts/`, and `/playlist?list=` pages and opens a sharp obsidian sheet with MP4 video quality options and an Audio-only (M4A, when available) option. For playlists/albums it can queue all tracks/items. Streams are resolved on-device with [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (`v0.26.5`) and handed to Android's `DownloadManager`, which writes files to `Downloads/LightWutb/Videos/` and `Downloads/LightWutb/Music/` and shows progress/completion in the notification shade. No download is proxied through the app process.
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

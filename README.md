# Light Wutb (Meizu Lucky 08 / Android)

Light Wutb is an ultra-light YouTube and YouTube Music client for Android (Kotlin + Jetpack Compose, system WebView). It uses a native Rust `adblock-rust` engine (JNI) to block ads/trackers at the network layer, a small JS layer for YouTube-specific cleanup, and a matte obsidian UI designed to stay out of the way.

## Release builds (4 APKs)
The GitHub Actions workflow builds signed release APKs (split by ABI + universal):

- **`arm64-v8a`** - modern 64-bit ARM devices (recommended for most phones, including Meizu Lucky 08).
- **`armeabi-v7a`** - older 32-bit ARM devices.
- **`x86_64`** - Android emulators / x86_64 devices.
- **`x86`** - older x86 emulators/devices.
- **`universal`** - single APK that works on supported Android devices (larger).

## What it does
- **Native ad/tracker blocking** - Rust `adblock-rust` engine (`rust-adblock/`, JNI) compiled for `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86` with release-size settings (`opt-level=z`, LTO, stripping, panic=abort). The WebView request interceptor blocks ad/tracker requests before they load.
- **YouTube cleanup** - `youtube_clean.js` hides common mobile ad slots, skips ad playback states when possible, and bridges media state to native playback controls.
- **Browse + player miniplayer** - dual-WebView setup (browse feed + dedicated player WebView) so the feed can stay alive while a video plays. Back minimizes to a draggable miniplayer bar (drag down to dock, drag up/tap to expand, swipe away to dismiss) instead of killing playback.
- **Picture-in-Picture** - native PiP with `PictureInPictureParams` updated from live media state. Android 12+ (API 31+) enables auto-enter PiP for active playback; Android 8-11 uses `enterPictureInPictureMode(...)` on user leave when media is playing. PiP includes Play/Pause and seek actions routed to the active media element.
- **Background playback + lock-screen controls** - `mediaPlayback` foreground service + `MediaSessionCompat` notification (play/pause/next/previous/close) so audio can continue with the screen off or from lock screen/Bluetooth controls. Toggle in Stats (on by default); notification permission is requested only when needed.
- **Built-in downloads** - the download action lights up on watch/shorts/playlist pages and opens a sheet with MP4 video options and an audio-only option (M4A when available). Playlists can queue items. Streams are resolved on-device with NewPipeExtractor and handed to Android `DownloadManager` (saved to `Downloads/LightWutb/Videos/` and `Downloads/LightWutb/Music/`). No download proxy runs inside the app process.
- **Local daily stats** - foreground screen time, unique videos/shorts/tracks, and blocked-request count are stored locally in SharedPreferences and shown in the Stats sheet.
- **Matte obsidian UI** - dark, tonal surfaces separated by luminance and hairline borders, one quiet accent, two font weights, tabular numerals for live counters, and restrained motion. See `DESIGN.md`.

## Notes
- **Minimum Android:** API 26 (Android 8.0). **Target:** API 35.
- **Permissions:** Internet, notifications (Android 13+ for playback controls), foreground media playback service, microphone (only for YouTube voice search permission requests), legacy external storage write only on API 26-28 for downloads.
- **Privacy:** no analytics SDK, no account system. Media plays through YouTube/YouTube Music web surfaces inside system WebView; ad blocking and stats are local.
- **License note:** NewPipeExtractor is GPLv3 and is used as an unmodified Maven dependency.
- **Device support:** APK splits cover the four Android ABIs above. Real-device behavior can still vary by OEM WebView/Android build; playback/PiP issues should be diagnosed with `adb logcat -s LightWutbPip LightWutbPlayback LightWutbWebView`.

## Option 1: Build automatically on GitHub
1. Push this repo to GitHub.
2. Open the **Actions** tab and run/wait for **Build Light Wutb APK**.
3. Download the **`Light-Wutb-v1.0.0-Release-APKs`** artifact (or the release asset). Install `app-arm64-v8a-release.apk` on most modern phones, or `app-universal-release.apk` if unsure.

## Option 2: Build locally
```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk
cd rust-adblock
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -t x86 -o ../android/app/src/main/jniLibs build --release
```
Then open `android/` in Android Studio or run `gradle assembleRelease`.

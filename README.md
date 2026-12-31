<p align="center">
  <img src="docs/media/light-wutb-icon-512.png" alt="Light Wutb app icon" width="160" />
</p>

<h1 align="center">Light Wutb</h1>

<p align="center">
  A lightweight YouTube and YouTube Music client for Android.
</p>

<p align="center">
  <a href="https://github.com/Apologiesm/light-wutb/releases">Releases</a> ?
  <a href="https://github.com/Apologiesm/light-wutb/actions/workflows/build-apk.yml">CI builds</a> ?
  <a href="#download">Download</a> ?
  <a href="#build-from-source">Build from source</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Target-API%2035-2ea44f" alt="Target API 35" />
  <img src="https://img.shields.io/badge/Version-1.1.0-93A6C0" alt="Version 1.1.0" />
  <img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License GPL-3.0" />
</p>

<p align="center">
  <img src="docs/media/banner.jpg" alt="Light Wutb banner" width="900" />
</p>

Light Wutb is a small Android client for YouTube and YouTube Music built with Kotlin, Jetpack Compose, and the system WebView. It focuses on a clean matte interface, native ad/tracker blocking, practical playback controls, and a download flow that stays on-device.

> **Project status:** v1.0.0 APKs are published. This source tree is versioned as v1.1.0 and has CI build/smoke-test coverage, but real-device behavior can still vary by OEM, Android version, and WebView build.

## Preview

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/media/smoke-home-top.jpg" alt="Light Wutb home screen (CI emulator smoke test)" width="320" />
      <br />
      <sub>Home screen (CI emulator smoke test, API 35 x86_64)</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/media/smoke-dock.jpg" alt="Light Wutb bottom dock (CI emulator smoke test)" width="320" />
      <br />
      <sub>Bottom dock / mode switch (CI emulator smoke test)</sub>
    </td>
  </tr>
</table>

<sub>Preview images are real screenshots captured by the GitHub Actions emulator smoke test. They are not mockups, but they are not a substitute for real-device screenshots.</sub>

## Features

- **Native ad/tracker blocking** - A Rust `adblock-rust` engine is compiled as a JNI library for all supported Android ABIs and used by the WebView request interceptor to block ad/tracker requests before they load.
- **YouTube cleanup layer** - A small JavaScript layer (`youtube_clean.js`) hides common mobile ad slots, skips ad playback states when possible, and bridges media state to native playback controls.
- **Browse + player miniplayer** - A dual-WebView setup (browse feed + dedicated player WebView) keeps the feed alive while a video plays. Pressing Back minimizes playback into a draggable miniplayer bar instead of stopping it.
- **Draggable miniplayer** - Drag down to dock, drag up or tap to expand, swipe away to dismiss. The miniplayer uses compact video-fill mode so the playing video stays visible.
- **Picture-in-Picture** - Native Android PiP with dynamic aspect ratio updates from the active video. Android 12+ can auto-enter PiP for active playback; Android 8-11 uses the supported user-leave PiP path.
- **Background playback and lock-screen controls** - A foreground `mediaPlayback` service and `MediaSessionCompat` notification provide play/pause/next/previous/close controls for screen-off or Bluetooth/lock-screen use.
- **Built-in downloads** - On watch/shorts/playlist pages, the download sheet offers MP4 video options and an audio-only option (M4A when available). Streams are resolved on-device with NewPipeExtractor and downloaded via Android `DownloadManager`.
- **Local daily stats** - Foreground screen time, unique videos/shorts/tracks, and blocked-request count are stored locally in SharedPreferences and shown in the Stats sheet.
- **Matte obsidian UI** - Dark tonal surfaces, hairline borders, one quiet accent, two font weights, tabular numerals for live counters, and restrained motion. Design notes: [`DESIGN.md`](DESIGN.md).

## Download

Download APKs from the **[Releases page](https://github.com/Apologiesm/light-wutb/releases)**. The latest published release is v1.0.0. Source changes for v1.1.0 are in this repository and should be built from CI or source until a v1.1.0 release is published.

### Which APK should I install?

| APK | Who should use it |
| --- | --- |
| `app-arm64-v8a-release.apk` | Most modern Android phones and tablets (64-bit ARM). **Recommended for most users.** |
| `app-armeabi-v7a-release.apk` | Older 32-bit ARM Android devices. |
| `app-x86_64-release.apk` | Android emulators / x86_64 devices (some Chromebooks or PC emulators). |
| `app-x86-release.apk` | Older x86 Android emulators/devices. |
| `app-universal-release.apk` | Works on all supported ABIs above. Larger download; use this if you are not sure. |

All APKs are built from the same source and release workflow.

### Install

1. Download the APK that matches your device.
2. Open it on your Android device and allow installation from your browser/file manager if prompted.
3. Launch **Light Wutb**.

### Checksums and upgrades

- Release builds include a `SHA256SUMS.txt` file next to the APK assets.
- After downloading an APK and `SHA256SUMS.txt`, verify the file on desktop:

  ```bash
  sha256sum -c SHA256SUMS.txt
  ```

  On Windows PowerShell, you can also compare a single file hash:

  ```powershell
  Get-FileHash .\app-arm64-v8a-release.apk -Algorithm SHA256
  ```

- Android only installs an update over an existing app when the APK is signed with the same signing key.
- If you switch between debug-signed and release-keystore-signed builds (or any other different signing key), Android will refuse the upgrade. Export/back up anything you need first, then uninstall the old build and install the new one.
- Light Wutb stores settings and local stats on-device; there is no account sync or cloud backup.

## Permissions

| Permission | Why it is used |
| --- | --- |
| `INTERNET` | Load YouTube / YouTube Music and resolve/download media streams. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep playback controls active for background playback. |
| `POST_NOTIFICATIONS` (Android 13+) | Show playback controls/notification when background playback is used. |
| `RECORD_AUDIO` | Only for YouTube voice-search permission requests inside the WebView when the site asks for microphone access. |
| `WRITE_EXTERNAL_STORAGE` (API 26-28 only) | Legacy download storage support on older Android versions. |

## Privacy

- No analytics SDK.
- No account system.
- No proprietary backend.
- Media plays through YouTube / YouTube Music web surfaces inside the system WebView.
- Ad blocking and usage stats are local on-device.
- Downloads are resolved on-device with NewPipeExtractor and handed to Android `DownloadManager`.

## Tech stack

- **App:** Kotlin, Jetpack Compose, Material 3, AndroidX
- **Web surface:** Android system WebView
- **Ad blocking:** Rust [`adblock-rust`](https://github.com/brave/adblock-rust) via JNI (`liblight_wutb_adblock.so`)
- **Downloads:** [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (unmodified Maven dependency) + Android `DownloadManager`
- **Playback:** `MediaSessionCompat` + foreground media playback service
- **Build/CI:** Gradle, GitHub Actions, Rust + `cargo-ndk`

## Project structure

```text
.
??? android/                 # Android app (Compose UI, WebView, playback, downloads)
??? rust-adblock/            # Rust adblock engine + JNI bridge
??? design/                  # Icon/design source assets
??? docs/                    # Release notes/logs and README media
??? .github/workflows/       # CI build/release workflow
??? DESIGN.md                # UI design language
??? README.md
```

## Build from source

### Prerequisites

- Android SDK / platform tools (API 35)
- Android NDK 27.2.12479018
- JDK 17
- Rust toolchain + Android targets
- `cargo-ndk`

### 1. Build the native adblock libraries

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk

cd rust-adblock
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/27.2.12479018"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -t x86 -o ../android/app/src/main/jniLibs build --release
```

### 2. Build the Android release APKs

```bash
cd android
gradle assembleRelease
```

The CI workflow also builds release APKs, verifies that all 4 ABI `.so` libraries are present, and runs an emulator smoke test. See [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

## Verification

- CI builds release APKs, verifies native `.so` presence for all 4 ABIs, runs an API 35 emulator smoke test, and checks that the Rust adblock engine initializes and the WebView/YouTube smoke path loads.
- GitHub Actions also runs a weekly scheduled API 35 emulator smoke test and can be triggered manually with `workflow_dispatch`.
- Local release builds are possible when Android SDK/NDK, JDK 17, Rust targets, and `cargo-ndk` are installed.

For playback issues, useful logs are:

```bash
adb logcat -s LightWutbPip LightWutbPlayback LightWutbWebView
```

## Known limitations

- **WebView-dependent behavior:** Playback, sign-in flows, and page behavior depend on the installed Android System WebView and YouTube web changes.
- **Real-device differences:** OEM power management, Android version, and WebView implementation can change background playback, PiP, miniplayer, and media-session behavior. Real-device testing is still required.
- **Background playback restrictions:** Some OEMs stop background audio unless the user allows unrestricted battery usage for Light Wutb. The app includes a Settings shortcut, but OEM behavior varies.
- **Download limitations:** Downloads depend on NewPipeExtractor and YouTube responses. Some videos may be unavailable, rate-limited, region/age restricted, private, DRM protected, or require sign-in/captcha.
- **Download formats:** The download sheet offers available progressive MP4 video options and one audio-only option when available. It is not a full-format downloader.
- **No automatic updater:** Update checks are manual, use the GitHub Releases API, and open the release page. There is no silent/background update download or install.
- **Signing and upgrades:** Release builds fall back to debug signing unless a persistent release keystore is configured. CI supports GitHub Secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` (mapped to `LIGHT_WUTB_*` build env vars). APKs signed with different keys cannot upgrade in place.
- **No account sync:** Settings and local stats stay on-device.

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [`LICENSE`](LICENSE).

**Dependency note:** NewPipeExtractor is used as an unmodified Maven dependency and is licensed under GPL-3.0.

## Disclaimer

Light Wutb is an independent client project. YouTube and YouTube Music are trademarks of Google LLC. This project is not affiliated with or endorsed by Google.


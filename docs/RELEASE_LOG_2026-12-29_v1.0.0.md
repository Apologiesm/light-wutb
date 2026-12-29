# Light Wutb v1.0.0 Release Log (2026-12-29)

This document records the detailed work performed to finish the requested native auto-PiP and download improvements, verify them in GitHub Actions, and publish the **real public release v1.0.0 APKs** (not debug).

## Scope / user constraints honored

- Preserved existing working features and architecture (Kotlin + Jetpack Compose + system WebView, no GeckoView/youtubedl-android/Python).
- Preserved Rust `adblock-rust` JNI blocking (`liblight_wutb_adblock.so`), `UsageStatsStore`, custom launcher icons/adaptive+monochrome layers, and the human-crafted dark/matte obsidian UI.
- Preserved existing behavior: crash recovery, cached `@Volatile currentPageUrl` in `WebViewClient.shouldInterceptRequest()` (no `view?.url` off main thread), fullscreen video hosting, background playback + lock-screen controls, YouTube/YouTube Music switcher, and NewPipeExtractor + DownloadManager downloads.
- Deliverable is a **release** APK (`assembleRelease`, minified/shrunk, sideload-installable signing config), **not** a debug APK.
- Target install device: Meizu Lucky 08 (Snapdragon 7s Gen 2, arm64-v8a) -> `app-arm64-v8a-release.apk`.

## Baseline (before this pass)

- Repo: `C:\Users\Cofe\Desktop\light-wutb` (`https://github.com/Apologiesm/light-wutb.git`, branch `main`).
- Starting commit for this pass: `4529c7a` (`Fix R8 minify for release build`).
- Previous green release CI run (baseline): `52583623671` (success) for commit `4529c7a`, producing `Light-Wutb-v1.0.0-Release-APKs` and emulator smoke-test screenshot.
- Local working state at start of this pass: clean working tree on `main` at `4529c7a`.

## Problems / requests addressed in this pass

1. **Native Auto Picture-in-Picture (PiP) like real YouTube app** (new request):
   - Confirm manifest PiP config on `MainActivity`.
   - Report live video state from JS to Kotlin via `@JavascriptInterface` (`isPlaying`, `videoWidth`, `videoHeight`, `currentTime/position`, `title`, `isFullscreen`) on `<video>` `play/pause/ended/loadedmetadata/resize` (and related events).
   - Sync `PictureInPictureParams` on playback state/aspect-ratio changes.
   - Android 12+ (API 31+): `setAutoEnterEnabled(isVideoPlaying && hasMedia)` + `setSeamlessResizeEnabled(true)` + dynamic aspect ratio clamped to Android-allowed range `1:2.39 .. 2.39:1` (supports 16:9 videos and 9:16 Shorts).
   - Android 8-11 fallback: `enterPictureInPictureMode(params)` in `onUserLeaveHint()` only when media is actually playing.
   - PiP `RemoteAction` controls (Play/Pause and -10s/+10s seek) via `BroadcastReceiver` + `PendingIntent` calling JS media commands.
   - Never pause WebView media in `onPause()`; move non-background pause handling to `onStop()` with PiP/config-change guards.
   - Clean PiP UI: hide app chrome in PiP and force the active video/player to fill the PiP viewport via JS/CSS; restore on exit.

2. **Real, lightweight downloads (NewPipeExtractor + DownloadManager/MediaStore path)**:
   - Keep APK tiny; no youtubedl-android/Python.
   - Resolve real downloadable streams for current `/watch?v=...`, `/shorts/...`, or `/playlist?list=...` URL.
   - Clean minimal download bottom sheet (existing dark design language) allowing Video (MP4 quality options) or Audio only (M4A) and queue all tracks when on playlist/album URL.
   - Use system `DownloadManager` targeting `Downloads/LightWutb/Videos/` and `Downloads/LightWutb/Music/` with real system progress notifications and clear extraction error messaging.

3. **Compile blocker from in-progress refactor** (had to be fixed before build):
   - `LightWutbScreen.kt` still referenced old download model fields (`state.media.video` / `state.media.audio`) while `MediaDownloader.kt` had been refactored to expose `videoOptions: List<DownloadOption>` and `audioOption`.

## Detailed code changes (commit `1ce8cbd`)

### 1) `android/app/src/main/assets/youtube_clean.js`
- Kept existing background-playback visibility/spoofing behavior and ad-skip/sweep behavior intact.
- Added PiP viewport-fill CSS (`html.light-wutb-pip ...`) so the active YouTube player/video fills the floating PiP window.
- Extended media state reporting to include:
  - `videoWidth`, `videoHeight` (from active video element)
  - `positionSec` (`currentTime`)
  - `isFullscreen` (fullscreen element / YouTube fullscreen class detection)
- `reportMediaState(...)` now sends full state to Kotlin bridge: `title, artist, artwork, isPlaying, hasMedia, vw, vh, pos, fs`.
- Media-state reporting is triggered by existing route/media observation and by video/audio events: `play`, `playing`, `pause`, `ended`, `emptied`, `loadedmetadata`, `durationchange`, `resize`, `webkitpresentationmodechanged`.
- Added JS commands for PiP remote seek actions:
  - `__lightWutbMediaCommand('seekBack')` seeks -10s
  - `__lightWutbMediaCommand('seekForward')` seeks +10s
  - Existing `play/pause/toggle/next/previous` commands preserved.
- Added `window.__lightWutbSetPipMode(enabled)` to toggle `light-wutb-pip` root class and nudge video object-fit for clean viewport fill; restores previous inline object-fit when exiting PiP.
- Kept SPA route tracking and stats events (`onRouteChanged`, `onVideoOpened`, `onShortOpened`, `onTrackOpened`) intact.

### 2) `android/app/src/main/java/com/lightwutb/app/web/WutbWebView.kt`
- Updated `MediaJsBridge.onMediaState(...)` `@JavascriptInterface` signature to accept the new fields (`videoWidth`, `videoHeight`, `positionSec`, `isFullscreen`) and forward them to `PlaybackCoordinator.onMediaState(...)` using named args.
- Preserved adblock interception (`shouldInterceptRequest` uses cached `@Volatile currentPageUrl`), media session wiring, fullscreen custom-view callbacks, crash recovery/retry logic, JS bridge registration, and WebView hardening/settings.

### 3) `android/app/src/main/java/com/lightwutb/app/playback/PlaybackCoordinator.kt`
- Added `VideoPlaybackState` model (`hasMedia`, `isPlaying`, `title`, `width`, `height`, `positionSec`, `isFullscreen`).
- Added video-state listener binding for `MainActivity` (`bindVideoStateListener`) so PiP params/actions can be updated whenever playback state/aspect ratio changes.
- Extended `onMediaState(...)` / internal state to track video width/height/position/fullscreen.
- Main-thread state handling now emits video-state updates to the bound listener when relevant state changes.
- Added seek commands: `CMD_SEEK_BACK` / `CMD_SEEK_FORWARD` dispatch to JS (`seekBack`/`seekForward`).
- Preserved MediaSession/notification publish behavior, background-play setting handling, service lifecycle, and web-command dispatch.

### 4) `android/app/src/main/java/com/lightwutb/app/playback/PlaybackService.kt`
- Added command constants for PiP seek actions:
  - `CMD_SEEK_BACK = com.lightwutb.app.action.SEEK_BACK`
  - `CMD_SEEK_FORWARD = com.lightwutb.app.action.SEEK_FORWARD`
- Preserved foreground mediaPlayback service behavior and notification startup/stop semantics.

### 5) `android/app/src/main/java/com/lightwutb/app/playback/PlaybackActionReceiver.kt`
- No functional change required; existing receiver continues to forward notification/PiP action intents to `PlaybackCoordinator.onCommand(action)`.

### 6) `android/app/src/main/java/com/lightwutb/app/MainActivity.kt`
- Bound `PlaybackCoordinator` video-state listener to update PiP params dynamically.
- Added `buildPipParams(...)` / `updatePipParams(...)` / `pipAspectRatio(...)` / `pipActions(...)` / `pipActionPendingIntent(...)`.
- **Aspect ratio safety:** clamps ratio to `1/2.39 .. 2.39` before `setAspectRatio(Rational(...))` to avoid `IllegalArgumentException` and support 16:9 + 9:16 Shorts.
- **API 31+ (Android 12+):** sets `setAutoEnterEnabled(hasMedia && isPlaying)` and `setSeamlessResizeEnabled(true)`.
- **API 26-30 fallback:** `onUserLeaveHint()` attempts `enterPictureInPictureMode(params)` only when media is present and playing.
- Added PiP `RemoteAction`s: Back 10s, Play/Pause, Forward 10s. Actions are delivered via `PendingIntent` broadcast to `PlaybackActionReceiver`.
- **Lifecycle fix:** removed pause handling from `onPause()` (kept cookie flush only) and moved background-play pause decision to `onStop()`; `onStop()` skips pause when in PiP / PiP-enter was requested / configuration is changing. This prevents PiP transitions/background audio from being paused.
- Added `pipEnterRequested` guard to handle auto-enter/manual-enter transition window safely.
- Preserved existing edge-to-edge setup, crash screen, stats store init, adblock init off main thread, and notification-permission lazy request.

### 7) `android/app/src/main/java/com/lightwutb/app/ui/LightWutbScreen.kt`
- Fixed compile blocker by migrating download UI from old `state.media.video` / `state.media.audio` fields to new model:
  - `state.media.videoOptions: List<DownloadOption>`
  - `state.media.audioOption: DownloadOption?`
- Download sheet now renders:
  - multiple MP4 video quality options (or playlist video option) with labels/details
  - audio option (M4A preferred) section
  - clear "no downloadable streams" message when empty
  - existing resolving/error/enqueuing states preserved
- Kept playlist queue progress UI and existing enqueue/permission flow.
- Added PiP-mode JS toggle hook (`LaunchedEffect(inPipMode, webViewRef)`) that calls `window.__lightWutbSetPipMode(true/false)` so the active video fills/restores around PiP transitions.
- Preserved dock hide behavior in fullscreen/PiP, stats panel, background-play toggle, crash recovery, and overall matte obsidian UI.

### 8) `android/app/src/main/java/com/lightwutb/app/download/MediaDownloader.kt`
- Refactored resolver model for richer download choices:
  - `ResolvedDownload.videoOptions: List<DownloadOption>`
  - `ResolvedDownload.audioOption: DownloadOption?`
- Video resolution now collects muxed progressive MP4 options by quality (deduped by height) with size estimates where available.
- Fallback: if no muxed MP4 is available, exposes progressive MP4 video-only options (labeled clearly as video-only).
- Audio option prefers M4A/AAC and highest average bitrate; labels include bitrate/size when available.
- Playlist support preserved (`/playlist?list=`): resolves playlist metadata and offers queue-all actions (video/audio) with item cap (`MAX_PLAYLIST_ITEMS = 50`) and progress callback.
- `enqueuePlaylist(...)` resolves each item and enqueues best matching stream by selected kind.
- Downloads still use system `DownloadManager` (no proxy through app process) and save to:
  - `Downloads/LightWutb/Videos/`
  - `Downloads/LightWutb/Music/`
- Preserved clear user-facing error mapping (`friendlyError`) and NewPipeExtractor downloader implementation.

### 9) `android/app/build.gradle.kts`
- Bumped `versionCode` from `1` to `2` (kept `versionName = "1.0.0"`) for the new public release APK build.
- Kept release build settings intact: `isMinifyEnabled = true`, `isShrinkResources = true`, release signing config for sideload install, ProGuard rules, ABI splits + universal APK.

### 10) Files intentionally not changed
- `AndroidManifest.xml` already satisfied PiP/activity requirements (`supportsPictureInPicture`, `singleTask`, configChanges) and existing service/receiver/permissions remained correct.
- `proguard-rules.pro` retained (R8 keep/dontwarn rules for NewPipeExtractor/Rhino bridge/native methods).
- `.github/workflows/build-apk.yml` and `.github/scripts/emulator-smoke-test.sh` retained (already release-safe and passing).

## Local validation performed (this environment)

- Inspected repo state and key files before edits (`git status`, `git log -n 5`, manifest, Gradle, MainActivity, WebView, JS, UI, playback/download code).
- Applied code changes and fixed the download UI compile blocker.
- Sanity checks:
  - `git diff --stat` / `git status` reviewed (only intended files changed)
  - brace/paren balance sanity check for touched Kotlin files (balanced)
  - `node --check android/app/src/main/assets/youtube_clean.js` ✅ passed
  - verified JS bridge method signature matches Kotlin bridge and JS call site
  - verified PiP command constants/actions are wired (`PlaybackService` constants, `PlaybackActionReceiver`, `MainActivity` actions, JS command handler)
- Could **not** run Android Gradle/emulator locally here (no local Gradle wrapper/Android SDK runtime in this environment); verification relied on GitHub Actions CI (which is the project's configured build path).

## CI / verification (green)

- Pushed commit: `1ce8cbd` (`Add native auto-PiP and improve release downloads`) to `main`.
- GitHub Actions run: **`52588984350`** (success)
  - URL: https://github.com/Apologiesm/light-wutb/actions/runs/52588984350
  - Workflow: `Build Light Wutb APK`
  - Head SHA: `1ce8cbdeca5fbaf96bf98cf59bc38d8caa4b0f5a`

### CI steps passed (same run)
- Rust adblock build for all 4 ABIs (arm64-v8a, armeabi-v7a, x86_64, x86)
- `assembleRelease` (R8 minify + resource shrink) for per-CPU + universal APKs
- APK native library verification: `PASS: all 4 ABI native libraries are packed in the per-ABI and universal APKs`
- Emulator smoke test (API 35 x86_64, release APK): launch/install/health checks passed
- Uploaded artifacts: `Light-Wutb-v1.0.0-Release-APKs`, `Emulator-Smoke-Test`

### Smoke-test evidence (from run logs / logcat)
- `Rust adblock self-test block=true`
- `Page finished: https://m.youtube.com/` (page loaded)
- `Blocked ad/tracker request: https://googleads.g.doubleclick.net/pagead/id` (live ad/tracker blocking observed)
- `Screen time tracked: 15s` / `30s`
- `Tracked video: smokevid0001`
- `Tracked short: smokeshort0002`
- `SMOKE TEST PASSED`
- No smoke-gate failure (`FATAL EXCEPTION` / process-death gate did not fail)

## Release artifacts (from green run 52588984350)

Downloaded locally to:
`C:\Users\Cofe\Desktop\light-wutb\artifacts-v1.0.0-release-52588984350\`

### Release APKs (`Light-Wutb-v1.0.0-Release-APKs`)
- `app-arm64-v8a-release.apk` (4,561,372 bytes) — **primary APK for Meizu Lucky 08 (Snapdragon 7s Gen 2, arm64-v8a)**
- `app-armeabi-v7a-release.apk` (3,931,144 bytes)
- `app-x86_64-release.apk` (4,866,822 bytes)
- `app-x86-release.apk` (4,650,552 bytes)
- `app-universal-release.apk` (11,273,474 bytes)

### Smoke-test artifacts (`Emulator-Smoke-Test`)
- `smoke-screenshot.png`
- `logcat.txt`
- `activities.txt`
- `launch.txt`
- `pid.txt`
- `stats-after-watch.xml`

## Checksums (SHA-256, release APKs)

- `209f4798e1af7f6afd4e5e4d45626baaf97d29203b596a8292a7a5354ef0f904`  `app-arm64-v8a-release.apk`
- `6499e06afb0be1231e20e3800e011aa29bcd3b92f63db1e4d7a6be21e69e1511`  `app-armeabi-v7a-release.apk`
- `baf3619acdd788e041d6ec7ee82bac444c106f5f9c993a87a095f1b32dfefa66`  `app-universal-release.apk`
- `1a2448544d7735b67a6dba48a1d0a3f456ca0ca27074c7ec6c9c0c77ce440651`  `app-x86-release.apk`
- `ea0f23bcc34a0da24311ebd55faf55f301aa5cf7663a6c1df64f31d0009d82cc`  `app-x86_64-release.apk`

## GitHub release publication

- Git tag: 1.0.0 (points to 1ce8cbdeca5fbaf96bf98cf59bc38d8caa4b0f5a)
- GitHub release: https://github.com/Apologiesm/light-wutb/releases/tag/v1.0.0
- Release assets uploaded:
  - pp-arm64-v8a-release.apk (primary for Meizu Lucky 08)
  - pp-armeabi-v7a-release.apk
  - pp-x86_64-release.apk
  - pp-x86-release.apk
  - pp-universal-release.apk
  - smoke-screenshot.png (CI emulator smoke-test evidence)

## Notes / caveats

- This is a **release build type** APK (`assembleRelease`, minified/shrunk) signed with the debug signing config for sideload installability (no private Play Store keystore in repo). It is not a debug APK build variant.
- The emulator smoke test validates launch/alive/no-crash + core adblock/page-load/stats signals in CI. Real-device behavior (especially PiP transitions, OEM media policies, and download UX on physical Meizu Lucky 08) should still be sanity-checked on-device after install.
- The smoke test's `stats-after-watch.xml` can be empty for release/non-debuggable contexts; the CI smoke gate uses logcat-based checks (which passed).
- No local Android emulator/device run was performed in this environment; CI is the source of build+smoke verification for this pass.

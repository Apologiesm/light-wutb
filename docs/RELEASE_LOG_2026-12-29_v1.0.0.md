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

## GitHub release publication (initial v1.0.0 build, run 52588984350 / commit 1ce8cbd)

- Git tag: `v1.0.0` (points to `1ce8cbdeca5fbaf96bf98cf59bc38d8caa4b0f5a` / `1ce8cbd`)
- GitHub release: https://github.com/Apologiesm/light-wutb/releases/tag/v1.0.0
- Initial release assets uploaded from run `52588984350` (commit `1ce8cbd`):
  - `app-arm64-v8a-release.apk` (primary for Meizu Lucky 08)
  - `app-armeabi-v7a-release.apk`
  - `app-x86_64-release.apk`
  - `app-x86-release.apk`
  - `app-universal-release.apk`
  - `smoke-screenshot.png` (CI emulator smoke-test evidence)
- These initial v1.0.0 APK assets were later replaced by the newer follow-up fix build (see "Follow-up fix pass" below) and old APK assets were removed per the "only keep the new latest APK" cleanup request.

## Follow-up fix pass (user-reported issues after v1.0.0 publish)

### User-reported issues
1. **PiP pause loop:** "In picture-in-picture mode, when I'm playing the video, I go home screen in picture-in-picture mode, it pauses. I click it play again on the picture-in-picture, it pauses again. It keeps pausing it."
2. **Voice search missing:** "On the app, on YouTube, why can't I search by voice? Search with your voice needs to be working."
3. **Home navigation kills playback / browsing UX:** pressing Home while watching should not hard-reset to home and kill playback; wanted YouTube-like behavior (keep playing / miniplayer-friendly), plus better in-app browsing behavior.
4. **Chrome clutter while scrolling:** top "YouTube" strip and bottom dock (Video/YouTube/Home/Reload/Download/Stats) should hide while scrolling/browsing and reappear when appropriate.

### Root causes / fix decisions
- **PiP pause root cause (WebView):** WebView was pausing HTML5 media on window visibility changes during PiP/background transitions. Fix: override `onWindowVisibilityChanged(...)` in `WutbWebView` to keep media alive (`super.onWindowVisibilityChanged(View.VISIBLE)` when not actually destroyed).
- **PiP pause root cause (lifecycle):** on Android 12+ auto-enter PiP, `onUserLeaveHint()` can be followed by lifecycle transitions where `onStop()` could pause playback. Fix: mark an expected auto-PiP transition in `onUserLeaveHint()` (`pipEnterRequested` + timestamp) and skip pause in `onStop()` while in-PiP / entering PiP / config-changing; clear the flag in `onResume()`.
- **YouTube self-pause hardening:** JS now also spoofs `document.hasFocus()` to true and swallows `pagehide`/`freeze` in capture phase when a media element exists, reducing site-initiated pause during background/PiP.
- **Voice search:** YouTube voice search uses WebView permission requests for audio capture. Fix: add `RECORD_AUDIO` manifest permission and handle `WebChromeClient.onPermissionRequest()` for trusted YouTube/Google origins by requesting Android runtime `RECORD_AUDIO` and granting `PermissionRequest.RESOURCE_AUDIO_CAPTURE` when allowed.
- **Home kills playback:** old dock Home action always did `webView.loadUrl(mode.homeUrl)` (hard navigation). Fix: when already on YouTube/YouTube Music, use SPA navigation by clicking the site's Home link via JS (`evaluateJavascript`) so YouTube's in-page miniplayer behavior can keep the current media playing; fallback to `/` or hard load only outside YouTube.
- **Chrome visibility:** make top status strip / bottom dock auto-hide on downward scroll and reappear on upward scroll or when near top; keep visible in PiP/fullscreen rules and when stats/download overlays are open.

### Detailed code changes (commit `57cc0b6`)

#### `android/app/src/main/java/com/lightwutb/app/web/WutbWebView.kt`
- Added `onScroll: (scrollY: Int, oldScrollY: Int) -> Unit = { _, _ -> }` callback parameter.
- Added `setOnScrollChangeListener { ... onScroll(scrollY, oldScrollY) }` for UI chrome auto-hide.
- Overrode `onWindowVisibilityChanged(visibility)` to keep WebView media alive during background/PiP visibility transitions:
  - if `visibility != View.VISIBLE` and view is not finishing/destroyed, call `super.onWindowVisibilityChanged(View.VISIBLE)`.
- Added `hostIsAllowedForMicrophone(url)` allowlist (`m.youtube.com`, `music.youtube.com`, `youtube.com`, `www.youtube.com`, `google.com`, `www.google.com`, `accounts.google.com`) for voice-search permission requests.
- In `WebChromeClient.onPermissionRequest(...)`: grant only `RESOURCE_AUDIO_CAPTURE` for trusted origins via `onMicrophonePermissionRequest` callback; deny untrusted/unsupported requests.

#### `android/app/src/main/java/com/lightwutb/app/MainActivity.kt`
- Added `pipAutoEnterRequestedAtMs` guard.
- `onUserLeaveHint()`: when API 31+ and media is playing/has media, mark `pipEnterRequested = true` and `pipAutoEnterRequestedAtMs = SystemClock.elapsedRealtime()` before system auto-enter PiP.
- `onResume()`: clears stale `pipEnterRequested` flag when not in PiP.
- `onStop()`: computes `autoPipTransitionPending` (recent auto-enter request within 1500ms, API 31+, playing/has media, not finishing) and skips `pauseForBackground()` during PiP/auto-PiP/config-change transitions.
- Preserved "never pause WebView media in onPause()" (only cookie flush).

#### `android/app/src/main/assets/youtube_clean.js`
- Added `window.__lightWutbHasActiveMediaElement()` helper.
- Hardened visibility/focus spoofing:
  - `document.hasFocus()` spoof returns `true` when page hidden or active media exists.
  - capture-phase listeners swallow `pagehide` and `freeze` when active media exists.
  - existing `visibilitychange` / `webkitvisibilitychange` capture suppression retained.

#### `android/app/src/main/java/com/lightwutb/app/ui/LightWutbScreen.kt`
- Added `RECORD_AUDIO` runtime permission flow:
  - `pendingMicWebRequest` + `ActivityResultContracts.RequestPermission()` launcher.
  - grants/denies WebView microphone permission request based on Android permission result.
  - denies pending request on dispose.
- Wired WebView `onMicrophonePermissionRequest` to request/grant microphone for voice search.
- Added scroll-driven chrome auto-hide state (`scrollChromeVisible`) and wired `onScroll` callback:
  - near top (`<= 24px`) => show
  - scroll down (`dy > 14`) => hide
  - scroll up (`dy < -14`) => show
- `dockVisible` now also depends on scroll chrome visibility (but remains visible when stats/download overlays are open; hidden in fullscreen/PiP).
- Dock Home action now uses SPA navigation on YouTube/YouTube Music to preserve in-page miniplayer playback:
  - JS clicks `ytm-pivot-bar-item-renderer a[href="/"]` (or equivalent home link) when present.
  - falls back to `window.location.href='/'` inside YouTube pages.
  - uses hard `loadUrl(mode.homeUrl)` only outside YouTube hosts.
- Mode switch/reset/renderer-recovery/back paths reset chrome visibility appropriately.

#### `android/app/src/main/AndroidManifest.xml`
- Added `<uses-permission android:name="android.permission.RECORD_AUDIO" />` for YouTube voice search.

#### `android/app/build.gradle.kts`
- Bumped `versionCode` from `2` to `3` (kept `versionName = "1.0.0"`).

### Follow-up CI / verification (green)

- Pushed commit: `57cc0b6` (`Fix PiP pause, voice search, and browsing chrome behavior`) to `main`.
- GitHub Actions run: **`52597176538`** (success)
  - URL: https://github.com/Apologiesm/light-wutb/actions/runs/52597176538
  - Workflow: `Build Light Wutb APK`
  - Head SHA: `57cc0b62ee9b6d937453fa2ea4637fbcf607091f`
  - Build duration (job): 8m41s

#### CI steps passed (run 52597176538)
- Rust adblock build for all 4 ABIs (arm64-v8a, armeabi-v7a, x86_64, x86)
- `assembleRelease` (R8 minify + resource shrink) for per-CPU + universal APKs
- APK native library verification: `PASS: all 4 ABI native libraries are packed in the per-ABI and universal APKs`
- Emulator smoke test (API 35 x86_64, release APK): launch/install/health checks passed
- Uploaded artifacts: `Light-Wutb-v1.0.0-Release-APKs`, `Emulator-Smoke-Test`

## Final release publication state (latest APK only)

Per user request ("delete any old debug or any other APKs. Only keep the new latest APK"):

- Deleted local old APK artifact folders: `artifacts/`, `artifacts-v1.0.0-release-52588984350/`.
- Deleted old release APK assets from old GitHub releases:
  - `v0.3.0`: removed all debug APK assets (`app-arm64-v8a-debug.apk`, `app-armeabi-v7a-debug.apk`, `app-universal-debug.apk`, `app-x86-debug.apk`, `app-x86_64-debug.apk`)
  - `v0.4.0`: removed `app-arm64-v8a-release.apk`
- Deleted old v1.0.0 release assets before republish (old APK assets from run `52588984350` and `smoke-screenshot.png`).
- Downloaded latest green CI release artifact `Light-Wutb-v1.0.0-Release-APKs` from run `52597176538` and published only the Meizu Lucky 08 APK.

### Final published release asset (only one)
- Release: https://github.com/Apologiesm/light-wutb/releases/tag/v1.0.0
- Asset: `app-arm64-v8a-release.apk` (4,561,440 bytes)
- SHA-256: `91B11CF72F412B1567191B93A2E1D25AD6F605AB41371DAE8831CF495605EA49`
- Source CI run: https://github.com/Apologiesm/light-wutb/actions/runs/52597176538 (commit `57cc0b6`)

## Notes / caveats

- This is a **release build type** APK (`assembleRelease`, minified/shrunk) signed with the debug signing config for sideload installability (no private Play Store keystore in repo). It is **not** a debug APK build variant.
- The GitHub tag `v1.0.0` points to the original v1.0.0 commit (`1ce8cbd`), but the published release APK asset was updated to the latest green fix build from `57cc0b6` (run `52597176538`) per the follow-up fixes and "latest APK only" request.
- The emulator smoke test validates launch/alive/no-crash + core adblock/page-load/stats signals in CI. Real-device behavior (especially PiP transitions, OEM media policies, voice-search microphone prompt flow, and download UX on physical Meizu Lucky 08) should still be sanity-checked on-device after install.
- No local Android emulator/device run was performed in this environment; CI is the source of build+smoke verification for this pass.

# AGENTS.md — Light Wutb

Instructions for OpenCode (or any AI coding agent) to finish building, publishing, and fixing **Light Wutb**.

## What This Project Is
Ultra-light Android YouTube browser shell combining:
- `rust-adblock/` — Rust crate wrapping `adblock-rust` (`0.12`) via `jni` (`0.21`), compiled with `cargo-ndk` into `android/app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64,x86}/liblight_wutb_adblock.so`.
- `android/` — Kotlin + Jetpack Compose Android app using system `WebView` + `AdBlockBridge` JNI + `youtube_clean.js` + daily foreground screen time, videos watched, Shorts watched, and ads blocked tracker (`UsageStatsStore.kt`).
- UI direction: **pure `#000000` black, sharp `0dp` corners, zero circles/rounded blobs, hairline borders, cobalt active states, monospace tabular numerals, tactile crisp animations.** Do NOT replace with rounded Material pills or glassmorphism.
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
- Preserve `UsageStatsStore` (screen time, videos, Shorts, ads blocked) and the razor-sharp pure black UI.

# DESIGN.md — Light Wutb

## Design Vision
Ultra-light, instant-start Android YouTube & YouTube Music browser shell with a **2026 dark-first obsidian/cobalt** aesthetic. No glassmorphism, no rounded Material blobs, no heavy libraries. razor-sharp 0dp corners, tight tonal palette, cobalt accents, monospace tabular numerals, physics spring motion, haptic press-sink.

---

## Color Palette — 4-Tier Tonal Obsidian

| Role | Hex | Description |
|------|-----|-------------|
| **Base Deep** | `#04060A` | Tier 0 — OLED true-black base |
| **Surface Elevated** | `#0A0E16` | Tier 1 — elevated surface (dock, panels) |
| **Surface Secondary** | `#101724` | Tier 2 — secondary elevated surface (controls, cells) |
| **Surface Overlay** | `#182233` | Tier 3 — overlay, pressed, active state |
| **Hairline** | `#1C2838` | 1px divider, subtle separation |
| **Hairline Strong** | `#2A3A52` | Stronger divider, section breaks |
| **Hairline Active** | `#3B5580` | Active/focused state border |
| **Cobalt** | `#2563EB` | Primary accent — mandatory active state / primary action |
| **Cobalt Bright** | `#60A5FA` | Bright cobalt — hover, inactive accent, text on cobalt |
| **Cobalt Pale** | `#BFDBFE` | Laid-back cobalt — subtle highlight |
| **Signal White** | `#F4F7FC` | Primary text on base / on surface |
| **Text Secondary** | `#9FB0C9` | Secondary text, muted labels |
| **Steel Muted** | `#6F819E` | Quiet caption text |
| **Danger** | `#F87171` | Error / destructive action |

**Usage rules:**
- Cobalt is reserved strictly for active state / primary action
- Cobalt Bright is used for inactive accents and text on cobalt
- No purple/indigo gradients, no neon glows, no radial blobs, no looping pulse/shimmer dots
- No emojis as UI icons
- No equal 4-box stat card grids
- No "ALL CAPS micro-labels"

---

## Typography & Grid

- **Two font weights only**: 400 and 500
- **fontFeatureSettings = "tnum"** on all timers/counters (tabular numerals)
- **4dp spacing grid** throughout
- **Sentence case** for all text labels
- Monospace for all timers, counters, numeric values

**Text color roles:**
- `#F2F2F3` — primary text (Signal White)
- `#9A9DA3` — secondary text (Text Secondary)
- `#5E6268` — muted / caption text (Steel Muted)

---

## Motion & Interaction

| Feature | Specification |
|---------|--------------|
| **Touch-down feedback** | 0.96f scale + subtle haptic tick |
| **Stats bottom sheet** | 1:1 finger-draggable, velocity-aware spring physics, interruptible |
| **Mode indicator** | Smooth sliding between Video and Music |
| **Counter digit rolls** | Animated rolling transition (spring) |
| **Pointless looping animations** | Banned — zero tolerance |
| **Haptic press-sink** | On every interactive element |

---

## UI Components

### Bottom Command Dock
- **Height**: 58dp
- **Background**: SurfaceElevated (#0A0E16)
- **Border**: 1dp Hairline (#1C2838)
- **Layout**: thumb-first, horizontal row
- **Actions** (left to right): HOME / Stats / RELOAD / PiP
- **Stats row**: shows Ads blocked timer + Videos/Shorts count
- **Dock tucks away** in PiP and fullscreen video

### Stats Sheet (bottom panel)
- **Background**: SurfaceElevated with 1dp HairlineStrong border
- **Top**: Sharp cobalt beam (2dp horizontal gradient)
- **Content**: Whitespace-separated stat groups, single hairline dividers
- **Dominant hero**: Screen Time (large number)
- **Quiet borderless row underneath**: Videos watched, Shorts watched, Ads blocked, Tracks played
- **RESET button** at bottom with cobalt accent + hairline border

### Top Status Strip
- **Height**: 32dp
- **Background**: SurfaceElevated
- **Left**: Cobalt/Bright accelerator bar (heartbeat pulse)
- **Center**: App name "LIGHT WUTB" in monospace, tight tracking
- **Right**: Engine status (RUST ENGINE / FALLBACK) small pill

### Fullscreen Video Overlay
- **Container**: Black FrameLayout, MATCH_PARENT / MATCH_PARENT
- **System bars**: Hidden via WindowInsetsControllerCompat BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
- **Dock**: Hidden automatically
- **Rotation**: Sensor-landscape (auto-rotate locked while fullscreen)
- **Exit**: On back press or custom view hidden callback

### Mode Toggle (YouTube ⇄ YouTube Music)
- **Location**: Bottom dock, adjacent to Home action
- **Behavior**: Switches between `https://m.youtube.com/` and `https://music.youtube.com/`
- **Remember last mode**: Saved in SharedPreferences locally
- **Track counts**: Tracks played counted in UsageStatsStore (separate from Videos/Shorts)

---

## Banned Elements
- ✗ Purple/indigo gradients
- ✗ Neon glows
- ✗ Radial blobs
- ✗ Looping pulse/shimmer dots
- ✗ Shouty tracked ALL CAPS micro-labels
- ✗ Emojis as UI icons
- ✗ Equal 4-box stat card grids
- ✗ Default fades everywhere
- ✗ Glassmorphism blur behind text
- ✗ Rounded Material blobs

---

## Asset Pipeline
- **Source**: `design/light-wutb-icon.png` (preferred) or `design/icon-concept.jpeg` (fallback)
- **Never edit source files directly**
- Run `python design/prepare_icons.py` to regenerate:
  - `design/light-wutb-icon-transparent.png` (master)
  - All mipmap densities: ic_launcher.png, ic_launcher_round.png, ic_launcher_foreground.png
  - Adaptive icon foregrounds with verified alpha/halo
- **Verify**: alpha channel corners are fully transparent, no halo (edge pixels > RGB luminance 18)

---

## APK & Build Constraints
- **isUniversalApk = true** — one universal APK + 4 per-CPU APKs
- **All 4 ABIs**: arm64-v8a, armeabi-v7a, x86_64, x86
- **No GeckoView**, no heavy runtime deps, no bloated libraries
- **APK tiny and startup fast**
- **Launcher icon pipeline**: `python design/prepare_icons.py` reads source, never edits it
- **Rust adblock pipeline**: `liblight_wutb_adblock.so` packed in all APKs
- **UsageStatsStore**: screen time, videos, Shorts, ads blocked + Reset
- **Crash recovery**: CrashCatcher preserves last crash report
- **Cached @Volatile currentPageUrl in WebViewClient.shouldInterceptRequest()** — never call `view?.url` off the main thread
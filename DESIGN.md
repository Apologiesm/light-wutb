# Light Wutb design language

Matte smoked obsidian. Quiet, precise, thumb-first. The interface should feel
like a well-machined object, not a template. Light Wutb is a frame around
YouTube, so the chrome recedes and the content leads.

## Surfaces

| Token | Colour | Use |
| --- | --- | --- |
| `Obsidian` | `#050506` | App base, status strip, full-screen backdrop |
| `Elevated` | `#0D0E10` | Bottom dock, sheets, persistent panels |
| `Overlay` | `#15171A` | Pressed rows, inputs, raised controls |
| `Hairline` | `#FFFFFF14` | Single 1px dividers and outlines (6-10% white) |
| `HairlineStrong` | `#FFFFFF1A` | Sheet edges and focus outlines only |

No gradients, no glow, no radial blobs, no glass blur. Surfaces are separated by
luminance and a single hairline — never by drop shadows.

## Type

Two weights only: **400** for everything and **500** for emphasis. Never use
600, 700, or bold. Sentence case everywhere. No tracked-out ALL CAPS
micro-labels, no letter-spacing.

| Role | Colour | Notes |
| --- | --- | --- |
| Primary | `#F2F2F3` | Titles, values, active labels |
| Secondary | `#9A9DA3` | Supporting copy, inactive labels |
| Tertiary | `#5E6268` | Timestamps, metadata, disabled states |

System sans (platform default). All timers, counters and numeric metadata use
`fontFeatureSettings = "tnum"`. Hero numerals use weight 500; labels use 400.
Crash stack traces may use a monospace font because they are code.

## Accent

One quiet accent only: **Cold steel** `#93A6C0`. It is reserved for the current
mode indicator, an active control, and the single primary action. It is never
used for decoration, large fills, or static text. Destructive actions do not
need a red accent; use the primary text colour.

## Layout and stats

- 4dp spacing grid; 20dp horizontal page padding inside sheets.
- Stats are grouped by whitespace, never by a grid of equal boxes. Screen time
  is the dominant hero number. Videos, Shorts, Tracks, and Ads blocked sit in
  one quiet, borderless row underneath with a single hairline above.
- Sheets are bottom-anchored, take the full width, and keep the dock reachable.
- The dock is the one persistent chrome element: mode switch plus Home, Stats,
  Download, Reload and PiP. It hides in fullscreen video and PiP.
- Use outline icons from the Material set. No emoji as icons, no emoji in UI
  copy.

## Motion

Motion confirms the hand; nothing moves for its own sake.

- Press: 0.96 scale on touch-down plus a light haptic tick. Release springs back.
- Stats sheet: 1:1 finger-tracking, interruptible, velocity-aware spring on
  release. It can be dismissed from anywhere on the sheet or by tapping the
  scrim.
- Mode switch: a single indicator slides between Video and Music with a spring.
- Counters roll digits vertically when they change (short spring, no bounce).
- Sheets enter with a velocity-aware spring, not a generic fade.
- No looping pulse, shimmer, blinking cursor, rotating spinner, or infinite
  animation anywhere.

## Copy

Sentence case, short, direct, no exclamation marks. Examples: "Screen time",
"Ads blocked", "Background play", "Reading streams…", "Try again", "Reset today".
Empty states say what to do next. Buttons name their action.

## Banned

Purple/indigo gradients, neon glows, radial blobs, looping pulse/shimmer dots,
shouty tracked ALL CAPS micro-labels, emojis as UI icons, equal four-box stat
card grids, default fades everywhere, glassmorphism and blurred text backdrops.

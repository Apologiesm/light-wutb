#!/usr/bin/env python3
"""Prepare the Light Wutb transparent master icon and Android launcher assets.

Source priority (original file is never modified):
  1. design/light-wutb-icon.png
  2. design/icon-concept.jpeg (fallback when the PNG is not present)

Outputs:
  - design/light-wutb-icon-transparent.png (tightly cropped, feathered alpha master)
  - android/app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/
      ic_launcher.png, ic_launcher_round.png, ic_launcher_foreground.png

The outer background is removed with a 4-connected flood-fill seeded from every
image-border pixel that is close to black. Interior obsidian shadows are never
touched because they are not connected to the border through dark pixels.
"""
from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
DESIGN_DIR = ROOT / "design"
RES_DIR = ROOT / "android" / "app" / "src" / "main" / "res"
EXPECTED_SOURCE = DESIGN_DIR / "light-wutb-icon.png"
FALLBACK_SOURCE = DESIGN_DIR / "icon-concept.jpeg"
MASTER_OUT = DESIGN_DIR / "light-wutb-icon-transparent.png"

# Euclidean RGB distance from black. The JPEG background is ~0-10, while the
# icon's dark rim jumps to 35-90+, so 24 removes ringing without eating the rim.
BG_DISTANCE_TOLERANCE = 24.0
FEATHER_RADIUS = 1.15
FEATHER_LOW = 0.12
FEATHER_HIGH = 0.92

LEGACY_SIZES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}
DENSITY_SCALE = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
ADAPTIVE_CANVAS_DP = 108
ADAPTIVE_CONTENT_DP = 70.0  # sits inside the 66-72dp visible/safe zone
LEGACY_CONTENT_FRACTION = 0.90
ROUND_CONTENT_FRACTION = 0.96


def resolve_source(cli_input: str | None) -> Path:
    if cli_input:
        path = Path(cli_input)
        if not path.is_absolute():
            path = ROOT / path
        return path
    if EXPECTED_SOURCE.exists():
        return EXPECTED_SOURCE
    if FALLBACK_SOURCE.exists():
        return FALLBACK_SOURCE
    raise SystemExit(
        "No icon source found. Expected design/light-wutb-icon.png "
        "or fallback design/icon-concept.jpeg."
    )


def flood_background(rgb: np.ndarray) -> np.ndarray:
    """Return a bool mask of border-connected near-black pixels (4-connected)."""
    dist = np.sqrt(np.sum(rgb.astype(np.float32) ** 2, axis=2))
    candidate = dist <= BG_DISTANCE_TOLERANCE
    h, w = candidate.shape

    background = np.zeros((h, w), dtype=bool)
    background[0, :] = candidate[0, :]
    background[-1, :] = candidate[-1, :]
    background[:, 0] |= candidate[:, 0]
    background[:, -1] |= candidate[:, -1]

    iterations = 0
    while True:
        grown = background.copy()
        grown[1:, :] |= background[:-1, :]
        grown[:-1, :] |= background[1:, :]
        grown[:, 1:] |= background[:, :-1]
        grown[:, :-1] |= background[:, 1:]
        grown &= candidate
        iterations += 1
        if np.array_equal(grown, background):
            break
        background = grown
        if iterations > max(h, w) + 4:
            raise RuntimeError("Flood fill did not converge")

    return background


def bleed_colors(rgb: np.ndarray, solid: np.ndarray, iterations: int = 4) -> np.ndarray:
    """Extend interior rim colors outward so semi-transparent edge pixels never
    interpolate toward the removed black background."""
    h, w, _ = rgb.shape
    known = solid.copy()
    extended = rgb.astype(np.float32).copy()

    for _ in range(iterations):
        acc = np.zeros_like(extended)
        count = np.zeros((h, w), dtype=np.float32)

        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                if dy == 0 and dx == 0:
                    continue
                ys_src = slice(max(0, -dy), min(h, h - dy))
                xs_src = slice(max(0, -dx), min(w, w - dx))
                ys_dst = slice(max(0, dy), min(h, h + dy))
                xs_dst = slice(max(0, dx), min(w, w + dx))
                k = known[ys_src, xs_src]
                acc[ys_dst, xs_dst] += extended[ys_src, xs_src] * k[..., None]
                count[ys_dst, xs_dst] += k

        new_pixels = (~known) & (count > 0)
        if not new_pixels.any():
            break
        extended[new_pixels] = acc[new_pixels] / count[new_pixels, None]
        known |= new_pixels

    return np.where(known[..., None], extended, rgb.astype(np.float32))


def build_master(source: Path) -> Image.Image:
    original = Image.open(source).convert("RGB")
    rgb = np.asarray(original)

    background = flood_background(rgb)
    solid = ~background
    if not solid.any():
        raise RuntimeError("Flood fill removed the whole image")

    solid_img = Image.fromarray((solid.astype(np.uint8) * 255), mode="L")
    blurred = np.asarray(solid_img.filter(ImageFilter.GaussianBlur(radius=FEATHER_RADIUS)), dtype=np.float32) / 255.0
    alpha = np.clip((blurred - FEATHER_LOW) / (FEATHER_HIGH - FEATHER_LOW), 0.0, 1.0)

    # Keep the icon body fully opaque; only the boundary band is feathered.
    alpha[solid & (alpha > 0.85)] = 1.0
    alpha[alpha < 0.008] = 0.0

    extended_rgb = bleed_colors(rgb, solid)
    out_rgb = np.where(solid[..., None], rgb.astype(np.float32), extended_rgb)
    out_rgb = np.where(alpha[..., None] > 0.0, out_rgb, 0.0)

    rgba = np.dstack(
        [
            np.clip(out_rgb + 0.5, 0, 255).astype(np.uint8),
            np.clip(alpha * 255.0 + 0.5, 0, 255).astype(np.uint8),
        ]
    )

    # Tightly crop to visible bounds (any nonzero alpha).
    ys, xs = np.where(rgba[..., 3] > 0)
    top, bottom = int(ys.min()), int(ys.max()) + 1
    left, right = int(xs.min()), int(xs.max()) + 1
    cropped = rgba[top:bottom, left:right]

    master = Image.fromarray(cropped, mode="RGBA")
    master.save(MASTER_OUT, optimize=True)

    # Diagnostics / halo guard.
    a = master.getchannel("A")
    a_arr = np.asarray(a)
    rgb_arr = np.asarray(master)[..., :3].astype(np.float32)
    lum = np.sqrt(np.sum(rgb_arr ** 2, axis=2))
    edge = (a_arr > 12) & (a_arr < 243)
    opaque = a_arr >= 243
    transparent = a_arr == 0
    print(f"source: {source.relative_to(ROOT)} ({original.size[0]}x{original.size[1]})")
    print(f"flood-filled background pixels: {int(background.sum())}")
    print(f"master cropped bbox: left={left} top={top} right={right} bottom={bottom}")
    print(f"master size: {master.size[0]}x{master.size[1]}")
    print(f"alpha: transparent={int(transparent.sum())} opaque={int(opaque.sum())} edge-band={int(edge.sum())}")
    if edge.any():
        print(
            "edge-band RGB luminance: "
            f"min={float(lum[edge].min()):.1f} p05={float(np.percentile(lum[edge], 5)):.1f} "
            f"median={float(np.median(lum[edge])):.1f}"
        )
        # Removed background pixels are RGB 0-10; genuine artwork rim pixels are
        # dark obsidian shadows (~24+ luminance), so anything near 0 is a halo bug.
        if float(np.percentile(lum[edge], 5)) < 18.0:
            raise RuntimeError("Halo guard failed: edge pixels are too black")
    if transparent.any() and rgb_arr[transparent].max() > 0:
        raise RuntimeError("Transparent pixels still contain RGB data")
    if not (a_arr[0, :].max() < 255 and a_arr[-1, :].max() < 255 and a_arr[:, 0].max() < 255 and a_arr[:, -1].max() < 255):
        print("note: some fully opaque pixels sit on the crop border (expected for tight crop)")

    return master


def resize_premultiplied(master: Image.Image, size: tuple[int, int]) -> Image.Image:
    """Premultiplied-alpha LANCZOS resize to avoid dark fringes."""
    arr = np.asarray(master).astype(np.float32)
    alpha = arr[..., 3:4] / 255.0
    premult = arr[..., :3] * alpha

    def resize_channel(channel: np.ndarray) -> np.ndarray:
        return np.asarray(
            Image.fromarray(channel.astype(np.float32), mode="F").resize(size, Image.Resampling.LANCZOS)
        )

    r = resize_channel(premult[..., 0])
    g = resize_channel(premult[..., 1])
    b = resize_channel(premult[..., 2])
    a = np.clip(resize_channel(arr[..., 3]), 0.0, 255.0)

    a_norm = a / 255.0
    rgb = np.zeros((size[1], size[0], 3), dtype=np.float32)
    valid = a_norm > 1e-4
    rgb[valid, 0] = np.clip(r[valid] / a_norm[valid], 0.0, 255.0)
    rgb[valid, 1] = np.clip(g[valid] / a_norm[valid], 0.0, 255.0)
    rgb[valid, 2] = np.clip(b[valid] / a_norm[valid], 0.0, 255.0)

    out = np.dstack(
        [
            np.clip(rgb + 0.5, 0, 255).astype(np.uint8),
            np.clip(a + 0.5, 0, 255).astype(np.uint8),
        ]
    )
    return Image.fromarray(out, mode="RGBA")


def centered_icon(master: Image.Image, canvas_px: int, content_px: int) -> Image.Image:
    content = max(1, int(round(content_px)))
    icon = resize_premultiplied(master, (content, content))
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    offset = (canvas_px - content) // 2
    canvas.alpha_composite(icon, (offset, offset))
    return canvas


def circular_mask(size: int) -> Image.Image:
    """Antialiased filled circle mask produced by 4x supersampling."""
    ss = 4
    big = Image.new("L", (size * ss, size * ss), 0)
    draw = ImageDraw.Draw(big)
    draw.ellipse((0, 0, size * ss - 1, size * ss - 1), fill=255)
    return big.resize((size, size), Image.Resampling.LANCZOS)


def round_icon(master: Image.Image, size: int) -> Image.Image:
    content = int(round(size * ROUND_CONTENT_FRACTION))
    icon = centered_icon(master, size, content)
    mask = circular_mask(size)
    alpha = Image.fromarray(
        (np.asarray(icon.getchannel("A"), dtype=np.float32) * np.asarray(mask, dtype=np.float32) / 255.0 + 0.5).astype(np.uint8),
        mode="L",
    )
    icon.putalpha(alpha)
    return icon


def save_optimized(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def generate_android_icons(master: Image.Image) -> None:
    for density, size in LEGACY_SIZES.items():
        folder = RES_DIR / f"mipmap-{density}"
        legacy = centered_icon(master, size, size * LEGACY_CONTENT_FRACTION)
        save_optimized(legacy, folder / "ic_launcher.png")
        save_optimized(round_icon(master, size), folder / "ic_launcher_round.png")

        canvas_dp = ADAPTIVE_CANVAS_DP * DENSITY_SCALE[density]
        canvas_px = int(round(canvas_dp))
        content_px = ADAPTIVE_CONTENT_DP * DENSITY_SCALE[density]
        foreground = centered_icon(master, canvas_px, content_px)
        save_optimized(foreground, folder / "ic_launcher_foreground.png")

        # Verify generated files.
        for name in ("ic_launcher.png", "ic_launcher_round.png", "ic_launcher_foreground.png"):
            generated = Image.open(folder / name)
            if generated.size != (size, size) and name != "ic_launcher_foreground.png":
                raise RuntimeError(f"Unexpected size for {folder / name}: {generated.size}")
            if name == "ic_launcher_foreground.png" and generated.size != (canvas_px, canvas_px):
                raise RuntimeError(f"Unexpected adaptive size for {folder / name}: {generated.size}")
            arr = np.asarray(generated.convert("RGBA"))
            if arr[0, 0, 3] != 0 or arr[0, -1, 3] != 0 or arr[-1, 0, 3] != 0 or arr[-1, -1, 3] != 0:
                raise RuntimeError(f"Corner is not transparent in {folder / name}")
        print(
            f"{density}: legacy {size}x{size}, round {size}x{size}, "
            f"adaptive foreground {canvas_px}x{canvas_px} (content {int(round(content_px))}px)"
        )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", help="Optional source image path (defaults to design/light-wutb-icon.png, then design/icon-concept.jpeg)")
    args = parser.parse_args()

    source = resolve_source(args.input)
    if not source.exists():
        raise SystemExit(f"Icon source not found: {source}")

    master = build_master(source)
    generate_android_icons(master)
    print(f"saved master: {MASTER_OUT.relative_to(ROOT)}")
    print("DONE")


if __name__ == "__main__":
    main()

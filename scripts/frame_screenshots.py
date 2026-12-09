#!/usr/bin/env python3
"""Frame raw phone screenshots for the README gallery.

Each screenshot is cropped (optionally), scaled, given rounded corners, a hairline border and a soft shadow, and
laid on a Paper-toned card (#F5F0E7, the Paper theme's surfaceContainerLow) whose own corners are transparent, so
the tile reads cleanly on both GitHub's light and dark pages. Output is a palette-quantized PNG, small enough for a
fast-loading README.

Usage (from the repository root):

    python3 scripts/frame_screenshots.py
    python3 scripts/frame_screenshots.py --crop-top 96 --crop-bottom 96 --width 476
    python3 scripts/frame_screenshots.py path/to/raw path/to/out --colors 0     # keep full colour

Requires Pillow (pip install Pillow). Reads .png, .jpg, .jpeg and .webp; writes <name>.png.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

try:
    from PIL import Image, ImageChops, ImageDraw, ImageFilter
except ImportError:  # pragma: no cover - the message is the point
    sys.exit("Pillow is required: pip install Pillow")

INPUT_SUFFIXES = {".png", ".jpg", ".jpeg", ".webp"}
SUPERSAMPLE = 4  # rounded masks are drawn this much larger, then reduced, for smooth antialiased corners


def hex_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    if len(value) != 6:
        raise argparse.ArgumentTypeError(f"expected a #RRGGBB colour, got {value!r}")
    return tuple(int(value[i : i + 2], 16) for i in (0, 2, 4))  # type: ignore[return-value]


def rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    """An antialiased 'L' mask: 255 inside a rounded rectangle of [size], 0 outside."""
    w, h = size
    big = Image.new("L", (w * SUPERSAMPLE, h * SUPERSAMPLE), 0)
    ImageDraw.Draw(big).rounded_rectangle(
        (0, 0, w * SUPERSAMPLE - 1, h * SUPERSAMPLE - 1), radius=radius * SUPERSAMPLE, fill=255
    )
    return big.resize(size, Image.LANCZOS)


def ring_mask(size: tuple[int, int], radius: int, width: int) -> Image.Image:
    """An antialiased mask of a [width]-pixel line drawn just inside the rounded rectangle's edge."""
    w, h = size
    big = Image.new("L", (w * SUPERSAMPLE, h * SUPERSAMPLE), 0)
    ImageDraw.Draw(big).rounded_rectangle(
        (0, 0, w * SUPERSAMPLE - 1, h * SUPERSAMPLE - 1),
        radius=radius * SUPERSAMPLE,
        outline=255,
        width=width * SUPERSAMPLE,
    )
    return big.resize(size, Image.LANCZOS)


def frame(src: Path, args: argparse.Namespace) -> Image.Image:
    shot = Image.open(src).convert("RGB")
    w, h = shot.size
    if args.crop_top + args.crop_bottom >= h:
        raise ValueError(f"{src.name}: crop removes the whole image")
    shot = shot.crop((0, args.crop_top, w, h - args.crop_bottom))

    # Scale to the target width, keeping the aspect ratio.
    sw = args.width
    sh = round(shot.height * sw / shot.width)
    shot = shot.resize((sw, sh), Image.LANCZOS).convert("RGBA")

    # Rounded corners and a hairline border just inside the edge.
    shot.putalpha(rounded_mask((sw, sh), args.radius))
    border = Image.new("RGBA", (sw, sh), (*args.border, 255))
    border.putalpha(ImageChops.multiply(ring_mask((sw, sh), args.radius, 1), Image.new("L", (sw, sh), args.border_alpha)))
    shot = Image.alpha_composite(shot, border)

    # The card: Paper-toned, rounded, transparent outside its corners.
    pad = args.pad
    cw, ch = sw + 2 * pad, sh + 2 * pad + args.shadow_offset
    card = Image.new("RGBA", (cw, ch), (*args.card, 255))
    card.putalpha(rounded_mask((cw, ch), args.card_radius))

    # A soft shadow under the screenshot, clipped to the card.
    shadow_alpha = Image.new("L", (cw, ch), 0)
    shadow_alpha.paste(rounded_mask((sw, sh), args.radius), (pad, pad + args.shadow_offset))
    shadow_alpha = shadow_alpha.filter(ImageFilter.GaussianBlur(args.shadow_blur))
    shadow_alpha = shadow_alpha.point(lambda v: v * args.shadow_opacity // 100)
    shadow = Image.new("RGBA", (cw, ch), (*args.shadow, 0))
    shadow.putalpha(ImageChops.multiply(shadow_alpha, card.getchannel("A")))
    card = Image.alpha_composite(card, shadow)

    layer = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
    layer.paste(shot, (pad, pad))
    return Image.alpha_composite(card, layer)


def save(image: Image.Image, dst: Path, colors: int) -> None:
    if colors > 0:
        # FASTOCTREE keeps the alpha channel; the shadow and the corners stay smooth at 256 colours.
        image = image.quantize(colors=colors, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.FLOYDSTEINBERG)
    image.save(dst, "PNG", optimize=True)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("input", nargs="?", default="docs/screenshots/raw", type=Path, help="folder of raw screenshots")
    p.add_argument("output", nargs="?", default="docs/screenshots", type=Path, help="folder for framed PNGs")
    p.add_argument("--width", type=int, default=476, help="screenshot width in the output, px (default 476)")
    p.add_argument("--crop-top", type=int, default=0, help="source px to cut from the top (status bar)")
    p.add_argument("--crop-bottom", type=int, default=0, help="source px to cut from the bottom (system navigation)")
    p.add_argument("--radius", type=int, default=26, help="screenshot corner radius, px")
    p.add_argument("--pad", type=int, default=32, help="card padding around the screenshot, px")
    p.add_argument("--card-radius", type=int, default=36, help="card corner radius, px")
    p.add_argument("--card", type=hex_rgb, default=hex_rgb("#F5F0E7"), help="card colour (Paper surfaceContainerLow)")
    p.add_argument("--border", type=hex_rgb, default=hex_rgb("#857C70"), help="hairline colour (Paper outline)")
    p.add_argument("--border-alpha", type=int, default=110, help="hairline opacity, 0-255")
    p.add_argument("--shadow", type=hex_rgb, default=hex_rgb("#231F1A"), help="shadow colour (Paper ink)")
    p.add_argument("--shadow-opacity", type=int, default=28, help="shadow opacity, percent")
    p.add_argument("--shadow-blur", type=int, default=10, help="shadow blur radius, px")
    p.add_argument("--shadow-offset", type=int, default=6, help="shadow drop, px (also added to the card's bottom)")
    p.add_argument("--colors", type=int, default=256, help="palette size for the PNG; 0 keeps full colour")
    args = p.parse_args(argv)

    if not args.input.is_dir():
        print(f"No folder {args.input}; nothing to frame.", file=sys.stderr)
        return 1
    sources = sorted(f for f in args.input.iterdir() if f.suffix.lower() in INPUT_SUFFIXES)
    if not sources:
        print(f"{args.input} has no .png, .jpg or .webp files; nothing to frame.")
        return 0

    args.output.mkdir(parents=True, exist_ok=True)
    for src in sources:
        dst = args.output / f"{src.stem}.png"
        image = frame(src, args)
        save(image, dst, args.colors)
        print(f"{src.name} -> {dst}  {image.width}x{image.height}  {dst.stat().st_size / 1024:.0f} KB")
    return 0


if __name__ == "__main__":
    sys.exit(main())

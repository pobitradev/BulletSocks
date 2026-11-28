#!/usr/bin/env python3
"""Regenerate the launcher icons (ic_launcher.png / ic_launcher_round.png).

ProxyPulse identity: a deep-navy radial background (#071530 centre fading to
#04091A), a vivid-blue (#2E7CF6) shield outline filled with the subcard tone
(#0A1D3F), and a light pulse line (#EAF2FF) through the shield — "lossless
security, minimal design". The geometry matches the adaptive-icon vector in
res/drawable/ic_launcher_foreground.xml (108-unit viewport) so the legacy
PNGs and the adaptive icon draw the same mark.

Usage: python3 tools/gen_launcher_icon.py [output_res_dir]
Requires: Python 3 + Pillow (pip install pillow).
"""
import math
import os
import sys

from PIL import Image, ImageDraw

BG_CENTER = (7, 21, 48)       # #071530
BG_EDGE = (4, 9, 26)          # #04091A
SHIELD_FILL = (10, 29, 63)    # #0A1D3F
SHIELD_LINE = (46, 124, 246)  # #2E7CF6
PULSE_LINE = (234, 242, 255)  # #EAF2FF

# density bucket -> launcher icon edge in px (48dp base)
DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

SS = 4  # supersampling factor for smooth edges


def background(size):
    """Radial gradient: BG_CENTER in the middle fading to BG_EDGE."""
    small = 128
    img = Image.new("RGB", (small, small))
    px = img.load()
    cx = cy = (small - 1) / 2.0
    maxd = math.hypot(cx, cy)
    for y in range(small):
        for x in range(small):
            t = min(1.0, math.hypot(x - cx, y - cy) / maxd)
            px[x, y] = tuple(
                round(BG_CENTER[i] + (BG_EDGE[i] - BG_CENTER[i]) * t)
                for i in range(3)
            )
    return img.resize((size, size), Image.BICUBIC).convert("RGBA")


def shield_points(scale):
    """Shield outline in 108-unit space (same path as the vector icon)."""
    pts108 = [
        (54, 25), (79, 32), (79, 52),
        (74.5, 66), (66, 77.5), (54, 84),
        (42, 77.5), (34, 66), (29, 52), (29, 32),
    ]
    return [(x * scale, y * scale) for x, y in pts108]


def pulse_points(scale):
    pts108 = [(37, 54), (46, 54), (51, 45), (57, 63), (62, 54), (71, 54)]
    return [(x * scale, y * scale) for x, y in pts108]


def render(size):
    big = size * SS
    scale = big / 108.0
    img = background(big)
    d = ImageDraw.Draw(img)
    d.polygon(shield_points(scale), fill=SHIELD_FILL + (255,),
              outline=SHIELD_LINE + (255,), width=max(2, int(3.2 * scale)))
    d.line(pulse_points(scale), fill=PULSE_LINE + (255,),
           width=max(2, int(3.4 * scale)), joint="curve")
    return img.resize((size, size), Image.LANCZOS)


def render_round(size):
    img = render(size)
    mask = Image.new("L", (size * SS, size * SS), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([0, 0, size * SS - 1, size * SS - 1], fill=255)
    mask = mask.resize((size, size), Image.LANCZOS)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def main():
    res_dir = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(os.path.abspath(__file__)), "..", "app", "src",
        "main", "res")
    for bucket, size in DENSITIES.items():
        out_dir = os.path.join(res_dir, "mipmap-" + bucket)
        os.makedirs(out_dir, exist_ok=True)
        render(size).save(os.path.join(out_dir, "ic_launcher.png"))
        render_round(size).save(os.path.join(out_dir, "ic_launcher_round.png"))
        print("wrote", bucket, size)


if __name__ == "__main__":
    main()

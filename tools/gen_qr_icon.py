#!/usr/bin/env python3
"""Regenerate the "Scan QR" action-bar icon (ic_scan_qr.png) at all densities.

The icon is a white QR-code glyph on a transparent background, drawn from the
fixed 24x24 module grid below (three finder patterns plus data modules).
The PNGs are binary build inputs, so they are not kept in git; this script
recreates them pixel-for-pixel. build-manual.sh runs it automatically when
the PNGs are missing.

Usage: python3 tools/gen_qr_icon.py [output_res_dir]
Requires: Python 3 + Pillow (pip install pillow).
"""
import os
import sys

from PIL import Image

# 24x24 module grid, '#' = white module, '.' = transparent.
GRID = [
    "#######..#.......#######",
    "#.....#....#.....#.....#",
    "#.###.#..#.......#.###.#",
    "#.###.#......#...#.###.#",
    "#.###.#...#......#.###.#",
    "#.....#.....#....#.....#",
    "#######..#.......#######",
    "........................",
    "........................",
    "....#....#........#.....",
    "......#....#....#.......",
    "..#..........#..........",
    ".....#....#.........#...",
    "#...........#....#......",
    "...#.....#....#.........",
    "......................#.",
    "..........#.....#.......",
    "#######.....#.....#.....",
    "#.....#..#...........#..",
    "#.###.#.................",
    "#.###.#....#.....#......",
    "#.###.#......#......#...",
    "#.....#........#...#....",
    "#######.................",
]

# density bucket -> scale factor relative to the 24px mdpi base
DENSITIES = {
    "mdpi": 1.0,
    "hdpi": 1.5,
    "xhdpi": 2.0,
    "xxhdpi": 3.0,
    "xxxhdpi": 4.0,
}


def render(scale):
    size = int(24 * scale)
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    for gy, row in enumerate(GRID):
        for gx, cell in enumerate(row):
            if cell != "#":
                continue
            for y in range(int(gy * scale), int((gy + 1) * scale)):
                for x in range(int(gx * scale), int((gx + 1) * scale)):
                    px[x, y] = (255, 255, 255, 255)
    return img


def main():
    if len(sys.argv) > 1:
        res_dir = sys.argv[1]
    else:
        res_dir = os.path.join(
            os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
            "app", "src", "main", "res",
        )
    for bucket, scale in DENSITIES.items():
        out_dir = os.path.join(res_dir, "drawable-" + bucket)
        os.makedirs(out_dir, exist_ok=True)
        out = os.path.join(out_dir, "ic_scan_qr.png")
        render(scale).save(out)
        print("wrote", out)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Regenerate the BulletSocks home-screen / scanner icons (premium set).

Drawn with Pillow at 4x supersampling: layered gradients, soft glows and
highlights in the ProxyPulse palette (deep-navy surfaces, blue #2E7CF6,
vivid blue #2E7CF6). Output goes to res/drawable-xxhdpi only (single
density bucket keeps the APK small; Android scales down cleanly).

The PNGs are binary build inputs, so they are not kept in git;
build-manual.sh runs this script automatically when they are missing.

Usage: python3 tools/gen_home_icons.py [output_res_dir]
Requires: Python 3 + Pillow (pip install pillow).
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

SS = 4  # supersampling factor

CTA = (46, 124, 246, 255)
CTA_LIGHT = (56, 189, 248, 255)
CTA_DEEP = (37, 99, 235, 255)
BRAND = (46, 124, 246, 255)
BRAND_TEXT = (56, 189, 248, 255)
INK = (4, 18, 46, 255)
TEXT = (234, 242, 255, 255)
SECONDARY = (163, 184, 216, 255)
SURF_HI = (27, 52, 97, 255)
SURF_LO = (10, 24, 54, 255)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(4))


def vgrad(w, h, top, bottom):
    img = Image.new("RGBA", (w, h))
    px = img.load()
    for y in range(h):
        c = lerp(top, bottom, y / max(1, h - 1))
        for x in range(w):
            px[x, y] = c
    return img


def apply_mask(grad, mask):
    out = Image.new("RGBA", grad.size, (0, 0, 0, 0))
    out.paste(grad, (0, 0), mask)
    return out


def finish(img, px):
    return img.resize((px, px), Image.LANCZOS)


def glow(base, layer, blur, tint=None):
    """Paste a blurred, optionally tinted copy of layer under itself."""
    g = layer.copy()
    if tint is not None:
        solid = Image.new("RGBA", g.size, tint)
        solid.putalpha(g.split()[3])
        g = solid
    g = g.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(g)
    base.alpha_composite(layer)


def rrect(draw, box, r, **kw):
    draw.rounded_rectangle(box, radius=r, **kw)


# ---------------------------------------------------------------- icons

def icon_logo(px):
    """Shield + pulse wordmark (header)."""
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(sil)
    cx, top, bot = s * 0.50, s * 0.10, s * 0.92
    hw = s * 0.34
    pts = [(cx - hw, top + s * 0.05), (cx, top), (cx + hw, top + s * 0.05),
           (cx + hw, s * 0.48), (cx + hw * 0.82, s * 0.72),
           (cx, bot), (cx - hw * 0.82, s * 0.72), (cx - hw, s * 0.48)]
    d.polygon(pts, fill=255)
    body = apply_mask(vgrad(s, s, SURF_HI, SURF_LO), sil)
    img.alpha_composite(body)
    # green rim: stroke the silhouette edge
    rim = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rim)
    rd.line(pts + [pts[0]], fill=CTA, width=int(s * 0.045), joint="curve")
    glow(img, rim, s * 0.02)
    # pulse line
    pulse = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pulse)
    y = s * 0.50
    line = [(s * 0.30, y), (s * 0.43, y), (s * 0.485, y - s * 0.11),
            (s * 0.565, y + s * 0.13), (s * 0.615, y), (s * 0.71, y)]
    pd.line(line, fill=TEXT, width=int(s * 0.05), joint="curve")
    for (x, yy) in (line[0], line[-1]):
        r = s * 0.025
        pd.ellipse([x - r, yy - r, x + r, yy + r], fill=TEXT)
    img.alpha_composite(pulse)
    return finish(img, px)


def icon_qr(px):
    """QR glyph inside scanner brackets."""
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(sil)
    m, arm, w = s * 0.10, s * 0.30, s * 0.085
    for (x, y, dx, dy) in ((m, m, 1, 1), (s - m, m, -1, 1),
                           (m, s - m, 1, -1), (s - m, s - m, -1, -1)):
        d.line([x, y, x + dx * arm, y], fill=255, width=int(w))
        d.line([x, y, x, y + dy * arm], fill=255, width=int(w))
        r = w / 2
        d.ellipse([x - r, y - r, x + r, y + r], fill=255)
    body = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil)
    glow(img, body, s * 0.025)
    # QR modules
    md = ImageDraw.Draw(img)
    u = s / 7.0
    mods = [(2, 2), (3, 2), (2, 3), (4, 3), (3, 4), (5, 2), (2, 5), (4, 4)]
    for (gx, gy) in mods:
        rrect(md, [gx * u + u * 0.18, gy * u + u * 0.18,
                   (gx + 1) * u - u * 0.18, (gy + 1) * u - u * 0.18],
              u * 0.16, fill=TEXT)
    return finish(img, px)


def icon_paste(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # soft shadow
    sh = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle(
        [s * 0.24, s * 0.20, s * 0.78, s * 0.90], radius=s * 0.09,
        fill=(0, 0, 0, 120))
    img.alpha_composite(sh.filter(ImageFilter.GaussianBlur(s * 0.03)))
    # board with gradient
    sil = Image.new("L", (s, s), 0)
    ImageDraw.Draw(sil).rounded_rectangle(
        [s * 0.22, s * 0.16, s * 0.76, s * 0.88], radius=s * 0.09, fill=255)
    img.alpha_composite(apply_mask(vgrad(s, s, SURF_HI, SURF_LO), sil))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([s * 0.22, s * 0.16, s * 0.76, s * 0.88],
                        radius=s * 0.09, outline=(237, 244, 241, 70),
                        width=int(s * 0.02))
    # clip
    sil2 = Image.new("L", (s, s), 0)
    ImageDraw.Draw(sil2).rounded_rectangle(
        [s * 0.36, s * 0.08, s * 0.62, s * 0.26], radius=s * 0.06, fill=255)
    clip = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil2)
    glow(img, clip, s * 0.02)
    d = ImageDraw.Draw(img)
    # text lines
    for i, (y, ln, col) in enumerate(((0.42, 0.34, SECONDARY),
                                       (0.56, 0.40, SECONDARY),
                                       (0.70, 0.26, CTA))):
        d.rounded_rectangle([s * 0.33, s * y, s * (0.33 + ln), s * (y + 0.07)],
                            radius=s * 0.035, fill=col)
    return finish(img, px)


def icon_apps(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    cols = [(CTA_LIGHT, CTA_DEEP), (BRAND_TEXT, BRAND),
            (BRAND_TEXT, BRAND), (CTA_LIGHT, CTA_DEEP)]
    pos = [(0.14, 0.14), (0.54, 0.14), (0.14, 0.54), (0.54, 0.54)]
    for (top, bot), (x, y) in zip(cols, pos):
        sil = Image.new("L", (s, s), 0)
        ImageDraw.Draw(sil).rounded_rectangle(
            [s * x, s * y, s * (x + 0.32), s * (y + 0.32)],
            radius=s * 0.09, fill=255)
        tile = apply_mask(vgrad(s, s, top, bot), sil)
        glow(img, tile, s * 0.015)
        d = ImageDraw.Draw(img)
        d.ellipse([s * (x + 0.06), s * (y + 0.05), s * (x + 0.13),
                   s * (y + 0.12)], fill=(255, 255, 255, 90))
    return finish(img, px)


def gear_silhouette(s, teeth=8):
    sil = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(sil)
    cx = cy = s / 2
    r_out, r_root, r_disc = s * 0.46, s * 0.36, s * 0.335
    for i in range(teeth):
        a = 2 * math.pi * i / teeth
        layer = Image.new("L", (s, s), 0)
        ld = ImageDraw.Draw(layer)
        tw = s * 0.085
        ld.rectangle([cx - tw, cy - r_out, cx + tw, cy - r_root + s * 0.05],
                     fill=255)
        sil = ImageChops_add(sil, layer.rotate(math.degrees(a), center=(cx, cy)))
    d = ImageDraw.Draw(sil)
    d.ellipse([cx - r_disc, cy - r_disc, cx + r_disc, cy + r_disc], fill=255)
    return sil


def ImageChops_add(a, b):
    from PIL import ImageChops
    return ImageChops.add(a, b)


def icon_settings(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = gear_silhouette(s)
    body = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil)
    glow(img, body, s * 0.02)
    d = ImageDraw.Draw(img)
    cx = cy = s / 2
    r = s * 0.155
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(10, 20, 16, 255))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(255, 255, 255, 110),
              width=int(s * 0.02))
    r2 = s * 0.06
    d.ellipse([cx - r2, cy - r2, cx + r2, cy + r2], fill=TEXT)
    return finish(img, px)


def icon_home(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(sil)
    d.polygon([(s * 0.08, s * 0.52), (s * 0.50, s * 0.13),
               (s * 0.92, s * 0.52), (s * 0.80, s * 0.52),
               (s * 0.80, s * 0.88), (s * 0.20, s * 0.88),
               (s * 0.20, s * 0.52)], fill=255)
    body = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil)
    glow(img, body, s * 0.02)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([s * 0.42, s * 0.62, s * 0.58, s * 0.88],
                        radius=s * 0.03, fill=INK)
    return finish(img, px)


def icon_profiles(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    for i, (top, bot, y) in enumerate(((CTA_LIGHT, CTA_DEEP, 0.60),
                                       (BRAND_TEXT, BRAND, 0.38),
                                       (CTA_LIGHT, CTA_DEEP, 0.16))):
        sil = Image.new("L", (s, s), 0)
        d = ImageDraw.Draw(sil)
        d.polygon([(s * 0.50, s * y), (s * 0.90, s * (y + 0.17)),
                   (s * 0.50, s * (y + 0.34)), (s * 0.10, s * (y + 0.17))],
                  fill=255)
        layer = apply_mask(vgrad(s, s, top, bot), sil)
        if i == 2:
            glow(img, layer, s * 0.015)
        else:
            img.alpha_composite(layer)
    return finish(img, px)


def icon_check(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = Image.new("L", (s, s), 0)
    ImageDraw.Draw(sil).ellipse(
        [s * 0.08, s * 0.08, s * 0.92, s * 0.92], fill=255)
    body = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil)
    glow(img, body, s * 0.03)
    d = ImageDraw.Draw(img)
    d.ellipse([s * 0.20, s * 0.13, s * 0.62, s * 0.42],
              fill=(255, 255, 255, 55))
    pts = [(s * 0.30, s * 0.52), (s * 0.45, s * 0.67), (s * 0.72, s * 0.36)]
    d.line(pts, fill=(255, 255, 255, 255), width=int(s * 0.11), joint="curve")
    for (x, y) in (pts[0], pts[-1]):
        r = s * 0.055
        d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, 255))
    return finish(img, px)


def icon_chevron(px):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    pts = [(s * 0.36, s * 0.22), (s * 0.66, s * 0.50), (s * 0.36, s * 0.78)]
    d.line(pts, fill=SECONDARY, width=int(s * 0.11), joint="curve")
    for (x, y) in pts:
        r = s * 0.055
        d.ellipse([x - r, y - r, x + r, y + r], fill=SECONDARY)
    return finish(img, px)


def power_glyph(px, color, glow_it):
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    layer = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    cx, cy, r = s * 0.50, s * 0.54, s * 0.30
    w = int(s * 0.075)
    d.arc([cx - r, cy - r, cx + r, cy + r], start=-48, end=228,
          fill=color, width=w)
    for ang in (-48, 228):
        x = cx + r * math.cos(math.radians(ang))
        y = cy + r * math.sin(math.radians(ang))
        d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=color)
    d.line([cx, s * 0.16, cx, s * 0.52], fill=color, width=w)
    d.ellipse([cx - w / 2, s * 0.16 - w / 2, cx + w / 2, s * 0.16 + w / 2],
              fill=color)
    d.ellipse([cx - w / 2, s * 0.52 - w / 2, cx + w / 2, s * 0.52 + w / 2],
              fill=color)
    if glow_it:
        glow(img, layer, s * 0.03, tint=CTA)
    else:
        img.alpha_composite(layer)
    return finish(img, px)


def icon_scan_corner(px):
    """One L-shaped viewfinder bracket (top-left); rotated in the layout."""
    s = px * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    sil = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(sil)
    w = s * 0.13
    off = s * 0.08
    arm = s * 0.78
    r = w / 2
    # Two capsule bars (vertical + horizontal) unioned into a clean L.
    d.rounded_rectangle([off, off, off + w, off + arm], radius=r, fill=255)
    d.rounded_rectangle([off, off, off + arm, off + w], radius=r, fill=255)
    body = apply_mask(vgrad(s, s, CTA_LIGHT, CTA_DEEP), sil)
    glow(img, body, s * 0.03)
    return finish(img, px)


ICONS = {
    # name -> (dp size, renderer)
    "ic_home_logo": (40, icon_logo),
    "ic_home_qr": (30, icon_qr),
    "ic_home_paste": (26, icon_paste),
    "ic_home_apps": (26, icon_apps),
    "ic_home_settings": (26, icon_settings),
    "ic_home_home": (26, icon_home),
    "ic_home_profiles": (26, icon_profiles),
    "ic_home_check": (26, icon_check),
    "ic_home_chevron": (20, icon_chevron),
    "ic_power_off": (62, lambda px: power_glyph(px, (217, 251, 234, 255), True)),
    "ic_power_on": (62, lambda px: power_glyph(px, INK, False)),
    "ic_scan_corner": (54, icon_scan_corner),
}


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    res = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        here, "..", "app", "src", "main", "res")
    outdir = os.path.join(res, "drawable-xxhdpi")
    os.makedirs(outdir, exist_ok=True)
    for name, (dp, fn) in ICONS.items():
        px = dp * 3  # xxhdpi = 3x
        img = fn(px)
        path = os.path.join(outdir, name + ".png")
        img.save(path, optimize=True)
        print("wrote", path, img.size, os.path.getsize(path), "bytes")


if __name__ == "__main__":
    main()

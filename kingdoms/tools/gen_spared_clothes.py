"""Draws what the people of the Spared wear, with gen_wayfarer_looks.py's own outfits, ramps and rules: east of the line slate and
brass, buttoned up and all alike; west of it moss and undyed linen, mended, no two alike; and the foundry's hands in leather and soot.

Run from the kingdoms project root: python3 tools/gen_spared_clothes.py
"""
import os
import random
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_wayfarer_looks as wayfarers  # noqa: E402

OUT = "src/main/resources/assets/jaymoskingdoms/skins/clothing/spared/{}.png"
SLATE, IRON, BRASS, CHALK, INK = "#4d5866", "#363c47", "#b08d45", "#cfd0c8", "#23262e"
MOSS, LINEN, BARK, FERN, CLAY = "#5c6b3f", "#cbbf9f", "#5a4430", "#7f8f56", "#9a6040"
SOOT, HIDE = "#2b2828", "#6b4b30"


def suit(shirt, over, colour, trim, legs, belt=INK, boots=INK, height=4, **more):
    return {"shirt": shirt, "sleeves": more.pop("sleeves", "long"), "over": {"kind": over, "colour": colour, "trim": trim}, "belt": belt,
            "legs": {"kind": more.pop("leg", "breeches"), "colour": legs}, "boots": boots, "boot_height": height, **more}


OUTFITS = {
    "east_0": suit(CHALK, "coat", SLATE, BRASS, IRON),
    "east_1": suit(CHALK, "jerkin", SLATE, IRON, IRON, belt=BRASS),
    "east_2": suit(SLATE, "coat", IRON, CHALK, SLATE),
    "east_3": suit(CHALK, "gambeson", IRON, BRASS, SLATE, leg="hose"),
    "guard_0": suit(IRON, "gambeson", SLATE, BRASS, INK, height=6, bracers=INK),
    "guard_1": suit(INK, "gambeson", IRON, BRASS, SLATE, height=6, bracers=BRASS, strap=INK),
    "clerk": suit(CHALK, "coat", INK, BRASS, IRON, belt=BRASS),
    "seer": suit(CHALK, "coat", CHALK, SLATE, SLATE, belt=SLATE),
    "lord": suit(INK, "coat", IRON, BRASS, INK, belt=BRASS, height=6, bracers=BRASS),
    "west_0": suit(LINEN, "jerkin", MOSS, BARK, BARK, belt=BARK, boots=BARK, sleeves="rolled"),
    "west_1": suit(FERN, "jerkin", BARK, LINEN, MOSS, belt=LINEN, boots=BARK, sleeves="rolled"),
    "west_2": suit(LINEN, "gambeson", CLAY, LINEN, BARK, belt=BARK, boots=BARK),
    "west_3": suit(CLAY, "coat", FERN, BARK, BARK, belt=BARK, boots=BARK),
    "hunter_0": suit(MOSS, "gambeson", BARK, CLAY, MOSS, belt=INK, boots=BARK, height=6, bracers=BARK, strap=CLAY),
    "hunter_1": suit(BARK, "jerkin", MOSS, CLAY, BARK, belt=INK, boots=BARK, height=6, bracers=CLAY),
    "boss": suit(CHALK, "coat", SOOT, BRASS, IRON, belt=HIDE, boots=INK, height=5, bracers=HIDE, strap=HIDE),
    "robber_0": suit(SOOT, "gambeson", CLAY, INK, SLATE, belt=BRASS, boots=INK, height=6, bracers=HIDE, strap=INK),
    "robber_1": suit(CLAY, "jerkin", INK, HIDE, HIDE, belt=HIDE, boots=INK, height=5, bracers=INK),
    "head": suit(LINEN, "coat", MOSS, LINEN, BARK, belt=CLAY, boots=BARK, height=5),
    "hand_0": suit(SOOT, "jerkin", HIDE, SOOT, SOOT, belt=SOOT, boots=SOOT, sleeves="rolled", pattern="soot_cuffs"),
    "hand_1": suit(CHALK, "jerkin", SOOT, HIDE, HIDE, belt=HIDE, boots=SOOT, sleeves="rolled", pattern="soot_cuffs"),
}


def bark():
    """What's under a face that isn't theirs: pale bark over all of them, the grain running down, moss in the cracks, and two holes for eyes."""
    img, r = Image.new("RGBA", (64, 64), (0, 0, 0, 0)), random.Random(23)
    ramp = [(238, 232, 216, 255), (217, 209, 190, 255), (190, 180, 158, 255), (150, 139, 118, 255), (104, 94, 78, 255)]
    parts = [(0, 0, 8, 8, 8), (16, 16, 8, 12, 4), (40, 16, 4, 12, 4), (0, 16, 4, 12, 4), (32, 48, 4, 12, 4), (16, 48, 4, 12, 4)]
    for u, v, w, h, d in parts:
        for x0, y0, fw, fh, shade in ((u + d, v, w, d, 0), (u + d + w, v, w, d, 3), (u, v + d, d, h, 2), (u + d, v + d, w, h, 1), (u + d + w, v + d, d, h, 2), (u + 2 * d + w, v + d, w, h, 2)):
            for x in range(fw):
                grain = r.choice((-1, 0, 0, 0, 1))
                for y in range(fh):
                    s = shade + grain + (1 if r.random() < 0.12 else 0) + (1 if (x * 5 + y) % 11 == 0 else 0)
                    img.putpixel((x0 + x, y0 + y), ramp[max(0, min(4, s))] if r.random() > 0.03 else (110, 128, 84, 255))
    ink, deep = (38, 32, 28, 255), (70, 60, 50, 255)
    for x, y in ((9, 12), (10, 12), (13, 12), (14, 12), (10, 13), (13, 13), (9, 11), (14, 11)):
        img.putpixel((x, y), ink)
    for x, y in ((10, 11), (13, 11), (9, 13), (14, 13), (11, 15), (12, 15), (10, 10), (12, 9)):
        img.putpixel((x, y), deep)
    return img


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    bark().save(OUT.format("face"))
    for name, outfit in OUTFITS.items():
        wayfarers.draw(outfit).save(OUT.format(name))


if __name__ == "__main__":
    main()

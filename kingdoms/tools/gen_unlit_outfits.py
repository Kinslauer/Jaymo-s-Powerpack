"""Draws the Unlit's outfits as MCA clothing (Uniforms.unlit): soot robes for each rank, with a bone mask on the hat
layer over the face (eye holes left clear, so the villager's own eyes look out) and the rank's marks. The head itself is
left bare for the villager's own face and hair, and no skin is painted, so their own hands show. Four of each rank, a
shade apart (Andy: "each outfit needs at least 4 variations so they dont all look the same"). Original art.

Ranks (Unlit.Rank): acolyte (undyed robe, rope belt, half mask), bonereader (grey robe, a string of bone beads, hood,
full mask), gravewright (earth-stained robe, leather apron, mask with a jaw), deacon (black robe, tallow-yellow stole,
hood), hierophant (black robe trimmed in bone, a violet sash, a skull mask crowned with bone).

Run from the repository root: python3 -I kingdoms/tools/gen_unlit_outfits.py
"""
import os
import sys

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import gen_awakening_assets as aw  # noqa: E402

OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "skins", "clothing", "unlit")
RANKS = ("acolyte", "bonereader", "gravewright", "deacon", "hierophant")
# each variant's shade of the robe (a share toward black, or toward white when negative)
SHADES = (0.0, 0.1, -0.08, 0.18)

ROBE = {"acolyte": (0x5C, 0x55, 0x4C), "bonereader": (0x3A, 0x38, 0x3C), "gravewright": (0x4A, 0x3C, 0x2E),
        "deacon": (0x24, 0x22, 0x26), "hierophant": (0x18, 0x16, 0x1A)}
HOOD = {"bonereader": (0x2C, 0x2A, 0x2E), "deacon": (0x1A, 0x18, 0x1C), "hierophant": (0x10, 0x0E, 0x12)}
BONE, BONE_DARK = (0xD8, 0xD0, 0xBC), (0xA8, 0x9E, 0x88)
SOCKET = (0x14, 0x10, 0x12)
ROPE, LEATHER, TALLOW, VIOLET = (0x9A, 0x84, 0x5A), (0x6A, 0x50, 0x36), (0xC8, 0xB0, 0x6A), (0x6A, 0x4A, 0x8A)
BOOTS = (0x26, 0x22, 0x1E)


def shade(c, s):
    return aw.mix(c, (0, 0, 0), s) if s >= 0 else aw.mix(c, (255, 255, 255), -s)


def outfit(rank, s):
    """{rank}'s robes and mask, shaded {s}, as MCA clothing."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = img.load()
    robe = shade(ROBE[rank], s)
    dark = aw.mix(robe, (0, 0, 0), 0.35)

    def body(face, x, y, w, h):
        if face in ("top", "bottom"):
            return dark
        c = aw.grain(robe, x, y)
        if y == 0:
            c = dark
        if rank == "acolyte" and y == 7:
            c = ROPE
        if rank == "bonereader" and face == "front" and x == y and y < 8 and y % 2 == 1:
            c = BONE  # a string of bone beads across the chest
        if rank == "gravewright" and face == "front" and 6 <= y and 1 <= x <= w - 2:
            c = aw.grain(LEATHER, x, y, 6)
        if rank == "deacon" and face in ("front", "back") and x in (2, 5):
            c = TALLOW
        if rank == "hierophant":
            if y == 7:
                c = VIOLET
            if y == h - 1 or face == "front" and x in (3, 4) and y < 7:
                c = BONE
        return c

    def arm(face, x, y, w, h):
        if face == "bottom" or y >= 10:
            return None  # their own hands
        if face == "top":
            return dark
        if rank == "hierophant" and y == 9:
            return BONE
        if rank == "deacon" and y == 9:
            return TALLOW
        return aw.grain(robe, x, y)

    def leg(face, x, y, w, h):
        if face == "bottom" or y >= 9:
            return BOOTS
        if face == "top":
            return dark
        if rank == "gravewright" and y >= 6:
            return aw.grain(aw.mix(robe, (0x3A, 0x30, 0x24), 0.5), x, y, 14)  # grave dirt to the knee
        return aw.grain(aw.mix(robe, dark, 0.2), x, y)

    hood = HOOD.get(rank)

    def hat(face, x, y, w, h):
        if face == "front":
            # the bone mask: eye holes clear (their own eyes), the acolyte's only to the nose
            if y in (3, 4) and x in (1, 2, 5, 6):
                return None
            if rank == "acolyte" and y >= 6:
                return None
            if y == 5 and x in (3, 4):
                return SOCKET  # the nose hole
            if rank in ("gravewright", "hierophant", "bonereader", "deacon") and y == 6 and x % 2 == 1 and 1 <= x <= 6:
                return BONE_DARK  # teeth
            if y == 0 and hood is not None:
                return aw.grain(shade(hood, s), x, y, 8)
            return aw.grain(BONE, x, y, 6)
        if face == "top" and rank == "hierophant" and (x in (0, w - 1) or y in (0, h - 1)) and (x + y) % 2 == 0:
            return BONE  # a crown of bone
        if hood is None:
            if face in ("right", "left") and 2 <= y <= 3:
                return BONE_DARK  # the mask's strap
            if face == "back" and 2 <= y <= 3:
                return BONE_DARK
            return None
        if face == "bottom":
            return None
        if face in ("right", "left") and y >= 7:
            return None
        return aw.grain(shade(hood, s), x, y, 8)

    aw.paint(px, "body", body)
    for a in ("right_arm", "left_arm"):
        aw.paint(px, a, arm)
    for l in ("right_leg", "left_leg"):
        aw.paint(px, l, leg)
    aw.paint(px, "hat", hat)
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    sheet = Image.new("RGBA", (64 * len(SHADES), 64 * len(RANKS)), (0, 0, 0, 0))
    for row, rank in enumerate(RANKS):
        for i, s in enumerate(SHADES):
            img = outfit(rank, s)
            path = os.path.join(OUT, "%s_%d.png" % (rank, i))
            img.save(path)
            sheet.paste(img, (64 * i, 64 * row))
            print("drew", path)
    os.makedirs(os.path.join(ROOT, "kingdoms", "build"), exist_ok=True)
    sheet.save(os.path.join(ROOT, "kingdoms", "build", "unlit-outfits-sheet.png"))


if __name__ == "__main__":
    main()

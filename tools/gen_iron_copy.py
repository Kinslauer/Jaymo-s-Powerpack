#!/usr/bin/env python3
"""Draws a copy of the Iron-Master (Powers power.zfighter.parthenon.IronCopy) on the player's 64x64 layout: a man's shape beaten out of
ships' plating, welds glowing where the pieces meet, a lit slit for eyes. One sheet for the body and one for what glows.
Run: python3 tools/gen_iron_copy.py
"""
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "rogue_fighter")
STEEL = ((40, 40, 45), (62, 62, 67), (88, 87, 91), (116, 114, 115), (146, 143, 140))
DARK = ((22, 22, 26), (34, 34, 39), (50, 49, 54), (68, 66, 70), (90, 87, 88))
RUST = ((54, 27, 20), (84, 42, 28), (116, 60, 38), (142, 82, 50), (168, 106, 68))
FIRE = ((184, 72, 20), (240, 132, 40), (255, 206, 110))
# name, u, v, w, h, d, colours
PARTS = (("head", 0, 0, 8, 8, 8, STEEL), ("body", 16, 16, 8, 12, 4, STEEL), ("right_arm", 40, 16, 4, 12, 4, DARK), ("left_arm", 32, 48, 4, 12, 4, STEEL),
         ("right_leg", 0, 16, 4, 12, 4, STEEL), ("left_leg", 16, 48, 4, 12, 4, DARK))


def faces(u, v, w, h, d):
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h),
            "back": (u + 2 * d + w, v + d, w, h)}


def main():
    body, glow = Image.new("RGBA", (64, 64), (0, 0, 0, 0)), Image.new("RGBA", (64, 64), (0, 0, 0, 0))

    def hot(x, y, heat):
        body.putpixel((x, y), FIRE[heat] + (255,))
        glow.putpixel((x, y), FIRE[heat] + (255,))

    for part, u, v, w, h, d, colours in PARTS:
        rng = random.Random(part)
        for face, (x0, y0, fw, fh) in faces(u, v, w, h, d).items():
            tone = {"top": 3, "bottom": 1, "front": 3, "back": 2}.get(face, 2)
            for y in range(fh):
                for x in range(fw):
                    long = part != "head" and face not in ("top", "bottom")
                    # plates lapped down it, each lit along its top; one in three off another ship
                    band = (y + (1 if part.startswith("right") else 0)) // 4 if long else 0
                    paint = RUST if long and (band * 7 + len(part)) % 5 == 1 else colours
                    row = (y + (1 if part.startswith("right") else 0)) % 4 if long else y
                    shade = tone + (row == 0) - (long and row == 3) - (rng.random() < 0.12)
                    body.putpixel((x0 + x, y0 + y), paint[max(0, min(4, shade))] + (255,))
        f = faces(u, v, w, h, d)
        if part == "head":
            x0, y0, _, _ = f["front"]
            for x in range(8):
                # a brow, the lit slit, a jaw in two plates
                body.putpixel((x0 + x, y0 + 2), STEEL[4] + (255,))
                body.putpixel((x0 + x, y0 + 3), DARK[0] + (255,))
                body.putpixel((x0 + x, y0 + 4), DARK[0] + (255,))
                body.putpixel((x0 + x, y0 + 5), STEEL[3 if x not in (3, 4) else 1] + (255,))
                body.putpixel((x0 + x, y0 + 7), DARK[1 + x % 2] + (255,))
            for x in (1, 2, 5, 6):
                hot(x0 + x, y0 + 4, 2 if x in (2, 5) else 1)
            for side in ("right", "left"):
                sx, sy, _, _ = f[side]
                for y in range(2, 6):
                    for x in range(3, 6):
                        body.putpixel((sx + x, sy + y), RUST[1 + (y == 2) * 2 + (x == 3)] + (255,))
        elif part == "body":
            x0, y0, _, _ = f["front"]
            # a weld down across the chest, and what's left of him behind a grille in the middle of it
            for i, x in enumerate((0, 1, 2, 3, 4, 5, 6, 7)):
                hot(x0 + x, y0 + 1 + (i * 5) // 8 + (i % 3 == 1), 0 if i % 3 else 1)
            for y in range(6, 9):
                for x in range(3, 5):
                    hot(x0 + x, y0 + y, 2 if y == 7 else 1)
                for x in (2, 5):
                    body.putpixel((x0 + x, y0 + y), DARK[0] + (255,))
            bx, by, _, _ = f["back"]
            for y in range(12):
                hot(bx + 3 + (y // 3) % 2, by + y, 0 if y % 4 else 1)
        else:
            # hot at the joints: where it comes apart
            for face in ("right", "front", "left", "back"):
                x0, y0, fw, _ = f[face]
                for x in range(fw):
                    hot(x0 + x, y0, 0 if (x + len(face)) % 3 else 1)
                    if (x + len(face)) % 2:
                        hot(x0 + x, y0 + 6, 0)
    body.save(os.path.join(OUT, "iron_copy.png"))
    glow.save(os.path.join(OUT, "iron_copy_glow.png"))


if __name__ == "__main__":
    main()

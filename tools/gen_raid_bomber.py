#!/usr/bin/env python3
"""Draws a falling world's bomber and its bombs, and the great star gun (Powers power.zfighter.incursion).

The bomber's cubes are listed here and written into client RaidBomberModel between its cubes: marks, so the shape and the
sheet stay together. Flat plates with dark seams and rivets, a few colours each, lit from above.
Run: python3 tools/gen_raid_bomber.py
"""
import json
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
MODEL = os.path.join(ROOT, "src", "client", "java", "com", "jaymospowers", "client", "power", "zfighter", "incursion", "RaidBomberModel.java")
SHEET = (256, 128)
# dark to light
HULL = ((38, 30, 36), (54, 43, 50), (72, 58, 64), (92, 75, 80))
RUST = ((74, 26, 24), (108, 38, 30), (142, 56, 40), (170, 78, 54))
IRON = ((30, 30, 36), (46, 47, 54), (66, 68, 76), (90, 93, 101))
LAMP = ((170, 50, 26), (226, 96, 40), (255, 164, 72), (255, 226, 150))
# part, u, v, x, y, z, w, h, d, colours, mirrored copies share a patch
CUBES = [
    ("body", 0, 0, -7, -16, -30, 14, 10, 60, HULL),
    ("body", 148, 34, -5, -15, 30, 10, 8, 8, RUST),
    ("body", 0, 70, 7, -13, -10, 40, 3, 18, HULL),
    ("body", 0, 70, -47, -13, -10, 40, 3, 18, HULL),
    ("body", 148, 0, 18, -12, -14, 10, 10, 24, RUST),
    ("body", 148, 0, -28, -12, -14, 10, 10, 24, RUST),
    ("body", 184, 34, -1.5, -30, -30, 3, 14, 14, RUST),
    ("body", 116, 70, -4, -6, -14, 8, 2, 28, IRON),
    ("lit", 0, 92, -5, -18, 20, 10, 2, 1, LAMP),
    ("lit", 24, 92, 19, -11, -15, 8, 8, 1, LAMP),
    ("lit", 24, 92, -27, -11, -15, 8, 8, 1, LAMP),
    ("bomb", 60, 92, -3, -13, -3, 6, 12, 6, IRON),
    ("bomb", 100, 104, -5, -16, -1, 10, 4, 2, RUST),
    ("bomb", 128, 104, -1, -16, -5, 2, 4, 10, RUST),
]


def plate(img, x0, y0, w, h, colours, tone, seed, lamp):
    """One face: a plate with a lit top edge, a dark lower one, seams every so often and rivets by them."""
    rng = random.Random(seed)
    for y in range(h):
        for x in range(w):
            shade = tone
            if lamp:
                edge = min(x, y, w - 1 - x, h - 1 - y)
                shade = min(3, 1 + edge)
            else:
                if y == 0:
                    shade += 1
                if y == h - 1:
                    shade -= 1
                if w > 12 and x % 10 == 9 or h > 12 and y % 10 == 9:
                    shade -= 1
                elif w > 12 and x % 10 in (0, 8) and y % 4 == 1:
                    shade += 1
                elif rng.random() < 0.06:
                    shade -= 1
            img.putpixel((x0 + x, y0 + y), colours[max(0, min(3, shade))] + (255,))


def sheet():
    img = Image.new("RGBA", SHEET)
    for i, (part, u, v, x, y, z, w, h, d, colours) in enumerate(CUBES):
        lamp = colours is LAMP
        # vanilla's unwrapping: down and up over the four sides
        plate(img, u + d, v, w, d, colours, 3 if not lamp else 2, i, lamp)
        plate(img, u + d + w, v, w, d, colours, 0 if not lamp else 2, i + 20, lamp)
        plate(img, u, v + d, d, h, colours, 1, i + 40, lamp)
        plate(img, u + d, v + d, w, h, colours, 2, i + 60, lamp)
        plate(img, u + d + w, v + d, d, h, colours, 1, i + 80, lamp)
        plate(img, u + 2 * d + w, v + d, w, h, colours, 2, i + 100, lamp)
    # a red eye on each wing's upper side
    for ox in (18 + 28,):
        for y in range(8):
            for x in range(8):
                r = (x - 3.5) ** 2 + (y - 3.5) ** 2
                if r < 16:
                    img.putpixel((ox + x, 70 + 5 + y), (RUST[3] if r > 7 else (24, 16, 20) if r > 2 else LAMP[2]) + (255,))
    os.makedirs(os.path.join(ASSETS, "textures", "entity"), exist_ok=True)
    img.save(os.path.join(ASSETS, "textures", "entity", "raid_bomber.png"))


def table():
    with open(MODEL) as f:
        text = f.read()
    rows = "".join("\t\t{\"%s\", %d, %d, %sF, %sF, %sF, %dF, %dF, %dF},\n" % (c[0], c[1], c[2], *("%g" % n for n in c[3:6]), *c[6:9]) for c in CUBES)
    a, b = text.index("// cubes:start\n") + len("// cubes:start\n"), text.index("\t\t// cubes:end")
    with open(MODEL, "w") as f:
        f.write(text[:a] + rows + text[b:])


def gun():
    out = os.path.join(ASSETS, "textures", "block")
    side = Image.new("RGBA", (16, 16))
    plate(side, 0, 0, 16, 16, IRON, 2, 3, False)
    for y in (3, 11):
        for x in range(16):
            side.putpixel((x, y), (IRON[0] if x % 4 == 3 else RUST[2 if y == 3 else 1]) + (255,))
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14), (1, 8), (14, 8)):
        side.putpixel((x, y), IRON[3] + (255,))
    side.save(os.path.join(out, "star_gun_side.png"))
    top = Image.new("RGBA", (16, 16))
    plate(top, 0, 0, 16, 16, IRON, 2, 5, False)
    for y in range(16):
        for x in range(16):
            r = max(abs(x - 7.5), abs(y - 7.5))
            if 4 < r < 6:
                top.putpixel((x, y), RUST[2 if x + y < 15 else 1] + (255,))
    top.save(os.path.join(out, "star_gun_top.png"))
    # star metal's own purple, dull at rest and beating when armed
    star = ((40, 26, 58), (74, 46, 108), (122, 82, 172), (186, 146, 232), (238, 220, 255))

    def core(heat):
        img = Image.new("RGBA", (16, 16))
        for y in range(16):
            for x in range(16):
                r = max(abs(x - 7.5), abs(y - 7.5))
                step = 0 if r > 7 else 1 if r > 5 else 2 if r > 3 else 3
                img.putpixel((x, y), star[max(0, min(4, step + heat - (1 if (x + y) % 5 == 0 else 0)))] + (255,))
        return img

    core(-1).save(os.path.join(out, "star_gun_core.png"))
    beat = (0, 0, 1, 1, 2, 1, 1, 0)
    strip = Image.new("RGBA", (16, 16 * len(beat)))
    for i, heat in enumerate(beat):
        strip.paste(core(heat), (0, 16 * i))
    strip.save(os.path.join(out, "star_gun_core_armed.png"))
    with open(os.path.join(out, "star_gun_core_armed.png.mcmeta"), "w") as f:
        f.write('{\n  "animation": {\n    "frametime": 3\n  }\n}\n')
    # base, housing, barrel with two collars, the muzzle's ring, and four struts
    boxes = [((-6, 0, -6), (22, 4, 22), "side", "top"), ((0, 4, 0), (16, 10, 16), "side", "top"), ((4, 10, 4), (12, 30, 12), "side", "core"),
             ((2, 13, 2), (14, 16, 14), "side", "top"), ((2, 21, 2), (14, 24, 14), "side", "top"), ((3, 28, 3), (13, 32, 13), "core", "core"),
             ((-4, 4, 6), (0, 14, 10), "side", "side"), ((16, 4, 6), (20, 14, 10), "side", "side"),
             ((6, 4, -4), (10, 14, 0), "side", "side"), ((6, 4, 16), (10, 14, 20), "side", "side")]
    elements = []
    for lo, hi, around, up in boxes:
        w, h, d = (min(16, hi[i] - lo[i]) for i in range(3))
        faces = {}
        for face, (a, b) in {"north": (w, h), "south": (w, h), "west": (d, h), "east": (d, h), "up": (w, d), "down": (w, d)}.items():
            u, v = (16 - a) / 2, (16 - b) / 2
            faces[face] = {"uv": [u, v, u + a, v + b], "texture": "#" + (up if face in ("up", "down") else around)}
        elements.append({"from": list(lo), "to": list(hi), "faces": faces})
    for name, lit in (("star_gun", "star_gun_core"), ("star_gun_armed", "star_gun_core_armed")):
        with open(os.path.join(ASSETS, "models", "block", name + ".json"), "w") as f:
            json.dump({"parent": "minecraft:block/block", "textures": {"side": "jaymospowers:block/star_gun_side", "top": "jaymospowers:block/star_gun_top",
                       "core": "jaymospowers:block/" + lit, "particle": "jaymospowers:block/star_gun_side"}, "elements": elements}, f, indent=2)
    with open(os.path.join(ASSETS, "blockstates", "star_gun.json"), "w") as f:
        json.dump({"variants": {"armed=false": {"model": "jaymospowers:block/star_gun"}, "armed=true": {"model": "jaymospowers:block/star_gun_armed"}}}, f, indent=2)


if __name__ == "__main__":
    sheet()
    table()
    gun()

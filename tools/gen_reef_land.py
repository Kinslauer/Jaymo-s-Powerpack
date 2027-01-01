#!/usr/bin/env python3
"""The Black Reef's own blocks and its star's splinter, painted as pixel grids in the pack's look (docs/Vanilla-Style.md):

* `block/reef/reef_hide.png`: the ground, plates of black hide lapping over each other;
* `block/reef/reef_vein.png`, `reef_vein_lit.png`: the hide with a vein in it, dull, and with the star's light coming up it;
* `block/reef/living_black.png`: the pools, eight frames of a slow oily swirl;
* `block/reef/swallowed_star.png`: the star's crust, four frames;
* `item/star_piece.png`: a splinter of it;
* `entity/pale_drake.png`, `pale_drake_glowmask.png`: the drake inside the black, from the Reef's.

    python3 tools/gen_reef_land.py
"""
import math
import os

from PIL import Image

ART = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers", "textures")
HIDE = [(14, 12, 18), (22, 20, 27), (31, 28, 37), (42, 38, 49), (56, 51, 64)]
VEIN = [(74, 12, 18), (128, 22, 24), (186, 38, 32)]
LIT = [(196, 48, 24), (244, 104, 40), (255, 190, 96)]
OIL = [(8, 6, 12), (15, 12, 22), (26, 20, 38), (48, 38, 70), (120, 108, 150)]
STAR = [(214, 74, 18), (246, 128, 30), (255, 186, 62), (255, 226, 128), (255, 248, 208)]

# plates, each lit on its upper left edge and dark under its lower right one (0 darkest to 4)
PLATES = [
    "2333211223332112",
    "3222211322222113",
    "3222110322221103",
    "2221100222211022",
    "2211001122110011",
    "1100123311001233",
    "0012322200123222",
    "0132222101322221",
    "1322221113222211",
    "1322211013222110",
    "0222110002221100",
    "0121100401211002",
    "1011002310110023",
    "2100133221001332",
    "3301322233013222",
    "3213222132132221",
]
# where the vein runs: 1 its edge, 2 it, 3 its middle
RUNS = [
    "................",
    "..1.........1...",
    "..21.......12...",
    "...21.....121...",
    "...121...121....",
    "....1221121.....",
    ".....12321......",
    "......1231......",
    "......1232111...",
    ".....12211221...",
    "....1221...121..",
    "...121......121.",
    "..121........21.",
    ".121..........1.",
    ".11.............",
    "................",
]
PIECE = [
    "................",
    "..........11....",
    ".........1341...",
    "........13541...",
    ".......135431...",
    "......1354321...",
    ".....13543321...",
    "....135433210...",
    "...1354332210...",
    "...144332210....",
    "..0133322100....",
    "..013322100.....",
    "..01221100......",
    "..0111000.......",
    "...0000.........",
    "................",
]


def save(image, name):
    path = os.path.join(ART, name)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path)


def hide(over=None):
    image = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), HIDE[int(PLATES[y][x])])
            if over and RUNS[y][x] != ".":
                image.putpixel((x, y), over[int(RUNS[y][x]) - 1])
    return image


def frames(name, count, paint, time):
    image = Image.new("RGB", (16, 16 * count))
    for f in range(count):
        for y in range(16):
            for x in range(16):
                image.putpixel((x, f * 16 + y), paint(x, y, f / count * math.pi * 2.0))
    save(image, name)
    with open(os.path.join(ART, name + ".mcmeta"), "w") as out:
        out.write('{\n  "animation": {\n    "frametime": %d,\n    "interpolate": true\n  }\n}\n' % time)


def oil(x, y, t):
    a, b = x / 16.0 * math.pi * 2.0, y / 16.0 * math.pi * 2.0
    v = math.sin(a + 1.4 * math.sin(b + t)) + math.sin(b * 2.0 + math.cos(a - t))
    return OIL[4 if v > 1.86 else 3 if v > 1.5 else 2 if v > 0.7 else 1 if v > -0.7 else 0]


CELLS = [(3, 3), (10, 2), (14, 8), (6, 9), (1, 13), (11, 13)]


def star(x, y, t):
    near = sorted(math.hypot((x - cx + 8) % 16 - 8, (y - cy + 8) % 16 - 8) for cx, cy in CELLS)
    edge = near[1] - near[0]
    if edge < 1.0:
        return STAR[0 if math.sin(t + x * 0.8) > 0.2 else 1]
    return STAR[2 if edge < 2.2 else 4 if near[0] < 1.3 + 0.5 * math.sin(t + y) else 3]


def silk():
    """The Unburied's cocoons: pale thread wound slantwise, with the odd strand standing out."""
    image = Image.new("RGBA", (16, 16))
    ramp = ((158, 148, 140), (186, 178, 168), (210, 204, 194), (230, 226, 216), (243, 240, 232))
    for y in range(16):
        for x in range(16):
            wound = (y * 2 + x) % 8
            c = (1, 2, 3, 4, 3, 2, 1, 0)[wound]
            if (x * 5 + y * 3) % 11 == 0:
                c = max(0, c - 1)
            if (y - x) % 16 == 5:
                c = min(4, c + 1)
            image.putpixel((x, y), ramp[c] + (255,))
    return image


def thread():
    """The thread he hangs by: black cords twisted together, and a little red going up them."""
    image = Image.new("RGBA", (16, 16))
    ramp = ((8, 7, 11), (18, 15, 23), (32, 27, 40), (52, 45, 62))
    for y in range(16):
        for x in range(16):
            c = (0, 1, 3, 2)[(x + y) % 4]
            image.putpixel((x, y), ((126, 20, 30) if (x + y) % 16 == 6 and y % 2 else ramp[c]) + (255,))
    return image


def pale_drake():
    """The drake inside the black: the Reef's own (CC0 1.0, licenses/black-panther-mod/) with the black gone out of its skin, and amber eyes."""
    skin = Image.open(os.path.join(ART, "entity", "reef_drake.png")).convert("RGBA")
    eyes = Image.open(os.path.join(ART, "entity", "reef_drake_glowmask.png")).convert("RGBA")
    low, high = (92, 88, 104), (240, 238, 246)
    shades = sorted({sum(c[:3]) for _, c in skin.getcolors(1 << 20) if c[3]})
    dark, light = shades[0], shades[max(0, int(len(shades) * 0.9) - 1)]
    pale, glow = Image.new("RGBA", skin.size), Image.new("RGBA", eyes.size)
    for y in range(skin.height):
        for x in range(skin.width):
            c, e = skin.getpixel((x, y)), eyes.getpixel((x, y))
            if c[3]:
                # (its lines stay its darkest, and most of it goes to bone)
                much = min(1.0, max(0.0, (sum(c[:3]) - dark) / max(1, light - dark))) ** 0.45
                pale.putpixel((x, y), tuple(round(a + (b - a) * much) for a, b in zip(low, high)) + (c[3],))
            if e[3]:
                glow.putpixel((x, y), (255, 176, 72, e[3]))
                pale.putpixel((x, y), (214, 132, 40, 255))
    save(pale, "entity/pale_drake.png")
    save(glow, "entity/pale_drake_glowmask.png")


def main():
    pale_drake()
    save(silk(), "block/reef/pale_silk.png")
    save(thread(), "block/reef/black_thread.png")
    save(hide(), "block/reef/reef_hide.png")
    save(hide(VEIN), "block/reef/reef_vein.png")
    save(hide(LIT), "block/reef/reef_vein_lit.png")
    frames("block/reef/living_black.png", 8, oil, 8)
    frames("block/reef/swallowed_star.png", 4, star, 10)
    piece = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    ramp = [(150, 44, 14)] + STAR
    for y, row in enumerate(PIECE):
        for x, c in enumerate(row):
            if c != ".":
                piece.putpixel((x, y), ramp[int(c)] + (255,))
    save(piece, "item/star_piece.png")


if __name__ == "__main__":
    main()

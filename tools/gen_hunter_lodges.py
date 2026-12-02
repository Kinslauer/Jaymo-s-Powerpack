#!/usr/bin/env python3
"""Draws the placeholder art of the hunter lodges patch (RPG classes patch 2): the four lodges' armour in three grades (item icons
and worn layers), their manuals and medallions, and the ten glyph stones. Flat colours on hand-placed pixel grids
(docs/Vanilla-Style.md: no black outline, the outline is the darkest shade, light from the top-left, few colours, no
half-transparent pixels). The models pass (rpg-classes-models) replaces all of it.

    python3 tools/gen_hunter_lodges.py

Output, under kingdoms/src/main/resources/assets/jaymoskingdoms/textures/:
  item/<lodge>_<grade>_<piece>.png, item/<lodge>_lodge_manual.png, item/<lodge>_medallion.png,
  item/glyph_stone_<sign>.png, item/deep_glyph_stone_<sign>.png,
  entity/equipment/humanoid/<lodge>_<grade>.png, entity/equipment/humanoid_leggings/<lodge>_<grade>.png
"""
import os
from PIL import Image

TEX = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms",
                   "textures")


def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


def grid(palette, rows, path):
    """A pixel grid: each letter is a palette colour ("a#rrggbb ..."), '.' is clear."""
    colours = {p[0]: hexc(p[2:]) for p in palette.split()}
    img = Image.new("RGBA", (len(rows[0]), len(rows)), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), colours[ch])
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


# ---- the pieces: a b c the cloth, leather or metal (dark to light); f g the grade's trim (plain, silver, gold) ---------------
HELM = [
    "................",
    "................",
    "................",
    ".....aaaaaa.....",
    "....abbbbbba....",
    "...abccccccba...",
    "...abcbbbbcba...",
    "...ab......ba...",
    "...ab......ba...",
    "...fgf....fgf...",
    "....f......f....",
    "................",
    "................",
    "................",
    "................",
    "................",
]
CHEST = [
    "................",
    "..aabb....bbaa..",
    ".abbbbaaaabbbba.",
    ".abccbbbbbbccba.",
    ".abcbbbbbbbbcba.",
    ".ab.abbbbbba.ba.",
    ".aa.abgbbgba.aa.",
    "....abbbbbba....",
    "....abfggfba....",
    "....abbbbbba....",
    "....abbbbbba....",
    "....fgggfggf....",
    "....ffffffff....",
    "................",
    "................",
    "................",
]
LEGS = [
    "................",
    "................",
    "....aaaaaaaa....",
    "....abfggfba....",
    "....abbbbbba....",
    "....abba.bba....",
    "....abba.bba....",
    "....abga.gba....",
    "....abba.bba....",
    "....abba.bba....",
    "....abga.gba....",
    "....abba.bba....",
    "....aaaa.aaa....",
    "................",
    "................",
    "................",
]
BOOTS = [
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
    "...fgf....fgf...",
    "...abf....fba...",
    "...abba..abba...",
    "...abba..abba...",
    "...abba..abba...",
    "..abbba..abbba..",
    "..aaaaa..aaaaa..",
    "................",
    "................",
    "................",
]
# each lodge's cloth, leather or metal, dark to light
LODGES = {
    "glassmere": ("a#1e2e4a b#34507a c#5a7eaa", ["hood", "robe", "breeches", "shoes"]),
    "redthorn": ("a#3a1414 b#6a2424 c#9a3a34", ["cap", "jerkin", "leggings", "boots"]),
    "ironbarrow": ("a#3a3a40 b#6a6a72 c#a4a4ae", ["helm", "cuirass", "greaves", "sabatons"]),
    "greyfell": ("a#3a4238 b#626e5e c#909c8a", ["coif", "hauberk", "chausses", "boots"]),
}
# each grade's trim: the journeyman's plain hide, the adept's silver, the master's gold
GRADES = {
    "journeyman": "f#4a3a2a g#7a644a",
    "adept": "f#7a8088 g#c8d0d8",
    "master": "f#9a7420 g#f0cc50",
}

# ---- the manual: a bound book, the lodge's colour on its cover, a clasp -------------------------------------------------------
MANUAL = [
    "................",
    "................",
    "...aaaaaaaaaa...",
    "...abbbbbbbbea..",
    "...abccccccbea..",
    "...abcbbbbcbea..",
    "...abcbggbcbea..",
    "...abcbggbcbea..",
    "...abcbbbbcbea..",
    "...abccccccbea..",
    "...abbbbbbbbea..",
    "...abbbbbbbbea..",
    "...aaaaaaaaaaa..",
    "................",
    "................",
    "................",
]
# ---- the medallion: a cord, a round disc in the lodge's colour on silver --------------------------------------------------------
MEDALLION = [
    "................",
    "...d........d...",
    "....d......d....",
    ".....d....d.....",
    "......d..d......",
    ".......dd.......",
    "......aaaa......",
    ".....abbbba.....",
    "....abccccba....",
    "....abcggcba....",
    "....abcggcba....",
    "....abccccba....",
    ".....abbbba.....",
    "......aaaa......",
    "................",
    "................",
]
# ---- the glyph stones: a cut stone with the sign's glyph cut in it; the deep one bigger, a second line cut ----------------------
STONE = [
    "................",
    "................",
    "................",
    "................",
    "......aaaa......",
    ".....abbbba.....",
    "....abcggcba....",
    "....abgccgba....",
    "....abcggcba....",
    ".....abbbba.....",
    "......aaaa......",
    "................",
    "................",
    "................",
    "................",
    "................",
]
DEEP_STONE = [
    "................",
    "................",
    ".....aaaaaa.....",
    "....abbbbbba....",
    "...abccggccba...",
    "..abcgccccgcba..",
    "..abcgcggcgcba..",
    "..abcgcggcgcba..",
    "..abcgccccgcba..",
    "...abccggccba...",
    "....abbbbbba....",
    ".....aaaaaa.....",
    "................",
    "................",
    "................",
    "................",
]
# the signs' colours (as HunterSigns.COLOUR): a pale wind, an ember, a gold ward, a green glyph, a soft green charm
SIGNS = {
    "shove": "a#5a6a7a b#8aa0b4 c#c4d8ea g#f6fbff",
    "flame": "a#6a2a0a b#a84a14 c#e0782a g#ffd27a",
    "ward": "a#6a5a24 b#a8944a c#d8c47a g#fff4c0",
    "glyph": "a#2a4a1e b#4a7a34 c#7fbf5f g#d4f4b0",
    "charm": "a#2a4a2e b#4a7a50 c#9fd8a0 g#e8fff0",
}
BOOK = "e#d8d0b8 g#d8c070"
CORD = "d#4a3a2a g#ffffff"

# ---- the worn layers (64x32, vanilla's armour layout) --------------------------------------------------------------------------
HEAD = [(8, 0, 8, 8), (16, 0, 8, 8), (0, 8, 8, 8), (8, 8, 8, 8), (16, 8, 8, 8), (24, 8, 8, 8)]
BODY = [(20, 16, 8, 4), (28, 16, 8, 4), (16, 20, 4, 12), (20, 20, 8, 12), (28, 20, 4, 12), (32, 20, 8, 12)]
ARM = [(44, 16, 4, 4), (48, 16, 4, 4), (40, 20, 4, 12), (44, 20, 4, 12), (48, 20, 4, 12), (52, 20, 4, 12)]
LEG = [(4, 16, 4, 4), (8, 16, 4, 4), (0, 20, 4, 12), (4, 20, 4, 12), (8, 20, 4, 12), (12, 20, 4, 12)]


def face(img, rect, colours, rows=None, trim_rows=(), marks=False):
    x0, y0, w, h = rect
    for y in range(y0, y0 + h):
        if rows is not None and (y - y0) not in rows:
            continue
        for x in range(x0, x0 + w):
            rim = x in (x0, x0 + w - 1) or y in (y0, y0 + h - 1)
            c = colours["rim"] if rim else colours["fill"]
            if (y - y0) in trim_rows and not rim:
                c = colours["trim"]
            elif marks and not rim and (x - x0) % 3 == 1 and (y - y0) % 3 == 1:
                c = colours["mark"]
            img.putpixel((x, y), hexc(c))


def layers(name, colours, marks):
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in HEAD:
        face(worn, r, colours, trim_rows=(6,) if r[1] == 8 else (), marks=marks)
    for r in BODY + ARM:
        face(worn, r, colours, trim_rows=(10,) if r[3] == 12 else (), marks=marks)
    for r in LEG:
        face(worn, r, colours, rows=range(6, 12) if r[3] == 12 else None, trim_rows=(6,))
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in LEG:
        face(legs, r, colours, marks=marks)
    for r in BODY:
        face(legs, r, colours, rows=range(8, 12) if r[3] == 12 else range(0), trim_rows=(8,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(TEX, "entity", "equipment", sub, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def colour_of(palette, letter):
    return next("#" + p[2:] for p in palette.split() if p[0] == letter)


def main():
    for lodge, (palette, pieces) in LODGES.items():
        for grade, trim in GRADES.items():
            for piece, rows in zip(pieces, (HELM, CHEST, LEGS, BOOTS)):
                grid(palette + " " + trim, rows, os.path.join(TEX, "item", f"{lodge}_{grade}_{piece}.png"))
            layers(f"{lodge}_{grade}", {"rim": colour_of(palette, "a"), "fill": colour_of(palette, "b"), "trim": colour_of(trim, "g"),
                                       "mark": colour_of(palette, "c")}, lodge in ("ironbarrow", "greyfell"))
        grid(palette + " " + BOOK, MANUAL, os.path.join(TEX, "item", f"{lodge}_lodge_manual.png"))
        grid("a#5a5e66 b#a8b0ba " + palette.split()[2] + " " + CORD, MEDALLION,
             os.path.join(TEX, "item", f"{lodge}_medallion.png"))
    for sign, palette in SIGNS.items():
        grid(palette, STONE, os.path.join(TEX, "item", f"glyph_stone_{sign}.png"))
        grid(palette, DEEP_STONE, os.path.join(TEX, "item", f"deep_glyph_stone_{sign}.png"))
    print("drew the hunter lodge placeholders")


if __name__ == "__main__":
    main()

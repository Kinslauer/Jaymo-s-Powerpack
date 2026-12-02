#!/usr/bin/env python3
"""Draws the placeholder art of the Monk's Way of Force patch (RPG classes patch 4): the fighting knuckles, the light fighter's garb
(the wraps, the wanderer's robe and the sashed jacket: item icons and worn layers) and the five Force skill icons. Flat colours on
hand-placed pixel grids (docs/Vanilla-Style.md: no black outline, the outline is the darkest shade, light from the top-left, few
colours, no half-transparent pixels). The models pass (rpg-classes-models) replaces all of it.

    python3 tools/gen_force_art.py

Output, under kingdoms/src/main/resources/assets/jaymoskingdoms/textures/:
  item/<metal>_knuckles.png, item/<garb piece>.png, spell/force_<skill>.png,
  entity/equipment/humanoid/<set>.png, entity/equipment/humanoid_leggings/<set>.png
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


# ---- the knuckles: four rings over a gripped bar, one grid, the material recoloured -------------------------------------
# a b c d: the material, darkest to the bright edge; w: the grip's wrap
KNUCKLES = [
    "................",
    "................",
    "................",
    "...aaaaaaaaaa...",
    "..abbabbabbaba..",
    "..abdabdabdaba..",
    "..ab.ab.ab.aba..",
    "..abcabcabcaba..",
    "..abbbbbbbbbba..",
    "..acccccccccca..",
    "...aawwwwwwaa...",
    "....awwwwwwa....",
    ".....aaaaaa.....",
    "................",
    "................",
    "................",
]
WRAP = "w#5a4030"
METALS = {
    "wooden_knuckles": "a#4a3220 b#6e4e2c c#8f6a3c d#b4905a " + WRAP,
    "stone_knuckles": "a#4a4a4a b#6e6e6e c#8c8c8c d#b0b0b0 " + WRAP,
    "iron_knuckles": "a#5a5a5a b#9a9a9a c#c8c8c8 d#f2f2f2 " + WRAP,
    "steel_knuckles": "a#3c4450 b#6a7686 c#97a4b4 d#d6e0ea " + WRAP,
    "netherite_knuckles": "a#1e1a1c b#3a3236 c#4e4448 d#7a6e70 w#2a2020",
}

# ---- the garb's pieces: head, body, legs, feet --------------------------------------------------------------------------
# a b c: the cloth, dark to light; f g: a binding or band, dark and light
HEAD = [
    "................",
    "................",
    "................",
    "................",
    "....aaaaaaaa....",
    "...abbbbbbbba...",
    "...abccccccba...",
    "...affffffffa...",
    "...agggggggga...",
    "...a........a...",
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
]
COWL = [
    "................",
    "................",
    ".....aaaaaa.....",
    "....abbbbbba....",
    "...abccccccba...",
    "...abcbbbbcba...",
    "...ab......ba...",
    "...ab......ba...",
    "...abb....bba...",
    "...abbb..bbba...",
    "....aaa..aaa....",
    "................",
    "................",
    "................",
    "................",
    "................",
]
BODY = [
    "................",
    "..aaa......aaa..",
    ".abbba....abbba.",
    ".abccbaaaabccba.",
    ".abcbbbbbbbbcba.",
    ".ab.abbbbbba.ba.",
    ".aa.abbbbbba.aa.",
    "....abbbbbba....",
    "....ffffffff....",
    "....gggggggg....",
    "....abbbbbba....",
    "....abbbbbba....",
    "....aaaaaaaa....",
    "................",
    "................",
    "................",
]
ROBE = [
    "................",
    "..aaa......aaa..",
    ".abbba....abbba.",
    ".abccbaaaabccba.",
    ".abcbbbbbbbbcba.",
    ".ab.abbbbbba.ba.",
    ".aa.abbbbbba.aa.",
    "....affffffa....",
    "....abbbbbba....",
    "...abbbbbbbba...",
    "...abbbbbbbba...",
    "..abbbbbbbbbba..",
    "..abbbbbbbbbba..",
    "..aaaaaaaaaaaa..",
    "................",
    "................",
]
LEGS = [
    "................",
    "................",
    "....aaaaaaaa....",
    "....ffffffff....",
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
FEET = [
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
    "...afa....afa...",
    "...abf....fba...",
    "...abfa..afba...",
    "...abba..abba...",
    "..abbga..agbba..",
    "..aaaaa..aaaaa..",
    "................",
    "................",
    "................",
]
GARB = {
    # bleached cloth bound with tan cords
    "fighters_wraps": ("a#7a705e b#b8ae98 c#dcd4c0 f#6a4e30 g#9a7848", ["brow_wrap", "chest_wraps", "shin_wraps", "foot_wraps"],
                       [HEAD, BODY, LEGS, FEET]),
    # a dusty ochre robe, a brown rope belt
    "wanderers_robe": ("a#5e4424 b#9a7440 c#c09a5e f#4a3018 g#7a5430", ["wanderers_cowl", "wanderers_robe", "wanderers_trousers",
                                                                         "wanderers_sandals"], [COWL, ROBE, LEGS, FEET]),
    # off-white cloth, a red sash
    "sashed_jacket": ("a#6e6a62 b#c4c0b4 c#e8e4da f#7a1414 g#b02a22", ["sparring_headband", "sashed_jacket", "sashed_trousers",
                                                                       "sparring_shoes"], [HEAD, BODY, LEGS, FEET]),
}

# ---- the skill icons --------------------------------------------------------------------------------------------------
STONE_FISTS = ("a#3e3e3a b#6a6a64 c#9a9a92 d#cacac0", [
    "................",
    "................",
    "....aaaaaaaa....",
    "...abbabbabba...",
    "...abcabcabca...",
    "...abcabcabcaa..",
    "...abbbbbbbbba..",
    "...abcccccccba..",
    "...abccdccccba..",
    "...abcccccccba..",
    "....abccccccba..",
    "....abbbbbbba...",
    ".....aaaaaaa....",
    "................",
    "................",
    "................",
])
RUSHING_FISTS = ("a#6a5228 b#b89a58 c#e8d498 d#fff6d8", [
    "................",
    "................",
    "..........aaaa..",
    ".........abbbba.",
    "..a.a...abccdba.",
    ".........abccba.",
    ".a.a.a..abcccba.",
    ".........abccba.",
    "..a.a...abccdba.",
    ".........abbbba.",
    "..........aaaa..",
    "................",
    "................",
    "................",
    "................",
    "................",
])
GREAT_PALM = ("a#6a5228 b#b89a58 c#e8d498 d#fff6d8", [
    "................",
    "....a.a.a.......",
    "...abababa......",
    "...abababa.a....",
    "...abababaaba...",
    "...abcbcbcbba...",
    "...abcccccbba...",
    "...abccdccba....",
    "...abcccccba....",
    "....abcccba.....",
    "....abbbbba.....",
    ".....abbba......",
    "......aaa.......",
    "..d.........d...",
    ".d...........d..",
    "................",
])
BINDING_LIGHT = ("a#8a7a48 b#d8c890 c#fff2c8 d#ffffff", [
    "................",
    ".......a........",
    ".......b........",
    "...a...b...a....",
    "....b..b..b.....",
    ".....bcccb......",
    "....bccdccb.....",
    ".abbccdddccbba..",
    "....bccdccb.....",
    ".....bcccb......",
    "....b..b..b.....",
    "...a...b...a....",
    ".......b........",
    ".......a........",
    "................",
    "................",
])
SPHERE = ("a#8a7a48 b#d8c890 c#fff2c8 d#ffffff", [
    "................",
    "................",
    "....aaaa........",
    "...abbbba.......",
    "..abccccba......",
    "..abcddcbbbbbbbb",
    "..abcddcccccccdd",
    "..abcddcccccccdd",
    "..abcddcbbbbbbbb",
    "..abccccba......",
    "...abbbba.......",
    "....aaaa........",
    "................",
    "................",
    "................",
    "................",
])
SKILLS = {"stone_fists": STONE_FISTS, "rushing_fists": RUSHING_FISTS, "great_palm": GREAT_PALM, "binding_light": BINDING_LIGHT,
          "sphere": SPHERE}

# ---- the worn layers (64x32, vanilla's armour layout): each face filled, its rim a shade darker, a band ---------------------
# (x, y, w, h) of each face: the head's six, the body's, an arm's, a leg's
HEAD_FACES = [(8, 0, 8, 8), (16, 0, 8, 8), (0, 8, 8, 8), (8, 8, 8, 8), (16, 8, 8, 8), (24, 8, 8, 8)]
BODY_FACES = [(20, 16, 8, 4), (28, 16, 8, 4), (16, 20, 4, 12), (20, 20, 8, 12), (28, 20, 4, 12), (32, 20, 8, 12)]
ARM_FACES = [(44, 16, 4, 4), (48, 16, 4, 4), (40, 20, 4, 12), (44, 20, 4, 12), (48, 20, 4, 12), (52, 20, 4, 12)]
LEG_FACES = [(4, 16, 4, 4), (8, 16, 4, 4), (0, 20, 4, 12), (4, 20, 4, 12), (8, 20, 4, 12), (12, 20, 4, 12)]
LAYERS = {
    "fighters_wraps": {"rim": "#7a705e", "fill": "#b8ae98", "band": "#6a4e30", "stripes": True},
    "wanderers_robe": {"rim": "#5e4424", "fill": "#9a7440", "band": "#4a3018", "stripes": False},
    "sashed_jacket": {"rim": "#6e6a62", "fill": "#c4c0b4", "band": "#b02a22", "stripes": False},
}


def face(img, rect, colours, rows=None, band_rows=(), stripes=False):
    x0, y0, w, h = rect
    for y in range(y0, y0 + h):
        if rows is not None and (y - y0) not in rows:
            continue
        for x in range(x0, x0 + w):
            rim = x in (x0, x0 + w - 1) or y in (y0, y0 + h - 1)
            c = colours["rim"] if rim else colours["fill"]
            if (y - y0) in band_rows and not rim:
                c = colours["band"]
            elif stripes and not rim and (y - y0) % 3 == 0:
                # the wraps' turns of cloth
                c = colours["rim"]
            img.putpixel((x, y), hexc(c))


def layers(name, colours):
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in HEAD_FACES:
        # a band round the brow, the rest of the head left bare but for the robe's cowl
        if name == "wanderers_robe" or r[1] == 8:
            face(worn, r, colours, rows=None if name == "wanderers_robe" else range(4, 7), band_rows=(5,) if name != "wanderers_robe" else ())
    for r in BODY_FACES + ARM_FACES:
        face(worn, r, colours, band_rows=(8, 9) if r[3] == 12 and r in BODY_FACES else (), stripes=colours["stripes"])
    for r in LEG_FACES:
        # the feet: the lower part of a leg's sides, and the sole
        face(worn, r, colours, rows=range(8, 12) if r[3] == 12 else None, band_rows=(8,))
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in LEG_FACES:
        face(legs, r, colours, stripes=colours["stripes"])
    for r in BODY_FACES:
        # the waist: the lower rows of the body's sides
        face(legs, r, colours, rows=range(8, 12) if r[3] == 12 else range(0), band_rows=(8,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(TEX, "entity", "equipment", sub, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def main():
    for name, palette in METALS.items():
        grid(palette, KNUCKLES, os.path.join(TEX, "item", name + ".png"))
    for (palette, names, shapes) in GARB.values():
        for piece, rows in zip(names, shapes):
            grid(palette, rows, os.path.join(TEX, "item", piece + ".png"))
    for name, (palette, rows) in SKILLS.items():
        grid(palette, rows, os.path.join(TEX, "spell", f"force_{name}.png"))
    for name, colours in LAYERS.items():
        layers(name, colours)
    print("drew the Way of Force placeholders")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Draws the placeholder art of the Brute's berserker patch (RPG classes patch 3): the raiding axes and the three named ones, the
Northman fur and bone sets (their item icons and worn layers), and the four Brute skill icons. Flat colours on hand-placed
pixel grids (docs/Vanilla-Style.md: no black outline, the outline is the darkest shade, light from the top-left, few colours,
no half-transparent pixels). The models pass (rpg-classes-models) replaces all of it.

    python3 tools/gen_berserker_art.py

Output, under kingdoms/src/main/resources/assets/jaymoskingdoms/textures/:
  item/<axe>.png, item/northman_<fur|bone>_<piece>.png, spell/brute_<skill>.png,
  entity/equipment/humanoid/northman_<set>.png, entity/equipment/humanoid_leggings/northman_<set>.png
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


# ---- the axes: a bearded head on a haft, one grid, the metal and the haft recoloured --------------------------------------
# a b c d: the head, darkest to the edge's bright line; h i: the haft, dark and light; w: the grip's wrap
AXE = [
    "................",
    "..........aaa...",
    ".........abbba..",
    "........abccbba.",
    "........abcccda.",
    ".......hiabccda.",
    "......hia.abcda.",
    ".....hia...abda.",
    "....hia.....aa..",
    "...hia..........",
    "..hia...........",
    ".wwa............",
    "wwi.............",
    "wi..............",
    "................",
    "................",
]
HAFT = "h#4a3220 i#7a5634 w#3a2a1e"
AXES = {
    "flint_raiding_axe": "a#2a2a30 b#45454e c#62626c d#9a9aa6 " + HAFT,
    "stone_raiding_axe": "a#4a4a4a b#6e6e6e c#8c8c8c d#b0b0b0 " + HAFT,
    "iron_raiding_axe": "a#5a5a5a b#9a9a9a c#c8c8c8 d#f2f2f2 " + HAFT,
    "steel_raiding_axe": "a#3c4450 b#6a7686 c#97a4b4 d#d6e0ea " + HAFT,
    # the named ones: the raven's black, the hearth's ember-bronze, the ice's pale blue (haft wrapped in their colour)
    "ravenmaw": "a#16141c b#2c2836 c#4a4458 d#8a7fa0 h#2a1e18 i#4a3426 w#6a1010",
    "hearthsplitter": "a#5a2a10 b#9a4a1a c#d27a2a d#f6c060 h#3a2418 i#6a4428 w#8a2a10",
    "icewake": "a#2c4a6a b#4f7fa8 c#8ec0e2 d#e6f6ff h#3e3a40 i#6a6670 w#2c4a6a",
}

# ---- the Northman pieces: cap or helm, coat or jerkin, breeches or leggings, boots ------------------------------------------
# a b c: the hide, dark to light; f g: the fur trim (fur) or the bone plates (bone)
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
    "..ffgf....fgff..",
    ".fgggfaaaafgggf.",
    ".abccbbbbbbccba.",
    ".abcbbbbbbbbcba.",
    ".ab.abbbbbba.ba.",
    ".aa.abgbbgba.aa.",
    "....abbbbbba....",
    "....abgbbgba....",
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
FUR = "a#3e2a1a b#6a4a2c c#8a663e f#7a6a58 g#b4a48e"
BONE = "a#3a2618 b#5e402a c#7e5a3c f#a8a088 g#e8e0c8"
PIECES = {"fur": (FUR, ["cap", "coat", "breeches", "boots"]), "bone": (BONE, ["helm", "jerkin", "leggings", "boots"])}

# ---- the skill icons ------------------------------------------------------------------------------------------------------
BLOOD_PRICE = ("a#4a0808 b#8a1010 c#c42020 d#f06a5a e#5a5a5a f#c8c8c8", [
    "................",
    ".......a........",
    "......aba.......",
    "......abba......",
    ".....abccba.....",
    ".....abcdcba....",
    "....abccdcba....",
    "....abcccdcba...",
    "....abccccdba...",
    "....abbcccbba...",
    ".....abbbbba....",
    "......aaaaa.....",
    "...eeeeeeeeee...",
    "..effffffffffe..",
    "...eeeeeeeeee...",
    "................",
])
HAUL_IN = ("a#5a2a10 b#a04a1a c#e0862a d#fff0b0", [
    "................",
    "...aaaaaaa......",
    "..abbbbbbba.....",
    ".abccccccbba....",
    ".abca...abcba...",
    ".aba.....abca...",
    ".aba......aba...",
    ".aba......aba...",
    "..a.......abca..",
    "..........abca..",
    ".....a...abcba..",
    ".....aa.abcba...",
    ".....abaabcba...",
    ".....abccdba....",
    ".....aaaaaa.....",
    "................",
])
RECKONING = ("a#5a3a0a b#a8781a c#e8c040 d#fff4b0 e#6a1010 f#c42020", [
    "................",
    "..aaaaaaaaaaaa..",
    ".abbbbbbbbbbbba.",
    ".abccccccccccba.",
    ".abcceeccecccba.",
    ".abceffeeffecba.",
    ".abceffffffecba.",
    ".abccefffffecba.",
    "..abccefffecba..",
    "..abcccefecccba.",
    "...abcccecccba..",
    "....abcccccba...",
    ".....abcccba....",
    "......abdba.....",
    ".......aaa......",
    "................",
])
HEADSMANS_LEAP = ("a#5a4a10 b#b89a2a c#f2c230 d#fff2b0 e#4a4a4a f#9a9a9a g#d8d8d8", [
    "................",
    "....aaaaa.......",
    "...abbbbba......",
    "..abccccbba.....",
    "..abc...abba....",
    "..aba....abca...",
    "...a.....abca...",
    ".........abca...",
    "......a.abcba...",
    "......aaabcba...",
    "......abccba....",
    "......abcdba....",
    "......aaaaa.....",
    "..eeeeeeeeeeee..",
    "..effgfgfgfgfe..",
    "..eeeeeeeeeeee..",
])
SKILLS = {"blood_price": BLOOD_PRICE, "haul_in": HAUL_IN, "reckoning": RECKONING, "headsmans_leap": HEADSMANS_LEAP}

# ---- the worn layers (64x32, vanilla's armour layout): each face filled, its rim a shade darker, a trim band ---------------
# (x, y, w, h) of each face: the head's six, the body's, an arm's, a leg's
HEAD = [(8, 0, 8, 8), (16, 0, 8, 8), (0, 8, 8, 8), (8, 8, 8, 8), (16, 8, 8, 8), (24, 8, 8, 8)]
BODY = [(20, 16, 8, 4), (28, 16, 8, 4), (16, 20, 4, 12), (20, 20, 8, 12), (28, 20, 4, 12), (32, 20, 8, 12)]
ARM = [(44, 16, 4, 4), (48, 16, 4, 4), (40, 20, 4, 12), (44, 20, 4, 12), (48, 20, 4, 12), (52, 20, 4, 12)]
LEG = [(4, 16, 4, 4), (8, 16, 4, 4), (0, 20, 4, 12), (4, 20, 4, 12), (8, 20, 4, 12), (12, 20, 4, 12)]
LAYERS = {
    "northman_fur": {"rim": "#3e2a1a", "fill": "#6a4a2c", "trim": "#b4a48e", "mark": "#8a663e"},
    "northman_bone": {"rim": "#3a2618", "fill": "#5e402a", "trim": "#a8a088", "mark": "#e8e0c8"},
}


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


def layers(name, colours):
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in HEAD:
        face(worn, r, colours, trim_rows=(6,) if r[1] == 8 else (), marks=name.endswith("bone"))
    for r in BODY + ARM:
        face(worn, r, colours, trim_rows=(10,) if r[3] == 12 else (), marks=True)
    for r in LEG:
        # boots: the lower half of a leg's sides, and its sole
        face(worn, r, colours, rows=range(6, 12) if r[3] == 12 else None, trim_rows=(6,))
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in LEG:
        face(legs, r, colours, marks=True)
    for r in BODY:
        # the waist: the lower rows of the body's sides
        face(legs, r, colours, rows=range(8, 12) if r[3] == 12 else range(0), trim_rows=(8,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(TEX, "entity", "equipment", sub, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def main():
    for name, palette in AXES.items():
        grid(palette, AXE, os.path.join(TEX, "item", name + ".png"))
    for kind, (palette, names) in PIECES.items():
        for piece, rows in zip(names, (HELM, CHEST, LEGS, BOOTS)):
            grid(palette, rows, os.path.join(TEX, "item", f"northman_{kind}_{piece}.png"))
    for name, (palette, rows) in SKILLS.items():
        grid(palette, rows, os.path.join(TEX, "spell", f"brute_{name}.png"))
    for name, colours in LAYERS.items():
        layers(name, colours)
    print("drew the berserker placeholders")


if __name__ == "__main__":
    main()

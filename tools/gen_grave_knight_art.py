#!/usr/bin/env python3
"""Draws the placeholder art of the grave knight patch (RPG classes patch 6): grave plate in four finishes (unfinished, blood,
frost, plague: item icons and worn layers), the ten grave skill icons, and the tops of the grave altar and the carving stone.
Flat colours on hand-placed pixel grids (docs/Vanilla-Style.md: no black outline, the outline is the darkest shade, light from the
top-left, few colours, no half-transparent pixels). The models pass replaces all of it.

    python3 tools/gen_grave_knight_art.py

Output, under kingdoms/src/main/resources/assets/jaymoskingdoms/textures/:
  item/grave_<piece>.png, item/grave_<path>_<piece>.png, spell/grave_<skill>.png, block/grave_altar_top.png,
  block/carving_stone_top.png, entity/equipment/humanoid/<set>.png, entity/equipment/humanoid_leggings/<set>.png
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


# ---- the plate's pieces: one grid each, the finish recoloured ---------------------------------------------------------------
# a b c d: the iron, darkest to the bright edge; e f: the finish's inlay, dark and light
HELM = [
    "................",
    "................",
    ".....aaaaaa.....",
    "....abccccba....",
    "...abcddddcba...",
    "...abcdffdcba...",
    "...abceeeecba...",
    "...ab.aaaa.ba...",
    "...ab.a..a.ba...",
    "...abbaeeabba...",
    "...abbbaabbba...",
    "....abbbbbba....",
    ".....aaaaaa.....",
    "................",
    "................",
    "................",
]
CUIRASS = [
    "................",
    "..aaaa....aaaa..",
    ".abccbaaaabccba.",
    ".abcdcbbbbcdcba.",
    ".abccbcddcbccba.",
    "..aabcdffdcbaa..",
    "...abcdeedcba...",
    "...abccffccba...",
    "...abcceeccba...",
    "...abbcffcbba...",
    "...abbceecbba...",
    "...abbbbbbbba...",
    "...aabbbbbbaa...",
    "....aaaaaaaa....",
    "................",
    "................",
]
GREAVES = [
    "................",
    "...aaaaaaaaaa...",
    "...abeeffeeba...",
    "...abccaaccba...",
    "...abcda.dcba...",
    "...abcda.dcba...",
    "...abcca.ccba...",
    "...abfea.efba...",
    "...abcca.ccba...",
    "...abcca.ccba...",
    "...abbca.cbba...",
    "...abbba.bbba...",
    "...aaaaa.aaaa...",
    "................",
    "................",
    "................",
]
SABATONS = [
    "................",
    "................",
    "................",
    "................",
    "................",
    "..aaaa....aaaa..",
    "..abca....acba..",
    "..abda....adba..",
    "..abfa....afba..",
    "..abcaa..aacba..",
    ".abccdba.abdccba",
    ".abeecba.abceeba",
    ".aaaaaaa.aaaaaaa",
    "................",
    "................",
    "................",
]
PIECES = {"helm": HELM, "cuirass": CUIRASS, "greaves": GREAVES, "sabatons": SABATONS}
IRON = "a#24262c b#3c4048 c#5a606a d#8a929e "
FINISHES = {
    "grave": IRON + "e#3a3e46 f#6a7280",
    "grave_blood": IRON + "e#5a0a0e f#a8181e",
    "grave_frost": IRON + "e#3c7a9a f#b8e8f8",
    "grave_plague": IRON + "e#4a5e1a f#9ab83a",
}

# ---- the skill icons -------------------------------------------------------------------------------------------------------
SKILLS = {
    # a drop over a blade: Sanguine Blow
    "heartblow": ("a#3a0608 b#8a0f14 c#d02a2a d#5a4a3a", [
        "................",
        "..........aa....",
        ".........abba...",
        "........abcba...",
        "...a...abcba....",
        "..aba.abcba.....",
        "..aca.bcba......",
        ".abcbabba.......",
        ".acccba.........",
        ".abcba..........",
        "..aaa.a.........",
        "....addaa.......",
        "...adda.........",
        "...aa...........",
        "................",
        "................",
    ]),
    # drops falling in a ring: Bloodtide
    "bloodtide": ("a#3a0608 b#8a0f14 c#d02a2a", [
        "................",
        ".......a........",
        "......aba.......",
        "..a...aca...a...",
        ".aba..aaa..aba..",
        ".aca.......aca..",
        ".aaa.......aaa..",
        "................",
        "a.............a.",
        "ba...........ab.",
        "ca...........ac.",
        ".a....aaa....a..",
        "......aba.......",
        "......aca.......",
        "......aaa.......",
        "................",
    ]),
    # a shard of bone across a blade: Bone Rend
    "bone_rend": ("a#6a6252 b#b8b098 c#e8e0c8 d#4a4a52", [
        "................",
        "..aa............",
        "..abaa..........",
        "...abcaa........",
        "....abccaa......",
        ".....abccca.....",
        "......abccca....",
        ".......abcca....",
        "........abba....",
        ".........aa.....",
        "....dd..........",
        "...d..d.....d...",
        "..d....d...d....",
        "........ddd.....",
        "................",
        "................",
    ]),
    # a mouth's shout in rings: Grave Call
    "call": ("a#2a2a34 b#4a5260 c#8a92a0 d#5b2a86", [
        "................",
        "................",
        "......d....d....",
        ".....d......d...",
        "....d..aaa...d..",
        "...d..abbba...d.",
        "...d.abcccba..d.",
        "...d.abccdba..d.",
        "...d.abcccba..d.",
        "...d..abbba...d.",
        "....d..aaa...d..",
        ".....d......d...",
        "......d....d....",
        "................",
        "................",
        "................",
    ]),
    # a dark hand with a trailing line: Grave Grasp
    "grip": ("a#1e0e2a b#3e1e5a c#5b2a86 d#9a6ac8", [
        "................",
        "................",
        "...a.a.a........",
        "...b.b.b.a......",
        "...b.b.b.b......",
        "...bcbcbcb......",
        "..abccccccb.....",
        "..bcccccdcb.....",
        "..bcccccccb.....",
        "...bccccccbddddd",
        "....bccccb......",
        ".....bbbb.......",
        "................",
        "................",
        "................",
        "................",
    ]),
    # a bursting bubble of sickness: Plague Burst
    "plague_burst": ("a#2a3a0a b#4a5e1a c#7a9a2a d#c8e06a", [
        "................",
        "..d.....d....d..",
        "...d....d...d...",
        "....d..aaa.d....",
        ".....abbbbba....",
        "....abccccba....",
        "dd.abccddccba.dd",
        "...abcdddccba...",
        "...abccdcccba...",
        "....abccccba....",
        ".....abbbba.....",
        "....d.aaaa.d....",
        "...d...d....d...",
        "..d....d.....d..",
        "................",
        "................",
    ]),
    # a blade in a block of ice: Rime Blow
    "rime_blow": ("a#3c7a9a b#7ab8d8 c#b8e8f8 d#ffffff", [
        "................",
        "..aaaaaaaaaaa...",
        "..abbbbbbbbba...",
        "..abccccccdba...",
        "..abcccccdcba...",
        "..abccccdccba...",
        "..abcccdcccba...",
        "..abccdccccba...",
        "..abcdcccccba...",
        "..abdccccccba...",
        "..abbbbbbbbba...",
        "..aaaaaaaaaaa...",
        "...a.....a......",
        "................",
        "................",
        "................",
    ]),
    # a cone of cold: Winter's Breath
    "winter_breath": ("a#3c7a9a b#7ab8d8 c#b8e8f8 d#ffffff", [
        "................",
        "...........b..d.",
        ".........bb..c..",
        ".......bbc..d...",
        ".....abccc.c..d.",
        "...aabccdcc...c.",
        ".aabbcdddccc.d..",
        "aabbcdddddcc..d.",
        ".aabbcdddccc.d..",
        "...aabccdcc...c.",
        ".....abccc.c..d.",
        ".......bbc..d...",
        ".........bb..c..",
        "...........b..d.",
        "................",
        "................",
    ]),
    # a ring of frost round a knight's mark: Grave Cold
    "cold": ("a#3c7a9a b#7ab8d8 c#b8e8f8 d#5b2a86", [
        "................",
        ".....aaaaaa.....",
        "...aab....baa...",
        "..ab........ba..",
        ".ab....dd....ba.",
        ".a....dddd....a.",
        "ac...dd..dd...ca",
        "a....d....d....a",
        "a....d....d....a",
        "ac...dd..dd...ca",
        ".a....dddd....a.",
        ".ab....dd....ba.",
        "..ab........ba..",
        "...aab....baa...",
        ".....aaaaaa.....",
        "................",
    ]),
    # a skull rising: Ghoul's Night
    "ghoul": ("a#2a2a20 b#6a6a4a c#a8a888 d#5b2a86", [
        "................",
        ".....aaaaaa.....",
        "....abccccba....",
        "...abccccccba...",
        "...abaacbaaca...",
        "...abaacbaaca...",
        "...abccbacccba..",
        "....abcccccba...",
        ".....abcbcba....",
        ".....ab.b.ba....",
        "......aaaaa.....",
        "..d...........d.",
        "...d.d.....d.d..",
        "....d.d...d.d...",
        "...ddddddddddd..",
        "................",
    ]),
}

# ---- the blocks' tops ------------------------------------------------------------------------------------------------------
# the altar: blackstone with a violet sigil cut into it
ALTAR_TOP = ("a#1a161c b#2a2430 c#3a3440 d#5b2a86 e#8a5ab8", [
    "aaaaaaaaaaaaaaaa",
    "abbbbbbbbbbbbbba",
    "abccbcbbcbbcccba",
    "abcbbbbddbbbbcba",
    "abbbbbdeedbbbbba",
    "abcbbdbbbbdbbcba",
    "abbbdbbccbbdbbba",
    "abbdebcbbcbedbba",
    "abbdebcbbcbedbba",
    "abbbdbbccbbdbbba",
    "abcbbdbbbbdbbcba",
    "abbbbbdeedbbbbba",
    "abcbbbbddbbbbcba",
    "abccbcbbcbbcccba",
    "abbbbbbbbbbbbbba",
    "aaaaaaaaaaaaaaaa",
])
# the carving stone: a worn grey slab with chisel marks and a groove for the blade
CARVING_TOP = ("a#4a4a4a b#6e6e6e c#8c8c8c d#a8a8a8 e#3a3a3a", [
    "aaaaaaaaaaaaaaaa",
    "abbbbbbbbbbbbbba",
    "abccccccccccccba",
    "abcdcccccccdccba",
    "abccccccccccccba",
    "abcccceeeeccccba",
    "abccccecceccdcba",
    "abeeeeeccceeeeba",
    "abccccecceccccba",
    "abcccceeeeccccba",
    "abcdccccccccccba",
    "abccccccccdcccba",
    "abccccccccccccba",
    "abcccdccccccccba",
    "abbbbbbbbbbbbbba",
    "aaaaaaaaaaaaaaaa",
])

# ---- the worn layers (64x32, vanilla's armour layout): each face filled, its rim a shade darker, an inlay band ---------------
HEAD_FACES = [(8, 0, 8, 8), (16, 0, 8, 8), (0, 8, 8, 8), (8, 8, 8, 8), (16, 8, 8, 8), (24, 8, 8, 8)]
BODY_FACES = [(20, 16, 8, 4), (28, 16, 8, 4), (16, 20, 4, 12), (20, 20, 8, 12), (28, 20, 4, 12), (32, 20, 8, 12)]
ARM_FACES = [(44, 16, 4, 4), (48, 16, 4, 4), (40, 20, 4, 12), (44, 20, 4, 12), (48, 20, 4, 12), (52, 20, 4, 12)]
LEG_FACES = [(4, 16, 4, 4), (8, 16, 4, 4), (0, 20, 4, 12), (4, 20, 4, 12), (8, 20, 4, 12), (12, 20, 4, 12)]
LAYERS = {
    "grave_plate": {"rim": "#24262c", "fill": "#5a606a", "band": "#3a3e46"},
    "grave_blood": {"rim": "#24262c", "fill": "#5a606a", "band": "#8a0f14"},
    "grave_frost": {"rim": "#24262c", "fill": "#5a606a", "band": "#9ed8f0"},
    "grave_plague": {"rim": "#24262c", "fill": "#5a606a", "band": "#7a9a2a"},
}
# the helm's front face: its eye slit
FRONT = (8, 8, 8, 8)


def face(img, rect, colours, band_rows=()):
    x0, y0, w, h = rect
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            rim = x in (x0, x0 + w - 1) or y in (y0, y0 + h - 1)
            c = colours["rim"] if rim else colours["fill"]
            if (y - y0) in band_rows and not rim:
                c = colours["band"]
            img.putpixel((x, y), hexc(c))


def layers(name, colours):
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in HEAD_FACES:
        face(worn, r, colours, band_rows=(2,) if r[1] == 8 else ())
    # the eye slit: the rim's colour across the front face
    for x in range(FRONT[0] + 1, FRONT[0] + FRONT[2] - 1):
        if x != FRONT[0] + 3 and x != FRONT[0] + 4:
            worn.putpixel((x, FRONT[1] + 4), hexc(colours["rim"]))
    for r in BODY_FACES + ARM_FACES:
        face(worn, r, colours, band_rows=(3, 7) if r[3] == 12 else ())
    for r in LEG_FACES:
        face(worn, r, colours, band_rows=(9,) if r[3] == 12 else ())
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in LEG_FACES:
        face(legs, r, colours, band_rows=(4,) if r[3] == 12 else ())
    for r in BODY_FACES:
        # the waist: the body's lower faces, a fauld over the hips
        if r[3] == 12:
            face(legs, (r[0], r[1] + 8, r[2], 4), colours, band_rows=(1,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(TEX, "entity", "equipment", sub, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def main():
    for finish, palette in FINISHES.items():
        for piece, rows in PIECES.items():
            grid(palette, rows, os.path.join(TEX, "item", f"{finish}_{piece}.png"))
    for name, (palette, rows) in SKILLS.items():
        grid(palette, rows, os.path.join(TEX, "spell", f"grave_{name}.png"))
    grid(*ALTAR_TOP, os.path.join(TEX, "block", "grave_altar_top.png"))
    grid(*CARVING_TOP, os.path.join(TEX, "block", "carving_stone_top.png"))
    for name, colours in LAYERS.items():
        layers(name, colours)
    print("drew the grave knight placeholders")


if __name__ == "__main__":
    main()

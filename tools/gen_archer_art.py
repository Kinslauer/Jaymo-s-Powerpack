#!/usr/bin/env python3
"""Draws the placeholder art of the Ranger's archer crossroads (RPG classes patch 5): the gas and crystal arrows, the venom flask,
the three archer sets (the bounty hunter's leathers, the frost tracker's furs and the war bowman's brigandine: item icons and worn
layers) and the ten archer skill icons. Flat colours on hand-placed pixel grids, after tools/gen_force_art.py (docs/Vanilla-Style.md:
no black outline, the outline is the darkest shade, light from the top-left, few colours, no half-transparent pixels). The models
pass (rpg-classes-models) replaces all of it.

    python3 tools/gen_archer_art.py

Output, under kingdoms/src/main/resources/assets/jaymoskingdoms/textures/:
  item/gas_arrow.png, item/crystal_arrow.png, item/venom_flask.png, item/<armour piece>.png, spell/arch_<skill>.png,
  entity/equipment/humanoid/<set>.png, entity/equipment/humanoid_leggings/<set>.png
"""
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_force_art import TEX, BODY, FEET, HEAD_FACES, BODY_FACES, ARM_FACES, LEG_FACES, LEGS, face, grid  # noqa: E402

# ---- the arrows: one shaft, the head and fletching recoloured ----------------------------------------------------------
# s t: the shaft, dark and light; h i j: the head, dark to light; f g: the fletching, dark and light
ARROW = [
    "................",
    "...........hhh..",
    "..........hiijh.",
    "..........hijih.",
    "..........hiih..",
    ".........sth....",
    "........sts.....",
    ".......sts......",
    "......sts.......",
    ".....sts........",
    "..fgsts.........",
    "..ffts..........",
    ".fgff...........",
    ".ffgf...........",
    "..ff............",
    "................",
]
SHAFT = "s#5a4026 t#8a6a40 f#c8c8c0 g#f0f0ea "
ARROWS = {
    # a vial's green glass bound on the head
    "gas_arrow": SHAFT + "h#3e5a1a i#6f9a2e j#b4d860",
    # amethyst and packed ice
    "crystal_arrow": SHAFT + "h#4a3a7a i#8a72c8 j#cfe8f4",
}
FLASK = ("a#2e3a1a b#4e6a24 c#7aa03a d#b8d870 k#5a4026 l#8a6a40", [
    "................",
    "......kkkk......",
    "......klla......",
    ".......aa.......",
    "......abba......",
    ".....abccba.....",
    "....abcdccba....",
    "...abcdcccbba...",
    "...abccccccba...",
    "...abccccccba...",
    "...abbccccbba...",
    "....abbbbbba....",
    ".....aaaaaa.....",
    "................",
    "................",
    "................",
])

# ---- the sets' pieces: head, body, legs, feet ---------------------------------------------------------------------------
# a b c: the stuff, dark to light; f g: a trim or band, dark and light
HAT = [
    "................",
    "................",
    "................",
    ".....aaaaaa.....",
    "....abbbbbba....",
    "....abccccba....",
    "....affffffa....",
    "..aagggggggga...",
    ".abbbbbbbbbbba..",
    "..aaaaaaaaaaa...",
    "................",
    "................",
    "................",
    "................",
    "................",
    "................",
]
HOOD = [
    "................",
    "................",
    ".....gggggg.....",
    "....gabbbbag....",
    "...gabccccbag...",
    "...gabcbbbcbag..",
    "...gab......bg..",
    "...gab......bg..",
    "...gabb....bbg..",
    "...gabbb..bbbg..",
    "....ggg....ggg..",
    "................",
    "................",
    "................",
    "................",
    "................",
]
SALLET = [
    "................",
    "................",
    "................",
    ".....aaaaaa.....",
    "....abbbbbba....",
    "...abccccccba...",
    "...abcbbbbcba...",
    "...affffffffa...",
    "...ab......ba...",
    "..abb......bba..",
    "..aaa......aaa..",
    "................",
    "................",
    "................",
    "................",
    "................",
]
COAT = [
    "................",
    "..aaa......aaa..",
    ".abbba....abbba.",
    ".abccbaggabccba.",
    ".abcbbbggbbbcba.",
    ".ab.abbggbba.ba.",
    ".aa.abbggbba.aa.",
    "....ffffffff....",
    "....abbggbba....",
    "...abbbggbbba...",
    "...abbbggbbba...",
    "..abbbbggbbbba..",
    "..abbba..abbba..",
    "..aaaa....aaaa..",
    "................",
    "................",
]
PARKA = [
    "................",
    "..ggg......ggg..",
    ".gbbbg....gbbbg.",
    ".gbccbggggbccbg.",
    ".abcbbbbbbbbcba.",
    ".ab.abbbbbba.ba.",
    ".gg.abbbbbba.gg.",
    "....abbbbbba....",
    "....abbbbbba....",
    "....abbbbbba....",
    "....abbbbbba....",
    "....gggggggg....",
    "................",
    "................",
    "................",
    "................",
]
BRIG = [
    "................",
    "..aaa......aaa..",
    ".abbba....abbba.",
    ".abfcbaaaabcfba.",
    ".abcbfbfbfbfcba.",
    ".ab.abfbfbba.ba.",
    ".aa.afbfbfba.aa.",
    "....abfbfbfa....",
    "....gggggggg....",
    "....abfbfbfa....",
    "....afbfbfba....",
    "....abbbbbba....",
    "....aaaaaaaa....",
    "................",
    "................",
    "................",
]
SETS = {
    # weathered brown leather, a dark band and a brass buckle
    "bounty_leathers": ("a#3e2a18 b#6e4a2a c#94683c f#2a1e14 g#b08a3a", ["bounty_hat", "bounty_longcoat", "bounty_breeches", "bounty_boots"],
                        [HAT, COAT, LEGS, FEET]),
    # pale grey-blue cloth, white fur trim
    "frost_furs": ("a#4a5a68 b#7a8ea0 c#a8bccc f#5a6a78 g#e8ecef", ["frost_hood", "frost_parka", "frost_leggings", "frost_mukluks"],
                   [HOOD, PARKA, LEGS, FEET]),
    # red-brown cloth studded with iron, an iron sallet's rim
    "bowman_brigandine": ("a#3a1e16 b#6e3022 c#94483a f#a8a8a8 g#5a5a5a", ["bowman_sallet", "bowman_brigandine", "bowman_chausses",
                                                                          "bowman_boots"], [SALLET, BRIG, LEGS, FEET]),
}
# the sallet is iron, not cloth
SALLET_PALETTE = "a#3c3c3c b#6e6e6e c#a8a8a8 f#6e3022 g#5a5a5a"

# ---- the skill icons ---------------------------------------------------------------------------------------------------
BOUNTY = "a#3e2a18 b#94683c c#d8b070 d#f4e0b0"
FROST = "a#2a4a6a b#5a8ab0 c#9ad8f0 d#eef8ff"
WAR = "a#5a1e10 b#a8401e c#e87a2a d#ffd070"
SKILLS = {
    "ricochet": (BOUNTY, [
        "................",
        ".a..............",
        "..b.........a...",
        "...b.......b.a..",
        "....b.....b.....",
        ".....b...b......",
        "......c.c.......",
        ".......d........",
        "................",
        "....aa....aa....",
        "...abba..abba...",
        "...abba..abba...",
        "....aa....aa....",
        "................",
        "................",
        "................",
    ]),
    "crippling_shot": (BOUNTY, [
        "................",
        "................",
        "...........ccd..",
        "..........bcdc..",
        ".........bcc....",
        "........bb......",
        ".......bb.......",
        "......bb........",
        ".....ab.........",
        "....aa..........",
        "...aa...........",
        "..a.a...........",
        ".a...a..........",
        "a.....a.........",
        "................",
        "................",
    ]),
    "vanish": (BOUNTY, [
        "................",
        "......aaaa......",
        ".....abbbba.....",
        ".....ab..ba.....",
        ".....abbbba.....",
        "......abba......",
        "....aabbbbaa....",
        "...ab.bbbb.ba...",
        "...ab.bbbb.ba...",
        "......b..b......",
        "......b..b......",
        ".c..c........c..",
        "..d...c..c..d...",
        ".c..d..dd..d..c.",
        "................",
        "................",
    ]),
    "volley": (FROST, [
        "................",
        "..c....c....c...",
        "..d....d....d...",
        "..b....b....b...",
        "..b....b....b...",
        "..b....b....b...",
        "..b....b....b...",
        "..b....b....b...",
        ".aba..aba..aba..",
        ".a.a..a.a..a.a..",
        "................",
        "...dc....cd.....",
        "....c....c......",
        "................",
        "................",
        "................",
    ]),
    "ice_burst": (FROST, [
        "................",
        ".......c........",
        "...c...b...c....",
        "....b..b..b.....",
        ".....bcdcb......",
        "......dad.......",
        ".cbbbcdadcbbbc..",
        "......dad.......",
        ".....bcdcb......",
        "....b..b..b.....",
        "...c...b...c....",
        ".......c........",
        "................",
        "................",
        "................",
        "................",
    ]),
    "double_nock": (WAR, [
        "................",
        "..........dd....",
        "........ddcd....",
        "........cc.dd...",
        ".......bb..dcd..",
        "......bb...cc...",
        ".....bb...bb....",
        "....bb...bb.....",
        "...ab...bb......",
        "..aa...bb.......",
        ".a.a..ab........",
        "......aa........",
        ".....a.a........",
        "................",
        "................",
        "................",
    ]),
    "fire_arrow": (WAR, [
        "................",
        "...........d....",
        "..........dcd...",
        ".........dcbcd..",
        "..........cbc...",
        ".........bb.....",
        "........bb......",
        ".......bb.......",
        "......bb........",
        ".....bb.........",
        "....ab..........",
        "...aa...........",
        "..a.a...........",
        "................",
        "................",
        "................",
    ]),
    "pinning_shot": (WAR, [
        "................",
        ".......d........",
        "......dcd.......",
        ".......b........",
        ".......b........",
        ".......b........",
        ".......b........",
        ".......b........",
        ".......b........",
        "......aba.......",
        "......a.a.......",
        "..aaaaaaaaaaaa..",
        "..abababababba..",
        "..aaaaaaaaaaaa..",
        "................",
        "................",
    ]),
    "line_of_fire": (WAR, [
        "................",
        "................",
        "..............d.",
        "............ddc.",
        "..........ab....",
        "........ab......",
        "......ab........",
        "....ab..........",
        "..ab............",
        "................",
        "..d...d...d...d.",
        ".dcd.dcd.dcd.dcd",
        ".cbc.cbc.cbc.cbc",
        ".aaa.aaa.aaa.aaa",
        "................",
        "................",
    ]),
    "powder_keg": ("a#3e2a18 b#6e4a2a c#94683c d#e87a2a e#ffd070 f#5a5a5a", [
        "................",
        ".........e......",
        "........d.......",
        ".......d........",
        ".....ffff.......",
        "....abbbbba.....",
        "...abccccbba....",
        "...ffffffffa....",
        "...abccccbba....",
        "...abccccbba....",
        "...ffffffffa....",
        "...abccccbba....",
        "....abbbbba.....",
        ".....aaaaa......",
        "................",
        "................",
    ]),
}

# ---- the worn layers (64x32): each face filled, its rim a shade darker, a band --------------------------------------------
LAYERS = {
    "bounty_leathers": {"rim": "#3e2a18", "fill": "#6e4a2a", "band": "#b08a3a", "stripes": False, "head": "brim"},
    "frost_furs": {"rim": "#4a5a68", "fill": "#7a8ea0", "band": "#e8ecef", "stripes": False, "head": "hood"},
    "bowman_brigandine": {"rim": "#3a1e16", "fill": "#6e3022", "band": "#a8a8a8", "stripes": True, "head": "iron"},
}
IRON = {"rim": "#3c3c3c", "fill": "#6e6e6e", "band": "#a8a8a8", "stripes": False}


def layers(name, colours):
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in HEAD_FACES:
        if colours["head"] == "hood":
            # a fur hood over the whole head, trimmed at the brow
            face(worn, r, colours, band_rows=(0,) if r[1] == 8 else ())
        elif colours["head"] == "iron":
            # a sallet: the crown and the sides down to the eyes
            face(worn, r, IRON, rows=None if r[1] == 0 else range(0, 5), band_rows=(4,) if r[1] == 8 else ())
        elif r[1] == 0 or r[1] == 8:
            # a hat: the crown, and a band round the brow
            face(worn, r, colours, rows=None if r[1] == 0 else range(0, 3), band_rows=(2,) if r[1] == 8 else ())
    for r in BODY_FACES + ARM_FACES:
        face(worn, r, colours, band_rows=(8,) if r[3] == 12 and r in BODY_FACES else (), stripes=colours["stripes"])
    for r in LEG_FACES:
        face(worn, r, colours, rows=range(7, 12) if r[3] == 12 else None, band_rows=(7,))
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in LEG_FACES:
        face(legs, r, colours)
    for r in BODY_FACES:
        face(legs, r, colours, rows=range(8, 12) if r[3] == 12 else range(0), band_rows=(8,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(TEX, "entity", "equipment", sub, name + ".png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def main():
    for name, palette in ARROWS.items():
        grid(palette, ARROW, os.path.join(TEX, "item", name + ".png"))
    grid(FLASK[0], FLASK[1], os.path.join(TEX, "item", "venom_flask.png"))
    for set_name, (palette, names, shapes) in SETS.items():
        for piece, rows in zip(names, shapes):
            grid(SALLET_PALETTE if piece == "bowman_sallet" else palette, rows, os.path.join(TEX, "item", piece + ".png"))
    for name, (palette, rows) in SKILLS.items():
        grid(palette, rows, os.path.join(TEX, "spell", f"arch_{name}.png"))
    for name, colours in LAYERS.items():
        layers(name, colours)
    print("drew the archer crossroads' placeholders")


if __name__ == "__main__":
    main()

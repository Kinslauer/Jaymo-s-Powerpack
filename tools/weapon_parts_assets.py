"""Writes the weapon parts' textures, models and lang (0.11.77, tinkering/WeaponParts): a head or blade for each forged
weapon, in stone and in each metal the weapon comes in.

Each head is cut out of the weapon's own sprite: the pixels where that tier's weapon differs from its wooden one (the
handle is the same wood in every tier). Weapons with no wooden tier (kunai, throwing star, harpoon, iron quarterstaff)
keep their grey metal pixels, and their stone head is that recoloured. Armory sprites come from this repo (Age of
Weapons, MIT); Balkon's WeaponMod sprites (MIT) from its jar:

    python -I tools/weapon_parts_assets.py <unpacked weaponmod jar>

The part list must match com.jaymospowers.tinkering.smeltery.WeaponCasts (same part ids).
"""
import colorsys
import json
import os
import shutil
import sys

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", "jaymospowers")
ARMORY = os.path.join(ASSETS, "textures", "item", "armory")
OUT = "item/tinkering/weapon_part/"

# part id, name, sprite source ("armory:<base>" tiered, "single:<item>", "balkon:<base>"), metals
PARTS = [
    ("dagger_blade", "Dagger Blade", "armory:dagger", ["iron", "gold"]),
    ("hatchet_head", "Hatchet Head", "armory:hatchet", ["iron", "gold"]),
    ("skewer_head", "Skewer Head", "armory:skewer", ["iron", "gold"]),
    ("longsword_blade", "Longsword Blade", "armory:longsword", ["iron", "gold", "copper", "bronze", "steel"]),
    ("glaive_blade", "Glaive Blade", "armory:glaive", ["iron", "gold"]),
    ("lance_tip", "Lance Tip", "armory:lance", ["iron", "gold"]),
    ("war_axe_head", "War Axe Head", "armory:war_axe", ["iron", "gold"]),
    ("war_scythe_blade", "War Scythe Blade", "armory:war_scythe", ["iron", "gold"]),
    ("flanged_mace_head", "Flanged Mace Head", "armory:flanged_mace", ["iron", "gold"]),
    ("broadsword_blade", "Broadsword Blade", "armory:broadsword", ["iron", "gold"]),
    ("claymore_blade", "Claymore Blade", "armory:claymore", ["iron", "gold", "copper", "bronze", "steel"]),
    ("cleaver_blade", "Cleaver Blade", "armory:cleaver", ["iron", "gold"]),
    ("ninjato_blade", "Ninjato Blade", "armory:ninjato", ["iron", "gold", "steel"]),
    ("saber_blade", "Saber Blade", "armory:saber", ["iron", "gold"]),
    ("machete_blade", "Machete Blade", "armory:machete", ["iron", "gold"]),
    ("rapier_blade", "Rapier Blade", "armory:rapier", ["iron", "gold"]),
    ("kunai_blade", "Kunai Blade", "single:kunai", ["iron"]),
    ("throwing_star_blank", "Throwing Star Blank", "single:throwing_star", ["iron"]),
    ("harpoon_head", "Harpoon Head", "single:harpoon", ["iron"]),
    ("quarterstaff_caps", "Quarterstaff Caps", "single:iron_quarterstaff", ["iron"]),
    ("spear_tip", "Spear Tip", "balkon:spear", ["iron", "gold", "copper"]),
    ("knife_blade", "Knife Blade", "balkon:knife", ["iron", "gold", "copper"]),
    ("spear_head", "Spear Head", "balkon:spear", ["iron", "gold", "copper"]),
    ("halberd_head", "Halberd Head", "balkon:halberd", ["iron", "gold", "copper"]),
    ("battleaxe_head", "Battleaxe Head", "balkon:battleaxe", ["iron", "gold", "copper"]),
    ("warhammer_head", "Warhammer Head", "balkon:warhammer", ["iron", "gold", "copper"]),
    # folded steel only (smithing/FoldedSteel); the older metals stay drawn for blades already in worlds
    ("katana_blade", "Katana Blade", "balkon:katana", ["iron", "gold", "copper", "steel"]),
    ("flail_head", "Flail Head", "balkon:flail", ["iron", "gold", "copper"]),
    ("boomerang_edge", "Boomerang Edge", "balkon:boomerang", ["iron", "gold", "copper"]),
    # (0.15.36) tools forged the same way, drawn here (DRAWN) rather than cut from vanilla's or Pantry's art
    ("fishing_hook", "Fishing Hook", "drawn:fishing_hook", ["iron"]),
    ("brush_ferrule", "Brush Ferrule", "drawn:brush_ferrule", ["copper"]),
    ("kitchen_knife_blade", "Kitchen Knife Blade", "drawn:kitchen_knife_blade", ["iron"]),
    # (0.17.110) Sora's Dagger's iron stage
    ("soras_dagger_blade", "Sora's Dagger Blade", "drawn:soras_dagger_blade", ["iron"]),
    # (0.17.116) the layer blocks' saw (layers/SawItem)
    ("saw_blade", "Saw Blade", "drawn:saw_blade", ["iron"]),
    # Andy's TFC Hardrock picks: the prospector's pick (ground/ProspectorPickItem)
    ("prospector_pick_head", "Prospector's Pick Head", "drawn:prospector_pick_head", ["copper"]),
    # (0.18.47) the Fang Gauntlets' fangs (Weapon Forms, the Claw family)
    ("fang_blades", "Fang Blades", "drawn:fang_blades", ["iron"]),
    # (Smithing) the smith's own tools: tongs and the Smithing Hammer
    ("tongs_jaws", "Tongs Jaws", "drawn:tongs_jaws", ["iron"]),
    ("steel_tongs_jaws", "Steel Tongs Jaws", "drawn:tongs_jaws", ["steel"]),
    ("copper_smithing_hammer_head", "Smithing Hammer Head", "drawn:smithing_hammer_head", ["copper"]),
    ("steel_smithing_hammer_head", "Steel Smithing Hammer Head", "drawn:smithing_hammer_head", ["steel"]),
    # (Havens patch 5) the kings' weapons' heads: taken from fallen kings, iron only (tools/king_spoils_assets.py)
    ("gutting_hook_blade", "Gutting Hook Blade", "drawn:gutting_hook_blade", ["iron"]),
    ("warchief_cleaver_blade", "Warchief's Cleaver Blade", "drawn:warchief_cleaver_blade", ["iron"]),
    ("ogre_maul_head", "Ogre King's Maul Head", "drawn:ogre_maul_head", ["iron"]),
    # (Patrons part c) the patrons' weapons' heads: taken from the champions, iron only (tools/patron_weapons_assets.py)
    ("hearthguard_head", "Hearthguard Head", "drawn:hearthguard_head", ["iron"]),
    ("anvil_fathers_hammer_head", "Anvil-Father's Hammer Head", "drawn:anvil_fathers_hammer_head", ["iron"]),
    ("tidecaller_head", "Tidecaller Blade", "drawn:tidecaller_head", ["iron"]),
    ("huntsmans_spear_tip", "Huntsman's Spear Tip", "drawn:huntsmans_spear_tip", ["iron"]),
    ("gravelight_blade", "Gravelight Blade", "drawn:gravelight_blade", ["iron"]),
    ("sunbrand_blade", "Sunbrand Blade", "drawn:sunbrand_blade", ["iron"]),
    ("ashfang_blade", "Ashfang Blade", "drawn:ashfang_blade", ["iron"]),
    ("plain_word_blade", "Plain Word Blade", "drawn:plain_word_blade", ["iron"]),
    # (Rivals patch 6b) the Banes' weapons' heads: taken from an ended Bane, iron only (tools/bane_weapons_assets.py)
    ("gravesworn_blade", "Gravesworn Blade", "drawn:gravesworn_blade", ["iron"]),
    ("grudge_head", "Grudge Head", "drawn:grudge_head", ["iron"]),
    ("hornscythe_blade", "Hornscythe Blade", "drawn:hornscythe_blade", ["iron"]),

    # (RPG Series) Rogues & Warriors' and Archers' forged weapons (their own art is all rights reserved, so drawn here)
    ("rogue_dagger_blade", "Rogue Dagger Blade", "drawn:rogue_dagger_blade", ["iron", "gold"]),
    ("sickle_blade", "Sickle Blade", "drawn:sickle_blade", ["iron", "gold"]),
    ("double_axe_head", "Double Axe Head", "drawn:double_axe_head", ["iron", "gold"]),
    ("war_glaive_blade", "War Glaive Blade", "drawn:war_glaive_blade", ["iron", "gold"]),
    ("ranger_spear_tip", "Ranger Spear Tip", "drawn:ranger_spear_tip", ["iron", "gold"]),
]
# our own 16x16 heads: '#' outline, 'x' metal, 'o' shine, '.' clear
DRAWN = {
    "fishing_hook": [
        "................",
        "................",
        "........##......",
        ".......#oo#.....",
        "........#x#.....",
        "........#x#.....",
        "........#x#.....",
        "........#x#.....",
        "........#x#.....",
        "...#....#x#.....",
        "..#o#...#x#.....",
        "..#x#..#ox#.....",
        "..#xo##ox#......",
        "...#xxxx#.......",
        "....####........",
        "................"],
    "brush_ferrule": [
        "................",
        "................",
        "................",
        "................",
        "................",
        ".....######.....",
        "....#oooooo#....",
        "....#xxxxxx#....",
        "....#oooooo#....",
        "....#xxxxxx#....",
        ".....######.....",
        "................",
        "................",
        "................",
        "................",
        "................"],
    "kitchen_knife_blade": [
        "................",
        "............##..",
        "...........#o#..",
        "..........#ox#..",
        ".........#oxx#..",
        "........#oxx#...",
        ".......#oxx#....",
        "......#oxx#.....",
        ".....#oxx#......",
        "....#oxx#.......",
        "...#oxx#........",
        "...#xx#.........",
        "....##..........",
        "................",
        "................",
        "................"],
}
DRAWN["soras_dagger_blade"] = [
    "................",
    "..............#.",
    ".............#o#",
    "............#ox#",
    "...........#oxx#",
    "..........#oxx#.",
    ".........#oxx#..",
    "........#oxx#...",
    ".......#oxx#....",
    "......#oxx#.....",
    ".....#oxx#......",
    "....#oxxx#......",
    "...#oxxx#.......",
    "....####........",
    "................",
    "................"]
DRAWN["saw_blade"] = [
    "................",
    "............###.",
    "...........#oxx#",
    "..........#oxxx#",
    ".........#oxxx##",
    "........#oxxxx#.",
    ".......#oxxx###.",
    "......#oxxxx#...",
    ".....#oxxx###...",
    "....#oxxxx#.....",
    "...#oxxx###.....",
    "...#oxxx#.......",
    "...#ox###.......",
    "....##..........",
    "................",
    "................"]
DRAWN["prospector_pick_head"] = [
    "................",
    "................",
    "................",
    "................",
    "................",
    "..###...........",
    "..#o#######.....",
    "..#ooooooxx###..",
    "..#xx#..#xxxxx#.",
    "..#xx#..#xx###..",
    "..####..####....",
    "................",
    "................",
    "................",
    "................",
    "................"]
DRAWN["fang_blades"] = [
    "................",
    "................",
    "..#..#..#.......",
    ".#x#.#x#.#x#....",
    ".#x#.#x#.#x#....",
    ".#x#.#x#.#x#....",
    ".#xx##xx##xx#...",
    ".#xxxxxxxxxxx#..",
    ".#xoxxxoxxxox#..",
    "..#xxxxxxxxx#...",
    "...#########....",
    "................",
    "................",
    "................",
    "................",
    "................"]
DRAWN["tongs_jaws"] = [
    "................",
    "................",
    "................",
    "...##.....##....",
    "..#ox#...#ox#...",
    "..#xx#...#xx#...",
    "...#ox#.#ox#....",
    "....#ox#ox#.....",
    ".....#oxx#......",
    ".....#xox#......",
    "....#ox#ox#.....",
    "....#x#.#x#.....",
    "....##...##.....",
    "................",
    "................",
    "................"]
DRAWN["smithing_hammer_head"] = [
    "................",
    "................",
    "................",
    "................",
    "...##########...",
    "..#oooooooooo#..",
    "..#xxxxxxxxxx#..",
    "..#xxxxxxxxxx#..",
    "..#xxxxxxxxxx#..",
    "...####xx####...",
    "......#xx#......",
    "......####......",
    "................",
    "................",
    "................",
    "................"]
DRAWN["gutting_hook_blade"] = [
    "................",
    "........#####...",
    ".......#xoooo#..",
    "......#xx####x#.",
    "......#x#...#x#.",
    ".....#ox#..#xx#.",
    ".....#ox#...##..",
    "....#ox#........",
    "....#ox#........",
    "...#ox#.........",
    "...#ox#.........",
    "..#ox#..........",
    "..#xx#..........",
    "...##...........",
    "................",
    "................"]
DRAWN["warchief_cleaver_blade"] = [
    "................",
    "...#..#..#......",
    "..#x##x##x####..",
    "..#xxxxxxxxxxx#.",
    "..#oxxxxxxxxxx#.",
    "..#oxxxxxxxxxx#.",
    "..#oxxxxxxxxxx#.",
    "..#oxxxxxxxxx#..",
    "..#oxxxxxxx##...",
    "..#oxxxxx##.....",
    "...####x#.......",
    "......#x#.......",
    "......###.......",
    "................",
    "................",
    "................"]
DRAWN["ogre_maul_head"] = [
    "................",
    "................",
    "..############..",
    ".#oooooooooooo#.",
    ".#xx#xxxxxx#xx#.",
    ".#xx#xxxxxx#xx#.",
    ".#xx#xxxxxx#xx#.",
    ".#xx#xxxxxx#xx#.",
    ".#xx#xxxxxx#xx#.",
    "..############..",
    "......#xx#......",
    "......#xx#......",
    "......#xx#......",
    "......####......",
    "................",
    "................"]
DRAWN["hearthguard_head"] = [
    "................",
    "....#######.....",
    "...#ooxxxxx#....",
    "..#oxx###xxx#...",
    ".#oxx#...#xxx#..",
    ".#xx#.....#xx#..",
    ".#xx#..o..#xx#..",
    ".#xxx#...#xxx#..",
    "..#xxx###xxx#...",
    "...#xxxxxxx#....",
    "....#######.....",
    "......#x#.......",
    "......#x#.......",
    "......###.......",
    "................",
    "................"]
DRAWN["anvil_fathers_hammer_head"] = [
    "................",
    "................",
    ".##############.",
    "#oooooooooooooo#",
    "#xxxxxxxxxxxxxx#",
    "#xxxxxxxxxxxxxx#",
    "#xxxxxxxxxxxxxx#",
    "#xxxxxxxxxxxxxx#",
    "#xxxxxxxxxxxxxx#",
    ".##############.",
    ".......#xx#.....",
    ".......#xx#.....",
    ".......####.....",
    "................",
    "................",
    "................"]
DRAWN["tidecaller_head"] = [
    "................",
    ".........####...",
    ".......##ooxx#..",
    "......#oxxxx#...",
    ".....#oxx###....",
    "....#oxx#.......",
    "....#ox#........",
    "...#oxx#........",
    "...#ox#.........",
    "...#xx#.........",
    "...#xxx#........",
    "....#xxx#.......",
    ".....#xx#.......",
    "......###.......",
    "................",
    "................"]
DRAWN["huntsmans_spear_tip"] = [
    "................",
    ".......##.......",
    "......#oo#......",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    "....#oxxxxx#....",
    "....#oxxxxx#....",
    "....#oxxxxx#....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    "......#xx#......",
    ".....#####......",
    "......#xx#......",
    "......#xx#......",
    "......####......",
    "................"]
DRAWN["gravelight_blade"] = [
    "................",
    "......######....",
    "....##oooxxx#...",
    "...#ooxx###xx#..",
    "..#oxx#...#xx#..",
    "..#ox#.....#x#..",
    "..#xx#......##..",
    ".#xx#...........",
    ".#xx#...........",
    "#xx#............",
    "#x#.............",
    "#xx#............",
    ".###............",
    "................",
    "................",
    "................"]
DRAWN["sunbrand_blade"] = [
    "................",
    ".......##.......",
    "......#oo#......",
    "......#ox#......",
    ".....#oxxx#.....",
    ".....#ox#x#.....",
    ".....#oxxx#.....",
    ".....#ox#x#.....",
    ".....#oxxx#.....",
    ".....#ox#x#.....",
    ".....#oxxx#.....",
    ".....#ox#x#.....",
    ".....#oxxx#.....",
    "......####......",
    "................",
    "................"]
DRAWN["ashfang_blade"] = [
    "................",
    "................",
    "............##..",
    "...........#oo#.",
    "..........#oxx#.",
    ".........#oxx#..",
    "........#oxx#...",
    ".......#oxx#....",
    "......#oxx#.....",
    ".....#oxx#......",
    "....#oxx#.......",
    "...#oxx#........",
    "...#xx#.........",
    "....##..........",
    "................",
    "................"]
DRAWN["plain_word_blade"] = [
    "................",
    "......####......",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    "......####......",
    "................",
    "................"]
DRAWN["gravesworn_blade"] = [
    ".......##.......",
    "......#ox#......",
    "......#ox#......",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    ".....#ox#x#.....",
    ".....#ox#x#.....",
    ".....#ox#x#.....",
    ".....#ox#x#.....",
    ".....#ox#x#.....",
    ".....#oxxx#.....",
    ".....#oxxx#.....",
    "..###########...",
    "..#oxxxxxxxx#...",
    "..###########...",
    "................"]
DRAWN["grudge_head"] = [
    "................",
    "..####..........",
    ".#oxxx##........",
    "#oxxxxxx##......",
    "#oxxxxxxxx######",
    "#oxxxxxxxx#ooxx#",
    "#oxxxxxxxx#xxxx#",
    "#oxxxxxxxx######",
    "#oxxxxxx##......",
    ".#oxxx##........",
    "..#x##..........",
    "...#............",
    "................",
    "................",
    "................",
    "................"]
DRAWN["hornscythe_blade"] = [
    "................",
    "....######......",
    "..##oooxxx##....",
    ".#oxx####xxx#...",
    "#ox##....##xx#..",
    "#x#........#xx#.",
    "##..........#x#.",
    ".............#x#",
    "..............##",
    "...........###x#",
    "...........#oxx#",
    "...........#xxx#",
    "...........#####",
    "................",
    "................",
    "................"]
# outline, metal, shine
DRAWN_COLOURS = {"iron": ((60, 60, 64), (160, 162, 166), (226, 228, 230)),
                 "copper": ((96, 42, 26), (196, 108, 74), (242, 170, 128)),
                 "steel": ((34, 38, 46), (112, 122, 136), (186, 196, 210)),
                 # (RPG Series) for drawn heads that come in gold too
                 "gold": ((92, 46, 6), (214, 158, 36), (250, 232, 120))}
# (0.15.138) Andy's redrawn iron heads (made with Gemini), 16x16 so each fills its own weapon cast 1:1. They replace the
# cut sprites for these parts; the other metals are the iron one recoloured. Kept in tools/redrawn_heads/<part>.png, with
# the gold Weapon Cast of each in tools/redrawn_heads/cast/<part>.png (the cast shows its head's shape).
REDRAWN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "redrawn_heads")
# dark to light, for recolouring a redrawn iron head
RAMPS = {"gold": ((92, 46, 6), (182, 111, 24), (237, 200, 52), (255, 250, 170)),
         "copper": ((80, 34, 20), (156, 78, 46), (210, 120, 82), (246, 182, 140)),
         "steel": ((34, 38, 46), (84, 92, 106), (150, 160, 176), (214, 222, 234)),
         # the bronze of the Old Age's bronze arms (tools/gen_bronze_arms.py), for the bronze claymore and longsword
         "bronze": ((70, 42, 12), (122, 80, 28), (184, 128, 56), (238, 196, 120))}
METAL_NAMES = {"stone": "Stone", "iron": "Iron", "gold": "Gold", "copper": "Copper", "steel": "Steel"}
ARMORY_TIER = {"stone": "stone", "iron": "iron", "gold": "golden"}


# (RPG Series) Rogues & Warriors' and Archers' heads, our own drawings
DRAWN["rogue_dagger_blade"] = [
    "................",
    "................",
    "................",
    "...........##...",
    "..........#o#...",
    ".........#ox#...",
    "........#ox#....",
    ".......#ox#.....",
    "......#ox#......",
    ".....#oxx#......",
    "....#oxx#.......",
    "....#xx#........",
    ".....##.........",
    "................",
    "................",
    "................"]
DRAWN["sickle_blade"] = [
    "................",
    "......#####.....",
    "....##ooooo##...",
    "...#oxxxxxxxo#..",
    "..#oxx#####xx#..",
    "..#ox#.....#x#..",
    ".#ox#.......##..",
    ".#ox#...........",
    ".#xx#...........",
    ".#xx#...........",
    "..#xx#..........",
    "..#xxx#.........",
    "...#xxx##.......",
    "....##xx#.......",
    "......##........",
    "................"]
DRAWN["double_axe_head"] = [
    "................",
    "..##........##..",
    ".#o#........#o#.",
    "#ox##......##xo#",
    "#oxx#.####.#xxo#",
    "#oxxx#oooo#xxxo#",
    "#oxxxxxxxxxxxxo#",
    "#oxxxx#xx#xxxxo#",
    "#oxxxxxxxxxxxxo#",
    "#oxxx#xxxx#xxxo#",
    "#oxx#.####.#xxo#",
    "#ox##......##xo#",
    ".#o#........#o#.",
    "..##........##..",
    "................",
    "................"]
DRAWN["war_glaive_blade"] = [
    "............###.",
    "...........#oo#.",
    "..........#oxx#.",
    ".........#oxxx#.",
    "........#oxxx#..",
    ".......#oxxx#...",
    "......#oxxx#....",
    ".....#oxxx#.....",
    "....#oxxx#......",
    "....#xxx#.......",
    "...#xxx#........",
    "...#xx#.........",
    "..#xx#..........",
    "..###...........",
    "................",
    "................"]
DRAWN["ranger_spear_tip"] = [
    "................",
    "................",
    "............##..",
    "..........##o#..",
    ".........#oox#..",
    "........#oxxx#..",
    ".......#oxxx#...",
    "......#oxxx#....",
    "......#xxx#.....",
    ".....#xxx#......",
    ".....#x##.......",
    "....#x#.........",
    "....##..........",
    "................",
    "................",
    "................"]


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def load(path):
    return Image.open(path).convert("RGBA")


def differs(a, b):
    return a[3] > 0 and (b[3] == 0 or abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2]) > 24)


def cut(tier, wooden):
    """The pixels of `tier` that aren't the same as `wooden` (its head)."""
    out = Image.new("RGBA", tier.size, (0, 0, 0, 0))
    for y in range(tier.size[1]):
        for x in range(tier.size[0]):
            if differs(tier.getpixel((x, y)), wooden.getpixel((x, y))):
                out.putpixel((x, y), tier.getpixel((x, y)))
    return out


def grey_pixels(img):
    """Just the grey (metal) pixels of a sprite."""
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            r, g, b, a = img.getpixel((x, y))
            if a > 0 and max(r, g, b) - min(r, g, b) <= 24:
                out.putpixel((x, y), (r, g, b, a))
    return out


def as_stone(img):
    """A metal head recoloured as stone: darker grey, a touch warm."""
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            r, g, b, a = img.getpixel((x, y))
            if a > 0:
                lum = (0.3 * r + 0.59 * g + 0.11 * b) / 255.0
                v = int(40 + lum * 110)
                out.putpixel((x, y), (v + 4, v + 2, v, a))
    return out


def tidy(img):
    """Drops stray specks (pieces of under 3 pixels, the handle's outline changing tier), then a head that's under half
    the sprite across is cut out and centred at its own pixel size (Andy: drawn bigger they looked too chunky)."""
    w, h = img.size
    seen, pieces = set(), []
    for y in range(h):
        for x in range(w):
            if (x, y) in seen or img.getpixel((x, y))[3] == 0:
                continue
            piece, todo = [], [(x, y)]
            seen.add((x, y))
            while todo:
                px, py = todo.pop()
                piece.append((px, py))
                for nx, ny in ((px + 1, py), (px - 1, py), (px, py + 1), (px, py - 1), (px + 1, py + 1), (px - 1, py - 1),
                               (px + 1, py - 1), (px - 1, py + 1)):
                    if 0 <= nx < w and 0 <= ny < h and (nx, ny) not in seen and img.getpixel((nx, ny))[3] > 0:
                        seen.add((nx, ny))
                        todo.append((nx, ny))
            pieces.append(piece)
    biggest = max((len(p) for p in pieces), default=0)
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    for piece in pieces:
        if len(piece) >= 3 or len(piece) == biggest:
            for px, py in piece:
                out.putpixel((px, py), img.getpixel((px, py)))
    box = out.getbbox()
    if box is None:
        return out
    bw, bh = box[2] - box[0], box[3] - box[1]
    if max(bw, bh) * 2 > w:
        return out
    head = out.crop(box)
    centred = Image.new("RGBA", img.size, (0, 0, 0, 0))
    centred.paste(head, ((w - head.width) // 2, (h - head.height) // 2))
    return centred


def recoloured(img, ramp):
    """A grey head recoloured along a dark-to-light ramp by brightness."""
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    for y in range(img.size[1]):
        for x in range(img.size[0]):
            r, g, b, a = img.getpixel((x, y))
            if a > 0:
                t = (0.3 * r + 0.59 * g + 0.11 * b) / 255.0 * (len(ramp) - 1)
                i = min(int(t), len(ramp) - 2)
                f = t - i
                out.putpixel((x, y), tuple(int(ramp[i][c] + (ramp[i + 1][c] - ramp[i][c]) * f) for c in range(3)) + (a,))
    return out


def redrawn(part, metals):
    iron = load(os.path.join(REDRAWN, part + ".png"))
    return {"stone": as_stone(iron), "iron": iron, **{m: recoloured(iron, RAMPS[m]) for m in metals if m in RAMPS}}


def drawn(name, metal):
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    colours = dict(zip("#xo", DRAWN_COLOURS[metal]))
    for y, row in enumerate(DRAWN[name]):
        for x, c in enumerate(row):
            if c in colours:
                out.putpixel((x, y), colours[c] + (255,))
    return out


def sprites(source, balkon):
    return {metal: tidy(img) for metal, img in raw_sprites(source, balkon).items()}


def raw_sprites(source, balkon):
    """{metal: head sprite} for a part, stone first."""
    kind, base = source.split(":")
    if kind == "drawn":
        heads = {m: drawn(base, m) for m in DRAWN_COLOURS}
        return {"stone": as_stone(heads["iron"]), **heads}
    if kind == "armory":
        wooden = load(os.path.join(ARMORY, "wooden_" + base + ".png"))
        return {m: cut(load(os.path.join(ARMORY, t + "_" + base + ".png")), wooden) for m, t in ARMORY_TIER.items()}
    if kind == "balkon":
        tex = os.path.join(balkon, "assets", "weaponmod", "textures", "item")
        wooden = load(os.path.join(tex, base + ".wood.png"))
        return {m: cut(load(os.path.join(tex, base + "." + m + ".png")), wooden) for m in ("stone", "iron", "gold", "copper")}
    item = load(os.path.join(ARMORY, base + ".png"))
    iron = item if base in ("kunai", "throwing_star") else grey_pixels(item)
    return {"stone": as_stone(iron), "iron": iron}


# (Smithing) a head fresh off the Smithing Anvil (it has jaymospowers:heated_at) glows orange until it's quenched
HOT_TINT = 0xFFFF9A48 - (1 << 32)


def hot(node):
    """`node`, drawn orange while the stack is hot."""
    def tinted(n):
        if isinstance(n, dict):
            n = {k: tinted(v) for k, v in n.items()}
            if n.get("type") == "minecraft:model":
                n["tints"] = [{"type": "minecraft:constant", "value": HOT_TINT}]
        elif isinstance(n, list):
            n = [tinted(v) for v in n]
        return n
    return {"type": "minecraft:condition", "property": "minecraft:has_component", "component": "jaymospowers:heated_at",
            "on_true": tinted(node), "on_false": node}


def main(balkon):
    tex_dir = os.path.join(ASSETS, "textures", OUT)
    shutil.rmtree(tex_dir, ignore_errors=True)
    shutil.rmtree(os.path.join(ASSETS, "models", OUT), ignore_errors=True)
    lang = {"weapon_metal.jaymospowers." + m: n for m, n in METAL_NAMES.items()}
    for part, name, source, metals in PARTS:
        heads = redrawn(part, metals) if os.path.exists(os.path.join(REDRAWN, part + ".png")) else sprites(source, balkon)
        cases = []
        for metal in ["stone"] + metals:
            path = OUT + part + "_" + metal
            os.makedirs(tex_dir, exist_ok=True)
            heads[metal].save(os.path.join(ASSETS, "textures", path + ".png"))
            write(os.path.join(ASSETS, "models", path + ".json"),
                  {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + path}})
            cases.append({"when": metal, "model": {"type": "minecraft:model", "model": "jaymospowers:" + path}})
        write(os.path.join(ASSETS, "items", part + ".json"), {"model": hot({
            "type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0, "cases": cases,
            "fallback": cases[0]["model"]})})
        lang["item.jaymospowers." + part] = name
    lang.update({
        "gui.jaymospowers.part_builder.tools": "Tool Parts",
        "gui.jaymospowers.part_builder.weapons": "Weapon Parts (%s/%s)",
        "gui.jaymospowers.part_builder.stone_only": "Weapon parts are shaped from stone; metal ones are cast.",
        "tooltip.jaymospowers.tinkering.weapon_part": "Tool Station: %s",
        "tooltip.jaymospowers.tinkering.weapon_part.with": "with a %s",
        "tooltip.jaymospowers.tinkering.weapon_part.with2": "with a %s and a %s",
        "tooltip.jaymospowers.tinkering.weapon_part.alone": "on its own",
        "tooltip.jaymospowers.tinkering.weapon_part.makes": "Makes: %s",
        "tooltip.jaymospowers.tinkering.weapon_part.cast_only": "Only for making its cast (pour gold over it).",
    })
    write(os.path.join(ASSETS, "lang", "parts", "weapon_parts.json"), lang)
    weapon_casts()
    with open(os.path.join(tex_dir, "LICENSE-WeaponMod.txt"), "w", newline="\n") as f:
        f.write("The Balkon's WeaponMod parts here are cut from Balkon's WeaponMod: Legacy's sprites, under its MIT License:\n\n")
        with open(os.path.join(balkon, "LICENSE")) as src:
            f.write(src.read())
    # Armory parts are cut from Age of Weapons sprites (MIT); its notice is in textures/item/armory


def weapon_casts():
    """The Weapon Cast item looks like its head's own cast (by the weapon_cast component), else its own picture, a whole
    sword's hollow (tools/weapon_cast_picture.py)."""
    cast = "item/tinkering/cast/"
    cases = []
    for part, _, _, _ in PARTS:
        src = os.path.join(REDRAWN, "cast", part + ".png")
        if os.path.exists(src):
            shutil.copyfile(src, os.path.join(ASSETS, "textures", cast + part + ".png"))
            write(os.path.join(ASSETS, "models", cast + part + ".json"),
                  {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + cast + part}})
            cases.append({"when": part, "model": {"type": "minecraft:model", "model": "jaymospowers:" + cast + part}})
    write(os.path.join(ASSETS, "items", "weapon_cast.json"), {"model": {
        "type": "minecraft:select", "property": "minecraft:component", "component": "jaymospowers:weapon_cast",
        "cases": cases, "fallback": {"type": "minecraft:model", "model": "jaymospowers:" + cast + "weapon_cast"}}})
    write(os.path.join(ASSETS, "models", cast + "weapon_cast.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + cast + "weapon_cast"}})


if __name__ == "__main__":
    main(sys.argv[1])

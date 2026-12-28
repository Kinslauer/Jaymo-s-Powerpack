"""Draws the survivors' five small camps, one on each of the Far Shore's worlds but Halfday, whose town is the furthest along
(tools/gen_shore_town.py, whose ways of building these borrow; docs/Far-Shore-Plan.md):

- Slackwater, on Fathom: the Sarn, on a mat of weed;
- Overway, on Twain: two Orrish and one Veth, who can't make each other out;
- Rodfield, on Cullet: the Veth, inside a ring of lightning rods;
- Ribstead, on Longbone: the Orrish, between two ribs, with a pen;
- the Lamp Room, in the Works: two Sarn and a Veth, inside a ring of light.

    python3 -I tools/gen_shore_camps.py [preview directory]

Writes structure/far_shore/camp_<world>.nbt and far_shore/camps.json (who stands where, from the middle, y from the block people stand on).
Placed by farshore/ShoreCamp on ground farshore/ShoreLand keeps flat.
"""
import importlib.util
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("gen_shore_town", os.path.join(HERE, "gen_shore_town.py"))
t = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(t)
ss, F, GROUND = t.ss, t.F, t.GROUND
SIZE, C, REACH = 45, 22, 20


def start():
    """The town's builders draw on whatever grid the module has."""
    t.g, t.C, t.SIZE = ss.Grid(SIZE, t.H, SIZE), C, SIZE
    t.places = {"spots": [], "houses": []}


def put(x, y, z, name, props=None):
    t.g.put(x, y, z, name, props)


def ring(r, n, turn=0.0):
    for i in range(n):
        a = math.pi * 2 * i / n + turn
        yield round(C + math.cos(a) * r), round(C + math.sin(a) * r)


def mast(x, z, post, high, flag, light="lantern"):
    """What you see it by from a long way off."""
    for y in range(F, F + high):
        put(x, y, z, post, {"axis": "y"} if "log" in post else None)
    t.lantern(x, F + high, z, False, light)
    for i in range(1, 5):
        for y in range(F + high - 4, F + high - 1):
            if i < 4 or y == F + high - 3:
                put(x + i, y, z, flag)


def fire(x, z, seats):
    put(x, F, z, "campfire", {"facing": "north", "lit": "true", "signal_fire": "false", "waterlogged": "false"})
    for dx, dz, f in ((0, -3, "north"), (1, -3, "north"), (-3, 0, "west"), (0, 3, "south")):
        t.stairs(x + dx, F, z + dz, seats, f)


def counter(x, z, wood, cloth):
    """Whatever they've got to trade, under a bit of cloth."""
    for i in range(-1, 2):
        put(x + i, F, z, "barrel", {"facing": "up", "open": "false"})
    for i in (-2, 2):
        for y in range(F, F + 3):
            put(x + i, y, z, wood)
    for i in range(-2, 3):
        for j in range(-1, 2):
            put(x + i, F + 3, z + j, cloth if (i + j) % 2 else "white_wool")
    t.lantern(x, F + 2, z)


def fathom():
    t.sarn(12, 16, "west", "blue", long=5)
    t.sarn(27, 34, "east", "cyan", long=5)
    mast(23, 13, "stripped_spruce_log", 15, "light_blue_wool")
    fire(23, 22, "spruce_stairs")
    counter(32, 20, "spruce_fence", "blue_wool")
    # weed drying on lines
    for z in (25, 28):
        for y in range(F, F + 3):
            put(8, y, z, "spruce_fence")
            put(16, y, z, "spruce_fence")
        for x in range(9, 16):
            put(x, F + 2, z, "spruce_fence")
            if x % 2:
                put(x, F + 1, z, "dried_kelp_block")
    # a hull still the right way up, half hauled out
    for i in range(-4, 5):
        w = 2 if abs(i) < 3 else 1 if abs(i) < 4 else 0
        for a in range(-w, w + 1):
            put(35 + a, F, 32 + i, "spruce_planks")
            if abs(a) == w:
                put(35 + a, F + 1, 32 + i, "dark_oak_planks")
    t.spot("chief", 25, 24)
    t.spot("trader", 32, 18, yaw=0)
    t.spot("folk", 13, 23)


def twain():
    t.orrish(12, 15, "west", "green")
    t.veth(32, 14, "east", "light_blue")
    mast(22, 10, "stripped_oak_log", 14, "lime_wool")
    fire(22, 22, "oak_stairs")
    counter(12, 27, "oak_fence", "orange_wool")
    # the glass, pointed straight up at the other land
    for y in range(F, F + 2):
        put(33, y, 27, "deepslate_tile_wall")
    for y in range(F + 2, F + 6):
        put(33, y, 27, "waxed_copper_block" if y < F + 5 else "light_blue_stained_glass")
    # and a flat stone where they draw for each other, since neither can say it
    for x in range(20, 25):
        for z in range(28, 32):
            put(x, GROUND, z, "smooth_stone" if (x, z) not in ((21, 29), (23, 30), (22, 30)) else "chiseled_stone_bricks")
    for x in range(30, 36):
        for z in range(31, 35):
            put(x, GROUND, z, "farmland", {"moisture": "7"} if x != 33 else {"moisture": "7"})
            put(x, F, z, "potatoes", {"age": str(4 + int(t.h(x, z, 15) * 4))})
    t.spot("chief", 20, 25)
    t.spot("folk", 24, 27)
    t.spot("trader", 12, 25, yaw=0)


def cullet():
    t.veth(13, 17, "west", "white")
    t.veth(31, 27, "east", "light_gray", tall=13)
    fire(22, 22, "polished_deepslate_stairs")
    counter(22, 32, "dark_oak_fence", "light_blue_wool")
    # the rods: copper, tall, all round, so it always strikes them and never the roofs
    for x, z in ring(18, 9, 0.2):
        put(x, F, z, "polished_deepslate")
        for y in range(F + 1, F + 22):
            put(x, y, z, "waxed_cut_copper" if y % 5 == 0 else "waxed_copper_block" if y < F + 5 else "deepslate_tile_wall")
        put(x, F + 22, z, "waxed_copper_block")
        put(x, F + 23, z, "lightning_rod", {"facing": "up", "powered": "false", "waterlogged": "false"})
    mast(21, 9, "stripped_dark_oak_log", 13, "light_gray_wool", "soul_lantern")
    for x in range(27, 32):
        for z in range(11, 16):
            put(x, F + 3, z, "white_wool" if (x + z) % 2 else "light_blue_wool")
            if x in (27, 31) and z in (11, 15):
                for y in range(F, F + 3):
                    put(x, y, z, "dark_oak_fence")
    for x in (28, 29, 30):
        put(x, F, 12, "bookshelf")
    t.bed(28, F, 14, "light_blue", "north")
    t.spot("chief", 24, 24)
    t.spot("trader", 22, 34, yaw=180)
    t.spot("folk", 29, 19)


def longbone():
    t.orrish(12, 14, "west", "brown")
    t.orrish(33, 15, "east", "red")
    mast(22, 9, "stripped_oak_log", 14, "red_wool")
    fire(22, 21, "oak_stairs")
    counter(12, 29, "oak_fence", "brown_wool")
    # hides on frames, and a pen
    for x in (17, 21, 25):
        for y in range(F, F + 3):
            put(x, y, 14, "oak_fence")
        if x < 25:
            for i in range(1, 4):
                put(x + i, F + 2, 14, "oak_fence")
                if i != 2:
                    put(x + i, F + 1, 14, "brown_wool")
    for x in range(24, 38):
        for z in range(26, 38):
            if x in (24, 37) or z in (26, 37):
                if (x, z) in ((30, 26),):
                    put(x, F, z, "oak_fence_gate", {"facing": "south", "in_wall": "false", "open": "false", "powered": "false"})
                elif math.hypot(x - C, z - C) < REACH + 1:
                    put(x, F, z, "oak_fence")
    for x, z in ((27, 30), (28, 30), (27, 31), (33, 34)):
        put(x, F, z, "hay_block", {"axis": "y"})
    put(31, F, 30, "water_cauldron", {"level": "3"})
    t.spot("chief", 24, 23)
    t.spot("trader", 12, 27, yaw=0)
    t.spot("folk", 28, 23)


def works():
    # tents of whatever cloth there was, pitched on iron
    for cx, cz, a, b in ((12, 14, "light_gray_wool", "gray_wool"), (32, 14, "blue_wool", "light_blue_wool"), (12, 31, "gray_wool", "cyan_wool")):
        for z in range(cz - 3, cz + 4):
            for i in range(-3, 4):
                y = F + 3 - abs(i)
                put(cx + i, y, z, a if z % 2 else b)
                if abs(i) == 3:
                    put(cx + i, F, z, a if z % 2 else b)
            if z in (cz - 3, cz + 3):
                put(cx, F + 2, z, "dark_oak_fence")
        for i in (-1, 0, 1):
            for z in range(cz - 2, cz + 3):
                put(cx + i, GROUND, z, "spruce_planks")
        t.bed(cx + 1, F, cz + 1, "light_blue", "north")
        put(cx - 1, F, cz - 2, "barrel", {"facing": "up", "open": "false"})
        t.lantern(cx, F + 2, cz)
    fire(22, 22, "dark_oak_stairs")
    counter(32, 30, "dark_oak_fence", "gray_wool")
    # the light they keep up all round, since what carries lamps here only looks for people in the dark
    for x, z in ring(19, 12):
        for y in range(F, F + 4):
            put(x, y, z, "polished_basalt" if y < F + 3 else "ochre_froglight", {"axis": "y"})
    mast(22, 11, "polished_basalt", 17, "yellow_wool")
    t.spot("chief", 24, 24)
    t.spot("folk", 18, 19)
    t.spot("trader", 32, 32, yaw=180)


CAMPS = {"fathom": fathom, "twain": twain, "cullet": cullet, "longbone": longbone, "works": works}


def main():
    out = {}
    for key, build in CAMPS.items():
        start()
        build()
        t.shapes()
        for at, (name, _, _) in list(t.g.b.items()):
            if name == "minecraft:air":
                del t.g.b[at]
        far = max(math.hypot(x - C, z - C) for x, _, z in t.g.b)
        for s in t.places["spots"]:
            x, y, z = s["at"]
            for up in (0, 1):
                there = t.g.get(x + C, y + F + up, z + C)
                assert there in ("air", None), (key, s, there)
        path = os.path.join(t.DATA, "structure", "far_shore", "camp_" + key + ".nbt")
        ss.nbt.save(path, ss.template(t.g))
        out[key] = {"spots": [{"who": s["who"], "at": s["at"]} for s in t.places["spots"]]}
        print(key, len(t.g.b), "blocks, out to", round(far, 1))
        if len(sys.argv) > 1:
            ss.COL.update(COLOURS)
            ss.picture(t.g, os.path.join(sys.argv[1], "camp_" + key + ".png"), key, GROUND, 14)
    out["middle"], out["ground"] = C, F
    with open(os.path.join(t.DATA, "far_shore", "camps.json"), "w", encoding="utf8", newline="\n") as f:
        json.dump(out, f, indent="\t")
        f.write("\n")


COLOURS = {"packed_mud": (142, 106, 79), "mud_bricks": (137, 103, 79), "deepslate_bricks": (70, 70, 74), "deepslate_tiles": (54, 54, 58), "polished_deepslate": (76, 76, 80), "deepslate_tile_stairs": (54, 54, 58),
           "deepslate_tile_wall": (54, 54, 58), "deepslate_tile_slab": (54, 54, 58), "dark_oak_planks": (67, 43, 20), "dark_oak_log": (60, 46, 26), "stripped_dark_oak_log": (97, 76, 49), "dark_oak_stairs": (67, 43, 20),
           "dark_oak_fence": (67, 43, 20), "spruce_planks": (115, 85, 49), "spruce_fence": (115, 85, 49), "spruce_stairs": (115, 85, 49), "stripped_spruce_log": (116, 90, 53), "light_blue_stained_glass": (120, 180, 230),
           "white_stained_glass": (230, 236, 240), "orange_stained_glass": (230, 150, 60), "yellow_stained_glass": (235, 220, 90), "moss_block": (89, 110, 45), "white_wool": (234, 236, 236), "blue_wool": (53, 57, 157),
           "light_blue_wool": (58, 175, 217), "lime_wool": (112, 185, 25), "orange_wool": (240, 118, 20), "red_wool": (161, 39, 35), "brown_wool": (114, 72, 41), "gray_wool": (63, 68, 72), "light_gray_wool": (142, 142, 135),
           "cyan_wool": (21, 138, 145), "yellow_wool": (249, 198, 40), "waxed_copper_block": (192, 107, 80), "waxed_cut_copper": (192, 107, 80), "stripped_oak_log": (177, 144, 86), "oak_fence": (162, 130, 78),
           "oak_fence_gate": (162, 130, 78), "oak_stairs": (162, 130, 78), "farmland": (82, 48, 28), "potatoes": (80, 140, 50), "lightning_rod": (200, 120, 90), "ochre_froglight": (250, 245, 200), "polished_basalt": (90, 90, 95),
           "soul_lantern": (110, 220, 225), "hay_block": (166, 136, 38), "dried_kelp_block": (50, 58, 38), "barrel": (134, 100, 58), "campfire": (220, 130, 40), "smooth_stone": (158, 158, 158), "chiseled_stone_bricks": (110, 110, 110),
           "polished_deepslate_stairs": (76, 76, 80), "bookshelf": (120, 90, 50)}

if __name__ == "__main__":
    main()

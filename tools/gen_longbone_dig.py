"""Draws the dig on Longbone: four people's camp, and the drill they've put into a hill that isn't one
(com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig). It borrows the ways of building of tools/gen_shore_camps.py.

    py -3 tools/gen_longbone_dig.py [preview directory]

Writes structure/far_shore/longbone_dig.nbt. East (x up) is towards the eye. Where the people stand is in LongboneDig and LongboneCrew;
this only keeps those places clear.
"""
import importlib.util
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("gen_shore_camps", os.path.join(HERE, "gen_shore_camps.py"))
c = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(c)
t, put, F, GROUND, C = c.t, c.put, c.F, c.GROUND, c.C

# the drill's middle, from the corner of the camp; and where people stand and the scene is played, which must be clear
DRILL = (40, 14)
CLEAR = [(38, 18), (35, 25), (33, 18), (37, 26), (35, 22), (37, 22), (36, 20)]


def tent(cx, cz, a, b, bed):
    for z in range(cz - 3, cz + 4):
        for i in range(-3, 4):
            y = F + 3 - abs(i)
            put(cx + i, y, z, a if z % 2 else b)
            if abs(i) == 3:
                put(cx + i, F, z, a if z % 2 else b)
        if z in (cz - 3, cz + 3):
            put(cx, F + 2, z, "spruce_fence")
    for i in (-1, 0, 1):
        for z in range(cz - 2, cz + 3):
            put(cx + i, GROUND, z, "spruce_planks")
    t.bed(cx + 1, F, cz + 1, bed, "north")
    put(cx - 1, F, cz - 2, "barrel", {"facing": "up", "open": "false"})
    t.lantern(cx, F + 2, cz)


def drill():
    x0, z0 = DRILL
    for y in range(F, F + 13):
        # four legs that lean in
        k = 3 if y < F + 5 else 2 if y < F + 10 else 1
        for i in (-1, 1):
            for j in (-1, 1):
                put(x0 + i * k, y, z0 + j * k, "stripped_spruce_log", {"axis": "y"})
        if y in (F + 4, F + 9):
            for q in range(-k, k + 1):
                for j in (-k, k):
                    put(x0 + q, y, z0 + j, "waxed_cut_copper")
                    put(x0 + j, y, z0 + q, "waxed_cut_copper")
    # the shaft, and the weight that drives it
    for y in range(F - 5, F + 12):
        put(x0, y, z0, "deepslate_tile_wall" if y != F + 7 else "iron_block")
    for y in (F + 12, F + 13):
        put(x0, y, z0, "waxed_copper_block")
    # what it has gone through already: hide, then something red
    for i in range(-2, 3):
        for j in range(-2, 3):
            if (i or j) and abs(i) + abs(j) < 4:
                put(x0 + i, GROUND, z0 + j, "nether_wart_block" if abs(i) + abs(j) < 2 else "netherrack")
                if abs(i) < 2 and abs(j) < 2:
                    for y in range(GROUND - 3, GROUND + 1):
                        put(x0 + i, y, z0 + j, "air" if y > GROUND - 2 else "nether_wart_block")
    # the engine, and the pipe from it
    for i in range(3):
        put(x0 - 6 + i, F, z0 - 4, "blast_furnace", {"facing": "south", "lit": "true"} if i == 1 else {"facing": "south", "lit": "false"})
        put(x0 - 6 + i, F + 1, z0 - 4, "waxed_cut_copper")
    put(x0 - 3, F, z0 - 4, "waxed_copper_block")
    # the heap of what came up
    for i in range(-3, 4):
        for j in range(-2, 3):
            tall = 2 - int(math.hypot(i, j * 1.3) * 0.75 + t.h(i, j, 61) * 0.8)
            for y in range(tall):
                put(x0 - 9 + i, F + y, z0 - 7 + j, t.pick(i, y * 7 + j, 62, "nether_wart_block", "coarse_dirt", "netherrack", "bone_block"))


def table(x, z):
    """Slices of rib, laid out in order, and somebody's notes."""
    for i in range(5):
        put(x + i, F, z, "spruce_planks")
        if i in (0, 2, 4):
            put(x + i, F + 1, z, "bone_block", {"axis": "y" if i != 2 else "x"})
    put(x + 5, F, z, "cartography_table")
    put(x - 1, F, z, "lectern", {"facing": "south", "has_book": "false", "powered": "false"})


def dig():
    tent(9, 14, "orange_wool", "brown_wool", "orange")
    tent(8, 27, "light_gray_wool", "gray_wool", "gray")
    tent(18, 34, "orange_wool", "white_wool", "brown")
    c.fire(20, 23, "spruce_stairs")
    c.mast(21, 8, "stripped_spruce_log", 15, "orange_wool")
    table(24, 31)
    drill()
    for x, z in ((26, 15), (32, 30), (15, 20), (30, 11)):
        for y in range(F, F + 3):
            put(x, y, z, "spruce_fence")
        t.lantern(x, F + 3, z, False)
    for x, z, b in ((27, 12, "barrel"), (28, 12, "barrel"), (27, 13, "crafting_table")):
        put(x, F, z, b, {"facing": "up", "open": "false"} if b == "barrel" else None)
    # trodden ground from the fire to the drill
    for i in range(23, 38):
        for j in range(-1, 2):
            if t.h(i, j, 63) < 0.7:
                put(i, GROUND, 21 + j - (i - 23) // 5, "coarse_dirt")


def main():
    c.start()
    dig()
    t.shapes()
    for x, z in CLEAR:
        for y in range(F, F + 3):
            assert t.g.get(x, y, z) in ("air", None), ("something stands at", x, y, z)
    # (the hole by the shaft is meant; no other air is)
    for at, (name, _, _) in list(t.g.b.items()):
        if name == "minecraft:air" and not (math.hypot(at[0] - DRILL[0], at[2] - DRILL[1]) < 2 and at[1] <= GROUND):
            del t.g.b[at]
    far = max(math.hypot(x - C, z - C) for x, _, z in t.g.b)
    c.ss.nbt.save(os.path.join(t.DATA, "structure", "far_shore", "longbone_dig.nbt"), c.ss.template(t.g))
    print("longbone_dig", len(t.g.b), "blocks, out to", round(far, 1))
    if len(sys.argv) > 1:
        c.ss.COL.update(c.COLOURS)
        c.ss.picture(t.g, os.path.join(sys.argv[1], "longbone_dig.png"), "longbone_dig", GROUND, 14)


if __name__ == "__main__":
    main()

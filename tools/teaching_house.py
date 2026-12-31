"""Draw the teaching house: the way-house of the guided first hour (WrittenStarts, docs/WrittenStarts.md).

    python -I tools/teaching_house.py [26.3 client jar, or -] [preview directory]

A Hearthkeeper's house on a walled yard (Lore.md, "Way-huts"; this one has its keeper in): a warm room to wake in, and out
the front door everything the lesson needs in plain sight of the porch: the well, the fire with its benches, the practice
ring with two straw men, the hen run at the wall, and the gate the road starts from. Layer 2 is the ground's own top.
"""
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("written_starts", os.path.join(HERE, "written_starts.py"))
ws = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ws)
ss = ws.ss

W, D, H, GROUND = 23, 23, 14, 2
F = GROUND + 1
# the house: its walls, west to east and north to south
X0, X1, Z0, Z1 = 6, 16, 1, 9


def stairs(g, x, y, z, facing, name="spruce_stairs", half="bottom"):
    g.put(x, y, z, name, {"facing": facing, "half": half, "shape": "straight", "waterlogged": "false"})


def lantern(g, x, y, z, hanging=False):
    g.put(x, y, z, "lantern", {"hanging": "true" if hanging else "false", "waterlogged": "false"})


def fence(g, x, y, z, *joined):
    g.put(x, y, z, "spruce_fence", {d: "true" if d in joined else "false" for d in ("north", "south", "east", "west")} | {"waterlogged": "false"})


def ground(g):
    for x in range(W):
        for z in range(D):
            for y in range(F, H):
                g.clear(x, y, z)
            g.put(x, 0, z, "dirt")
            g.put(x, 1, z, "dirt")
            g.put(x, GROUND, z, "grass_block", {"snowy": "false"})
    # the path: the door to the fire, the fire to the gate, and off to the well and the ring
    for z in range(12, D):
        g.put(11, GROUND, z, "dirt_path")
        if z % 3:
            g.put(12, GROUND, z, "dirt_path")
    for x in range(5, 18):
        g.put(x, GROUND, 15, "dirt_path")


def wall(g):
    """A field-stone wall round the yard, knee-high under a spruce rail, its posts capped, shut at the south by a gate.

    The rail and the gate keep a newcomer in the yard until the keeper opens the gate for them (Andy's pick, 2026-12-30:
    "the gate is shut until she opens it for you, so nobody wanders out by accident"): a fence rail can't be jumped, and
    the gate (`gate:yard`) doesn't open by hand while the tale hasn't opened it (WrittenStarts.held)."""
    for x in range(W):
        for z in range(D):
            if not (x in (0, W - 1) or z in (0, D - 1)) or z == D - 1 and 10 <= x <= 12:
                continue
            g.put(x, F, z, "mossy_cobblestone" if (x * 7 + z * 5) % 4 == 0 else "cobblestone")
            if x in (0, W - 1) and z in (0, D - 1):
                g.put(x, F + 1, z, "cobblestone")
    for x in (9, 13):
        g.put(x, F, D - 1, "cobblestone")
        g.put(x, F + 1, D - 1, "spruce_log", {"axis": "y"})
        g.put(x, F + 2, D - 1, "spruce_log", {"axis": "y"})
        lantern(g, x, F + 3, D - 1)
    # the rail along the top of the wall, joined to its neighbours, the corners and the gate posts
    rail = [(x, z) for x in range(W) for z in range(D)
            if (x in (0, W - 1) or z in (0, D - 1)) and g.get(x, F + 1, z) in (None, "air") and g.get(x, F, z) not in (None, "air")]
    held = set(rail) | {(x, z) for x in range(W) for z in range(D)
                        if (x in (0, W - 1) or z in (0, D - 1)) and g.get(x, F + 1, z) not in (None, "air")}
    for x, z in rail:
        joined = [d for d, (dx, dz) in (("north", (0, -1)), ("south", (0, 1)), ("east", (1, 0)), ("west", (-1, 0)))
                  if (x + dx, z + dz) in held]
        fence(g, x, F + 1, z, *joined)
    # the gate: three spruce gates across the gap, shut
    for x in range(10, 13):
        g.put(x, F, D - 1, "spruce_fence_gate", {"facing": "south", "in_wall": "false", "open": "false", "powered": "false"})


def house(g):
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            edge = x in (X0, X1) or z in (Z0, Z1)
            g.put(x, GROUND, z, "cobblestone" if edge else "spruce_planks")
            for y in range(F, F + 3):
                if x in (X0, X1) and z in (Z0, Z1):
                    g.put(x, y, z, "spruce_log", {"axis": "y"})
                elif edge:
                    low = y == F
                    g.put(x, y, z, ("mossy_cobblestone" if (x + z) % 4 == 0 else "cobblestone") if low else "spruce_planks")
    # (left open: the keeper walks out through it to the ring)
    for half, y in (("lower", F), ("upper", F + 1)):
        g.put(11, y, Z1, "spruce_door", {"facing": "north", "half": half, "hinge": "left", "open": "true", "powered": "false"})
    for z in (4, 6):
        for x in (X0, X1):
            g.put(x, F + 1, z, "glass_pane", {"north": "true", "south": "true", "east": "false", "west": "false", "waterlogged": "false"})
    for x in (8, 14):
        g.put(x, F + 1, Z1, "glass_pane", {"north": "false", "south": "false", "east": "true", "west": "true", "waterlogged": "false"})
    # the roof: a ridge east to west, eaves a block out north and south, the gables boarded
    mid = (Z0 + Z1) // 2
    for step in range(mid - Z0 + 2):
        y = F + 3 + step - 1
        for x in range(X0 - 1, X1 + 2):
            north, south = Z0 - 1 + step, Z1 + 1 - step
            if north < south:
                stairs(g, x, y, north, "south")
                stairs(g, x, y, south, "north")
            else:
                g.put(x, y, north, "spruce_slab", {"type": "bottom", "waterlogged": "false"})
        for x in (X0, X1):
            for z in range(Z0 + step, Z1 - step + 1):
                if step:
                    g.put(x, y, z, "spruce_planks")
    # the porch: two posts under the eave and a lamp by the door
    for x in range(X0 + 1, X1):
        g.put(x, GROUND, Z1 + 1, "spruce_planks")
        g.put(x, GROUND, Z1 + 2, "spruce_planks")
        g.put(x, F + 2, Z1 + 2, "spruce_slab", {"type": "bottom", "waterlogged": "false"})
    for x in (X0 + 1, X1 - 1):
        g.put(x, F, Z1 + 2, "spruce_log", {"axis": "y"})
        g.put(x, F + 1, Z1 + 2, "spruce_log", {"axis": "y"})
    lantern(g, 10, F, Z1 + 2)
    # the hearth on the north wall, lit: its keeper is in
    for y in range(F, H - 2):
        for x in (10, 11, 12):
            if y >= F + 2 or x != 11:
                g.put(x, y, Z0, "cobblestone")
    g.put(11, F, Z0, "campfire", {"facing": "south", "lit": "true", "signal_fire": "false", "waterlogged": "false"})
    g.clear(11, F + 1, Z0)
    # two cots, the keeper's table, what's laid by
    for x, cloth in ((X0 + 1, "white_bed"), (X1 - 1, "brown_bed")):
        g.put(x, F, 3, cloth, {"facing": "north", "occupied": "false", "part": "foot"})
        g.put(x, F, 2, cloth, {"facing": "north", "occupied": "false", "part": "head"})
    g.put(X1 - 1, F, 6, "crafting_table")
    lantern(g, X1 - 1, F + 1, 6)
    stairs(g, X1 - 2, F, 6, "west")
    ws.chest(g, X0 + 1, F, 6, "east", (0, "torch", 12), (2, "bread", 3), (4, "apple", 3), (6, "stick", 6), (9, "string", 3))
    ws.barrel(g, X0 + 1, F, 7, (0, "potato", 8), (3, "coal", 6), (6, "carrot", 6))
    lantern(g, X0 + 1, F + 1, 7)
    g.put(9, F, 5, "red_carpet")
    for x in range(9, 14):
        for z in (4, 5):
            g.put(x, F, z, "red_carpet")
    g.clear(11, F, 3)


def yard(g):
    # the well: a stone kerb round one deep block of water, a little roof over it
    for x in range(3, 6):
        for z in range(14, 17):
            if (x, z) == (4, 15):
                g.put(x, 1, z, "water", {"level": "0"})
                g.put(x, GROUND, z, "water", {"level": "0"})
                continue
            g.put(x, 1, z, "cobblestone")
            g.put(x, GROUND, z, "cobblestone")
            g.put(x, F, z, "cobblestone_slab", {"type": "bottom", "waterlogged": "false"})
    g.put(4, 0, 15, "cobblestone")
    for z in (14, 16):
        g.put(4, F, z, "cobblestone")
        fence(g, 4, F + 1, z)
        fence(g, 4, F + 2, z)
    for x in range(3, 6):
        for z in range(14, 17):
            g.put(x, F + 3, z, "spruce_slab", {"type": "bottom", "waterlogged": "false"})
    # the fire, a log either side to sit on
    g.put(8, GROUND, 13, "cobblestone")
    g.put(8, F, 13, "campfire", {"facing": "south", "lit": "true", "signal_fire": "false", "waterlogged": "false"})
    g.put(8, F, 18, "hay_block", {"axis": "y"})
    for x in (6, 10):
        g.put(x, F, 13, "stripped_spruce_log", {"axis": "z"})
        g.put(x, F, 12, "stripped_spruce_log", {"axis": "z"})
    # the ring: raked sand, a rope of low posts at its corners, two straw men at its east side
    for x in range(14, 21):
        for z in range(13, 20):
            corner = x in (14, 20) and z in (13, 19)
            if corner:
                fence(g, x, F, z)
                lantern(g, x, F + 1, z)
            g.put(x, GROUND, z, "coarse_dirt" if (x + z) % 3 else "gravel")
    for z in (15, 17):
        fence(g, 20, F, z)
        g.put(20, F + 1, z, "hay_block", {"axis": "y"})
        g.put(20, F + 2, z, "carved_pumpkin", {"facing": "west"})
    # the hen run against the west wall
    for x in range(1, 7):
        for z in range(18, 22):
            if x == 6 or z == 18:
                if (x, z) == (6, 20):
                    g.put(x, F, z, "spruce_fence_gate", {"facing": "east", "in_wall": "false", "open": "true", "powered": "false"})
                else:
                    fence(g, x, F, z, *([d for d, on in (("east", z == 18 and x < 6), ("west", z == 18 and x > 1), ("south", x == 6),
                                                         ("north", x == 6 and z > 18)) if on]))
    g.put(1, F, 20, "hay_block", {"axis": "y"})
    g.put(1, F, 21, "hay_block", {"axis": "y"})
    g.put(1, F + 1, 21, "hay_block", {"axis": "y"})
    g.put(2, F, 21, "composter", {"level": "3"})
    # the woodshed behind the ring: a stone back, a slab roof on two posts, firewood stacked in it (what can catch, in the
    # first hour's fire: tales/the_first_hour.json)
    for x in range(15, 18):
        g.put(x, F, 21, "cobblestone")
        g.put(x, F + 1, 21, "cobblestone")
        g.put(x, F + 2, 20, "spruce_slab", {"type": "bottom", "waterlogged": "false"})
        g.put(x, F + 2, 21, "spruce_slab", {"type": "bottom", "waterlogged": "false"})
    fence(g, 15, F, 20)
    fence(g, 15, F + 1, 20)
    fence(g, 17, F, 20)
    fence(g, 17, F + 1, 20)
    g.put(16, F, 20, "spruce_log", {"axis": "x"})
    g.put(16, F + 1, 20, "spruce_log", {"axis": "x"})


def teaching_house():
    g = ss.Grid(W, H, D)
    ground(g)
    wall(g)
    house(g)
    yard(g)
    ws.mark(g, 8, F, 3, "spawn:south")
    ws.mark(g, 9, F, 7, "place:room")
    ws.mark(g, 11, F, 13, "place:yard")
    ws.mark(g, 17, F, 16, "place:ring")
    ws.mark(g, 4, F, 20, "place:hens")
    ws.mark(g, 11, F, 21, "place:gate")
    ws.mark(g, 16, F, 19, "place:shed")
    # the gate's box: its two corners, the three gates between them
    ws.mark(g, 10, F + 1, D - 1, "gate:yard")
    ws.mark(g, 12, F, D - 2, "gate:yard")
    return g


def main():
    jar = sys.argv[1] if len(sys.argv) > 1 else ws.CLIENT_JAR
    g = teaching_house()
    if os.path.exists(jar):
        problems = ws.check(g, jar)
        if problems:
            raise SystemExit("\n".join(problems))
    else:
        print("no 26.3 client jar: blocks not checked")
    path = os.path.join(ws.OUT, "teaching_house.nbt")
    ws.nbt.save(path, ss.template(g))
    print(f"teaching_house: {len(g.b)} blocks -> {os.path.relpath(path, ss.ROOT)}")
    if len(sys.argv) > 2:
        os.makedirs(sys.argv[2], exist_ok=True)
        ss.COL.update({"crafting_table": (145, 105, 60), "white_bed": (225, 222, 210), "brown_bed": (120, 80, 50), "coarse_dirt": (119, 85, 59),
                       "gravel": (131, 127, 126), "dirt_path": (148, 121, 65), "grass_block": (110, 150, 70), "dirt": (134, 96, 67),
                       "hay_block": (190, 160, 40), "carved_pumpkin": (200, 120, 30), "water": (60, 100, 200), "red_carpet": (150, 40, 35),
                       "composter": (110, 75, 40), "stripped_spruce_log": (130, 100, 60), "spruce_fence_gate": (115, 85, 50), "spruce_fence": (115, 85, 50),
                       "cobblestone_slab": (125, 125, 125), "spruce_stairs": (100, 72, 42)})
        for at, (name, _, _) in list(g.b.items()):
            if name == "minecraft:structure_block":
                g.clear(*at)
        ss.picture(g, os.path.join(sys.argv[2], "yard.png"), "The teaching house", GROUND, 16)
        for at in list(g.b):
            if at[1] >= F + 2 or at[1] >= F and at[2] >= Z1:
                g.clear(*at)
        ss.picture(g, os.path.join(sys.argv[2], "room.png"), "The room, roof and front off", GROUND, 16)


if __name__ == "__main__":
    main()

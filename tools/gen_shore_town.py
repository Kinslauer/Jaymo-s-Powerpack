"""Draws Lastlight, the survivors' town on Halfday (docs/Far-Shore-Plan.md): one long camp that has slowly become a town, in the strip of
evening. Three peoples from three dead worlds, who build three ways and share a wall and a well:

- the Orrish (north-west): round houses of clay with turf over them;
- the Veth (east): tall narrow houses, dark stone and glass, and the reading house with its dome;
- the Sarn (south): long houses under upturned hulls.

    python3 -I tools/gen_shore_town.py [preview directory]

Writes data/jaymospowers/structure/far_shore/lastlight.nbt, and data/jaymospowers/far_shore/lastlight.json with where everything is (from the
middle of the town, y from the block people stand on): who stands where, the houses with their doors and beds, which ones are boarded up.
Placed by farshore/ShoreTown. Layer GROUND is the ground's own top.
"""
import importlib.util
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("small_structures", os.path.join(HERE, "small_structures.py"))
ss = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ss)
DATA = os.path.join(ss.ROOT, "src", "main", "resources", "data", "jaymospowers")

SIZE, H, GROUND, C = 97, 34, 4, 48
F = GROUND + 1
WALL = 43
places = {"spots": [], "houses": []}
g = ss.Grid(SIZE, H, SIZE)


def h(x, z, salt=0):
    n = (x * 73856093) ^ (z * 19349663) ^ (salt * 83492791)
    n = (n ^ (n >> 13)) * 1274126177 & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65536.0


def pick(x, z, salt, *names):
    return names[int(h(x, z, salt) * len(names))]


def stairs(x, y, z, name, facing, half="bottom"):
    g.put(x, y, z, name, {"facing": facing, "half": half, "shape": "straight", "waterlogged": "false"})


def slab(x, y, z, name, kind="bottom"):
    g.put(x, y, z, name, {"type": kind, "waterlogged": "false"})


def log(x, y, z, name, axis="y"):
    g.put(x, y, z, name, {"axis": axis})


def lantern(x, y, z, hanging=True, name="lantern"):
    g.put(x, y, z, name, {"hanging": "true" if hanging else "false", "waterlogged": "false"})


def door(x, y, z, name, facing, hinge="left"):
    for i, half in enumerate(("lower", "upper")):
        g.put(x, y + i, z, name, {"facing": facing, "half": half, "hinge": hinge, "open": "false", "powered": "false"})


def bed(x, y, z, colour, facing):
    """(x, z) is its foot; the head lies the way it faces."""
    dx, dz = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}[facing]
    for i, part in enumerate(("foot", "head")):
        g.put(x + dx * i, y, z + dz * i, colour + "_bed", {"facing": facing, "part": part, "occupied": "false"})


def spot(who, x, z, y=F, yaw=0):
    places["spots"].append({"who": who, "at": [x - C, y - F, z - C], "yaw": yaw})


def house(kind, x, z, facing, bedfoot, boards=None):
    """facing: which way somebody going in walks. boards: it's empty, and its doorway is boarded up."""
    d = {"kind": kind, "door": [x - C, 0, z - C], "facing": facing, "bed": [bedfoot[0] - C, bedfoot[2] - F, bedfoot[1] - C]}
    if boards:
        d["empty"] = True
        d["door_block"] = boards
        for y in (F, F + 1):
            g.put(x, y, z, "spruce_planks" if y == F else "stripped_spruce_log", {} if y == F else {"axis": "x" if facing in ("north", "south") else "z"})
    places["houses"].append(d)


# ---------------------------------------------------------------- the ground

def ground():
    for x in range(SIZE):
        for z in range(SIZE):
            r = math.hypot(x - C, z - C)
            if r > WALL + 3:
                continue
            for y in range(F, H):
                g.clear(x, y, z)
            g.put(x, GROUND, z, "grass_block", {"snowy": "false"})
            for y in range(GROUND):
                g.put(x, y, z, "dirt" if y > 0 else "stone")
    # the square
    for x in range(C - 11, C + 12):
        for z in range(C - 11, C + 12):
            r = math.hypot(x - C, z - C)
            if r < 10.6:
                g.put(x, GROUND, z, pick(x, z, 1, "stone_bricks", "andesite", "cobblestone", "stone_bricks", "polished_andesite", "mossy_stone_bricks"))
    # the ways: to the three gates (west, north-east, south), and a ring lane behind the first row
    for a in GATES:
        path(C, C, C + math.cos(a) * (WALL + 3), C + math.sin(a) * (WALL + 3), 2.1, 10)
    for i in range(720):
        a = i * math.pi / 360
        x, z = round(C + math.cos(a) * 22), round(C + math.sin(a) * 22)
        lane(x, z)
        lane(x + 1, z)


def lane(x, z):
    if g.get(x, GROUND, z) == "grass_block" and h(x, z, 5) < 0.86:
        g.put(x, GROUND, z, pick(x, z, 6, "dirt_path", "dirt_path", "dirt_path", "coarse_dirt", "gravel"))


def path(x0, z0, x1, z1, wide, skip):
    n = int(math.hypot(x1 - x0, z1 - z0) * 2)
    for i in range(n + 1):
        px, pz = x0 + (x1 - x0) * i / n, z0 + (z1 - z0) * i / n
        if math.hypot(px - C, pz - C) < skip:
            continue
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if math.hypot(dx, dz) <= wide:
                    lane(round(px) + dx, round(pz) + dz)


GATES = (math.pi, -math.pi * 0.28, math.pi * 0.5)


def off_gate(x, z):
    a = math.atan2(z - C, x - C)
    return min(abs(math.atan2(math.sin(a - b), math.cos(a - b))) * math.hypot(x - C, z - C) for b in GATES)


def quarter(x, z):
    """Whose part of the wall it is: they each built their own, and it shows."""
    a = math.degrees(math.atan2(z - C, x - C)) % 360
    return "orr" if 180 <= a < 310 else "veth" if a >= 310 or a < 55 else "sarn"


def wall():
    for x in range(SIZE):
        for z in range(SIZE):
            r, gate = math.hypot(x - C, z - C), off_gate(x, z)
            if not WALL - 1.5 <= r < WALL + 1.5 or gate < 2.6:
                continue
            who, outer = quarter(x, z), r >= WALL + 0.5
            for y in range(F - 2, F + 5):
                if who == "orr":
                    name = "packed_mud" if h(x + y, z, 8) < 0.62 else "mud_bricks" if h(x + y, z, 9) < 0.7 else "cobblestone"
                elif who == "veth":
                    name = "polished_deepslate" if y < F + 1 else "deepslate_tiles" if y in (F + 1, F + 4) else "gray_stained_glass" if outer and h(x // 2, z // 2, 3) < 0.4 else "deepslate_bricks"
                else:
                    name = "dark_oak_planks" if y % 2 == 0 else "spruce_planks"
                g.put(x, y, z, name)
            if outer:
                if who == "orr":
                    if h(x, z, 4) < 0.75:
                        g.put(x, F + 5, z, "mud_brick_wall", {"up": "true"})
                elif who == "veth":
                    g.put(x, F + 5, z, "deepslate_tile_wall", {"up": "true"})
                else:
                    g.put(x, F + 5, z, "dark_oak_fence")
            elif who == "orr" and h(x, z, 7) < 0.5:
                g.put(x, F + 5, z, "moss_carpet")
    # gate towers, each in its own people's way, and a lintel over the road
    for a, who in zip(GATES, ("orr", "veth", "sarn")):
        for side in (-1, 1):
            cx = round(C + math.cos(a) * WALL - math.sin(a) * 4.4 * side)
            cz = round(C + math.sin(a) * WALL + math.cos(a) * 4.4 * side)
            tower(cx, cz, who)
        for i in range(-3, 4):
            x, z = round(C + math.cos(a) * WALL - math.sin(a) * i), round(C + math.sin(a) * WALL + math.cos(a) * i)
            g.put(x, F + 5, z, {"orr": "mud_bricks", "veth": "deepslate_tiles", "sarn": "dark_oak_planks"}[who])
            g.put(x, F + 6, z, {"orr": "mud_brick_slab", "veth": "deepslate_tile_slab", "sarn": "dark_oak_slab"}[who], {"type": "bottom", "waterlogged": "false"})
            if i == 0:
                lantern(x, F + 4, z)
    # steps up to the walk, inside, by each gate
    for a in GATES:
        t = a + 0.30
        for i in range(5):
            r = WALL - 2 - (4 - i)
            x, z = round(C + math.cos(t) * r), round(C + math.sin(t) * r)
            for dx, dz in ((0, 0), (1, 0), (0, 1), (1, 1)):
                for y in range(F, F + i + 1):
                    if g.get(x + dx, y, z + dz) in ("air", None):
                        g.put(x + dx, y, z + dz, "cobblestone")


def tower(cx, cz, who):
    body, top, light = {"orr": ("mud_bricks", "packed_mud", "campfire"), "veth": ("deepslate_bricks", "tinted_glass", "soul_lantern"),
                        "sarn": ("stripped_dark_oak_log", "dark_oak_planks", "lantern")}[who]
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            for y in range(F - 2, F + 8):
                if who == "sarn":
                    log(cx + dx, y, cz + dz, body)
                else:
                    g.put(cx + dx, y, cz + dz, body if y < F + 6 else top)
    if who == "orr":
        g.put(cx, F + 8, cz, "campfire", {"facing": "north", "lit": "true", "signal_fire": "false", "waterlogged": "false"})
    else:
        lantern(cx, F + 8, cz, False, light)


# ---------------------------------------------------------------- the square

def square():
    # the well: everyone's, so it's built of all three
    for x in range(C - 2, C + 3):
        for z in range(C - 2, C + 3):
            edge = max(abs(x - C), abs(z - C)) == 2
            corner = abs(x - C) == 2 and abs(z - C) == 2
            for y in range(1, F):
                g.put(x, y, z, "stone_bricks" if edge else "water", None if edge else {"level": "0"})
            if edge:
                g.put(x, F, z, "mud_bricks" if x < C and z <= C else "deepslate_bricks" if x > C - 1 and z < C + 1 else "spruce_planks")
            if corner:
                for y in range(F + 1, F + 4):
                    g.put(x, y, z, "spruce_fence")
    for i in range(-3, 4):
        for z in range(C - 3, C + 4):
            y = F + 6 - abs(i)
            if i == 0:
                slab(C, F + 6, z, "dark_oak_slab")
                g.put(C, F + 5, z, "dark_oak_planks")
            else:
                stairs(C + i, y - 0, z, "dark_oak_stairs", "east" if i < 0 else "west") if abs(i) < 3 else slab(C + i, F + 4, z, "dark_oak_slab", "bottom")
    log(C, F + 4, C, "stripped_spruce_log", "z")
    g.put(C, F + 3, C, "iron_chain", {"axis": "y", "waterlogged": "false"})
    lantern(C, F + 2, C)
    # what each brought: a doorstep, a lens, a ship's bell
    for x in range(-1, 2):
        g.put(C - 7 + x, F, C - 5, "mud_brick_slab", {"type": "bottom", "waterlogged": "false"})
    door(C - 7, F, C - 6, "oak_door", "north")
    for x in (-1, 1):
        for y in range(F, F + 3):
            g.put(C - 7 + x, y, C - 6, "packed_mud")
    for x in range(-1, 2):
        g.put(C - 7 + x, F + 2, C - 6, "packed_mud")
    slab(C - 7, F + 3, C - 6, "mud_brick_slab")
    for y, name in ((F, "polished_deepslate"), (F + 1, "deepslate_tile_wall"), (F + 2, "light_blue_stained_glass"), (F + 3, "deepslate_tile_slab")):
        g.put(C + 7, y, C - 4, name, {"type": "bottom", "waterlogged": "false"} if "slab" in name else None)
    for x in (-1, 1):
        for y in range(F, F + 3):
            log(C - 1 + x, y, C + 8, "stripped_dark_oak_log")
    for x in (-1, 0, 1):
        log(C - 1 + x, F + 3, C + 8, "stripped_dark_oak_log", "x")
    g.put(C - 1, F + 2, C + 8, "bell", {"attachment": "ceiling", "facing": "north", "powered": "false"})
    # lamps round it, and benches
    for i in range(6):
        a = math.pi * 2 * i / 6 + 0.35
        x, z = round(C + math.cos(a) * 9.4), round(C + math.sin(a) * 9.4)
        if g.get(x, F, z) != "air":
            continue
        for y in range(F, F + 3):
            g.put(x, y, z, "spruce_fence" if y > F else "stone_brick_wall")
        lantern(x, F + 3, z, False)
    for x, z, f in ((C - 4, C + 5, "south"), (C - 3, C + 5, "south"), (C + 4, C + 4, "south"), (C + 5, C + 4, "south"), (C - 6, C, "west"), (C - 6, C + 1, "west")):
        stairs(x, F, z, "spruce_stairs", f)


# ---------------------------------------------------------------- the three ways to build a house

def orrish(cx, cz, facing, colour, boards=False):
    """Round, of clay, with turf on it. facing: the way you walk in."""
    dx, dz = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}[facing]
    for x in range(cx - 7, cx + 8):
        for z in range(cz - 7, cz + 8):
            r = math.hypot(x - cx, z - cz)
            if r < 5.6:
                g.put(x, GROUND, z, "oak_planks" if r < 4.4 else "mud_bricks")
            for y in range(F, F + 8):
                if 4.4 <= r < 5.6 and y < F + 3:
                    g.put(x, y, z, "packed_mud" if h(x + y * 3, z, 11) < 0.7 else "mud_bricks")
                elif y >= F + 3:
                    # the roof: a low dome of turf, its eaves out over the wall
                    dome = 6.4 * math.sqrt(max(0.0, 1.0 - ((y - F - 3) / 4.6) ** 2))
                    inner = 5.2 * math.sqrt(max(0.0, 1.0 - ((y - F - 3) / 3.6) ** 2)) if y < F + 6.6 else 0
                    if inner <= r < dome:
                        g.put(x, y, z, "moss_block" if h(x, z + y, 12) < 0.6 else "grass_block", None if h(x, z + y, 12) < 0.6 else {"snowy": "false"})
    for a, b in ((dz, dx), (-dz, -dx)):  # two small round windows
        for s in (0,):
            g.put(cx + round(a * 5), F + 1, cz + round(b * 5), "yellow_stained_glass")
    ox, oz = cx - dx * 5, cz - dz * 5
    for y in range(F, F + 2):
        g.clear(ox, y, oz)
        for s in (-1, 1):
            log(ox + dz * s, y, oz + dx * s, "stripped_oak_log")
    for s in (-1, 0, 1):
        log(ox + dz * s, F + 2, oz + dx * s, "stripped_oak_log", "x" if dz else "z")
        g.clear(ox - dx + dz * s, F + 2, oz - dz + dx * s)
    g.put(ox, GROUND, oz, "mud_bricks")
    lane(ox - dx, oz - dz)
    if not boards:
        door(ox, F, oz, "oak_door", facing)
    # in it: a hearth in the middle, a bed at the back, a shelf
    g.put(cx, GROUND, cz, "cobblestone")
    g.put(cx, F, cz, "campfire", {"facing": "north", "lit": "false" if boards else "true", "signal_fire": "false", "waterlogged": "false"})
    lantern(cx, F + 5, cz) if g.get(cx, F + 6, cz) not in ("air", None) else None
    fx, fz = cx + dx * 2 + dz * 2, cz + dz * 2 + dx * 2
    bed(fx, F, fz, colour, facing)
    g.put(cx - dz * 3, F, cz - dx * 3, "barrel", {"facing": "up", "open": "false"})
    g.put(cx - dz * 3 + dx, F, cz - dx * 3 + dz, "crafting_table")
    g.put(cx - dz * 2 + dx * 3, F, cz - dx * 2 + dz * 3, "potted_fern")
    house("orr", ox, oz, facing, (fx, fz, F), "oak_door" if boards else None)


def veth(cx, cz, facing, colour, boards=False, tall=13):
    """Tall and narrow, dark stone and glass; two rooms, one over the other."""
    dx, dz = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}[facing]
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 3, cz + 4):
            edge, corner = max(abs(x - cx), abs(z - cz)) == 3, abs(x - cx) == 3 and abs(z - cz) == 3
            g.put(x, GROUND, z, "polished_deepslate")
            for y in range(F, F + tall):
                if corner:
                    g.put(x, y, z, "polished_deepslate")
                elif edge:
                    band = (y - F) % 6
                    middle = abs(x - cx) < 2 and abs(z - cz) == 3 or abs(z - cz) < 2 and abs(x - cx) == 3
                    g.put(x, y, z, "deepslate_tiles" if band == 5 else ("light_blue_stained_glass" if (x + z) % 2 else "white_stained_glass") if middle and band in (1, 2, 3) and y > F + 3 else "deepslate_bricks")
                elif y == F + 5:
                    g.put(x, y, z, "spruce_planks")
    # the roof, stepped to a point
    for i in range(5):
        for x in range(cx - 4 + i, cx + 5 - i):
            for z in range(cz - 4 + i, cz + 5 - i):
                e = max(abs(x - cx), abs(z - cz)) == 4 - i
                if not e:
                    continue
                f = "south" if z - cz == -(4 - i) else "north" if z - cz == 4 - i else "east" if x < cx else "west"
                if i == 4:
                    g.put(x, F + tall + i, z, "deepslate_tiles")
                else:
                    stairs(x, F + tall + i, z, "deepslate_tile_stairs", f)
    g.put(cx, F + tall + 5, cz, "lightning_rod", {"facing": "up", "powered": "false", "waterlogged": "false"})
    ox, oz = cx - dx * 3, cz - dz * 3
    for y in range(F, F + 2):
        g.clear(ox, y, oz)
    lane(ox - dx, oz - dz)
    if not boards:
        door(ox, F, oz, "dark_oak_door", facing)
    lantern(ox - dx, F + 3, oz - dz, True, "soul_lantern")
    slab(ox - dx, F + 4, oz - dz, "deepslate_tile_slab", "bottom")
    # a ladder up the back left, books, a bed upstairs
    lx, lz = cx + dx * 2 - dz * 2, cz + dz * 2 - dx * 2
    for y in range(F, F + 6):
        g.put(lx, y, lz, "ladder", {"facing": {"north": "south", "south": "north", "west": "east", "east": "west"}[facing], "waterlogged": "false"})
    for i in (0, 1):
        for y in (F, F + 1, F + 2):
            g.put(cx + dz * 2 + dx * i, y, cz + dx * 2 + dz * i, "bookshelf")
    g.put(cx + dx * 2, F, cz + dz * 2, "lectern", {"facing": {"north": "south", "south": "north", "west": "east", "east": "west"}[facing], "has_book": "false", "powered": "false"})
    lantern(cx, F + 4, cz, True, "soul_lantern")
    lantern(cx, F + tall - 1, cz, True, "soul_lantern")
    for x in range(cx - 2, cx + 3):
        for z in range(cz - 2, cz + 3):
            g.put(x, F + tall, z, "deepslate_tiles")
    fx, fz = cx + dz * 2 + dx * 0, cz + dx * 2 + dz * 0
    bed(fx, F + 6, fz, colour, facing)
    house("veth", ox, oz, facing, (fx, fz, F + 6), "dark_oak_door" if boards else None)


def sarn(cx, cz, facing, colour, boards=False, long=6):
    """A long low house under a hull turned over: it's what they came in. facing: north or south, or west or east."""
    dx, dz = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}[facing]

    def at(a, y, b):
        """a: across, b: along, the way you walk in."""
        return cx + dz * a + dx * b, y, cz + dx * a + dz * b

    side = {"north": ("west", "east"), "south": ("east", "west"), "west": ("south", "north"), "east": ("north", "south")}
    for b in range(-long - 1, long + 2):
        # the hull narrows at both ends
        narrow = max(0, abs(b) - long + 2)
        w = 4 - narrow
        inside = abs(b) < long
        for a in range(-w, w + 1):
            x, _, z = at(a, 0, b)
            if abs(b) <= long:
                g.put(x, GROUND, z, "spruce_planks")
            # ribs of the hull: from the ground straight, then curving in to the keel
            for y in range(0, 7):
                wide = w * math.sqrt(max(0.0, 1.0 - (max(0, y - 1) / 5.6) ** 2)) + 0.35
                shell = abs(a) <= wide and (abs(a) > wide - 1.05 or y >= 5 and abs(a) <= wide)
                end = abs(b) >= long and abs(a) <= wide
                if shell or end:
                    if abs(b) % 3 == 0 and shell:
                        log(x, F + y, z, "dark_oak_log")
                    else:
                        g.put(x, F + y, z, "spruce_planks" if y % 3 else "dark_oak_planks")
    for b in range(-long - 2, long + 3):
        x, y, z = at(0, F + 6, b)
        log(x, y, z, "stripped_dark_oak_log", "z" if dz else "x")
    # a door in the near end, windows down the sides
    ox, _, oz = at(0, 0, -long)
    for b in (-long - 1, -long):
        for y in (F, F + 1):
            x, _, z = at(0, 0, b)
            g.clear(x, y, z)
            for s in (-1, 1):
                xx, _, zz = at(s, 0, b)
                log(xx, y, zz, "stripped_dark_oak_log")
    if not boards:
        door(ox, F, oz, "spruce_door", facing)
    x, _, z = at(0, 0, -long - 2)
    lane(x, z)
    x, y, z = at(0, F + 5, -long - 2)
    lantern(x, y, z)
    for b in (-2, 2):
        for s in (-1, 1):
            for w in (4, 3):
                x, y, z = at(s * w, F + 1, b)
                if g.get(x, y, z) not in ("air", None):
                    g.put(x, y, z, "orange_stained_glass")
                    break
    for b in (-3, 0, 3):
        x, y, z = at(0, F + 4, b)
        lantern(x, y, z)
    fx, _, fz = at(-2, 0, 2)
    bed(fx, F, fz, colour, facing)
    x, _, z = at(2, 0, 3)
    g.put(x, F, z, "barrel", {"facing": "up", "open": "false"})
    x, _, z = at(2, 0, 2)
    g.put(x, F, z, "barrel", {"facing": "up", "open": "false"})
    g.put(x, F + 1, z, "blue_candle", {"candles": "3", "lit": "true", "waterlogged": "false"})
    x, _, z = at(2, 0, -1)
    g.put(x, F, z, "loom", {"facing": facing})
    house("sarn", ox, oz, facing, (fx, fz, F), "spruce_door" if boards else None)


# ---------------------------------------------------------------- what they share

def smithy(cx, cz):
    """Open to the square: the Orrish built the forge, the Sarn the roof, and the Veth say it's drawn wrong."""
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 3, cz + 4):
            g.put(x, GROUND, z, "cobblestone" if h(x, z, 14) < 0.6 else "stone_bricks")
            if z == cz - 3 or x == cx + 4:
                for y in range(F, F + 4):
                    g.put(x, y, z, "mud_bricks" if y < F + 2 else "packed_mud")
    for x in (cx - 4, cx + 4):
        for z in (cz + 3, cz - 3):
            for y in range(F, F + 4):
                log(x, y, z, "stripped_dark_oak_log")
    for z in range(cz - 4, cz + 5):
        for x in range(cx - 5, cx + 6):
            rise = min(3, 5 - abs(x - cx)) if abs(x - cx) < 5 else 0
            y = F + 4 + (5 - abs(x - cx)) // 2
            slab(x, y, z, "spruce_slab", "top" if (5 - abs(x - cx)) % 2 else "bottom")
            if abs(x - cx) == 0:
                g.put(x, y, z, "spruce_planks")
            if z in (cz - 3, cz + 3) and abs(x - cx) < 4:
                for yy in range(F + 4, y):
                    g.put(x, yy, z, "spruce_planks")
    # the forge
    for x in range(cx + 1, cx + 4):
        for z in (cz - 2, cz - 1):
            g.put(x, F, z, "bricks")
    g.put(cx + 2, F, cz - 2, "lava_cauldron")
    g.put(cx + 1, F, cz - 1, "blast_furnace", {"facing": "south", "lit": "true"})
    for y in range(F + 1, H - 18):
        if y > F + 2:
            g.put(cx + 3, y, cz - 2, "bricks")
    g.put(cx - 1, F, cz, "anvil", {"facing": "north"})
    g.put(cx - 3, F, cz - 2, "smithing_table")
    g.put(cx - 2, F, cz - 2, "grindstone", {"face": "floor", "facing": "south"})
    g.put(cx - 3, F, cz + 1, "water_cauldron", {"level": "3"})
    lantern(cx - 1, F + 5, cz)
    spot("smith", cx, cz - 1, yaw=0)


def stall(cx, cz):
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 2, cz + 3):
            g.put(x, F + 4 - (1 if abs(z - cz) == 2 else 0), z, "orange_wool" if (x - cx) % 2 else "white_wool")
            if abs(x - cx) == 3 and abs(z - cz) == 2:
                for y in range(F, F + 3):
                    g.put(x, y, z, "dark_oak_fence")
    for x in range(cx - 2, cx + 3):
        g.put(x, F, cz - 1, "barrel", {"facing": "up", "open": "false"})
    g.put(cx - 2, F + 1, cz - 1, "potted_cornflower")
    g.put(cx + 1, F + 1, cz - 1, "white_candle", {"candles": "4", "lit": "true", "waterlogged": "false"})
    g.put(cx + 2, F, cz + 1, "chest", {"facing": "north", "type": "single", "waterlogged": "false"})
    spot("trader", cx, cz, yaw=180)


def reading_house(cx, cz):
    """The Veth's: a round hall with a dome of glass, and the long glass they watch the dark with."""
    for x in range(cx - 7, cx + 8):
        for z in range(cz - 7, cz + 8):
            r = math.hypot(x - cx, z - cz)
            if r < 6.6:
                g.put(x, GROUND, z, "polished_deepslate" if (x + z) % 2 else "deepslate_tiles")
            for y in range(F, F + 12):
                if y < F + 5:
                    if 5.5 <= r < 6.6:
                        g.put(x, y, z, "deepslate_bricks" if y != F + 4 else "deepslate_tiles")
                    continue
                t = (y - F - 5) / 6.2
                out, inn = 6.6 * math.sqrt(max(0, 1 - t * t)), 5.5 * math.sqrt(max(0, 1 - (t * 1.12) ** 2)) if t * 1.12 < 1 else 0
                if inn <= r < out:
                    rib = min(abs(x - cx), abs(z - cz)) == 0
                    g.put(x, y, z, "deepslate_tiles" if rib or y == F + 5 else "light_blue_stained_glass")
    for y in range(F, F + 3):
        for i in (-1, 0, 1):
            if y < F + 2 and i == 0:
                g.clear(cx - 6, y, cz)
            else:
                g.put(cx - 6, y, cz + i, "polished_deepslate")
    door(cx - 6, F, cz, "dark_oak_door", "east")
    lane(cx - 7, cz)
    lane(cx - 8, cz)
    # the glass, on its stand, looking up through the dome
    for y in range(F, F + 3):
        g.put(cx, y, cz, "deepslate_tile_wall" if y else "polished_deepslate")
    for i in range(5):
        g.put(cx + i - 1, F + 3 + i, cz, "waxed_copper_block" if i < 4 else "light_blue_stained_glass")
        if i < 4:
            g.put(cx + i - 1, F + 4 + i, cz, "waxed_cut_copper_slab", {"type": "bottom", "waterlogged": "false"})
    for i in range(12):
        a = i * math.pi / 6 + 0.26
        x, z = round(cx + math.cos(a) * 4.7), round(cz + math.sin(a) * 4.7)
        if g.get(x, F, z) == "air" and x > cx - 4:
            g.put(x, F, z, "bookshelf")
            g.put(x, F + 1, z, "bookshelf")
            if i % 3 == 0:
                lantern(x, F + 2, z, False, "soul_lantern")
    g.put(cx - 2, F, cz + 2, "lectern", {"facing": "west", "has_book": "false", "powered": "false"})
    spot("reader", cx - 2, cz - 1, yaw=90)


def gardens():
    for x0, z0, w, d, crop in ((23, 23, 7, 5, "carrots"), (30, 74, 6, 5, "wheat"), (20, 40, 5, 4, "potatoes")):
        for x in range(x0, x0 + w):
            for z in range(z0, z0 + d):
                if g.get(x, F, z) != "air" or g.get(x, GROUND, z) != "grass_block":
                    continue
                if x == x0 + w // 2:
                    g.put(x, GROUND, z, "water", {"level": "0"})
                else:
                    g.put(x, GROUND, z, "farmland", {"moisture": "7"})
                    g.put(x, F, z, crop, {"age": str(4 + int(h(x, z, 15) * 4))})
    # wild things, in the grass that's left, and a few trees
    for x in range(SIZE):
        for z in range(SIZE):
            if math.hypot(x - C, z - C) < WALL - 2 and g.get(x, GROUND, z) == "grass_block" and g.get(x, F, z) == "air":
                r = h(x, z, 16)
                if r < 0.16:
                    g.put(x, F, z, "short_grass" if r < 0.12 else "fern" if r < 0.145 else "orange_tulip")
    for x, z in ((36, 63), (66, 34), (27, 33), (70, 63), (40, 31)):
        if any(g.get(x + a, F, z + b) not in ("air", "short_grass", "fern", "orange_tulip") for a in range(-1, 2) for b in range(-1, 2)):
            continue
        for y in range(5):
            log(x, F + y, z, "dark_oak_log")
        for a in range(-3, 4):
            for b in range(-3, 4):
                for y in range(3, 7):
                    if math.sqrt(a * a + b * b + (y - 4.6) ** 2 * 1.8) < 3.1 and g.get(x + a, F + y, z + b) == "air":
                        g.put(x + a, F + y, z + b, "dark_oak_leaves", {"distance": "2", "persistent": "true", "waterlogged": "false"})


def throwers():
    """The three lights they throw at a falling world: one to each people, of copper out of the Works, leaning up over the wall."""
    for n, want in enumerate((205, 340, 128)):
        for turn in range(0, 90, 4):
            done = False
            for sign in (1, -1):
                a = math.radians(want + turn * sign)
                x, z = round(C + math.cos(a) * 35), round(C + math.sin(a) * 35)
                if all(g.get(x + i, y, z + j) == "air" for i in range(-3, 4) for j in range(-3, 4) for y in (F, F + 3)) and all(
                        g.get(x + i, GROUND, z + j) == "grass_block" for i in range(-2, 3) for j in range(-2, 3)):
                    thrower(x, z, ("mud_bricks", "polished_deepslate", "stripped_dark_oak_log")[n])
                    spot("thrower", x - round(math.cos(a) * 3), z - round(math.sin(a) * 3))
                    places.setdefault("throwers", []).append([x - C, 6, z - C])
                    done = True
                    break
            if done:
                break


def thrower(x, z, foot):
    for i in range(-2, 3):
        for j in range(-2, 3):
            if abs(i) + abs(j) < 4:
                g.put(x + i, GROUND, z + j, "stone_bricks")
            if max(abs(i), abs(j)) < 2:
                g.put(x + i, F, z + j, foot, {"axis": "y"} if "log" in foot else None)
    for y in range(F + 1, F + 6):
        for i in range(-1, 2):
            for j in range(-1, 2):
                if y == F + 1 or abs(i) + abs(j) == 1:
                    g.put(x + i, y, z + j, "waxed_cut_copper" if y in (F + 1, F + 5) else "waxed_copper_block")
        g.put(x, y, z, "waxed_copper_block" if y < F + 3 else "ochre_froglight", {"axis": "y"} if y >= F + 3 else None)
    g.put(x + 1, F + 1, z - 2, "lever", {"face": "wall", "facing": "north", "powered": "false"})


def lamps():
    for i in range(18):
        a = i * math.pi / 9 + 0.12
        x, z = round(C + math.cos(a) * 24.4), round(C + math.sin(a) * 24.4)
        if g.get(x, F, z) == "air" and g.get(x, F + 3, z) == "air" and g.get(x, GROUND, z) == "grass_block":
            for y in range(F, F + 3):
                g.put(x, y, z, "spruce_fence")
            lantern(x, F + 3, z, False)


def town():
    ground()
    wall()
    square()
    orrish(33, 37, "west", "brown")
    orrish(40, 20, "north", "green")
    orrish(20, 32, "west", "orange", boards=True)
    orrish(55, 24, "north", "yellow")
    veth(66, 43, "east", "light_blue")
    veth(76, 44, "east", "white", tall=13)
    veth(63, 58, "east", "cyan", boards=True)
    reading_house(77, 60)
    sarn(37, 77, "south", "blue")
    sarn(59, 76, "south", "purple")
    sarn(25, 58, "west", "red", boards=True)
    smithy(48, 34)
    stall(38, 53)
    throwers()
    gardens()
    lamps()
    # who else is about, and where they'd stand
    spot("keeper", C + 3, C + 4, yaw=0)
    spot("between", C - 4, C + 2, yaw=0)
    assert g.get(C - 4, F, C + 2) == "air" and g.get(C - 4, F + 1, C + 2) == "air"
    for x, z in ((C - 5, C - 3), (C + 5, C - 6), (C + 6, C + 2), (C - 3, C + 7), (30, 48), (62, 48), (48, 62), (34, 30), (70, 50), (44, 66), (C + 1, C - 7), (56, 62)):
        if g.get(x, F, z) in ("air", "short_grass", "fern", "orange_tulip"):
            spot("folk", x, z)


def shapes():
    """The shapes fences, walls and panes take from what's beside them (the template says them outright, so the chunk needn't work them out)."""
    solid = lambda n: n and n not in ("air", "water", "lantern", "soul_lantern", "short_grass", "fern", "orange_tulip", "moss_carpet") and not any(
        k in n for k in ("slab", "stairs", "door", "bed", "candle", "potted", "carrots", "potatoes", "wheat", "chain", "ladder", "campfire", "cauldron", "lectern", "anvil", "bell", "rod", "leaves", "grindstone"))
    for (x, y, z), (name, props, data) in list(g.b.items()):
        n = name.split(":")[1]
        way = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
        if n.endswith("_fence"):
            p = {d: "true" if solid(g.get(x + a, y, z + b)) and not (g.get(x + a, y, z + b) or "").endswith("_wall") else "false" for d, (a, b) in way.items()}
            g.put(x, y, z, name, p | {"waterlogged": "false"})
        elif n.endswith("_wall"):
            p = {d: "low" if solid(g.get(x + a, y, z + b)) and not (g.get(x + a, y, z + b) or "").endswith("_fence") else "none" for d, (a, b) in way.items()}
            g.put(x, y, z, name, p | {"up": "true", "waterlogged": "false"})


def bare():
    """Only what the land hasn't already: farshore/ShoreLand leaves the town's ground flat, grassed and empty."""
    for at, (name, _, _) in list(g.b.items()):
        if name == "minecraft:air" or name == "minecraft:grass_block" and at[1] == GROUND or at[1] < GROUND and name in ("minecraft:dirt", "minecraft:stone"):
            del g.b[at]


def main():
    town()
    shapes()
    bare()
    path = os.path.join(DATA, "structure", "far_shore", "lastlight.nbt")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    ss.nbt.save(path, ss.template(g))
    path = os.path.join(DATA, "far_shore", "lastlight.json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    places.update({"middle": C, "ground": F})
    with open(path, "w", encoding="utf8", newline="\n") as f:
        json.dump(places, f, indent="\t")
        f.write("\n")
    print(len(g.b), "blocks,", len({v[0] for v in g.b.values()}), "kinds,", len(places["houses"]), "houses,", len(places["spots"]), "spots")
    if len(sys.argv) > 1:
        ss.COL.update({"packed_mud": (142, 106, 79), "mud_bricks": (137, 103, 79), "mud_brick_wall": (137, 103, 79), "mud_brick_slab": (137, 103, 79), "deepslate_bricks": (70, 70, 74), "deepslate_tiles": (54, 54, 58),
                       "polished_deepslate": (76, 76, 80), "deepslate_tile_stairs": (54, 54, 58), "deepslate_tile_wall": (54, 54, 58), "deepslate_tile_slab": (54, 54, 58), "dark_oak_planks": (67, 43, 20),
                       "dark_oak_log": (60, 46, 26), "stripped_dark_oak_log": (97, 76, 49), "dark_oak_stairs": (67, 43, 20), "dark_oak_slab": (67, 43, 20), "dark_oak_fence": (67, 43, 20), "spruce_planks": (115, 85, 49),
                       "spruce_slab": (115, 85, 49), "light_blue_stained_glass": (120, 180, 230), "gray_stained_glass": (90, 90, 96), "orange_stained_glass": (230, 150, 60), "yellow_stained_glass": (235, 220, 90),
                       "moss_block": (89, 110, 45), "moss_carpet": (89, 110, 45), "orange_wool": (240, 118, 20), "white_wool": (234, 236, 236), "dirt_path": (148, 121, 65), "lava_cauldron": (230, 110, 30),
                       "bricks": (150, 97, 83), "tinted_glass": (44, 39, 46), "soul_lantern": (110, 220, 225), "bell": (250, 210, 60), "waxed_copper_block": (192, 107, 80), "waxed_cut_copper_slab": (192, 107, 80),
                       "stripped_oak_log": (177, 144, 86), "farmland": (82, 48, 28), "carrots": (70, 130, 40), "potatoes": (80, 140, 50), "wheat": (200, 180, 80), "andesite": (136, 136, 137), "polished_andesite": (132, 135, 134),
                       "blast_furnace": (80, 80, 84), "anvil": (68, 68, 68), "lightning_rod": (200, 120, 90), "smithing_table": (60, 60, 75), "loom": (150, 120, 90), "ochre_froglight": (250, 245, 200), "waxed_cut_copper": (192, 107, 80), "orange_tulip": (90, 145, 60), "stone_brick_wall": (120, 120, 120), "crafting_table": (145, 105, 60)})
        ss.picture(g, os.path.join(sys.argv[1], "town.png"), "Lastlight", GROUND, 10)
        for at in list(g.b):
            if at[1] >= F + 3:
                g.clear(*at)
        ss.picture(g, os.path.join(sys.argv[1], "rooms.png"), "Lastlight, cut at head height", GROUND, 10)


if __name__ == "__main__":
    main()

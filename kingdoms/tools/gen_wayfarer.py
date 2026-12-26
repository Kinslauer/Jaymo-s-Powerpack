"""Writes the Tinkerer's Wayfarer, block by block (`sailing/StarDesigns`): a hold with bunks and escape hatches, a cabin with the
star engine and a galley, a glass bridge, three star guns and two big engines. Our own design, drawn here.
x runs across, y up from her keel, z along her with her bow at +z.
Run from kingdoms/: python3 -I tools/gen_wayfarer.py [preview.png]"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "data", "jaymoskingdoms", "star_ships", "wayfarer.json")

COPPER, DARK, WHITE, YELLOW = "waxed_cut_copper", "polished_deepslate", "quartz_block", "yellow_terracotta"
PLANK, GLASS, GRATE, LIGHT = "oak_planks", "light_blue_stained_glass", "waxed_copper_grate", "ochre_froglight[axis=y]"
STERN, BOW, DECK = -12, 16, 4
cells = {}


def put(x, y, z, what):
    cells[(x, y, z)] = what


def fill(x0, x1, y0, y1, z0, z1, what):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                put(x, y, z, what)


def clear(x, y, z):
    cells.pop((x, y, z), None)


def beam(z):
    """Half her beam at row z."""
    return 4 if z <= 8 else 3 if z <= 11 else 2 if z <= 13 else 1 if z <= 15 else 0


def inside(x, z):
    return STERN <= z <= BOW and abs(x) <= beam(z)


def edge(x, z):
    return any(not inside(x + dx, z + dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1))


def hull():
    fill(-1, 1, 0, 0, -9, 10, DARK)
    for z in range(STERN, BOW + 1):
        for x in range(-beam(z), beam(z) + 1):
            rim = edge(x, z)
            if z < 14:
                put(x, 1, z, DARK if not rim else COPPER)
            if rim:
                put(x, 2, z, COPPER)
                put(x, 3, z, COPPER)
            put(x, DECK, z, YELLOW if rim else PLANK)
    fill(-1, 1, 2, 3, 13, 14, COPPER)
    for z in (-2, 5, 8):
        for s in (-1, 1):
            put(s * beam(z), 3, z, GLASS)
    # lights let into the deck, over the hold
    for z in (-9, -2, 3, 11):
        put(0, DECK, z, LIGHT)
    # down to the hold
    for y in (2, 3, DECK):
        put(3, y, 5, "ladder[facing=west]")


def hold():
    for s, colour in ((-1, "red"), (1, "cyan")):
        put(3 * s, 2, -7, colour + "_bed[facing=north,part=head]")
        put(3 * s, 2, -6, colour + "_bed[facing=north,part=foot]")
        put(3 * s, 2, -5, "chest[facing=%s]" % ("east" if s < 0 else "west"))
        for z in (0, 2):
            put(4 * s, 2, z, "jaymoskingdoms:escape_hatch[facing=%s,spent=false]" % ("east" if s < 0 else "west"))
            put(4 * s, 3, z, YELLOW)
    for x, y, z in ((-3, 2, 5), (-3, 2, 6), (-3, 3, 6), (-3, 2, 7), (2, 2, 8), (-2, 2, 8), (1, 2, 11), (0, 2, 11), (-1, 2, 11), (0, 3, 11)):
        put(x, y, z, "barrel[facing=up]")
    # under the engine: her tanks
    for x in (-2, -1, 1, 2):
        fill(x, x, 2, 3, -11, -9, GRATE if abs(x) == 2 else "waxed_copper_block")


def cabin():
    for z in range(-11, -3):
        for x in range(-3, 4):
            wall = abs(x) == 3 or z in (-11, -4)
            for y in (5, 6, 7):
                if wall:
                    put(x, y, z, WHITE if y != 5 or abs(x) != 3 else COPPER)
            put(x, 8, z, COPPER if abs(x) == 3 or z in (-11, -4) else WHITE)
    for z in (-9, -7):
        for s in (-1, 1):
            put(3 * s, 6, z, GLASS)
    # (an open way in: a door can't be worked while she flies)
    clear(0, 5, -4)
    clear(0, 6, -4)
    put(-1, 6, -4, GLASS)
    put(1, 6, -4, GLASS)
    put(0, 5, -9, "jaymoskingdoms:star_engine[facing=south,fuel=0]")
    for s in (-1, 1):
        fill(s, s, 5, 7, -10, -10, GRATE)
        put(2 * s, 5, -9, "waxed_copper_block")
    put(0, 5, -10, "waxed_copper_block")
    # the galley
    put(-2, 5, -5, "furnace[facing=east]")
    put(-2, 5, -6, "smoker[facing=east]")
    put(2, 5, -5, "crafting_table")
    put(2, 5, -6, "barrel[facing=up]")
    put(2, 5, -7, "chest[facing=west]")
    put(0, 8, -6, LIGHT)
    # on the roof: a low turtleback, and her fin
    fill(-2, 2, 9, 9, -11, -6, "smooth_quartz_slab[type=bottom]")
    fill(0, 0, 9, 11, -12, -9, WHITE)
    fill(0, 0, 12, 12, -13, -10, YELLOW)
    clear(0, 9, -12)


def bridge():
    fill(-2, 2, 5, 5, 6, 10, WHITE)
    for z in range(6, 11):
        for x in range(-2, 3):
            if abs(x) == 2 or z in (6, 10):
                post = abs(x) == 2 and z in (6, 10)
                for y in (6, 7):
                    put(x, y, z, COPPER if post else GLASS)
            put(x, 8, z, COPPER if abs(x) == 2 or z in (6, 10) else GLASS)
    clear(0, 6, 6)
    clear(0, 7, 6)
    put(0, 5, 5, "quartz_stairs[facing=south,half=bottom]")
    put(0, 6, 9, "jaymoskingdoms:ship_helm[facing=south]")


def guns():
    for s in (-1, 1):
        put(4 * s, 5, 1, "jaymoskingdoms:star_gun[facing=%s]" % ("west" if s < 0 else "east"))
    put(0, 5, 13, "jaymoskingdoms:star_gun[facing=south]")


def engines():
    for s in (-1, 1):
        a, b = sorted((5 * s, 7 * s))
        fill(a, b, 1, 3, -11, -5, WHITE)
        fill(a, b, 1, 3, -9, -9, YELLOW)
        fill(a, b, 1, 3, -4, -4, COPPER)
        put(6 * s, 2, -4, GRATE)
        fill(6 * s, 6 * s, 2, 2, -3, -3, "lightning_rod[facing=south]")
        fill(a, b, 1, 3, -12, -12, DARK)
        for x, y in ((6, 2), (5, 2), (7, 2), (6, 1), (6, 3)):
            put(x * s, y, -13, "jaymoskingdoms:star_bell[facing=north]")


def rails():
    rail = [(x, z) for z in range(-3, BOW + 1) for x in range(-beam(z), beam(z) + 1) if edge(x, z) and z != STERN and (x, 5, z) not in cells]
    solid = {(x, z) for (x, y, z), w in cells.items() if y == 5 and "star_gun" not in w}
    for x, z in rail:
        sides = [n for n, (dx, dz) in {"east": (1, 0), "north": (0, -1), "south": (0, 1), "west": (-1, 0)}.items() if (x + dx, z + dz) in solid or (x + dx, z + dz) in rail]
        put(x, 5, z, "iron_bars[%s]" % ",".join(f"{n}=true" for n in sides) if sides else "iron_bars")


def full(state):
    return state if ":" in state else "minecraft:" + state


def write():
    palette, rows = {}, []
    for (x, y, z), what in sorted(cells.items(), key=lambda c: (c[0][1], c[0][2], c[0][0])):
        k = palette.setdefault(full(what), len(palette))
        rows.append((x, y, z, k))
    # runs along x of the same block: x, y, z, how many, which
    runs = []
    for x, y, z, k in rows:
        last = runs[-1] if runs else None
        if last and last[1] == y and last[2] == z and last[4] == k and last[0] + last[3] == x:
            last[3] += 1
        else:
            runs.append([x, y, z, 1, k])
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", newline="\n") as f:
        f.write('{\n "palette": ' + json.dumps(list(palette)) + ',\n "runs": [\n')
        f.write(",\n".join("  " + ",".join(str(n) for n in r) for r in runs))
        f.write("\n ]\n}\n")
    print(len(cells), "blocks,", len(runs), "runs,", len(palette), "kinds")


def preview(path):
    from PIL import Image, ImageDraw
    tint = {"cut_copper": (190, 106, 74), "copper_block": (200, 116, 84), "grate": (150, 80, 56), "deepslate": (74, 75, 84), "quartz": (232, 226, 216), "yellow": (207, 176, 60),
            "planks": (169, 131, 87), "glass": (127, 180, 230), "froglight": (255, 236, 160), "gun": (110, 114, 130), "bell": (90, 60, 50), "helm": (120, 80, 40), "engine": (255, 200, 90),
            "bars": (120, 122, 130), "hatch": (150, 200, 160), "barrel": (120, 86, 50), "red_bed": (180, 50, 40), "cyan": (40, 140, 150)}
    img = Image.new("RGB", (1300, 1500), (21, 14, 24))
    d = ImageDraw.Draw(img)

    def draw(cx, cy, s, flipz, cut=99):
        def at(x, y, z):
            z = -z if flipz else z
            x = -x if flipz else x
            return cx + (x - z) * s * 0.87, cy + (x + z) * s * 0.5 - y * s
        for (x, y, z) in sorted((c for c in cells if c[1] <= cut), key=lambda c: ((c[0] + c[2]) * (-1 if flipz else 1), c[1])):
            w = cells[(x, y, z)]
            c = next((v for k, v in tint.items() if k in w), (140, 140, 140))
            e = -1 if flipz else 1
            p = lambda a, b, g: at(x + a * e, y + b, z + g * e)
            sh = lambda m: tuple(int(v * m) for v in c)
            d.polygon([p(0, 1, 0), p(1, 1, 0), p(1, 1, 1), p(0, 1, 1)], fill=c, outline=sh(.8))
            d.polygon([p(1, 0, 0), p(1, 1, 0), p(1, 1, 1), p(1, 0, 1)], fill=sh(.62), outline=sh(.5))
            d.polygon([p(0, 0, 1), p(1, 0, 1), p(1, 1, 1), p(0, 1, 1)], fill=sh(.8), outline=sh(.65))
    draw(660, 260, 17, False)
    draw(660, 760, 17, True)
    draw(660, 1230, 17, False, 3)
    img.save(path)


hull()
hold()
cabin()
bridge()
guns()
engines()
rails()
write()
if len(sys.argv) > 1:
    preview(sys.argv[1])

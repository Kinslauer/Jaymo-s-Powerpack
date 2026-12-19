"""Cut a build out of an extracted map area into Lost Cities pieces for the Maw's ruins (Powers' MawCities).

Lost Cities can't place structure files: its buildings are 16x16 parts, six blocks high a floor, written as rows of
characters with a palette. This turns the build into one Lost Cities multibuilding of `dimx` x `dimz` chunks, each chunk
a building of `floors` + 1 floors (the last one its top), every part with its own palette.

What it keeps, as cut.py does: the build's own grounds (the columns of the box where anything stands above the land
(`rise`), its road (`road`) not counted, widened by `margin`, the biggest piece of it alone). Outside them only the
ground slice is written, as the Maw's dirt. The first slice (`ground`) is the street's height: Lost Cities sets a
building's ground floor level with its streets.

What it changes, so the build stands wrecked and emptied in the Maw (dry, bare and scorched):
- desert sand is the Maw's coarse dirt, water and green things are gone (dead bushes stay),
- most glass is broken out, much of the cloth (wool, carpet) has rotted, banners and every light are gone,
- 1.20 ids that 26.3 renamed (chain) get their new names,
- block entities (sign words, container contents) and the map's entities are not carried: chests stand empty.
Lost Cities ruins it further in the game (broken off at a random height, rubble round it).

Usage, from this folder:
    python3 lc_parts.py roadside_station.json
"""
import json
import os
import random
import re
import sys

import numpy as np
from scipy import ndimage

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "src", "main", "resources", "data", "jaymospowers", "lostcities")
FLOOR = 6

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void"}
RENAMED = {"minecraft:chain": "minecraft:iron_chain"}
GROUND = "minecraft:coarse_dirt"
TO_GROUND = re.compile(r"^minecraft:(sand|red_sand|suspicious_sand|grass_block|dirt_path|moss_block|podzol|mycelium)$")
GONE = re.compile(r"^minecraft:(water|lava|bubble_column|.*leaves|.*sapling|short_grass|tall_grass|fern|large_fern|"
                  r"seagrass|tall_seagrass|kelp|kelp_plant|vine|cave_vines.*|glow_lichen|moss_carpet|cactus|sugar_cane|"
                  r"lily_pad|.*tulip|dandelion|poppy|blue_orchid|allium|azure_bluet|oxeye_daisy|cornflower|"
                  r"lily_of_the_valley|sunflower|lilac|rose_bush|peony|.*_mushroom|wheat|carrots|potatoes|beetroots|"
                  r"sweet_berry_bush|azalea|flowering_azalea|pink_petals|leaf_litter|bush|firefly_bush|"
                  r"torch|wall_torch|soul_torch|soul_wall_torch|redstone_torch|redstone_wall_torch|lantern|"
                  r"soul_lantern|.*candle|campfire|soul_campfire|sea_lantern|glowstone|shroomlight|froglight.*|"
                  r"end_rod|light|.*_banner|flower_pot|potted_.*|cobweb)$")
BROKEN = re.compile(r"glass")
ROTTED = re.compile(r"_(wool|carpet)$")
ROAD = re.compile(r"^minecraft:(light_gray_concrete|brown_concrete_powder|light_gray_concrete_powder|"
                  r"gray_concrete_powder)$")
# what Lost Cities draws as air, and characters for the parts' own palettes (well clear of the shared ones)
SPACE = " "
FIRST_CHAR = 0x4E00


def main(path):
    cfg = json.load(open(path))
    arr = np.load(cfg["area"] + ".npy")
    states = json.load(open(cfg["area"] + ".states.json"))
    x0, y0, z0 = cfg["origin"]
    bx, bz = cfg["box_min"]
    dimx, dimz, floors = cfg["dimx"], cfg["dimz"], cfg["floors"]
    ground = cfg["ground"]
    height = (floors + 1) * FLOOR
    sub = arr[ground - y0:ground - y0 + height, bz - z0:bz - z0 + 16 * dimz, bx - x0:bx - x0 + 16 * dimx]
    assert sub.shape == (height, 16 * dimz, 16 * dimx), sub.shape
    names = [s.split("[")[0] for s in states]
    air = np.array([n in AIR for n in names])
    road = np.array([bool(ROAD.match(n)) for n in names])

    # the build's grounds: whatever rises over the land (its road aside), widened, the biggest piece of it
    rise = cfg["rise"] - ground
    stands = (~air[sub[rise:]] & ~road[sub[rise:]]).any(axis=0)
    grounds = ndimage.binary_dilation(stands, iterations=cfg.get("margin", 2))
    lab, n = ndimage.label(ndimage.binary_closing(grounds, iterations=3) | grounds)
    if n > 1:
        big = 1 + int(np.argmax(ndimage.sum(np.ones_like(lab), lab, range(1, n + 1))))
        grounds &= lab == big

    # the map's own packing under its sand (`fill`) is ground too
    fill = set(cfg.get("fill", []))
    rng = random.Random(cfg.get("seed", 1))
    out = np.empty(sub.shape, dtype=object)
    kept = 0
    for y in range(height):
        for z in range(sub.shape[1]):
            for x in range(sub.shape[2]):
                if not grounds[z, x]:
                    out[y, z, x] = GROUND if y == 0 else None
                    continue
                state = states[sub[y, z, x]]
                out[y, z, x] = GROUND if state.split("[")[0] in fill else wreck(state, rng, y == 0)
                kept += out[y, z, x] is not None
    name = cfg["name"]
    rows = []
    for cx in range(dimx):
        column = []
        for cz in range(dimz):
            building = f"{name}{cx}{cz}"
            column.append(f"jaymospowers:maw/roadside/{building}")
            parts = []
            for f in range(floors + 1):
                part = f"{building}_{f}"
                write_part(part, out[f * FLOOR:(f + 1) * FLOOR, cz * 16:(cz + 1) * 16, cx * 16:(cx + 1) * 16])
                ref = {"part": f"jaymospowers:maw/roadside/{part}"}
                if f == floors:
                    ref = {"top": True, **ref}
                else:
                    ref = {"floor": f, "top": False, **ref}
                parts.append(ref)
            write(os.path.join("buildings", "maw", "roadside", building + ".json"), {
                "filler": "#", "rubble": "}", "allowDoors": False, "allowFillers": False,
                "minfloors": floors, "maxfloors": floors, "maxcellars": 0, "parts": parts})
        rows.append(column)
    write(os.path.join("multibuildings", "maw", "roadside", name + ".json"), {"dimx": dimx, "dimz": dimz, "buildings": rows})
    print(name, "kept", kept, "blocks over", int(grounds.sum()), "columns")
    if "district" in cfg:
        district(cfg["district"])


def district(d):
    """The district the build stands in: a city style made like one of the Maw's own (`like`), with its own choice of
    buildings, drawn among the Maw's other districts at `factor` (re-run this after tools/pomkot_maw_port.py, which
    writes the Maw's world style afresh)."""
    style = json.load(open(os.path.join(OUT, "citystyles", "maw", d["like"] + ".json"), encoding="utf-8"))
    style["selectors"]["buildings"] = d["buildings"]
    style["selectors"]["multibuildings"] = d["multibuildings"]
    write(os.path.join("citystyles", "maw", d["name"] + ".json"), style, indent=2)
    path = os.path.join(OUT, "worldstyles", "maw.json")
    world = json.load(open(path, encoding="utf-8"))
    ref = "jaymospowers:maw/" + d["name"]
    styles = [c for c in world["citystyles"] if c["citystyle"] != ref]
    # beside the Maw's standard town, ahead of its rarer kinds
    at = next(i + 1 for i, c in enumerate(styles) if c["citystyle"] == "jaymospowers:maw/standard")
    styles.insert(at, {"citystyle": ref, "factor": d["factor"]})
    world["citystyles"] = styles
    write(os.path.join("worldstyles", "maw.json"), world, indent=2)


def wreck(state, rng, floor):
    name = state.split("[")[0]
    if name in AIR:
        return None
    if name in RENAMED:
        state = RENAMED[name] + state[len(name):]
        name = RENAMED[name]
    if TO_GROUND.match(name):
        return GROUND
    if GONE.match(name):
        return GROUND if floor else None
    if BROKEN.search(name) and rng.random() < 0.65:
        return None
    if ROTTED.search(name) and rng.random() < 0.5:
        return None
    # waterlogged blocks dry out
    return state.replace("waterlogged=true", "waterlogged=false")


def write_part(part, blocks):
    chars = {}
    slices = []
    for y in range(blocks.shape[0]):
        rows = []
        for z in range(16):
            row = []
            for x in range(16):
                state = blocks[y, z, x]
                if state is None:
                    row.append(SPACE)
                else:
                    if state not in chars:
                        chars[state] = chr(FIRST_CHAR + len(chars))
                    row.append(chars[state])
            rows.append("".join(row))
        slices.append(rows)
    write(os.path.join("parts", "maw", "roadside", part + ".json"), {
        "xsize": 16, "zsize": 16,
        "palette": {"palette": [{"char": c, "block": s} for s, c in chars.items()]},
        "slices": slices})


def write(rel, data, indent=1):
    path = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, ensure_ascii=False, indent=indent)
        f.write("\n")


if __name__ == "__main__":
    main(sys.argv[1])

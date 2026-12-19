"""Cut the Frostborn den (Powers' FrostDens) out of PaleoTech's Fortress map: only the rooms under its crystal dome, made
over as a plain cave in ice.

The map's hall stands inside a dome of crystal (glass, warped wood, wool and concrete) built over its hill. This keeps
the hall's room (its air), its floors, stairs, lights, shelves, chests, beds and workbenches, and turns everything else in
the box into the ice round a cave dug under the ruins: the crystal, the hill's own ground and the open air outside the
dome are packed ice (now and then blue ice), every floor is snow, and the box's top is a solid ice roof. The piston door
and its redstone are taken out (the den is reached down a shaft the game digs, FrostDens), and a soul fire is set on the
floor near the middle for the troopers. Chests are empty: the game stocks them.

    python3 cut3d.py "<Fortress>" area/fortress 20 -64 -70 150 200 40
    python3 ice_den.py frost_den.json

Prints the room's floor and the shaft's column (template coordinates) for FrostDens' constants.
"""
import json
import random
import re
import sys

import nbtlib
import numpy as np
from nbtlib import Compound, File, Int, List, String
from scipy import ndimage

cfg = json.load(open(sys.argv[1]))
X0, Y0, Z0 = cfg["origin"]
XA, XB, YA, YB, ZA, ZB = cfg["box"]  # end exclusive
DV = cfg["data_version"]
OLD = DV < 4500
arr = np.load(cfg["area"] + ".npy")
states = json.load(open(cfg["area"] + ".states.json"))
sub = arr[YA - Y0:YB - Y0, ZA - Z0:ZB - Z0, XA - X0:XB - X0]
H, D, W = sub.shape
names = [s.split("[")[0] for s in states]

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
CRYSTAL = re.compile(r"glass|^minecraft:warped_|_wool$|^minecraft:white_concrete$")
GROUND = re.compile(r"^minecraft:(dirt|coarse_dirt|grass_block|stone|sand|gravel|clay|calcite|granite|andesite|diorite|"
                    r"tuff|snow_block|snow|powder_snow|ice|packed_ice|blue_ice|.*_ore|short_grass|tall_grass|fern|"
                    r"bubble_column|water)$")
GONE = re.compile(r"^minecraft:(redstone_wire|redstone_torch|redstone_wall_torch|sticky_piston|piston|piston_head|"
                  r"moving_piston|pale_oak_pressure_plate|lever|.*_button)$")

air = np.array([n in AIR for n in names])[sub]
# the open air outside the dome: whatever air the box's sides reach (the top is cut off at the roof, inside the dome)
outside = np.zeros_like(air)
outside[:, 0, :] = outside[:, -1, :] = outside[:, :, 0] = outside[:, :, -1] = True
outside &= air
outside = ndimage.binary_propagation(outside, mask=air)
room = air & ~outside
room[-1] = False  # the roof
print("room", int(room.sum()), "outside", int(outside.sum()))
assert room.sum() > 5000, "the hall's air leaked out: the dome isn't closed in this box"

# the template: the room and a wall of WALL round it
WALL = cfg.get("wall", 3)
ys_, zs_, xs_ = np.where(room)
y0, z0, x0 = max(0, ys_.min() - WALL), max(0, zs_.min() - WALL), max(0, xs_.min() - WALL)
y1, z1, x1 = H, min(D, zs_.max() + WALL + 1), min(W, xs_.max() + WALL + 1)
sub, room = sub[y0:y1, z0:z1, x0:x1], room[y0:y1, z0:z1, x0:x1]
H, D, W = sub.shape
print("template origin (map)", XA + x0, YA + y0, ZA + z0)
rng = random.Random(cfg.get("seed", 1))
out = np.empty(sub.shape, dtype=object)
for y in range(H):
    for z in range(D):
        for x in range(W):
            if room[y, z, x]:
                out[y, z, x] = "minecraft:air"
                continue
            s = states[sub[y, z, x]]
            n = names[sub[y, z, x]]
            if n in AIR or CRYSTAL.search(n) or GROUND.match(n):
                floor = y + 1 < H and room[y + 1, z, x]
                out[y, z, x] = "minecraft:snow_block" if floor else (
                    "minecraft:blue_ice" if rng.random() < 0.12 else "minecraft:packed_ice")
            elif GONE.match(n):
                out[y, z, x] = "minecraft:air"
            else:
                out[y, z, x] = s.replace("waterlogged=true", "waterlogged=false")

# the fire: the open snow floor nearest the middle
mid = np.array([W / 2, D / 2])
best = None
for y in range(1, H - 3):
    for z in range(2, D - 2):
        for x in range(2, W - 2):
            if out[y - 1, z, x] == "minecraft:snow_block" and all(out[y + k, z + dz, x + dx] == "minecraft:air"
                                                                 for k in (0, 1, 2) for dx in (-1, 0, 1) for dz in (-1, 0, 1)):
                d = np.hypot(x - mid[0], z - mid[1]) + 0.5 * y
                if best is None or d < best[0]:
                    best = (d, x, y, z)
_, fx, fy, fz = best
out[fy, fz, fx] = "minecraft:soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"
print("fire", fx, fy, fz)

# the shaft: the room column nearest the old door (cfg "door", map x/z) where one can stand on the main floor
# (cfg "floor", map y: the first block of air over it); the game digs down to its ceiling and runs a ladder to the floor
dx0, dz0 = cfg["door"][0] - XA - x0, cfg["door"][1] - ZA - z0
stand = cfg["floor"] - YA - y0
best = None
for z in range(1, D - 1):
    for x in range(1, W - 1):
        if room[stand, z, x] and room[stand + 1, z, x] and not room[stand - 1, z, x]:
            top = stand
            while top + 1 < H and room[top + 1, z, x]:
                top += 1
            d = np.hypot(x - dx0, z - dz0)
            if best is None or d < best[0]:
                best = (d, x, z, top)
_, sx, sz, stop = best
print("shaft x", sx, "z", sz, "stand y", stand, "room top y", stop)

pal, pid, blocks = [], {}, []


def state_tag(s):
    m = re.match(r"([^\[]+)(?:\[(.*)\])?$", s)
    t = Compound({("Name" if OLD else "id"): String(m.group(1))})
    if m.group(2):
        t["Properties" if OLD else "properties"] = Compound({k: String(v) for k, v in (kv.split("=") for kv in m.group(2).split(","))})
    return t


for y in range(H):
    for z in range(D):
        for x in range(W):
            s = out[y, z, x]
            if s not in pid:
                pid[s] = len(pal)
                pal.append(state_tag(s))
            blocks.append(Compound({"pos": List[Int]([Int(x), Int(y), Int(z)]), "state": Int(pid[s])}))
root = Compound({"DataVersion": Int(DV), "size": List[Int]([Int(W), Int(H), Int(D)]),
                 "palette": List[Compound](pal), "blocks": List[Compound](blocks), "entities": List[Compound]([])})
File(root, gzipped=True).save(cfg["out"])
print("size", W, H, D, "palette", len(pal), "blocks", len(blocks))

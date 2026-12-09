"""(Sword picks, Andy 2026-12-09) The Armory's claymores and longswords drawn with Spartan Weaponry's sprites.

Andy picked ObliviousSpartan's Spartan Weaponry (Apache License 2.0) greatsword and longsword sprites for every tier
("the apache ones look best"), and asked for copper, bronze and steel ones too. Its greatsword sprite becomes our
claymore and its longsword sprite our longsword. Only the sprites are used, unchanged; the hand poses stay ours (the
claymore's as before; the longsword's scaled so it is as long from grip to tip as before, with the grip kept in the
fist, since Spartan's 16x16 longsword fills its whole square where the old one filled three quarters of it). The licence and a NOTICE of what
was taken and changed are in src/main/resources/licenses/spartan-weaponry/.

Writes for every tier (wooden, stone, copper, bronze, iron, steel, golden, diamond, netherite) and both weapons: the
texture (textures/item/armory/<tier>_<weapon>.png), the flat model and item definition; for the new metals also
their Better Combat attributes, names, and their place in the swords and two-handed tags. tools/armory_assets.py
leaves these two weapons alone; tools/gen_held_3d.py makes them 3D in hand.

Run from the project root:  python -I tools/spartan_swords.py <unpacked Spartan Weaponry jar>
"""
import json
import math
import os
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
NS = "jaymospowers"

TIERS = ["wooden", "stone", "copper", "bronze", "iron", "steel", "golden", "diamond", "netherite"]
NEW = ["copper", "bronze", "steel"]
NAMES = {"copper": "Copper", "bronze": "Bronze", "steel": "Steel"}
# our weapon -> Spartan's sprite
WEAPONS = {"claymore": "greatsword", "longsword": "longsword"}

# the hand poses the Armory has used for them since Age of Weapons (first person retuned for our combos)
CLAYMORE_DISPLAY = {
    "thirdperson_righthand": {"rotation": [320, 270, 0], "translation": [0, 15.75, 1.25], "scale": [2, 2, 2]},
    "thirdperson_lefthand": {"rotation": [-40, 90, 0], "translation": [0, 15.75, 1.25], "scale": [2, 2, 2]},
    "firstperson_righthand": {"rotation": [0, -89, 52], "translation": [3.5, 5.9, 0.15], "scale": [0.56, 0.56, 0.42]},
    "firstperson_lefthand": {"rotation": [0, 89, -52], "translation": [3.5, 5.9, 0.15], "scale": [0.56, 0.56, 0.42]},
    "ground": {"translation": [0, 5, 0], "scale": [1, 1, 1]},
}
OLD_LONGSWORD_DISPLAY = {
    "thirdperson_righthand": {"rotation": [320, 270, 0], "translation": [0, 11.75, 1], "scale": [2, 2, 2]},
    "thirdperson_lefthand": {"rotation": [-40, 90, 0], "translation": [0, 11.75, 1], "scale": [2, 2, 2]},
    "firstperson_righthand": {"rotation": [0, -87, 52], "translation": [3.5, 5.2, 0.1], "scale": [0.7, 0.7, 0.42]},
    "firstperson_lefthand": {"rotation": [0, 87, -52], "translation": [3.5, 5.2, 0.1], "scale": [0.7, 0.7, 0.42]},
    "ground": {"translation": [0, 5, 0], "scale": [1, 1, 1]},
}
# the middle of the grip and the tip, in item pixels from the middle of the square (x right, y up): the old 32x32
# longsword's and Spartan's 16x16 one
OLD_GRIP, OLD_TIP = (-5.25, -4.75), (5.25, 5.25)
NEW_GRIP, NEW_TIP = (-5.5, -4.5), (7.0, 7.5)


def _rotate(rx, ry, rz, v):
    """ItemTransform's rotation (JOML rotationXYZ: z first, then y, then x) applied to v (as tools/blockbench/display.py)."""
    x, y, z = v
    a, b, c = (math.radians(r) for r in (rx, ry, rz))
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return x, y, z


def regripped(display):
    """The old longsword's poses for Spartan's sprite: scaled so grip to tip is as long, moved so the grip is where it was."""
    k = math.dist(OLD_GRIP, OLD_TIP) / math.dist(NEW_GRIP, NEW_TIP)
    out = {}
    for ctx, pose in display.items():
        s = pose["scale"]
        rot = pose.get("rotation", [0, 0, 0])
        # the game mirrors a left hand's pose: its turn about y and z and its shift along x are flipped
        left = ctx.endswith("lefthand")
        if left:
            rot = [rot[0], -rot[1], -rot[2]]
        old = _rotate(*rot, (OLD_GRIP[0] * s[0], OLD_GRIP[1] * s[1], 0))
        new = _rotate(*rot, (NEW_GRIP[0] * s[0] * k, NEW_GRIP[1] * s[1] * k, 0))
        move = [old[i] - new[i] for i in range(3)]
        if left:
            move[0] = -move[0]
        t = pose["translation"]
        out[ctx] = dict(pose, translation=[round(t[i] + move[i], 2) for i in range(3)],
                        scale=[round(v * k, 3) for v in s])
    return out


DISPLAY = {"claymore": CLAYMORE_DISPLAY, "longsword": regripped(OLD_LONGSWORD_DISPLAY)}


NOTICE = """Spartan Weaponry by ObliviousSpartan, used under the Apache License, Version 2.0 (LICENSE in this folder).
Source: https://www.curseforge.com/minecraft/mc-mods/spartan-weaponry (version 3.2.1 for Minecraft 1.20.1).

Taken: the item sprites textures/item/<metal>_greatsword.png and <metal>_longsword.png for wooden, stone, copper,
bronze, iron, steel, golden, diamond and netherite.

Changed: the files are renamed. In Jaymo's Powers each greatsword sprite is the Armory's claymore of that metal
(assets/jaymospowers/textures/item/armory/<tier>_claymore.png) and each longsword sprite its longsword
(<tier>_longsword.png); the pixels are not changed. The hand poses, item models, names and stats are our own. In the
built-in "3D items" resource pack the sprites are also turned into small blocks in the hand (tools/gen_held_3d.py),
and the iron claymore and iron longsword are drawn as our own cube models painted in the iron sprites' colours.
Nothing else of Spartan Weaponry (code, models, sounds, other art) is used.
"""


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def read(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def ids(weapon, tiers):
    return [f"{NS}:{t}_{weapon}" for t in tiers]


def add_after(values, anchor, new, key=lambda v: v):
    """`new` put in `values` right after `anchor` (each once)."""
    have = {key(v) for v in values}
    new = [v for v in new if key(v) not in have]
    at = next(i for i, v in enumerate(values) if key(v) == anchor) + 1
    values[at:at] = new


def main(spartan):
    tex = os.path.join(spartan, "assets", "spartanweaponry", "textures", "item")
    for weapon, theirs in WEAPONS.items():
        for tier in TIERS:
            item = f"{tier}_{weapon}"
            shutil.copyfile(os.path.join(tex, f"{tier}_{theirs}.png"),
                            os.path.join(ASSETS, "textures", "item", "armory", item + ".png"))
            write(os.path.join(ASSETS, "models", "item", "armory", item + ".json"),
                  {"parent": "minecraft:item/handheld", "textures": {"layer0": f"{NS}:item/armory/{item}"},
                   "display": DISPLAY[weapon]})
            write(os.path.join(ASSETS, "items", item + ".json"),
                  {"model": {"type": "minecraft:model", "model": f"{NS}:item/armory/{item}"}})
        for tier in NEW:
            write(os.path.join(RES, "data", NS, "weapon_attributes", f"{tier}_{weapon}.json"),
                  {"parent": f"{NS}:combo_{weapon}"})
    # names
    lang_path = os.path.join(ASSETS, "lang", "parts", "armory.json")
    lang = read(lang_path)
    out = {}
    for k, v in lang.items():
        out[k] = v
        for weapon, title in (("longsword", "Longsword"), ("claymore", "Claymore")):
            if k == f"item.{NS}.netherite_{weapon}":
                for tier in NEW:
                    out[f"item.{NS}.{tier}_{weapon}"] = f"{NAMES[tier]} {title}"
    write(lang_path, out)
    # every tier is a sword
    swords_path = os.path.join(RES, "data", "minecraft", "tags", "item", "swords.json")
    swords = read(swords_path)
    for weapon in WEAPONS:
        add_after(swords["values"], f"{NS}:netherite_{weapon}", ids(weapon, NEW))
    write(swords_path, swords)
    # claymores are two-handed in Kingdoms (Might to swing them well)
    two_path = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms", "tags", "item", "two_handed.json")
    two = read(two_path)
    add_after(two["values"], f"{NS}:netherite_claymore", [{"id": i, "required": False} for i in ids("claymore", NEW)],
              key=lambda v: v["id"] if isinstance(v, dict) else v)
    write(two_path, two)
    # the licence and what was taken
    lic = os.path.join(RES, "licenses", "spartan-weaponry")
    os.makedirs(lic, exist_ok=True)
    with open(os.path.join(lic, "NOTICE.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write(NOTICE)
    print("wrote", len(TIERS) * len(WEAPONS), "sprites;", len(NEW) * len(WEAPONS), "new items' data")


if __name__ == "__main__":
    main(sys.argv[1])

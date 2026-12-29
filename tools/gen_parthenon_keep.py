#!/usr/bin/env python3
"""Draws and writes what's kept of the Parthenon (Powers power.zfighter.parthenon SmallStar, tinkering SelfMending): mendsteel's ingot and its
molten picture, and the part it grew from, with their models, loot and tags.
Run: python3 -I tools/tinkering_data.py, then python3 tools/gen_parthenon_keep.py, then python3 -I tools/tinkering_art.py
"""
import json
import os
import random
import shutil
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_farworld as far  # noqa: E402
from gen_parthenon_roots import FIRE, RUST, STEEL, item, loot, write  # noqa: E402
from tinkering_metals import MATERIALS  # noqa: E402

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
METAL = "mendsteel"


def change(path, how):
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    how(data)
    with open(path, "w", encoding="utf-8") as f:
        f.write(json.dumps(data, indent=2, ensure_ascii=False) + "\n")


def metal():
    ramp = [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in MATERIALS[METAL]["ramp"].split()]
    pictures = os.path.join(ASSETS, "textures", "item", "tinkering")
    far.ramped(Image.open(os.path.join(pictures, "amethyst_bronze_ingot.png")), ramp).save(os.path.join(pictures, METAL + "_ingot.png"))
    write(f"assets/jaymospowers/models/item/tinkering/{METAL}_ingot.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:item/tinkering/{METAL}_ingot"}})
    item(METAL + "_ingot", f"jaymospowers:item/tinkering/{METAL}_ingot")

    def hot(data):
        cases = data["model"]["cases"]
        like = next(c for c in cases if c["when"] == "amber_bronze")
        if not any(c["when"] == METAL for c in cases):
            cases.append({"when": METAL, "model": json.loads(json.dumps(like["model"]).replace("amber_bronze", METAL))})
    change(os.path.join(ASSETS, "items", "hot_ingot.json"), hot)
    molten = os.path.join(ASSETS, "textures", "fluid", "molten")
    os.makedirs(os.path.join(molten, METAL), exist_ok=True)
    far.ramped(Image.open(os.path.join(molten, "amber_bronze", "still.png")), [far.shade(c, 1.12) for c in ramp]).save(os.path.join(molten, METAL, "still.png"))
    shutil.copyfile(os.path.join(molten, "amber_bronze", "still.png.mcmeta"), os.path.join(molten, METAL, "still.png.mcmeta"))

    def colours(data):
        data["material.jaymospowers"][METAL] = "#%02X%02X%02X" % far.ramp_at(ramp, 0.9)
        data["modifier.jaymospowers"]["self_mending"] = "#8FC8B8"
    change(os.path.join(ASSETS, "mantle", "colors.json"), colours)


def picture(awake):
    """The part's sheet: its casing top left, its lit eye top right, its legs along the bottom."""
    rng = random.Random(9)
    img = Image.new("RGBA", (16, 16), STEEL[1] + (255,))
    for y in range(8):
        for x in range(8):
            edge = x in (0, 7) or y in (0, 7)
            tone = 3 if y == 0 or x == 0 else 0 if edge else rng.choice((1, 2, 2))
            img.putpixel((x, y), (STEEL if not (2 <= x <= 5 and 5 <= y <= 6) else RUST)[tone] + (255,))
            off = max(abs(x - 3.5), abs(y - 3.5))
            glow = (4, 3, 2, 0)[min(3, int(off))] if awake else (3, 1, 0, 0)[min(3, int(off))]
            img.putpixel((8 + x, y), (STEEL[0] if off > 3 else FIRE[glow]) + (255,))
    for y in range(8, 16):
        for x in range(16):
            img.putpixel((x, y), (RUST if x % 5 == 2 else STEEL)[rng.choice((1, 2, 2, 3))] + (255,))
    return img


def box(a, b, faces, uv):
    return {"from": a, "to": b, "faces": {f: {"uv": uv, "texture": "#part"} for f in faces}}


def part():
    sides = ("north", "south", "east", "west")
    for name, awake in (("star_part", False), ("star_part_awake", True)):
        picture(awake).save(os.path.join(ASSETS, "textures", "block", name + ".png"))
        body = box([5, 2, 5], [11, 7, 11], sides, [0, 0, 8, 8])
        body["faces"]["up"] = body["faces"]["down"] = {"uv": [0, 0, 8, 8], "texture": "#part"}
        eye = box([4.5, 3, 4.5], [11.5, 6, 11.5], sides, [8, 2, 16, 6])
        lid = box([6, 7, 6], [10, 8.5, 10], sides + ("up",), [8, 0, 16, 8])
        legs = [box([x, 0, z], [x + 1.5, 4, z + 1.5], sides + ("up",), [0, 8, 3, 16]) for x in (3.5, 11) for z in (3.5, 11)]
        arms = [box([3.5, 4, 7.25], [12.5, 5, 8.75], ("up", "down", "north", "south", "east", "west"), [0, 9, 16, 11]),
                box([7.25, 4, 3.5], [8.75, 5, 12.5], ("up", "down", "north", "south", "east", "west"), [0, 9, 16, 11])]
        write(f"assets/jaymospowers/models/block/{name}.json", {"parent": "minecraft:block/block",
              "textures": {"part": f"jaymospowers:block/{name}", "particle": f"jaymospowers:block/{name}"}, "elements": [body, eye, lid] + legs + arms})
    write("assets/jaymospowers/blockstates/star_part.json", {"variants": {f"grown={i}": {"model": "jaymospowers:block/star_part" + ("_awake" if i else "")} for i in range(25)}})
    item("star_part", "jaymospowers:block/star_part")
    loot("star_part")
    write("data/jaymospowers/tags/block/star_part_scrap.json", {"values": [f"minecraft:{b}" for b in (
        "iron_block", "raw_iron_block", "raw_copper_block", "copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "anvil", "chipped_anvil", "damaged_anvil")]})
    change(os.path.join(RES, "data", "minecraft", "tags", "block", "mineable", "pickaxe.json"),
           lambda d: "jaymospowers:star_part" in d["values"] or d["values"].append("jaymospowers:star_part"))


def drops():
    def pool(name, least, most, chance=None):
        terms = [{"type": "minecraft:killed_by_player"}] + ([{"type": "minecraft:random_chance", "chance": chance}] if chance else [])
        return {"rolls": 1, "condition": terms[0] if len(terms) == 1 else {"type": "minecraft:all_of", "terms": terms}, "entries": [{
            "type": "minecraft:item", "name": name, "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": least, "max": most}}]}]}
    for who, pools in (("lamp_soldier", [pool("minecraft:iron_nugget", 2, 6), pool(f"jaymospowers:{METAL}_ingot", 1, 1, 0.12)]),
                       ("iron_copy", [pool("minecraft:iron_ingot", 2, 5), pool(f"jaymospowers:{METAL}_ingot", 1, 2)])):
        write(f"data/jaymospowers/loot_table/entities/{who}.json", {"type": "minecraft:entity", "pools": pools, "random_sequence": f"jaymospowers:entities/{who}"})


if __name__ == "__main__":
    metal()
    part()
    drops()

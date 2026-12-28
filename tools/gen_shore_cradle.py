"""The brake of the cradle in the Works and the stay that holds it (farshore/ShoreCradle): models, the stay's picture, its recipe.

    python3 -I tools/gen_shore_cradle.py
"""
import json
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS, DATA, NS = os.path.join(ROOT, "assets", "jaymospowers"), os.path.join(ROOT, "data", "jaymospowers"), "jaymospowers"


def write(path, what):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf8", newline="\n") as f:
        json.dump(what, f, indent=2)
        f.write("\n")


def box(a, b, tex, turn=None):
    e = {"from": a, "to": b, "faces": {s: {"texture": tex} for s in ("north", "south", "east", "west", "up", "down")}}
    if turn:
        e["rotation"] = turn
    return e


def model(held):
    lever = {"origin": [8, 11, 8], "axis": "x", "angle": 22.5 if held else -22.5}
    parts = [box([1, 0, 1], [15, 3, 15], "#base"), box([3, 3, 3], [13, 12, 5], "#post"), box([3, 3, 11], [13, 12, 13], "#post"), box([3, 3, 5], [5, 10, 11], "#post"),
             box([11, 3, 5], [13, 10, 11], "#post"), box([5, 3, 5], [11, 4, 11], "#dark"), box([7, 9, 7], [9, 16, 9], "#arm", lever), box([5, 14, 7], [11, 16, 9], "#arm", lever)]
    if held:
        parts.append(box([6, 4, 6], [10, 13, 10], "#stay"))
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": {"base": "minecraft:block/polished_blackstone", "post": "minecraft:block/cut_copper", "dark": "minecraft:block/black_concrete",
            "arm": "minecraft:block/iron_block", "stay": NS + ":block/world_stay", "particle": "minecraft:block/cut_copper"}, "elements": parts}


METALS = [(156, 74, 110), (70, 150, 168), (196, 204, 216), (150, 220, 236), (226, 212, 184), (184, 137, 60)]


def stay():
    """A wedge of six bars, one of each metal, with a bright heart."""
    im = Image.new("RGBA", (16, 16))
    for y in range(1, 15):
        half = 5.6 - y * 0.27
        for x in range(16):
            off = x - 7.5
            if abs(off) > half:
                continue
            c = METALS[(y - 1) // 2 % 6] if y < 13 else METALS[5]
            k = 1.18 if off < -half + 1.2 else 0.66 if off > half - 1.2 else 0.94 if (y - 1) % 2 else 1.05
            if abs(off) < 1.2 and 5 <= y <= 8:
                c, k = (255, 240, 170), 1.0 if (x + y) % 2 else 0.92
            im.putpixel((x, y), tuple(min(255, int(v * k)) for v in c) + (255,))
    return im


def main():
    for held in (False, True):
        write(f"{ASSETS}/models/block/cradle_brake{'_held' if held else ''}.json", model(held))
    write(f"{ASSETS}/blockstates/cradle_brake.json", {"variants": {f"held={str(h).lower()}": {"model": f"{NS}:block/cradle_brake{'_held' if h else ''}"} for h in (False, True)}})
    im = stay()
    for kind in ("item", "block"):
        path = f"{ASSETS}/textures/{kind}/world_stay.png"
        if kind == "block":
            flat = Image.new("RGBA", (16, 16))
            for y in range(16):
                for x in range(16):
                    c = METALS[min(5, y * 6 // 16)]
                    k = 1.15 if y * 6 % 16 < 6 else 0.8
                    flat.putpixel((x, y), tuple(min(255, int(v * k * (0.94 + 0.12 * ((x * 7 + y * 3) % 5) / 4))) for v in c) + (255,))
            im = flat
        im.save(path)
    write(f"{ASSETS}/models/item/world_stay.json", {"parent": "minecraft:item/generated", "textures": {"layer0": NS + ":item/world_stay"}})
    write(f"{ASSETS}/items/world_stay.json", {"model": {"type": "minecraft:model", "model": NS + ":item/world_stay"}})
    write(f"{DATA}/recipe/world_stay.json", {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["DTW", "S*M", "IGI"],
          "key": {"D": NS + ":duskiron_ingot", "T": NS + ":tidesteel_ingot", "W": NS + ":twinsilver_ingot", "S": NS + ":stormglass_ingot", "M": NS + ":marrowsteel_ingot", "G": NS + ":gearbrass_ingot",
                  "*": NS + ":star_metal_ingot", "I": "minecraft:iron_block"}, "result": {"id": NS + ":world_stay", "count": 1}})


main()

"""Writes the assets and data of the dragon scale armour (otherworld-5; com.jaymoskingdoms.dragons.DragonScales):

* the four scales' icons (drawn here: a teardrop scale in each family's colours);
* the sixteen armour pieces' icons and the worn layers (vanilla's diamond ones recoloured through the family's ramp, with
  a scalloped scale pattern pressed in) and each family's equipment asset;
* the item models and item definitions, the shaped recipes, the repair tags and the lang part.

The ramps are the dragon bones' own colours (tools/gen_great_parts.py). Run with a 26.3 client jar:

    python3 -I tools/gen_dragon_scales.py /path/to/minecraft-client.jar

Safe to run again (every file is overwritten). The ids must match DragonScales.
"""
import io
import json
import math
import os
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
NS = "jaymoskingdoms"
MC = "assets/minecraft/textures/"

# family id, name, ramp (dark to light), what its breath is called in the lang
FAMILIES = [
    ("ember", "Ember", [(58, 22, 14), (140, 62, 34), (214, 150, 104), (250, 226, 190)], "fire"),
    ("rime", "Rime", [(40, 62, 92), (98, 140, 178), (176, 214, 232), (238, 250, 255)], "frost"),
    ("venom", "Venom", [(34, 52, 20), (92, 118, 48), (176, 196, 112), (236, 244, 196)], "venom"),
    ("storm", "Storm", [(44, 40, 70), (104, 100, 150), (184, 186, 220), (246, 246, 255)], "lightning and stone"),
]
PIECES = [("helmet", "Helmet"), ("chestplate", "Chestplate"), ("leggings", "Leggings"), ("boots", "Boots")]
# the shaped recipes: S is the family's scale (22 in all for a set)
PATTERNS = {
    "helmet": ["SSS", "S S"],
    "chestplate": ["S S", "SSS", "SSS"],
    "leggings": ["SSS", "S S", "S S"],
    "boots": ["S S", "S S"],
}
# the scale pattern pressed into the worn layers: scallops this wide and tall, every other row shifted half a scallop,
# the scallop's lower rim this much darker
SCALLOP_W, SCALLOP_H, RIM_DARKEN = 4, 3, 0.16


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def ramp_at(ramp, v):
    v = max(0.0, min(1.0, v)) * (len(ramp) - 1)
    i = min(int(v), len(ramp) - 2)
    f = v - i
    return tuple(round(ramp[i][k] + (ramp[i + 1][k] - ramp[i][k]) * f) for k in range(3))


def lum(r, g, b):
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255


def recoloured(img, ramp, scallops):
    """Every opaque pixel recoloured through the ramp by its brightness (stretched over the image's own range)."""
    img = img.convert("RGBA")
    out = img.copy()
    ls = [lum(*p[:3]) for p in img.getdata() if p[3]]
    lo, hi = min(ls), max(ls)
    span = max(0.05, hi - lo)
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = img.getpixel((x, y))
            if a == 0:
                continue
            v = (lum(r, g, b) - lo) / span
            if scallops:
                row = y // SCALLOP_H
                col = (x + (SCALLOP_W // 2) * (row % 2)) % SCALLOP_W
                # the rim of each scallop: its lower row and its left edge
                if y % SCALLOP_H == SCALLOP_H - 1 or col == 0:
                    v -= RIM_DARKEN
            out.putpixel((x, y), ramp_at(ramp, v) + (a,))
    return out


def scale_icon(ramp):
    """A teardrop scale, lit from the upper left, a ridge down its middle, an outline in the ramp's darkest."""
    size = 16
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    half = {}
    for y in range(1, 15):
        t = (y - 1) / 13
        w = 5.5 * math.sin(math.pi * t ** 0.7)
        half[y] = w
    inside = lambda x, y: y in half and abs(x - 7.5) <= half[y] and half[y] > 0.3
    for y in range(size):
        for x in range(size):
            if not inside(x, y):
                continue
            edge = not (inside(x - 1, y) and inside(x + 1, y) and inside(x, y - 1) and inside(x, y + 1))
            if edge:
                img.putpixel((x, y), ramp[0] + (255,))
                continue
            light = 0.55 + (7.5 - x) * 0.05 + (7 - y) * 0.04
            if x in (7, 8) and 4 <= y <= 11:
                light -= 0.2
            if (y // 3 + x // 3) % 2 == 0:
                light -= 0.06
            # (a few flat steps, as vanilla's sprites are, not a smooth gradient)
            img.putpixel((x, y), ramp_at(ramp, round(light * 4) / 4) + (255,))
    return img


def main(jar_path):
    with zipfile.ZipFile(jar_path) as jar:
        def tex(path):
            return Image.open(io.BytesIO(jar.read(MC + path))).convert("RGBA")

        icons = {p: tex(f"item/diamond_{p}.png") for p, _ in PIECES}
        layers = {layer: tex(f"entity/equipment/{layer}/diamond.png") for layer in ("humanoid", "humanoid_leggings")}

    lang = {}
    for fid, name, ramp, breath in FAMILIES:
        save(scale_icon(ramp), os.path.join(ASSETS, "textures", "item", f"{fid}_dragon_scale.png"))
        names = [(f"{fid}_dragon_scale", f"{name} Dragon Scale")]
        for p, pname in PIECES:
            names.append((f"{fid}_scale_{p}", f"{name} Scale {pname}"))
        for item, label in names:
            write_json(os.path.join(ASSETS, "models", "item", item + ".json"),
                       {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{item}"}})
            write_json(os.path.join(ASSETS, "items", item + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{item}"}})
            lang[f"item.{NS}.{item}"] = label
        for p, _ in PIECES:
            save(recoloured(icons[p], ramp, False), os.path.join(ASSETS, "textures", "item", f"{fid}_scale_{p}.png"))
            write_json(os.path.join(DATA, "recipe", f"{fid}_scale_{p}.json"), {
                "type": "minecraft:crafting_shaped",
                "category": "equipment",
                "pattern": PATTERNS[p],
                "key": {"S": f"{NS}:{fid}_dragon_scale"},
                "result": {"count": 1, "id": f"{NS}:{fid}_scale_{p}"},
            })
        for layer, im in layers.items():
            save(recoloured(im, ramp, True), os.path.join(ASSETS, "textures", "entity", "equipment", layer, f"{fid}_scale.png"))
        write_json(os.path.join(ASSETS, "equipment", f"{fid}_scale.json"), {"layers": {
            "humanoid": [{"texture": f"{NS}:{fid}_scale"}],
            "humanoid_leggings": [{"texture": f"{NS}:{fid}_scale"}],
        }})
        write_json(os.path.join(DATA, "tags", "item", f"{fid}_dragon_scales.json"),
                   {"values": [f"{NS}:{fid}_dragon_scale"]})
    write_json(os.path.join(ASSETS, "lang", "parts", "dragon-scales.json"), lang)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

"""Writes the art and models of red ironstone (structures-4-mohknee; Andy, 2026-11-29: the Mohknee tribes' scarce red
ironstone, which smelts to ordinary iron; "it and everything built from it" shows a streak of redstone's texture in a
low-noise, damascus-like pattern and differs from iron only in looks).

* the ore block (vanilla's iron ore, its stone warmed red-brown, its flecks streaked with redstone);
* raw red iron and the red iron ingot (vanilla's raw iron and ingot, streaked);
* the red iron sword, axe, pickaxe, shovel and hoe (vanilla's iron tools, only the metal streaked, never the haft);
* the four armour pieces' icons and the worn layers (vanilla's iron ones, streaked) and their equipment asset;
* the block, item and item-definition models.

Names are in kingdoms lang/parts/red_ironstone.json (written by hand, not here). Run with a 26.3 client jar:

    python3 -I tools/gen_red_ironstone.py /path/to/minecraft-client.jar

Safe to run again (every file is overwritten).
"""
import colorsys
import io
import json
import math
import os
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
NS = "jaymoskingdoms"
MC = "assets/minecraft/textures/"

# the damascus streak: two slanted wave fields, the second bending the first; a pixel is streaked where the bent wave is
# near its crest. Low frequencies keep it smooth (low-noise); BAND sets how much of the metal the streak covers.
WAVE_X, WAVE_Y, BEND, BEND_X, BEND_Y, BAND = 0.11, 0.19, 0.85, 0.035, 0.06, 0.62
# how much of redstone's colour goes into a streaked pixel (the rest is the metal's own grey)
STREAK = 0.8
# a metal pixel: this grey at most (saturation); handles and bindings are coloured and stay as they are
GREY = 0.2
# the ore's stone, warmed toward a red-brown rock
STONE_HUE, STONE_SAT = 0.02, 0.22
# its flecks: a dull rusty red, darker than the iron ore's tan
FLECK_HUE, FLECK_SAT, FLECK_DIM = 0.025, 0.55, 0.78

TOOLS = ["sword", "axe", "pickaxe", "shovel", "hoe"]
ARMOUR = ["helmet", "chestplate", "leggings", "boots"]


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def streaked(x, y):
    """True where the damascus streak runs through pixel (x, y)."""
    bend = BEND * math.sin(2 * math.pi * (x * BEND_X + y * BEND_Y))
    return math.sin(2 * math.pi * (x * WAVE_X + y * WAVE_Y + bend)) > BAND


def lum(r, g, b):
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255


class Redstone:
    def __init__(self, img):
        img = img.convert("RGBA")
        px = [img.getpixel((x, y)) for y in range(img.height) for x in range(img.width)]
        self.mean = sum(lum(*p[:3]) for p in px) / len(px)

        # its mean colour: the streak is one smooth red (low-noise), lit by the metal under it, not redstone's own speckle
        n = len(px)
        self.rgb = tuple(sum(p[i] for p in px) / n for i in range(3))

    def at(self, light):
        k = light / max(self.mean, 1e-3)
        return tuple(min(255, round(c * k)) for c in self.rgb)


def streak_metal(img, red, grey=GREY):
    """The streak over every metal pixel of {@code img} (grey ones; {@code grey} 1 for a lump that is metal all through)."""
    out = img.convert("RGBA").copy()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = out.getpixel((x, y))
            if a == 0 or not streaked(x, y):
                continue
            _, s, _ = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if s > grey:
                continue
            rr, rg, rb = red.at(lum(r, g, b))
            out.putpixel((x, y), (round(r + (rr - r) * STREAK), round(g + (rg - g) * STREAK), round(b + (rb - b) * STREAK), a))
    return out


def ore(iron_ore, red):
    """Iron ore's stone warmed to a red-brown rock; its flecks (the coloured pixels) a dull iron red, the streak brighter."""
    out = iron_ore.convert("RGBA").copy()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = out.getpixel((x, y))
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if s > 0.12:
                # a fleck of ore: rusty iron red, redstone's red where the streak runs through it
                if streaked(x, y):
                    rr, rg, rb = red.at(v * 0.8)
                else:
                    f = colorsys.hsv_to_rgb(FLECK_HUE, FLECK_SAT, v * FLECK_DIM)
                    rr, rg, rb = (round(c * 255) for c in f)
                out.putpixel((x, y), (rr, rg, rb, a))
            else:
                r2, g2, b2 = colorsys.hsv_to_rgb(STONE_HUE, STONE_SAT, v * 0.92)
                out.putpixel((x, y), (round(r2 * 255), round(g2 * 255), round(b2 * 255), a))
    return out


def model(kind, name, parent="minecraft:item/generated"):
    if kind == "block":
        write_json(os.path.join(ASSETS, "models", "block", name + ".json"),
                   {"parent": "minecraft:block/cube_all", "textures": {"all": f"{NS}:block/{name}"}})
        write_json(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": {"": {"model": f"{NS}:block/{name}"}}})
        write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:block/{name}"}})
        return
    write_json(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": parent, "textures": {"layer0": f"{NS}:item/{name}"}})
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})


def main(jar_path):
    with zipfile.ZipFile(jar_path) as jar:
        def tex(path):
            return Image.open(io.BytesIO(jar.read(MC + path))).convert("RGBA")

        red = Redstone(tex("block/redstone_block.png"))

        save(ore(tex("block/iron_ore.png"), red), os.path.join(ASSETS, "textures", "block", "red_ironstone.png"))
        model("block", "red_ironstone")

        save(streak_metal(tex("item/raw_iron.png"), red, 1.0), os.path.join(ASSETS, "textures", "item", "raw_red_iron.png"))
        model("item", "raw_red_iron")
        save(streak_metal(tex("item/iron_ingot.png"), red), os.path.join(ASSETS, "textures", "item", "red_iron_ingot.png"))
        model("item", "red_iron_ingot")

        for tool in TOOLS:
            save(streak_metal(tex(f"item/iron_{tool}.png"), red), os.path.join(ASSETS, "textures", "item", f"red_iron_{tool}.png"))
            model("item", f"red_iron_{tool}", "minecraft:item/handheld")
        for piece in ARMOUR:
            save(streak_metal(tex(f"item/iron_{piece}.png"), red), os.path.join(ASSETS, "textures", "item", f"red_iron_{piece}.png"))
            model("item", f"red_iron_{piece}")

        for layer in ("humanoid", "humanoid_leggings"):
            save(streak_metal(tex(f"entity/equipment/{layer}/iron.png"), red),
                 os.path.join(ASSETS, "textures", "entity", "equipment", layer, "red_iron.png"))
        write_json(os.path.join(ASSETS, "equipment", "red_iron.json"), {"layers": {
            "humanoid": [{"texture": f"{NS}:red_iron"}],
            "humanoid_leggings": [{"texture": f"{NS}:red_iron"}],
        }})


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

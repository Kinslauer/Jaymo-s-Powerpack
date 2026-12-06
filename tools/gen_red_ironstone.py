"""Writes the art and models of red ironstone (structures-4-mohknee; Andy, 2026-11-29: the Mohknee tribes' scarce red
ironstone, which smelts to ordinary iron; "it and everything built from it" shows a streak of redstone's texture in a
low-noise, damascus-like pattern and differs from iron only in looks).

* the ore block (vanilla's iron ore, its stone warmed red-brown, its flecks streaked with redstone);
* raw red iron and the red iron ingot (vanilla's raw iron and ingot, streaked);
* the red iron sword, axe, pickaxe, shovel and hoe (vanilla's iron tools, only the metal streaked, never the haft);
* the four armour pieces' icons and the worn layers (vanilla's iron ones, streaked) and their equipment asset;
* the block, item and item-definition models;
* the tribal shield (vanilla's plain shield texture, its iron rim streaked) and the riveted hide set: vanilla's leather
  art browned, red iron rivets set in rows, and a second dyeable layer of the tribe's marks (ochre when undyed, the
  tribe's banner colour on a barbarian's coat).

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

# the riveted hide: the leather's grey is tinted this brown (Barbarians.HIDE), the marks layer is this light grey (it is
# tinted by the coat's dye; ochre when undyed, MohkneeGear.OCHRE) and the rivets are this bright
HIDE_BROWN = (0x7A, 0x52, 0x30)
MARK_GREY = 235
RIVET_LIGHT = 0.62
OCHRE = 0xCC7722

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


def hide_base(img):
    """Leather's grey tinted hide brown (the tint vanilla applies at draw time, here baked in)."""
    out = img.convert("RGBA").copy()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = out.getpixel((x, y))
            if a:
                out.putpixel((x, y), (r * HIDE_BROWN[0] // 255, g * HIDE_BROWN[1] // 255, b * HIDE_BROWN[2] // 255, a))
    return out


def rivets(img, red, where):
    """Red iron rivets: a streak-red pixel at each opaque pixel of {@code img} that {@code where(x, y)} picks."""
    out = img.copy()
    rr, rg, rb = red.at(RIVET_LIGHT)
    for y in range(out.height):
        for x in range(out.width):
            if out.getpixel((x, y))[3] and where(x, y):
                out.putpixel((x, y), (rr, rg, rb, 255))
    return out


def marks(img, where):
    """The tribe's marks: light grey (the dye tints it) on each opaque pixel of {@code img} that {@code where(x, y)} picks."""
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    for y in range(out.height):
        for x in range(out.width):
            if img.getpixel((x, y))[3] and where(x, y):
                out.putpixel((x, y), (MARK_GREY, MARK_GREY, MARK_GREY, 255))
    return out


def hide_set(tex, red):
    """The riveted hide set's icons, worn layers, item definitions and equipment asset."""
    stripe_icon = lambda x, y: y % 6 == 2
    rivet_icon = lambda x, y: x % 5 == 2 and y % 4 == 3
    # the worn layers: the marks are bands across the torso and legs and one round the head; rivets in rows between them
    stripe_worn = lambda x, y: y in (24, 25, 28) if y >= 16 else y == 11
    rivet_worn = lambda x, y: x % 4 == 2 and y in (22, 30) if y >= 16 else x % 4 == 2 and y == 13
    ochre = OCHRE - 0x1000000
    for piece in ARMOUR:
        leather = tex(f"item/leather_{piece}.png")
        save(rivets(hide_base(leather), red, rivet_icon), os.path.join(ASSETS, "textures", "item", f"riveted_hide_{piece}.png"))
        save(marks(leather, stripe_icon), os.path.join(ASSETS, "textures", "item", f"riveted_hide_{piece}_marks.png"))
        write_json(os.path.join(ASSETS, "models", "item", f"riveted_hide_{piece}.json"), {"parent": "minecraft:item/generated", "textures": {
            "layer0": f"{NS}:item/riveted_hide_{piece}", "layer1": f"{NS}:item/riveted_hide_{piece}_marks"}})
        write_json(os.path.join(ASSETS, "items", f"riveted_hide_{piece}.json"), {"model": {
            "type": "minecraft:model", "model": f"{NS}:item/riveted_hide_{piece}",
            "tints": [{"type": "minecraft:constant", "value": -1}, {"type": "minecraft:dye", "default": ochre}]}})
    for layer in ("humanoid", "humanoid_leggings"):
        leather = tex(f"entity/equipment/{layer}/leather.png")
        save(rivets(hide_base(leather), red, rivet_worn), os.path.join(ASSETS, "textures", "entity", "equipment", layer, "riveted_hide.png"))
        save(marks(leather, stripe_worn), os.path.join(ASSETS, "textures", "entity", "equipment", layer, "riveted_hide_marks.png"))
    worn = [{"texture": f"{NS}:riveted_hide"}, {"texture": f"{NS}:riveted_hide_marks", "dyeable": {"color_when_undyed": ochre}}]
    write_json(os.path.join(ASSETS, "equipment", "riveted_hide.json"), {"layers": {"humanoid": worn, "humanoid_leggings": worn}})


def shield(tex, red):
    """The tribal shield: vanilla's plain shield, its iron rim and boss streaked red; item models like the netherite shield's."""
    save(streak_metal(tex("entity/shield/shield_base_nopattern.png"), red),
         os.path.join(ASSETS, "textures", "entity", "red_iron_shield.png"))
    for name, parent in (("red_iron_shield", "minecraft:item/shield"), ("red_iron_shield_blocking", "minecraft:item/shield_blocking")):
        write_json(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": parent, "textures": {"particle": "minecraft:block/dark_oak_planks"}})
    unit = [0.0, 0.0, 0.0, 1.0]
    special = lambda base: {"type": "minecraft:special", "base": f"{NS}:item/{base}", "model": {"type": f"{NS}:red_iron_shield"}}
    write_json(os.path.join(ASSETS, "items", "red_iron_shield.json"), {"model": {
        "type": "minecraft:condition", "property": "minecraft:using_item",
        "on_false": special("red_iron_shield"), "on_true": special("red_iron_shield_blocking"),
        "transformation": {"left_rotation": unit, "right_rotation": unit, "scale": [1.0, -1.0, -1.0], "translation": [0.0, 0.0, 0.0]}}})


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

        shield(tex, red)
        hide_set(tex, red)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])

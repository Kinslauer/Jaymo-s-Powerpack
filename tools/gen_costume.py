"""Writes the Costume Table's block (models and textures), the Costume Pattern item, the costume item's models, the
recipe and the loot table. Our own art, drawn here.

    python -I tools/gen_costume.py

The costume pieces themselves (cuts, head pieces, capes, the suit editor's pieces and the plate sheet) are drawn by
tools/gen_costume_models.py. The costume item's own textures (item_textures) were changed by hand since: it isn't run.
"""
import json
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
DATA = os.path.join(RES, "data", "jaymospowers")
NS = "jaymospowers"
COSTUME = os.path.join(ASSETS, "textures", "entity", "costume")



def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def save(im, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)


# ---- the table and the item ---------------------------------------------------------------------------------------

OAK = [(162, 130, 78), (150, 118, 70), (128, 98, 56), (184, 148, 92)]
DARK = (92, 68, 40)
CLOTH = [(150, 64, 120), (170, 80, 140), (128, 50, 102)]
THREADS = [(200, 60, 60), (60, 120, 200), (230, 200, 60), (70, 170, 90), (240, 240, 240)]


def planks(rng, size=16):
    im = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            c = OAK[0] if (y // 4) % 2 == 0 else OAK[1]
            if y % 4 == 3:
                c = OAK[2]
            jitter = rng.randint(-6, 6)
            im.putpixel((x, y), tuple(max(0, min(255, v + jitter)) for v in c) + (255,))
    return im


def table_textures():
    rng = random.Random("costume_table")
    top = planks(rng)
    # a bolt of cloth across the top, a tape measure along it, and shears
    for y in range(3, 13):
        for x in range(1, 15):
            c = CLOTH[(x + y) % 2] if 4 <= y <= 11 else CLOTH[2]
            top.putpixel((x, y), c + (255,))
    for x in range(1, 15):
        top.putpixel((x, 13), (230, 200, 70, 255) if x % 2 else (40, 40, 40, 255))
    for (x, y) in [(10, 5), (11, 6), (12, 7), (12, 5), (11, 6), (10, 7), (9, 8), (13, 4), (9, 4), (13, 8)]:
        top.putpixel((x, y), (190, 195, 205, 255))
    for (x, y) in [(13, 4), (9, 8)]:
        top.putpixel((x, y), (60, 60, 70, 255))
    for x in range(16):
        top.putpixel((x, 0), DARK + (255,))
        top.putpixel((x, 15), DARK + (255,))
        top.putpixel((0, x), DARK + (255,))
        top.putpixel((15, x), DARK + (255,))

    def framed(rng):
        im = planks(rng)
        for i in range(16):
            for (x, y) in [(i, 0), (i, 15), (0, i), (15, i)]:
                im.putpixel((x, y), DARK + (255,))
        return im

    side = framed(rng)
    # a shelf of spools
    for x in range(1, 15):
        side.putpixel((x, 9), DARK + (255,))
    for i, c in enumerate(THREADS):
        sx = 2 + i * 3 - (1 if i > 3 else 0)
        for y in range(4, 9):
            for x in range(sx, sx + 2):
                end = y in (4, 8)
                side.putpixel((x, y), (OAK[3] if end else c) + (255,))
    front = framed(rng)
    # bolts of fabric hanging from a rail
    for x in range(1, 15):
        front.putpixel((x, 2), (120, 120, 130, 255))
    for i, c in enumerate(THREADS[:4]):
        sx = 2 + i * 3
        for y in range(3, 12 - (i % 2) * 2):
            for x in range(sx, sx + 3):
                shade = -18 if x == sx + 2 else 0
                front.putpixel((x, y), tuple(max(0, v + shade) for v in c) + (255,))
    bottom = planks(rng)
    tex = os.path.join(ASSETS, "textures", "block", "costume_table")
    for name, im in [("top", top), ("side", side), ("front", front), ("bottom", bottom)]:
        save(im, os.path.join(tex, name + ".png"))


def item_textures():
    """A folded costume: the cloth (tinted primary) and its trim, collar and belt (tinted secondary)."""
    cloth = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    trim = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rng = random.Random("costume_item")
    # a folded shirt seen from the front: shoulders, sleeves folded in, the body square
    for y in range(3, 14):
        for x in range(2, 14):
            if y < 5 and not (4 <= x <= 11):
                continue
            edge = x in (2, 13) or y in (3, 13)
            shade = (196 if edge else 236) + rng.randint(-6, 6)
            cloth.putpixel((x, y), (shade, shade, shade, 255))
    for (x, y) in [(6, 3), (7, 4), (8, 4), (9, 3), (7, 3), (8, 3)]:
        cloth.putpixel((x, y), (0, 0, 0, 0))
        trim.putpixel((x, y), (240, 240, 240, 255))
    for (x, y) in [(5, 3), (10, 3), (6, 4), (9, 4), (7, 5), (8, 5)]:
        trim.putpixel((x, y), (225, 225, 225, 255))
    for x in range(3, 13):
        trim.putpixel((x, 10), (232, 232, 232, 255))
        trim.putpixel((x, 11), (210, 210, 210, 255))
    for y in range(5, 13):
        trim.putpixel((2, y), (220, 220, 220, 255))
        trim.putpixel((13, y), (220, 220, 220, 255))
    tex = os.path.join(ASSETS, "textures", "item")
    save(cloth, os.path.join(tex, "costume.png"))
    save(trim, os.path.join(tex, "costume_trim.png"))


def json_files():
    write(os.path.join(ASSETS, "blockstates", "costume_table.json"),
          {"variants": {"": {"model": NS + ":block/costume_table"}}})
    t = NS + ":block/costume_table/"
    write(os.path.join(ASSETS, "models", "block", "costume_table.json"), {
        "parent": "minecraft:block/cube",
        "textures": {"particle": t + "front", "north": t + "front", "south": t + "front", "east": t + "side",
                     "west": t + "side", "up": t + "top", "down": t + "bottom"}})
    write(os.path.join(ASSETS, "items", "costume_table.json"),
          {"model": {"type": "minecraft:model", "model": NS + ":block/costume_table"}})
    write(os.path.join(ASSETS, "models", "item", "costume.json"), {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": NS + ":item/costume", "layer1": NS + ":item/costume_trim"}})
    write(os.path.join(ASSETS, "items", "costume.json"), {"model": {
        "type": "minecraft:model", "model": NS + ":item/costume",
        "tints": [{"type": "minecraft:custom_model_data", "index": 0, "default": 0x3C44AA},
                  {"type": "minecraft:custom_model_data", "index": 1, "default": 0xF9FFFE}]}})
    write(os.path.join(DATA, "recipe", "costume_table.json"), {
        "type": "minecraft:crafting_shaped", "category": "misc",
        "key": {"W": "#minecraft:wool", "L": "minecraft:leather", "M": "minecraft:loom", "C": "minecraft:crafting_table"},
        "pattern": ["WLW", "LML", "WCW"],
        "result": {"id": NS + ":costume_table"}})
    write(os.path.join(DATA, "loot_table", "blocks", "costume_table.json"), {
        "type": "minecraft:block", "random_sequence": NS + ":blocks/costume_table",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": NS + ":costume_table"}],
                   "condition": {"type": "minecraft:survives_explosion"}}]})


def pattern_item():
    """The Costume Pattern's item texture: a folded paper pattern with chalk lines and a tailor's pin."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rng = random.Random("costume_pattern")
    outline = (74, 58, 40, 255)
    for y in range(2, 14):
        for x in range(3, 13):
            edge = x in (3, 12) or y in (2, 13)
            if edge:
                im.putpixel((x, y), outline)
                continue
            shade = 226 + rng.randint(-8, 8)
            im.putpixel((x, y), (shade, shade - 14, shade - 52, 255))
    # the fold: a diagonal crease across the lower right corner
    for k in range(4):
        im.putpixel((12 - k, 9 + k), (186, 168, 128, 255))
    im.putpixel((11, 12), (206, 188, 146, 255))
    # chalk lines: a sleeve curve, a seam and a hem
    chalk = (250, 250, 244, 255)
    for x in range(5, 11):
        im.putpixel((x, 5 + (1 if 6 <= x <= 8 else 0)), chalk)
    for y in range(7, 12):
        im.putpixel((7, y), chalk)
    for x in range(5, 10):
        im.putpixel((x, 11), chalk)
    # a pin
    im.putpixel((10, 7), (214, 70, 70, 255))
    im.putpixel((9, 8), (200, 200, 205, 255))
    save(im, os.path.join(ASSETS, "textures", "item", "costume_pattern.png"))
    write(os.path.join(ASSETS, "models", "item", "costume_pattern.json"), {
        "parent": "minecraft:item/generated", "textures": {"layer0": NS + ":item/costume_pattern"}})
    write(os.path.join(ASSETS, "items", "costume_pattern.json"), {"model": {"type": "minecraft:model", "model": NS + ":item/costume_pattern"}})


if __name__ == "__main__":
    table_textures()
    pattern_item()
    json_files()

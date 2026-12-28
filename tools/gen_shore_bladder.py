"""Fathom's air bladders (farshore/ShoreBladder): the cluster that grows under the weed, the bladder itself, their loot and their names.

    python3 -I tools/gen_shore_bladder.py [preview.png]
"""
import json
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
NS = "jaymospowers"
ASSETS, DATA = os.path.join(RES, "assets", NS), os.path.join(RES, "data", NS)
# dark to light: the weed's own olive, and the pale skin of what's full of air
STALK = [(46, 58, 30), (72, 88, 40), (102, 118, 54)]
SKIN = [(74, 92, 48), (118, 138, 66), (164, 180, 92), (206, 216, 140), (238, 244, 200)]


def write(path, what):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf8", newline="\n") as f:
        json.dump(what, f, indent=2, ensure_ascii=False)
        f.write("\n")


def ball(im, cx, cy, rx, ry):
    """One bladder, lit from the upper left, with a rim and a spark on it."""
    for y in range(16):
        for x in range(16):
            u, v = (x - cx) / rx, (y - cy) / ry
            r = u * u + v * v
            if r > 1.0:
                continue
            lit = 0.55 - 0.38 * u - 0.45 * v
            i = 0 if r > 0.72 and lit < 0.6 else 1 if lit < 0.34 else 2 if lit < 0.72 else 3
            im.putpixel((x, y), SKIN[i] + (255,))
    sx, sy = round(cx - rx * 0.4), round(cy - ry * 0.42)
    if 0 <= sx < 16 and 0 <= sy < 16:
        im.putpixel((sx, sy), SKIN[4] + (255,))


def cluster():
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        x = 7 + (1 if 3 < y < 8 else 0) - (1 if y > 12 else 0)
        im.putpixel((x, y), STALK[1 + (y % 3 == 0)] + (255,))
        im.putpixel((x + 1, y), STALK[0] + (255,))
    for x, y, c in ((4, 4, 1), (5, 3, 2), (11, 9, 1), (10, 10, 1), (4, 11, 1), (5, 12, 0), (11, 2, 1), (10, 3, 1)):
        im.putpixel((x, y), STALK[c] + (255,))
    for b in ((3.4, 6.4, 2.6, 2.9), (12.2, 5.0, 2.4, 2.7), (12.0, 11.8, 2.9, 3.1), (4.2, 13.2, 2.3, 2.5), (7.6, 9.6, 2.0, 2.2)):
        ball(im, *b)
    return im


def bladder():
    im = Image.new("RGBA", (16, 16))
    for x, y, c in ((12, 1, 1), (11, 2, 2), (11, 3, 1), (10, 4, 1), (12, 2, 0), (13, 1, 2)):
        im.putpixel((x, y), STALK[c] + (255,))
    ball(im, 7.4, 9.0, 5.2, 5.6)
    for x, y in ((9, 12), (10, 11), (8, 13)):
        im.putpixel((x, y), SKIN[1] + (255,))
    im.putpixel((6, 6), SKIN[4] + (255,))
    return im


def main():
    block, item = cluster(), bladder()
    block.save(os.path.join(ASSETS, "textures", "block", "weed_bladders.png"))
    item.save(os.path.join(ASSETS, "textures", "item", "air_bladder.png"))
    write(os.path.join(ASSETS, "models", "block", "weed_bladders.json"), {"parent": "minecraft:block/cross", "textures": {"cross": NS + ":block/weed_bladders"}})
    write(os.path.join(ASSETS, "blockstates", "weed_bladders.json"), {"variants": {"": {"model": NS + ":block/weed_bladders"}}})
    write(os.path.join(ASSETS, "models", "item", "air_bladder.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": NS + ":item/air_bladder"}})
    write(os.path.join(ASSETS, "items", "air_bladder.json"), {"model": {"type": "minecraft:model", "model": NS + ":item/air_bladder"}})
    write(os.path.join(DATA, "loot_table", "blocks", "weed_bladders.json"), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": NS + ":air_bladder", "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 1, "max": 3}}, {"type": "minecraft:explosion_decay"}]}]}],
        "random_sequence": NS + ":blocks/weed_bladders"})
    write(os.path.join(ASSETS, "lang", "parts", "far_shore_weed.json"), {
        "block.jaymospowers.weed_bladders": "Weed Bladders", "item.jaymospowers.air_bladder": "Air Bladder"})
    if len(sys.argv) > 1:
        out = Image.new("RGBA", (16 * 24 + 8, 16 * 12), (31, 122, 120, 255))
        for i, im in enumerate((block, item)):
            big = im.resize((192, 192), Image.NEAREST)
            out.paste(big, (i * 200, 0), big)
        out.save(sys.argv[1])


main()

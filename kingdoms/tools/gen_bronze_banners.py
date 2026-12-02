"""The Pillared folk's three banner patterns (owl, horse-man, legion chevron), drawn here as pixel grids.

Writes, for each pattern: the banner and shield pattern textures (64x64, LA, white), its 16x16 item icon, and its
data (banner_pattern + pattern_item tag) and item/model JSON. Run from anywhere: python3 kingdoms/tools/gen_bronze_banners.py
"""
import json
import os
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
ASSETS = os.path.join(ROOT, "assets", "jaymoskingdoms")
DATA = os.path.join(ROOT, "data", "jaymoskingdoms")
NS = "jaymoskingdoms"

# '#' solid, '+' a little see-through (the cloth shows faintly), '.' none. Banner grids are 20 wide (the banner face).
BANNER = {
    "owl": (11, """
....#..........#....
....##........##....
....############....
...##############...
...##...####...##...
...#.....##.....#...
...#..#..##..#..#...
...#.....##.....#...
...##...#..#...##...
....#####..#####....
....######.#####....
....############....
...##.########.##...
...##.+.+..+.+.##...
...##.########.##...
...##.+.+..+.+.##...
....#.########.#....
....############....
......#.#..#.#......
..################..
"""),
    "horseman": (9, """
............##...#..
...........####..#..
...........####..#..
............##...#..
..........#####.##..
.........#######.#..
.........##.###..#..
..........#####..#..
...........###...#..
..##......####...#..
.##..#########...#..
.#.###########......
.#.############.....
.#.############.....
...###########......
...####.....###.....
...##.#.....#.##....
...#..#.....#..#....
..##..##...##..##...
"""),
    "legion_chevron": (10, """
.........##.........
........####........
.......######.......
......###..###......
.....###....###.....
....###......###....
...###...##...###...
..###...####...###..
.###...######...###.
###...###..###...###
##...###....###...##
#...###......###...#
...###........###...
..###..........###..
"""),
}
# shield face is 12 wide
SHIELD = {
    "owl": (6, """
..#......#..
..########..
.###.##.###.
.#..#..#..#.
.###.##.###.
..###..###..
..########..
.##.#..#.##.
.##.####.##.
..########..
...#.##.#...
.##########.
"""),
    "horseman": (5, """
.......#..#.
......###.#.
.......#..#.
......####..
......###.#.
.......##.#.
.#....###...
#.#######...
#.########..
..########..
..##....##..
..#.#...#.#.
.##.##.##.##
"""),
    "legion_chevron": (6, """
.....##.....
....####....
...##..##...
..##.##.##..
.##.####.##.
##.##..##.##
#.##....##.#
.##......##.
##........##
"""),
}
ICON = {
    # the paper icon, vanilla-style: a parchment square with the motif in brown
    "owl": """
.#....#.
.######.
##.##.##
#.#..#.#
##.##.##
.######.
#.#..#.#
.######.
""",
    "horseman": """
.....#.#
....##.#
.....#.#
....###.
#.#####.
.######.
.#....#.
##...##.
""",
    "legion_chevron": """
...##...
..####..
.##..##.
##.##.##
#.####.#
.##..##.
##....##
#......#
""",
}
NAMES = {"owl": "Owl", "horseman": "Horse-man", "legion_chevron": "Legion Chevron"}
COLOURS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple",
           "blue", "brown", "green", "red", "black"]


def grid(text):
    return [line for line in text.strip("\n").split("\n")]


def paint(img, rows, x0, y0, mirror=False):
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c == ".":
                continue
            px = x0 + (len(row) - 1 - x if mirror else x)
            img.putpixel((px, y0 + y), (235, 255 if c == "#" else 191))


def banner(name):
    top, text = BANNER[name]
    rows = grid(text)
    assert all(len(r) == 20 for r in rows), name
    img = Image.new("LA", (64, 64), (0, 0))
    paint(img, rows, 1, 1 + top)  # front face: (1,1) 20x40
    paint(img, rows, 22, 1 + top, mirror=True)  # back face, seen from behind
    return img


def shield(name):
    top, text = SHIELD[name]
    rows = grid(text)
    assert all(len(r) == 12 for r in rows), name
    img = Image.new("LA", (64, 64), (0, 0))
    paint(img, rows, 1, 1 + top)  # face: (1,1) 12x22
    return img


PAPER = (222, 207, 170, 255)
PAPER_DARK = (178, 160, 120, 255)
INK = (112, 68, 49, 255)


def icon(name):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(2, 14):
        for x in range(2, 14):
            img.putpixel((x, y), PAPER)
    for i in range(2, 14):
        img.putpixel((i, 13), PAPER_DARK)
        img.putpixel((13, i), PAPER_DARK)
    for y, row in enumerate(grid(ICON[name])):
        for x, c in enumerate(row):
            if c == "#":
                img.putpixel((4 + x, 4 + y), INK)
    return img


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def main():
    for name in BANNER:
        save(banner(name), os.path.join(ASSETS, "textures", "entity", "banner", name + ".png"))
        save(shield(name), os.path.join(ASSETS, "textures", "entity", "shield", name + ".png"))
        save(icon(name), os.path.join(ASSETS, "textures", "item", name + "_banner_pattern.png"))
        item = name + "_banner_pattern"
        write_json(os.path.join(ASSETS, "items", item + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{item}"}})
        write_json(os.path.join(ASSETS, "models", "item", item + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{item}"}})
        write_json(os.path.join(DATA, "banner_pattern", name + ".json"), {"asset_id": f"{NS}:{name}", "translation_key": f"block.{NS}.banner.{name}"})
        write_json(os.path.join(DATA, "tags", "banner_pattern", "pattern_item", name + ".json"), {"values": [f"{NS}:{name}"]})


def lang():
    """The lang entries, for kingdoms' lang part."""
    out = {}
    for name, title in NAMES.items():
        out[f"item.{NS}.{name}_banner_pattern"] = f"{title} Banner Pattern"
        out[f"item.{NS}.{name}_banner_pattern.desc"] = title
        for c in COLOURS:
            out[f"block.{NS}.banner.{name}.{c}"] = c.replace("_", " ").title() + " " + title
    return out


if __name__ == "__main__":
    main()

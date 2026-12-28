#!/usr/bin/env python3
"""Draws the Farwatch's sigil wreaths (docs/Farwatch-Wreaths-Plan.md): each wreath's 16x16 item icon with its model files, and its
powers' 16x16 skill-bar icons. Every pixel is our own. The wreath over the chest and its suit are drawn from
client/wreaths/WreathSuitMesh, not from a texture.

Run from the repo root: python tools/gen_sigil_wreaths.py [preview.png]
"""
import json
import math
import sys
from pathlib import Path

from PIL import Image

POWERS = Path("src/main/resources/assets/jaymospowers")
SPELLS = Path("kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell")

# the sigil's light, dark to white
WREATH = {"1": "0d3566", "2": "2b86e0", "3": "7cc6ff", "4": "eafaff"}
# the mark in the middle; the border round it is plaited(), the same two waves as over the chest
WREATHS = {
    "azure_hope": ["..44..", "..44..", ".4334.", "433334", "431134", ".4444."],
}


def plaited(mark):
    """The 16x16 rows of a wreath of two plaited waves with mark in it."""
    rows = [["."] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            r, a = math.hypot(x - 7.5, y - 7.5), math.atan2(y - 7.5, x - 7.5)
            wave = 0.95 * math.sin(a * 6)
            if abs(r - 6.6 - wave) < 0.62:
                rows[y][x] = "4"
            elif abs(r - 6.6 + wave) < 0.72:
                rows[y][x] = "2"
    for y, row in enumerate(mark):
        for x, key in enumerate(row):
            if key != ".":
                rows[y + 5][x + 5] = key
    return ["".join(row) for row in rows]


ICON = {".": "0a1a30", "1": "143a6e", "2": "1f66b8", "3": "3ba4ff", "4": "8fd0ff", "5": "e2f6ff"}
ICONS = {
    # a falling drop with a cross of light in it
    "move_wreath_hope_mend": [
        "................", ".......22.......", "......2332......", "......2332......", ".....233332.....", ".....233332.....",
        "....23355332....", "....23355332....", "...2335555332...", "...2335555332...", "...2333553332...", "...2333553332...",
        "....23333332....", ".....222222.....", "................", "................",
    ],
    # a figure standing in a ring on the ground
    "move_wreath_hope_sanctuary": [
        "................", "................", ".......55.......", ".......55.......", "......4554......", ".....4.55.4.....",
        ".......55.......", ".......44.......", "....33344333....", "..33...44...33..", ".3....4..4....3.", ".3............3.",
        "..33........33..", "....33333333....", "................", "................",
    ],
    # a shot bent back off a curved wall of water
    "move_wreath_hope_ward": [
        "................", "...23...........", "....33..........", ".....34.....5...", ".....234...5....", "......34..5.....",
        "......345555555.", "......34..5.....", "......34...5....", "......34....5...", "......34........", ".....234........",
        ".....34.........", "....33..........", "...23...........", "................",
    ],
    # somebody in a suit of light, a sigil on the chest
    "move_wreath_suit": [
        "................", "......1111......", "......1111......", "......1111......", "....44411444....", "...4422222244...", "...4225555224...",
        "...4225225224...", "...4225555224...", "...44.2222.44...", "...33.3333.33...", "......2442......", "......2..2......", "......4..4......",
        ".....42..24.....", "................",
    ],
    # a wave going over
    "move_wreath_hope_cleanse": [
        "................", "............5...", "....4444....55..", "...455554.......", "..45333354..5...", "..4333..34......",
        ".43332...4......", ".43322..34...4..", ".4332..........4", "43332.......4...", "433322.....44..4", "4333322...4334.4",
        "43333332243333.3", "2333333333333332", "1222222222222221", "................",
    ],
}


def paint(rows, colours):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key in colours:
                img.putpixel((x, y), tuple(bytes.fromhex(colours[key])) + (255,))
    return img


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    drawn = []
    for name, rows in WREATHS.items():
        drawn.append(paint(plaited(rows), WREATH))
        drawn[-1].save(POWERS / "textures/item/bauble" / f"{name}.png")
        write(POWERS / "models/item" / f"{name}.json",
              {"parent": "minecraft:item/generated", "textures": {"layer0": f"jaymospowers:item/bauble/{name}"}})
        write(POWERS / "items" / f"{name}.json", {"model": {"type": "minecraft:model", "model": f"jaymospowers:item/{name}"}})
    for name, rows in ICONS.items():
        drawn.append(paint(rows, ICON))
        drawn[-1].save(SPELLS / f"{name}.png")
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (len(drawn) * 168 + 8, 176), (139, 139, 139, 255))
        for i, img in enumerate(drawn):
            sheet.alpha_composite(img.resize((160, 160), Image.NEAREST), (8 + i * 168, 8))
        sheet.save(sys.argv[1])


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Draws the Farwatch's star-iron rings (docs/Farwatch-Rings-Plan.md): each ring's 16x16 item icon with its model files, and its
powers' 16x16 skill-bar icons. Every pixel is our own. Stand-ins until the finished art comes.

The worn look is tools/gen_worn_looks.py's. Run from the repo root: python tools/gen_watch_rings.py [preview.png]
"""
import json
import sys
from pathlib import Path

from PIL import Image

POWERS = Path("src/main/resources/assets/jaymospowers")
SPELLS = Path("kingdoms/src/main/resources/assets/jaymoskingdoms/textures/spell")

# star iron, dark to light; then the stone's water, dark to light
RING = {
    "a": "23252e", "b": "3a3e4b", "c": "575d6e", "d": "7f879a", "e": "a9b2c4",
    "1": "143a6e", "2": "1f66b8", "3": "3ba4ff", "4": "8fd0ff", "5": "e2f6ff",
}
# a drop held in a curling wave, on a band of star iron
RINGS = {
    "azure_hope": [
        "................",
        ".......1........",
        "......131.......",
        "......1431..11..",
        ".....154321.121.",
        ".....143321..12.",
        ".....1233211122.",
        "....b1122222221.",
        "...bdc1111111b..",
        "..bed......bcdb.",
        "..bd........bcb.",
        "..bd........acb.",
        "..acb......acba.",
        "...acbbbbbbcba..",
        "....aabccbba....",
        "......aaaa......",
    ],
}

ICON = {".": "0a1a30", "1": "143a6e", "2": "1f66b8", "3": "3ba4ff", "4": "8fd0ff", "5": "e2f6ff"}
ICONS = {
    # a falling drop with a cross of light in it
    "move_ring_hope_mend": [
        "................", ".......22.......", "......2332......", "......2332......", ".....233332.....", ".....233332.....",
        "....23355332....", "....23355332....", "...2335555332...", "...2335555332...", "...2333553332...", "...2333553332...",
        "....23333332....", ".....222222.....", "................", "................",
    ],
    # a figure standing in a ring on the ground
    "move_ring_hope_sanctuary": [
        "................", "................", ".......55.......", ".......55.......", "......4554......", ".....4.55.4.....",
        ".......55.......", ".......44.......", "....33344333....", "..33...44...33..", ".3....4..4....3.", ".3............3.",
        "..33........33..", "....33333333....", "................", "................",
    ],
    # a shot bent back off a curved wall of water
    "move_ring_hope_ward": [
        "................", "...23...........", "....33..........", ".....34.....5...", ".....234...5....", "......34..5.....",
        "......345555555.", "......34..5.....", "......34...5....", "......34....5...", "......34........", ".....234........",
        ".....34.........", "....33..........", "...23...........", "................",
    ],
    # a wave going over
    "move_ring_hope_cleanse": [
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
    for name, rows in RINGS.items():
        drawn.append(paint(rows, RING))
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

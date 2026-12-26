#!/usr/bin/env python3
"""Draws the drops and dust that rise under a falling world (Powers, client RisingDrops) and their sprite lists.

A drop is a pale streak one or two pixels wide with a bright head at the top, since it's falling up; dust is a speck. White,
so the game can tint the dust by the ground it came off. Every pixel is set here.
Run from the repository root: python3 tools/rising_drop_assets.py
"""
import json
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers")
# '#' the bright head, '+' water, '-' its thin tail, '.' clear
COLOURS = {"#": (240, 250, 255, 255), "+": (176, 212, 232, 235), "-": (140, 186, 214, 150)}
DROPS = {
    "rising_drop_0": ("...#....", "...#....", "...+....", "...+....", "...+....", "...-....", "...-....", "........"),
    "rising_drop_1": ("........", "...##...", "...#+...", "...++...", "...+-...", "...-....", "........", "........"),
    "rising_drop_2": ("........", "........", "....#...", "....+...", "....+...", "....-...", "........", "........"),
}
DUST = {
    "rising_dust_0": ("........", "........", "........", "...##...", "...##...", "........", "........", "........"),
    "rising_dust_1": ("........", "........", "...#....", "..###...", "...##...", "........", "........", "........"),
}


def main():
    folder = os.path.join(ROOT, "textures", "particle", "wet")
    for kind, frames in (("rising_drop", DROPS), ("rising_dust", DUST)):
        for name, rows in frames.items():
            im = Image.new("RGBA", (8, 8), (0, 0, 0, 0))
            for y, row in enumerate(rows):
                for x, ch in enumerate(row):
                    if ch != ".":
                        im.putpixel((x, y), (255, 255, 255, 255) if kind == "rising_dust" else COLOURS[ch])
            im.save(os.path.join(folder, name + ".png"))
        with open(os.path.join(ROOT, "particles", kind + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump({"textures": ["jaymospowers:wet/" + name for name in frames]}, f)
            f.write("\n")


if __name__ == "__main__":
    main()

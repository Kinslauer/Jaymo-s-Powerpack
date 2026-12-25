#!/usr/bin/env python3
"""Draws Kingdoms' Crude Log Hook item texture (jaymoskingdoms:crude_log_hook), original 16x16 pixel art.

The recipe's four parts: a knuckled bone bent into a hook, laid across the top of a stick, bound on with string,
with a knapped flint point at the hook's tip. Held like a pick (handheld model).

    python3 tools/crude_log_hook_art.py
"""
from pathlib import Path

from PIL import Image

OUT = (Path(__file__).resolve().parent.parent
       / "kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/crude_log_hook.png")

PALETTE = {
    ".": (0, 0, 0, 0),
    # bone, light to outline
    "w": (240, 234, 212, 255), "b": (214, 203, 168, 255), "s": (170, 157, 121, 255), "d": (100, 89, 66, 255),
    # stick
    "L": (137, 103, 39, 255), "M": (104, 78, 30, 255), "K": (56, 41, 14, 255),
    # flint
    "e": (176, 176, 186, 255), "f": (118, 117, 127, 255), "g": (78, 77, 86, 255), "h": (38, 37, 43, 255),
    # string
    "r": (232, 233, 236, 255), "q": (142, 144, 154, 255),
}

ROWS = [
    "................",
    ".........dddd...",
    "...dd..ddwwbbd..",
    "..dwwddwwbbsbbd.",
    "..dbwwwbbsddsbsd",
    "..dwbrqbsd..dbsd",
    "...ddqrqd...hbsh",
    ".....LqrK..hefgh",
    "....LMKqr..hefh.",
    "...LMK....hefh..",
    "..LMK.....hgh...",
    ".LMK......hh....",
    "LMK.............",
    "MK..............",
    "................",
    "................",
]


def main():
    assert len(ROWS) == 16 and all(len(r) == 16 for r in ROWS)
    im = Image.new("RGBA", (16, 16))
    for y, row in enumerate(ROWS):
        for x, c in enumerate(row):
            im.putpixel((x, y), PALETTE[c])
    im.save(OUT)
    print(f"wrote {OUT}")


if __name__ == "__main__":
    main()

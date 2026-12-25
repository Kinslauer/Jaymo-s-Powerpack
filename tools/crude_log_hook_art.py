#!/usr/bin/env python3
"""Draws Kingdoms' Crude Log Hook item texture (jaymoskingdoms:crude_log_hook), original 16x16 pixel art.

A stick handle, a bent bone hook lashed on with string, and a knapped flint point at the hook's tip, the recipe's
four parts. Held like a pick (handheld model). Replaces the tinted Sable Trees stand-in.

    python3 tools/crude_log_hook_art.py
"""
from pathlib import Path

from PIL import Image

OUT = (Path(__file__).resolve().parent.parent
       / "kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/crude_log_hook.png")

PALETTE = {
    ".": (0, 0, 0, 0),
    # bone
    "w": (238, 232, 208, 255), "b": (212, 201, 166, 255), "s": (165, 153, 118, 255), "d": (104, 94, 70, 255),
    # stick
    "L": (156, 118, 52, 255), "M": (116, 87, 36, 255), "K": (66, 48, 20, 255),
    # flint
    "e": (198, 197, 206, 255), "f": (156, 154, 163, 255), "g": (102, 101, 110, 255), "h": (48, 47, 54, 255),
    # string
    "r": (224, 227, 234, 255), "q": (140, 143, 153, 255),
}

ROWS = [
    "................",
    "...........ddd..",
    "..........dwwbd.",
    ".........dwbssbd",
    ".........dwbddsd",
    "........dwbd..rq",
    ".......dwbd..hef",
    "......qrMd..hfgh",
    ".....rKrq..hfh..",
    "....LMrq...h....",
    "...LMK..........",
    "..LMK...........",
    ".LMK............",
    "LMK.............",
    "MK..............",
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

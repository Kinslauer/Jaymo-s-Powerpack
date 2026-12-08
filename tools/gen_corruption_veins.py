#!/usr/bin/env python3
"""Draws the corruption look's skin-shaped overlays (Powers' client CorruptionLook), one per stage of the power's corruption
meter, on the 64x64 player skin layout, clear everywhere but the veins:

    veins_1.png   a quarter: shadows under the eyes
    veins_2.png   a half: veins up the hands and forearms
    veins_3.png   three quarters: up the whole arms, over the shoulders and up the neck
    veins_4.png   corrupted: across the face and chest too, the eyes dark
    bright.png    purified: the eyes and a few fine lines up the forearms, drawn lit and tinted the power's colour

Two shades of bruise-violet (the Toxic veins' own), hand-placed paths so the arms look alike on every run.
python3 tools/gen_corruption_veins.py
"""
import random
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymospowers/textures/entity/corruption"
DARK, LIGHT = (36, 28, 48, 255), (58, 46, 74, 255)
BRIGHT, BRIGHT_SOFT = (255, 255, 255, 255), (200, 200, 200, 255)

# the base layer's arm faces (x0, y0, width) with 12 rows each: right arm, then left arm; outer, front, inner, back
ARM_FACES = [(40, 20, 4), (44, 20, 4), (48, 20, 4), (52, 20, 4), (32, 52, 4), (36, 52, 4), (40, 52, 4), (44, 52, 4)]
EYES = [(9, 12), (10, 12), (13, 12), (14, 12)]


def walk(px, rnd, x0, y0, w, top, colour, branch=True):
    """One vein from the hand (the face's bottom row) up to row {top} of the face, wandering a pixel at a time."""
    x = rnd.randrange(w)
    for row in range(11, top - 1, -1):
        px[x0 + x, y0 + row] = colour
        if rnd.random() < 0.4:
            x = max(0, min(w - 1, x + rnd.choice((-1, 1))))
            px[x0 + x, y0 + row] = colour
        if branch and row < 9 and rnd.random() < 0.18:
            bx = max(0, min(w - 1, x + rnd.choice((-1, 1))))
            px[x0 + bx, y0 + row - 1] = LIGHT if colour == DARK else colour


def arms(px, rnd, top, colour=DARK, lines=1):
    for x0, y0, w in ARM_FACES:
        for _ in range(lines):
            walk(px, rnd, x0, y0, w, top, colour)


def stage(n):
    rnd = random.Random(1306 + n)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    # (a quarter) the shadows under the eyes, every stage
    for x in (9, 10, 13, 14):
        px[x, 13] = LIGHT
    if n >= 2:
        arms(px, rnd, 5)
    if n >= 3:
        rnd = random.Random(2306)
        arms(px, rnd, 0, LIGHT)
        # over the shoulders (the arms' tops) and up the neck (the body's top rows, the head's sides low down)
        for x in (45, 46, 37, 38):
            px[x, 17 if x > 40 else 49] = DARK
        for x, y in ((21, 20), (22, 21), (26, 20), (25, 21), (0, 15), (1, 14), (7, 15), (16, 15), (17, 14), (23, 15)):
            px[x, y] = DARK
    if n >= 4:
        # across the face: up from the jaw to the eyes and the temples
        for x, y in ((8, 15), (9, 14), (8, 13), (8, 11), (15, 15), (14, 14), (15, 13), (15, 11), (11, 15), (12, 14)):
            px[x, y] = DARK
        for x, y in ((9, 15), (14, 15), (8, 10), (15, 10)):
            px[x, y] = LIGHT
        # and down the chest
        for x, y in ((23, 21), (23, 22), (24, 23), (24, 24), (23, 25), (25, 25), (22, 26), (25, 27)):
            px[x, y] = DARK
        for x, y in EYES:
            px[x, y] = (14, 8, 18, 255)
    return im


def bright():
    rnd = random.Random(4306)
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    for x, y in EYES:
        px[x, y] = BRIGHT
    for x0, y0, w in ARM_FACES[1::2]:
        walk(px, rnd, x0, y0, w, 7, BRIGHT_SOFT, branch=False)
    return im


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for n in range(1, 5):
        stage(n).save(OUT / f"veins_{n}.png")
    bright().save(OUT / "bright.png")


if __name__ == "__main__":
    main()

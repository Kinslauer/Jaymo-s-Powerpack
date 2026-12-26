#!/usr/bin/env python3
"""Draws the heart of a falling world (Powers power.zfighter.incursion.HeartBlock): black rock split with fire, beating.

falling_heart.png is it open, eight frames of a slow beat; falling_heart_sealed.png is it sealed, its cracks all but out.
Run: python3 tools/gen_falling_heart.py
"""
import os
import random

from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "block")
ROCK = ((20, 14, 18), (32, 23, 28), (46, 34, 38), (60, 46, 48))
FIRE = ((74, 18, 18), (140, 32, 22), (208, 68, 30), (255, 150, 62), (255, 226, 150))
# how hot each frame of a beat is: two quick thumps, then rest
BEAT = (1, 2, 3, 2, 3, 2, 1, 1)
# the cracks, by hand: 1 a hair, 2 a crack, 3 its core
CRACKS = (
    "0010000000000100",
    "0012000000001200",
    "0001200000012000",
    "0000220000120010",
    "1100123002300120",
    "0121012332101200",
    "0001223333222000",
    "0000123333310000",
    "0000133333321000",
    "0002233333122100",
    "0021012321001210",
    "0210002300000121",
    "1200012200000010",
    "1000120120000000",
    "0000200012000000",
    "0001100001200000",
)


def frame(heat):
    rng = random.Random(7)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            edge = x in (0, 15) or y in (0, 15)
            rock = rng.choice((0, 1, 1, 2)) + (1 if (x + 2 * y) % 7 == 0 else 0) - (1 if edge else 0)
            crack = int(CRACKS[y][x])
            near = max(int(CRACKS[b][a]) for a in range(max(0, x - 1), min(16, x + 2)) for b in range(max(0, y - 1), min(16, y + 2)))
            if crack and crack + heat > 1:
                colour = FIRE[min(4, crack + heat - 2)]
            elif near == 3 and heat > 1:
                colour = FIRE[0]
            else:
                colour = ROCK[max(0, min(3, rock))]
            img.putpixel((x, y), colour + (255,))
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    strip = Image.new("RGBA", (16, 16 * len(BEAT)))
    for i, heat in enumerate(BEAT):
        strip.paste(frame(heat), (0, 16 * i))
    strip.save(os.path.join(OUT, "falling_heart.png"))
    with open(os.path.join(OUT, "falling_heart.png.mcmeta"), "w") as f:
        f.write('{\n  "animation": {\n    "frametime": 4\n  }\n}\n')
    frame(0).save(os.path.join(OUT, "falling_heart_sealed.png"))


if __name__ == "__main__":
    main()

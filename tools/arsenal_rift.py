"""Paint the Riftstrider skin and the four tapered tears on each wing."""
from pathlib import Path
from random import Random

from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/jaymospowers/textures/entity"
rng = Random(197)
dark = ["#110e1b", "#191528", "#211b34", "#2d2444", "#443364", "#63498b"]
rift = ["#6736a8", "#a554ec", "#e790ff", "#ffddff"]
skin = Image.new("RGBA", (64, 64))
wings = Image.new("RGBA", (64, 48))


def paint(image, x, y, color):
    image.paste(color, (x, y, x + 1, y + 1))


# Keep the outer skin layers clear. Alternating bands frame a slit through the sternum.
for u, v, w, h in [(0, 0, 32, 16), (0, 16, 56, 16), (16, 48, 32, 16)]:
    for y in range(h):
        for x in range(w):
            paint(skin, u + x, v + y, dark[rng.choice([0, 1, 1, 2])])
for x in range(8):
    edge = min(x, 7 - x)
    paint(skin, 8 + x, 8, dark[3])
    paint(skin, 8 + x, 9 + edge // 2, dark[2])
    if edge < 3:
        paint(skin, 8 + x, 12, rift[[1, 3, 2][edge]])
    for y in range(12):
        color = dark[1]
        if y in (edge, edge + 3, edge + 6):
            color = dark[4 if y == edge else 3]
        if edge == 3 and 2 <= y <= 8:
            color = rift[3 - abs(y - 5)]
        if edge == 2 and y in (4, 5, 6):
            color = rift[1]
        paint(skin, 20 + x, 20 + y, color)
        paint(skin, 32 + x, 20 + y, dark[4 if edge == 3 or y == edge else 1])
for u, v in [(40, 16), (32, 48), (0, 16), (16, 48)]:
    for x in range(16):
        for y in (0, 1, 6, 10):
            paint(skin, u + x, v + 4 + y, dark[4 if y in (0, 6) else 3])
        if x % 4 == 1:
            for y in range(7, 12):
                paint(skin, u + x, v + 4 + y, rift[1 if y == 11 else 0])
for i, (length, height) in enumerate([(21, 7), (19, 7), (16, 6), (12, 5)]):
    for x in range(length):
        cut = min(height, 1 + round((height - 1) * (length - 1 - x) / (length * 0.55)))
        for y in range(cut):
            color = dark[2 + (x + y + i) % 2]
            if y == 0:
                color = dark[4]
            if y == cut - 2:
                color = dark[5]
            if y == cut - 1:
                color = rift[(x // 3 + i) % 3]
            if y == 2 and x in (4, 5, 9, length - 6):
                color = rift[3]
            for px in (1 + x, 2 + length + length - 1 - x):
                paint(wings, px, 8 * i + 1 + y, color)
        paint(wings, 1 + x, 8 * i, dark[5])
        if cut == height:
            paint(wings, length + 1 + x, 8 * i, rift[0])
for y in range(32, 42):
    for x in range(16):
        paint(wings, x, y, dark[4 if y == 39 else 2])
skin.save(OUT / "riftstrider.png")
wings.save(OUT / "riftstrider_wings.png")

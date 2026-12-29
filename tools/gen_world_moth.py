#!/usr/bin/env python3
"""Paints the Guttering's moth (textures/entity/world_moth.png, 256x128) to the cubes in client/past/WorldMothRenderer."""
import math
import random
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymospowers/textures/entity/world_moth.png"
random.seed(11)
im = Image.new("RGBA", (256, 128))
DUST = [(58, 50, 54), (92, 80, 80), (132, 118, 110), (170, 156, 142), (204, 194, 178)]


def tone(v):
    v = max(0.0, min(0.999, v)) * (len(DUST) - 1)
    a, b, t = DUST[int(v)], DUST[int(v) + 1], v - int(v)
    # (in steps, not a smear)
    t = round(t * 3) / 3
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def wing(u, v, w, d, spot, size):
    """The top and the underside of a wing w long (from its root) and d deep, with an eye on it."""
    grid = {}
    for x in range(w):
        for z in range(d):
            far = x / w
            edge = 0.5 + 0.44 * math.sin(math.pi * min(1.0, far * 0.85 + 0.2)) + 0.05 * math.sin(x * 0.9)
            across = z / d
            hole = across > 0.5 + edge / 2 or across < 0.5 - edge / 2 or far > 0.97 - 0.12 * abs(math.sin(z * 0.7))
            if hole or random.random() < 0.012 * far * 6 and far > 0.6:
                grid[x, z] = (0, 0, 0, 0)
                continue
            c = 0.72 - 0.35 * far + 0.10 * math.sin(far * 26 + across * 3) + random.uniform(-0.05, 0.05)
            # veins, out from the root
            for k in range(5):
                if abs(across - (0.5 + (k - 2) * 0.2 * (0.25 + far))) < 0.022:
                    c -= 0.28
            r = math.hypot(x - spot[0], (z - spot[1]) * 1.1)
            col = tone(c)
            if r < size:
                col = (22, 14, 18) if r > size * 0.78 else (196, 92, 36) if r > size * 0.5 else (36, 18, 20) if r > size * 0.22 else (255, 206, 120)
            grid[x, z] = col + (255,)
    for (x, z), c in grid.items():
        im.putpixel((u + d + x, v + z), c)
        im.putpixel((u + d + w + x, v + z), c)
    # the thin sides
    for i in range(2 * (w + d)):
        im.putpixel((u + i, v + d), (0, 0, 0, 0))


def box(u, v, w, h, d, base, bands=0.0):
    for x in range(2 * (w + d)):
        for y in range(d + h):
            if y < d and not d <= x < d + 2 * w:
                continue
            ring = math.sin(y * 1.3 if y < d else (x if x < d else 0) * 1.3) * bands
            fur = random.uniform(-0.1, 0.1)
            im.putpixel((u + x, v + y), tone(base + ring + fur - (0.18 * (y - d) / h if y >= d else 0)) + (255,))


wing(0, 0, 48, 32, (30, 13), 6.5)
wing(0, 34, 36, 26, (20, 14), 4.5)
box(0, 64, 10, 10, 14, 0.8)
box(50, 64, 8, 8, 18, 0.55, 0.16)
box(104, 64, 8, 7, 6, 0.7)
box(146, 64, 1, 1, 14, 0.25)
for x in range(134, 144):
    for y in range(64, 70):
        im.putpixel((x, y), random.choice([(255, 168, 60), (255, 206, 110), (240, 128, 40)]) + (255,))
OUT.parent.mkdir(parents=True, exist_ok=True)
im.save(OUT)

"""Writes the Black Reef as it hangs in its own dark (client/power/zfighter/sky/HollowSky.java): three square pictures of one ball, each a
face of it seen straight on, laid over each other in the game:

* `black_reef.png`: its hide, black and ridged;
* `black_reef_cracks.png`: where it has split over the star it swallowed, orange at the heart of a crack and red at its lips;
* `black_reef_veins.png`: the veins its heart sends light up, once every half minute (red; how bright is the game's business).

    python3 tools/gen_black_reef_sky.py

Everything outside the round of the ball is filled out from its rim, so no empty corner is ever sampled. A fixed seed: reruns match.
"""
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "environment")
SIZE = 256


def lattice(x, y, z, seed):
    h = (x * 374761393 + y * 668265263 + z * 1274126177 + seed * 1442695041) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    h ^= h >> 16
    return (h & 0xFFFF) / 65535.0


def value(p, seed):
    base = np.floor(p).astype(np.int64)
    f = p - base
    f = f * f * (3.0 - 2.0 * f)
    out = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[..., 0] if dx else 1 - f[..., 0]) * (f[..., 1] if dy else 1 - f[..., 1]) * (f[..., 2] if dz else 1 - f[..., 2])
                out = out + w * lattice(base[..., 0] + dx, base[..., 1] + dy, base[..., 2] + dz, seed)
    return out


def fbm(p, seed, octaves=4):
    total, weight, size = 0.0, 0.0, 1.0
    for i in range(octaves):
        total = total + size * value(p, seed + i * 17)
        weight += size
        p = p * 2.03
        size *= 0.5
    return total / weight


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def ball():
    """The way out of the ball's middle under each pixel (past the rim, the rim's)."""
    line = (np.arange(SIZE) + 0.5) / SIZE * 2.0 - 1.0
    x, y = np.meshgrid(line, -line)
    r = np.sqrt(x * x + y * y)
    over = np.maximum(r / 0.999, 1.0)
    x, y = x / over, y / over
    return np.stack([x, y, np.sqrt(np.maximum(0.0, 1.0 - x * x - y * y))], axis=-1)


def warped(p, scale, much, seed):
    q = p * scale
    push = np.stack([fbm(q + 11.0, seed, 3), fbm(q + 37.0, seed, 3), fbm(q + 71.0, seed, 3)], axis=-1) - 0.5
    return q + push * much


def lines(p, seed, wide, octaves=3):
    """Thin branching lines, 1 in the middle of one: where smooth noise crosses its middle."""
    n = fbm(p, seed, octaves)
    return 1.0 - np.clip(np.abs(n - 0.5) / wide, 0.0, 1.0)


def rgba(rgb, alpha):
    out = np.zeros((SIZE, SIZE, 4))
    out[..., :3] = rgb
    out[..., 3] = alpha
    return Image.fromarray(np.clip(np.rint(out), 0, 255).astype(np.uint8), "RGBA")


def main():
    n = ball()
    # its hide: plates pulled one over another
    land = fbm(warped(n, 2.6, 1.6, 5), 5, 5)
    ridge = lines(warped(n, 4.0, 2.2, 23), 23, 0.10, 4)
    fine = fbm(n * 34.0, 41, 2)
    grey = 13.0 + 26.0 * smooth(0.32, 0.72, land) + 20.0 * ridge ** 2 + 10.0 * (fine - 0.5)
    hide = np.stack([grey * 0.98, grey * 0.86, grey * 1.12], axis=-1)
    # darker toward the rim, with the least of an edge
    edge = 1.0 - n[..., 2]
    hide = hide * (1.0 - 0.55 * smooth(0.3, 1.0, edge))[..., None] + np.array([30.0, 10.0, 16.0]) * smooth(0.86, 1.0, edge)[..., None]
    rgba(hide, 255.0).save(os.path.join(OUT, "black_reef.png"))
    # the cracks over the star: a few, long, widest near one side of it
    q = warped(n, 1.5, 1.3, 83)
    near = smooth(-0.25, 0.75, n @ (np.array([0.35, -0.45, 0.82]) / np.linalg.norm([0.35, -0.45, 0.82])))
    split = lines(q, 83, 0.035, 4) * near
    heart, lip = smooth(0.55, 0.95, split), smooth(0.05, 0.6, split)
    colour = np.array([255.0, 60.0, 24.0]) + heart[..., None] * np.array([0.0, 120.0, 62.0])
    rgba(colour, 255.0 * np.maximum(heart, lip * 0.55)).save(os.path.join(OUT, "black_reef_cracks.png"))
    # its veins: a net of them, each thinner than the last
    veins = np.maximum(lines(warped(n, 2.4, 1.8, 101), 101, 0.030, 3), 0.75 * lines(warped(n, 5.2, 2.0, 131), 131, 0.045, 3))
    veins = np.maximum(veins, 0.45 * lines(warped(n, 10.5, 2.0, 151), 151, 0.06, 2))
    glow = np.maximum(smooth(0.2, 0.9, veins), 0.22 * smooth(0.0, 0.5, veins))
    rgba(np.array([255.0, 46.0, 38.0]) + smooth(0.7, 1.0, veins)[..., None] * np.array([0.0, 70.0, 60.0]), 255.0 * glow).save(os.path.join(OUT, "black_reef_veins.png"))


if __name__ == "__main__":
    main()

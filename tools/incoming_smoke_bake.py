"""Flatten Incoming's blast smoke sprites into plain particle frames for Jaymo's Kingdoms.

Incoming: Air Strikes & Nukes (ZentixUA, GNU GPL v3, github.com/zentixua/incoming) draws its smoke with six-way light
maps (a: right/top/back, b: left/bottom/front, alpha = opacity; rendered from JangaFX's CC0 EmberGen simulations, see
its tools/bake_fx/SOURCES.md) through its own shaders. Minecraft 26.3's particles have no such shader, so each frame is
lit once here, the way Incoming's fx.fsh sixLight() lights it, by a sun above and a little to the front and right, plus
the shadowed sides' share as skylight, and kept as a grey sprite with its opacity; the game tints it (soot, the ground's
dust colour) and lights it by day and night. The fireball frames are already coloured: every third of its 48 is kept,
halved to 128 px and un-premultiplied.

Usage: python tools/incoming_smoke_bake.py <incoming>/mod/src/main/resources/assets/incoming/textures/fx/particle
Writes kingdoms/src/main/resources/assets/jaymoskingdoms/textures/particle/blast/ and the particle json files.
"""
import json
import pathlib
import sys

import numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "kingdoms/src/main/resources/assets/jaymoskingdoms"
OUT = ASSETS / "textures/particle/blast"
# the sun, toward it in map axes (x right, y up, z toward the viewer), and the skylight's share of the six maps' mean
SUN = np.array([0.35, 0.8, 0.45])
SUN = SUN / np.linalg.norm(SUN)
SKY = 0.45
SETS = {"puff": "puff6", "air": "air6", "eject": "eject6", "crush": "crush6"}


def six(src, name, frame):
    a = np.asarray(Image.open(src / f"{name}a_{frame:02d}.png").convert("RGBA")).astype(np.float64) / 255.0
    b = np.asarray(Image.open(src / f"{name}b_{frame:02d}.png").convert("RGBA")).astype(np.float64) / 255.0
    q = SUN * SUN
    side = a[..., 0] if SUN[0] > 0 else b[..., 0]
    vertical = a[..., 1] if SUN[1] > 0 else b[..., 1]
    depth = b[..., 2] if SUN[2] >= 0 else a[..., 2]
    sun = side * q[0] + vertical * q[1] + depth * q[2]
    mean = (a[..., :3].sum(axis=-1) + b[..., :3].sum(axis=-1)) / 6.0
    light = sun + SKY * mean
    alpha = a[..., 3]
    return light, alpha


def bake_set(src, key, name):
    frames = []
    for f in range(16):
        light, alpha = six(src, name, f)
        # the maps carry light already weighted by opacity: divide it out where there is any
        straight = np.where(alpha > 0.02, light / np.maximum(alpha, 0.02), 0.0)
        frames.append((straight, alpha))
    # one exposure for the whole set, so its frames match
    seen = np.concatenate([s[a > 0.25] for s, a in frames])
    top = np.percentile(seen, 95) if seen.size else 1.0
    names = []
    for f, (straight, alpha) in enumerate(frames):
        grey = np.clip(straight / top * 0.92, 0.0, 1.0) ** (1.0 / 2.2)
        rgba = np.dstack([grey, grey, grey, alpha])
        out = OUT / f"{key}_{f:02d}.png"
        Image.fromarray((rgba * 255.0 + 0.5).astype(np.uint8), "RGBA").save(out, optimize=True)
        names.append(f"jaymoskingdoms:blast/{key}_{f:02d}")
    return names


def bake_fireball(src):
    names = []
    for i, f in enumerate(range(0, 48, 3)):
        im = np.asarray(Image.open(src / f"fireball_{f:02d}.png").convert("RGBA")).astype(np.float64) / 255.0
        alpha = im[..., 3]
        rgb = np.where(alpha[..., None] > 0.01, im[..., :3] / np.maximum(alpha[..., None], 0.01), 0.0)
        rgba = np.dstack([np.clip(rgb, 0.0, 1.0), alpha])
        img = Image.fromarray((rgba * 255.0 + 0.5).astype(np.uint8), "RGBA").resize((128, 128), Image.LANCZOS)
        img.save(OUT / f"fireball_{i:02d}.png", optimize=True)
        names.append(f"jaymoskingdoms:blast/fireball_{i:02d}")
    return names


def main():
    src = pathlib.Path(sys.argv[1])
    OUT.mkdir(parents=True, exist_ok=True)
    particles = ASSETS / "particles"
    for key, name in SETS.items():
        textures = bake_set(src, key, name)
        (particles / f"blast_{key}.json").write_text(json.dumps({"textures": textures}, indent=2) + "\n")
    textures = bake_fireball(src)
    (particles / "blast_fireball.json").write_text(json.dumps({"textures": textures}, indent=2) + "\n")
    print("baked into", OUT)


if __name__ == "__main__":
    main()

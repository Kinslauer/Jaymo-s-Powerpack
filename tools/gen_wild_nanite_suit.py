"""Draws the wild nanite host's suit (Andy's nanite mob pick f6): glossy black, close to the skin like the web
symbiote's suit, with veins that pulse from the chest out.

Writes, into src/main/resources/assets/jaymospowers/textures/entity/nanite/:
  wild_suit.png          the suit (64x64 player skin layout, both layers alike: it covers the skin's own outer layer)
  wild_suit_veins_0..3   the veins, white on clear (tinted to the strain's colour in the game, drawn lit), a bright
                         wave running out from the chest through the four frames; the mask's eyes lit in every frame
  wild_suit_cube.png     one of the loose cubes crawling over it

Run: python3 tools/gen_wild_nanite_suit.py
"""
import heapq
import math
import os
import random

import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "nanite")
SIZE = 64

# The inner boxes of the player model: model-space corner (pixels, y down, the face toward -z), size, and texture corner.
BOXES = {
    "head": ((-4, -8, -4), (8, 8, 8), (0, 0)),
    "body": ((-4, 0, -2), (8, 12, 4), (16, 16)),
    "right_arm": ((-8, 0, -2), (4, 12, 4), (40, 16)),
    "left_arm": ((4, 0, -2), (4, 12, 4), (32, 48)),
    "right_leg": ((-4, 12, -2), (4, 12, 4), (0, 16)),
    "left_leg": ((0, 12, -2), (4, 12, 4), (16, 48)),
}
# Where the veins start: the middle of the chest, on its face.
CHEST = np.array([0.0, 3.5, -2.0])


def texels():
    """Every texel of the inner layer, with the model-space point it lies on and which way its face looks."""
    for name, ((x0, y0, z0), (w, h, d), (u, v)) in BOXES.items():
        faces = [
            # (texture corner, texture size, point for (i, j), face)
            ((u + d, v), (w, d), lambda i, j: (x0 + i + 0.5, y0, z0 + d - j - 0.5), "top"),
            ((u + d + w, v), (w, d), lambda i, j: (x0 + i + 0.5, y0 + h, z0 + d - j - 0.5), "bottom"),
            ((u, v + d), (d, h), lambda i, j: (x0, y0 + j + 0.5, z0 + d - i - 0.5), "right"),
            ((u + d, v + d), (w, h), lambda i, j: (x0 + i + 0.5, y0 + j + 0.5, z0), "front"),
            ((u + d + w, v + d), (d, h), lambda i, j: (x0 + w, y0 + j + 0.5, z0 + i + 0.5), "left"),
            ((u + 2 * d + w, v + d), (w, h), lambda i, j: (x0 + w - i - 0.5, y0 + j + 0.5, z0 + d), "back"),
        ]
        for (tu, tv), (fw, fh), at, face in faces:
            for j in range(fh):
                for i in range(fw):
                    yield name, face, tu + i, tv + j, np.array(at(i, j), dtype=float), i / max(1, fw - 1), j / max(1, fh - 1)


def lattice(seed):
    rng = np.random.default_rng(seed)
    return rng.random((16, 16, 16)) * 2.0 - 1.0


def noise(grid, p, scale):
    """Smooth value noise at point p (model pixels), wrapping on a 16-cell lattice."""
    q = p / scale + 40.0
    i = np.floor(q).astype(int)
    f = q - i
    f = f * f * (3.0 - 2.0 * f)
    total = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[0] if dx else 1 - f[0]) * (f[1] if dy else 1 - f[1]) * (f[2] if dz else 1 - f[2])
                total += w * grid[(i[0] + dx) % 16, (i[1] + dy) % 16, (i[2] + dz) % 16]
    return total


def vein_tree(points):
    """
    Veins that branch out from the chest: the cheapest ways over the body from there to spots scattered over it, across
    ground of uneven cost, so they wander, share a trunk and part. Returns how far along each texel on one is (pixels).
    """
    rng = random.Random(5)
    p = np.array(points)
    cost = [0.4 + 2.6 * rng.random() ** 2 for _ in points]
    # (texels touching on the body are neighbours, round the edges and from part to part)
    near = [np.nonzero(np.linalg.norm(p - q, axis=1) < 1.05)[0] for q in p]
    start = int(np.argmin(np.linalg.norm(p - CHEST, axis=1)))
    best, back, walked = {start: 0.0}, {start: None}, {start: 0.0}
    heap = [(0.0, start)]
    while heap:
        so_far, a = heapq.heappop(heap)
        if so_far > best[a]:
            continue
        for b in near[a]:
            b = int(b)
            step = float(np.linalg.norm(p[a] - p[b]))
            total = so_far + (0.2 + step) * cost[b]
            if total < best.get(b, 1e9):
                best[b], back[b], walked[b] = total, a, walked[a] + step
                heapq.heappush(heap, (total, b))
    # where they run to: hands and feet, up the sides and back of the head, round the back, and a scatter between
    ends = [(-6, 11.5, -2), (-8, 9.5, 0.5), (6, 11.5, -2), (8, 8.5, 0.5), (-7.5, 5.5, 2), (7.5, 7.5, 2), (-2.5, 23.5, -2), (2.5, 22.5, -2),
            (-4, 19.5, 1), (4, 20.5, 1), (-1.5, 18.5, 2), (2.5, 17.5, 2), (-4, -5.5, 0), (4, -4.5, 1), (-3.5, -1.5, -4), (3.5, -0.5, -4),
            (0.5, -7.5, 4), (-2.5, 9.5, 2), (2.5, 5.5, 2), (-3.5, 11.5, -2), (2.5, 9.5, -2), (-3.5, 1.5, -2), (3.5, 2.5, -2), (0.5, 7.5, -2)]
    on = {start: 0.0}
    for end in ends:
        a = int(np.argmin(np.linalg.norm(p - np.array(end, dtype=float), axis=1)))
        while a is not None and a in back:
            on[a] = walked[a]
            a = back[a]
    return on


# The mask's eyes: two slanted slits on the head's front (texture texels), lit in every vein frame.
_LEFT_EYE = {(8, 10), (9, 11), (10, 11), (9, 12), (10, 12)}
EYES = _LEFT_EYE | {(23 - u, v) for u, v in _LEFT_EYE}

# The outer layer's copy of each inner box (hat, jacket, sleeves, trousers): (inner corner, outer corner, size on the sheet).
OUTER = [((0, 0), (32, 0), (32, 16)), ((16, 16), (16, 32), (24, 16)), ((40, 16), (40, 32), (16, 16)),
         ((32, 48), (48, 48), (16, 16)), ((0, 16), (0, 32), (16, 16)), ((16, 48), (0, 48), (16, 16))]


def outer(sheet):
    """The same drawing on the outer layer, so the suit covers the skin's hat, jacket, sleeves and trouser legs too."""
    for (iu, iv), (ou, ov), (w, h) in OUTER:
        sheet[ov:ov + h, ou:ou + w] = sheet[iv:iv + h, iu:iu + w]


def main():
    os.makedirs(OUT, exist_ok=True)
    rng = random.Random(22)
    suit = np.zeros((SIZE, SIZE, 4), dtype=np.uint8)
    veins = [np.zeros((SIZE, SIZE, 4), dtype=np.uint8) for _ in range(4)]
    cells = lattice(7)
    skin = list(texels())
    tree = vein_tree([t[4] for t in skin])
    for n, (name, face, u, v, p, fu, fv) in enumerate(skin):
        # glossy black: deep blue-black and a faint grain of cells
        # (a highlight down the front of each part, a little to the light's side, fading toward its far end)
        sheen = max(0.0, 1.0 - abs(fu - 0.3) * 2.6) * (1.0 - 0.6 * fv)
        if face in ("left", "right"):
            sheen *= 0.45
        elif face in ("top", "bottom", "back"):
            sheen *= 0.25
        colour = np.array([13.0, 11.0, 18.0]) + sheen * np.array([30.0, 28.0, 40.0]) + noise(cells, p, 1.3) * 3.0
        if (u, v) in EYES:
            colour = np.array([60.0, 56.0, 70.0])
        suit[v, u, :3] = np.clip(colour, 0, 255).astype(np.uint8)
        suit[v, u, 3] = 255
        for k in range(4):
            if (u, v) in EYES:
                veins[k][v, u] = (255, 255, 255, 255)
            elif n in tree:
                # a bright wave out from the chest, a quarter of the way further in each frame
                d = tree[n]
                wave = max(0.0, math.cos(2.0 * math.pi * (d / 14.0 - k / 4.0))) ** 3
                g = int(round(255 * (0.3 + 0.7 * wave) * (0.65 + 0.35 * max(0.0, 1.0 - d / 30.0))))
                veins[k][v, u] = (g, g, g, g)
    outer(suit)
    for sheet in veins:
        outer(sheet)
    Image.fromarray(suit, "RGBA").save(os.path.join(OUT, "wild_suit.png"))
    for k in range(4):
        Image.fromarray(veins[k], "RGBA").save(os.path.join(OUT, "wild_suit_veins_%d.png" % k))
    # a loose cube: glossy black, a lighter edge on top
    cube = np.zeros((4, 4, 4), dtype=np.uint8)
    for y in range(4):
        for x in range(4):
            g = 30 if y == 0 else 18 + rng.randint(0, 4)
            cube[y, x] = (g, g - 2, g + 6, 255)
    Image.fromarray(cube, "RGBA").save(os.path.join(OUT, "wild_suit_cube.png"))


if __name__ == "__main__":
    main()

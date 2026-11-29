"""The capes, the uniforms' way: same geometry (ClothCape.chain: one 10 x length x 1 box net at 0,0 of a 64 x 32 UV
layout, the outside on its north face, the lining on its south), painted on 128 x 64 sheets in up to four passes:
the outside in the primary with folds drawn on, the lining in the secondary, a trim along the edges and hem, and undyed
brass clasps at the shoulders. The shaped hems and the tattered cape's holes are fixed shapes, never random."""
from .core import *  # noqa: F401,F403

CAPES = {"short": 11, "long": 20, "tattered": 19, "gale": 22, "tide": 20, "scalloped": 20, "trailing": 26}
# How many pixels each of the ten columns loses at the hem (gale: three tails, the middle longest; tide: a wavy hem;
# scalloped: a scalloped hem; tattered: torn).
SHAPED = {"gale": [0, 1, 2, 8, 1, 0, 8, 2, 1, 0], "tide": [1, 2, 3, 2, 1, 0, 1, 2, 3, 2],
          "scalloped": [2, 0, 2, 0, 2, 0, 2, 0, 2, 0], "tattered": [3, 0, 5, 1, 4, 2, 0, 5, 2, 3]}
# the tattered cape's holes (column, row) in pixels
HOLES = {(2, 8), (7, 11), (4, 14), (8, 5), (1, 15)}
CAPE_UV = (64, 32)


def lost(name, x):
    """Texels lost at the hem under texel column x (two per pixel column, a half-pixel step between unequal ones)."""
    cols = SHAPED.get(name, [0] * 10)
    c = x // 2
    here = cols[c] * DENSITY
    if x % 2 == 1 and c + 1 < 10 and cols[c + 1] != cols[c]:
        here = (here + cols[c + 1] * DENSITY) // 2
    return here


def cape(name, length):
    def paint(face, x, y, w, h):
        if face in ("front", "back"):
            col = x if face == "front" else w - 1 - x
            if y >= h - lost(name, col):
                return None
            if name == "tattered" and (col // 2, y // 2) in HOLES:
                return None
            hem = h - lost(name, col)
            if face == "back":
                # the lining: the secondary, its own folds, the trim showing round the edge
                if col in (0, w - 1) or y >= hem - 1:
                    return d(T, SHADE)
                return d(S, MID - 26 if col % 6 == 0 else MID - 8)
            if y <= 2 and col in (2, 3, w - 4, w - 3):
                return f(BRASS[4] if y == 0 else BRASS[2] if y == 1 else BRASS[0])  # the clasps
            if y == 0:
                return d(P, LIT)
            if name != "tattered" and (y >= hem - 2 or col in (0, w - 1)):
                return d(T, MID if y < hem - 1 else SHADE)
            if name == "tattered" and (y == hem - 1 or (col // 2, (y + 1) // 2) in HOLES or (col // 2, (y - 1) // 2) in HOLES):
                return d(P, DARK)  # the frayed edges
            if name == "gale" and (col + y) % 18 in (0, 1) and y > 4:
                return d(S, MID - (y * 2))  # gusts
            if name == "tide" and y > h // 2 and (y + (0, 1, 2, 2, 1, 0, -1, -2, -2, -1)[col % 10]) % 8 == 0:
                return d(S, MID)  # waves
            k = col % 6
            v = MID - 30 if k == 0 else MID + 12 if k == 1 else MID
            return d(P, v - (y * 30 // h))  # deeper in shade toward the hem
        if face == "top":
            return d(P, LIT)
        if face == "bottom":
            return d(T, DARK)
        # the edges' thickness
        if y >= h - lost(name, 0 if face == "right" else 19):
            return None
        return d(T, SHADE)
    return [Cube("body", (0, 0, 0), (10, length, 1), paint, uv=(0, 0))]


def write(t):
    for name, length in CAPES.items():
        cubes = cape(name, length)
        images = paint(cubes, CAPE_UV)
        t["cape_passes"][name] = save(images, "cape", name)
        save_tears(tear_mask(cubes, images, CAPE_UV), "cape", name)

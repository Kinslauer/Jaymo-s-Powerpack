"""Heritage faces, the game's copy (Andy, 2026-12-11: "rework all heritage faces with raised features like the orc and
biobuilt"). Every approved look's raised parts as boxes (head or arm pixels, a model part's way: the face at z -4, y down),
painted on a sheet of its own per look and shape by a painter per material. The designs are the ones Andy approved on the
mockup pages (mockup 2, with mockup 3's Glowcap arm caps and mockup 4's ember patches); the Stoneborn's are
tools/stoneborn_stones.py.

  python3 -I tools/heritage_faces_game.py

writes assets/jaymoskingdoms/heritage_faces/looks.json (every look's forms: sheet size and boxes, part, x y z w h d, u v, a
pivot and turn for a turned box, and whether it's skin, tinted by the wearer's own skin colour), the sheets and their glow
twins under textures/entity/heritage/faces/, and the Emberborn's painted body patches (faces/ember_body_<look>.png).
"""
import json
import math
import os
import random
import sys
import zlib

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
OUT = os.path.join(ROOT, "textures", "entity", "heritage", "faces")


def FH(v):
    """A stable hash (Python's own changes every run)."""
    return zlib.crc32(str(v).encode())


# ---------------------------------------------------------------- colours and noise

def hexc(h, a=255):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, a)


def shade(c, f):
    return tuple(max(0, min(255, int(round(c[i] * f)))) for i in range(3)) + (c[3],)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


# ---------------------------------------------------------------- boxes and the sheet

class Box:
    """One box: on a part (head, body, right_arm, left_arm, right_leg, left_leg, tail<n>), integer size so the sheet's
    rectangles are whole pixels; its material, how far it stands out (for the painter's light), and a seed."""

    def __init__(self, part, x, y, z, w, h, d, mat, seed=0, glow=None, piv=None, rot=None):
        self.part, self.x, self.y, self.z, self.w, self.h, self.d = part, x, y, z, int(w), int(h), int(d)
        self.mat, self.seed, self.glow = mat, seed, glow
        # a turned box: the box is placed from its pivot (x y z then count from it), turned z, y, x degrees there
        self.piv, self.rot = piv, rot
        self.grow = -0.02  # pulled in a hair on every side, so no face lies on the body's own (no flicker)
        self.u = self.v = 0

    def size(self):
        return 2 * self.d + 2 * self.w, self.d + self.h


def pack(boxes, width):
    """Shelf-pack every box's unwrap onto a sheet {@code width} wide (heights rounded up to a power of two)."""
    x = y = row = 0
    for b in sorted(boxes, key=lambda b: -b.size()[1]):
        w, h = b.size()
        if x + w > width:
            x, y, row = 0, y + row, 0
        b.u, b.v = x, y
        x += w
        row = max(row, h)
    height = 16
    while height < y + row:
        height *= 2
    return width, height


# The faces of a box on the sheet, as a model part's unwrap (texOffs u,v): name, x0, y0, width, height.
def faces(b):
    u, v, w, h, d = b.u, b.v, b.w, b.h, b.d
    return [("top", u + d, v, w, d), ("bottom", u + d + w, v, w, d),
            ("west", u, v + d, d, h), ("north", u + d, v + d, w, h), ("east", u + d + w, v + d, d, h), ("south", u + 2 * d + w, v + d, w, h)]


# ---------------------------------------------------------------- painters
# A painter fills one face: (img, glow, x0, y0, w, h, face, box). Light comes from above and the front.

LIGHT = {"top": 1.12, "north": 1.0, "west": 0.86, "east": 0.86, "south": 0.78, "bottom": 0.66}


def rock(base, dark, light, seam=None, glint=None):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 31 + FH(face) % 997)
        tone = shade(base, random.Random(b.seed).uniform(0.82, 1.12))
        for j in range(h):
            for i in range(w):
                n = rnd.random()
                c = tone if n < 0.7 else (shade(tone, 0.92) if n < 0.92 else shade(tone, 1.06))
                if face in ("north", "west", "east", "south"):
                    if j == 0:
                        c = mix(c, light, 0.35)
                    elif j == h - 1 or (i == w - 1 and w > 1):
                        c = mix(c, dark, 0.5)
                elif face == "top" and j == h - 1:
                    c = mix(c, light, 0.3)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
        # a crack across some plates; amethyst in it where the plate is one of the glinting ones
        if seam is not None and face in ("north", "west", "east", "top", "south") and w >= 2 and h >= 2 and rnd.random() < 0.45:
            i, j = rnd.randrange(w), 0
            for _ in range(h):
                if 0 <= i < w:
                    img.putpixel((x0 + i, y0 + j), shade(dark, LIGHT[face]))
                    if glint is not None and b.glow:
                        glow.putpixel((x0 + i, y0 + j), glint)
                i += rnd.choice((-1, 0, 0, 1))
                j += 1
    return paint


def bark(base, dark, light, moss=None):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 17 + FH(face) % 991)
        cols = [rnd.random() for _ in range(w)]
        for j in range(h):
            for i in range(w):
                # long grain down the face, ridges and furrows
                f = cols[i]
                c = dark if f < 0.25 else (base if f < 0.75 else light)
                if rnd.random() < 0.12:
                    c = shade(c, 0.9)
                if moss is not None and face in ("top",) and b.seed % 3 == 0 and rnd.random() < 0.6:
                    c = moss
                if moss is not None and face == "north" and j == 0 and b.seed % 3 == 0 and rnd.random() < 0.4:
                    c = moss
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
        # a knot ring on a front big enough
        if face == "north" and w >= 2 and h >= 2 and b.mat_knot:
            cx, cy = x0 + w // 2 - (1 if w % 2 == 0 else 0), y0 + h // 2 - (1 if h % 2 == 0 else 0)
            img.putpixel((cx, cy), shade(dark, 0.8))
            if w >= 3 and h >= 3:
                for (dx, dy) in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                    img.putpixel((cx + dx, cy + dy), shade(light, 0.95))
    return paint


def flat(colour, edge=None):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 7 + FH(face) % 983)
        for j in range(h):
            for i in range(w):
                c = shade(colour, 0.96 + rnd.random() * 0.06)
                if edge is not None and face == "north" and j == h - 1:
                    c = edge
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def fur(base):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 13 + FH(face) % 977)
        for j in range(h):
            for i in range(w):
                n = rnd.random()
                c = shade(base, 0.82) if n < 0.3 else (shade(base, 1.1) if n > 0.85 else base)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def leaf(base, vein):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 19 + FH(face) % 971)
        for j in range(h):
            for i in range(w):
                c = vein if (i == w // 2 and face in ("north", "top", "south")) else shade(base, 0.9 + rnd.random() * 0.2)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def plate_face(part, rnd, rect, axis, surface, out_range, mat, seed0, skip=None, depth=2, cell=(2, 4)):
    """Cover a rectangle of one face of a part with plates (whole-pixel cells, 2 to 4 wide), each standing out a little
    differently, like a rock's broken skin. rect is (a0, a1, b0, b1) in the face's two axes; axis says which face: 'z-'
    (front, a = x, b = y), 'z+', 'x-', 'x+' (a = z, b = y), 'y-' (top, a = x, b = z). surface is the face's coordinate."""
    boxes = []
    a0, a1, b0, b1 = rect
    taken = set()
    seed = seed0
    for b in range(b0, b1):
        for a in range(a0, a1):
            if (a, b) in taken or (skip and skip(a, b)):
                continue
            wa = min(rnd.randint(*cell), a1 - a)
            wb = min(rnd.randint(*cell), b1 - b)
            # shrink to free cells
            while wa > 1 and any((a + i, b) in taken or (skip and skip(a + i, b)) for i in range(wa)):
                wa -= 1
            ok = True
            for j in range(wb):
                if any((a + i, b + j) in taken or (skip and skip(a + i, b + j)) for i in range(wa)):
                    wb = j
                    break
            wb = max(wb, 1)
            for i in range(wa):
                for j in range(wb):
                    taken.add((a + i, b + j))
            out = rnd.uniform(*out_range)
            seed += 1
            glow = rnd.random() < 0.35
            if axis == "z-":
                boxes.append(Box(part, a, b, surface - out, wa, wb, depth, mat, seed, glow))
            elif axis == "z+":
                boxes.append(Box(part, a, b, surface + out - depth, wa, wb, depth, mat, seed, glow))
            elif axis == "x-":
                boxes.append(Box(part, surface - out, b, a, depth, wb, wa, mat, seed, glow))
            elif axis == "x+":
                boxes.append(Box(part, surface + out - depth, b, a, depth, wb, wa, mat, seed, glow))
            elif axis == "y-":
                boxes.append(Box(part, a, surface - out, b, wa, depth, wb, mat, seed, glow))
            elif axis == "y+":
                boxes.append(Box(part, a, surface + out - depth, b, wa, depth, wb, mat, seed, glow))
    return boxes



def scales(base, dark, light=None):
    light = light or shade(base, 1.18)
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                k = (i + (j % 2)) % 2
                c = base if k == 0 else shade(base, 0.9)
                if j % 2 == 1 and k == 0:
                    c = dark
                if face == "north" and j == 0:
                    c = mix(c, light, 0.4)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def crystal(base, light, lit=None):
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                c = base
                if (i + j) % 4 == 0:
                    c = light
                elif i == w - 1 or j == h - 1:
                    c = shade(base, 0.8)
                img.putpixel((x0 + i, y0 + j), shade(c, 0.9 + 0.1 * LIGHT[face]))
                if lit is not None and (i + j) % 3 == 0:
                    glow.putpixel((x0 + i, y0 + j), lit)
    return paint


def metal(base, dark, light):
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                c = base
                if j == 0:
                    c = light
                elif j == h - 1 or i == w - 1:
                    c = dark
                if face == "north" and w >= 3 and h >= 2 and (i, j) in ((0, h - 1), (w - 1, h - 1)):
                    c = light
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def glossy(base, hi):
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                c = base
                if i == 0 and j == 0 and face in ("north", "top"):
                    c = hi
                elif j == h - 1:
                    c = shade(base, 0.9)
                img.putpixel((x0 + i, y0 + j), shade(c, 0.85 + 0.15 * LIGHT[face]))
    return paint


def ember(base, dark, hot):
    rocky = rock(base, dark, shade(base, 1.3))
    def paint(img, glow, x0, y0, w, h, face, b):
        rocky(img, glow, x0, y0, w, h, face, b)
        rnd = random.Random(b.seed * 5 + FH(face) % 101)
        if hot is None or rnd.random() < 0.45:
            return
        i, j = rnd.randrange(w), 0
        for _ in range(max(h, w)):
            if 0 <= i < w and 0 <= j < h:
                img.putpixel((x0 + i, y0 + j), mix(dark, hot, 0.35))
                glow.putpixel((x0 + i, y0 + j), hot)
            if rnd.random() < 0.5:
                j += 1
            else:
                i += rnd.choice((-1, 1))
            if j >= h:
                break
    return paint


def spots(base, spot, lit=None, every=5):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 3 + FH(face) % 89)
        for j in range(h):
            for i in range(w):
                c = shade(base, 0.92 + rnd.random() * 0.12)
                if rnd.randrange(every) == 0:
                    c = spot
                    if lit is not None:
                        glow.putpixel((x0 + i, y0 + j), lit)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def teeth(gum, tooth):
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                c = gum
                if face in ("north", "west", "east") and j == 0 and i % 2 == 0:
                    c = tooth
                if face == "north" and j == h - 1 and h > 1 and i % 2 == 1:
                    c = tooth
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def lit_flat(colour, lit):
    def paint(img, glow, x0, y0, w, h, face, b):
        for j in range(h):
            for i in range(w):
                img.putpixel((x0 + i, y0 + j), colour)
                glow.putpixel((x0 + i, y0 + j), lit)
    return paint


# ---------------------------------------------------------------- building helpers

def H(x, y, z, w, h, d, mat, seed=0, glow=False, piv=None, rot=None, part="head"):
    return Box(part, x, y, z, w, h, d, mat, seed, glow, piv, rot)


def mirror(b, seed_add=50):
    """The same box on the other side of the face (x mirrored, its y and z turns flipped)."""
    if b.piv is None:
        return Box(b.part, -(b.x + b.w), b.y, b.z, b.w, b.h, b.d, b.mat, b.seed + seed_add, b.glow)
    px, py, pz = b.piv
    rx, ry, rz = b.rot or (0, 0, 0)
    return Box(b.part, -(b.x + b.w), b.y, b.z, b.w, b.h, b.d, b.mat, b.seed + seed_add, b.glow, (-px, py, pz), (rx, -ry, -rz))


def pair(*a, **k):
    b = H(*a, **k)
    return [b, mirror(b)]


def chain(start, steps, mat, seed, size=1, part="head"):
    """A row of small cubes from start, each moved by its step: horns, spines, tentacles, stalks."""
    x, y, z = start
    out = []
    for n, (dx, dy, dz) in enumerate(steps):
        out.append(Box(part, x - size / 2, y - size / 2, z - size / 2, size, size, size, mat, seed + n))
        x, y, z = x + dx, y + dy, z + dz
    return out


def mirror_all(boxes):
    return boxes + [mirror(b) for b in boxes]


def ears(kind, mat="skin", seed=60):
    """Pointed ears out of the sides of the head: small (fae), long (elves, swept up and back), fins (nymph, sea)."""
    if kind == "small":
        return mirror_all([H(-5.3, -4.6, -0.8, 1, 2, 2, mat, seed), H(-6.0, -6.0, 0.4, 1, 2, 1, mat, seed + 1), H(-6.5, -7.0, 1.0, 1, 1, 1, mat, seed + 2)])
    if kind == "long":
        return mirror_all([H(0, -1, -1, 1, 2, 3, mat, seed, piv=(-4.4, -4.6, 0.0), rot=(-25, -30, 35)),
                           H(0, -0.5, 2, 1, 1, 3, mat, seed + 1, piv=(-4.4, -4.6, 0.0), rot=(-25, -30, 35))])
    if kind == "up":
        return mirror_all([H(0, -1, -1, 1, 2, 3, mat, seed, piv=(-4.4, -4.8, 0.0), rot=(-45, -25, 55)),
                           H(0, -0.5, 2, 1, 1, 2, mat, seed + 1, piv=(-4.4, -4.8, 0.0), rot=(-45, -25, 55))])
    if kind == "fin":
        return mirror_all([H(0, -2, 0, 1, 4, 3, mat, seed, piv=(-4.3, -3.5, -0.5), rot=(0, -35, 0)),
                           H(0, -3, 3, 1, 3, 1, mat, seed + 1, piv=(-4.3, -3.5, -0.5), rot=(0, -35, 0))])
    return []


def horns(mat, seed, swept=True):
    """Horns out of the temples, curving back (a turned chain)."""
    out = []
    for side in (-1, 1):
        steps = [(0.4 * side, -0.7, 0.9), (0.3 * side, -0.4, 1.1), (0.1 * side, 0.0, 1.1), (0, 0.4, 1.0), (0, 0.6, 0.7)]
        sizes = [2, 2, 2, 1, 1]
        x, y, z = 3.4 * side, -6.9, -2.6
        for n, (dx, dy, dz) in enumerate(steps):
            s = sizes[n]
            out.append(Box("head", x - s / 2, y - s / 2, z - s / 2, max(1, int(round(s))), max(1, int(round(s))), max(1, int(round(s))), mat, seed + n + (10 if side > 0 else 0)))
            x, y, z = x + dx * 1.4, y + dy * 1.4, z + dz * 1.4
    return out


# ---------------------------------------------------------------- the materials

STONE = rock(hexc(0x7A7064), hexc(0x302A26), hexc(0xA69886), seam=True, glint=hexc(0xC89CFF))
MATS = {
    "stone": STONE,
    "obsidian": rock(hexc(0x241C30), hexc(0x0C0812), hexc(0x5A4A78), seam=True, glint=hexc(0xC89CFF)),
    "magma": ember(hexc(0x3A3432), hexc(0x181414), hexc(0xFF8A2A)),
    "bark": bark(hexc(0x6E5138), hexc(0x3E2C1E), hexc(0x8E6E4E), moss=hexc(0x6E8E3A)),
    "leaf": leaf(hexc(0x5E9A3A), hexc(0x3E6E26)),
    "blossom": leaf(hexc(0xF4B8CC), hexc(0xE08AA8)),
    "rose": leaf(hexc(0xB4243A), hexc(0x801828)),
    "thorn": flat(hexc(0x4A3A24), hexc(0x2A2014)),
    "vine": leaf(hexc(0x4E7A2E), hexc(0x3A5A20)),
    "petal": leaf(hexc(0xF0C8F0), hexc(0xD8A0E0)),
    "moss": spots(hexc(0x4E6E2A), hexc(0x6E9A3A), every=3),
    "cap": spots(hexc(0xB4CC3C), hexc(0xF0F8B0), lit=hexc(0xE8F57A), every=4),
    "stalk": flat(hexc(0xE8E0C8)),
    "verdant": scales(hexc(0x5E8A3E), hexc(0x3E6A2A)),
    "sea": scales(hexc(0x3E8E7E), hexc(0x2A6A5E)),
    "gill": flat(hexc(0x2E6E62), hexc(0x1A4A42)),
    "coral": spots(hexc(0xE8806A), hexc(0xF4B0A0), every=4),
    "abyss": spots(hexc(0x24384E), hexc(0x8EF4FF), lit=hexc(0x8EF4FF), every=6),
    "shark": flat(hexc(0x7E8C96), hexc(0xC8D0D6)),
    "manta": flat(hexc(0x34445A), hexc(0xC8D0D8)),
    "octo": spots(hexc(0xB0506A), hexc(0xE8A0B0), every=5),
    "angler": spots(hexc(0x4A4234), hexc(0x2A2418), every=4),
    "lure": lit_flat(hexc(0xE8FFD0), hexc(0xE8FFB0)),
    "jelly": crystal(hexc(0xD8C8F0), hexc(0xF8F0FF), lit=hexc(0xC8B0FF)),
    "moray": spots(hexc(0x4E6A2E), hexc(0xD8C860), every=5),
    "crab": glossy(hexc(0xC86A48), hexc(0xF0B090)),
    "puffer": spots(hexc(0xD8C070), hexc(0x7A6A30), every=4),
    "lion": scales(hexc(0xD89078), hexc(0x8A3A2A), hexc(0xF8E0D0)),
    "frond": leaf(hexc(0xB8A040), hexc(0x8A7428)),
    "sword": metal(hexc(0x4A6A9A), hexc(0x2A3A5A), hexc(0x8AA8D0)),
    "slug": spots(hexc(0x5A6AD0), hexc(0xF0A040), every=4),
    "turtle": scales(hexc(0x7A8A50), hexc(0x4A5A30)),
    "bone": flat(hexc(0xE4E0D0), hexc(0xB8B4A4)),
    "teeth": teeth(hexc(0x5A2A2A), hexc(0xF0ECE0)),
    "soot": ember(hexc(0x2E2A28), hexc(0x120E0C), hexc(0xFF9A30)),
    "soul": ember(hexc(0x26303A), hexc(0x0E1218), hexc(0x7CF4FF)),
    "ash": ember(hexc(0x8A8480), hexc(0x5A5654), None),
    "ice": crystal(hexc(0xBCE0F4), hexc(0xF4FCFF)),
    "rimeglass": crystal(hexc(0xDCF0F8), hexc(0xFFFFFF)),
    "aurora": crystal(hexc(0x9CE8C8), hexc(0xE0FFF0), lit=hexc(0x9CFFD0)),
    "end": glossy(hexc(0xE8E0C8), hexc(0xFFFFF0)),
    "chorus": spots(hexc(0x8A5A9A), hexc(0xD8A8E8), every=3),
    "void": glossy(hexc(0x2A1440), hexc(0x7A5AA0)),
    "dscale": scales(hexc(0x8A4A2A), hexc(0x4A2414), hexc(0xC07040)),
    "gscale": scales(hexc(0xC89840), hexc(0x7A5A20), hexc(0xF8D880)),
    "iscale": scales(hexc(0xA8C8DC), hexc(0x5A7A90), hexc(0xF0FAFF)),
    "sscale": scales(hexc(0x6A68C0), hexc(0x34327A), hexc(0xB0B0F0)),
    "vscale": scales(hexc(0x6E9038), hexc(0x3A5418), hexc(0xB8E070)),
    "rime_tip": crystal(hexc(0x80C9E8), hexc(0xECFFFF)),
    "storm_tip": crystal(hexc(0x8272DE), hexc(0xDAD5FF), lit=hexc(0xC4C2FF)),
    "acid_tip": crystal(hexc(0x9EBE38), hexc(0xDCFA87)),
    "horn": rock(hexc(0x4A4038), hexc(0x221C18), hexc(0x8A7A68)),
    "ghorn": metal(hexc(0xB89040), hexc(0x6A4A1A), hexc(0xF0D890)),
    "deep": rock(hexc(0x4E5A5A), hexc(0x222A2A), hexc(0x7E8C8A)),
    "sculk": spots(hexc(0x0E2A36), hexc(0x2AD6C8), lit=hexc(0x3AF4E0), every=5),
    "pale": rock(hexc(0x9AA8A8), hexc(0x5A6464), hexc(0xC8D4D2)),
    "amethyst": crystal(hexc(0x9A5AD0), hexc(0xE0B8FF), lit=hexc(0xC89CFF)),
    "gold": metal(hexc(0xE0B848), hexc(0x8A6420), hexc(0xFFF0A0)),
    "silver": metal(hexc(0xC8D4E8), hexc(0x6A7A94), hexc(0xF8FCFF)),
    "star": lit_flat(hexc(0xE8F0FF), hexc(0xCFE0FF)),
    "feather": leaf(hexc(0xFFF8E8), hexc(0xE8D8B8)),
    "steel": metal(hexc(0x6E8A80), hexc(0x3A4A44), hexc(0xA8C4B8)),
    "brass": metal(hexc(0xC0865A), hexc(0x6A4428), hexc(0xF0C090)),
    "pearl": metal(hexc(0xD8E4E0), hexc(0x9AACA8), hexc(0xFFFFFF)),
    "rubber": glossy(hexc(0xF09AC0), hexc(0xFFE0F0)),
    "candy": scales(hexc(0xFFD0DC), hexc(0xF06A8A), hexc(0xFFFFFF)),
    "berry": glossy(hexc(0xB04C88), hexc(0xF0A8D8)),
    "fur": fur(hexc(0xB08A60)),
    "cfur": fur(hexc(0x9A7A58)),
    "ffur": fur(hexc(0xC89A5A)),
    "kfur": fur(hexc(0xE08A4A)),
    "white": fur(hexc(0xF0E8DC)),
    "nose": flat(hexc(0x2A2020)),
    "pink": flat(hexc(0xD88A90)),
    "beak": glossy(hexc(0xE0A030), hexc(0xFFE090)),
    "chitin": glossy(hexc(0x2A2230), hexc(0x6A5A78)),
    "fang": flat(hexc(0xF0ECE0)),
    "serpen": scales(hexc(0x6E9A5A), hexc(0x3E6A2E)),
    "lizard": scales(hexc(0x2E6E52), hexc(0x1A4232), hexc(0x5AA07E)),
    "flesh": rock(hexc(0x7A9A6E), hexc(0x3A4A30), hexc(0xA0B890)),
    "rot": flat(hexc(0x5A2A2A)),
    "mist": crystal(hexc(0xB8C8DC), hexc(0xE8F0FA)),
    "reaper": flat(hexc(0x3A3A46), hexc(0x1A1A22)),
    "rbone": rock(hexc(0xC8C4B4), hexc(0x6A665A), hexc(0xF0ECE0)),
    "hollow": rock(hexc(0x8A9898), hexc(0x4A5656), hexc(0xB8C6C4)),
}


# ---------------------------------------------------------------- the looks' designs (head pixels: face at z -4, eyes x
# -4..-1 and 1..4, y -4..-1, chin y 0). Every design takes its shape (0 or 1, the second a person's own variation).

def stone_plates(m, shape, stage, seed=7001):
    """The Stoneborn (Andy: like the stone hero of the comics, picked 2026-12-11): stone over the whole head, the
    shoulders, the forearms and the backs of the hands; grown in four stages (0 just trimmed .. 3 overgrown)."""
    rnd = random.Random(seed + shape * 101)
    grow = (0.45, 1.0, 1.45, 1.9)[stage]
    bx = []
    if shape == 0:
        bx.append(H(-4.6, -6.2, -6.0 + (1 - grow) * 1.2, 9, 2, 3, m, 1, True))
        bx.append(H(-1.0, -4.2, -5.6 + (1 - grow) * 0.8, 2, 3, 2, m, 2))
        bx.append(H(-4.8, -1.4, -5.4 + (1 - grow) * 0.8, 4, 2, 3, m, 3))
        bx.append(H(0.8, -1.4, -5.4 + (1 - grow) * 0.8, 4, 2, 3, m, 4))
    else:
        bx.append(H(-4.4, -5.9, -5.7 + (1 - grow), 4, 2, 2, m, 1, True))
        bx.append(H(0.3, -6.3, -5.9 + (1 - grow), 4, 2, 2, m, 7))
        bx.append(H(-1.5, -4.0, -6.0 + (1 - grow) * 0.8, 3, 3, 2, m, 2))
        bx.append(H(-4.2, -1.6, -5.8 + (1 - grow) * 0.8, 8, 2, 3, m, 3, True))
    bx.append(H(-5.0, -4.2, -4.9, 1, 3, 3, m, 5))
    bx.append(H(4.0, -4.2, -4.9, 1, 3, 3, m, 6))
    if stage == 0:
        return bx
    lo, hi = 0.35 * grow, 0.95 * grow
    bx += plate_face("head", rnd, (-4, 4, -8, -6), "z-", -4, (lo, hi), m, 100)
    bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (lo, hi * 1.15), m, 200)
    bx += plate_face("head", rnd, (-3, 4, -8, 0), "x-", -4, (lo, hi), m, 300)
    bx += plate_face("head", rnd, (-3, 4, -8, 0), "x+", 4, (lo, hi), m, 400)
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "z+", 4, (lo, hi * 0.9), m, 500)
    for side, part, outer in (("r", "right_arm", "x-"), ("l", "left_arm", "x+")):
        x0, x1 = (-3, 1) if side == "r" else (-1, 3)
        osurf = -3 if side == "r" else 3
        bx += plate_face(part, rnd, (x0, x1, -2, 2), "y-", -2, (0.4 * grow, 1.1 * grow), m, 600 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (-2, 2, -2, 2), outer, osurf, (0.4 * grow, 1.0 * grow), m, 700 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (-2, 2, 5, 9), outer, osurf, (0.3 * grow, 0.8 * grow), m, 800 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 5, 9), "z-", -2, (0.3 * grow, 0.8 * grow), m, 900 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 5, 9), "z+", 2, (0.3 * grow, 0.7 * grow), m, 950 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 9, 11), "z+", 2, (0.4 * grow, 0.9 * grow), m, 990 + len(bx), cell=(1, 2))
    if stage == 3:
        # overgrown: stone crags up off the crown (no helmet fits) and boulders on the shoulders (no chestplate)
        for k, (x, z, hgt) in enumerate(((-3, -2, 3), (1, -1, 4), (-1, 2, 3), (2, 2, 2), (-3.5, 1, 2))):
            bx.append(H(x, -9.5 - hgt + 1, z, 2, hgt, 2, m, 1200 + k, k % 2 == 0))
        for part, x in (("right_arm", -3.6), ("left_arm", 0.6)):
            bx.append(Box(part, x, -4.6, -2.2, 3, 3, 4, m, 1300 + len(bx), True))
    return bx


def dryad_bark(shape, stage, m="bark"):
    rnd = random.Random(9001 + shape * 77)
    grow = (0.5, 1.0, 1.4, 1.9)[stage]
    bx = []
    bx.append(H(-4.4, -6.0, -5.2 + (1 - grow) * 0.8, 9, 2, 2, m, 1))
    bx.append(H(-0.5, -4.2, -5.0, 1, 3, 1, m, 4))
    bx.append(H(-5.0, -3.4, -4.6, 2, 2, 2, m, 5))
    bx.append(H(3.0, -3.4 + 0.4 * shape, -4.6, 2, 2, 2, m, 6))
    bx.append(H(-1.0, -0.6, -4.6, 2, 1, 1, m, 7))
    bx += ears("small", "skin")
    if stage == 0:
        return bx
    bx += plate_face("head", rnd, (-4, 4, -8, -6), "z-", -4, (0.4 * grow, 0.9 * grow), m, 50, cell=(1, 3))
    bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.5 * grow, 1.5 * grow), m, 100, cell=(2, 3))
    bx += plate_face("head", rnd, (-4, 4, -8, -1 - shape), "z+", 4, (0.5 * grow, 1.4 * grow), m, 200, cell=(1, 2))
    bx += plate_face("head", rnd, (0, 4, -8, -5), "x-", -4, (0.3 * grow, 0.9 * grow), m, 300, cell=(1, 2))
    bx += plate_face("head", rnd, (0, 4, -8, -5), "x+", 4, (0.3 * grow, 0.9 * grow), m, 400, cell=(1, 2))
    for k, (x, z) in enumerate(((-5.0, -3.0), (3.0, -3.0), (-5.2, 0.5), (3.2, 0.5), (-2.0, 3.4), (0.4 + shape, 3.6))):
        bx.append(H(x, -9.4 + 0.3 * (k % 2) - (grow - 1) * 1.2, z, 2, 1, 2, "leaf", 20 + k))
    if stage == 3:
        # overgrown: branches up through the leaves (no helmet fits)
        bx += chain((-2.5, -9.5, -0.5), [(0, -1, 0), (-0.5, -1, 0.3), (-0.6, -1, 0.3)], m, 1400)
        bx += chain((2.0, -9.8, 0.5), [(0, -1, 0), (0.6, -1, 0.2), (0.6, -0.8, 0.3)], m, 1410)
    return bx


def tideborn(shape):
    bx = [H(-4.0, -5.2, -4.8, 8, 1, 1, "sea", 1), H(-1.5, -2.2 + 0.2 * shape, -4.7, 3, 1, 1, "sea", 2)]
    for k in range(3):
        bx += pair(-4.7, -3.6 + 0.2 * k, -3.2 + 1.1 * k, 1, 3, 1, "gill", 10 + k)
    return bx


def sea_brow(m, seed=1):
    return [H(-4.2, -5.4, -4.9, 8, 1, 2, m, seed)]


def reefcrowned(shape):
    bx = sea_brow("sea") + pair(-4.7, -3.4, -2.8, 1, 3, 1, "gill", 10)
    for k, (x, z, n) in enumerate(((-3, -2, 3), (-0.5, -3, 4), (2, -1.5, 3), (-2, 1.5, 2), (1.5, 2, 3 - shape))):
        bx += chain((x, -8.5, z), [(0, -1, 0)] * (n - 1) + [(0.6, -0.6, 0)], "coral", 30 + 10 * k)
        bx.append(H(x - 1.4, -9.0 - n * 0.6, z - 0.5, 1, 1, 1, "coral", 90 + k))
    return bx


def abyssal(shape):
    bx = [H(-3.0, -8.6, -4.0, 6, 2, 6, "abyss", 1, True), H(-4.4, -5.6, -5.0, 9, 2, 2, "abyss", 2, True)]
    bx += pair(-4.8, -3.0, -3.4, 1, 2, 3, "abyss", 3, True)
    return bx


def greyfin(shape):
    return [H(-3.0, -3.8, -6.6 - shape * 0.4, 6, 2, 3, "shark", 1), H(-2.0, -3.4, -8.2 - shape * 0.4, 4, 1, 2, "shark", 2),
            H(-3.0, -1.8, -6.0, 6, 2, 2, "teeth", 3), H(-4.2, -5.6, -4.8, 8, 1, 1, "shark", 4)]


def mantawing(shape):
    bx = [H(-4.4, -5.6, -4.8, 9, 1, 1, "manta", 1)]
    bx += pair(0, 0, -3, 1, 3, 3, "manta", 2, piv=(-4.0, -5.0, -3.0), rot=(10, 20, 0))
    bx += pair(0, 0.5, -5, 1, 2, 2, "manta", 3, piv=(-4.0, -5.0, -3.0), rot=(10, 20, 0))
    return bx


def eightarm(shape):
    bx = [H(-3.5, -10.0, -1.0, 7, 3, 6, "octo", 1), H(-2.5, -11.5, 0.0, 5, 2, 4, "octo", 2)]
    for k, x in enumerate((-2.5, -1.0, 0.5, 2.0)):
        curl = 0.25 if (k + shape) % 2 else -0.25
        bx += chain((x, -0.5, -4.4), [(0, 1, -0.1), (curl, 1, 0.1), (curl, 0.9, 0.3), (curl * 2, 0.6, 0.4)], "octo", 10 + 10 * k)
    return bx


def lanternjaw(shape):
    bx = [H(-3.5, -1.6, -6.0, 7, 2, 3, "angler", 1), H(-3.5, -1.0, -6.4, 7, 1, 1, "teeth", 2), H(-4.2, -5.6, -4.9, 8, 1, 2, "angler", 3)]
    bx += chain((0, -8.4, -3.0), [(0, -1, -0.4), (0, -0.8, -0.8), (0, -0.2, -1.0), (0, 0.4, -1.0)], "angler", 10)
    bx.append(H(-1.0, -9.6 + shape * 0.4, -7.2, 2, 2, 2, "lure", 20, True))
    return bx


def driftbell(shape):
    bx = [H(-5.0, -10.0, -5.0, 10, 3, 10, "jelly", 1, True), H(-4.0, -11.0, -4.0, 8, 1, 8, "jelly", 2, True)]
    for k, (x, z) in enumerate(((-5, -2), (-5, 2), (4, -2), (4, 2), (-2, 4), (1, 4))):
        bx += chain((x + 0.5, -7.0, z), [(0, 1, 0)] * (3 + (k + shape) % 2), "jelly", 10 + 10 * k)
    return bx


def moray(shape):
    return [H(-2.0, -3.6, -6.6, 4, 2, 3, "moray", 1), H(-3.0, -1.8, -5.8, 6, 2, 2, "teeth", 2), H(-4.2, -5.4, -4.8, 8, 1, 1, "moray", 3)]


def shellclaw(shape):
    rnd = random.Random(31 + shape)
    bx = [H(-4.6, -6.4, -5.2, 9, 2, 2, "crab", 1)] + plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.4, 1.0), "crab", 100, cell=(2, 4))
    bx += pair(0, 0, -1, 1, 2, 1, "crab", 2, piv=(-1.2, -2.0, -4.4), rot=(-10, 0, -14))
    bx += pair(0, 1.6, -1.6, 1, 1, 1, "crab", 3, piv=(-1.2, -2.0, -4.4), rot=(-10, 0, -14))
    return bx


def spinepuff(shape):
    bx = [H(-1.5, -1.5, -5.2, 3, 2, 1, "puffer", 1)]
    bx += pair(-4.6, -3.0, -4.8, 2, 3, 2, "puffer", 2)
    for k, (x, y, z) in enumerate(((-3, -8.8, -2), (0, -9.0, -1), (2.5, -8.8, 1), (-1.5, -8.8, 2.5), (-5, -5, 0), (4.5, -5, 0), (-5, -2, -2), (4.5, -2, -2))):
        bx.append(H(x, y, z, 1, 1, 1, "bone", 10 + k))
    return bx


def lionmane(shape):
    bx = sea_brow("lion")
    for k in range(7):
        a = -70 + k * 23
        bx.append(H(-0.5, -6, -0.5, 1, 6, 1, "lion", 10 + k, piv=(0, -7.5, 1.5), rot=(-25 - 10 * (k % 2), 0, a)))
    return bx


def weedfrond(shape):
    bx = [H(-1.0, -3.0, -7.6, 2, 1, 4, "frond", 1), H(-1.5, -3.4, -8.4, 3, 2, 1, "frond", 2)]
    for k, (x, y, z, r) in enumerate(((-4.6, -7, -1, 20), (3.6, -7, -1, -20), (-4.6, -4, 1, 30), (3.6, -4, 1, -30), (-1, -9, 1, 0))):
        bx.append(H(0, -1, 0, 1, 2, 3, "frond", 10 + k, piv=(x, y, z), rot=(-30, r, 0)))
    return bx


def swordbill(shape):
    return [H(-1.5, -3.0, -6.0, 3, 2, 2, "sword", 1), H(-0.5, -2.5, -12.6 + shape, 1, 1, 7 - shape, "sword", 2), H(-4.2, -5.4, -4.8, 8, 1, 1, "sword", 3)]


def frillback(shape):
    bx = pair(-2.5, -11.0, -2.0, 1, 3, 1, "slug", 1) + pair(-2.6, -11.6, -2.2, 1, 1, 1, "bone", 2)
    for k in range(5):
        bx.append(H(-0.5, -9.0 - (k % 2) * 0.6, -2.0 + k * 1.4, 1, 2, 1, "slug", 10 + k))
    return bx


def oldshell(shape):
    rnd = random.Random(41 + shape)
    return [H(-1.5, -3.2, -6.4, 3, 2, 2, "turtle", 1), H(-1.0, -1.6, -6.6, 2, 1, 1, "turtle", 2), H(-4.4, -5.8, -5.0, 9, 2, 2, "turtle", 3)] + \
        plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.5, 1.2), "turtle", 100, cell=(2, 3))


def sylvan(shape):
    bx = ears("small", "skin") + [H(-4.2, -5.4, -4.6, 8, 1, 1, "vine", 1)]
    for k, x in enumerate((-3.5, -0.5, 2.5)):
        bx.append(H(x, -6.2 + (k + shape) % 2 * 0.3, -4.9, 1, 1, 1, "leaf", 10 + k))
    bx += pair(-4.5, -1.2, -4.4, 2, 1, 1, "skin", 20)
    return bx


def thornrose(shape):
    bx = ears("small", "skin") + [H(-4.2, -5.4, -4.6, 8, 1, 1, "vine", 1)]
    for k, (x, y, z) in enumerate(((-3.6, -6.0, -4.9), (-1.2, -6.2, -4.9), (1.6, -6.0, -4.9), (3.4, -2.2, -4.6), (-4.6, -2.6, -3.6), (-2, -8.8, 0), (2, -8.8, 2))):
        bx.append(H(x, y, z, 1, 1, 1, "thorn", 10 + k))
    side = -1 if shape == 0 else 1
    rose = [H(-6.0, -8.0, -2.4, 2, 2, 2, "rose", 30), H(-6.4, -7.0, -1.2, 1, 1, 2, "leaf", 31)]
    bx += rose if side < 0 else [mirror(b) for b in rose]
    return bx


def blossomkin(shape):
    bx = ears("small", "skin") + pair(-4.5, -1.2, -4.4, 2, 1, 1, "skin", 20)
    cl = [H(-6.2, -8.2, -2.0, 2, 2, 2, "blossom", 30), H(-5.6, -9.2, -0.6, 2, 1, 2, "blossom", 31), H(-6.6, -7.2, -0.4, 1, 1, 1, "leaf", 32)]
    bx += cl if shape == 0 else [mirror(b) for b in cl]
    return bx


def changeling(shape):
    return ears("long", "skin") + [H(-1.0, -0.6, -4.8, 2, 2, 1, "skin", 1)] + pair(-4.6, -2.2, -4.5, 2, 1, 1, "skin", 2) + \
        [H(-4.0, -5.2, -4.6, 8, 1, 1, "moss", 3)]


def sprite(shape):
    bx = ears("small", "skin") + [H(-0.5, -2.4, -4.8, 1, 1, 1, "skin", 1)]
    for k, (x, y) in enumerate(((-3.2, -1.2), (2.4, -1.4), (-2.4, -0.8), (3.2, -0.8))):
        bx.append(H(x, y, -4.4, 1, 1, 1, "cap", 10 + k, True))
    return bx


def nymph(shape):
    return ears("fin", "sea") + [H(-4.0, -5.2, -4.6, 8, 1, 1, "sea", 1)] + pair(-4.5, -1.2, -4.4, 2, 1, 1, "skin", 20)


def faerie(shape):
    bx = ears("small", "skin")
    for k in range(7):
        x = -4.6 + k * 1.4
        bx.append(H(x, -8.4 - (k % 2) * 0.6, -4.6, 1, 2, 1, "petal", 10 + k))
    return bx


def highelf(shape):
    return ears("long", "skin") + pair(-4.5, -1.8, -4.5, 2, 1, 1, "skin", 20) + [H(-4.2, -6.6, -4.4, 8, 1, 1, "gold", 1)]


def moonelf(shape):
    return ears("long", "skin") + pair(-4.5, -1.8, -4.5, 2, 1, 1, "skin", 20) + \
        [H(-1.5, -7.2, -4.5, 3, 1, 1, "silver", 1), H(-2.0, -6.6, -4.5, 1, 1, 1, "silver", 2), H(1.0, -6.6, -4.5, 1, 1, 1, "silver", 3)]


def bloodelf(shape):
    return ears("up", "skin") + pair(-4.6, -2.0, -4.6, 2, 1, 1, "skin", 20) + [H(-0.5, -6.6, -4.4, 1, 2, 1, "rose", 1)]


def verdant(shape, cap=False, moss=False):
    bx = [H(-4.0, -5.4, -4.7, 8, 1, 1, "verdant", 1), H(-3.0, -6.4, -4.5, 6, 1, 1, "verdant", 2)]
    bx += pair(-4.4, -1.6, -4.6, 2, 1, 1, "verdant", 3)
    if cap:
        for k, (x, z) in enumerate(((-3, -2), (1, -3), (-1, 1), (2.4, 1.5 + shape), (-4.8, -0.5))):
            bx.append(H(x + 0.5, -9.0, z + 0.5, 1, 1, 1, "stalk", 10 + k))
            bx.append(H(x, -10.0, z, 2, 1, 2, "cap", 20 + k, True))
    if moss:
        rnd = random.Random(61 + shape)
        bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.5, 1.2), "moss", 100, cell=(2, 3))
        bx.append(H(-4.4, -6.2, -5.0, 9, 1, 2, "moss", 4))
    return bx


def emberborn(m):
    def make(shape):
        return [H(-4.5, -6.0, -5.4, 9, 2, 2, m, 1)] + pair(-4.8, -3.2 + 0.2 * shape, -4.9, 2, 2, 2, m, 2) + [H(-1.0, -3.0, -4.8, 2, 2, 1, m, 3)]
    return make


def frostborn(m):
    def make(shape):
        bx = [H(-4.2, -5.4, -4.8, 8, 1, 1, m, 1)]
        for k, (x, r) in enumerate(((-3.5, -20), (-1.0, 8), (1.5, -6), (3.0, 22))):
            bx.append(H(-0.5, -3, -0.5, 1, 3, 1, m, 10 + k, piv=(x, -5.4, -4.6), rot=(-30, 0, r)))
        bx += pair(0, -2, -0.5, 1, 2, 1, m, 20, piv=(-4.4, -2.0, -4.0), rot=(-15, 0, 30))
        if shape:
            bx.append(H(-0.5, -2.5, -0.5, 1, 3, 1, m, 30, piv=(0, -5.6, -4.6), rot=(-35, 0, 0)))
        return bx
    return make


def endborn(shape, m="end", nub="chorus", grown=False):
    bx = [H(-4.0, -8.6, -4.6, 8, 2, 2, m, 1)]
    bx += pair(-4.8, -8.0, -2.0, 1, 1, 1, nub, 10) + pair(-5.4, -9.0, -2.0, 1, 1, 1, nub, 11)
    if grown:
        for k, side in enumerate((-1, 1)):
            bx += chain((4.4 * side, -9.6, -1.6), [(0.6 * side, -0.8, 0.2), (0.2 * side, -1, 0), (-0.4 * side, -0.8, 0.4)], nub, 20 + 10 * k)
        bx.append(H(-1.0, -10.4, 1.0 + shape, 2, 2, 2, nub, 40))
    return bx


def dragonblood(m, hm):
    def make(shape):
        # A keystone between the eyes, stepped brows and cheek guards leave the eye rows open.
        bx = [H(-1, -6.5, -5.1, 2, 2, 2, m, 1), H(-0.5, -4.7, -5.3, 1, 2, 2, m, 2)]
        bx += pair(-3, -0.5, -1, 3, 1, 2, m, 3, piv=(-0.8, -5.55, -3.85), rot=(0, 0, 16))
        bx += pair(-4.5, -2.9, -4.7, 2, 1, 3, m, 4)
        bx += pair(-4.7, -2.3, -2.1, 1, 2, 4, m, 5)
        bx += pair(-4.6, -8.4, -3.3, 2, 3, 3, m, 6)
        if m == "gscale":
            # The hoard forms a crown, gilded tines flanking a central peak.
            bx += pair(-4.9, -10.2, -2.8, 2, 2, 3, hm, 7)
            bx += pair(-4.8, -11.9, -2.5, 1, 2, 2, "gold", 8)
            bx += pair(-2.7, -9.6, -4.3, 1, 2, 2, hm, 9)
            bx += [H(-1, -9.2, -4.6, 2, 3, 2, hm, 10), H(-0.5, -10.9, -4.4, 1, 2, 1, "gold", 11)]
        elif m == "iscale":
            # A fan of long ice shards with short secondary tines.
            bx += pair(-1, -3.6, -1, 2, 4, 2, m, 7, piv=(-3.6, -8, -1.6), rot=(-28, 0, -24))
            bx += pair(-0.5, -5.3, -0.5, 1, 2, 1, "rime_tip", 8, piv=(-3.6, -8, -1.6), rot=(-28, 0, -24))
            bx += pair(-0.5, -3.6, -0.5, 1, 4, 1, "rime_tip", 9, piv=(-3.9, -7, -0.9), rot=(-61, 0, -46))
        elif m == "sscale":
            # Lightning forks. Only the outer tips spark in thunder.
            bx += pair(-6.2, -9.7, -2.5, 3, 2, 2, hm, 7)
            bx += pair(-6, -11.4, -1.9, 1, 2, 2, m, 8)
            bx += pair(-7.3, -11.9, -0.5, 2, 1, 3, "storm_tip", 9)
            bx += pair(-7.6, -9.2, -1.1, 2, 1, 2, "storm_tip", 10)
        elif m == "vscale":
            # Low swept horns and paired acid-stained fangs below the cheeks.
            bx += pair(-5.1, -8.8, -0.7, 2, 2, 4, hm, 7)
            bx += pair(-5, -8.3, 3, 1, 1, 3, "acid_tip", 8)
            bx += pair(-5.9, -6.7, -1.2, 2, 2, 3, m, 9)
            bx += pair(-3.8, -2.4, -5.2, 1, 2, 1, "acid_tip", 10)
        else:
            # Fire blood. A heavy backward sweep curves up to a charcoal point.
            bx += pair(-5, -9.4, -1.5, 2, 2, 4, hm, 7)
            bx += pair(-5.4, -10.6, 1.8, 2, 2, 3, hm, 8)
            bx += pair(-5.2, -12.1, 4.1, 1, 2, 2, hm, 9)
        return bx
    return make


def deepborn(m, extra):
    def make(shape):
        bx = [H(-4.6, -6.0, -5.6, 9, 2, 3, m, 1), H(-1.0, -4.0, -5.0, 2, 3, 1, m, 2)]
        if extra == "sculk":
            for k, side in enumerate((-1, 1)):
                bx += [H(4.0 * side - (2 if side < 0 else 0), -8.0, -3.0 + shape, 2, 2, 3, "sculk", 10 + k, True),
                       H(4.4 * side - (1 if side < 0 else 0), -9.4, -2.0 + shape, 1, 2, 1, "sculk", 20 + k, True)]
        elif extra == "geode":
            for k, (x, z, r) in enumerate(((-4.2, -2.0, 25), (3.4, -2.0, -25), (-2.0, 0.5, 10), (1.0, 1.5, -12), (-0.5, -1.5, 0))):
                bx.append(H(-0.5, -4 + (k % 2), -0.5, 1, 4 - (k % 2), 1, "amethyst", 30 + k, True, piv=(x, -8.0, z), rot=(0, 0, r)))
        else:
            bx += pair(-4.8, -3.6, -4.0, 1, 3, 3, "pale", 40)
        return bx
    return make


def divine(m, gem, extra=None):
    def make(shape):
        bx = [H(-4.4, -6.8, -4.6, 9, 1, 1, m, 1), H(-4.6, -6.8, -4.4, 1, 1, 8, m, 2), H(3.6, -6.8, -4.4, 1, 1, 8, m, 3),
              H(-0.5, -7.6, -4.9, 1, 1, 1, gem, 4, True)]
        bx += pair(-4.5, -1.8, -4.5, 2, 1, 1, "skin", 20)
        if extra == "feather":
            bx += pair(0, -3, 0, 1, 3, 2, "feather", 30, piv=(-4.8, -6.8, -2.0), rot=(-25, 0, -20))
        return bx
    return make


def biobuilt(m):
    def make(shape):
        return [H(-4.4, -6.0, -4.8, 9, 1, 1, m, 1)] + pair(-4.7, -1.8, -4.7, 3, 2, 1, m, 2) + pair(-4.8, -4.2, -3.6, 1, 3, 3, m, 3) + \
            ([H(-0.5, -8.6, -3.0, 1, 1, 6, m, 4)] if shape else [])
    return make


def rubber(m):
    def make(shape):
        return [H(-1.0, -2.4, -5.2, 2, 2, 1, m, 1)] + pair(-4.2, -1.2, -4.8, 2, 1, 1, m, 2)
    return make


def beast(fm, kind):
    def make(shape):
        if kind == "first":
            return [H(-1.5, -3.0, -6.4, 3, 2, 3, fm, 1), H(-1.0, -3.4, -6.8, 2, 1, 1, "nose", 2), H(-1.0, -1.0, -5.6, 2, 1, 2, "white", 3)]
        if kind == "canine":
            return [H(-1.5, -3.6, -8.0, 3, 3, 5, fm, 1), H(-1.0, -4.0, -8.4, 2, 1, 1, "nose", 2), H(-1.5, -0.8, -7.0, 3, 1, 4, fm, 3),
                    H(-1.5, -1.2, -7.6, 3, 1, 1, "teeth", 4)]
        if kind == "feline":
            return [H(-1.5, -2.8, -5.8, 3, 2, 2, fm, 1), H(-0.5, -3.0, -6.0, 1, 1, 1, "pink", 2), H(-1.0, -1.0, -5.4, 2, 1, 1, "white", 3)] + \
                pair(-2.6, -2.4, -5.2, 1, 1, 1, "white", 4)
        if kind == "kitsune":
            return [H(-1.0, -3.4, -8.0, 2, 2, 4, fm, 1), H(-0.5, -3.6, -8.4, 1, 1, 1, "nose", 2), H(-1.0, -1.4, -7.0, 2, 1, 3, "white", 3)]
        if kind == "avian":
            return [H(-1.5, -4.0, -6.6, 3, 2, 3, "beak", 1), H(-1.0, -2.8, -7.4, 2, 2, 1, "beak", 2), H(-1.0, -2.2, -5.8, 2, 1, 2, "beak", 3),
                    H(-4.2, -5.6, -4.8, 8, 1, 1, "feather", 4)]
        if kind == "arachnid":
            return pair(0, 0, -1, 1, 3, 1, "chitin", 1, piv=(-1.4, -2.0, -4.4), rot=(-14, 0, -10)) + \
                pair(0, 2.6, -1.2, 1, 1, 1, "fang", 2, piv=(-1.4, -2.0, -4.4), rot=(-14, 0, -10))
        if kind == "serpen":
            return [H(-2.0, -3.0, -6.6, 4, 2, 3, "serpen", 1)] + pair(-1.6, -1.2, -6.2, 1, 2, 1, "fang", 2) + [H(-4.2, -5.4, -4.7, 8, 1, 1, "serpen", 3)]
        if kind == "scalebound":
            bx = [H(-2.0, -3.4, -7.4, 4, 3, 4, "lizard", 1), H(-4.4, -5.8, -4.9, 9, 1, 2, "lizard", 2), H(-2.0, -1.0, -6.6, 4, 1, 3, "lizard", 3)]
            for k in range(4):
                bx.append(H(-0.5, -9.0 + (k % 2) * 0.3, -2.5 + k * 1.6, 1, 1 + (k % 2), 1, "lizard", 10 + k))
            return bx
        return []
    return make


def hollow(kind):
    def make(shape):
        if kind == "first":
            return [H(-4.2, -5.6, -4.8, 8, 1, 1, "hollow", 1)] + pair(-4.6, -2.0, -4.6, 2, 1, 1, "hollow", 2) + [H(-1.0, -0.8, -4.5, 2, 1, 1, "hollow", 3)]
        if kind == "zombie":
            return [H(-4.2, -5.4, -4.7, 8, 1, 1, "flesh", 1), H(-2.5, -1.2, -4.6, 5, 1, 1, "teeth", 2), H(-2.0 + shape, -0.4, -4.6, 2, 2, 1, "flesh", 3),
                    H(1.4, -2.0, -4.5, 2, 1, 1, "rot", 4)]
        if kind == "skeleton":
            return [H(-3.0, -1.6, -5.2, 6, 2, 2, "teeth", 1), H(-4.4, -5.4, -4.9, 9, 1, 2, "bone", 2), H(-3.5, 0.0, -4.8, 7, 1, 3, "bone", 3)] + \
                pair(-4.8, -2.4, -4.6, 2, 1, 2, "bone", 4)
        if kind == "wraith":
            bx = pair(-4.6, -2.4, -4.4, 2, 1, 1, "mist", 1) + [H(-4.0, -5.4, -4.6, 8, 1, 1, "mist", 2)]
            for k, x in enumerate((-3.0, -1.0, 1.0, 2.6)):
                bx += chain((x, 0.6, -3.6), [(0, 1, 0.3)] * (2 + (k + shape) % 2), "mist", 10 + 10 * k)
            return bx
        if kind == "reaper":
            return [H(-4.6, -6.0, -5.4, 9, 2, 2, "rbone", 1), H(-3.0, -1.4, -5.4, 6, 2, 2, "teeth", 2), H(-3.5, 0.2, -5.0, 7, 1, 2, "rbone", 3)] + \
                pair(-4.8, -3.0, -4.8, 2, 2, 2, "rbone", 4)
        return []
    return make


def stoneborn_look(m):
    return lambda shape, stage=1: stone_plates(m, shape, stage)




def glowcap_arms(shape):
    """Glowcap (Andy: "glowcaps should come from the arms like the pink ovals are"): the leafy brow, and the little caps
    growing out of the arms where the spots on the skin are, none on the crown."""
    bx = [H(-4.0, -5.4, -4.7, 8, 1, 1, "verdant", 1), H(-3.0, -6.4, -4.5, 6, 1, 1, "verdant", 2)] + pair(-4.4, -1.6, -4.6, 2, 1, 1, "verdant", 3)
    k = 10
    def front(part, x, y, big=True):
        nonlocal k
        bx.append(Box(part, x, y, -3.0, 1, 1, 1, "stalk", k)); bx.append(Box(part, x - 0.5, y - 0.5, -4.0, 2, 2, 1, "cap", k + 1, True)) if big else \
            bx.append(Box(part, x, y, -3.6, 1, 1, 1, "cap", k + 1, True)); k += 2
    def side(part, sx, z, y, big=True):
        nonlocal k
        s = -1 if sx < 0 else 1
        bx.append(Box(part, sx + (0 if s > 0 else -1), y, z, 1, 1, 1, "stalk", k))
        bx.append(Box(part, sx + (1 if s > 0 else -2) * (1 if big else 0.6), y - 0.5, z - 0.5, 1, 2 if big else 1, 2 if big else 1, "cap", k + 1, True)); k += 2
    # right arm (box x -3..1): the spots on its front at the top and middle, on its outer side lower down
    front("right_arm", -1.0, 2.5); front("right_arm", -2.2, 5.6, False); side("right_arm", -3, -1.5, 4.5); side("right_arm", -3, -0.5, 6.8, False)
    # left arm (box x -1..3)
    front("left_arm", 0.6, 4.8); front("left_arm", -0.4, 1.2, False); side("left_arm", 3, 1.2, 5.4); side("left_arm", 3, -0.6, 2.2 + shape, False)
    return bx


def ember_patches(m, shape):
    """Emberborn (Andy: "more like patches of the embers, very slightly raised off the skin, not completely engulfed"): the
    skin stays skin; here and there a patch of small ember plates sits a hair proud of it, cracks glowing. Shape 0 a few
    patches, shape 1 more."""
    rnd = random.Random(9101 + shape * 17)
    eye = lambda a, b: -4 <= b < -1 and (-4 <= a < -1 or 1 <= a < 4)
    many = shape == 1
    bx = []

    def face(part, rect, axis, surf, seed, centres, skip=None):
        nonlocal bx
        a0, a1, b0, b1 = rect
        cs = []
        for (ca, cb, r) in centres:
            cs.append((ca, cb, r))
        def inside(a, b):
            for (ca, cb, r) in cs:
                d = ((a + 0.5 - ca) ** 2 + ((b + 0.5 - cb) * 0.8) ** 2) ** 0.5
                if d < r + (FH(a * 31 + b * 7 + seed) % 100) / 100 * 0.9 - 0.45:
                    return True
            return False
        sk = lambda a, b: (skip and skip(a, b)) or not inside(a, b)
        bx += plate_face(part, rnd, rect, axis, surf, (0.12, 0.28), m, seed, skip=sk, depth=1, cell=(1, 2))

    # the head: a patch on one cheek running up to the temple, one at the back of the neck (more: the other brow, the crown)
    face("head", (-4, 4, -8, 0), "z-", -4, 100, [(-3.0, -6.0, 1.7)] + ([(3.0, -0.6, 1.5)] if many else []), eye)
    face("head", (-4, 4, -8, 0), "x-", -4, 300, [(-1.5, -3.0, 1.8)])
    face("head", (-4, 4, -8, 0), "z+", 4, 500, [(1.0, -1.0, 1.6)])
    if many:
        face("head", (-4, 4, -4, 4), "y-", -8, 200, [(1.5, 0.5, 1.6)])
        face("head", (-4, 4, -8, 0), "x+", 4, 400, [(2.0, -6.0, 1.3)])
    # the arms: the shoulder cap and the forearm on the right, the elbow and the back of the hand on the left
    face("right_arm", (-3, 1, -2, 2), "y-", -2, 600, [(-2.0, -0.5, 1.6)])
    face("right_arm", (-2, 2, -2, 10), "x-", -3, 700, [(0.0, -0.5, 1.8), (0.5, 6.5, 1.6)])
    face("right_arm", (-3, 1, -2, 10), "z-", -2, 800, [(-2.2, 7.0, 1.5)] + ([(-1.0, 1.0, 1.4)] if many else []))
    face("left_arm", (-2, 2, -2, 10), "x+", 3, 900, [(0.5, 3.5, 1.7)] + ([(-1.0, 8.5, 1.4)] if many else []))
    face("left_arm", (-1, 3, -2, 10), "z+", 2, 950, [(1.5, 4.0, 1.5)])
    face("left_arm", (-1, 3, -2, 10), "z-", -2, 980, [(1.0, 9.0, 1.3)])
    # the body and legs: no raised patches (they'd poke through the clothes); in game their patches are painted on the
    # skin under the clothes, like the Stoneborn's rock layer
    return bx


def coal(base, dark, hot):
    """A patch's plate: dark cooled rock, its edges and a crack or two glowing (none glow on the Ashen)."""
    rocky = rock(base, dark, shade(base, 1.25))
    def paint(img, glow, x0, y0, w, h, face, b):
        rocky(img, glow, x0, y0, w, h, face, b)
        if hot is None:
            return
        rnd = random.Random(b.seed * 7 + FH(face) % 97)
        for j in range(h):
            for i in range(w):
                edge = i in (0, w - 1) or j in (0, h - 1)
                if (edge and rnd.random() < 0.25) or rnd.random() < 0.08:
                    c = mix(dark, hot, 0.55 + rnd.random() * 0.3)
                    img.putpixel((x0 + i, y0 + j), c)
                    glow.putpixel((x0 + i, y0 + j), shade(hot, 0.85))
    return paint


MATS["coal_e"] = coal(hexc(0x2E2826), hexc(0x140E0C), hexc(0xFF8A2A))
MATS["coal_s"] = coal(hexc(0x262C34), hexc(0x0C1016), hexc(0x6CEEFF))
MATS["coal_a"] = coal(hexc(0x8C8682), hexc(0x5C5856), None)
# a skin box is painted a light grey here and tinted by the wearer's own skin colour in game
MATS["skin"] = flat(hexc(0xF4F4F4), hexc(0xD8D8D8))


# ---------------------------------------------------------------- the looks the game draws
# key in game ("k:<heritage>" for a heritage's first look, "v:<look>" for a variant), its file, its design, when its lit parts
# glow (always, night, storm), and whether it grows (four stages, the Dryad's bark).
# Tideborn (Andy's mockup 3 picks): the new heads on the Tideborn, Reefcrowned and Abyssal (with their fins), on the
# Eightarm and Lanternjaw on top of their sea parts, and on the Moray, Greyfin, Swordbill and Oldshell; the other seven keep
# only their sea parts. Ember looks (mockup 4): "more patches" for everyone.

def ember_look(m):
    return lambda shape: ember_patches(m, 1)


GAME = [
    ("k:tideborn", "tideborn", tideborn, "always"),
    ("v:reefcrowned", "reefcrowned", reefcrowned, "always"),
    ("v:abyssal", "abyssal", abyssal, "night"),
    ("v:greyfin", "greyfin", greyfin, "always"),
    ("v:eightarm", "eightarm", eightarm, "always"),
    ("v:lanternjaw", "lanternjaw", lanternjaw, "always"),
    ("v:moray", "moray", moray, "always"),
    ("v:swordbill", "swordbill", swordbill, "always"),
    ("v:oldshell", "oldshell", oldshell, "always"),
    ("k:sylvan", "sylvan", sylvan, "always"),
    ("v:thornrose", "thornrose", thornrose, "always"),
    ("v:blossomkin", "blossomkin", blossomkin, "always"),
    ("v:changeling", "changeling", changeling, "night"),
    ("v:sprite", "sprite", sprite, "always"),
    ("v:nymph", "nymph", nymph, "always"),
    ("v:faerie", "faerie", faerie, "night"),
    ("v:highelf", "highelf", highelf, "always"),
    ("v:moonelf", "moonelf", moonelf, "night"),
    ("v:bloodelf", "bloodelf", bloodelf, "always"),
    ("k:verdant", "verdant", lambda s: verdant(s), "always"),
    ("v:glowcap", "glowcap", glowcap_arms, "night"),
    ("v:mosshide", "mosshide", lambda s: verdant(s, moss=True), "always"),
    ("k:emberborn", "emberborn", ember_look("coal_e"), "always"),
    ("v:soulflame", "soulflame", ember_look("coal_s"), "always"),
    ("v:ashen", "ashen", ember_look("coal_a"), "always"),
    ("k:frostborn", "frostborn", frostborn("ice"), "always"),
    ("v:rimeglass", "rimeglass", frostborn("rimeglass"), "always"),
    ("v:aurora", "aurora", frostborn("aurora"), "night"),
    ("k:endborn", "endborn", lambda s: endborn(s), "always"),
    ("v:chorusgrown", "chorusgrown", lambda s: endborn(s, grown=True), "always"),
    ("v:voidpale", "voidpale", lambda s: endborn(s, "void", "void"), "always"),
    ("k:dragonblood", "dragonblood", dragonblood("dscale", "horn"), "night"),
    ("v:goldscale", "goldscale", dragonblood("gscale", "ghorn"), "night"),
    ("v:rimewyrm", "rimewyrm", dragonblood("iscale", "horn"), "night"),
    ("v:stormwyrm", "stormwyrm", dragonblood("sscale", "horn"), "storm"),
    ("v:venomscale", "venomscale", dragonblood("vscale", "horn"), "night"),
    ("k:deepborn", "deepborn", deepborn("deep", "sculk"), "always"),
    ("v:hollow", "hollowdeep", deepborn("pale", "pale"), "always"),
    ("v:geode", "geode", deepborn("deep", "geode"), "always"),
    ("k:divine", "divine", divine("gold", "star"), "always"),
    ("v:starlit", "starlit", divine("silver", "star"), "always"),
    ("v:seraphic", "seraphic", divine("gold", "star", "feather"), "always"),
    ("k:biobuilt", "biobuilt", biobuilt("steel"), "always"),
    ("v:brassbound", "brassbound", biobuilt("brass"), "always"),
    ("v:opaline", "opaline", biobuilt("pearl"), "always"),
    ("k:rubberfolk", "rubberfolk", rubber("rubber"), "always"),
    ("v:candystripe", "candystripe", rubber("candy"), "always"),
    ("v:berrygloss", "berrygloss", rubber("berry"), "always"),
    ("k:beastfolk", "beastfolk", beast("fur", "first"), "always"),
    ("v:arachnid", "arachnid", beast("chitin", "arachnid"), "always"),
    ("v:avian", "avian", beast("feather", "avian"), "always"),
    ("v:canine", "canine", beast("cfur", "canine"), "always"),
    ("v:feline", "feline", beast("ffur", "feline"), "always"),
    ("v:kitsune", "kitsune", beast("kfur", "kitsune"), "always"),
    ("v:serpen", "serpen", beast("serpen", "serpen"), "always"),
    ("v:scalebound", "scalebound", beast("lizard", "scalebound"), "always"),
    ("k:hollow", "hollow", hollow("first"), "always"),
    ("v:zombie", "zombie", hollow("zombie"), "always"),
    ("v:skeleton", "skeleton", hollow("skeleton"), "always"),
    ("v:wraith", "wraith", hollow("wraith"), "always"),
    ("v:reaper", "reaper", hollow("reaper"), "always"),
]
# the Dryad's bark grows back like the Stoneborn's stone: shape by the UUID, then its four stages
GROWING = [("v:dryad", "dryad", lambda shape, stage: dryad_bark(shape, stage), "always")]


def bake(tag, boxes):
    """One form: pack its boxes on a sheet, paint it (and its glow twin), and give its boxes for looks.json."""
    if not boxes:
        return None
    width, height = pack(boxes, 128)
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for b in boxes:
        b.mat_knot = b.seed in (1, 5, 6)
        for (face, x0, y0, w, h) in faces(b):
            MATS[b.mat](img, glow, x0, y0, w, h, face, b)
    img.save(os.path.join(OUT, tag + ".png"))
    lit = glow.getbbox() is not None
    if lit:
        glow.save(os.path.join(OUT, tag + "_glow.png"))
    elif os.path.exists(os.path.join(OUT, tag + "_glow.png")):
        os.remove(os.path.join(OUT, tag + "_glow.png"))
    rows = []
    for b in boxes:
        row = [b.part, round(b.x, 3), round(b.y, 3), round(b.z, 3), b.w, b.h, b.d, b.u, b.v, 1 if b.mat == "skin" else 0]
        if b.piv is not None:
            rx, ry, rz = b.rot or (0, 0, 0)
            row += [round(b.piv[0], 3), round(b.piv[1], 3), round(b.piv[2], 3), rx, ry, rz]
        rows.append(row)
    return {"tex": tag, "sheet": [width, height], "glow": lit, "boxes": rows}


# ---------------------------------------------------------------- the Emberborn's painted patches (body and legs, under clothes)

# a 64x64 skin's faces of the body and legs: (u, v, w, h)
BODY_FACES = {"body_front": (20, 20, 8, 12), "body_back": (32, 20, 8, 12), "rleg_out": (0, 20, 4, 12), "rleg_back": (12, 20, 4, 12),
              "lleg_front": (20, 52, 4, 12), "lleg_out": (24, 52, 4, 12)}
# the patches on them (Andy's mockup 4: "more patches"), in each face's own pixels: (face, centre a, centre b, radius)
BODY_PATCHES = [("body_front", 6.0, 2.5, 2.0), ("body_front", 1.0, 8.5, 1.6), ("body_back", 3.5, 10.0, 2.0), ("body_back", 6.0, 2.0, 1.8),
                ("rleg_out", 2.0, 2.5, 1.8), ("lleg_front", 2.5, 8.0, 1.6), ("lleg_out", 1.5, 3.0, 1.5), ("rleg_back", 2.0, 9.0, 1.4)]


def body_patches(key, mat):
    """The patches painted on the skin: rock plates with glowing cracks, a 64x64 mark sheet and its glow twin."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    glow = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    for n, (face, ca, cb, r) in enumerate(BODY_PATCHES):
        u, v, w, h = BODY_FACES[face]
        for b in range(h):
            for a in range(w):
                d = ((a + 0.5 - ca) ** 2 + ((b + 0.5 - cb) * 0.8) ** 2) ** 0.5
                if d < r + (FH(a * 31 + b * 7 + n) % 100) / 100 * 0.9 - 0.45:
                    box = Box("body", 0, 0, 0, 1, 1, 1, mat, 3000 + n * 50 + b * 8 + a)
                    MATS[mat](img, glow, u + a, v + b, 1, 1, "north", box)
    img.save(os.path.join(OUT, "ember_body_" + key + ".png"))
    if glow.getbbox() is not None:
        glow.save(os.path.join(OUT, "ember_body_" + key + "_glow.png"))


def main():
    os.makedirs(OUT, exist_ok=True)
    looks = {}
    for key, tag, make, when in GAME:
        forms = [f for f in (bake(f"{tag}_{s}", make(s)) for s in (0, 1)) if f is not None]
        if len(forms) == 2 and forms[0]["boxes"] == forms[1]["boxes"]:
            os.remove(os.path.join(OUT, f"{tag}_1.png"))
            if forms[1]["glow"]:
                os.remove(os.path.join(OUT, f"{tag}_1_glow.png"))
            forms = forms[:1]
        looks[key] = {"glow": when, "forms": forms}
    for key, tag, make, when in GROWING:
        forms = [bake(f"{tag}_{s}_{st}", make(s, st)) for s in (0, 1) for st in range(4)]
        looks[key] = {"glow": when, "stages": 4, "forms": forms}
    for key, mat in (("emberborn", "coal_e"), ("soulflame", "coal_s"), ("ashen", "coal_a")):
        body_patches(key, mat)
    os.makedirs(os.path.join(ROOT, "heritage_faces"), exist_ok=True)
    with open(os.path.join(ROOT, "heritage_faces", "looks.json"), "w") as f:
        json.dump({"looks": looks}, f, separators=(",", ":"))
    print(len(looks), "looks;", sum(len(l["forms"]) for l in looks.values()), "forms")


main()

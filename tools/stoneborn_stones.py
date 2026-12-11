"""Stoneborn stones (Andy, 2026-12-11, heritage faces picks and mockups 1-3): "stones on the stoneborn ... like the thing
from fantastic 4", grown back "like hair" and trimmed with pickaxes; "their whole body should get a rock layer, so the trimmed
is level with everything". Our own craggy plates (no character copied): every plate a box of whole pixels, painted on a sheet.

  python3 -I tools/stoneborn_stones.py

writes into Kingdoms' resources:
  assets/jaymoskingdoms/heritage_faces/stone.json   every form's boxes (shape 0-1 by UUID, stage 0-3): part, x y z w h d, u v
  textures/entity/heritage/stone/<stone>_<shape>_<stage>.png (+ _glow.png)   the sheets, per stone (stone, obsidian, magma)
  textures/entity/heritage/stoneborn_skin.png, variant/obsidian_skin.png, variant/magmavein_skin.png   the rock layer
Read by client/StoneLook. The mockups' generator (every look) is in the project files; this is the Stoneborn's part of it.
"""
import json
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
FH = {"top": 1, "bottom": 2, "west": 3, "north": 4, "east": 5, "south": 6}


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
        rnd = random.Random(b.seed * 31 + FH[face] * 131)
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
        rnd = random.Random(b.seed * 17 + FH[face] * 127)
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
        rnd = random.Random(b.seed * 7 + FH[face] * 113)
        for j in range(h):
            for i in range(w):
                c = shade(colour, 0.96 + rnd.random() * 0.06)
                if edge is not None and face == "north" and j == h - 1:
                    c = edge
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def fur(base):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 13 + FH[face] * 109)
        for j in range(h):
            for i in range(w):
                n = rnd.random()
                c = shade(base, 0.82) if n < 0.3 else (shade(base, 1.1) if n > 0.85 else base)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def leaf(base, vein):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 19 + FH[face] * 107)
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



def ember(base, dark, hot, chance=0.55):
    rocky = rock(base, dark, shade(base, 1.3))
    def paint(img, glow, x0, y0, w, h, face, b):
        rocky(img, glow, x0, y0, w, h, face, b)
        rnd = random.Random(b.seed * 5 + FH[face] * 97)
        if hot is None or rnd.random() > chance:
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


def H(x, y, z, w, h, d, mat, seed=0, glow=False, piv=None, rot=None, part="head"):
    return Box(part, x, y, z, w, h, d, mat, seed, glow, piv, rot)



def stone_game(m, shape, stage, seed=7001):
    """The raised stones of shape {@code shape} (0, 1: by UUID) at growth {@code stage} (0 just trimmed .. 3 overgrown): the
    head and the arms (the torso and legs have the layer painted on, under the clothes). Trimmed, every plate is cut down
    to one low even layer (Andy: "their whole body should get a rock layer, so the trimmed is level with everything")."""
    rnd = random.Random(seed + shape * 101)
    grow = (0.45, 1.0, 1.45, 1.9)[stage]
    trimmed = stage == 0
    def rng(lo, hi):
        return (0.35, 0.45) if trimmed else (lo * grow, hi * grow)
    bx = []
    if not trimmed:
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
    # the face: the eyes stay clear; trimmed, the brow/nose/cheek stones are level with the rest
    eye = lambda a, b: -4 <= b < -1 and (-4 <= a < -1 or 1 <= a < 4)
    big = (lambda a, b: False) if trimmed else (lambda a, b: (-5 <= a < 5 and -7 <= b < -4) or (-1 <= a < 1 and -5 <= b < -1) or (-5 <= a < 5 and -2 <= b < 1))
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "z-", -4, rng(0.3, 0.7), m, 100, skip=lambda a, b: eye(a, b) or big(a, b))
    bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, rng(0.35, 1.1), m, 200)
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "x-", -4, rng(0.35, 0.95), m, 300)
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "x+", 4, rng(0.35, 0.95), m, 400)
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "z+", 4, rng(0.35, 0.85), m, 500)
    for side, part, outer, inner in (("r", "right_arm", "x-", "x+"), ("l", "left_arm", "x+", "x-")):
        x0, x1 = (-3, 1) if side == "r" else (-1, 3)
        osurf = -3 if side == "r" else 3
        bx += plate_face(part, rnd, (x0, x1, -2, 2), "y-", -2, rng(0.4, 1.1), m, 600 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (-2, 2, -2, 10), outer, osurf, rng(0.35, 1.0), m, 700 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, -2, 10), "z-", -2, rng(0.3, 0.8), m, 900 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, -2, 10), "z+", 2, rng(0.3, 0.8), m, 950 + len(bx), cell=(2, 3))
    if stage == 3:
        for k, (x, z, hgt) in enumerate(((-3, -2, 3), (1, -1, 4), (-1, 2, 3), (2, 2, 2), (-3.5, 1, 2))):
            bx.append(H(x, -9.5 - hgt + 1, z, 2, hgt, 2, m, 1200 + k, k % 2 == 0))
        for part, x in (("right_arm", -3.6), ("left_arm", 0.6)):
            bx.append(Box(part, x, -4.6, -2.2, 3, 3, 4, m, 1300 + len(bx), True))
    return bx




STONES = {
    "stone": rock(hexc(0x7A7064), hexc(0x302A26), hexc(0xA69886), seam=True, glint=hexc(0xC89CFF)),
    "obsidian": rock(hexc(0x241C30), hexc(0x0C0812), hexc(0x5A4A78), seam=True, glint=hexc(0xC89CFF)),
    "magma": ember(hexc(0x3A3432), hexc(0x181414), hexc(0xFF8A2A)),
}
# the rock layer's colours, per stone (its marks file)
LAYERS = {"stone": ("stoneborn_skin.png", 0x7A7064, 0x302A26), "obsidian": ("variant/obsidian_skin.png", 0x241C30, 0x0C0812),
          "magma": ("variant/magmavein_skin.png", 0x3A3432, 0x181414)}
# a player skin's base boxes: u, v, w, h, d
SKIN_BOXES = [(0, 0, 8, 8, 8), (16, 16, 8, 12, 4), (40, 16, 4, 12, 4), (32, 48, 4, 12, 4), (0, 16, 4, 12, 4), (16, 48, 4, 12, 4)]


def layer(base, dark, seed):
    """The rock layer painted over the whole skin: irregular plates of one tone each with dark seams between."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    rnd = random.Random(seed)
    for (u, v, w, h, d) in SKIN_BOXES:
        b = Box("x", 0, 0, 0, w, h, d, None)
        b.u, b.v = u, v
        for (face, x0, y0, fw, fh) in faces(b):
            # cells 2-3 wide, each its own tone; the cell's last row and column are the seam
            cy = 0
            while cy < fh:
                ch = rnd.randint(2, 3)
                cx = 0
                while cx < fw:
                    cw = rnd.randint(2, 3)
                    tone = shade(hexc(base), rnd.uniform(0.85, 1.12))
                    for j in range(cy, min(fh, cy + ch)):
                        for i in range(cx, min(fw, cx + cw)):
                            seam = j == cy + ch - 1 or i == cx + cw - 1
                            c = mix(tone, hexc(dark), 0.55) if seam and rnd.random() < 0.8 else shade(tone, rnd.uniform(0.95, 1.05))
                            img.putpixel((x0 + i, y0 + j), c)
                    cx += cw
                cy += ch
    return img


def main():
    forms = {}
    for shape in (0, 1):
        for stage in (0, 1, 2, 3):
            boxes = stone_game("x", shape, stage)
            width, height = pack(boxes, 128)
            forms[f"{shape}_{stage}"] = {"sheet": [width, height], "boxes": [
                [b.part, round(b.x, 3), round(b.y, 3), round(b.z, 3), b.w, b.h, b.d, b.u, b.v] for b in boxes]}
            for name, painter in STONES.items():
                img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
                glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
                for b in boxes:
                    for (face, x0, y0, w, h) in faces(b):
                        painter(img, glow, x0, y0, w, h, face, b)
                out = os.path.join(ROOT, "textures", "entity", "heritage", "stone")
                os.makedirs(out, exist_ok=True)
                img.save(os.path.join(out, f"{name}_{shape}_{stage}.png"))
                if glow.getbbox() is not None:
                    glow.save(os.path.join(out, f"{name}_{shape}_{stage}_glow.png"))
            print(shape, stage, len(boxes), width, height)
    os.makedirs(os.path.join(ROOT, "heritage_faces"), exist_ok=True)
    with open(os.path.join(ROOT, "heritage_faces", "stone.json"), "w") as f:
        json.dump({"forms": forms}, f, separators=(",", ":"))
    for k, (name, base, dark) in enumerate(LAYERS.values()):
        layer(base, dark, 4401 + k).save(os.path.join(ROOT, "textures", "entity", "heritage", name))


main()

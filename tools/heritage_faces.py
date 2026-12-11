"""Heritage faces (Andy, 2026-12-11): "rework all heritage faces with raised features like the orc and biobuilt. stones on the
stoneborn". Every look's raised parts as boxes (head pixels, a model part's way: x right-to-left of the wearer is +x, y down,
the face at z -4), each painted on a texture sheet of its own by a painter per material.

  python3 -I tools/heritage_faces.py <out dir> [look ...]

writes, per look and shape: <look>_<shape>.png (the sheet), <look>_<shape>_glow.png (lit pixels, if any) and faces.json (every
look's boxes: part, x y z w h d, u v on the sheet, sheet size). The mockup page and, once Andy has picked, the game read these.
"""
import json
import math
import os
import random
import sys

from PIL import Image

OUT = sys.argv[1]
ONLY = set(a for a in sys.argv[2:] if not a.endswith(".png"))
MCA_FACE = next((a for a in sys.argv[2:] if a.endswith(".png")), None)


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

    def __init__(self, part, x, y, z, w, h, d, mat, seed=0, glow=None, rot=None):
        self.part, self.x, self.y, self.z, self.w, self.h, self.d = part, x, y, z, int(w), int(h), int(d)
        self.mat, self.seed, self.glow, self.rot = mat, seed, glow, rot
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
        rnd = random.Random(b.seed * 31 + hash(face) % 997)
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
        rnd = random.Random(b.seed * 17 + hash(face) % 991)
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
        rnd = random.Random(b.seed * 7 + hash(face) % 983)
        for j in range(h):
            for i in range(w):
                c = shade(colour, 0.96 + rnd.random() * 0.06)
                if edge is not None and face == "north" and j == h - 1:
                    c = edge
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def fur(base):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 13 + hash(face) % 977)
        for j in range(h):
            for i in range(w):
                n = rnd.random()
                c = shade(base, 0.82) if n < 0.3 else (shade(base, 1.1) if n > 0.85 else base)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


def leaf(base, vein):
    def paint(img, glow, x0, y0, w, h, face, b):
        rnd = random.Random(b.seed * 19 + hash(face) % 971)
        for j in range(h):
            for i in range(w):
                c = vein if (i == w // 2 and face in ("north", "top", "south")) else shade(base, 0.9 + rnd.random() * 0.2)
                img.putpixel((x0 + i, y0 + j), shade(c, LIGHT[face]))
    return paint


# ---------------------------------------------------------------- the looks

STONE = rock(hexc(0x7A7064), hexc(0x302A26), hexc(0xA69886), seam=True, glint=hexc(0xC89CFF))
MAT = {
    "stone": STONE,
    "skin": None,  # set per look
}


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


def eye_cell(a, b):
    # MCA's eyes: x -4..-1 and 1..4, y -4..-1 (the face's rows 12 to 14)
    return -4 <= b < -1 and (-4 <= a < -1 or 1 <= a < 4)


def stoneborn(shape):
    rnd = random.Random(7001 + shape * 101)
    bx = []
    m = "stone"
    # the face: a heavy brow (the old brow box, the biggest stone), a broad nose, cheek slabs, a jutting jaw; the eyes left
    # sunk between them
    if shape == 0:
        bx.append(Box("head", -4.6, -6.2, -6.0, 9, 2, 3, m, 1, True))  # brow
        bx.append(Box("head", -1.0, -4.2, -5.6, 2, 3, 2, m, 2))  # nose
        bx.append(Box("head", -4.8, -1.4, -5.4, 4, 2, 3, m, 3))  # jaw right
        bx.append(Box("head", 0.8, -1.4, -5.4, 4, 2, 3, m, 4))  # jaw left
    else:
        bx.append(Box("head", -4.4, -5.9, -5.7, 4, 2, 2, m, 1, True))  # brow, broken in two
        bx.append(Box("head", 0.3, -6.3, -5.9, 4, 2, 2, m, 7))
        bx.append(Box("head", -1.5, -4.0, -6.0, 3, 3, 2, m, 2))  # a big flat nose
        bx.append(Box("head", -4.2, -1.6, -5.8, 8, 2, 3, m, 3, True))  # one heavy jaw slab
    bx.append(Box("head", -5.0, -4.2, -4.9, 1, 3, 3, m, 5))  # cheek right (on the side)
    bx.append(Box("head", 4.0, -4.2, -4.9, 1, 3, 3, m, 6))  # cheek left
    # forehead and crown, sides and back: broken plates
    bx += plate_face("head", rnd, (-4, 4, -8, -6), "z-", -4, (0.35, 0.9), m, 100)
    bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.35, 1.1), m, 200)
    bx += plate_face("head", rnd, (-3, 4, -8, 0), "x-", -4, (0.3, 0.9), m, 300)
    bx += plate_face("head", rnd, (-3, 4, -8, 0), "x+", 4, (0.3, 0.9), m, 400)
    bx += plate_face("head", rnd, (-4, 4, -8, 0), "z+", 4, (0.3, 0.8), m, 500)
    # shoulders (arm tops and outer upper arms), forearms all round, the backs of the hands (knuckle stones)
    for side, part, outer, s in (("r", "right_arm", "x-", -3), ("l", "left_arm", "x+", 1)):
        x0, x1 = (-3, 1) if side == "r" else (-1, 3)
        osurf = -3 if side == "r" else 3
        bx += plate_face(part, rnd, (x0, x1, -2, 2), "y-", -2, (0.4, 1.1), m, 600 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (-2, 2, -2, 2), outer, osurf, (0.4, 1.0), m, 700 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (-2, 2, 5, 9), outer, osurf, (0.3, 0.8), m, 800 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 5, 9), "z-", -2, (0.3, 0.8), m, 900 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 5, 9), "z+", 2, (0.3, 0.7), m, 950 + len(bx), cell=(2, 3))
        bx += plate_face(part, rnd, (x0, x1, 9, 11), "z+", 2, (0.4, 0.9), m, 990 + len(bx), cell=(1, 2))  # back of the hand
    return bx


def warriorborn(shape):
    bx = []
    if shape == 1:
        # Andy's f6 row as I suggested it: a heavy brow, a broad jaw, a nose broken flat (only for the side by side)
        bx.append(Box("head", -4.0, -5.0, -4.8, 8, 1, 1, "skin", 1))
        bx.append(Box("head", -3.5, -1.0, -4.6, 7, 1, 1, "skin", 2))
        bx.append(Box("head", -1.0, -3.0, -5.0, 2, 2, 1, "skin", 3))
    return bx


def dryad(shape):
    rnd = random.Random(9001 + shape * 77)
    bx = []
    m = "bark"
    # the face: a knotted bark brow, a thin bark ridge down the nose, knots on the cheekbones at the eyes' outer corners, a
    # knot on the chin; the eyes and mouth stay skin
    bx.append(Box("head", -4.4, -6.0, -5.2, 9, 2, 2, m, 1))
    bx.append(Box("head", -0.5, -4.2, -5.0, 1, 3, 1, m, 4))
    bx.append(Box("head", -5.0, -3.4, -4.6, 2, 2, 2, m, 5))
    bx.append(Box("head", 3.0, -3.4 + 0.4 * shape, -4.6, 2, 2, 2, m, 6))
    bx.append(Box("head", -1.0, -0.6, -4.6, 2, 1, 1, m, 7))
    # bark over the forehead's top, the crown and down the back, like grown hair of wood
    bx += plate_face("head", rnd, (-4, 4, -8, -6), "z-", -4, (0.4, 0.9), m, 50, cell=(1, 3))
    bx += plate_face("head", rnd, (-4, 4, -4, 4), "y-", -8, (0.5, 1.5), m, 100, cell=(2, 3))
    bx += plate_face("head", rnd, (-4, 4, -8, -1 - shape), "z+", 4, (0.5, 1.4), m, 200, cell=(1, 2))
    bx += plate_face("head", rnd, (0, 4, -8, -5), "x-", -4, (0.3, 0.9), m, 300, cell=(1, 2))
    bx += plate_face("head", rnd, (0, 4, -8, -5), "x+", 4, (0.3, 0.9), m, 400, cell=(1, 2))
    # small pointed fae ears, swept back and up
    for sx in (-1, 1):
        x = (lambda a, w: a if sx < 0 else -a - w)
        bx.append(Box("head", x(-5.3, 1), -4.6, -0.8, 1, 2, 2, "skin", 8))
        bx.append(Box("head", x(-6.0, 1), -6.0, 0.4, 1, 2, 1, "skin", 9))
        bx.append(Box("head", x(-6.5, 1), -7.0, 1.0, 1, 1, 1, "skin", 10))
    # a wreath of leaves round the crown
    for k, (x, z) in enumerate(((-5.0, -3.0), (3.0, -3.0), (-5.2, 0.5), (3.2, 0.5), (-2.0, 3.4), (0.4 + shape, 3.6))):
        bx.append(Box("head", x, -9.4 + 0.3 * (k % 2), z, 2, 1, 2, "leaf", 20 + k))
    return bx


LOOKS = {
    "stoneborn": {"shapes": 2, "make": stoneborn, "skin": 0x5E5750, "hair": None, "eyes": 0xD6AAFF, "eyes_lit": "day",
                  "mats": {"stone": STONE}},
    "warriorborn": {"shapes": 2, "make": warriorborn, "skin": 0xC69C7A, "hair": 0x2A1C14, "eyes": None, "tail": 0x6E4A2E,
                    "mats": {"skin": flat(hexc(0xC69C7A))}},
    "dryad": {"shapes": 2, "make": dryad, "skin": 0xA8A070, "hair": None, "eyes": 0x9AD060, "eyes_lit": None, "tunic": 0x6A7A86,
              "mats": {"bark": bark(hexc(0x6E5138), hexc(0x3E2C1E), hexc(0x8E6E4E), moss=hexc(0x6E8E3A)),
                       "skin": flat(hexc(0xA8A070)), "leaf": leaf(hexc(0x5E9A3A), hexc(0x3E6E26))}},
}


def build(name, look, shape):
    boxes = look["make"](shape)
    for b in boxes:
        b.mat_knot = b.seed in (1, 5, 6)
    if not boxes:
        return None
    width, height = pack(boxes, 128)
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for b in boxes:
        painter = look["mats"][b.mat]
        for (face, x0, y0, w, h) in faces(b):
            painter(img, glow, x0, y0, w, h, face, b)
    tag = f"{name}_{shape}"
    img.save(os.path.join(OUT, tag + ".png"))
    lit = glow.getbbox() is not None
    if lit:
        glow.save(os.path.join(OUT, tag + "_glow.png"))
    return {"sheet": [width, height], "glow": lit, "boxes": [
        {"part": b.part, "g": b.grow, "x": round(b.x, 3), "y": round(b.y, 3), "z": round(b.z, 3), "w": b.w, "h": b.h, "d": b.d, "u": b.u, "v": b.v}
        for b in boxes]}


HERITAGE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "kingdoms", "src", "main", "resources", "assets",
                        "jaymoskingdoms", "textures", "entity", "heritage")
MARKS = {"stoneborn": ["stoneborn_skin.png", "stoneborn_cracks.png"], "dryad": ["variant/dryad_skin.png"],
         "warriorborn": []}


def skin(name, look, mca_face):
    """For the mockup only (the game draws MCA's own body): a plain body in the look's skin, a tunic and trousers, MCA's eyes on
    the face (the iris in the look's eye colour) and the look's own marks over it; and the lit pixels (just the iris)."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    glow = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    base = hexc(look["skin"])
    rnd = random.Random(5)
    for y in range(64):
        for x in range(64):
            img.putpixel((x, y), shade(base, 0.96 + rnd.random() * 0.06))
    tunic, trousers, boots = hexc(look.get("tunic", 0x5A4632)), hexc(0x3C3A44), hexc(0x2C2420)
    # body (16,16)-(40,32), arms' upper half sleeves, legs (0,16) and (16,48)
    for y in range(16, 32):
        for x in range(16, 40):
            img.putpixel((x, y), shade(tunic, 0.92 + rnd.random() * 0.1))
    for (u, v) in ((40, 16), (32, 48)):
        for y in range(v, v + 4 + 4):
            for x in range(u, u + 16):
                if y < v + 4 or y < v + 4 + 3:
                    img.putpixel((x, y), shade(tunic, 0.92 + rnd.random() * 0.1))
    for (u, v) in ((0, 16), (16, 48)):
        for y in range(v, v + 16):
            for x in range(u, u + 16):
                img.putpixel((x, y), shade(boots if y >= v + 13 else trousers, 0.92 + rnd.random() * 0.1))
    hair = look.get("hair")
    if hair is not None:
        hc = hexc(hair)
        for y in range(0, 16):
            for x in range(0, 32):
                top = y < 8
                front = 8 <= x < 16 and y >= 8
                if top or (y < 10 and not front) or (front and y < 9) or (24 <= x < 32 and y < 15) or ((x < 8 or 16 <= x < 24) and y < 13):
                    img.putpixel((x, y), shade(hc, 0.9 + rnd.random() * 0.15))
    for f in MARKS.get(name, []):
        img.alpha_composite(Image.open(os.path.join(HERITAGE, f)).convert("RGBA"))
    eye = look.get("eyes")
    for y in range(64):
        for x in range(64):
            p = mca_face.getpixel((x, y))
            if p[3] == 0:
                continue
            grey = p[0] == p[1] == p[2] and 100 < p[0] < 200
            if grey and eye is not None:
                c = shade(hexc(eye), p[0] / 157)
                img.putpixel((x, y), c)
                if look.get("eyes_lit"):
                    glow.putpixel((x, y), shade(hexc(eye), 0.75))
            elif grey:
                img.putpixel((x, y), shade(hexc(0x5A4030), p[0] / 157))
            else:
                img.putpixel((x, y), p)
    img.save(os.path.join(OUT, name + "_skin.png"))
    glow.save(os.path.join(OUT, name + "_skin_glow.png"))


def main():
    os.makedirs(OUT, exist_ok=True)
    data = {}
    for name, look in LOOKS.items():
        if ONLY and name not in ONLY:
            continue
        shapes = []
        for s in range(look["shapes"]):
            shapes.append(build(name, look, s))
        data[name] = {"shapes": shapes, "skin": look["skin"], "hair": look.get("hair"), "eyes": look.get("eyes"),
                      "tail": look.get("tail")}
        print(name, [len(s["boxes"]) if s else 0 for s in shapes])
        if MCA_FACE:
            skin(name, look, Image.open(MCA_FACE).convert("RGBA"))
    with open(os.path.join(OUT, "faces.json"), "w") as f:
        json.dump(data, f)


main()

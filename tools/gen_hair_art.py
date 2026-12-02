"""Writes Kingdoms' own hair art for MCA's layered hair (Andy's hair salon picks A2, A3 and D1), all painted here:
nothing is copied from MCA or Immersive Hair Growth.

    python -I tools/gen_hair_art.py

Hair layers are 64x64 player-skin layouts in plain greys, as MCA's are (MCA tints them with the hair colour):
long straight hair to the hips, long front locks, a braid, two braids over the chest, a topknot and a sailor's tarred
queue (kingdoms/.../skins/layered_hair/, listed in data/jaymoskingdoms/hair_layers/), and the wig (back/wig.png, not
listed: it's worn, not picked). The beards (stubble, short, full)
are painted on the head's outer layer and laid over the bangs by the client (HairCutTextures), so they take the hair
colour too. The razor's and the wig's item icons are 16x16, vanilla style. Every texture is seeded from its own name, so a rerun
changes nothing. Needs only Pillow.
"""
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
HAIR = os.path.join(ASSETS, "skins", "layered_hair")
BEARD = os.path.join(ASSETS, "skins", "beard")
ITEM = os.path.join(ASSETS, "textures", "item")

# MCA's hair greys run 158-193; a darker one for shadow and a light one for shine
SHADE = [138, 158, 169, 180, 193, 205]
TAR = [72, 88, 104, 118]

# the body's faces (x0, x1) on the skin layout, and the y of the first row, base and overlay
BODY_Y = (20, 36)
RIGHT, FRONT, LEFT, BACK = (16, 20), (20, 28), (28, 32), (32, 40)
# the top of the shoulders (y0, y1): its row nearest the front is y1 - 1, nearest the back y0
TOP_Y = ((16, 20), (32, 36))
# the head: base faces and the hat's (outer) faces, (x0, y0) of each 8x8 face
HEAD = {"top": (8, 0), "bottom": (16, 0), "right": (0, 8), "front": (8, 8), "left": (16, 8), "back": (24, 8)}
HAT = {k: (x + 32, y) for k, (x, y) in HEAD.items()}


def grey(v, a=255):
    return (v, v, v, a)


class Painter:
    def __init__(self, name):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        self.rng = random.Random(name)

    def put(self, x, y, v):
        if 0 <= x < 64 and 0 <= y < 64:
            self.img.putpixel((x, y), grey(v))

    def strand(self, x, y, light=False):
        """A pixel of hair: a strand shade, lighter on the shine side."""
        pool = SHADE[2:] if light else SHADE[:5]
        self.put(x, y, self.rng.choice(pool))

    def save(self, *path):
        out = os.path.join(*path)
        os.makedirs(os.path.dirname(out), exist_ok=True)
        self.img.save(out)


def body(p, face, row, x, light=False, overlay=False):
    """Row {@code row} (0 at the shoulder, 11 at the hip) of a body face, at column x of that face."""
    p.strand(face[0] + x, BODY_Y[1 if overlay else 0] + row, light)


def waist():
    """Long straight hair to the hips: a full curtain down the back, wrapping a little round the sides, ragged at the end."""
    p = Painter("waist")
    for overlay in (False, True):
        for row in range(12):
            for x in range(8):
                if overlay and (x + row) % 3:
                    continue
                if row == 11 and (x * 5 + 1) % 3 == 0:
                    continue
                body(p, BACK, row, x, light=x in (2, 5), overlay=overlay)
            if row < 11:
                # round the sides: the column of each side face next to the back
                p.strand(LEFT[1] - 1, BODY_Y[1 if overlay else 0] + row)
                p.strand(RIGHT[0], BODY_Y[1 if overlay else 0] + row)
        # over the back of the shoulders
        for x in range(FRONT[0], FRONT[1]):
            p.strand(x, TOP_Y[1 if overlay else 0][0])
    # falling from the back of the head
    bx, by = HEAD["back"]
    for y in range(by + 5, by + 8):
        for x in range(bx, bx + 8):
            p.strand(x, y, light=(x - bx) in (2, 5))
    p.save(HAIR, "back", "waist.png")


def long_locks():
    """Two long locks over the chest, down to the hips, with a little wave."""
    p = Painter("long_locks")
    for overlay in (False, True):
        for row in range(12):
            wave = 1 if row % 4 == 2 else 0
            for x in (0, 1):
                if row == 11 and x == 1:
                    continue
                body(p, FRONT, row, x + wave, light=x == 1, overlay=overlay)
                body(p, FRONT, row, 7 - x - wave, light=x == 1, overlay=overlay)
        y = TOP_Y[1 if overlay else 0][1] - 1
        for x in (0, 1, 6, 7):
            p.strand(FRONT[0] + x, y)
    p.save(HAIR, "front", "long_locks.png")


def braid_at(p, face, col, last, band, overlay):
    """A braid two pixels wide at column {@code col} of {@code face}, plaited down to row {@code last}, tied at {@code band}."""
    for row in range(last + 1):
        if row == band:
            for x in (col - 1, col, col + 1, col + 2):
                if 0 <= x < face[1] - face[0]:
                    body(p, face, row, x, overlay=overlay)
            p.put(face[0] + col, BODY_Y[1 if overlay else 0] + row, 120)
            p.put(face[0] + col + 1, BODY_Y[1 if overlay else 0] + row, 120)
            continue
        if row > band:
            # the tuft under the tie, fraying out
            for x in (col - 1, col, col + 1, col + 2):
                if row == last and x in (col - 1, col + 2):
                    continue
                if 0 <= x < face[1] - face[0]:
                    body(p, face, row, x, light=x == col, overlay=overlay)
            continue
        y = BODY_Y[1 if overlay else 0] + row
        # the plait: each row's two strands cross, light over dark, the bulge swapping sides
        left, right = (205, 158) if row % 2 == 0 else (158, 205)
        p.put(face[0] + col, y, left)
        p.put(face[0] + col + 1, y, right)
        side = col - 1 if row % 2 == 0 else col + 2
        if row % 2 == 0 and 0 <= side < face[1] - face[0]:
            p.put(face[0] + side, y, 169)


def braid():
    """One long braid down the middle of the back, gathered from the back of the head."""
    p = Painter("braid")
    for overlay in (False, True):
        braid_at(p, BACK, 3, 11, 9, overlay)
        p.strand(FRONT[0] + 3, TOP_Y[1 if overlay else 0][0])
        p.strand(FRONT[0] + 4, TOP_Y[1 if overlay else 0][0])
    bx, by = HEAD["back"]
    for y in range(by + 4, by + 8):
        for x in range(bx + 2, bx + 6):
            p.strand(x, y, light=(x - bx) == 3)
    p.save(HAIR, "back", "braid.png")


def two_braids():
    """Two braids hanging over the chest, tied near their ends (the north's way)."""
    p = Painter("two_braids")
    for overlay in (False, True):
        braid_at(p, FRONT, 0, 10, 8, overlay)
        braid_at(p, FRONT, 6, 10, 8, overlay)
        y = TOP_Y[1 if overlay else 0][1] - 1
        for x in (0, 1, 6, 7):
            p.strand(FRONT[0] + x, y)
    p.save(HAIR, "front", "two_braids.png")


def queue():
    """A sailor's queue: a short tail at the nape, stiff and dark with tar, bound at the top."""
    p = Painter("queue")
    for overlay in (False, True):
        y0 = BODY_Y[1 if overlay else 0]
        for row in range(7):
            for x in (3, 4):
                v = TAR[0] if row == 0 else TAR[(row + x) % 3 + 1]
                if row == 6 and x == 4:
                    continue
                p.put(BACK[0] + x, y0 + row, v)
        p.put(BACK[0] + 2, y0, TAR[0])
        p.put(BACK[0] + 5, y0, TAR[0])
    bx, by = HEAD["back"]
    for x in range(bx + 2, bx + 6):
        p.strand(x, by + 7)
    p.save(HAIR, "back", "queue.png")


def topknot():
    """A topknot: the hair drawn up from every side to a knot on the crown, bound round."""
    p = Painter("topknot")
    tx, ty = HEAD["top"]
    for y in range(8):
        for x in range(8):
            # strands drawn towards the knot: lighter along the lines that run to it
            towards = abs((x - 3.5) * (y - 3.5)) < 2.5 or x in (3, 4) or y in (3, 4)
            p.strand(tx + x, ty + y, light=towards)
    hx, hy = HAT["top"]
    for y in range(2, 6):
        for x in range(2, 6):
            ring = x in (2, 5) or y in (2, 5)
            p.put(hx + x, hy + y, 120 if ring and (x + y) % 2 else p.rng.choice(SHADE[2:]))
    p.save(HAIR, "extra", "topknot.png")


def beard(stage):
    """A beard on the hat's (outer) face: stubble, a short beard, a full one. Rows 0 (brow) to 7 (chin)."""
    p = Painter("beard_" + stage)
    fx, fy = HAT["front"]
    rx, ry = HAT["right"]
    lx, ly = HAT["left"]

    def front(c, r):
        p.strand(fx + c, fy + r)

    def side(c, r):
        # c counts from the front edge: the right face's front column is its last, the left face's its first
        p.strand(rx + 7 - c, ry + r)
        p.strand(lx + c, ly + r)

    if stage == "stubble":
        for r in (5, 6, 7):
            for c in range(8):
                if (c + r) % 2 == 0 and not (r == 6 and c in (3, 4)):
                    front(c, r)
            for c in range(3):
                if (c + r) % 2 == 1:
                    side(c, r)
    elif stage == "short":
        for c in range(8):
            front(c, 7)
            if c not in (3, 4):
                front(c, 6)
            if c in (0, 1, 2, 5, 6, 7):
                front(c, 5)
        for r in range(4, 8):
            for c in range(4):
                side(c, r)
        for r in range(2, 4):
            side(3, r)
    else:
        for c in range(8):
            front(c, 7)
            front(c, 5)
            if c not in (3, 4):
                front(c, 6)
            if c in (0, 7):
                front(c, 4)
        for r in range(3, 8):
            for c in range(5):
                side(c, r)
        for r in range(1, 3):
            side(4, r)
        # under the chin
        bx, by = HAT["bottom"]
        for y in range(8):
            for x in range(8):
                p.strand(bx + x, by + y)
    p.save(BEARD, stage + ".png")


def wig():
    """A wig: tight curls over the crown and sides on the hat layer, falling in curled locks to the shoulders behind."""
    p = Painter("wig")

    def curl(x, y, phase):
        # a curl is a light pixel with a shadow under it, in rows that alternate
        p.put(x, y, 205 if (x + y + phase) % 3 == 0 else 180 if (x + y + phase) % 3 == 1 else 158)

    for face in ("top", "right", "left", "back", "front"):
        hx, hy = HAT[face]
        for y in range(8):
            for x in range(8):
                if face == "front" and y > 1:
                    continue
                if face in ("right", "left") and y > 6:
                    continue
                curl(hx + x, hy + y, 0)
    for overlay in (False, True):
        y0 = BODY_Y[1 if overlay else 0]
        for row in range(6):
            for x in range(8):
                if row == 5 and x % 2:
                    continue
                curl(BACK[0] + x, y0 + row, row)
        for x in range(FRONT[0], FRONT[1]):
            p.strand(x, TOP_Y[1 if overlay else 0][0])
    p.save(HAIR, "back", "wig.png")


def wig_icon():
    """The wig's item icon: a curled wig in powder white, tied at the nape with a dark ribbon."""
    o, l, m, d, r = (60, 56, 52), (240, 238, 230), (214, 210, 200), (176, 170, 160), (40, 36, 60)
    grid = [
        "................",
        "................",
        ".....OOOOOO.....",
        "....OLLMLLMO....",
        "...OLMLLMLLMO...",
        "..OLLMDOOMLMLO..",
        "..OMLDO..OMLLO..",
        "..OLMO....OLMO..",
        "..OLLO....OMLO..",
        "..OMLDO..OLMLO..",
        "...OLMO..OMLO...",
        "....OLMOOMLO....",
        ".....OMRRLO.....",
        "......ORRO......",
        ".......OO.......",
        "................",
    ]
    colours = {"O": o, "L": l, "M": m, "D": d, "R": r}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(grid):
        for x, ch in enumerate(row):
            if ch in colours:
                img.putpixel((x, y), colours[ch] + (255,))
    os.makedirs(ITEM, exist_ok=True)
    img.save(os.path.join(ITEM, "wig.png"))


def razor():
    """A straight razor, open: a bright steel blade on a dark horn handle."""
    o, l, m, d, h, hl = (40, 40, 44), (222, 224, 230), (170, 172, 180), (112, 114, 122), (62, 46, 38), (98, 74, 56)
    grid = [
        "................",
        "................",
        "...........OOO..",
        "..........OLLLO.",
        ".........OLLMMO.",
        "........OLLMMO..",
        ".......OLLMMO...",
        "......OLLMMO....",
        ".....OLMMDO.....",
        "....OOMDDO......",
        "...OHOOOO.......",
        "..OHhO..........",
        ".OHhO...........",
        ".OhO............",
        "..O.............",
        "................",
    ]
    colours = {"O": o, "L": l, "M": m, "D": d, "H": h, "h": hl}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(grid):
        for x, ch in enumerate(row):
            if ch in colours:
                img.putpixel((x, y), colours[ch] + (255,))
    os.makedirs(ITEM, exist_ok=True)
    img.save(os.path.join(ITEM, "razor.png"))


if __name__ == "__main__":
    waist()
    long_locks()
    braid()
    two_braids()
    queue()
    topknot()
    for s in ("stubble", "short", "full"):
        beard(s)
    razor()
    wig()
    wig_icon()
    print("hair art written")

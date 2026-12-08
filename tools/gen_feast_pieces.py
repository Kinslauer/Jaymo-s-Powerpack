"""Paints the four feast pieces (Wayfarers part 5, Kingdoms Feasts): the item icons (16x16) and the worn layers (64x32,
the game's humanoid head UVs). Reason look rules (docs/Vanilla-Style.md): one ramp per material, light from the top-left,
patterns as fixed shapes, no per-pixel noise, the darkest shade of a colour as its outline.

    python3 tools/gen_feast_pieces.py
"""
import os
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'kingdoms', 'src', 'main', 'resources', 'assets', 'jaymoskingdoms', 'textures')
ITEM = os.path.join(ROOT, 'item')
WORN = os.path.join(ROOT, 'entity', 'equipment', 'humanoid')

# ramps, light to dark (the last is the outline)
LEAF = [(128, 186, 76), (96, 156, 58), (70, 124, 44), (46, 88, 30)]
PETAL = [(244, 120, 150), (250, 222, 92), (236, 236, 246), (176, 120, 226), (246, 156, 64)]
STRAW = [(242, 218, 146), (224, 192, 112), (198, 162, 86), (150, 116, 58)]
RIBBON = [(214, 64, 70), (168, 42, 50), (120, 28, 34)]
GOURD = [(248, 166, 66), (228, 128, 38), (192, 98, 26), (140, 66, 16)]
GLOW = [(254, 222, 104), (240, 176, 52)]
STEM = [(112, 150, 60), (70, 104, 36)]
WOOL = [(164, 58, 56), (134, 44, 44), (106, 34, 34), (72, 22, 22)]
FUR = [(250, 248, 242), (226, 222, 212), (190, 184, 172)]
SHADOW = (46, 32, 28)
STRAP = [(118, 84, 52), (88, 60, 36)]


def blank(w, h):
    return Image.new('RGBA', (w, h), (0, 0, 0, 0))


def put(im, x, y, c):
    im.putpixel((x, y), c + (255,))


def outline(im, colour):
    """The darkest shade round every painted pixel (on the empty side)."""
    w, h = im.size
    src = im.copy()
    for y in range(h):
        for x in range(w):
            if src.getpixel((x, y))[3]:
                continue
            if any(0 <= x + dx < w and 0 <= y + dy < h and src.getpixel((x + dx, y + dy))[3] for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                put(im, x, y, colour)


def lit(x, y, cx, cy):
    """0 on the lit (top-left) side, 1 in the middle, 2 on the shaded (bottom-right) side."""
    d = (x - cx) + (y - cy)
    return 0 if d < -2 else 2 if d > 2 else 1


# ---- icons ---------------------------------------------------------------------------------------------------------

def crown_icon():
    im = blank(16, 16)
    # an ellipse ring of vine, two pixels thick at the front
    ring = []
    for x in range(2, 14):
        for y in range(4, 13):
            e = ((x - 7.5) / 5.6) ** 2 + ((y - 8.5) / 3.6) ** 2
            if 0.62 <= e <= 1.0:
                ring.append((x, y))
    for x, y in ring:
        put(im, x, y, LEAF[0] if y < 7 else LEAF[1] if y < 10 else LEAF[2])
    for (x, y), c in zip([(3, 7), (6, 5), (10, 5), (12, 8), (9, 12), (5, 11)], PETAL + PETAL):
        put(im, x, y, c)
    outline(im, LEAF[3])
    return im


def hat_icon():
    im = blank(16, 16)
    for y in range(4, 9):
        for x in range(5, 11):
            shade = 0 if x < 7 else 1 if x < 9 else 2
            put(im, x, y, STRAW[min(2, shade + ((x + y) % 2 and shade < 2))])
    for x in range(5, 11):
        put(im, x, 8, RIBBON[0] if x < 9 else RIBBON[1])
    for y in range(9, 11):
        for x in range(1, 15):
            put(im, x, y, STRAW[0] if y == 9 and x < 8 else STRAW[1] if y == 9 else STRAW[2])
    put(im, 11, 9, RIBBON[1])
    put(im, 12, 10, RIBBON[1])
    outline(im, STRAW[3])
    return im


def mask_icon():
    im = blank(16, 16)
    for y in range(3, 14):
        for x in range(3, 13):
            if ((x - 7.5) / 5.0) ** 2 + ((y - 8.5) / 5.4) ** 2 <= 1.0:
                c = GOURD[lit(x, y, 7, 8)]
                if x in (6, 9) and c != GOURD[2]:
                    c = GOURD[min(2, GOURD.index(c) + 1)]  # the ribs
                put(im, x, y, c)
    for x, y in ((5, 6), (6, 6), (6, 7), (9, 6), (10, 6), (9, 7)):
        put(im, x, y, GLOW[0])
    for x in range(5, 11):
        put(im, x, 10, GLOW[0])
    for x in (5, 7, 9):
        put(im, x, 11, GLOW[1])
    put(im, 7, 2, STEM[0])
    put(im, 8, 2, STEM[1])
    put(im, 8, 1, STEM[1])
    outline(im, GOURD[3])
    return im


def hood_icon():
    im = blank(16, 16)
    for y in range(2, 14):
        for x in range(3, 13):
            if ((x - 7.5) / 5.0) ** 2 + ((y - 7.5) / 6.0) ** 2 <= 1.0:
                put(im, x, y, WOOL[lit(x, y, 7, 7)])
    for y in range(4, 13):
        for x in range(4, 12):
            e = ((x - 7.5) / 2.7) ** 2 + ((y - 8.2) / 3.4) ** 2
            if e <= 1.0:
                put(im, x, y, SHADOW)
            elif e <= 1.9:
                put(im, x, y, FUR[0] if y < 8 or x < 7 else FUR[1])
    for x in range(4, 12):
        put(im, x, 14, RIBBON[0] if x % 2 else WOOL[1])  # the scarf
    outline(im, WOOL[3])
    return im


# ---- worn (64x32: head top (8,0) bottom (16,0); right (0,8) front (8,8) left (16,8) back (24,8)) ------------------

SIDES = [(0, 8), (8, 8), (16, 8), (24, 8)]


def crown_worn():
    im = blank(64, 32)
    for fx, fy in SIDES:
        for x in range(8):
            put(im, fx + x, fy, LEAF[0] if x % 3 else LEAF[1])
            put(im, fx + x, fy + 1, LEAF[1] if x % 3 else LEAF[2])
        for i, x in enumerate((1, 4, 6)):
            put(im, fx + x, fy, PETAL[(fx // 8 + i) % len(PETAL)])
    for i in range(8):
        for x, y in ((8 + i, 0), (8 + i, 7), (8, i), (15, i)):
            put(im, x, y, LEAF[1] if (x + y) % 3 else LEAF[0])
    return im


def hat_worn():
    im = blank(64, 32)
    for x in range(8):
        for y in range(8):
            put(im, 8 + x, y, STRAW[0] if (x + y) % 2 else STRAW[1])
    for fx, fy in SIDES:
        for x in range(8):
            put(im, fx + x, fy, STRAW[0] if x % 2 else STRAW[1])
            put(im, fx + x, fy + 1, STRAW[1] if x % 2 else STRAW[2])
            put(im, fx + x, fy + 2, STRAW[2])
            put(im, fx + x, fy + 3, RIBBON[0] if fx != 24 else RIBBON[1])
    for x, y in ((27, 12), (28, 12), (27, 13), (28, 14)):
        put(im, x, y, RIBBON[1])  # ribbon tails at the back
    return im


def mask_worn():
    im = blank(64, 32)
    for x in range(8):
        for y in range(8):
            c = GOURD[0] if y < 2 else GOURD[2] if y > 5 else GOURD[1]
            if x in (2, 5) and y < 6:
                c = GOURD[2]
            put(im, 8 + x, 8 + y, c)
    for x, y in ((9, 10), (10, 10), (10, 11), (13, 10), (14, 10), (13, 11)):
        put(im, x, y, GLOW[0])
    for x in range(9, 15):
        put(im, x, 13, GLOW[0])
    for x in (10, 12, 14):
        put(im, x, 14, GLOW[1])
    put(im, 11, 8, STEM[0])
    put(im, 12, 8, STEM[1])
    for fx, fy in ((0, 8), (16, 8), (24, 8)):
        for x in range(8):
            put(im, fx + x, fy + 4, STRAP[0] if x % 4 else STRAP[1])
    return im


def hood_worn():
    im = blank(64, 32)
    for x in range(8):
        for y in range(8):
            put(im, 8 + x, y, WOOL[0] if x < 5 else WOOL[1])
    for fx, fy in ((0, 8), (16, 8), (24, 8)):
        for x in range(8):
            for y in range(8):
                put(im, fx + x, fy + y, WOOL[1] if y < 5 else WOOL[2])
    for i in range(8):
        put(im, 8 + i, 8, FUR[0])
        put(im, 8, 8 + i, FUR[0])
        put(im, 15, 8 + i, FUR[1])
        put(im, 7, 8 + i, FUR[1])
        put(im, 16, 8 + i, FUR[1])
        put(im, 8 + i, 7, FUR[0])
    return im


for name, icon, worn in (('flower_crown', crown_icon, crown_worn), ('ribboned_straw_hat', hat_icon, hat_worn),
                         ('gourd_mask', mask_icon, mask_worn), ('feast_hood', hood_icon, hood_worn)):
    icon().save(os.path.join(ITEM, name + '.png'))
    worn().save(os.path.join(WORN, name + '.png'))
print('feast pieces painted')

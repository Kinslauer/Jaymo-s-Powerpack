"""The suit editor's pieces (CostumeKit: gloves, boots, belt, helm, fins) and the metal plates' sheet, the uniforms' way.
The boxes stay where CostumeModels builds them (their 64 x 32 UV layout, which must agree with ACCESSORIES here); they're
painted at twice the detail in up to four passes, the undyed one for leather soles, brass buckles and steel rivets.
The plate sheet (CostumePlates) stays one greyscale sheet tinted per metal, now 128 x 128."""
from PIL import Image

from .core import *  # noqa: F401,F403
from .cuts import dyed_band, dyed_hard

KIT_UV = (64, 32)
# The pieces of cloth and leather, which tear with the costume (a tear sheet each, CostumeTears); the plated ones
# (gauntlets, greaves, the champion's belt, the helms and fins) don't, as the costume's metal plates don't.
TEARS = {"gloves_wraps", "gloves_gloves", "boots_wrapped", "boots_boots", "belt_sash", "belt_belt"}


def arm_boxes(h):
    return lambda slim: [("arm_r", 0, 0, 3 if slim else 4, h, 4), ("arm_l", 24, 0, 3 if slim else 4, h, 4)]


def leg_boxes(h):
    return lambda slim: [("leg_r", 0, 0, 4, h, 4), ("leg_l", 24, 0, 4, h, 4)]


def wraps(face, x, y, w, h, name):
    if face in ("top", "bottom"):
        return None
    if y <= 1:
        return d(T, LIT if y == 0 else MID)
    k = (y + x // 3) % 4
    return d(S, LIT - 16 if k == 0 else SHADE if k == 3 else MID - 10)


def gloves(face, x, y, w, h, name):
    if face == "top":
        return None
    if face == "bottom":
        return d(S, DARK)
    if y <= 1:
        return d(T, LIT if y == 0 else MID)  # the cuff's turn-down
    if y == 2:
        return d(T, SHADE)
    if face == "front" and y == 3 and x in (w // 2 - 1, w // 2):
        return f(BRASS[4])  # the snap
    if face in ("front", "back") and y >= h - 2 and x % 2 == 1:
        return d(S, MID - 30)  # the knuckles' seams
    return d(S, MID - 6 if x % 4 else MID - 18)


def gauntlets(face, x, y, w, h, name):
    if face == "top":
        return None
    if face == "bottom":
        return d(S, DARK)
    if y in (0, h - 1):
        return d(T, LIT if y == 0 else SHADE)  # the rims
    if y in (4, 5):
        return d(P, MID if y == 4 else SHADE)  # a stripe in the primary
    if y % 3 == 2:
        return d(S, DARK)  # the lames' overlaps
    if face in ("front", "back") and y % 3 == 0 and x in (1, w - 2):
        return f(STEEL[4])  # rivets
    return dyed_hard(S)(face, x, y, w, h)


def wrapped(face, x, y, w, h, name):
    if face == "top":
        return None
    if face == "bottom":
        return f(DARK_LEATHER[1])
    if y >= h - 1:
        return f(DARK_LEATHER[1])
    k = (y + x // 3) % 4
    return d(T if k < 2 else S, LIT - 20 if k in (0, 2) else MID - 16)


def boots(face, x, y, w, h, name):
    if face == "top":
        return None
    if face == "bottom" or y >= h - 2:
        return f(DARK_LEATHER[0] if face == "bottom" or y == h - 1 else DARK_LEATHER[1])  # the sole
    if y <= 1:
        return d(T, LIT if y == 0 else MID)
    if face == "front" and y == 2:
        return d(S, SHADE)
    return d(S, MID - 8 if x % 5 else MID - 22)


def greaves(face, x, y, w, h, name):
    if face == "top":
        return None
    if face == "bottom" or y >= h - 2:
        return f(DARK_LEATHER[0] if face == "bottom" or y == h - 1 else DARK_LEATHER[1])
    if y <= 1:
        return d(T, LIT if y == 0 else MID)  # the top rim
    if face == "front" and 3 <= y <= 6:
        return d(S, HI if y == 3 else LIT if y == 4 else SHADE)  # the knee plate's ridge
    if face == "front" and x in (w // 2 - 1, w // 2) and y > 6:
        return d(S, LIT if x == w // 2 - 1 else SHADE)  # the shin's ridge
    return dyed_hard(S)(face, x, y, w, h)


def belt(variant):
    def paint(face, x, y, w, h, name):
        if name == "band":
            if face in ("top", "bottom"):
                return None
            if variant == "sash":
                k = x % 5
                return d(T, MID - 24 if k == 0 else MID + 10 if k == 1 else MID - (16 if y == h - 1 else 0))
            if variant == "belt":
                return leather()(face, x, y, w, h)
            if y in (0, h - 1):
                return d(T, LIT if y == 0 else SHADE)
            return dyed_band(T, MID - 16)(face, x, y, w, h)
        if name == "ends":
            if face in SIDES and y >= h - 2:
                return d(S, MID if y == h - 2 else SHADE)  # the fringe
            return d(T, MID - 10 if x % 2 else MID + 6)
        if name == "buckle":
            if face == "front" and 0 < x < w - 1 and 0 < y < h - 1:
                return f(DARK_LEATHER[1])
            return hard(BRASS)(face, x, y, w, h)
        # the champion's plate: a rim, a gem at its centre
        if face == "front":
            cx, cy = w / 2 - 0.5, h / 2 - 0.5
            r = max(abs(x - cx), abs(y - cy))
            if r < 1.5:
                return d(P, HI if x < cx and y < cy else MID)
            if r < 2.5:
                return d(S, DARK)
        return dyed_hard(S)(face, x, y, w, h)
    return paint


def helm(variant):
    def paint(face, x, y, w, h, name):
        if variant == "circlet":
            if name == "jewel":
                if face == "front":
                    return d(P, HI if x + y < 2 else LIT if x + y < 3 else MID)
                return d(S, SHADE)
            if face in ("top", "bottom"):
                return None
            return d(S, LIT if y == 0 else SHADE if y == h - 1 else MID + (10 if x % 6 == 0 else 0))
        if variant == "battle_helm":
            if name == "dome":
                if face == "bottom":
                    return None
                if face == "top" and x in (w // 2 - 1, w // 2):
                    return d(T, LIT)  # the ridge along the top
                if face in SIDES and y >= h - 2:
                    return d(T, MID if y == h - 2 else SHADE)  # the brow rim
                if face in SIDES and x % 8 == 7:
                    return f(STEEL[4]) if y % 3 == 1 else d(S, SHADE)  # the seams and their rivets
                return dyed_hard(S)(face, x, y, w, h)
            if face in SIDES and y in (0, h - 1):
                return d(T, MID)
            return dyed_hard(S)(face, x, y, w, h)
        # visor: a band, its front a glass in the trim colour inside the frame
        if face in ("top", "bottom"):
            return None
        if face == "front" and 2 <= x <= w - 3 and 1 <= y <= h - 2:
            return d(T, LIT if y == 1 else DARK if (x + y) % 7 else MID)
        return d(S, LIT if y == 0 else MID)
    return paint


def fins(variant):
    def paint(face, x, y, w, h, name):
        if variant == "small":
            if y <= 1:
                return d(T, LIT)
            return d(S, MID - (y * 6))
        if variant == "swept":
            if y <= 1 or (face in ("front", "back") and x >= w - 3):
                return d(T, LIT if y == 0 else MID)
            if face in ("left", "right") and (x + y) % 5 == 0:
                return d(P, SHADE)
            return d(P, MID)
        if y >= h - 2 or face in ("top", "bottom"):
            return d(S, MID if face != "bottom" else DARK)
        return d(T, LIT if y == 0 else MID - (10 if x % 4 == 0 else 0))
    return paint


ACCESSORIES = {
    ("gloves", "wraps"): (arm_boxes(2), wraps),
    ("gloves", "gloves"): (arm_boxes(3), gloves),
    ("gloves", "gauntlets"): (arm_boxes(5), gauntlets),
    ("boots", "wrapped"): (leg_boxes(3), wrapped),
    ("boots", "boots"): (leg_boxes(3), boots),
    ("boots", "greaves"): (leg_boxes(7), greaves),
    ("belt", "sash"): (lambda slim: [("band", 0, 0, 8, 2, 4), ("ends", 0, 8, 2, 3, 1)], belt("sash")),
    ("belt", "belt"): (lambda slim: [("band", 0, 0, 8, 2, 4), ("buckle", 0, 8, 2, 2, 1)], belt("belt")),
    ("belt", "champion"): (lambda slim: [("band", 0, 0, 8, 4, 4), ("plate", 0, 10, 4, 4, 1)], belt("champion")),
    ("helm", "circlet"): (lambda slim: [("band", 0, 0, 8, 2, 8), ("jewel", 0, 12, 2, 2, 1)], helm("circlet")),
    ("helm", "battle_helm"): (lambda slim: [("dome", 0, 0, 8, 5, 8), ("cheek_r", 32, 0, 1, 4, 5), ("cheek_l", 46, 0, 1, 4, 5)],
                              helm("battle_helm")),
    ("helm", "visor"): (lambda slim: [("band", 0, 0, 8, 2, 8)], helm("visor")),
    ("fins", "small"): (lambda slim: [("fin_r", 0, 0, 3, 4, 1), ("fin_l", 10, 0, 3, 4, 1)], fins("small")),
    ("fins", "swept"): (lambda slim: [("fin_r", 0, 0, 1, 3, 7), ("fin_l", 16, 0, 1, 3, 7)], fins("swept")),
    ("fins", "crest"): (lambda slim: [("crest", 0, 0, 1, 4, 8)], fins("crest")),
}


def plate_sheet():
    """The metal plate sheet (128 x 128 for a 64 x 64 UV, greyscale; tinted per metal in code): brushed metal in tiles a
    plate-box face's size, each with a bevelled edge and a rivet in each corner. Every plate box reads its faces from it."""
    im = Image.new("RGBA", (128, 128), (0, 0, 0, 255))
    for y in range(128):
        for x in range(128):
            tx, ty = x % 16, y % 16
            v = 204 + (5 if (y // 2) % 2 else 0)  # brushed: fine lines, no random grain
            if tx <= 1 or ty <= 1:
                v += 24 if (tx == 0 or ty == 0) else 12  # the lit bevel
            if tx >= 14 or ty >= 14:
                v -= 56 if (tx == 15 or ty == 15) else 28  # the shaded bevel
            for rx, ry in ((3, 3), (11, 3), (3, 11), (11, 11)):
                if (tx, ty) in ((rx, ry), (rx + 1, ry), (rx, ry + 1)):
                    v = 248  # the rivet, lit from above left
                elif (tx, ty) == (rx + 1, ry + 1):
                    v = 196
                elif (tx, ty) in ((rx + 2, ry + 1), (rx + 1, ry + 2), (rx + 2, ry + 2)):
                    v -= 34  # its shadow
            im.putpixel((x, y), (max(0, min(255, v)),) * 3 + (255,))
    os.makedirs(os.path.join(TEX, "plate"), exist_ok=True)
    im.save(os.path.join(TEX, "plate", "plate.png"))


def write(t):
    for (slot, variant), (boxes, pattern) in ACCESSORIES.items():
        key = slot + "_" + variant
        made = []
        for slim in ((False, True) if slot == "gloves" else (False,)):
            cubes = [Cube("body", (0, 0, 0), (w, h, dd), (lambda nm: lambda face, x, y, fw, fh: pattern(face, x, y, fw, fh, nm))(name),
                          uv=(u, v)) for name, u, v, w, h, dd in boxes(slim)]
            made.append((slim, paint(cubes, KIT_UV)))
        both = 0
        for _, images in made:
            both |= used(images)
        for slim, images in made:
            name = key + ("_slim" if slim else "")
            bits = save(images, "kit", name, both)
            t["kit_passes"][key] = t["kit_passes"].get(key, 0) | bits
            cubes = [Cube("body", (0, 0, 0), (w, h, dd), None, uv=(u, v)) for _, u, v, w, h, dd in boxes(slim)]
            save_tears(tear_mask(cubes, images, KIT_UV) if key in TEARS else None, "kit", name)
    plate_sheet()

"""The older head pieces (tools/gen_costume.py drew them on one 8x8x8 box) redrawn the uniforms' way: a shell over the
head at twice the detail, and what stands off it (lenses, a crest, a brim, a knot and its tails, a cowl) as its own
cubes. The thief's hood is eanncrod's (CC BY 4.0): left alone.

The head's faces are 16 x 16 texels; on the front the eyes sit on rows 8-9, columns 2-5 and 10-13 (the skin's own).
"""
import math

from .core import *  # noqa: F401,F403
from .cuts import Z, dyed_band, dyed_hard

MASK_GROW, HOOD_GROW, HELMET_GROW = 0.62, 0.8, 1.0  # CostumeModels'

EYE_ROWS = (8, 9)
EYES = (range(2, 6), range(10, 14))


def eye(x, y, pad=0):
    return y in range(EYE_ROWS[0] - pad, EYE_ROWS[1] + 1 + pad) and any(x in range(r.start - pad, r.stop + pad) for r in EYES)


def shell(fn, grow=MASK_GROW):
    return Cube("head", (-4, -8, -4), (8, 8, 8), zones(fn), grow)


def strap(face, x, y, w, h, top=8, bottom=10):
    """A strap round the head (sides and back) between rows top and bottom."""
    if face in ("left", "right", "back") and top <= y < bottom:
        return Z(P, MID - 20 if y == bottom - 1 else MID, 1)
    return None


def half_mask():
    """A mask over the eyes and nose, tied at the back."""
    def z(face, x, y, w, h):
        if face == "front":
            if eye(x, y):
                return None
            if 6 <= y <= 12:
                if y in (6, 12):
                    return Z(S, MID, 1) if 1 <= x <= 14 and (y == 6 or 5 <= x <= 10) else None
                if y >= 10 and not 5 <= x <= 10:
                    return None  # cut away under the cheeks
                return Z(P, MID, 1)
            return None
        return strap(face, x, y, w, h, 8, 10)

    def knot(face, x, y, w, h):
        return dyed_band(P)(face, x, y, w, h)
    return [shell(z), Cube("head", (-0.75, -4.5, 4.4), (1.5, 1.5, 0.5), knot), Cube("head", (-0.5, -3, 4.5), (1, 3, 0.5), knot)]


def full_mask():
    """A mask over the whole head: lenses over the eyes, a mouth line, laced up the back."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            if eye(x, y):
                return Z(S, LIT, 2)
            if eye(x, y, 1):
                return Z(S, SHADE, 1)  # the lens's rim
            if y == 12 and 4 <= x <= 11:
                return Z(S, MID - 30, 1)
            if x in (7, 8) and 9 <= y <= 11:
                return Z(P, MID - 16)  # the nose's ridge
        if face == "back" and x in (7, 8):
            return Z(S, MID if y % 3 else SHADE, 1)  # the lacing
        if face == "back" and x in (6, 9):
            return Z(P, MID - 24)
        return Z(P)
    return [shell(z)]


def hood():
    """A plain hood: the face open, its edge in the secondary, the back falling to a lined drape."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            if x <= 1 or x >= 14 or y <= 1:
                return Z(S, MID, 1)
            return None
        if face == "top":
            return Z(P, MID - (20 if x in (7, 8) else 0))
        if face in ("left", "right"):
            k = (x + y // 3) % 6
            return Z(P, MID - 24 if k == 0 else MID + 8 if k == 1 else MID - (12 if y > 11 else 0))
        return Z(P, MID - (20 if x in (7, 8) else 0))

    def drape(face, x, y, w, h):
        if face == "top":
            return d(P, LIT)
        if face == "bottom":
            return d(S, DARK)
        if y == h - 1:
            return d(S, MID)
        return d(P, MID - 22 if x % 4 == 0 else MID)
    return [shell(z, HOOD_GROW), Cube("head", (-4.5, -0.5, -1), (9, 2, 5.5), drape, 0.4)]


def helmet():
    """A full helmet: a visor across the eyes, cheek lines, a crest from brow to nape."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            if 7 <= y <= 9 and 2 <= x <= 13:
                return Z(S, DARK - 40 if y == 8 else DARK, 2)  # the visor's slit
            if (6 <= y <= 10 and x in (1, 14)) or (y in (6, 10) and 1 <= x <= 14):
                return Z(S, MID, 3)
            if 11 <= y and x in (7, 8):
                return Z(S, MID - 20, 2)  # the nasal down to the chin
        if face in ("left", "right") and y == 14:
            return Z(S, MID, 2)
        if face in ("left", "right") and 6 <= y <= 12 and x == (12 if face == "left" else 3):
            return Z(P, MID - 30)  # the cheek's edge
        return Z(P, MID + (10 if y < 3 else 0))

    def crest(face, x, y, w, h):
        if face in ("left", "right") and y >= h - 1:
            return d(S, DARK)
        if face in ("left", "right"):
            return d(S, LIT if y == 0 else MID if (x // 3) % 2 else MID - 14)
        return dyed_hard(S)(face, x, y, w, h)
    return [shell(z, HELMET_GROW), Cube("head", (-0.5, -11, -4.5), (1, 2.5, 9), crest)]


def goggles():
    """Goggles on a strap, the lenses raised in their rims."""
    def z(face, x, y, w, h):
        if face == "front":
            if 6 <= y <= 11 and 1 <= x <= 14 and not (7 <= x <= 8 and y >= 9):
                return Z(P, MID - (20 if y in (6, 11) else 0), 1)
            return None
        return strap(face, x, y, w, h, 7, 10)

    def lens(face, x, y, w, h):
        if face == "front":
            if x in (0, w - 1) or y in (0, h - 1):
                return d(S, LIT if y == 0 else MID)  # the rim
            return f(LENS[4] if x + y < 4 else LENS[2] if x + y > w else LENS[3])
        return d(S, SHADE)
    return [shell(z), Cube("head", (-3.75, -5, -4.9), (3, 2.5, 0.5), lens), Cube("head", (0.75, -5, -4.9), (3, 2.5, 0.5), lens)]


# the web mask's eye, on the left of the front face as you look at it (texel rows: columns): a big lens swept up to a point
# at the outside and narrowing down toward the nose, the right one its mirror, cloth between them; the rim is every
# texel touching one
WEB_EYE = {3: range(1, 3), 4: range(1, 4), 5: range(1, 5), 6: range(1, 6), 7: range(2, 6), 8: range(3, 6), 9: range(4, 6)}


def web_eye(x, y):
    """'lens', 'rim' or None for a texel of the front face."""
    def lens(x, y):
        if x > 7:
            x = 15 - x
        return x in WEB_EYE.get(y, ())
    if lens(x, y):
        return "lens"
    if any(lens(x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
        return "rim"
    return None


def web_mask():
    """Web (Andy, 2026-11-29: "no more webbing ... instead just exaggerating the eyes"): a
    plain full mask in the primary, two big white lenses swept up at the outside, narrowing toward the nose, in thick
    black rims (both undyed); a seam over the crown and down the back."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front" and x in (7, 8) and 10 <= y <= 12:
            return Z(P, MID - 14)  # the nose's ridge
        if face in ("top", "back") and x in (7, 8):
            return Z(P, MID - 20)  # the seam
        return Z(P, MID + (8 if y < 3 else 0))

    cloth = zones(z)

    def paint(face, x, y, w, h):
        if face == "front":
            eye = web_eye(x, y)
            if eye == "lens":
                outer = x <= 2 or x >= 13
                # lit at its upper outside corner, shaded down at its point by the nose
                return f(LENS[4] if y <= 4 or outer and y <= 6 else LENS[2] if y >= 8 else LENS[3])
            if eye == "rim":
                return f(BLACK_CLOTH[1] if y <= 3 else BLACK_CLOTH[0])
        return cloth(face, x, y, w, h)
    return [Cube("head", (-4, -8, -4), (8, 8, 8), paint, MASK_GROW)]


def ash_veil():
    """Smoke: strips wound round the whole head, a slit for the eyes, a loose end hanging at the back."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front" and y in EYE_ROWS and 1 <= x <= 14:
            return None  # the slit
        k = (y + x // 4) % 6
        ch = S if ((y + x // 4) // 6) % 3 == 2 else P
        return Z(ch, MID - 34 if k == 0 else MID - 8)

    def end(face, x, y, w, h):
        if face in SIDES and y >= h - 2 and (x + y) % 2:
            return None
        return d(P, MID - 20 if x % 2 else MID - 6)
    return [shell(z, HOOD_GROW), Cube("head", (1, -3, 4.75), (1.5, 4.5, 0.5), end)]


def headband():
    """Z Fighter: a band round the brow, a plate over the forehead, knotted at the back with its tails hanging."""
    def z(face, x, y, w, h):
        if face in ("top", "bottom"):
            return None
        if 2 <= y <= 5:
            if face == "front" and 5 <= x <= 10:
                return Z(T, MID, 2)  # the plate
            return Z(P, MID, 1)
        return None

    def knot(face, x, y, w, h):
        return dyed_band(P)(face, x, y, w, h)

    def tail(face, x, y, w, h):
        if face in SIDES and y >= h - 1 and x % 2:
            return None
        return d(P, MID - 16 if x == 0 else MID)
    tails = Group("headband_tails", (0, -6, 4.9), (18, 0, 0))
    return [shell(z, MASK_GROW + 0.05), Cube("head", (-1, -7, 4.6), (2, 2, 0.5), knot),
            Cube("head", (-1, -6, 4.75), (1, 5, 0.5), tail, group=tails), Cube("head", (0, -6, 4.75), (1, 4, 0.5), tail, group=tails)]


def peaked_hood():
    """The pointed hood (Andy, 2026-11-29: "adapt the hood harness item we have instead"): Jaymo's Kingdoms' harness hood
    (kingdoms/tools/gen_heraldry_armour.py, our own) in the costume's cloth: deep enough to go over a helm, its edge coming
    down to a point over the face and the eyes in its shadow, cloth falling in pleats, its point hanging down behind, a short cape over the shoulders (on the body,
    as the harness has it)."""
    def pleated(face, x, y, w, h, hem=None):
        k = x % 3
        v = MID - 34 if k == 0 else MID + 8 if k == 1 else MID - 8
        if y == h - 1:
            return d(hem or P, (v - 30) if hem is None else SHADE)
        if y == h - 2 and hem is not None:
            return d(hem, MID)
        return d(P, v)

    def shell(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            # (Andy, 2026-11-29: "more of it should hang infront of the face so it looks more hidden ... It should stay
            # flush") the opening for the face, all on the shell's own front: its edge comes down over the brow to a
            # point above the nose, a seam running down to it, and the hood's lining shows along the edge in the trim;
            # just under the edge the face is in the hood's shadow, so the eyes are hidden and the nose and mouth show
            l, r, b = 5, w - 6, h - 5
            cx = (w - 1) / 2

            def top(col):
                return 9 + max(0, 2 - int(abs(col - cx) * 0.4))
            if l <= x <= r and top(x) <= y <= b:
                # just under the edge, the hood's shadow over the eyes, deepest at the top; below it the face
                return d(P, (24, 40, 64)[y - top(x)]) if y <= top(x) + 2 else None
            if l <= x <= r and y == top(x) - 1:
                return d(T, MID)  # the lining along the edge
            if (x in (l - 1, r + 1) and top(x + (1 if x < l else -1)) <= y <= b + 1) or (y == b + 1 and l - 1 <= x <= r + 1):
                return d(P, DEEP)  # the shadowed rim at the cheeks and chin
            if x in (int(cx), int(cx) + 1) and y < top(x) - 1:
                return d(P, SHADE)  # the seam down the brow to the point
            return d(P, LIT if y == 0 else MID)
        if face == "top":
            return d(P, LIT if x % 6 else MID)
        return pleated(face, x, y, w, h)

    def point(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(P, LIT if face == "top" else DARK)
        return pleated(face, x, y, w, h)

    def cape(face, x, y, w, h):
        if face == "top":
            return d(P, MID)
        if face == "bottom":
            return d(P, DARK)
        return pleated(face, x, y, w, h)

    # Blockbench's hood (y up, feet at 0) in the head's space: y' = 24 - y, x' = -x, to half-pixel sizes
    return [Cube("head", (-5.5, -9.5, -5.5), (11, 10, 11), shell),
            Cube("head", (-2.5, -9, 5.5), (5, 2.5, 1.5), point),
            Cube("head", (-1, -7, 6), (2, 4.5, 1.5), point),
            Cube("body", (-5.75, -0.5, -3.5), (11.5, 4, 7.5), cape)]


def domino():
    """Pattern: a narrow band over the eyes with two eye holes, tied at the back, its ends hanging."""
    def z(face, x, y, w, h):
        if face == "front":
            if eye(x, y):
                return None
            if 6 <= y <= 11 and 0 <= x <= 15:
                if y in (6, 11):
                    return Z(S, MID, 1) if 1 <= x <= 14 else None
                return Z(P, MID, 1)
            return None
        return strap(face, x, y, w, h, 8, 10)

    def end(face, x, y, w, h):
        return d(P, MID - 10 if x else MID - 30)
    return [shell(z), Cube("head", (-1, -4, 4.6), (1, 3.5, 0.5), end), Cube("head", (0.5, -4, 4.6), (1, 3, 0.5), end)]


def masquerade():
    """Pattern: an ornate eye mask, its upper edge swept up into wings at the corners, trimmed."""
    def z(face, x, y, w, h):
        if face == "front":
            if eye(x, y):
                return None
            if 5 <= y <= 11:
                if y == 11 or (y == 5 and x in range(1, 15)):
                    return Z(T, MID, 2)
                if x in (0, 15) or (x in (7, 8) and y >= 9):
                    return Z(T, MID, 2) if x in (0, 15) else None
                return Z(P, MID + (8 if (x + y) % 4 == 0 else 0), 1)
            return None
        return strap(face, x, y, w, h, 7, 9)

    def wing(face, x, y, w, h):
        if face == "front":
            if y > h - 1 - x // 2:
                return d(S, MID)
            return d(T, LIT if y == 0 else MID)
        return d(T, SHADE)
    return [shell(z), Cube("head", (-5, -6.5, -4.75), (2, 2.5, 0.5), wing), Cube("head", (3, -6.5, -4.75), (2, 2.5, 0.5), wing)]


def scarf():
    """Pattern: a scarf over the nose and mouth, a knot at the back and its tail."""
    def z(face, x, y, w, h):
        if face in ("top", "bottom") or y < 10:
            return None
        if y == 10:
            return Z(S, MID, 1)
        k = (x + y) % 5
        return Z(P, MID - 20 if k == 0 else MID, 1)

    def knot(face, x, y, w, h):
        return dyed_band(S)(face, x, y, w, h)

    def tail(face, x, y, w, h):
        if face in SIDES and y == h - 1 and x % 2:
            return None
        return d(P, MID - (y * 4))
    tails = Group("scarf_tail", (0, -2, 4.9), (14, 0, 0))
    return [shell(z, MASK_GROW + 0.05), Cube("head", (-1, -3, 4.5), (2, 2, 1), knot),
            Cube("head", (-1, -2, 4.75), (1.5, 6, 0.5), tail, group=tails)]


def cowl():
    """Pattern: a close cowl over the head falling to the neck, the face open."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            if y <= 2:
                return Z(S, MID, 1) if y == 2 else Z(P)
            if x <= 1 or x >= 14:
                return Z(P)
            return None
        if face in ("left", "right") and y >= 12:
            return Z(S, MID - 10, 1)
        return Z(P, MID - (18 if face == "back" and x in (7, 8) else 0))

    def neck(face, x, y, w, h):
        if face == "top":
            return d(P, MID)
        if face == "bottom":
            return d(S, DARK)
        return d(S, MID - 10 if y < h - 1 else SHADE)
    return [shell(z, HOOD_GROW), Cube("head", (-4.5, -0.5, -2.5), (9, 1.5, 5), neck, 0.45)]


def skull():
    """Pattern: a full mask painted as a skull: sockets, a nose, teeth along the jaw."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            if eye(x, y, 1) and not (y == 6 and x in (1, 6, 9, 14)):
                return Z(S, 30 if eye(x, y) else 70, 0)  # the sockets
            if y in (11, 12) and x in (7, 8):
                return Z(S, 50)
            if y == 13 and 3 <= x <= 12:
                return Z(S, 60 if x % 2 else MID - 10, 0)  # the teeth
            if y >= 14 and 3 <= x <= 12:
                return Z(P, MID - 6, 1)
            if x in (2, 13) and y >= 11:
                return Z(P, MID - 40)  # the cheekbones' shade
            return Z(P, LIT, 1)
        if face == "top" and x in (7, 8):
            return Z(P, MID - 20)  # the suture
        return Z(P, MID - (10 if y > 11 else 0))
    return [shell(z)]


def visored():
    """Pattern: a smooth full mask with a single wide visor slit, its glass standing proud."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front" and y == 15 and x in (7, 8):
            return Z(S, MID, 1)
        hinge = (13, 14) if face == "left" else (1, 2)
        if face in ("left", "right") and 6 <= y <= 10 and x in hinge:
            return Z(S, MID - 20, 1)  # the visor's hinge
        return Z(P, MID + (10 if y < 3 else -8 if y > 12 else 0))

    def glass(face, x, y, w, h):
        if face == "front":
            if y == 0:
                return d(S, LIT)
            return d(S, DARK - 40 if (x + y) % 9 else DARK - 10)
        return d(S, DARK)
    return [shell(z), Cube("head", (-3.5, -5, -4.85), (7, 1.5, 0.5), glass)]


def wide_brim():
    """A felt hat pushed down to the brow, the face showing: a tall crown pinched at the front, a band in the secondary
    colour with a buckle, and a wide brim that rolls up at the sides and dips before and behind."""
    def crown(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "top":
            return d(P, MID - 10)
        if y >= h - 3:  # the band
            if face == "front" and x in (w // 2 - 1, w // 2):
                return d(T, LIT if y == h - 3 else SHADE if y == h - 1 else MID)
            return d(S, LIT if y == h - 3 else MID if y == h - 2 else DARK)
        if y == h - 4:
            return d(P, SHADE)
        return d(P, LIT if y == 0 else MID)

    def peak(face, x, y, w, h):
        if face == "top":
            # the crease along the crown, deepest in the middle, and the two pinches at the front
            mid = abs(x - (w - 1) / 2)
            if mid < 1:
                return d(P, DARK)
            if mid < 2:
                return d(P, SHADE)
            return d(P, HI if mid > w / 2 - 1.5 else LIT)
        if face == "front" and x in (1, 2, w - 3, w - 2) and y >= 1:
            return d(P, SHADE if x in (1, w - 2) else DARK)  # the pinches
        return d(P, HI if y == 0 else LIT if y == 1 else MID)

    def ridge(face, x, y, w, h):
        return d(P, HI if face == "top" or y == 0 else MID)

    def brim(face, x, y, w, h):
        if face == "bottom":
            return d(P, DARK)
        if face == "top":
            edge = min(y, h - 1 - y)
            return d(P, HI if edge == 0 else SHADE if edge == 1 else MID + 6)  # a stitched edge before and behind
        return d(P, LIT)

    def roll(outside):
        """A side of the brim, rolled up; outside: which way its free edge points."""
        def paint(face, x, y, w, h):
            if face == "bottom":
                return d(P, DARK)
            if face == "top":
                k = (w - 1 - x) if outside == "left" else x
                edge = min(k, y, h - 1 - y)
                return d(P, HI if edge == 0 else SHADE if edge == 1 else MID)
            return d(P, LIT)
        return paint

    # the whole hat tips a little forward over the brow
    hat = Group("hat_felt", (0, -6, 0), (4, 0, 0))
    right = Group("brim_right", (-5, -6, 0), (0, 0, 24), hat)
    left = Group("brim_left", (5, -6, 0), (0, 0, -24), hat)
    return [Cube("head", (-4, -9, -4), (8, 3, 8), crown, 0.75, hat),
            Cube("head", (-3.5, -11.5, -4), (7, 2.5, 8), peak, 0.45, hat),
            Cube("head", (-3, -12.5, -3), (1.5, 0.5, 6), ridge, 0.1, hat),
            Cube("head", (1.5, -12.5, -3), (1.5, 0.5, 6), ridge, 0.1, hat),
            Cube("head", (-5, -6, -8), (10, 0.5, 16), brim, 0.0, hat),
            Cube("head", (-8, -6, -7), (3, 0.5, 14), roll("right"), 0.0, right),
            Cube("head", (5, -6, -7), (3, 0.5, 14), roll("left"), 0.0, left)]


MASKS = {"half_mask": half_mask, "full_mask": full_mask, "hood": hood, "helmet": helmet, "goggles": goggles,
         "web_mask": web_mask, "ash_veil": ash_veil, "headband": headband, "peaked_hood": peaked_hood,
         "domino": domino, "masquerade": masquerade, "scarf": scarf, "cowl": cowl, "skull": skull, "visored": visored,
         "wide_brim": wide_brim}

_T = {P: (60, 70, 150), S: (230, 230, 232), T: (214, 160, 50), F: (255, 255, 255)}
LOOKS = [("bodysuit", n, _T) for n in MASKS]

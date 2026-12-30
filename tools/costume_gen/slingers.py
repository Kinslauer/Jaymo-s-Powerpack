"""The ready-made suits (Andy, 2026-12-29: "keep them all as costume options in the tailor table"): twelve slingers' suits
from the pictures Andy gave, each redrawn as our own (our names, our marks, no maker's badge), and the seven masks that go
with them. costume/CostumeSuits puts each cut with its mask, dyes and cape. Every one can be dyed like any other cut.

Lines are drawn from small maps (one character a texel, a front's left half, mirrored), so nothing is random.
"""
from .core import *  # noqa: F401,F403
from .cuts import Z, belt_cube, boots, buckle_cube, creased, cuffs, dyed_band, dyed_hard, leather_boot, leg_pair, outer, seams
from .masks import HOOD_GROW, MASK_GROW, shell
from .uniforms import pouch

OLIVE_WEB = ramp("3a3a34")
GLOW = ramp("4fd08a", (235, 255, 240), (10, 60, 50))
SOLE = DARK_LEATHER


# ---- shared drawing -----------------------------------------------------------------------------------------------------

def half(rows, x, y, w):
    """The character of a map drawn for the left half of a face, mirrored onto the right; ' ' past its rows."""
    if not 0 <= y < len(rows):
        return " "
    k = x if x < w // 2 else w - 1 - x
    row = rows[y]
    # a slim sleeve's front is six texels: the map's outer columns give way
    return row[k] if k < len(row) else " "


def fore(face, x, w):
    """On a side face, how far a texel is from the front edge."""
    return x if face == "left" else w - 1 - x


def on(channel, base=MID, layer=0):
    return Z(channel, base, layer)


def pair(slim, x, y, z, w, h, dd, paint, grow=0.0):
    return [arm(slim, r, x, y, z, w, h, dd, paint, grow) for r in (True, False)]


def slab(ch, v=MID):
    """A dyed pad: lit above and to the left, dark below."""
    def paint(face, x, y, w, h):
        if face == "top":
            return d(ch, v + 26)
        if face == "bottom" or y == h - 1:
            return d(ch, v - 56)
        if y == 0 or x == 0:
            return d(ch, v + 20)
        return d(ch, v - 26 if x == w - 1 else v)
    return paint


def pouches(paint=pouch, sides=True, y=9.5):
    """Belt pouches: two in front, one on each hip."""
    out = [Cube("body", (-3.5, y, -3.25), (1.5, 2, 1), paint), Cube("body", (2, y, -3.25), (1.5, 2, 1), paint)]
    if sides:
        out += [Cube("body", (-5, y, -1), (1, 2, 2), paint), Cube("body", (4, y, -1), (1, 2, 2), paint)]
    return out


def dyed_pouch(ch):
    def paint(face, x, y, w, h):
        if face == "top":
            return d(ch, HI)
        if face == "bottom":
            return d(ch, DEEP)
        if y == h // 2 - 1:
            return d(ch, DARK)
        if face == "front" and y == h // 2 and x == w // 2:
            return f(DARK_STEEL[1])
        return d(ch, LIT if y == 0 else SHADE if y == h - 1 else MID)
    return paint


def wraps(r=LINEN):
    """Bandage: turns that cross, each with its lit top edge."""
    def paint(face, x, y, w, h):
        if face in ("top", "bottom"):
            return f(r[3] if face == "top" else r[0])
        k = (y * 2 + (x if face in ("front", "left") else w - 1 - x) // 3) % 5
        return f(r[1] if k == 0 else r[4] if k == 1 else r[3])
    return paint


# ---- 1. turncoat: a suit worn inside out ------------------------------------------------------------------------------------

# T: the wiring; o: the open diamond it runs to
TURN_FRONT = [
    "   T   T", "   T   T", "   T   T", "   TTT T", " T   T T", " T   T T", " TTT T T", "   T T o", "   T To ", "   T T o", " TTT T T",
    " T   T T", " T   TTT", " T     T", " TTTT  T", "    T  T", " TTTT  T", " T     T", " TTTTTTT", "      TT", "       T", "        "]
TURN_THIGH = ["        ", " T    T ", " T    T ", " TTT  T ", "   T  T ", "   T TT ", " TTT T  ", " T   T  ", " T TTT  ", "   T    ",
              "   T    ", "        "]


def turncoat(slim):
    """A suit turned inside out: its black lining outward, the wiring of whatever ran it showing as fine lines in the trim,
    and one brass gauntlet on the right arm."""
    def torso(face, x, y, w, h):
        if face == "front":
            c = half(TURN_FRONT, x, y, w)
            if c == "T":
                return Z(T, MID, 1)
            if c == "o":
                return Z(T, HI, 2)  # the open diamond the lines run to
        elif face == "back":
            if x in (7, 8) and y % 6 < 5:
                return Z(T, SHADE, 1)
            if y in (5, 12) and 2 < x < 13:
                return Z(T, SHADE, 1)
        elif fore(face, x, w) == 3 or (y in (8, 15) and fore(face, x, w) < 3):
            return Z(T, SHADE, 1)
        if face in SIDES and (y == 11 or (face == "front" and x in (0, 15))):
            return Z(S, MID)
        return seams(face, x, y, w, h)

    def sleeve(face, x, y, w, h):
        if face in SIDES and (x == w // 2 and y < 17 or y in (6, 13) and x > 1):
            return Z(T, MID, 1)
        if y >= 18 or face == "bottom":
            return Z(S, MID - 10, 1)
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if face == "front" and y < 12 and x < 8 and TURN_THIGH[y][x] == "T":
            return Z(T, MID - 10, 1)
        if face in SIDES and y >= 15 and (y == 15 or x == w // 2 or y == 20):
            return Z(T, MID, 1)
        return creased(y, 12) or Z(P, MID - (8 if y > 15 else 0))

    def gauntlet(face, x, y, w, h):
        if face in SIDES and y in (3, 7):
            return f(BRASS[0])
        if face in SIDES and y in (4, 8) or face in SIDES and x == w // 2 and 4 < y < 7:
            return f(BRASS[4])
        return hard(BRASS)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += [arm(slim, True, -8, 4, -2, 4, 5, 4, gauntlet, 0.65), arm(slim, True, -8, 3, -2, 4, 1, 4, hard(BRASS), 0.95),
              arm(slim, True, -8.25, 9, -1.5, 0.5, 1.5, 3, hard(BRASS), 0.45)]
    return cubes


# ---- 2. nightwork: quiet kit for roofs -----------------------------------------------------------------------------------

def nightwork(slim):
    """Black working kit: a zipped jacket quilted at the ribs, padded shoulders, knees and forearms, a webbing belt."""
    def torso(face, x, y, w, h):
        if face == "front":
            if x in (7, 8) and y < 19:
                return Z(F, STEEL if x == 7 and y % 2 == 0 else DARK_STEEL, 2)
            k = abs(x - 7.5)
            if y == 6 or 9 <= y <= 17 and (y % 3 == 0 and k > 2 or k == 5.5):
                return Z(S, SHADE, 0)
            if y < 6 and k > 5:
                return Z(S, MID, 1)
        if face == "back" and (y == 5 or x in (4, 11) and y > 5):
            return Z(S, SHADE)
        if face in ("left", "right"):
            return Z(S, MID - (30 if y % 3 == 0 else 0), 1)
        return Z(P)

    def sleeve(right):
        def z(face, x, y, w, h):
            if y >= 19 or face == "bottom":
                return Z(S, MID - 24, 1)
            if inner_side(face, right):
                return Z(S, MID - 6)
            return creased(y, 9) or Z(P)
        return zones(z)

    def leg(face, x, y, w, h):
        if face in ("left", "right") and x in (3, 4):
            return Z(S, MID - 10, 1)
        if face == "front" and y in (3, 7) and y < 9:
            return Z(P, MID - 36)
        if y >= 18 or face == "bottom":
            return Z(S, MID - 30 - (20 if y >= 22 else 0), 1)
        return creased(y, 14) or Z(P)

    def buckle(face, x, y, w, h):
        return f(STEEL[1]) if face == "front" and x in (1, 2) and y == 1 else hard(STEEL)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += [belt_cube(dyed_band(T, MID), 9.5, 1.5, 0.55), buckle_cube(9.5, -3.0, buckle),
              Cube("body", (-5, 9.25, -1), (1, 2, 2), dyed_pouch(S)), Cube("body", (4, 9.25, -1), (1, 2, 2), dyed_pouch(S)),
              Cube("body", (-3, -0.5, -2), (6, 1.5, 4), dyed_band(P, MID - 10), 0.45)]
    cubes += pair(slim, -8, -0.5, -2, 4, 2, 4, slab(S), 0.6)
    cubes += pair(slim, -8.25, 4.5, -1.5, 0.5, 4, 3, slab(S, MID + 6), 0.35)
    cubes += leg_pair(-3.4, 17.5, -2.75, 3, 2.5, 0.5, slab(S, MID + 6), 0.1)
    return cubes


def inner_side(face, right):
    return face == ("left" if right else "right")


# ---- 3. mantled: a red mantle over a dark suit ---------------------------------------------------------------------------

def feathered(x, y):
    """Rows of pointed feathers, each row set half a feather over from the last: 'gap' between two, 'lit' at a quill."""
    row = y // 4
    u, v = (x + 2 * (row % 2)) % 4, y % 4
    if v == 3 and u != 1 or v == 2 and u == 3:
        return "gap"
    return "lit" if u == 1 and v < 2 else None


def mantled(slim):
    """A dark suit (the secondary) under a feathered mantle in the primary that comes to a point on the breast, held by an
    open clasp at the collar; bright bracers."""
    def feather(x, y, w):
        got = feathered(x, y)
        return Z(S, MID - 14) if got == "gap" else Z(P, MID + (18 if got == "lit" else 0), 1)

    def torso(face, x, y, w, h):
        if face in ("front", "back"):
            k = abs(x - 7.5)
            if face == "front" and abs(k + abs(y - 3) - 2) < 0.6:
                return Z(T, LIT, 2)
            if y < 6 + (8 - k) * 1.1:
                return feather(x, y, w)
            return Z(S, MID - (22 if x in (4, 11) else 0))
        if y < 8:
            return feather(x, y, w)
        return seams(face, x, y, w, h, S)

    def sleeve(right):
        def z(face, x, y, w, h):
            if y >= 20 or face == "bottom":
                return Z(P, MID - 14, 1)
            if y < (8 if outer(face, right) else 4) and face in SIDES or face == "top":
                return feather(x, y, w)
            return creased(y, 11, S) or Z(S)
        return zones(z)

    def leg(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return Z(P, MID - 14, 1)
        if face in ("left", "right") and x == 3 + (y > 10):
            return Z(S, MID - 26)
        return creased(y, 11, S) or Z(S)

    def bracer(face, x, y, w, h):
        if face in SIDES and y in (3, 6):
            return d(T, DARK)
        return slab(T, MID)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += pair(slim, -8.5, 4.5, -1.5, 0.5, 4.5, 3, bracer, 0.3)
    return cubes


# ---- 4. road_jacket ----------------------------------------------------------------------------------------------------

def road_jacket(slim):
    """A leather jacket zipped off to one side, dark panels under the arms, plain trousers and heavy boots."""
    def torso(face, x, y, w, h):
        if face in ("left", "right"):
            return Z(S, MID - 10 - (24 if x == w // 2 else 0)) if y > 4 else Z(P)
        if y >= 20:
            return Z(S, MID - 20)
        if face == "front":
            if x == 5 and y > 1:
                return Z(F, STEEL if y % 2 else DARK_STEEL, 2)
            if x in (0, 15) and y > 6 or x in (1, 14) and y > 12:
                return Z(S, MID - 10)
            if y == 8 and (x < 4 or 7 < x) or y in (13, 17) and x > 6 and (x + y) % 7 > 1:
                return Z(P, MID - 30)  # the yoke's seam, and creases across the belly
            if y in (14, 18) and x > 6 and (x + y) % 7 > 2:
                return Z(P, MID + 16)
        elif y == 7:
            return Z(P, MID - 30)
        return Z(P)

    def sleeve(right):
        def z(face, x, y, w, h):
            if y >= 20 or face == "bottom":
                return Z(P, MID - 30, 1)
            if inner_side(face, right) and y > 3:
                return Z(S, MID - 10)
            if y in (8, 10, 15, 17) and (x + y) % 5:
                return Z(P, MID - 30)
            if y in (9, 11, 16, 18) and (x + y) % 5 > 1:
                return Z(P, MID + 14)
            return Z(P)
        return zones(z)

    def leg(face, x, y, w, h):
        if face in ("left", "right") and x == w // 2:
            return Z(S, MID - 44)
        if y in (10, 15) and x % 4:
            return Z(S, MID - 40)
        return Z(S, MID - 16)

    def hem(face, x, y, w, h):
        return dyed_band(P, MID - 8)(face, x, y, w, h)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(S, DARK)
        if face == "front" and x == 5:
            return f(STEEL[3])
        return dyed_band(P, MID + 6)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += [Cube("body", (-4, 8.5, -2), (8, 2, 4), hem, 0.6), Cube("body", (-3, -0.5, -2), (6, 1.5, 4), collar, 0.5)]
    cubes += cuffs(slim, dyed_band(P, MID - 8), 8, 1.5, 0.55)
    cubes += boots(leather_boot(DARK_LEATHER), 20, 4, 0.6)
    return cubes


# ---- 5. court_doublet ------------------------------------------------------------------------------------------------------

def court_doublet(slim):
    """Court clothes for a rooftop: a ribbed front laced with brass, a linen ruff, winged shoulders, breeches to the knee over
    bare shins, and soft shoes. The primary is drawn dark, so a blue dye comes out navy."""
    def torso(face, x, y, w, h):
        if face == "front":
            k = abs(x - 7.5)
            edge = 6.5 - y * 0.16
            if k < edge and y < 21:
                if x in (7, 8):
                    return Z(F, BRASS, 3) if y % 3 == 1 else Z(S, MID - 40, 1)
                return Z(S, MID - 40 if (y + int(k)) % 3 == 0 else MID + 8, 1)  # ribs running down to the lacing
            if k < edge + 1:
                return Z(T, MID, 2)
        if face == "back" and x in (4, 11):
            return Z(P, MID - 70)
        return seams(face, x, y, w, h, P, MID - 46)

    def sleeve(face, x, y, w, h):
        if y >= 20 or face == "bottom":
            return None  # bare hands
        if y >= 18:
            return Z(F, LINEN, 1)
        if face in SIDES and x % 4 == 1 and 5 < y < 15:
            return Z(S, MID - 26)  # the slashes, their lining showing
        return Z(P, MID - 46 - (22 if y in (9, 14) else 0))

    def leg(face, x, y, w, h):
        if y < 13 and face != "bottom":
            return Z(P, MID - 50)
        if y >= 20 or face == "bottom":
            return Z(F, DARK_LEATHER, 1)
        return None

    def breeches(face, x, y, w, h):
        if face == "top":
            return d(P, MID - 46)
        if face == "bottom":
            return d(P, DEEP)
        if y >= h - 2:
            return d(T, MID if y == h - 2 else DARK)
        k = x % 3
        return d(P, (MID - 76 if k == 0 else MID - 30 if k == 1 else MID - 46) - (18 if y == h - 3 else 0))

    def ruff(face, x, y, w, h):
        if face == "bottom":
            return f(LINEN[0])
        if face == "top":
            return f(LINEN[4] if (x + y) % 2 else LINEN[1])
        return f((LINEN[4], LINEN[2], LINEN[0])[x % 3])

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += [Cube("body", (-4.5, -0.25, -4), (9, 1.5, 7.5), ruff, 0.1), belt_cube(leather(DARK_LEATHER), 10, 1, 0.5)]
    cubes += pair(slim, -8.5, -1, -2.5, 4.5, 2, 5, slab(P, MID - 36), 0.15)
    cubes += leg_pair(-3.9, 12, -2, 4, 6.5, 4, breeches, 0.6)
    return cubes


# ---- 6. scrap_arm -----------------------------------------------------------------------------------------------------------

SCRAP_FRONT = ["PPPPPPPP", "PPPPPPPP", "SPPPPPPP", "SPPPPPPP", "SSPPPPPP", "SSPPPPPP", "SSSPPPPP", "SSSPPPPP", "SSSSPPPP", "SSSSPPPP",
               "SSSSPPPP", "SSSSPPPP", "SSSSPPPP", "SSSSPPPP", "SSSSPPPP", "SSSPPPPP", "SSSPPPPP", "SSPPPPPP", "SPPPPPPP", "SSSSSSSS"]
# the tears (a dark lining under), in the front's own columns
SCRAP_TEARS = {(10, 4), (11, 5), (11, 6), (12, 7), (3, 12), (4, 13), (5, 13), (6, 14), (9, 10), (9, 11), (10, 12)}


def scrap_arm(slim):
    """A suit that has been through it: torn and patched, a machine arm bolted on at the left shoulder under spiked plates, a
    belt of pouches in the trim colour and a bandaged thigh."""
    def torso(face, x, y, w, h):
        if face == "front":
            if (x, y) in SCRAP_TEARS:
                return Z(F, BLACK_CLOTH, 0)
            c = half(SCRAP_FRONT, x, y, w)
            line = c == "P" and (x in (4, 7, 11) or y % 5 == 4)
            return Z(S if c in "S " else P, MID - (24 if line else 0), 0 if c in "S " else 1)
        if face == "back":
            return Z(P if y < 6 or 5 < x < 10 else S, MID - (18 if y % 5 == 4 else 0))
        return Z(S, MID - (20 if x == w // 2 else 0))

    def sleeve(face, x, y, w, h):
        if face == "front" and (x, y) in ((2, 6), (3, 7), (4, 7), (3, 15), (4, 16)):
            return Z(F, BLACK_CLOTH)
        return creased(y, 9) or Z(P, MID - (24 if y % 5 == 4 or x == w // 2 else 0))

    def machine(face, x, y, w, h):
        if face == "bottom" or y >= 19:
            return f(DARK_STEEL[1 + (x % 3 == 0)])  # the fingers' plates
        if y in (9, 10, 11):
            return f(DARK_STEEL[0] if y == 10 else DARK_STEEL[3])  # the elbow's joint
        if y in (4, 14, 18):
            return f(DARK_STEEL[1])
        if face == "front" and x == w // 2 and y > 11:
            return f(DARK_STEEL[0])
        return f(STEEL[3 if x == 0 or y in (5, 12, 15) else 1 if x == w - 1 else 2])

    def leg(face, x, y, w, h):
        if y >= 15 or face == "bottom":
            return Z(P, MID - (24 if y in (18, 21) else 0), 1)
        if face == "front" and (x, y) in ((2, 5), (3, 6), (4, 6), (5, 10), (4, 11)):
            return Z(F, BLACK_CLOTH)
        return creased(y, 9, S) or Z(S)

    def spike(face, x, y, w, h):
        return hard(DARK_STEEL)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg), sleeve_left=machine)
    cubes += [belt_cube(leather(DARK_LEATHER), 9.5, 1.5, 0.5)] + pouches(dyed_pouch(T), y=9.25)
    cubes.append(Cube("body", (-1, 9.25, -3.25), (2, 2, 1), dyed_pouch(T)))
    plate = [((4.25, -2.5, -2.5), (4.5, 2, 5), 0.1), ((4.5, -0.5, -2.5), (4.5, 1.5, 5), 0.0)]
    cubes += [arm_left(slim, p, s, spike, g) for p, s, g in plate]
    for z in (-1.75, -0.25, 1.25):
        g = Group("scrap_spike_%d" % int(z * 4 + 10), (7.5, -2.25, z), (0, 0, 28))
        cubes.append(Cube("left_arm", (7, -4.5, z), (1, 2.5, 0.5), spike, 0.0, g))
    cubes.append(arm(slim, False, -8.5, 5, -1.5, 0.5, 4, 3, hard(STEEL), 0.4))
    cubes.append(Cube("right_leg", (-3.9, 14, -2), (4, 2.5, 4), wraps(), 0.5))
    return cubes


def arm_left(slim, pos, size, paint, grow):
    """A cube on the left arm given where it sits on the wide arm; a slim arm's shoulder is half a pixel lower and closer in."""
    x, y, z = pos
    return Cube("left_arm", (x - (0.5 if slim else 0), y + (0.5 if slim else 0), z), size, paint, grow)


# ---- 7. ribbed ------------------------------------------------------------------------------------------------------------

def ribbed(slim):
    """A close dark suit with ribs of padding standing off its flanks, forearms and thighs, and two open diamonds linked on
    the breastbone."""
    def torso(face, x, y, w, h):
        if face == "front":
            k = abs(x - 7.5)
            for cy in (4, 9):
                if abs(k + abs(y - cy) - 3) < 0.6:
                    return Z(S, LIT, 1)
            if k > 4 + abs(y - 12) * 0.2 and 7 < y < 20:
                return Z(S, MID - 44 if y % 3 == 0 else MID, 1)
            if y in (11, 15, 19) and k < 4 or x == 7 and y > 13:
                return Z(P, MID - 26)
        if face in ("left", "right") and 4 < y < 21:
            return Z(S, MID - 44 if y % 3 == 0 else MID + 6 if y % 3 == 1 else MID - 8, 1)
        return seams(face, x, y, w, h)

    def sleeve(face, x, y, w, h):
        if y >= 20 or face == "bottom":
            return Z(P, MID - 24, 1)
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if y in (16, 21):
            return Z(S, MID, 1)
        if y >= 23 or face == "bottom":
            return Z(S, SHADE, 1)
        return creased(y, 12) or Z(P)

    def ribs(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(S, LIT if face == "top" else DEEP)
        return d(S, (HI - 10, MID, DARK)[y % 3])

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += pair(slim, -8, 4.5, -2, 4, 4.5, 4, ribs, 0.65)
    cubes += leg_pair(-4.4, 12.5, -1.5, 0.5, 5.5, 3, ribs, 0.35)
    return cubes


# ---- 8. pale_vigil ---------------------------------------------------------------------------------------------------------

# r: red branches coming in from the flanks; k: the seam's shade
VIGIL_FRONT = [
    "      kr", "      kr", "rr    kr", " rr   kr", "  rr   k", "r  rr  k", "rr  rr k", " rr  r  ", "  rr   k", "r  rr  k", "rr  r  k",
    " rr    k", "  rr   k", "r  r   k", "rr r   k", " r r   k", " r     k", "        ", "        "]


def pale_vigil(slim):
    """A pale tunic and baggy trousers over a darker suit, branches of the second colour coming in off the flanks, steel
    gauntlets, a belt of pouches and a deep collar. Made for a hood and a long cape."""
    def torso(face, x, y, w, h):
        if face == "front":
            c = half(VIGIL_FRONT, x, y, w)
            if c == "r":
                return Z(S, MID, 1)
            return Z(P, MID - (26 if c == "k" and y > 3 else 0))
        if face in ("left", "right"):
            return Z(S, MID - (26 if y % 4 == 0 else 0), 1) if 2 <= fore(face, x, w) <= 5 and y > 2 else Z(P)
        k = abs(x - 7.5)
        if abs(k - y * 0.5) < 0.8 and y < 14:
            return Z(S, MID, 1)
        return seams(face, x, y, w, h)

    def sleeve(right):
        def z(face, x, y, w, h):
            if outer(face, right) and 2 < x < 5 and y < 14:
                return Z(T, MID - 10, 1)
            if y >= 20 or face == "bottom":
                return Z(S, MID - 30, 1)
            return creased(y, 9, S) or Z(S)
        return zones(z)

    def leg(face, x, y, w, h):
        if y >= 21 or face == "bottom":
            return Z(S, MID - 14, 1)
        if y >= 12:
            return Z(T, MID - (16 if x == w // 2 else 0))
        return Z(P, MID - 14)

    def baggy(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(P, MID if face == "top" else DEEP)
        if y >= h - 1:
            return d(P, DARK)
        if face in ("left", "right") and x in (3, 4):
            return d(P, SHADE - 12)  # the side stripe
        if face == "front" and (y == 6 + x // 3 or y == 11 - x // 3):
            return d(P, SHADE)
        return d(P, LIT - (y * 2) if x % 5 else MID - 14)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(P, MID) if 3 <= x < w - 3 and 2 <= y < h - 2 else d(P, HI)
        if face == "bottom":
            return d(P, DEEP)
        return d(P, LIT if y == 0 else SHADE if y == h - 1 else MID - (18 if x % 4 == 3 else 0))

    def gauntlet(face, x, y, w, h):
        if face in SIDES and y in (2, 5):
            return f(DARK_STEEL[1])
        return hard(STEEL)(face, x, y, w, h)

    def clasp(face, x, y, w, h):
        return f(DARK_STEEL[0]) if face == "front" and 0 < x < w - 1 and 0 < y < h - 1 else hard(STEEL)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += [belt_cube(dyed_band(P, MID - 16), 9.5, 1.5, 0.55), buckle_cube(9.5, -3.0)] + pouches(dyed_pouch(P))
    cubes += [Cube("body", (-4.5, -0.75, -2.75), (9, 2, 5.5), collar, 0.2),
              Cube("body", (-4, 0.25, -3.5), (1.5, 1.5, 0.5), clasp), Cube("body", (2.5, 0.25, -3.5), (1.5, 1.5, 0.5), clasp)]
    cubes += pair(slim, -8, 5.5, -2, 4, 3.5, 4, gauntlet, 0.6)
    cubes += leg_pair(-3.9, 12, -2, 4, 7, 4, baggy, 0.65)
    return cubes


# ---- 9. jump_rig -----------------------------------------------------------------------------------------------------------

def jump_rig(slim):
    """A short-sleeved suit under a jump harness with a steel release box, cargo trousers in the trim colour strapped at the
    thigh, knee plates, holsters and boots."""
    def torso(face, x, y, w, h):
        if face == "front":
            k = abs(x - 7.5)
            if k > 5 and y > 5 or k > 4 and y > 10:
                return Z(S, MID)
            return Z(P, MID - (22 if x in (4, 11) else 0), 1)
        if face == "back":
            return Z(P if y < 7 else S, MID - (18 if x == 8 else 0))
        return Z(S, MID - (20 if x == w // 2 else 0)) if y > 5 else Z(P)

    def sleeve(right):
        def z(face, x, y, w, h):
            if face == "bottom" or y >= 20:
                return Z(P, MID - 16, 1)
            if y >= 11:
                return None  # bare forearms
            if y == 10:
                return Z(P, MID - 40, 1)
            return Z(S, MID) if outer(face, right) and 2 < x < 5 else Z(P)
        return zones(z)

    def leg(face, x, y, w, h):
        if y in (6, 7):
            return Z(F, WEBBING, 1)
        if face in ("left", "right") and 9 <= y <= 13:
            return Z(T, MID - 30 if y in (9, 13) or x in (1, 6) else MID + 8, 1)  # the cargo pocket
        if y in (15, 18) and x % 5:
            return Z(T, MID - 34)
        return Z(T, MID - 6)

    def strap(face, x, y, w, h):
        if face in SIDES and y % 4 == 3 and x == w // 2:
            return f(STEEL[3])
        return f(OLIVE_WEB[3 if x == 0 or y == 0 else 1 if x == w - 1 else 2])

    def box(face, x, y, w, h):
        if face == "front" and 2 < x < w - 3 and 1 < y < h - 2:
            return f(DARK_STEEL[1] if (x + y) % 2 else DARK_STEEL[3])
        return hard(STEEL)(face, x, y, w, h)

    def knee(face, x, y, w, h):
        return f(STEEL[1]) if face == "front" and y == h // 2 else hard(STEEL)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    left = Group("rig_left", (0, 4.5, -2.6), (0, 0, -38))
    right = Group("rig_right", (0, 4.5, -2.6), (0, 0, 38))
    cubes += [Cube("body", (-0.75, -1.5, -2.85), (1.5, 6, 0.5), strap, 0.0, right), Cube("body", (-0.75, -1.5, -2.85), (1.5, 6, 0.5), strap, 0.0, left),
              Cube("body", (-4, 5, -2), (8, 1, 4), strap, 0.5), Cube("body", (-2, 3, -3.5), (4, 3, 1), box),
              Cube("body", (-3.5, -0.75, -2), (1.5, 1, 4), strap, 0.45), Cube("body", (2, -0.75, -2), (1.5, 1, 4), strap, 0.45),
              Cube("body", (-2.5, 1, 2.4), (5, 6, 1.5), pack_cloth, 0.0),
              belt_cube(leather(DARK_LEATHER), 9.5, 1.5, 0.55), buckle_cube(9.5, -3.0, hard(STEEL))]
    cubes += leg_pair(-5, 14, -1.25, 1, 4, 2.5, pouch, 0.05)
    cubes += leg_pair(-3.4, 17, -2.85, 3, 2.5, 0.5, knee, 0.1)
    cubes += boots(leather_boot(DARK_LEATHER), 20, 4, 0.6)
    return cubes


def pack_cloth(face, x, y, w, h):
    """The folded canopy on the back."""
    if face == "back" and (x in (2, w - 3) or y == h // 2):
        return f(OLIVE_WEB[1])
    return leather(WEBBING, stitch=False)(face, x, y, w, h)


# ---- 10. emberline -------------------------------------------------------------------------------------------------------------

EMBER_FRONT = ["SSS SSSS", "SS SS  S", "S SS SSS", " SS SS  ", "SS SS SS", "S SS S S", " S  S SS", "S  S   S", "  S  S S", " S    S ", "    S  S",
               "  S     ", "      S ", "        ", "    S   "]


def emberline(slim):
    """A dark suit (the secondary) with embers of the primary falling from the shoulders and going out down the chest, pale guards at
    the wrists and a line round each ankle."""
    def torso(face, x, y, w, h):
        if face in ("front", "back"):
            if half(EMBER_FRONT, x, y, w) == "S":
                return Z(P, MID - y * 4, 1)
        elif y < 4 and (x + y) % 3:
            return Z(P, MID - 10, 1)
        return Z(S, MID - (18 if (x // 3 + y // 5) % 3 == 0 and y > 9 else 0))

    def sleeve(right):
        def z(face, x, y, w, h):
            if y >= 21 or face == "bottom":
                return Z(P, SHADE, 1) if x % 3 else Z(T, MID, 1)
            if outer(face, right) and (y < 4 or y < 11 and (x * 2 + y) % 5 < 2) or y < 3:
                return Z(P, MID - y * 4, 1)
            return creased(y, 11, S) or Z(S)
        return zones(z)

    def leg(face, x, y, w, h):
        if y in (19, 20) and face in SIDES:
            return Z(P, MID, 1)
        return creased(y, 11, S) or Z(S, MID - (18 if (x // 2 + y // 4) % 3 == 0 else 0))

    def guard(face, x, y, w, h):
        if face in SIDES and x in (2, 3) and y > 1:
            return d(S, DARK)
        return slab(T, MID)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += pair(slim, -8, 6.5, -2, 4, 2, 4, guard, 0.6)
    cubes += pair(slim, -8.5, -0.5, -2.5, 4.5, 1.5, 5, slab(P, MID + 6), 0.2)
    return cubes


# ---- 11. torn_vest --------------------------------------------------------------------------------------------------------------

# '#': the vest; 'k' the hand-painted mark across it (three slashes, ours); ' ' torn away
VEST_FRONT = ["####    ########", "#####  #########", "################", "######k####k####", "#####kk###kk##k#", "####kk###kk##kk#", "###kk###kk##kk##",
              "##kk###kk##kk###", "##k###kk##kk####", "#####kk##kk#####", "#### #####k#####", "################", "###############", "#### ##########",
              "### # #### ### #", " ## # ## #  ## #", " #     # #   #  "]


def torn_vest(slim):
    """A plain suit under a sleeveless hooded vest with its hem in rags and three slashes painted across it; wrapped wrists, a
    leather belt and pouches buckled at the ankles."""
    def torso(face, x, y, w, h):
        return seams(face, x, y, w, h)

    def vest(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "top":
            return d(S, LIT) if not (4 <= x < w - 4 and 1 <= y < h - 1) else None
        row = VEST_FRONT[y] if y < len(VEST_FRONT) else ""
        c = row[x] if face == "front" and x < len(row) else VEST_FRONT[y][(x + 5) % 15] if face != "front" and y > 12 and y < len(VEST_FRONT) else "#"
        if y >= len(VEST_FRONT) or c == " ":
            return None
        if c == "k" and face == "front":
            return f(BLACK_CLOTH[2])
        if y > 11 or x == 0:
            return d(S, SHADE)
        return d(S, LIT if y == 0 else MID - (22 if x % 6 == 5 else 0))

    def sleeve(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return Z(F, LEATHER, 1)
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return Z(F, LEATHER, 1)
        return creased(y, 9) or Z(P)

    def hood_down(face, x, y, w, h):
        if face == "top":
            return d(S, DARK) if 2 <= x < w - 2 and 1 <= y < h - 2 else d(S, HI)
        return d(S, LIT if y == 0 else SHADE if y == h - 1 else MID - (16 if x % 4 == 0 else 0))

    def anklet(face, x, y, w, h):
        if face == "front" and w // 2 - 1 <= x <= w // 2 and y in (2, 3):
            return f(STEEL[4 if y == 2 else 2])
        return leather(LEATHER)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += [Cube("body", (-4, 0, -2), (8, 9, 4), vest, 0.6), Cube("body", (-3.5, -1, 0.5), (7, 2.5, 3), hood_down, 0.25),
              belt_cube(leather(LEATHER), 9.5, 1.5, 0.5), buckle_cube(9.5, -3.0, hard(STEEL)),
              Cube("body", (2, 9.5, -3.25), (1.5, 2, 1), pouch), Cube("body", (-5, 9.5, -1), (1, 2, 2), pouch)]
    cubes += pair(slim, -8, 6, -2, 4, 3, 4, wraps(), 0.6)
    cubes += leg_pair(-3.9, 19, -2, 4, 2.5, 4, anklet, 0.6)
    cubes += leg_pair(-4.9, 18.75, -1, 1, 2.5, 2, pouch, 0.1)
    return cubes


# ---- 12. gilt_banded ----------------------------------------------------------------------------------------------------------

def gilt_banded(slim):
    """Red over black, two long chevrons in the trim colour running from the shoulders to the waist before and behind, capped
    shoulders and a gilt line under each knee."""
    def torso(face, x, y, w, h):
        if face in ("front", "back"):
            k = abs(x - 7.5)
            outside = k - (8.3 - y * 0.45)
            if abs(outside) < 0.75 or abs(outside + 3.6) < 0.5:
                return Z(T, MID, 2)
            if outside < 0:
                return Z(P, MID - (20 if k < 1 and y > 9 else 0), 1)
            return Z(S, MID - (22 if y in (14, 19) else 0))
        return Z(S, MID - (24 if x == w // 2 else 0))

    def sleeve(right):
        def z(face, x, y, w, h):
            if outer(face, right) and x in (3, 4) and 4 < y < 18:
                return Z(P, MID, 1)
            if y in (13, 18):
                return Z(P, MID - 10, 1)
            return creased(y, 9, S) or Z(S, MID - (14 if y > 18 else 0))
        return zones(z)

    def leg(face, x, y, w, h):
        if face == "bottom" or y >= 17 + (abs(x - (w - 1) / 2) < 2):
            return Z(P, MID, 1)
        if y >= 15 + (abs(x - (w - 1) / 2) < 2):
            return Z(T, MID, 2)
        if y in (11,):
            return Z(P, MID - 10, 1)
        return Z(S, MID - (22 if x == w // 2 and face != "front" else 0))

    def cap(face, x, y, w, h):
        if face in SIDES and y == h - 1:
            return d(T, MID)
        return d(P, HI if face == "top" else LIT if y == 0 else MID if face != "bottom" else DEEP)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += pair(slim, -8.5, -0.75, -2.5, 4.5, 2.5, 5, cap, 0.2)
    return cubes


# ---- the masks ---------------------------------------------------------------------------------------------------------------

# lenses, texel rows: columns, on the left of the front face as you look at it; mirrored
WIDE = {4: range(1, 3), 5: range(1, 5), 6: range(1, 6), 7: range(1, 7), 8: range(2, 7), 9: range(3, 7), 10: range(5, 7)}
SHARP = {5: range(1, 3), 6: range(1, 5), 7: range(2, 6), 8: range(2, 7), 9: range(4, 7)}
ROUND = {6: range(3, 5), 7: range(2, 6), 8: range(2, 6), 9: range(3, 5)}


def lens_at(shape, x, y):
    def lens(a, b):
        return (15 - a if a > 7 else a) in shape.get(b, ())
    if lens(x, y):
        return "lens"
    if any(lens(x + i, y + j) for i in (-1, 0, 1) for j in (-1, 0, 1)):
        return "rim"
    return None


def lens_texel(shape, x, y, r=LENS):
    top = min(shape)
    return f(r[4] if y <= top + 1 else r[3] if y <= top + 3 else r[2])


def faced(base, shape, rim=BLACK_CLOTH, only=None):
    """base (a zone painter) with lenses in rims over it."""
    cloth_ = zones(base)

    def paint(face, x, y, w, h):
        if face == "front" and (only is None or only(x)):
            got = lens_at(shape, x, y)
            if got == "lens":
                return lens_texel(shape, x, y)
            if got == "rim" and rim is not None:
                return f(rim[1] if y <= min(shape) else rim[0])
        return cloth_(face, x, y, w, h)
    return paint


def lined(ch=T, v=MID, cloth_=P):
    """A whole mask with fine lines running in to the bridge of the nose and rings between them."""
    def z(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            k = abs(x - 7.5)
            if x == 7 or k > 1 and (abs(y - 9 - k * 0.8) < 0.5 or abs(9 - y - k * 0.8) < 0.5) or y == 3 or y == 14:
                return Z(ch, v - (30 if ch == cloth_ else 0), 1 if ch != cloth_ else 0)
        elif face == "top" and (x == 7 or y in (4, 10)) or face in ("left", "right", "back") and (y in (3, 8, 13) or x in (3, 10)):
            return Z(ch, v - (30 if ch == cloth_ else 10), 1 if ch != cloth_ else 0)
        return Z(cloth_, MID + (8 if y < 3 else 0))
    return z


def plain(face, x, y, w, h):
    if face == "bottom":
        return None
    if face in ("top", "back") and x in (7, 8):
        return Z(P, MID - 20)
    if face == "front" and x in (7, 8) and 10 <= y <= 12:
        return Z(P, MID - 14)
    return Z(P, MID + (8 if y < 3 else 0))


def head_shell(paint, grow=MASK_GROW):
    return Cube("head", (-4, -8, -4), (8, 8, 8), paint, grow)


def lined_mask():
    """A whole mask covered in fine lines in the trim colour, pale lenses in black rims."""
    return [head_shell(faced(lined(), SHARP))]


def wide_eyed_mask():
    """A plain whole mask with big pale lenses in heavy black rims."""
    return [head_shell(faced(plain, WIDE))]


def night_mask():
    """A dark whole mask, its goggles pushed up on the brow."""
    def strap(face, x, y, w, h):
        return dyed_band(S, MID - 20)(face, x, y, w, h)

    def cup(face, x, y, w, h):
        if face == "front" and 0 < x < w - 1 and 0 < y < h - 1:
            return f(LENS[1] if x + y > 4 else LENS[2])
        return hard(DARK_STEEL)(face, x, y, w, h)

    tilt = Group("goggles_up", (0, -7, -4.5), (-24, 0, 0))
    return [head_shell(faced(plain, SHARP)), Cube("head", (-4, -7.5, -4), (8, 1, 8), strap, 0.8),
            Cube("head", (-3.5, -8.5, -5.75), (3, 2.5, 1), cup, 0.0, tilt), Cube("head", (0.5, -8.5, -5.75), (3, 2.5, 1), cup, 0.0, tilt)]


def spectacled_mask():
    """A stitched cloth mask in the secondary with round glasses in brass standing a pixel proud of it."""
    def glass(face, x, y, w, h):
        k = abs(x - (w - 1) / 2) + abs(y - (h - 1) / 2)
        if face == "front":
            if k > 4:
                return None
            return f(BRASS[3 if y < h // 2 else 1]) if k > 2.6 else f(LENS[4 if y < h // 2 else 3])
        return f(BRASS[1])

    def bridge(face, x, y, w, h):
        return f(BRASS[2])
    return [head_shell(zones(lined(S, MID, S))), Cube("head", (-3.5, -5.5, -5.6), (3, 3, 1), glass), Cube("head", (0.5, -5.5, -5.6), (3, 3, 1), glass),
            Cube("head", (-0.5, -4.5, -5.25), (1, 0.5, 1), bridge)]


def patched_mask():
    """A torn mask: one lens left, the other eye a steel plate with a light in it, a rag tied round the brow."""
    def z(face, x, y, w, h):
        if face == "front" and (x, y) in ((3, 13), (4, 13), (5, 12), (11, 2), (12, 2), (12, 1)):
            return Z(F, BLACK_CLOTH)
        return lined(P)(face, x, y, w, h)

    def plate(face, x, y, w, h):
        if face == "front":
            k = max(abs(x - 3), abs(y - 3))
            if k == 0 or k == 1 and (x == 3 or y == 3):
                return f(GLOW[4 if k == 0 else 3])
            if k == 1:
                return f(DARK_STEEL[0])
        return hard(DARK_STEEL)(face, x, y, w, h)

    def rag(face, x, y, w, h):
        return dyed_band(S, MID - 14)(face, x, y, w, h)

    def tail(face, x, y, w, h):
        if face in ("front", "back") and y >= h - 1 and x == 0:
            return None
        return d(S, MID - 14 - y * 3)
    tails = Group("rag_tail", (-3, -6.5, 4.8), (22, 0, 14))
    return [head_shell(faced(z, SHARP, only=lambda x: x < 8)), Cube("head", (0.25, -6, -5), (3.5, 3.5, 0.5), plate, 0.1),
            Cube("head", (-4, -7.5, -4), (8, 1.5, 8), rag, 0.75), Cube("head", (-3.5, -7, 4.75), (1.5, 1.5, 0.5), rag, 0.1),
            Cube("head", (-3.5, -6.5, 4.8), (1, 6, 0.5), tail, 0.0, tails), Cube("head", (-2, -6.5, 4.8), (1, 4.5, 0.5), tail, 0.0, tails)]


def vigil_hood():
    """A deep hood over a whole mask: the hood in the primary, the mask in the secondary, a bar down its brow."""
    def mask(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front" and x in (7, 8) and y < 10:
            return Z(P, MID, 1)
        return Z(S, MID - (12 if y > 11 else 0))

    def hood(face, x, y, w, h):
        if face == "bottom":
            return None
        if face == "front":
            # the opening, pointed over the brow
            k = abs(x - (w - 1) / 2)
            edge = 2 + int(k * 0.5)
            if k < 7 and y > edge:
                return None
            if k < 8 and y >= edge - 1:
                return d(P, DARK)
            return d(P, LIT)
        k = x % 5
        v = MID - 28 if k == 0 else MID + 14 if k == 1 else MID
        if face == "top":
            return d(P, LIT if x not in (w // 2, w // 2 - 1) else SHADE)
        return d(P, SHADE if y == h - 1 else v - y)

    def point(face, x, y, w, h):
        return slab(P, MID - 8)(face, x, y, w, h)
    return [head_shell(faced(mask, SHARP, rim=None), MASK_GROW), Cube("head", (-5, -9, -5.5), (10, 9.5, 10.5), hood, 0.1),
            Cube("head", (-2.5, -8.5, 5), (5, 4, 1), point), Cube("head", (-1.5, -7, 6), (3, 3, 0.5), point)]


def framed_mask():
    """A whole mask with a jumper's goggles over it: a steel frame round pale lenses, a webbing strap behind."""
    def glass(face, x, y, w, h):
        if face == "front":
            k = x if x < w // 2 else w - 1 - x
            if 1 <= k < w // 2 - 1 and 1 <= y < h - 1 and not (k > 4 and y > 3):
                return f(LENS[4 if y == 1 else 3 if y < 4 else 2])
        return hard(DARK_STEEL)(face, x, y, w, h)

    def strap(face, x, y, w, h):
        return None if face == "front" else leather(WEBBING)(face, x, y, w, h)
    return [head_shell(zones(lined(P))), Cube("head", (-4, -5.5, -5.1), (8, 3, 0.5), glass, 0.1), Cube("head", (-4, -5, -4), (8, 1.5, 8), strap, 0.75)]


SUITS = {"turncoat": turncoat, "nightwork": nightwork, "mantled": mantled, "road_jacket": road_jacket, "court_doublet": court_doublet,
         "scrap_arm": scrap_arm, "ribbed": ribbed, "pale_vigil": pale_vigil, "jump_rig": jump_rig, "emberline": emberline,
         "torn_vest": torn_vest, "gilt_banded": gilt_banded}
MASKS = {"lined_mask": lined_mask, "wide_eyed_mask": wide_eyed_mask, "night_mask": night_mask, "spectacled_mask": spectacled_mask,
         "patched_mask": patched_mask, "vigil_hood": vigil_hood, "framed_mask": framed_mask}

# the dyes' colours (DyeColor's texture colours), as costume/CostumeSuits has them
DYE = {"white": (249, 255, 254), "orange": (249, 128, 29), "magenta": (199, 78, 189), "light_blue": (58, 179, 218), "yellow": (254, 216, 61),
       "lime": (128, 199, 31), "pink": (243, 139, 170), "gray": (71, 79, 82), "light_gray": (157, 157, 151), "cyan": (22, 156, 156),
       "purple": (137, 50, 184), "blue": (60, 68, 170), "brown": (131, 84, 50), "green": (94, 124, 22), "red": (176, 46, 38), "black": (29, 29, 33)}
READY = [("turncoat", "lined_mask", "black", "gray", "yellow"), ("nightwork", "night_mask", "gray", "black", "black"),
         ("mantled", "wide_eyed_mask", "red", "black", "light_gray"), ("road_jacket", "wide_eyed_mask", "red", "black", "black"),
         ("court_doublet", "spectacled_mask", "blue", "brown", "black"), ("scrap_arm", "patched_mask", "red", "blue", "yellow"),
         ("ribbed", "wide_eyed_mask", "gray", "red", "red"), ("pale_vigil", "vigil_hood", "white", "red", "black"),
         ("jump_rig", "framed_mask", "red", "blue", "green"), ("emberline", "wide_eyed_mask", "red", "black", "light_gray"),
         ("torn_vest", "wide_eyed_mask", "red", "light_blue", "red"), ("gilt_banded", "wide_eyed_mask", "red", "black", "yellow")]
LOOKS = [(s + slim, m, {P: DYE[a], S: DYE[b], T: DYE[c], F: (255, 255, 255)}) for slim in ("", "_slim") for s, m, a, b, c in READY]

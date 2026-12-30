"""Every older cut (tools/gen_costume.py drew them flat on the skin's boxes) redrawn the uniforms' way: the suit's own
boxes painted as layered zones at twice the detail, and what stands off the body (belts, cuffs, plates, skirts, straps)
as its own cubes. Each keeps its idea from the old docstring. Thief is eanncrod's model and art (CC BY 4.0): left alone.

Zones: a painter answers (pass, grey, layer) per texel; core.zones draws the shading from the layers (a band's lit top,
the shade cast under it), so nothing is random. Texel coordinates: a torso's front is 16 x 24, its sides 8 x 24; a
sleeve's front 8 x 24 (6 slim); a leg's 8 x 24.
"""
import math

from .core import *  # noqa: F401,F403


def Z(ch, v=MID, layer=0):
    return (ch, v, layer)


def outer(face, right):
    """The face of an arm or leg turned away from the body."""
    return face == ("right" if right else "left")


def inner(face, right):
    return face == ("left" if right else "right")


def seams(face, x, y, w, h, ch=P, v=MID):
    """Plain cloth with its seams drawn: a side seam on each side face, a centre seam down the back."""
    if face in ("left", "right") and x == w // 2:
        return Z(ch, v - 22)
    if face == "back" and w >= 12 and x == w // 2:
        return Z(ch, v - 18)
    return Z(ch, v)


def creased(y, at, ch=P, v=MID):
    """An elbow's or knee's crease: a fold line with its lit lip below."""
    if y == at:
        return Z(ch, v - 26)
    if y == at + 1:
        return Z(ch, v + 12)
    return None


# shared cubes: (made per cut, so each gets its own UV)

def belt_cube(paint, y=9.5, h=1.5, grow=0.55):
    return Cube("body", (-4, y, -2), (8, h, 4), paint, grow)


def buckle_cube(y=9.5, z=-3.0, paint=None):
    from .uniforms import buckle
    return Cube("body", (-1, y, z), (2, 1.5, 0.5), paint or buckle, 0.05)


def dyed_hard(ch):
    return hard(None, ch)


def dyed_band(ch, v=MID):
    """A dyed strap or cuff: lit top, dark lower edge, a stitch line in from each edge."""
    def paint(face, x, y, w, h):
        if face == "top":
            return d(ch, v + 16)
        if face == "bottom":
            return d(ch, v - 60)
        if y == 0:
            return d(ch, v + 18)
        if y == h - 1:
            return d(ch, v - 34)
        if h > 3 and y in (1, h - 2) and x % 2 == 0:
            return d(ch, v - 16)
        return d(ch, v)
    return paint


def cuffs(slim, paint, y, h=1.5, grow=0.6):
    return [arm(slim, r, -8, y, -2, 4, h, 4, paint, grow) for r in (True, False)]


def leg_pair(x0, y, z, w, h, dd, paint, grow=0.0):
    """A cube on each leg, authored on the right leg's own x (-3.9 outside .. 0.1 inside); mirrored for the left."""
    out = []
    for right in (True, False):
        leg = "right_leg" if right else "left_leg"
        x = x0 if right else -(x0 + w)
        out.append(Cube(leg, (x, y, z), (w, h, dd), paint, grow))
    return out


def boots(paint, y=18.5, h=5.5, grow=0.5):
    return leg_pair(-3.9, y, -2, 4, h, 4, paint, grow)


def leather_boot(r=LEATHER):
    def paint(face, x, y, w, h):
        if face == "bottom":
            return f(DARK_LEATHER[0])
        if face == "top":
            return f(r[3])
        if y >= h - 2:
            return f(DARK_LEATHER[0] if y == h - 1 else DARK_LEATHER[1])
        if y == 0:
            return f(r[4])
        if y == 1:
            return f(r[1])
        if face == "front" and y in (h // 2, h // 2 + 1) and x in (2, w - 3):
            return f(r[1])  # the crease over the instep
        return f(r[2] if x % 5 else r[1])
    return paint


def dyed_boot(ch, v=MID - 30):
    def paint(face, x, y, w, h):
        if face == "bottom":
            return f(BLACK_CLOTH[0])
        if face == "top":
            return d(ch, v + 10)
        if y >= h - 2:
            return f(BLACK_CLOTH[0] if y == h - 1 else BLACK_CLOTH[1])
        if y == 0:
            return d(ch, v + 26)
        if y == 1:
            return d(ch, v - 30)
        return d(ch, v)
    return paint


def panel(ch, hem_ch=None, lining=S, folds=5, split=None, shaped=None):
    """A hanging skirt or tail: cloth with deliberate folds, a hem band, a lining seen from behind. shaped(x, w) answers
    how many rows a column loses at the bottom (a wavy or torn hem)."""
    hem_ch = hem_ch or ch

    def paint(face, x, y, w, h):
        lost = shaped(x, w) if shaped and face in ("front", "back") else 0
        if face in ("front", "back") and y >= h - lost:
            return None
        if face == "top":
            return d(ch, SHADE)
        if face == "bottom":
            return d(hem_ch, DARK)
        if face == "back":
            return d(lining, MID - 24 if x % folds else SHADE - 14)
        if face in ("left", "right"):
            return d(hem_ch, SHADE)
        if split is not None and x in (split - 1, split):
            return d(ch, SHADE - 10 if x == split - 1 else MID + 8)
        if y >= h - 2 - lost:
            return d(hem_ch, MID if y == h - 2 - lost else SHADE)
        k = x % folds
        v = MID - 28 if k == 0 else MID + 14 if k == 1 else MID - (8 if y > h * 2 // 3 else 0)
        return d(ch, v)
    return paint


def back_panel(front_paint, lining=S):
    """The back of a skirt: its outside faces backwards."""
    def paint(face, x, y, w, h):
        if face == "front":
            return d(lining, MID - 24 if x % 5 else SHADE - 14)
        if face == "back":
            return front_paint("front", x, y, w, h)
        return front_paint(face, x, y, w, h)
    return paint


def skirt(front, back, top=11, length=10, flare=4, gap=2.75, split_front=True):
    """Tails front and back that swing with the legs (Worn: tail_front / tail_back), hung from the waist."""
    tf = Group("tail_front", (0, top, -gap), (-flare, 0, 0))
    tb = Group("tail_back", (0, top, gap), (flare, 0, 0))
    z0, z1 = -gap - 0.25, gap - 0.25
    if split_front:
        out = [Cube("body", (-4.5, top, z0), (4, length, 0.5), front, group=tf),
               Cube("body", (0.5, top, z0), (4, length, 0.5), front, group=tf)]
    else:
        out = [Cube("body", (-4.5, top, z0), (9, length, 0.5), front, group=tf)]
    out.append(Cube("body", (-4.5, top, z1), (9, length + 1, 0.5), back, group=tb))
    return out


# ---- the plain cuts -------------------------------------------------------------------------------------------------

def bodysuit(slim):
    """A clean bodysuit: gloves, boots, a belt and stripes down the sides in the secondary colour."""
    def torso(face, x, y, w, h):
        if face in ("left", "right") and 2 <= x <= 5:
            return Z(S, MID - 10, 1) if 2 < x < 5 else Z(S, MID - 30, 1)
        if face == "front" and y < 8 and abs(x - 7.5) < 8 - y and abs(x - 7.5) > 5 - y:
            return Z(S, MID, 1)  # the chevron at the collar
        return seams(face, x, y, w, h)

    def sleeve(right):
        def z(face, x, y, w, h):
            if y >= 18 or face == "bottom":
                return Z(S, MID - 16, 1)
            if outer(face, right) and x in (w // 2 - 1, w // 2):
                return Z(S, MID - 10, 1)
            return creased(y, 9) or Z(P)
        return zones(z)

    def leg(face, x, y, w, h):
        if y >= 16 or face == "bottom":
            return Z(S, MID - 20, 1)
        if face in ("left", "right") and x in (3, 4) and y < 16:
            return Z(S, MID - 10, 1)
        return creased(y, 9) or Z(P)

    cubes = base_suit(slim, zones(torso), sleeve(True), zones(leg), sleeve(False))
    cubes += [belt_cube(dyed_band(S, MID - 20), 9.5, 1.5, 0.5), buckle_cube(9.5, -2.95)]
    cubes += cuffs(slim, dyed_band(S, MID - 4), 8.5, 1.0, 0.6)
    cubes += boots(dyed_band(S, MID - 8), 17.5, 1.0, 0.7)
    return cubes


def armoured(slim):
    """Plated: a chest plate, pauldrons, bracers, knee guards and greaves in the secondary over a primary undersuit."""
    def under(face, x, y, w, h):
        return quilt(P, base=MID - 14, every=4)(face, x, y, w, h)

    def plate_front(face, x, y, w, h):
        if face == "front" and x in (w // 2 - 1, w // 2):
            return d(S, LIT if x == w // 2 - 1 else DARK)  # the ridge
        if face == "front" and y in (h // 2, h // 2 + 1) and 2 < x < w - 3:
            return d(S, SHADE if y == h // 2 else HI)  # the lame's overlap
        if face == "front" and y == 0:
            return d(T, LIT)
        return dyed_hard(S)(face, x, y, w, h)

    def pauldron(face, x, y, w, h):
        if face in SIDES and y in (h // 2,):
            return d(S, DARK)
        if face in SIDES and y == h - 1:
            return d(T, MID)
        return dyed_hard(S)(face, x, y, w, h)

    def banded(face, x, y, w, h):
        if face in SIDES and y % 4 == 3:
            return d(S, DARK)
        if face in SIDES and y == 0:
            return d(T, LIT)
        return dyed_hard(S)(face, x, y, w, h)

    cubes = base_suit(slim, under, under, under)
    cubes += [Cube("body", (-3.5, 0.5, -3.1), (7, 7.5, 1), plate_front),
              Cube("body", (-3.5, 0.5, 2.1), (7, 7.5, 1), dyed_hard(S)),
              belt_cube(dyed_band(T, MID - 30), 9.5, 1.5, 0.55), buckle_cube(9.5, -3.0)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8.5, -1.5, -2.5, 5, 3.5, 5, pauldron, 0.25))
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 4.5, 4, banded, 0.6))
    cubes += leg_pair(-3.4, 16, -2.9, 3, 2.5, 0.5, dyed_hard(S), 0.05)
    cubes += boots(banded, 18.5, 5.5, 0.5)
    return cubes


def robes(slim):
    """Long robes: bell sleeves, an ankle-length skirt, a sash with hanging ends, a deep hem."""
    def torso(face, x, y, w, h):
        if 14 <= y <= 17:
            return Z(S, MID - 6, 1)  # the sash
        if face == "front" and x in (7, 8) and y < 14:
            return Z(S, MID - 20, 1)  # the opening's facing
        if face == "front" and y < 14 and (x + y) % 6 == 0 and x not in (6, 9):
            return Z(P, MID - 22)  # the gathers under the sash
        return seams(face, x, y, w, h)

    def sleeve(face, x, y, w, h):
        return creased(y, 9) or Z(P)

    def bell(face, x, y, w, h):
        # the bell of the sleeve, widening over the forearm: outside primary, a deep secondary hem
        if face == "top":
            return d(P, SHADE)
        if face == "bottom":
            return d(S, DARK)
        if y >= h - 3:
            return d(S, MID if y == h - 3 else SHADE)
        k = x % 4
        return d(P, MID - 26 if k == 0 else MID + 12 if k == 1 else MID)

    def leg(face, x, y, w, h):
        return Z(P, MID - 12)

    def sash_end(face, x, y, w, h):
        if face in SIDES and y >= h - 2:
            return d(S, SHADE)  # the fringe
        if face in SIDES and y >= h - 3 and x % 2:
            return None
        return dyed_band(S)(face, x, y, w, h)

    def side(face, x, y, w, h):
        if face in ("left", "right"):
            return panel(P, S)("front", x, y, w, h)
        return d(S, MID - 10)

    front = panel(P, S, split=None)
    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += skirt(front, back_panel(front), 11, 12, 3, 2.75)
    cubes += [Cube("body", (1, 11, -3.1), (1.5, 6, 0.5), sash_end), Cube("body", (2.5, 11, -3.05), (1, 4.5, 0.5), sash_end)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8.75, 6.5, -2.75, 5.5, 5.5, 5.5, bell, 0.0))
        sx = -4.75 if right else 4.25
        cubes.append(Cube("right_leg" if right else "left_leg", (sx, 11, -2), (0.5, 12, 4), side))
    return cubes


def coat(slim):
    """A long coat over a secondary shirt and trousers: lapels, a collar stand, knee-length tails, cuffs, leather boots."""
    def torso(face, x, y, w, h):
        if face == "front":
            if 5 <= x <= 10 and y < 18:
                l, r = 5 + max(0, (y - 10) // 3), 10 - max(0, (y - 10) // 3)
                if x == l or x == r:
                    return Z(P, MID + 6, 2)  # the lapel's edge
                if l < x < r:
                    if x in (7, 8):
                        return Z(S, MID - 30 if y % 4 else MID - 60, 1)  # the shirt's buttons
                    return Z(S, MID - 10, 1)
            if y in (17, 18) and x in (3, 12):
                return Z(F, BRASS, 3)  # the coat's buttons at the waist
        if face == "back" and y >= 16 and x in (7, 8):
            return Z(P, MID - 30)  # the vent
        return seams(face, x, y, w, h)

    def sleeve(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return None  # bare hands
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if face in ("left", "right") and x == w // 2:
            return Z(S, MID - 50)
        return creased(y, 10, S, MID - 20) or Z(S, MID - 20)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(P, LIT) if not (2 <= x < w - 2 and 2 <= y < h - 2) else None
        if face == "front" and 6 <= x < w - 6:
            return None  # open at the throat
        return d(P, LIT if y == 0 else MID if y < h - 1 else SHADE)

    def cuff(face, x, y, w, h):
        if face in SIDES and y == 0:
            return d(S, LIT)
        if face == "front" and y == h // 2 and x in (2, 3):
            return f(BRASS[3])
        return dyed_band(P, MID - 12)(face, x, y, w, h)

    front = panel(P, P, lining=S)
    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += [Cube("body", (-4.5, -1, -2.5), (9, 1.5, 5), collar, 0.15),
              belt_cube(leather(), 9.5, 1.0, 0.5)]
    cubes += skirt(front, back_panel(front), 10.5, 8, 3, 2.75)
    cubes += cuffs(slim, cuff, 8.5, 1.5, 0.6)
    cubes += boots(leather_boot(), 18, 6, 0.5)
    return cubes


# the long coat's skirts: this many strips, each this tall (pixels), from the waist to just off the ground
COAT_STRIPS, COAT_STRIP, COAT_TOP = 5, 2.5, 10.5


def strip_of(paint, i, count):
    """One strip of a taller cloth: the whole cloth's paint, read at this strip's rows. The cut edges between strips are
    the cloth's own middle (seen only in the bend), so the shaded top and hem stay at the ends."""
    def at(face, x, y, w, h):
        if face == "top" and i > 0 or face == "bottom" and i < count - 1:
            return d(P, SHADE)
        return paint(face, x, y if face in ("top", "bottom") else y + i * h, w, h if face in ("top", "bottom") else h * count)
    return at


def coat_skirts():
    """The long coat's skirts, open in front: one tail behind and one over each thigh, each a chain of strips bent as cloth
    in the game (client LongCoatCloth), with the coat's side seam open between them."""
    H = COAT_STRIPS * COAT_STRIP
    out = []

    def cloth_front(edge):
        """A front skirt seen from outside; edge: which side its open edge is on (a facing, turned back at the hem)."""
        def paint(face, x, y, w, h):
            if face == "back":
                return d(S, MID - 30 if x % 5 else SHADE - 20)
            if face != "front":
                return d(P, SHADE if face != "top" else LIT)
            k = (w - 1 - x) if edge else x
            if k == 0:
                return d(P, LIT)
            if k == 1:
                return d(P, SHADE)
            if y >= h - 2:
                return d(P, MID - 8 if y == h - 2 else DARK)
            return d(P, MID - 26 if k == 4 else MID + 10 if k == 5 else MID)
        return paint

    def cloth_back(face, x, y, w, h):
        if face == "front":
            return d(S, MID - 30 if x % 5 else SHADE - 20)
        if face != "back":
            return d(P, SHADE if face != "top" else LIT)
        mid = w // 2
        if x in (mid - 1, mid) and y >= 6:
            return d(P, DARK if x == mid - 1 else LIT)  # the vent
        if y >= h - 2:
            return d(P, MID - 8 if y == h - 2 else DARK)
        k = abs(x - mid) % 5
        return d(P, MID - 26 if k == 3 else MID + 10 if k == 4 else MID)

    def side(right):
        def paint(face, x, y, w, h):
            if face in ("left", "right") and not outer(face, right):
                return d(S, MID - 40)
            if y >= h - 2 and face in SIDES:
                return d(P, MID - 14 if y == h - 2 else DARK)
            return d(P, MID - 12)
        return paint

    def chain(name, pivot, rot, cubes):
        """cubes(group, y, i): the strip's cubes with their top at y, hung from group."""
        above = None
        for i in range(COAT_STRIPS):
            y = pivot[1] + i * COAT_STRIP
            above = Group(name if i == 0 else "next", (pivot[0], y, pivot[2]), rot if i == 0 else (0, 0, 0), above)
            out.extend(cubes(above, y, i))

    n = COAT_STRIPS
    assert COAT_TOP + H <= 23.5

    def back(g, y, i):
        wing = [Cube("body", (x, y, 0.25), (0.5, COAT_STRIP, 2.5), strip_of(side(right), i, n), group=g)
                for right, x in ((True, -4.85), (False, 4.35))]
        return [Cube("body", (-4.5, y, 2.5), (9, COAT_STRIP, 0.5), strip_of(cloth_back, i, n), 0.05, group=g)] + wing

    chain("coat_back", (0, COAT_TOP, 2.75), (4, 0, 0), back)
    for right in (True, False):
        def front(g, y, i, right=right):
            x = -4.5 if right else 1.0
            return [Cube("body", (x, y, -3.0), (3.5, COAT_STRIP, 0.5), strip_of(cloth_front(right), i, n), 0.05, group=g),
                    Cube("body", (-4.85 if right else 4.35, y, -2.5), (0.5, COAT_STRIP, 2.5), strip_of(side(right), i, n), group=g)]
        chain("coat_right" if right else "coat_left", (-4.0 if right else 4.0, COAT_TOP, -2.75),
              (-4, 0, 2 if right else -2), front)
    return out


def long_coat(slim):
    """A long coat worn open over a secondary shirt and trousers: broad lapels, a tall collar, deep turned-back cuffs, tall
    boots, and skirts to the ankle that hang and swing as cloth."""
    def torso(face, x, y, w, h):
        if face == "front":
            if x in (7, 8) and y > 1:
                return Z(S, MID - 34 if y % 4 else MID - 64, 1)  # the shirt's buttons
            if y >= 19:
                return Z(F, DARK_LEATHER, 2) if x not in (7, 8) else Z(F, BRASS, 3)
        return Z(S, MID - 6)

    def shell(face, x, y, w, h):
        """The coat's body over the shirt: the back and sides whole, the front open down the middle."""
        if face == "front":
            gap = 3 if y < 12 else 4  # half of what shows between the edges
            k = abs(x - (w - 1) / 2) - gap
            if k < 0:
                return None
            if y < 12 and k < 3 and y < 12 - k:
                # the lapel: a lighter turned-back fold with its edge drawn, a notch where the collar meets it
                if k >= 2 or y == 11 - int(k):
                    return Z(P, MID - 30, 1)
                return None if y in (3, 4) and k >= 1 else Z(P, MID + 22, 2)
            if k < 1:
                return Z(P, MID + 16, 1)
            if y in (13, 17) and 1 <= k < 2:
                return Z(T, MID, 3)  # the buttons, undone
            return Z(P, MID)
        return seams(face, x, y, w, h)

    def sleeve(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return None  # bare hands
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if face in ("left", "right") and x == w // 2:
            return Z(S, MID - 76)
        return creased(y, 10, S, MID - 46) or Z(S, MID - 46)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(P, LIT) if not (2 <= x < w - 2 and 2 <= y < h - 2) else None
        if face == "front" and 5 <= x < w - 5:
            return None  # open at the throat
        if face == "bottom":
            return None
        return d(P, HI if y == 0 else MID + 12 if y < h - 1 else SHADE)

    def cuff(face, x, y, w, h):
        if face in SIDES and y == 0:
            return d(P, HI)
        if face in SIDES and y == h - 1:
            return d(P, DARK)
        if face in ("left", "right") and y == h // 2 and x == w // 2:
            return d(T, LIT)
        return dyed_band(P, MID + 8)(face, x, y, w, h)

    def cap(face, x, y, w, h):
        """The shoulder: the coat's own cloth, a seam round it."""
        if face in SIDES and y == h - 1:
            return d(P, SHADE)
        return cloth(P, MID + 6, hem=False)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    cubes += [Cube("body", (-4, 0, -2), (8, 11, 4), zones(shell), 0.6),
              Cube("body", (-4.5, -1.5, -2.5), (9, 2, 5), collar, 0.25)]
    cubes += coat_skirts()
    for right in (True, False):
        cubes.append(arm(slim, right, -8.5, -0.5, -2.5, 5, 2.5, 5, cap, 0.1))
    cubes += cuffs(slim, cuff, 7.5, 2.5, 0.75)
    cubes += boots(leather_boot(DARK_LEATHER), 17, 7, 0.5)
    return cubes


TORN = {"right_arm": (16, 18, 15, 17, 16, 19, 17, 15), "left_arm": (17, 15, 16, 18, 15, 17, 19, 16),
        "right_leg": (18, 20, 17, 19, 21, 18, 17, 20), "left_leg": (19, 17, 20, 18, 17, 21, 19, 18)}
# fixed holes (face, x, y) in texels and the patches (face, x0, y0, w, h), drawn where cloth wears through
HOLES = {("front", 3, 7), ("front", 4, 7), ("front", 12, 15), ("back", 5, 4), ("back", 11, 18), ("back", 12, 18)}
PATCHES = [("front", 9, 3, 4, 4), ("back", 2, 12, 5, 4), ("left", 1, 8, 4, 4)]


def ragged(slim):
    """Worn-out rags: torn sleeves and trouser legs, holes and patches, rag strips at the hems, a rope belt, wrapped feet."""
    def patched(face, x, y, w, h):
        for pf, px, py, pw, ph in PATCHES:
            if face == pf and px <= x < px + pw and py <= y < py + ph:
                edge = x in (px, px + pw - 1) or y in (py, py + ph - 1)
                return Z(S, MID - 30 if edge and (x + y) % 2 else MID - 8, 1)  # stitched round
        return None

    def torso(face, x, y, w, h):
        if (face, x, y) in HOLES:
            return None
        if face in ("front", "back") and y >= 21 and (x * 7 + 3) % 5 < 2 + (y - 21):
            return None  # the hem, torn
        return patched(face, x, y, w, h) or seams(face, x, y, w, h, P, MID - 8)

    def limb(part):
        tear = TORN[part]

        def z(face, x, y, w, h):
            if face == "bottom":
                return None
            if face in SIDES and y >= tear[x % 8]:
                return None
            if face in SIDES and y == tear[x % 8] - 1:
                return Z(P, MID - 36)  # the frayed edge
            if (face, x, y) in {("front", 2, 6), ("back", 5, 11)}:
                return None
            return (patched(face, x, y, w, h) if face == "left" else None) or Z(P, MID - 8)
        return zones(z)

    def rope(face, x, y, w, h):
        k = (x + y) % 3
        return f(LINEN[1] if k == 0 else LINEN[3] if k == 1 else LINEN[2])

    def strip(face, x, y, w, h):
        if face in SIDES and y == h - 1 and x % 2:
            return None
        return d(P, MID - 20 if x % 2 else MID - 6)

    def wraps(face, x, y, w, h):
        if face == "top":
            return None
        if face == "bottom":
            return f(DARK_LEATHER[1])
        k = (y + x // 3) % 3
        return f(LINEN[1] if k == 0 else LINEN[2] if k == 1 else LINEN[3])

    cubes = base_suit(slim, zones(torso), limb("right_arm"), limb("right_leg"), limb("left_arm"), limb("left_leg"))
    cubes += [belt_cube(rope, 9.5, 1.0, 0.45),
              Cube("body", (-3.5, 9.75, -3.0), (0.5, 3.5, 0.5), rope),  # the knot's tail
              Cube("body", (-4.5, 11.5, -2.8), (1, 2.5, 0.5), strip), Cube("body", (2.5, 11.5, -2.8), (1.5, 2, 0.5), strip),
              Cube("body", (0, 11.5, 2.3), (2, 3, 0.5), strip)]
    for right in (True, False):
        cubes.append(arm(slim, right, -7.5, 7.5, -2.6, 1, 2, 0.5, strip))
    cubes += leg_pair(-3.9, 20, -2, 4, 4, 4, wraps, 0.5)
    return cubes


def assassin(slim):
    """A fitted robe crossed at the chest with a trimmed lapel, a sash and buckle, leather bracers, a two-layered mantle,
    split coat tails, dark boots. Kept apart from the Order robe: no hood cowl, no skirt panels at the sides, a mantle
    on both shoulders, a buckle on the sash."""
    def torso(face, x, y, w, h):
        if 16 <= y <= 19:
            if face == "front" and 6 <= x <= 9:
                return Z(F, DARK_STEEL, 2)  # the buckle
            return Z(S, MID, 1)
        if face == "front" and y < 16:
            l, r = 2 + y // 2, 13 - y // 2
            if x in (l, r):
                return Z(S, LIT - 10, 2)  # the lapel's trim
            if l < x < r:
                return Z(P, MID - 48, 0)  # the shirt under the robe, shaded
        if face == "back" and y < 16 and x == 7:
            return Z(P, MID - 30)
        return Z(P)

    def sleeve(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return None  # bare hands
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if y >= 18 or face == "bottom":
            return Z(F, DARK_LEATHER, 1)  # boots
        if y in (16, 17):
            return Z(S, MID - 10, 2)  # their cuffs
        return creased(y, 10) or Z(P, MID - 10)

    def tail(split_at):
        def paint(face, x, y, w, h):
            if face in ("front", "back") and x in (w // 2 - 1, w // 2) and y >= split_at:
                return None
            if face in ("top", "bottom"):
                return d(P, SHADE)
            if y <= 1:
                return d(S, MID)
            if y >= h - 3:
                return d(S, MID if y == h - 3 else SHADE)
            if face in ("front", "back") and x in (w // 2 - 2, w // 2 + 1) and y >= split_at:
                return d(P, SHADE)
            k = x % 5
            return d(P, MID - 24 if k == 0 else MID + 10 if k == 1 else MID)
        return paint

    def mantle(face, x, y, w, h):
        if face == "top":
            return d(P, LIT)
        if face == "bottom":
            return d(S, DARK)
        if y == h - 1:
            return d(S, MID)
        return d(P, LIT if y == 0 else MID if x % 4 else SHADE)

    def under(face, x, y, w, h):
        if face == "top":
            return d(S, MID)
        if face == "bottom":
            return d(S, DARK)
        return d(S, SHADE if y == h - 1 else MID - 10)

    def bracer(face, x, y, w, h):
        if face in SIDES and y in (1, h - 2):
            return f(DARK_STEEL[3] if y == 1 else DARK_STEEL[1])
        return leather(DARK_LEATHER, stitch=False)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(leg))
    tf = Group("tail_front", (0, 9, -2.85), (0, 0, 0))
    tb = Group("tail_back", (0, 9, 2.85), (0, 0, 0))
    cubes += [Cube("body", (-4, 9, -3.15), (8, 11, 0.5), tail(2), group=tf),
              Cube("body", (-4, 9, 2.6), (8, 11, 0.5), back_panel(tail(6)), group=tb)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 5, 2.5, 5, mantle, 0.25))
        cubes.append(arm(slim, right, -8.5, 1, -2.5, 5, 1.5, 5, under, 0.3))
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 4, 4, bracer, 0.55))
    return cubes


def striped(slim):
    """Pattern cut: a bodysuit with bold secondary stripes down the sides and arms."""
    def torso(face, x, y, w, h):
        if face in ("left", "right") or (face in ("front", "back") and x in (0, 1, w - 2, w - 1)):
            return Z(S, MID, 1 if face in ("front", "back") else 0)
        return seams(face, x, y, w, h)

    def limb(face, x, y, w, h):
        if face in SIDES and x % 8 in (2, 3):
            return Z(S, MID, 1)
        return Z(P)

    return base_suit(slim, zones(torso), zones(limb), zones(limb)) + [belt_cube(dyed_band(S), 9.5, 1.0, 0.45)]


def harlequin(slim):
    """Pattern cut: diamonds of the two colours, and a ruff collar."""
    def z(face, x, y, w, h):
        a, b = (x + y) // 8, (x - y + 64) // 8
        on = (a + b) % 2 == 0
        edge = (x + y) % 8 == 0 or (x - y) % 8 == 0
        return Z(S if on else P, (MID - 12 if edge else MID), 0)

    def ruff(face, x, y, w, h):
        if face == "top":
            return d(S, LIT if x % 3 else SHADE)
        if face == "bottom":
            return d(S, DARK)
        if face in SIDES and y == h - 1 and x % 3 == 2:
            return None  # the scalloped edge
        return d(S, (LIT, MID, SHADE)[x % 3])

    return base_suit(slim, zones(z), zones(z), zones(z)) + [Cube("body", (-5, -1, -3), (10, 1.5, 6), ruff, 0.1)]


def scaled(slim):
    """Pattern cut: rows of overlapping scales, the lower edge of each in the secondary; scaled shoulder plates."""
    def z(face, x, y, w, h):
        # fish scales: half circles in staggered rows, each row's rounded lower edges lying over the tops of the row
        # below (so a texel takes the highest scale that reaches it); lit at the crown, the rim in the secondary
        if face in ("top", "bottom"):
            return Z(P, MID + (14 if face == "top" else -50))
        step, period, radius = 3, 6, 3.4
        for r in range((y - 4) // step, y // step + 1):
            top = r * step
            off = period // 2 if r % 2 else 0
            cx = round((x - off - (period - 1) / 2.0) / period) * period + off + (period - 1) / 2.0
            dx, dy = x - cx, y - top
            dist = (dx * dx + dy * dy) ** 0.5
            if dy < 0 or dist > radius:
                continue
            if dist > radius - 0.9 and dy >= 1.5:
                return Z(S, MID - 6)  # the rim, along the scale's lower curve
            return Z(P, MID + 18 - int(dy * 9) - (10 if dx > 1 else 0))
        return Z(P, MID - 30)

    def shoulder(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(S, LIT if face == "top" else DARK)
        row = y // 2
        if y % 2 == 1:
            return d(S, DARK)
        return d(S, LIT if (x + row) % 3 == 0 else MID)

    cubes = base_suit(slim, zones(z), zones(z), zones(z))
    for right in (True, False):
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 5, 3, 5, shoulder, 0.2))
    return cubes


# ---- the power cuts -------------------------------------------------------------------------------------------------

def webbed(slim):
    """Web: a suit webbed all over in the secondary, web gloves, a shooter on each wrist."""
    STRAND = Z(S, MID - 20, 1)

    def web(cx, cy, step=5):
        """A web round (cx, cy): eight spokes, and between them rings drawn as straight chords that sag a little toward
        the middle, as a real web's do (round rings read as a target, a grid of them as plaid)."""
        def z(face, x, y, w, h):
            dx, dy = x - cx + 0.5, y - cy + 0.5
            if abs(dx) < 0.6 or abs(dy) < 0.6 or abs(abs(dx) - abs(dy)) < 0.75:
                return STRAND
            a = math.atan2(dy, dx)
            sector = math.pi / 4
            t = (a % sector) - sector / 2
            # the chord's distance along its spoke, with the sag: a chord dips toward the centre in its middle
            r = math.hypot(dx, dy) * math.cos(t) / math.cos(sector / 2) + 0.9 * math.cos(t * 4)
            if r > 2.5 and abs(r - round(r / step) * step) < 0.5:
                return STRAND
            return Z(P)
        return z

    def sag(x, y, w, span, rise=3.5):
        """Strands down a limb at its edges and middle, and between them arcs that sag (a catenary's shape)."""
        anchors = [0, w // 2, w - 1]
        if x in anchors:
            return True
        lo = max(a for a in anchors if a <= x)
        hi = min(a for a in anchors if a >= x)
        u = (x - lo) / max(1, hi - lo) * 2 - 1
        dip = rise * (1 - u * u)
        return abs((y - dip) % span) < 0.75

    def torso(face, x, y, w, h):
        if face in ("front", "back"):
            return web(w / 2, 8)(face, x, y, w, h)
        if face in ("left", "right") and sag(x, y, w, 7):
            return STRAND
        return Z(P)

    def limb(face, x, y, w, h):
        if face in SIDES and sag(x, y + (3 if face in ("left", "right") else 0), w, 7):
            return STRAND
        return Z(P)

    def sleeve(face, x, y, w, h):
        if y >= 18 or face == "bottom":
            if face == "front" and x == w // 2:
                return Z(P, MID - 30, 2)  # a strand over the glove's back
            return Z(S, MID - 20, 1)
        return limb(face, x, y, w, h)

    def shooter(face, x, y, w, h):
        if face == "front" and y == h // 2 and x in (1, 2):
            return f(STEEL[4])  # the nozzle
        return hard(DARK_STEEL)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(sleeve), zones(limb))
    for right in (True, False):
        cubes.append(arm(slim, right, -7, 8.5, -2.85, 2, 1.5, 0.5, shooter))
    return cubes


def windswept(slim):
    """Wind: gusts swept back across the suit, wrapped forearms, a sash whose long tails stream behind."""
    def gust(face, x, y, w, h):
        if face in SIDES and (x + y) % 12 in (0, 1) and (y // 6) % 2 == 0:
            return Z(S, MID - 6 if (x + y) % 12 == 0 else MID - 26, 1)
        return None

    def torso(face, x, y, w, h):
        if 17 <= y <= 19:
            return Z(S, MID, 1)  # the sash
        return gust(face, x, y, w, h) or seams(face, x, y, w, h)

    def limb(face, x, y, w, h):
        return gust(face, x, y, w, h) or Z(P)

    def wraps(face, x, y, w, h):
        if face == "top":
            return d(S, MID)
        if face == "bottom":
            return d(S, DARK)
        k = (y + x // 2) % 3
        return d(S, LIT if k == 0 else SHADE if k == 2 else MID)

    def tails(face, x, y, w, h):
        if face in ("front", "back") and y >= h - 2 and x % 2:
            return None
        return d(S, MID - (y * 30 // max(1, h)) if face != "front" else SHADE)

    cubes = base_suit(slim, zones(torso), zones(limb), zones(limb))
    tb = Group("tail_back", (0, 9.5, 2.75), (12, 0, 0))
    cubes += [Cube("body", (-3, 9.5, 2.6), (1.5, 10, 0.5), tails, group=tb),
              Cube("body", (-1, 9.5, 2.6), (1.5, 12, 0.5), tails, group=tb)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 4.5, 4, wraps, 0.55))
    cubes += boots(wraps, 19, 5, 0.5)
    return cubes


def dense(slim):
    """Gravity: heavy plates over a dark undersuit; a thick chest plate with a raised core ringed in the primary;
    big pauldrons, gauntlets and boots."""
    def under(face, x, y, w, h):
        if y % 8 == 7:
            return Z(P, MID - 120)
        return Z(P, MID - 100)

    def heavy(face, x, y, w, h):
        if face in SIDES and y % 5 == 4:
            return d(S, DEEP - 20)  # the seam between plates, the undersuit showing
        if face in SIDES and y % 5 == 0:
            return d(S, LIT)
        return dyed_hard(S)(face, x, y, w, h)

    def core(face, x, y, w, h):
        if face == "front":
            r = math.hypot(x - w / 2 + 0.5, y - h / 2 + 0.5)
            if r < 1.6:
                return d(S, 20)  # the core: near black
            if r < 2.3:
                return d(P, MID - 20)  # its ring
            return d(P, MID - 70)
        return d(S, DARK)

    cubes = base_suit(slim, zones(under), zones(under), zones(under))
    cubes += [Cube("body", (-4, 0.5, -3.6), (8, 8, 1.5), heavy), Cube("body", (-4, 0.5, 2.1), (8, 8, 1.5), heavy),
              Cube("body", (-1.5, 3, -4.1), (3, 3, 0.5), core), belt_cube(heavy, 9, 2, 0.6)]
    for right in (True, False):
        cubes.append(arm(slim, right, -9, -1.5, -3, 6, 4, 6, heavy, 0.0))
        cubes.append(arm(slim, right, -8, 6, -2, 4, 6, 4, heavy, 0.7))
    cubes += boots(heavy, 17, 7, 0.6)
    return cubes


def clockwork(slim):
    """Chrono: gear-toothed hems, a dial on the chest, a gear on the back, brass fittings."""
    def teeth(face, x, y, w, h, at):
        if face in SIDES and y >= at:
            return Z(S, MID, 1)
        if face in SIDES and y == at - 1 and x % 2 == 0:
            return Z(S, MID, 1)  # the teeth
        return None

    def torso(face, x, y, w, h):
        return teeth(face, x, y, w, h, 21) or seams(face, x, y, w, h)

    def limb(face, x, y, w, h):
        return teeth(face, x, y, w, h, 20) or creased(y, 9) or Z(P)

    def dial(face, x, y, w, h):
        if face != "front":
            return hard(BRASS)(face, x, y, w, h)
        r = math.hypot(x - w / 2 + 0.5, y - h / 2 + 0.5)
        if r > w / 2 - 1:
            return f(BRASS[3] if y < h / 2 else BRASS[1])
        if x == w // 2 and 2 <= y <= h // 2:
            return f(DARK_STEEL[0])  # the long hand
        if y == h // 2 and w // 2 <= x <= w - 3:
            return f(DARK_STEEL[0])  # the short hand
        if r > w / 2 - 2 and (x + y) % 2 == 0:
            return f(DARK_LEATHER[1])  # the hours
        return f(LINEN[3])

    def gear(face, x, y, w, h):
        if face != "back":
            return hard(BRASS)(face, x, y, w, h)
        cx, cy = w / 2 - 0.5, h / 2 - 0.5
        r = math.hypot(x - cx, y - cy)
        a = math.atan2(y - cy, x - cx)
        if r < 1.5:
            return f(DARK_STEEL[1])
        if r < w / 2 - 2:
            if r < 3 or int((a + math.pi) / (math.pi / 3)) % 2 == 0 and r > 3.5:
                return f(BRASS[2])
            return None  # the spokes' gaps
        if r < w / 2 - 0.5:
            return f(BRASS[3])
        if int((a + math.pi) / (math.pi / 6)) % 2 == 0:
            return f(BRASS[1])  # a tooth
        return None

    cubes = base_suit(slim, zones(torso), zones(limb), zones(limb))
    cubes += [Cube("body", (-2, 2, -3.0), (4, 4, 0.5), dial), Cube("body", (-3, 1.5, 2.6), (6, 6, 0.5), gear)]
    cubes += cuffs(slim, hard(BRASS), 9.5, 0.5, 0.6)
    cubes += [belt_cube(hard(BRASS), 10, 0.5, 0.5)]
    return cubes


def bandolier(slim):
    """Arsenal: crossed bandoliers of cartridges, pouches on a belt, bracers, a thigh holster and boots."""
    def body(face, x, y, w, h):
        return seams(face, x, y, w, h, P, MID - 10)

    def limb(face, x, y, w, h):
        return creased(y, 9, P, MID - 10) or Z(P, MID - 10)

    def link(face, x, y, w, h):
        if face == "front" and 0 < x < w - 1 and 0 < y < h - 1:
            return f(BRASS[4] if x == 1 else BRASS[2])  # the cartridge
        return leather(LEATHER, stitch=False)(face, x, y, w, h)

    def holster(face, x, y, w, h):
        if face in SIDES and y in (1, h - 3):
            return f(DARK_LEATHER[0])
        return leather(DARK_LEATHER)(face, x, y, w, h)

    from .uniforms import pouch
    cubes = base_suit(slim, zones(body), zones(limb), zones(limb))
    for i in range(6):
        t = i / 5
        cubes.append(Cube("body", (-3.75 + t * 6.0, 0.5 + t * 7.5, -2.95), (1.5, 1.5, 0.5), link))
        if i not in (2, 3):
            cubes.append(Cube("body", (2.25 - t * 6.0, 0.5 + t * 7.5, -2.9), (1.5, 1.5, 0.5), link))
        cubes.append(Cube("body", (2.25 - t * 6.0, 0.5 + t * 7.5, 2.45), (1.5, 1.5, 0.5), link))
    cubes += [belt_cube(leather(), 9.5, 1.5, 0.55), buckle_cube(9.5, -3.0),
              Cube("body", (-4, 10, -3.5), (1.5, 2, 1), pouch), Cube("body", (2.5, 10, -3.5), (1.5, 2, 1), pouch),
              Cube("body", (-1.5, 10, 2.5), (3, 2, 1), pouch),
              Cube("right_leg", (-4.75, 13, -1.5), (0.5, 4.5, 3), holster)]
    cubes += [arm(slim, r, -8, 7.5, -2, 4, 3, 4, dyed_band(S, MID - 10), 0.6) for r in (True, False)]
    cubes += boots(leather_boot(DARK_LEATHER), 18.5, 5.5, 0.5)
    return cubes


def resonant(slim):
    """Resonance: rings of sound spreading from the chest, waves round the limbs; an emitter disc, arm bands, a raised
    collar."""
    def torso(face, x, y, w, h):
        if face == "front":
            r = int(math.hypot(x - 7.5, y - 8.5) + 0.5)
            if r in (4, 7, 10):
                return Z(S, MID, 1)
        if face == "back":
            r = int(math.hypot(x - 7.5, y - 8.5) + 0.5)
            if r in (5, 9):
                return Z(S, MID, 1)
        if face in ("left", "right") and (y + (0, 1, 1, 0, -1, -1)[x % 6]) % 8 == 0:
            return Z(S, MID, 1)
        return Z(P)

    def limb(face, x, y, w, h):
        if face in SIDES and (y + (0, 1, 1, 0, -1, -1)[x % 6]) % 8 in (0,):
            return Z(S, MID, 1)
        if y >= 22 or face == "bottom":
            return Z(S, MID - 10, 1)
        return Z(P)

    def emitter(face, x, y, w, h):
        if face != "front":
            return d(T, SHADE)
        r = math.hypot(x - w / 2 + 0.5, y - h / 2 + 0.5)
        return d(T, HI if r < 1.2 else LIT if r < 2 else MID if r < 2.6 else SHADE)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(S, LIT) if not (2 <= x < w - 2 and 2 <= y < h - 2) else None
        return dyed_band(S)(face, x, y, w, h)

    cubes = base_suit(slim, zones(torso), zones(limb), zones(limb))
    cubes += [Cube("body", (-1.5, 2.5, -2.9), (3, 3, 0.5), emitter), Cube("body", (-4.5, -1.5, -2.5), (9, 1.5, 5), collar, 0.15)]
    cubes += cuffs(slim, dyed_band(T), 3, 1.0, 0.55)
    return cubes


def tidal(slim):
    """Darktide: waves across a suit that darkens towards the feet, wave-hemmed tails, fins at the shoulders."""
    WAVE = (0, 1, 2, 2, 1, 0, -1, -2, -2, -1)

    def depth(y, leg):
        return -(y * 3) - (60 if leg else 0)

    def make(leg):
        def z(face, x, y, w, h):
            dv = depth(y, leg) if face in SIDES else 0
            if face in SIDES and (y + WAVE[x % 10]) % 10 == 0:
                return Z(S, MID + dv, 1)
            if leg and face in SIDES and y >= 14:
                return Z(S, MID - 40 + dv // 2, 0)  # deep water below the knee
            return Z(P, MID + dv)
        return z

    def shaped(x, w):
        return (0, 1, 2, 3, 2, 1)[x % 6]

    def fin(face, x, y, w, h):
        if face in ("front", "back") and y > x + 1:
            return None  # swept back
        if face in ("front", "back") and y == x + 1:
            return d(S, DARK)
        return d(S, LIT if y < 2 else MID)

    front = panel(P, S, shaped=shaped)
    cubes = base_suit(slim, zones(make(False)), zones(make(False)), zones(make(True)))
    cubes += skirt(front, back_panel(front), 10, 7, 4, 2.7, split_front=True)
    for right in (True, False):
        cubes.append(arm(slim, right, -9, -1.5, -1.5, 1, 3, 3, fin))
    return cubes


def ash_wraps(slim):
    """Smoke: strips of ash-grey cloth wound round and round, gaps between them on the limbs, ragged ends hanging."""
    def band(face, x, y, w, h, limb):
        k = (y + x // 4) % 6
        if limb and face in SIDES and k == 5 and y >= 6:
            return None  # a gap between the wraps
        strip = (y + x // 4) // 6
        ch = S if strip % 3 == 2 else P
        if k == 0:
            return Z(ch, MID - 34)  # the strip's lower edge, tucked under the next
        return Z(ch, MID - 8 - (y // 6) * 3)

    def torso(face, x, y, w, h):
        return band(face, x, y, w, h, False)

    def limb(face, x, y, w, h):
        if face == "bottom":
            return None
        return band(face, x, y, w, h, True)

    def end(face, x, y, w, h):
        if face in SIDES and y >= h - 2 and (x + y) % 2:
            return None
        return d(P, MID - 20 if x % 2 else MID - 6)

    cubes = base_suit(slim, zones(torso), zones(limb), zones(limb))
    for right in (True, False):
        cubes.append(arm(slim, right, -6, 11.5, -0.5, 1, 2.5, 0.5, end))
    cubes += [Cube("body", (2.5, 10, -2.85), (1, 4, 0.5), end), Cube("body", (-3, 10, 2.4), (1, 3, 0.5), end)]
    cubes += leg_pair(-1, 23, -2.4, 1, 1.5, 0.5, end)
    return cubes


# ---- Z Fighter's gis and suits ----------------------------------------------------------------------------------------

def gi_torso(neck="v", lapel=False, ch=P):
    def z(face, x, y, w, h):
        if 16 <= y <= 18:
            return Z(S, MID, 1)  # the sash
        if face == "front" and y < 16:
            if neck == "v" and y < 11:
                l, r = 3 + y // 2, 12 - y // 2
                if l < x < r:
                    return None  # the V at the neck
                if x in (l, r):
                    return Z(ch, MID - 30, 1)  # the collar
            if lapel and x == min(13, 2 + y):
                return Z(ch, MID - 30, 2)  # the lapel's diagonal
            if lapel and y < 5 and x in (6, 7, 8, 9):
                return None
        return seams(face, x, y, w, h, ch)
    return zones(z)


def gi_leg(face, x, y, w, h):
    if y >= 18 or face == "bottom":
        return Z(S, MID - 30, 1)  # the boots
    if face in ("front", "back") and x == w // 2 and y < 18:
        return Z(P, MID - 24)  # the trousers' fold
    return Z(P)


def knot(face, x, y, w, h):
    return dyed_band(S)(face, x, y, w, h)


def sash_ends(face, x, y, w, h):
    if face in SIDES and y == h - 1 and x % 2:
        return None
    return d(S, MID - 8 if x % 2 else MID + 6)


def gi_extras(slim, wristband=True):
    out = [Cube("body", (1.5, 8, -3.0), (2, 1.5, 0.5), knot), Cube("body", (1.5, 9.5, -3.0), (1, 4, 0.5), sash_ends),
           Cube("body", (2.5, 9.5, -2.95), (1, 3.5, 0.5), sash_ends)]
    if wristband:
        out += cuffs(slim, dyed_band(S), 9.5, 2, 0.55)
    return out


def gi(slim):
    """Z Fighter: a training gi crossed at the chest, a sash knotted at the hip with hanging ends, wristbands, boots;
    bare forearms and hands."""
    def sleeve(face, x, y, w, h):
        if y >= 10 or face == "bottom":
            return None  # bare forearms
        return Z(P)

    return base_suit(slim, gi_torso(), zones(sleeve), zones(gi_leg)) + gi_extras(slim)


def wrap_gi(slim):
    """Z Fighter: a wrap gi, long sleeves with cuffs, the top crossed on a diagonal lapel, a sash with a knot."""
    def sleeve(face, x, y, w, h):
        if y >= 22 or face == "bottom":
            return None
        if y >= 18:
            return Z(S, MID, 1)
        return creased(y, 9) or Z(P)

    def leg(face, x, y, w, h):
        if y in (16, 17):
            return Z(S, MID - 40, 2)  # the ankle ties
        return gi_leg(face, x, y, w, h)

    return base_suit(slim, gi_torso("none", True), zones(sleeve), zones(leg)) + gi_extras(slim, False)


def sleeveless_gi(slim):
    """Z Fighter: a sleeveless gi, bare arms but for the wristbands, a deep V, a sash, loose trousers."""
    def sleeve(face, x, y, w, h):
        if face == "top" or (face in SIDES and y < 4):
            return Z(P, MID - (24 if y == 3 else 0))  # the shoulder, cut away below
        return None

    return base_suit(slim, gi_torso(), zones(sleeve), zones(gi_leg)) + gi_extras(slim)


def weighted_gi(slim):
    """Z Fighter's weighted gi as battle armour (Andy, 2026-11-29: the weighted gi made into battle armour; our own
    shapes): a fitted undersuit in the primary; a hard chest plate over it in the secondary, rounded over
    each side of the chest with a ridge down the middle; shoulder straps and a banded skirt of plates at the waist in the
    trim; long gloves and tall boots in the secondary, the boots' toes capped in the trim."""
    def under(face, x, y, w, h):
        return creased(y, 9) or Z(P, MID - 6)

    def plate(face, x, y, w, h):
        if face == "top":
            return d(S, HI) if not (2 <= x < w - 2 and 2 <= y < h - 2) else None
        if face == "bottom":
            return d(S, DARK)
        if face in ("front", "back"):
            half = w // 2
            if x in (half - 1, half):
                return d(S, SHADE if x == half - 1 else LIT)  # the ridge down the middle
            if face == "front":
                # each side of the chest rounded: lit high toward the middle, shaded under its lower curve
                cx = half // 2 if x < half else half + half // 2
                r = ((x - cx) / (half / 2 + 0.5)) ** 2 + ((y - 4) / 5.0) ** 2
                if 0.8 < r <= 1.2 and y >= 4:
                    return d(S, DARK)  # the curve's shadow
                if r <= 0.85:
                    return d(S, HI if y <= 3 and r < 0.4 else LIT)
            if y == h - 1:
                return d(S, SHADE)
        if face in ("left", "right") and y % 5 == 4:
            return d(S, SHADE)  # the side plates' joins
        return d(S, MID + 10 if y == 0 else MID)

    def bands(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(T, LIT if face == "top" else DARK)
        k = y % 3
        return d(T, LIT if k == 0 else MID if k == 1 else DARK - 10)  # three overlapping plates

    def strap(face, x, y, w, h):
        if face == "top":
            return d(T, LIT)
        if face == "bottom":
            return d(T, DARK)
        return d(T, LIT if y == 0 else MID if y < h - 1 else SHADE)

    def glove(face, x, y, w, h):
        if face == "top":
            return d(S, LIT)
        if face == "bottom":
            return d(S, SHADE)
        if y <= 1:
            return d(S, HI if y == 0 else LIT)  # the turned-back cuff
        if y == 2:
            return d(S, SHADE - 10)
        if face in ("front", "back") and y >= h - 3 and x % 2 == 1:
            return d(S, SHADE)  # the knuckles' seams
        return d(S, MID)

    def boot(face, x, y, w, h):
        if face == "top":
            return d(S, LIT)
        if face == "bottom":
            return d(T, DARK)
        if y <= 1:
            return d(S, HI if y == 0 else LIT)
        if y == 2:
            return d(S, SHADE - 10)
        if y >= h - 3 and (face == "front" or face in ("left", "right") and x <= w // 2):
            return d(T, LIT if y == h - 3 else MID)  # the toe cap
        if y >= h - 1:
            return d(S, SHADE)
        return d(S, MID - (10 if x % 5 == 0 else 0))

    cubes = base_suit(slim, zones(under), zones(under), zones(under))
    cubes += [Cube("body", (-4, 0, -2), (8, 7.5, 4), plate, 0.75),
              Cube("body", (-4, 7.5, -2), (8, 3, 4), bands, 0.6),
              Cube("body", (-4, -1.25, -3), (2, 1, 6), strap, 0.05),
              Cube("body", (2, -1.25, -3), (2, 1, 6), strap, 0.05)]
    cubes += cuffs(slim, glove, 8, 4, 0.6)
    cubes += boots(boot, 18.5, 5.5, 0.55)
    return cubes


def battle_armour(slim):
    """Z Fighter: battle armour (generic, no show's): a deep chest plate with a core showing the undersuit, shoulder
    pads, bracers, thigh guards and greaves in the secondary."""
    def under(face, x, y, w, h):
        return creased(y, 9) or Z(P)

    def chest(face, x, y, w, h):
        if face == "front":
            if 6 <= x <= 9 and 6 <= y <= 9:
                return d(P, MID - 30)  # the core
            if (x in (5, 10) and 5 <= y <= 10) or (y in (5, 10) and 5 <= x <= 10):
                return d(S, DARK)
            if y in (h - 4, h - 3):
                return d(S, SHADE if y == h - 4 else HI)  # the lower lame
        return dyed_hard(S)(face, x, y, w, h)

    def pad(face, x, y, w, h):
        if face in SIDES and y == h - 1:
            return d(S, DARK)
        return dyed_hard(S)(face, x, y, w, h)

    cubes = base_suit(slim, zones(under), zones(under), zones(under))
    cubes += [Cube("body", (-4, 0, -3.5), (8, 9, 1.5), chest), Cube("body", (-4, 0, 2.0), (8, 9, 1.5), dyed_hard(S)),
              belt_cube(dyed_band(S, MID - 30), 9, 1.5, 0.6)]
    for right in (True, False):
        cubes.append(arm(slim, right, -9, -1.5, -2.75, 5.5, 3, 5.5, pad, 0.0))
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 5, 4, pad, 0.6))
    cubes += leg_pair(-3.65, 12.5, -2.9, 3.5, 4.5, 0.5, dyed_hard(S))
    cubes += boots(pad, 18, 6, 0.5)
    return cubes


def padded_suit(slim):
    """Z Fighter: a padded bodysuit, quilted all over, a high collar, thick gloves and boots."""
    def diamonds(ch, base, size=6):
        """Diamond quilting: stitch lines both ways on the diagonal, each puff lit at its upper corner and shaded toward
        its lower one."""
        def paint(face, x, y, w, h):
            if face in ("top", "bottom"):
                return d(ch, base + (16 if face == "top" else -60))
            a, b = (x + y) % size, (x - y) % size
            if a == 0 or b == 0:
                return d(ch, base - 50)  # the stitches
            # where in the puff: 0 at its upper corner, 1 at its lower
            depth = (a + (size - b)) / (2.0 * size)
            if a == 1 or b == size - 1:
                return d(ch, base + 24)  # the lit side of the stitch's crease
            return d(ch, base + 12 - int(depth * 36))
        return paint

    q = diamonds(P, MID)
    qs = diamonds(S, MID - 10, 4)

    def collar(face, x, y, w, h):
        if face == "top":
            return d(S, LIT) if not (2 <= x < w - 2 and 2 <= y < h - 2) else None
        return qs(face, x, y, w, h)

    cubes = base_suit(slim, q, q, q)
    cubes += [Cube("body", (-4.5, -2, -2.5), (9, 2.5, 5), collar, 0.15)]
    cubes += cuffs(slim, qs, 7.5, 4.5, 0.65)
    cubes += boots(qs, 18, 6, 0.6)
    return cubes


def carapace(slim):
    """Xenoform: a segmented shell, ridged and darker between segments, spine ridges down the back, a shoulder shell."""
    SEGMENTS = (0, 6, 11, 15, 19, 22, 24)  # where each plate begins (texels), longer high up, shorter low down

    def z(face, x, y, w, h):
        """Overlapping shell plates: each one's lower edge comes to a point in the middle of the face (a chevron), lit
        along its upper edge, shaded toward its lower one, with a dark gap where it overlaps the next; a ridge runs down
        the middle of the front and back."""
        if face in ("top", "bottom"):
            return Z(P, MID + (16 if face == "top" else -60), 1)
        mid = (w - 1) / 2.0
        point = 4.0 - abs(x - mid) * 8.0 / max(1.0, w)  # how far the chevron dips here
        yy = y - point
        k = 0
        while k + 1 < len(SEGMENTS) and yy >= SEGMENTS[k + 1]:
            k += 1
        top, bottom = SEGMENTS[k], SEGMENTS[min(k + 1, len(SEGMENTS) - 1)]
        into = (yy - top) / max(1.0, bottom - top)
        if bottom - yy < 1.5 and k + 1 < len(SEGMENTS) - 1:
            return Z(S, MID - 80)  # the gap under the plate's edge
        if face in ("front", "back") and abs(x - mid) < 0.6:
            return Z(P, MID + 20 - int(into * 20), 1)  # the ridge
        if into < 0.2:
            return Z(P, MID + 26, 1)
        edge = face in SIDES and (x == 0 or x == w - 1)
        return Z(P, MID + 6 - int(into * 44) - (14 if edge else 0), 1)

    def ridge(face, x, y, w, h):
        if face == "top":
            return d(S, HI)
        if face == "bottom":
            return d(S, DEEP)
        return d(S, LIT if y == 0 else MID if y < h - 1 else DARK)

    def shell(face, x, y, w, h):
        if face in SIDES and y % 3 == 2:
            return d(S, DARK)
        if face == "top":
            return d(P, LIT if x % 4 else MID)
        return d(P, MID - (y % 3) * 10)

    cubes = base_suit(slim, zones(z), zones(z), zones(z))
    for i in range(5):
        cubes.append(Cube("body", (-0.75, 1 + i * 2.25, 2.4), (1.5, 1.5, 1), ridge))
    for right in (True, False):
        cubes.append(arm(slim, right, -8.75, -1.25, -2.75, 5, 3.5, 5.5, shell, 0.15))
    return cubes


SUITS = {"bodysuit": bodysuit, "armoured": armoured, "robes": robes, "coat": coat, "ragged": ragged,
         "webbed": webbed, "windswept": windswept, "dense": dense, "clockwork": clockwork, "bandolier": bandolier,
         "resonant": resonant, "tidal": tidal, "ash_wraps": ash_wraps, "gi": gi, "carapace": carapace,
         "assassin": assassin, "wrap_gi": wrap_gi, "sleeveless_gi": sleeveless_gi, "weighted_gi": weighted_gi,
         "battle_armour": battle_armour, "padded_suit": padded_suit,
         "striped": striped, "harlequin": harlequin, "scaled": scaled, "long_coat": long_coat}

_TINTS = [
    {P: (40, 60, 150), S: (220, 220, 225), T: (214, 160, 50), F: (255, 255, 255)},
    {P: (150, 34, 30), S: (40, 40, 46), T: (232, 196, 70), F: (255, 255, 255)},
    {P: (70, 110, 60), S: (120, 80, 50), T: (200, 200, 200), F: (255, 255, 255)},
]
LOOKS = [(n + slim, None, _TINTS[i % 3]) for i, n in enumerate(SUITS) for slim in ("", "_slim")]
LOOKS += [("long_coat" + slim, "wide_brim", {P: (92, 68, 46), S: (190, 186, 172), T: (222, 178, 52), F: (255, 255, 255)}) for slim in ("", "_slim")]
LOOKS += [("weighted_gi", None, {P: (40, 60, 160), S: (235, 235, 238), T: (222, 178, 52), F: (255, 255, 255)})]

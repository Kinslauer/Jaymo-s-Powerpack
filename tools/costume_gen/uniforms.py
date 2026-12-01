"""The uniforms (Andy, 2026-11-29: "real uniforms with depth and detail"): the Order's field robe and hood, the
vigilante's field uniform and cowl, the man-at-arms and his kettle hat. The reference every other piece follows."""
from .core import *  # noqa: F401,F403


# ---- 1. the Order's field robe (the assassins' guild: Lore.md, "From above") ----------------------------------------
# primary: the robe's wool; secondary: the sash, the lining and the trousers; trim: the robe's edging;
# undyed: the linen shirt, the leather (gloves, belt, bracers, boots), the blade and the brass.

def robe_torso(face, x, y, w, h):
    # w 16, h 24 (texels): crossed lapels over the linen shirt; the sash (secondary) at the waist, its knot in front
    if face == "front" and y < 15:
        l, r = 3 + y // 3, w - 4 - y // 3
        if x in (l, r):
            return d(T, LIT if y < 2 else MID)
        if x in (l - 1, r + 1):
            return d(T, DARK)
        if l < x < r:
            if y < 2:
                return f(LINEN[3])
            return f(LINEN[1] if (x - l) % 3 == 0 else LINEN[2])
    if 15 <= y <= 18:
        if face == "front" and 6 <= x <= 9 and y >= 16:
            return d(S, DARK if x in (6, 9) else SHADE)
        return d(S, LIT if y == 15 else DARK if y == 18 else MID)
    if face == "back" and y < 15 and x in (7, 8):
        return d(P, SHADE if x == 7 else MID + 10)  # the centre seam
    if face in ("left", "right") and y < 15 and x in (3, 4):
        return d(P, SHADE if x == 3 else MID + 10)  # the side seams
    if y >= 19:
        return d(P, MID - 10 if y < 23 else SHADE)
    return cloth(P)(face, x, y, w, h)


def robe_sleeve(face, x, y, w, h):
    # h 24: the sleeve; gathered at the elbow; leather gloves from the wrist
    if y >= 21:
        if face == "bottom":
            return f(DARK_LEATHER[1])
        return f(DARK_LEATHER[3] if y == 21 else DARK_LEATHER[2] if y < 23 else DARK_LEATHER[1])
    if face == "bottom":
        return f(DARK_LEATHER[1])
    if face in SIDES and y in (8, 9):
        return d(P, SHADE if y == 8 else LIT)
    if face in ("front", "back") and x == w // 2 and y < 8:
        return d(P, SHADE + 10)
    return cloth(P)(face, x, y, w, h)


def robe_collar(face, x, y, w, h):
    # the wool turned over at the neck, lined in the secondary, edged in the trim
    if face == "top":
        return d(S, MID) if 2 <= x < w - 2 and 2 <= y < h - 2 else d(T, LIT)
    if face == "bottom":
        return d(P, DEEP)
    if y == h - 1:
        return d(T, MID)
    return d(P, LIT if y == 0 else MID if y < h - 2 else SHADE)


def robe_mantle(face, x, y, w, h):
    if face == "top":
        return d(P, LIT)
    if face == "bottom":
        return d(S, DARK)
    if y >= h - 1:
        return d(T, MID)
    if face in ("front", "back", "left") and x % 4 == 3:
        return d(P, SHADE)
    return d(P, LIT if y == 0 else MID)


def robe_belt(face, x, y, w, h):
    return leather()(face, x, y, w, h)


def buckle(face, x, y, w, h):
    if face in ("front",) and 0 < x < w - 1 and 0 < y < h - 1:
        return f(DARK_LEATHER[1])  # the strap through the frame
    return hard(BRASS)(face, x, y, w, h)


def pouch(face, x, y, w, h):
    # a leather pouch: the flap over the top third, a brass stud on it
    if face == "top":
        return f(LEATHER[3])
    if face == "bottom":
        return f(LEATHER[0])
    flap = max(2, h // 3)
    if y < flap:
        if face == "front" and y == flap - 1 and x in (w // 2 - 1, w // 2):
            return f(BRASS[4])
        return f(LEATHER[3] if y == 0 else LEATHER[2])
    if y == flap:
        return f(LEATHER[0])
    return f(LEATHER[1] if y == h - 1 else LEATHER[2] if x % 3 else LEATHER[1])


def robe_panel(face, x, y, w, h):
    # the coat's skirt: wool with folds, edged in the trim down the sides and along the hem, lined in the secondary
    if face == "top":
        return d(P, SHADE)
    if face == "bottom":
        return d(T, DARK)
    if face == "back" and h > 4:
        return d(S, MID - 20 if x % 5 else SHADE - 10)  # the lining, seen from behind it
    if y >= h - 2:
        return d(T, MID if y == h - 2 else SHADE)
    if face in ("front",) and x in (0, w - 1):
        return d(T, MID)
    if face in ("left", "right"):
        return d(T, SHADE)
    k = x % 5
    return d(P, MID - 28 if k == 0 else MID + 14 if k == 1 else MID - (6 if y > h * 2 // 3 else 0))


def robe_back_panel(face, x, y, w, h):
    # the back of the skirt seen from behind: its outside; its inside (front face) is the lining
    if face == "front":
        return d(S, MID - 20 if x % 5 else SHADE - 10)
    if face == "back":
        return robe_panel("front", x, y, w, h)
    return robe_panel(face, x, y, w, h)


def robe_side_panel(face, x, y, w, h):
    if face in ("left", "right"):
        return robe_panel("front", x, y, w, h)
    if face in ("front", "back"):
        return d(T, MID)
    return robe_panel(face, x, y, w, h)


def half_cape(face, x, y, w, h):
    # a half cape off the left shoulder: wool outside (back), lining inside, trimmed hem
    if face in ("top", "bottom"):
        return d(P, SHADE)
    if y >= h - 2 or (face in ("back", "front") and x in (0, w - 1)):
        return d(T, MID if y < h - 1 else SHADE)
    if face == "front":
        return d(S, MID - 20)
    k = x % 4
    return d(P, MID - 26 if k == 0 else MID + 12 if k == 1 else MID - (y * 20 // h))


def robe_bracer(face, x, y, w, h):
    # leather, laced up the outside, a steel band top and bottom
    if face in SIDES and y in (1, h - 2):
        return f(STEEL[3] if y == 1 else STEEL[1])
    if face in SIDES and y in (0, h - 1):
        return f(DARK_LEATHER[1])
    if face == ("right" if True else "left") and x == w // 2 and y % 2 == 0:
        return f(LINEN[2])  # the lacing
    return leather(DARK_LEATHER, stitch=False)(face, x, y, w, h)


def robe_bracer_left(face, x, y, w, h):
    if face == "left" and x == w // 2 and y % 2 == 0 and 1 < y < h - 2:
        return f(LINEN[2])
    if face == "right" and x == w // 2 and y % 2 == 0:
        return f(DARK_LEATHER[2])
    return robe_bracer(face, x, y, w, h)


def blade(face, x, y, w, h):
    # the hidden blade's housing under the forearm: a steel rail, its tip just showing at the wrist
    if face == "front" and y >= h - 2:
        return f(STEEL[4])
    return hard(DARK_STEEL)(face, x, y, w, h)


def robe_trouser(face, x, y, w, h):
    return over(cloth(S, base=MID - 34, folds=0), )(face, x, y, w, h)


def robe_boot(face, x, y, w, h):
    # tall boots: a turned-down cuff, two straps with brass buckles, a dark sole
    if face == "bottom":
        return f(DARK_LEATHER[0])
    if face == "top":
        return f(LEATHER[3])
    if y >= h - 2:
        return f(DARK_LEATHER[0] if y == h - 1 else DARK_LEATHER[1])
    if y in (3, 4) or y in (7, 8):
        if face == "front" and x in (w // 2 - 1, w // 2) and y in (3, 7):
            return f(BRASS[4])
        return f(DARK_LEATHER[1] if y in (4, 8) else DARK_LEATHER[2])
    if face == "front" and x in (0, w - 1):
        return f(LEATHER[1])
    return f(LEATHER[3] if y == 0 else LEATHER[2])


def robe_cuff(face, x, y, w, h):
    if face == "top":
        return f(LEATHER[1])
    if face == "bottom":
        return f(LEATHER[0])
    return f(LEATHER[4] if y == 0 else LEATHER[3] if y < h - 1 else LEATHER[1])


def order_robe(slim):
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), robe_torso, SUIT_GROW, base="body"), bust(robe_torso),
             Cube("body", (-4.5, -0.5, -2.5), (9, 2, 5), robe_collar, 0.0),
             Cube("body", (-4, 9.5, -2), (8, 1.5, 4), robe_belt, 0.55),
             Cube("body", (-1, 9.5, -3.0), (2, 1.5, 0.5), buckle, 0.05),
             Cube("body", (-5.5, 10, -1.5), (1, 2, 3), pouch),
             Cube("body", (4.5, 10, -1.5), (1, 2, 3), pouch),
             Cube("body", (-1.5, 10, 2.5), (3, 2, 1), pouch)]
    tf = Group("tail_front", (0, 11, -2.75), (-4, 0, 0))
    tb = Group("tail_back", (0, 11, 2.75), (4, 0, 0))
    cubes += [Cube("body", (-4.5, 11, -3.0), (4, 10, 0.5), robe_panel, group=tf),
              Cube("body", (0.5, 11, -3.0), (4, 10, 0.5), robe_panel, group=tf),
              Cube("body", (-4.5, 11, 2.5), (9, 11, 0.5), robe_back_panel, group=tb)]
    cape = Group("half_cape", (2.5, -0.5, 2.75), (6, 0, 0))
    cubes.append(Cube("body", (0, -0.5, 2.5), (5, 13, 0.5), half_cape, group=cape))
    for right in (True, False):
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, robe_sleeve, SUIT_GROW, base=True))
        cubes.append(arm(slim, right, -8.5, -0.5, -2.5, 5, 2.5, 5, robe_mantle, 0.3))
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 4, 4, robe_bracer if right else robe_bracer_left, 0.6))
    # the blade's housing under the left forearm, on the bracer's front
    cubes.append(arm(slim, False, -7, 7, -3.1, 2, 3.5, 0.5, blade))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), robe_trouser, SUIT_GROW, base=leg),
                  Cube(leg, (x, 18.5, -2), (4, 5.5, 4), robe_boot, 0.5),
                  Cube(leg, (x, 17.5, -2), (4, 1.5, 4), robe_cuff, 0.75)]
        # the skirt's side panels hang beside each hip and go with the leg
        sx = -4.75 if right else 4.25
        cubes.append(Cube(leg, (sx, 11, -2), (0.5, 9, 4), robe_side_panel))
    return cubes


def order_hood():
    """A deep hood with a stiffened peak over the brow; the cowl falls onto the shoulders."""
    def shell(face, x, y, w, h):
        # 16 x 16 texels a face: the face's opening in front (the face shows), edged in the trim
        if face == "front":
            if 4 <= x <= w - 5 and y >= 6:
                return None
            if (x in (3, w - 4) and y >= 5) or (y == 5 and 3 <= x <= w - 4):
                return d(T, MID)
            if y > 8 and (x < 3 or x > w - 4):
                return d(P, SHADE)
            return d(P, LIT if y < 2 else MID)
        if face == "top":
            return d(P, LIT if x not in (7, 8) else MID)  # the crown seam
        if face == "back":
            if x in (7, 8):
                return d(P, SHADE if x == 7 else MID + 12)
            return d(P, MID - (y * 2 if y > 8 else 0))
        if face in ("left", "right"):
            k = (x + y // 3) % 6
            return d(P, MID - 24 if k == 0 else MID + 10 if k == 1 else MID - (16 if y > 11 else 0))
        return d(P, DARK)

    def peak(face, x, y, w, h):
        if face == "top":
            return d(P, HI)
        if face == "front":
            return d(T, MID)
        if face == "bottom":
            return d(P, DEEP)
        return d(P, SHADE)

    def cowl(face, x, y, w, h):
        if face == "top":
            return d(P, LIT if 2 <= x < w - 2 else MID)
        if face == "bottom":
            return d(S, DARK)
        if y == h - 1:
            return d(T, SHADE)
        k = x % 4
        return d(P, MID - 22 if k == 0 else MID + 10 if k == 1 else MID)

    return [Cube("head", (-4, -8, -4), (8, 8, 8), shell, 0.8),
            Cube("head", (-2, -9, -5.5), (4, 1, 2), peak, 0.05),
            Cube("head", (-4.5, -0.5, -3), (9, 2, 6), cowl, 0.4)]


# ---- 2. the vigilante's field uniform (Lore.md, "Costumes and masks") ------------------------------------------------
# primary: the quilted jacket and trousers; secondary: the stretch panels, collar, gloves and boots; trim: the piping,
# the zip's pulls and the plates' edging; undyed: the plates, webbing, pouches and buckles.

def field_torso(face, x, y, w, h):
    if face == "front":
        if y < 3:
            return d(S, MID - 30)
        if x in (7, 8):
            return d(T, LIT) if y % 4 == 3 else d(S, DARK if x == 7 else MID - 40)  # the zip
    if face in ("left", "right") and y < 18:
        if x in (0, w - 1):
            return d(T, MID)  # piping
        return d(S, MID - 30 if y % 3 else MID - 50)  # ribbed stretch panels
    return quilt(P)(face, x, y, w, h)


def field_collar(face, x, y, w, h):
    if face == "top":
        return d(S, DARK) if 2 <= x < w - 2 and 2 <= y < h - 2 else d(S, MID - 20)
    if face == "bottom":
        return d(S, DEEP)
    if y == 0:
        return d(T, MID)
    return d(S, MID - 30 if y < h - 1 else DARK)


def field_plate(face, x, y, w, h):
    # a hard chest plate: its edge in the trim, a centre ridge, the emblem bar
    if face in SIDES and (y == 0 or x in (0, w - 1)) and face == "front":
        return d(T, LIT)
    if face == "front":
        if x in (w // 2 - 1, w // 2):
            return f(DARK_STEEL[3] if x == w // 2 - 1 else DARK_STEEL[1])
        if 3 <= y <= 4 and 3 <= x <= w - 4:
            return d(T, MID if y == 3 else SHADE)
    return hard(DARK_STEEL)(face, x, y, w, h)


def field_sleeve(face, x, y, w, h):
    if y >= 20 or face == "bottom":
        return d(S, MID - 30 if y > 20 else MID - 10)  # gloves
    if (face == "front" and x == 0) or (face == "back" and x == w - 1):
        return d(T, MID)  # piping down the outside
    return quilt(P)(face, x, y, w, h)


def field_shoulder(face, x, y, w, h):
    if face in SIDES and y == h - 1:
        return d(T, MID)
    if face in SIDES and y == h - 3:
        return f(DARK_STEEL[0])  # the lame's overlap
    return hard(DARK_STEEL)(face, x, y, w, h)


def field_gauntlet(face, x, y, w, h):
    if face in SIDES and y == 0:
        return d(T, LIT)
    if face in SIDES and y % 4 == 3:
        return f(DARK_STEEL[0])
    if face == "front" and y % 4 == 1 and x in (2, w - 3):
        return f(STEEL[4])  # rivets
    return hard(DARK_STEEL)(face, x, y, w, h)


def field_trouser(face, x, y, w, h):
    if face in ("left", "right") and x in (w // 2 - 1, w // 2):
        return d(T, MID if x == w // 2 - 1 else SHADE)
    return quilt(P, base=MID - 10)(face, x, y, w, h)


def field_boot(face, x, y, w, h):
    if face == "bottom":
        return f(BLACK_CLOTH[0])
    if face == "top":
        return d(S, MID)
    if y >= h - 2:
        return f(BLACK_CLOTH[0] if y == h - 1 else BLACK_CLOTH[1])
    if face == "front" and y in (4, 5):
        return d(S, DARK)
    if face in SIDES and y == 0:
        return d(S, LIT - 30)
    return d(S, MID - 30)


def knee(face, x, y, w, h):
    if face == "front" and y == 0:
        return d(T, MID)
    return hard(DARK_STEEL)(face, x, y, w, h)


def webbing(face, x, y, w, h):
    if face == "top":
        return f(WEBBING[3])
    if face == "bottom":
        return f(WEBBING[0])
    if y in (0,):
        return f(WEBBING[3])
    if y == h - 1:
        return f(WEBBING[1])
    return f(WEBBING[2] if x % 4 else WEBBING[1])


def field_pouch(face, x, y, w, h):
    if face == "top":
        return f(WEBBING[3])
    if face == "bottom":
        return f(WEBBING[0])
    if y == 1:
        return f(WEBBING[0])
    if face == "front" and y == 2 and x in (w // 2 - 1, w // 2):
        return d(T, LIT)  # the snap
    return f(WEBBING[3] if y == 0 else WEBBING[2])


def holster(face, x, y, w, h):
    if face in SIDES and y % 5 == 4:
        return f(STEEL[3] if x == w // 2 else WEBBING[0])
    return webbing(face, x, y, w, h)


def field_uniform(slim):
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), field_torso, SUIT_GROW, base="body"), bust(field_torso),
             Cube("body", (-4.5, -1, -2.5), (9, 2, 5), field_collar, 0.15),
             Cube("body", (-3.5, 1, -3.1), (7, 6.5, 1), field_plate),
             Cube("body", (-3, 1, 2.1), (6, 7.5, 1), field_plate),
             Cube("body", (-4, 9.5, -2), (8, 1.5, 4), webbing, 0.55),
             Cube("body", (-1, 9.5, -3.0), (2, 1.5, 0.5), buckle, 0.05),
             Cube("body", (-4, 10, -3.5), (1.5, 2, 1), field_pouch),
             Cube("body", (2.5, 10, -3.5), (1.5, 2, 1), field_pouch),
             Cube("body", (-5.5, 10, -1), (1, 2, 2), field_pouch),
             Cube("body", (4.5, 10, -1), (1, 2, 2), field_pouch),
             Cube("body", (-1.5, 10, 2.5), (3, 2, 1), field_pouch)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, field_sleeve, SUIT_GROW, base=True))
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 5, 3, 5, field_shoulder, 0.2))
        cubes.append(arm(slim, right, -8, 6, -2, 4, 5.5, 4, field_gauntlet, 0.6))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), field_trouser, SUIT_GROW, base=leg),
                  Cube(leg, (x, 18.5, -2), (4, 5.5, 4), field_boot, 0.5),
                  Cube(leg, (x + 0.5, 16.5, -2.9), (3, 2.5, 0.5), knee, 0.05)]
    # the thigh rig on the right leg
    cubes.append(Cube("right_leg", (-4.75, 13, -1.5), (0.5, 4, 3), holster))
    return cubes


def field_cowl():
    """A cowl over the head and the upper face, white lenses raised over the eyes; the mouth and jaw bare."""
    def shell(face, x, y, w, h):
        if face == "front":
            if y >= 11:
                return None  # the lower face shows
            if y == 10:
                return d(S, DARK)
            if y in (6, 7) and (2 <= x <= 6 or 9 <= x <= 13):
                return d(S, DEEP)  # sunk round the lenses
            return d(S, MID - 30 if y > 1 else MID - 10)
        if face == "top":
            return d(S, MID - 10 if x not in (7, 8) else MID - 40)
        if face == "back":
            return d(S, MID - 30 if x not in (7, 8) else MID - 50)
        if face in ("left", "right"):
            if y >= 11 and x < 6:
                return None  # the jaw's sides show at the front
            return d(S, MID - 30 if y % 5 else MID - 46)
        return d(S, DARK)

    def lens(face, x, y, w, h):
        if face == "front":
            if y == 0:
                return d(T, LIT)
            return f(LENS[4] if (x + y) < 3 else LENS[3])
        return d(T, SHADE)

    return [Cube("head", (-4, -8, -4), (8, 8, 8), shell, 0.62),
            Cube("head", (-3.5, -4.5, -4.8), (2.5, 1.5, 0.5), lens),
            Cube("head", (1, -4.5, -4.8), (2.5, 1.5, 0.5), lens)]


# ---- 3. the man-at-arms (Lore.md, "A realm's livery"): medieval soldier's kit -----------------------------------------
# primary: the tabard (the realm's colour); secondary: the padded gambeson and the hose; trim: the tabard's border and
# its cross (the realm's mark); undyed: the mail, the leather and the steel.

def gambeson(face, x, y, w, h):
    return quilt(S, base=MID, every=3, vertical=True)(face, x, y, w, h)


def gambeson_sleeve(face, x, y, w, h):
    if face in SIDES and y in (6, 7):
        return d(S, SHADE if y == 6 else LIT)  # the elbow's seam
    return quilt(S, base=MID, every=3, vertical=False)(face, x, y, w, h)


def tabard(cross=True, lined_back=False):
    def paint(face, x, y, w, h):
        if face == "top":
            return d(P, LIT)
        if face == "bottom":
            return d(T, SHADE)
        if face in ("left", "right"):
            return d(T, MID)
        if lined_back and face == "back":
            return d(S, MID - 20)
        if x in (0, w - 1) or y == h - 1:
            return d(T, MID if y < h - 1 else SHADE)
        if cross:
            cx = w // 2
            if x in (cx - 1, cx) or (cross == "upper" and y in (6, 7)) or (cross == "lower" and False):
                return d(T, LIT if x == cx - 1 else MID)
        k = x % 6
        v = MID - 22 if k == 0 else MID + 10 if k == 1 else MID
        if y > h - 4:
            v -= 10
        return d(P, v)
    return paint


def tabard_panel(face, x, y, w, h):
    # the skirt below the belt: hangs free; the cross's lower arm runs down its middle
    return tabard(cross=True)(face, x, y, w, h)


def tabard_back_panel(face, x, y, w, h):
    if face == "front":
        return d(S, MID - 20)
    if face == "back":
        return tabard(cross=True)("front", x, y, w, h)
    return tabard(cross=True)(face, x, y, w, h)


def tabard_chest(face, x, y, w, h):
    return tabard(cross="upper")(face, x, y, w, h)


def tabard_back(face, x, y, w, h):
    if face == "back":
        return tabard(cross="upper")("front", x, y, w, h)
    if face == "front":
        return d(S, MID - 20)
    return tabard(cross="upper")(face, x, y, w, h)


def maa_belt(face, x, y, w, h):
    if face == "front" and x in (w // 2 - 3, w // 2 + 2) and 0 < y < h - 1:
        return f(BRASS[3])  # the studs either side of the buckle
    return leather()(face, x, y, w, h)


def spaulder(face, x, y, w, h):
    # a rounded steel shoulder in two lames, riveted
    if face in SIDES and y == h // 2:
        return f(STEEL[0])
    if face in ("front", "back", "right", "left") and y in (1, h // 2 + 1) and x % 4 == 2:
        return f(BRASS[4])
    return hard(STEEL)(face, x, y, w, h)


def glove(face, x, y, w, h):
    if face in SIDES and y in (0, 1):
        return f(STEEL[4] if y == 0 else STEEL[2])  # the steel cuff
    if face in SIDES and y == 2:
        return f(STEEL[0])
    return leather(LEATHER, stitch=False)(face, x, y, w, h)


def hose(face, x, y, w, h):
    return cloth(S, base=MID - 46, lit_top=False)(face, x, y, w, h)


def maa_boot(face, x, y, w, h):
    # knee-high leather: a turned-down top, buckled straps up the outside
    if face == "bottom":
        return f(DARK_LEATHER[0])
    if face == "top":
        return f(LEATHER[1])
    if y < 2:
        return f(LEATHER[4] if y == 0 else LEATHER[3])
    if y == 2:
        return f(LEATHER[0])
    if y >= h - 2:
        return f(DARK_LEATHER[0] if y == h - 1 else DARK_LEATHER[1])
    if face in ("left", "right") and (y - 4) % 4 == 0:
        return f(BRASS[3] if x == w // 2 else DARK_LEATHER[1])
    return f(LEATHER[2] if x % 5 else LEATHER[1])


def poleyn(face, x, y, w, h):
    if face == "front" and x in (w // 2 - 1, w // 2) and y == h // 2:
        return f(STEEL[4])
    return hard(STEEL)(face, x, y, w, h)


def man_at_arms(slim):
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), gambeson, SUIT_GROW, base="body"), bust(gambeson),
             Cube("body", (-4.5, -0.5, -2.5), (9, 2, 5), mail, 0.3),
             Cube("body", (-3.5, 1.5, -2.85), (7, 8.5, 0.5), tabard_chest),
             Cube("body", (-3.5, 1.5, 2.35), (7, 8.5, 0.5), tabard_back),
             Cube("body", (-4, 9.5, -2), (8, 1.5, 4), maa_belt, 0.9),
             Cube("body", (-1, 9.5, -3.4), (2, 1.5, 0.5), buckle, 0.05)]
    tf = Group("tail_front", (0, 11, -2.6), (-3, 0, 0))
    tb = Group("tail_back", (0, 11, 2.6), (3, 0, 0))
    cubes += [Cube("body", (-3.5, 11, -2.85), (7, 9, 0.5), tabard_panel, group=tf),
              Cube("body", (-3.5, 11, 2.35), (7, 9.5, 0.5), tabard_back_panel, group=tb)]
    for right in (True, False):
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, gambeson_sleeve, SUIT_GROW, base=True))
        cubes.append(arm(slim, right, -8, 0, -2, 4, 4, 4, mail, 0.5))
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 4.5, 3, 5, spaulder, 0.2))
        cubes.append(arm(slim, right, -8, 8.5, -2, 4, 3.5, 4, glove, 0.55))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), hose, SUIT_GROW, base=leg),
                  Cube(leg, (x, 12, -2), (4, 2.5, 4), mail, 0.55),
                  Cube(leg, (x, 18.5, -2), (4, 5.5, 4), maa_boot, 0.5),
                  Cube(leg, (x + 0.5, 16, -3.0), (3, 2.5, 1), poleyn)]
    return cubes


def kettle_hat():
    """A steel kettle hat with a broad brim, its band in the realm's trim, over a mail coif that frames the face."""
    def coif(face, x, y, w, h):
        if face == "front" and 2 <= x <= w - 3 and 3 <= y:
            return None  # the face
        return mail(face, x, y, w, h)

    def crown(face, x, y, w, h):
        if face in SIDES and y >= h - 2:
            return d(T, MID if y == h - 2 else SHADE)  # the band
        if face == "top":
            cx = abs(x - w / 2 + 0.5)
            cy = abs(y - h / 2 + 0.5)
            return f(STEEL[4] if cx + cy < 4 else STEEL[3] if cx + cy < 9 else STEEL[2])
        if face in SIDES and x in (w // 2 - 1, w // 2):
            return f(STEEL[3])  # the ridge
        return f(STEEL[2] if y > 1 else STEEL[3])

    def brim(face, x, y, w, h):
        if face == "top":
            edge = min(x, y, w - 1 - x, h - 1 - y)
            return f(STEEL[3] if edge == 0 else STEEL[2] if edge > 2 else STEEL[1])
        if face == "bottom":
            return f(STEEL[0])
        return f(STEEL[4])

    return [Cube("head", (-4, -8, -4), (8, 8, 8), coif, 0.62),
            Cube("head", (-4, -8, -4), (8, 2.5, 8), crown, 1.0),
            Cube("head", (-6.5, -5, -6.5), (13, 0.5, 13), brim)]


SUITS = {"order_robe": order_robe, "field_uniform": field_uniform, "man_at_arms": man_at_arms}
MASKS = {"order_hood": order_hood, "field_cowl": field_cowl, "kettle_hat": kettle_hat}

LOOKS = [(s + slim, m, tints) for s, m, tints in (
    ("order_robe", "order_hood", {P: (60, 74, 96), S: (120, 40, 34), T: (176, 62, 48), F: (255, 255, 255)}),
    ("field_uniform", "field_cowl", {P: (34, 48, 78), S: (40, 40, 46), T: (214, 160, 50), F: (255, 255, 255)}),
    ("man_at_arms", "kettle_hat", {P: (150, 34, 30), S: (200, 190, 160), T: (232, 196, 70), F: (255, 255, 255)}),
) for slim in ("", "_slim")]

"""The Costume Table's uniforms (costume/CostumeDesign: Cut.ORDER_ROBE, FIELD_UNIFORM, MAN_AT_ARMS and Mask.ORDER_HOOD,
FIELD_COWL, KETTLE_HAT): real garments built from layered cubes, each with its own sheet, painted here. Our own art.

    python3 -I tools/gen_costume_uniforms.py [--preview out.png]

Andy (2026-11-29) asked for costumes "with depth and detail", the Powerborne add-on and Assassin's Creed in mind (ideas
only: Powerborne is All Rights Reserved; no guild crest or house colours of either). What makes them read as cloth,
leather and steel and not static:

- Shading drawn on purpose, never random: light at the top of a face, shade under what overlaps it, folds, seams and
  stitching, bevelled edges on hard pieces.
- Twice the detail: the boxes are laid out in a 128-unit UV space and drawn on 256-pixel sheets, two texels to a model
  pixel. Every box's size is a multiple of half a pixel, so each face lands on whole texels.
- Four passes per piece instead of two: the primary dye, the secondary dye, the trim colour (the suit editor's third
  colour) and an undyed pass in its own colours for leather, linen, mail, steel and brass, so a buckle stays brass
  whatever the cloth is dyed.

Writes textures/entity/costume/{suit,mask}/<name>[_slim]_{primary,secondary,trim,fixed}.png (only the passes a piece
uses) and the generated client/costume/CostumeUniformMesh.java (the cubes, and which passes each piece has).
With --preview, also draws every piece from three sides off the written sheets, laid out exactly as the game lays a
box's faces, for checking.
"""
import math
import os
import sys

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEX = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "entity", "costume")
JAVA = os.path.join(ROOT, "src", "client", "java", "com", "jaymospowers", "client", "costume", "CostumeUniformMesh.java")

UV = 128          # the LayerDefinition's texture size (UV units)
DENSITY = 2       # texels per UV unit (and per model pixel)
SHEET = UV * DENSITY
SUIT_GROW = 0.35  # CostumeModels.SUIT_GROW

P, S, T, F = "primary", "secondary", "trim", "fixed"
PASSES = (P, S, T, F)

# ---- shades ---------------------------------------------------------------------------------------------------------
# Dyed passes are greyscale (the dye multiplies them); these are the steps cloth is drawn in.
HI, LIT, MID, SHADE, DARK, DEEP = 250, 234, 214, 184, 150, 112


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def ramp(hexs, warm=(255, 236, 200), cool=(30, 34, 60)):
    """Five fixed colours, hue-shifted: shadows lean cool, light leans warm (0 darkest .. 4 lightest)."""
    base = tuple(int(hexs[i:i + 2], 16) for i in (0, 2, 4))
    return [mix(base, cool, 0.5), mix(base, cool, 0.25), base, mix(base, warm, 0.2), mix(base, warm, 0.42)]


LEATHER = ramp("6a4630")
DARK_LEATHER = ramp("3e2a1e")
STEEL = ramp("9aa2ab", (255, 255, 255), (18, 22, 38))
DARK_STEEL = ramp("4b525d", (220, 228, 240), (10, 12, 24))
BRASS = ramp("b8913f", (255, 246, 205), (70, 40, 20))
LINEN = ramp("cfc6b2")
MAIL = ramp("8a9099", (240, 244, 250), (14, 16, 28))
WEBBING = ramp("45443a")
LENS = ramp("e6edf5", (255, 255, 255), (60, 70, 90))
BLACK_CLOTH = ramp("26272d", (180, 186, 200), (6, 6, 14))


def d(channel, v):
    """A dyed texel."""
    return (channel, max(0, min(255, int(v))))


def f(colour):
    """An undyed texel."""
    return (F, colour)


SIDES = ("front", "back", "left", "right")


# ---- painters: (face, x, y, w, h) in texels -> (pass, grey or colour), or None for nothing --------------------------

def over(*painters):
    """The first painter that has something for a texel wins: details over a base."""
    def paint(face, x, y, w, h):
        for p in painters:
            c = p(face, x, y, w, h)
            if c is not None:
                return c
        return None
    return paint


def cloth(ch, base=MID, hem=True, lit_top=True, folds=0, fold_faces=("front", "back")):
    """Dyed cloth: lit along the top, a shaded hem, deliberate folds (a crease with its lit edge beside it)."""
    def paint(face, x, y, w, h):
        if face == "top":
            return d(ch, base + 20)
        if face == "bottom":
            return d(ch, base - 70)
        v = base
        if lit_top and y == 0:
            v = base + 18
        if hem and y == h - 1:
            v = base - 40
        if folds and face in fold_faces and w > 4:
            k = (x + folds // 2) % folds
            if k == 0:
                v -= 34
            elif k == 1:
                v += 14
        return d(ch, v)
    return paint


def quilt(ch, base=MID, every=4, vertical=False):
    """Padded cloth sewn in channels: a sunk stitch line, a lit puff just past it, shade before the next."""
    def paint(face, x, y, w, h):
        if face in ("top", "bottom"):
            return d(ch, base + (16 if face == "top" else -60))
        k = (x if vertical else y) % every
        if k == 0:
            return d(ch, base - 52)
        if k == 1:
            return d(ch, base + 22)
        if k == every - 1:
            return d(ch, base - 18)
        return d(ch, base)
    return paint


def hard(r, ch=None, inset=0):
    """A hard surface (plate, a buckle, a boot's sole): lit rim top and left, dark rim bottom and right."""
    def c(i):
        return f(r[i]) if ch is None else d(ch, (DEEP, DARK, MID, LIT, HI)[i])

    def paint(face, x, y, w, h):
        if face == "top":
            return c(4)
        if face == "bottom":
            return c(0)
        if (x <= inset and y <= inset) or (y == 0):
            return c(4) if y == 0 and x <= inset else c(3)
        if x <= inset:
            return c(3)
        if x >= w - 1 - inset or y >= h - 1 - inset:
            return c(1)
        return c(2)
    return paint


def leather(r=LEATHER, stitch=True):
    """Leather: a lit top edge, a dark lower edge, a stitch line a texel in from each long edge."""
    def paint(face, x, y, w, h):
        if face == "top":
            return f(r[3])
        if face == "bottom":
            return f(r[0])
        if y == 0:
            return f(r[3])
        if y == h - 1:
            return f(r[1])
        if stitch and h > 4 and y in (1, h - 2) and x % 2 == 0:
            return f(r[4] if y == 1 else r[1])
        return f(r[2])
    return paint


def mail(face, x, y, w, h):
    """Riveted mail: rows of rings, each row offset, a lit upper arc and a dark gap below it."""
    if face == "top":
        return f(MAIL[3])
    if face == "bottom":
        return f(MAIL[0])
    row = y % 2
    if row == 0:
        return f(MAIL[4] if (x + y // 2) % 2 == 0 else MAIL[2])
    return f(MAIL[0] if (x + y // 2) % 2 == 0 else MAIL[1])


def rows(r, painter_or_colour):
    """A painter that applies on the rows in r (a callable on (y, h)) only."""
    def paint(face, x, y, w, h):
        if face in SIDES and r(y, h):
            return painter_or_colour(face, x, y, w, h) if callable(painter_or_colour) else painter_or_colour
        return None
    return paint


def solid(c):
    return lambda face, x, y, w, h: c


# ---- cubes ----------------------------------------------------------------------------------------------------------

class Cube:
    def __init__(self, bone, pos, size, paint, grow=0.0, group=None):
        for s in size:
            assert abs(s * DENSITY - round(s * DENSITY)) < 1e-6, (bone, pos, size)
        self.bone, self.pos, self.size, self.paint, self.grow, self.group = bone, pos, size, paint, grow, group
        self.uv = None


class Group:
    """Cubes hung off a bone together, about their own pivot (model space) and turned (degrees x, y, z)."""
    def __init__(self, name, pivot, rot=(0, 0, 0)):
        self.name, self.pivot, self.rot = name, pivot, rot


def pivots(slim):
    """Each bone's pivot in model space, as PlayerModel.createMesh has them."""
    ay = 2.5 if slim else 2.0
    return {"head": (0, 0, 0), "body": (0, 0, 0), "right_arm": (-5, ay, 0), "left_arm": (5, ay, 0),
            "right_leg": (-1.9, 12, 0), "left_leg": (1.9, 12, 0)}


def arm(slim, right, x, y, z, w, h, dd, paint, grow=0.0, group=None):
    """An arm cube authored for the wide arm on the wearer's right (x from -8 at the outside to -4 at the shoulder);
    narrowed for a slim arm (its outside edge moves in a pixel) and mirrored to the left."""
    aw = 3 if slim else 4
    if slim:
        # widths past the inner edge shrink by the pixel the slim arm lacks; x is measured from the inner edge (-4)
        inner = -4.0
        x0, x1 = x, x + w
        k = aw / 4.0
        x0, x1 = inner + (x0 - inner) * k, inner + (x1 - inner) * k
        x0, x1 = round(x0 * 2) / 2, round(x1 * 2) / 2
        if x1 - x0 < 0.5:
            x1 = x0 + 0.5
        x, w = x0, x1 - x0
        y += 0.5
    if not right:
        x = -(x + w)
    return Cube("right_arm" if right else "left_arm", (x, y, z), (w, h, dd), paint, grow, group)


def legs(x, y, z, w, h, dd, paint, grow=0.0, mirror_paint=None):
    """A leg cube authored on the right leg (x from -3.9 outside to 0.1 inside), and its mirror on the left."""
    return [Cube("right_leg", (x, y, z), (w, h, dd), paint, grow),
            Cube("left_leg", (-(x + w), y, z), (w, h, dd), mirror_paint or paint, grow)]


def arms(slim, x, y, z, w, h, dd, paint, grow=0.0, left_paint=None):
    return [arm(slim, True, x, y, z, w, h, dd, paint, grow), arm(slim, False, x, y, z, w, h, dd, left_paint or paint, grow)]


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
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), robe_torso, SUIT_GROW),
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
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, robe_sleeve, SUIT_GROW))
        cubes.append(arm(slim, right, -8.5, -0.5, -2.5, 5, 2.5, 5, robe_mantle, 0.3))
        cubes.append(arm(slim, right, -8, 6.5, -2, 4, 4, 4, robe_bracer if right else robe_bracer_left, 0.6))
    # the blade's housing under the left forearm, on the bracer's front
    cubes.append(arm(slim, False, -7, 7, -3.1, 2, 3.5, 0.5, blade))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), robe_trouser, SUIT_GROW),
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
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), field_torso, SUIT_GROW),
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
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, field_sleeve, SUIT_GROW))
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 5, 3, 5, field_shoulder, 0.2))
        cubes.append(arm(slim, right, -8, 6, -2, 4, 5.5, 4, field_gauntlet, 0.6))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), field_trouser, SUIT_GROW),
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
    cubes = [Cube("body", (-4, 0, -2), (8, 12, 4), gambeson, SUIT_GROW),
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
        cubes.append(arm(slim, right, -8, 0, -2, 4, 12, 4, gambeson_sleeve, SUIT_GROW))
        cubes.append(arm(slim, right, -8, 0, -2, 4, 4, 4, mail, 0.5))
        cubes.append(arm(slim, right, -8.5, -1, -2.5, 4.5, 3, 5, spaulder, 0.2))
        cubes.append(arm(slim, right, -8, 8.5, -2, 4, 3.5, 4, glove, 0.55))
    for right in (True, False):
        x = -3.9 if right else -0.1
        leg = "right_leg" if right else "left_leg"
        cubes += [Cube(leg, (x, 12, -2), (4, 12, 4), hose, SUIT_GROW),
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


# ---- layout and painting ----------------------------------------------------------------------------------------------

def regions(c):
    """A cube's faces on the sheet (texels): name -> (x, y, w, h), as Minecraft lays out a box's UV."""
    u, v = c.uv
    w, h, dd = (s * DENSITY for s in c.size)
    u, v = u * DENSITY, v * DENSITY
    r = lambda a: int(round(a))
    return {"top": (r(u + dd), r(v), r(w), r(dd)), "bottom": (r(u + dd + w), r(v), r(w), r(dd)),
            "right": (r(u), r(v + dd), r(dd), r(h)), "front": (r(u + dd), r(v + dd), r(w), r(h)),
            "left": (r(u + dd + w), r(v + dd), r(dd), r(h)), "back": (r(u + dd + w + dd), r(v + dd), r(w), r(h))}


def pack(cubes):
    """Shelf-packs the cubes' nets into the UV space (whole UV units)."""
    order = sorted(cubes, key=lambda c: -(c.size[2] + c.size[1]))
    x = y = shelf = 0
    for c in order:
        cw = math.ceil(2 * (c.size[0] + c.size[2]))
        ch = math.ceil(c.size[2] + c.size[1])
        if x + cw > UV:
            x, y, shelf = 0, y + shelf, 0
        c.uv = (x, y)
        x += cw
        shelf = max(shelf, ch)
    assert y + shelf <= UV, "the sheet is full"


def paint(cubes):
    images = {p: Image.new("RGBA", (SHEET, SHEET), (0, 0, 0, 0)) for p in PASSES}
    for c in cubes:
        for face, (fx, fy, fw, fh) in regions(c).items():
            for y in range(fh):
                for x in range(fw):
                    got = c.paint(face, x, y, fw, fh)
                    if got is None:
                        continue
                    which, value = got
                    rgb = (value, value, value) if isinstance(value, int) else value
                    images[which].putpixel((fx + x, fy + y), rgb + (255,))
    return images


def save(images, kind, name):
    used = 0
    for i, p in enumerate(PASSES):
        path = os.path.join(TEX, kind, f"{name}_{p}.png")
        if images[p].getbbox() is None:
            if os.path.exists(path):
                os.remove(path)
            continue
        used |= 1 << i
        images[p].save(path)
    return used


# ---- the Java ----------------------------------------------------------------------------------------------------------

def jf(v):
    s = ("%.4f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + "F"


def java_method(method, cubes, slim, head_only=False):
    piv = pivots(slim)
    lines = [f"\tprivate static LayerDefinition {method}() {{",
             f"\t\tMeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, {'true' if slim else 'false'});",
             "\t\tPartDefinition root = mesh.getRoot();",
             "\t\troot.clearRecursively();"]
    # cubes without a group go one to a part; a group's cubes share one part about the group's pivot
    groups, n = {}, 0
    for c in cubes:
        key = c.group.name if c.group else None
        if key is None:
            bx, by, bz = piv[c.bone]
            x, y, z = c.pos
            lines.append(f'\t\troot.getChild("{c.bone}").addOrReplaceChild("u{n}", CubeListBuilder.create().texOffs({c.uv[0]}, {c.uv[1]})'
                         f'.addBox({jf(x - bx)}, {jf(y - by)}, {jf(z - bz)}, {jf(c.size[0])}, {jf(c.size[1])}, {jf(c.size[2])}, '
                         f'new CubeDeformation({jf(c.grow)})), PartPose.ZERO);')
            n += 1
        else:
            groups.setdefault(key, []).append(c)
    for name, members in groups.items():
        g = members[0].group
        bone = members[0].bone
        bx, by, bz = piv[bone]
        gx, gy, gz = g.pivot
        boxes = "".join(f".texOffs({c.uv[0]}, {c.uv[1]}).addBox({jf(c.pos[0] - gx)}, {jf(c.pos[1] - gy)}, {jf(c.pos[2] - gz)}, "
                        f"{jf(c.size[0])}, {jf(c.size[1])}, {jf(c.size[2])}, new CubeDeformation({jf(c.grow)}))" for c in members)
        rx, ry, rz = (math.radians(a) for a in g.rot)
        lines.append(f'\t\troot.getChild("{bone}").addOrReplaceChild("{name}", CubeListBuilder.create(){boxes},')
        lines.append(f"\t\t\tPartPose.offsetAndRotation({jf(gx - bx)}, {jf(gy - by)}, {jf(gz - bz)}, {jf(rx)}, {jf(ry)}, {jf(rz)}));")
    lines.append(f"\t\treturn LayerDefinition.create(mesh, {UV}, {UV});")
    lines.append("\t}")
    return lines


def camel(name, slim=False):
    parts = name.split("_")
    return parts[0] + "".join(p.title() for p in parts[1:]) + ("Slim" if slim else "")


def write_java(methods, suit_passes, mask_passes):
    out = ["package com.jaymospowers.client.costume;", "",
           "import com.jaymospowers.costume.CostumeDesign;",
           "import net.minecraft.client.model.geom.PartPose;",
           "import net.minecraft.client.model.geom.builders.CubeDeformation;",
           "import net.minecraft.client.model.geom.builders.CubeListBuilder;",
           "import net.minecraft.client.model.geom.builders.LayerDefinition;",
           "import net.minecraft.client.model.geom.builders.MeshDefinition;",
           "import net.minecraft.client.model.geom.builders.PartDefinition;",
           "import net.minecraft.client.model.player.PlayerModel;",
           "import org.jspecify.annotations.Nullable;", "",
           "/**",
           " * GENERATED by tools/gen_costume_uniforms.py: don't edit by hand (change the cubes there and run it again).",
           " * The uniforms' models (the Order's robe and hood, the field uniform and its cowl, the man-at-arms and his kettle",
           " * hat): their own cubes on a 128-unit sheet drawn at 256 pixels, each drawn in up to four passes",
           " * ({@link #passes}: primary, secondary, trim, and the undyed one).",
           " */",
           "public final class CostumeUniformMesh {",
           "\t/** The passes, as bits of {@link #passes}: the primary dye, the secondary, the trim colour, undyed. */",
           "\tpublic static final int PRIMARY = 1, SECONDARY = 2, TRIM = 4, FIXED = 8;", "",
           "\tprivate CostumeUniformMesh() {", "\t}", "",
           "\t/** A uniform cut's model, or null for any other cut. */",
           "\tstatic @Nullable LayerDefinition suit(CostumeDesign.Cut cut, boolean slim) {",
           "\t\treturn switch (cut) {"]
    for name in SUITS:
        out.append(f"\t\t\tcase {name.upper()} -> slim ? {camel(name, True)}() : {camel(name)}();")
    out += ["\t\t\tdefault -> null;", "\t\t};", "\t}", "",
            "\t/** A uniform head piece's model, or null for any other. */",
            "\tstatic @Nullable LayerDefinition mask(CostumeDesign.Mask mask) {",
            "\t\treturn switch (mask) {"]
    for name in MASKS:
        out.append(f"\t\t\tcase {name.upper()} -> {camel(name)}();")
    out += ["\t\t\tdefault -> null;", "\t\t};", "\t}", "",
            "\t/** Which passes a uniform cut has (bits), or 0 for any other cut. */",
            "\tpublic static int passes(CostumeDesign.Cut cut) {",
            "\t\treturn switch (cut) {"]
    for name, bits in suit_passes.items():
        out.append(f"\t\t\tcase {name.upper()} -> {bits};")
    out += ["\t\t\tdefault -> 0;", "\t\t};", "\t}", "",
            "\t/** Which passes a uniform head piece has (bits), or 0 for any other. */",
            "\tpublic static int passes(CostumeDesign.Mask mask) {",
            "\t\treturn switch (mask) {"]
    for name, bits in mask_passes.items():
        out.append(f"\t\t\tcase {name.upper()} -> {bits};")
    out += ["\t\t\tdefault -> 0;", "\t\t};", "\t}"]
    for m in methods:
        out.append("")
        out += m
    out.append("}")
    with open(JAVA, "w", newline="\n") as fh:
        fh.write("\n".join(out) + "\n")


# ---- preview -----------------------------------------------------------------------------------------------------------

def preview(built, out):
    """Every piece from three sides, sampled from the written sheets through the same face layout the game uses."""
    LIGHT = (-0.45, -0.75, -0.5)
    ln = math.sqrt(sum(v * v for v in LIGHT))
    LIGHT = tuple(v / ln for v in LIGHT)
    skin = (196, 140, 106)

    def body(slim):
        """The bare player under it, for the parts a piece leaves showing."""
        def face_paint(face, x, y, w, h):
            if face == "front" and y in (8, 9) and x in (4, 5, 10, 11):
                return (F, (245, 245, 245) if x in (4, 11) else (60, 50, 90))
            if face == "top" or (face != "front" and y < 4) or face == "back":
                return (F, (74, 52, 36))
            return (F, skin)
        aw = 3 if slim else 4
        out = [Cube("head", (-4, -8, -4), (8, 8, 8), face_paint)]
        return out

    def sampler(images, c, tints):
        reg = regions(c)

        def s(face, tx, ty):
            fx, fy, fw, fh = reg[face]
            px, py = fx + min(fw - 1, tx), fy + min(fh - 1, ty)
            for p in PASSES:
                im = images.get(p)
                if im is None:
                    continue
                r, g, b, a = im.getpixel((px, py))
                if a:
                    t = tints[p]
                    return (r * t[0] // 255, g * t[1] // 255, b * t[2] // 255)
            return None
        return s

    def corners(c, piv):
        g = c.grow
        x0, y0, z0 = (c.pos[i] - g for i in range(3))
        x1, y1, z1 = (c.pos[i] + c.size[i] + g for i in range(3))
        L = lambda a, b, t: a + (b - a) * t
        # (u, v) on each face's texture -> model point; u from the face's first column, v from its top row
        return {
            "front": (lambda u, v: (L(x0, x1, u), L(y0, y1, v), z0), (0, 0, -1)),
            "back": (lambda u, v: (L(x1, x0, u), L(y0, y1, v), z1), (0, 0, 1)),
            "right": (lambda u, v: (x0, L(y0, y1, v), L(z1, z0, u)), (-1, 0, 0)),
            "left": (lambda u, v: (x1, L(y0, y1, v), L(z0, z1, u)), (1, 0, 0)),
            "top": (lambda u, v: (L(x0, x1, u), y0, L(z1, z0, v)), (0, -1, 0)),
            "bottom": (lambda u, v: (L(x0, x1, u), y1, L(z1, z0, v)), (0, 1, 0)),
        }

    def turn(p, c):
        g = c.group
        if g is None:
            return p
        x, y, z = (p[i] - g.pivot[i] for i in range(3))
        rx, ry, rz = (math.radians(a) for a in g.rot)
        y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
        return (x + g.pivot[0], y + g.pivot[1], z + g.pivot[2])

    def render(pieces, yaw, size=(300, 340), scale=7.4):
        yr, pr = math.radians(yaw), math.radians(-12)
        quads = []
        for c, sample in pieces:
            fx = corners(c, None)
            reg = regions(c)
            for face, (at, n) in fx.items():
                vx, vz = n[0] * math.cos(yr) - n[2] * math.sin(yr), n[0] * math.sin(yr) + n[2] * math.cos(yr)
                vy, vz = n[1] * math.cos(pr) - vz * math.sin(pr), n[1] * math.sin(pr) + vz * math.cos(pr)
                if vz > 0.02:
                    continue
                lit = max(0.0, -sum(n[i] * LIGHT[i] for i in range(3)))
                shade = 0.55 + 0.45 * lit
                _, _, fw, fh = reg[face]
                for ty in range(fh):
                    for tx in range(fw):
                        col = sample(face, tx, ty)
                        if col is None:
                            continue
                        pts = []
                        for u, v in ((tx, ty), (tx + 1, ty), (tx + 1, ty + 1), (tx, ty + 1)):
                            x, y, z = turn(at(u / fw, v / fh), c)
                            x, z = x * math.cos(yr) - z * math.sin(yr), x * math.sin(yr) + z * math.cos(yr)
                            y, z = y * math.cos(pr) - z * math.sin(pr), y * math.sin(pr) + z * math.cos(pr)
                            pts.append((x, y, z))
                        quads.append((sum(p[2] for p in pts) / 4, pts, tuple(int(ch * shade) for ch in col)))
        quads.sort(key=lambda q: -q[0])
        img = Image.new("RGBA", size, (0, 0, 0, 0))
        dr = ImageDraw.Draw(img)
        ox, oy = size[0] / 2, size[1] * 0.36
        for _, pts, col in quads:
            dr.polygon([(ox + p[0] * scale, oy + p[1] * scale) for p in pts], fill=col + (255,), outline=col + (255,))
        return img

    looks = [
        ("order_robe", "order_hood", {P: (60, 74, 96), S: (120, 40, 34), T: (176, 62, 48), F: (255, 255, 255)}),
        ("field_uniform", "field_cowl", {P: (34, 48, 78), S: (40, 40, 46), T: (214, 160, 50), F: (255, 255, 255)}),
        ("man_at_arms", "kettle_hat", {P: (150, 34, 30), S: (200, 190, 160), T: (232, 196, 70), F: (255, 255, 255)}),
    ]
    views = (-38, 38, 152)
    cw, ch = 300, 340
    sheet = Image.new("RGB", (cw * len(views), ch * len(looks)), (228, 231, 236))
    for r, (suit, mask, tints) in enumerate(looks):
        pieces = []
        for kind, name, cubes in (("suit", suit, built[suit][0]), ("mask", mask, built[mask][0])):
            images = {}
            for p in PASSES:
                path = os.path.join(TEX, kind, f"{name}_{p}.png")
                if os.path.exists(path):
                    images[p] = Image.open(path).convert("RGBA")
            for c in cubes:
                pieces.append((c, sampler(images, c, tints)))
        head = body(False)[0]
        head.uv = (0, 0)
        hp = head.paint
        pieces.insert(0, (head, lambda face, tx, ty, hp=hp, head=head: hp(face, tx, ty, *regions(head)[face][2:])[1]))
        for col, yaw in enumerate(views):
            panel = Image.new("RGBA", (cw, ch), ((233, 236, 240) if (r + col) % 2 == 0 else (222, 226, 231)) + (255,))
            panel.alpha_composite(render(pieces, yaw))
            sheet.paste(panel.convert("RGB"), (col * cw, r * ch))
        ImageDraw.Draw(sheet).text((8, r * ch + 6), f"{suit} + {mask}", fill=(30, 32, 40))
    sheet.save(out)
    print(out)


def main():
    built = {}
    methods = []
    suit_passes, mask_passes = {}, {}
    for name, make in SUITS.items():
        for slim in (False, True):
            cubes = make(slim)
            pack(cubes)
            used = save(paint(cubes), "suit", name + ("_slim" if slim else ""))
            suit_passes[name] = suit_passes.get(name, 0) | used
            methods.append(java_method(camel(name, slim), cubes, slim))
            if not slim:
                built[name] = (cubes,)
    for name, make in MASKS.items():
        cubes = make()
        pack(cubes)
        mask_passes[name] = save(paint(cubes), "mask", name)
        methods.append(java_method(camel(name), cubes, False))
        built[name] = (cubes,)
    write_java(methods, suit_passes, mask_passes)
    print("passes:", suit_passes, mask_passes)
    if "--preview" in sys.argv:
        preview(built, sys.argv[sys.argv.index("--preview") + 1])


if __name__ == "__main__":
    main()

"""The three new bodies of the risen dead (Andy, 2026-12-25): the Gravebound, the Starveling and the Fallen Soldier.

Each is the game's own zombie body in one of our skins, with pieces of its own hung on it (client/RisenBodyLayer), so
everything that already poses, tears, bends or cuts a zombie does the same to these:

- the skin (64 by 64, the game's zombie layout): where a body is bone thin its skin is clear, and the bone is a piece;
- the gear (128 by 64): a sheet for the pieces.

Writes, under textures/entity/old_dead/bodies/<body>/:
  <look>_<variant>.png    the skins. A look is a place (gen_old_dead.py's PLACES), or place/land for the Starveling,
                          which is gen_old_dead's last stage of rot with the flesh gone, still in its land's clothes.
  <look>_gear.png         the pieces' sheet.
Also the spawn eggs' textures, and the pieces themselves as Java (client/RisenBodyShapes.java, never edited by hand).

    python3 kingdoms/tools/gen_risen_bodies.py
"""
import math
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_old_dead as old
import vanilla_egg

ASSETS = os.path.join(old.ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
OUT = os.path.join(ASSETS, "textures", "entity", "old_dead", "bodies")
JAVA = os.path.join(old.ROOT, "kingdoms", "src", "client", "java", "com", "jaymoskingdoms", "client", "RisenBodyShapes.java")
SHEET, SHEET_HIGH = 128, 64
VARIANTS = 3


# ---------------------------------------------------------------- noise and materials
def H(*a):
    h = 2166136261
    for v in a:
        h = ((h ^ (int(v) & 0xffffffff)) * 16777619) & 0xffffffff
        h ^= h >> 13
    h = (h * 0x5bd1e995) & 0xffffffff
    return ((h ^ (h >> 15)) & 0xffff) / 65535.0


def noise(p, s=2, seed=0):
    x, y, z = (math.floor(v) for v in p)
    return .8 * H(x // s, y // s, z // s, seed) + .2 * H(x, y, z, seed + 7)


def hexs(s):
    return [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in s.split()]


def ramp(cols, t):
    return cols[max(0, min(len(cols) - 1, int(t * len(cols))))]


BONE = hexs('8f7d5c b39f76 cdbb8f e0d2a8 efe5c4')
SKIN = hexs('6d5442 866a50 9d8062 b0946f c0a67d')
DARK = hexs('1a1216 241920 2f2027')
LINEN = hexs('80755f 9a8e74 b3a789 c7bc9d d6ccb0')
WOOD = hexs('3b2a1e 4d3726 604630 72553a 836447')
DIRT = hexs('3d2c20 4e3928 5f4632 6e533c 7c6047')
MOSS = hexs('474a2a 565a30 666a38 77794a')
ROOT = hexs('4a3a28 5e4b33 766040')
RUST = hexs('4a3a34 5d4a41 6f5a4e 80695a 8d7a6a')
ORANGE = hexs('6e3b20 87492a')
RED = hexs('4e1c1c 662625 7c3330 8f4139')
BLUE = hexs('27333d 33424e 40525f')
OCHRE = hexs('6b4d1f 866329 a07b38')
GREEN = hexs('28351f 354628 445a34')
CREAM = hexs('8a7c60 a3946f b7a881')
LEATH = hexs('35241a 463022 583d2b')
GORE = hexs('3d1114 551a1b 6d2622')
PANTS = hexs('2e2a2a 3b3634 48423e')
ROPE = hexs('6b5434 86693f a3834f')

SIDES = ('front', 'back', 'left', 'right')


def mat(cols, seed=0, s=2, grad=.25, lo=.12, hi=.95):
    """A paint: q the point, f the face, i and j the column and row on it (W by Hh)."""
    def f(q, face, i, j, W, Hh):
        t = lo + (hi - lo) * noise(q, s, seed)
        t += grad * (.5 - j / max(1, Hh - 1)) if face in SIDES and Hh > 1 else (.12 if face == 'top' else -.25)
        return ramp(cols, max(0, min(.999, t)))
    return f


bone, skin, dark = mat(BONE, 1), mat(SKIN, 2), mat(DARK, 3)
dirt, root, gore, leath = mat(DIRT, 6, 2, .1), mat(ROOT, 7), mat(GORE, 8), mat(LEATH, 9)
linen0 = mat(LINEN, 4)


def cloth(cols, seed=5):
    b = mat(cols, seed, 2, .2)

    def f(q, face, i, j, W, Hh):
        k = int(math.floor(q[0] + q[2] + 20)) % 3
        return tuple(v * (.84 if k == 0 else 1.0) for v in b(q, face, i, j, W, Hh))
    return f


def rag(base, depth=3, seed=0):
    """A torn hem: the last rows eaten away."""
    def f(q, face, i, j, W, Hh):
        if face in ('top', 'bottom'):
            return base(q, face, i, j, W, Hh) if face == 'top' else None
        cut = int(H(math.floor(q[0]), math.floor(q[2]), seed) * (depth + 1))
        if j >= Hh - cut:
            return None
        c = base(q, face, i, j, W, Hh)
        return tuple(v * .75 for v in c) if j == Hh - cut - 1 else c
    return f


def linen(q, face, i, j, W, Hh):
    k = (math.floor(q[1] + 40) + (i // 3 if face in ('front', 'back') else 0)) % 3
    return tuple(v * (.72 if k == 0 else 1) for v in linen0(q, face, i, j, W, Hh))


def wood(q, face, i, j, W, Hh):
    x = math.floor(q[0] + 30)
    c = ramp(WOOD, min(.99, (.3 + .5 * H(x, 1) + .25 * H(x, math.floor(q[1] + 40) // 3)) * .95))
    return tuple(v * .6 for v in c) if x % 4 == 0 else c


def rust(q, face, i, j, W, Hh):
    if noise(q, 2, 31) > .70:
        return ramp(ORANGE, noise(q, 1, 32))
    return mat(RUST, 30, 2, .3)(q, face, i, j, W, Hh)


def patchy(q, face, i, j, W, Hh):
    if (face == 'top' or j < 1) and noise(q, 2, 47) > .42:
        return ramp(MOSS, noise(q, 1, 48))
    if H(math.floor(q[0]), math.floor(q[1]), math.floor(q[2]), 46) < .07:
        return 134, 128, 116
    return dirt(q, face, i, j, W, Hh)


def art(rows, base, on=('front',), **extra):
    """Hand-drawn rows laid over a base; '.' leaves the base, ' ' cuts a hole."""
    pal = {**P, **extra}

    def f(q, face, i, j, W, Hh):
        if face in on and j < len(rows) and i < len(rows[j]):
            ch = rows[j][i]
            if ch == ' ':
                return None
            if ch != '.':
                return pal[ch]
        return base(q, face, i, j, W, Hh)
    return f


P = {'#': (24, 16, 20), 'o': (44, 30, 34), 'b': BONE[3], 'B': BONE[4], 'd': BONE[1], 's': SKIN[1], 'S': SKIN[3], 'x': SKIN[0],
     'g': (92, 34, 30), 't': (232, 222, 190), 'T': (170, 150, 112), 'm': (120, 30, 26)}


def none(*a):
    return None


# ---------------------------------------------------------------- the pieces
class Part:
    """A model part: where it hangs, how it's turned (degrees), its boxes and what hangs from it."""
    def __init__(self, name, pivot=(0, 0, 0), rot=(0, 0, 0)):
        self.name, self.pivot, self.rot, self.boxes, self.kids = name, pivot, rot, [], []

    def part(self, name, pivot=(0, 0, 0), rot=(0, 0, 0)):
        kid = Part(name, pivot, rot)
        self.kids.append(kid)
        return kid

    def box(self, origin, dims, paint, grow=0.0):
        """grow: how much further out the box is drawn than its size (one number, or one an axis)."""
        grow = grow if isinstance(grow, tuple) else (grow,) * 3
        assert all(d == int(d) and d > 0 for d in dims), (self.name, dims)
        self.boxes.append([origin, dims, paint, grow, None])
        return self


# a sheet of cloth: a box one pixel thick drawn nearly flat
FLAT = -.45


def rig():
    root = Part('root')
    return (root, root.part('head'), root.part('body'), root.part('right_arm', (-5, 2, 0)), root.part('left_arm', (5, 2, 0)),
            root.part('right_leg', (-1.9, 12, 0)), root.part('left_leg', (1.9, 12, 0)))


def starveling(land):
    """What a zombie comes to when the flesh is gone: open ribs, a hung jaw, arms of bare bone too long for it."""
    r, h, b, ra, la, rl, ll = rig()
    robe_colour, dark_colour, trim = old.TYPES[land]
    robe = cloth([old.shade(robe_colour, k) for k in (.55, .72, .88, 1.0)], 5)
    under = cloth([old.shade(dark_colour, k) for k in (.6, .8, 1.0)], 66)
    sash = mat([old.shade(trim, k) for k in (.6, .78, .92)], 14)
    # the hole behind the teeth, and the jaw hung open to one side
    h.box((-3, -2, -3), (6, 1, 6), dark)
    j = h.part('jaw', (0, -1.1, 1), (13, 0, -7))
    j.box((-3, 0, -5.2), (6, 2, 1), art(["tTxTtT", "SbSbbS"], skin, ('front', 'back')))
    j.box((-3.4, 0, -4.2), (1, 2, 5), skin).box((2.4, 0, -4.2), (1, 2, 5), skin).box((-2.4, 1, -4.2), (5, 1, 4), gore, (-.1, 0, 0))
    # lank hair down its back
    hair = rag(mat(hexs('2f2a28 45403c 5c5650'), 20, 1, .2), 5, 21)
    h.box((-4, -7, 3.6), (8, 9, 1), hair, .1).box((-4.55, -7, 0), (1, 7, 4), hair, 0).box((3.55, -7, 1), (1, 8, 3), hair, 0)
    # inside the ribs: the spine, what is left of the heart, the hips
    b.box((-1, 0, .6), (2, 10, 1), art(["db", "xd"] * 5, bone, SIDES))
    b.box((-2.6, 3.4, -.9), (2, 3, 2), art(["gm", "mg", "gg"], gore)).box((-2.1, 6.4, -.4), (1, 3, 1), gore)
    b.box((-3.6, 10, -1.6), (7, 2, 3), bone).box((-4, 9.6, -2), (8, 1, 4), sash, .35)
    b.part('skirt_front', (0, 10.4, -2.3), (-6, 0, 0)).box((-1.5, 0, 0), (5, 8, 1), rag(robe, 4, 51), (0, 0, FLAT))
    b.part('skirt_back', (0, 10.4, 1.9), (9, 0, 0)).box((-4, 0, 0), (8, 9, 1), rag(robe, 6, 52), (0, 0, FLAT))
    b.part('skirt_side', (4.0, 10.4, 0), (0, 0, -7)).box((0, 0, -2), (1, 8, 4), rag(robe, 5, 53), (FLAT, 0, 0))
    b.part('sash_end', (-2.6, 10.4, -2.6), (-8, 0, 6)).box((-1, 0, 0), (2, 6, 1), rag(sash, 2, 54), (0, 0, FLAT))
    # the right arm: bare bone to the fingertips
    ra.box((-2.4, -2, -1.5), (3, 2, 3), bone).box((-1.8, 0, -1), (2, 5, 2), bone, -.05).box((-2.3, 4.6, -1), (3, 1, 2), bone)
    ra.box((-2.2, 5.6, -.5), (1, 6, 1), bone).box((-.3, 5.6, -.5), (1, 6, 1), mat(BONE, 17, 2, .2, .0, .7))
    ra.box((-2.4, 11.4, -1.1), (3, 1, 2), bone)
    knuckles = art([".", "d", ".", "d", "B"], bone, SIDES)
    for x, z, n in ((-2.5, -.9, 4), (-1.2, -1.1, 5), (.1, -.8, 4)):
        ra.box((x, 12.4, z), (1, n, 1), knuckles, -.05)
    # the left: a torn sleeve and a withered forearm
    la.box((-1, -2, -2), (4, 6, 4), rag(robe, 2, 61), .15).box((-.5, 3, -1.5), (3, 6, 3), skin, -.1)
    la.box((-.5, 9, -1.5), (3, 2, 3), mat(SKIN, 18, 2, .3, 0, .6), -.05)
    for x, n in ((-.5, 3), (.55, 4), (1.6, 3)):
        la.box((x, 11, -1.2), (1, n, 1), mat(SKIN, 19, 1, .3, 0, .6), -.05)
    # the legs: a shin of bone and one of dried skin, under what is left of the trousers
    rl.box((-1.5, 3, -1.5), (3, 2, 3), bone, -.1).box((-1, 5, -1), (2, 6, 2), bone, -.05).box((-1.5, 11, -3), (3, 1, 5), bone)
    ll.box((-1.5, 4, -1.5), (3, 7, 3), rag(under, 2, 67), -.05).box((-1.5, 7, -1.5), (3, 4, 3), skin, -.15)
    ll.box((-1.5, 11, -3), (3, 1, 5), mat(SKIN, 68, 2, .3, 0, .6))
    return r


def gravebound():
    """Dug itself out in its winding sheet, the lid of its coffin still roped to its back."""
    r, h, b, ra, la, rl, ll = rig()
    cap = h.part('cap')
    cap.box((-3, -10, -3), (6, 2, 7), patchy, .4).box((-4, -9, -4), (6, 1, 8), patchy, .6)
    for k, (x, n, a) in enumerate(((-4, 7, 3), (-2.4, 4, -4), (2.6, 6, 2), (3.4, 3, -6))):
        cap.part('root%d' % k, (x, -8, -5.2), (3, 0, a)).box((0, 0, 0), (1, n, 1), rag(root, 1, 72 + k), (0, 0, -.2))

    def tuft(q, face, i, j, W, Hh):
        if face not in ('front', 'back') or j < int(H(i if face == 'front' else W - 1 - i, W, 91) * Hh):
            return None
        return ramp(MOSS, .3 + .7 * H(i, j, 3))
    for k, (x, z, y, w) in enumerate(((-1, -1, -15, 4), (1.8, 1.5, -14.4, 3))):
        for n, turn in enumerate((45, -45)):
            cap.part('tuft%d_%d' % (k, n), (x, y, z), (0, turn, 0)).box((-w / 2, 0, -.5), (w, 5, 1), tuft, (0, 0, FLAT))
    h.box((-1, -3.6, -4.9), (2, 2, 1), art(["Ss", "sx"], skin))
    # the grave's earth, still heaped on it
    b.box((-5, -1.2, -3), (10, 3, 6), patchy, (.5, 0, 0)).box((-4.4, 1.6, -2.6), (5, 2, 5), dirt)
    b.part('sheet').box((-4, 9, -2), (8, 5, 4), rag(linen, 3, 75), .3)
    lid = b.part('lid', (0, -1.5, 4.3), (5, 0, -6))
    rope = mat(ROPE, 81, 1, 0)
    ropes = b.part('ropes')
    ropes.part('rope0', (0, 5.2, -2.7), (0, 0, 38)).box((-6, -.5, 0), (12, 1, 1), rope, (0, 0, -.15))
    ropes.part('rope1', (0, 8.4, -2.7), (0, 0, -8)).box((-4.5, -.5, 0), (9, 1, 1), rope, (0, 0, -.15))
    ropes.box((-4.7, 7.4, -2), (1, 1, 5), rope).box((3.7, 8.2, -2), (1, 1, 5), rope)

    def nails(q, face, i, j, W, Hh):
        return (70, 66, 64) if face in ('back', 'front') and i in (1, W - 2) and j % 5 == 2 else wood(q, face, i, j, W, Hh)
    # six-sided, in widths
    lid.box((-4, -13, 0), (8, 4, 1), nails, (0, 0, .2)).box((-5, -9, 0), (10, 5, 1), nails, (.5, 0, .2))
    lid.box((-6, -4, 0), (12, 7, 1), nails, (.5, 0, .2)).box((-5, 3, 0), (10, 6, 1), nails, (.5, 0, .2))
    lid.box((-4, 9, 0), (8, 7, 1), rag(nails, 2, 84), (.5, 0, .2))
    lid.box((-6, -1.8, .9), (12, 2, 1), rust, (.7, -.2, -.2)).box((-5, 5.4, .9), (10, 2, 1), rust, (.7, -.2, -.2))
    lid.box((-1.5, -8, .9), (3, 3, 1), rust, (0, 0, -.1))
    for k, (y, a) in enumerate(((2.5, 20), (7, -25))):
        lid.part('moss%d' % k, (-3 + 5 * k, y, 1.1), (0, 0, a)).box((-1.5, -2, 0), (3, 2, 1), mat(MOSS, 42, 1, 0), (0, 0, -.2))
    # a root grown round one arm, earth and a loose end of the sheet on the other
    for k in range(4):
        def grown(q, face, i, j, W, Hh, k=k):
            return root(q, face, i, j, W, Hh) if face in SIDES and H(i // 2, k, ord(face[0])) > .25 else None
        ra.box((-3, -.5 + k * 2.3, -2), (4, 1, 4), grown, (.4, 0, .4))
    la.box((-1, -2.6, -2), (4, 3, 4), patchy, (.4, 0, .4))
    la.part('wrap', (1, 7, -2.6), (6, 0, 4)).box((0, 0, 0), (2, 7, 1), rag(linen, 3, 87), (0, 0, FLAT))
    rl.box((-2, 9, -3), (4, 3, 6), dirt, (.4, 0, -.2))
    ll.box((-2, 10, -3), (4, 2, 5), dirt, (.4, 0, 0))
    # a little dead flower on the shoulder
    b.part('flower', (-3.6, -1.4, -1.4), (0, 30, 8)).box((-1.5, -5, -.5), (3, 5, 1),
        art([".r.", "rcr", " g ", " g ", " g "], none, ('front', 'back'), r=(150, 52, 60), c=(214, 178, 84), g=(86, 110, 50)), (0, 0, FLAT))
    return r


def soldier():
    """Died armed and got up so: rusted helm, a torn tabard, half a shield and the spear that killed it."""
    r, h, b, ra, la, rl, ll = rig()
    helm = h.part('helm')

    def bowl(q, face, i, j, W, Hh):
        return tuple(v * (.62 if j == Hh - 1 and face in SIDES else 1) for v in rust(q, face, i, j, W, Hh))
    helm.box((-4, -9, -4), (8, 5, 8), bowl, .55).box((-3, -11, -3), (6, 2, 6), rust, .4).box((-.5, -12.2, -.5), (1, 1, 1), rust, .2)
    helm.box((-4, -5.2, -4), (8, 1, 8), mat(RUST, 37, 1, 0, .45, 1), (.85, .1, .85))
    helm.box((-.5, -4.6, -5.2), (1, 3, 1), mat(RUST, 38, 1, .2, .3, 1), .12)

    def tab(q, face, i, j, W, Hh):
        one, two = ((RED, BLUE), (OCHRE, PANTS), (GREEN, CREAM))[VARIANT[0]]
        return mat(one if (q[0] < 0) != (q[1] > 6) else two, 91, 2, .2)(q, face, i, j, W, Hh)

    def tabard(q, face, i, j, W, Hh):
        if face in ('left', 'right'):
            return None
        if face == 'front' and (i, j) in ((5, 3), (5, 4), (6, 4), (4, 4), (5, 5)):
            return 70, 18, 20
        return tab(q, face, i, j, W, Hh)
    coat = b.part('coat')
    coat.box((-4, 0, -2), (8, 11, 4), tabard, (-.2, .3, .3))
    coat.part('tab_front', (0, 11, -2.6), (-7, 0, 0)).box((-4, 0, 0), (8, 7, 1), rag(tab, 5, 95), (-.4, 0, FLAT))
    coat.part('tab_back', (0, 11, 1.7), (8, 0, 0)).box((-4, 0, 0), (8, 8, 1), rag(tab, 5, 96), (-.4, 0, FLAT))
    coat.box((-4, 9.4, -2), (8, 2, 4), art(["........", "...TT..."], leath, T=(150, 120, 62)), .5)
    coat.box((-3, -1, -2.6), (6, 2, 5), rust, .1)
    # what killed it, still in it
    shaft = mat(WOOD, 97, 1, 0)
    spear = b.part('spear', (.4, 4.6, 0), (14, 16, 0))
    spear.box((-.5, -.5, -11), (1, 1, 22), shaft, (.15, .15, 0)).box((-1, -1, 11), (2, 2, 1), leath)
    spear.box((-1.5, -.5, 12), (3, 1, 3), rust, (0, -.2, 0)).box((-.5, -.5, 15), (1, 1, 2), rust, (0, -.2, 0))

    def fletch(faces):
        def f(q, face, i, j, W, Hh):
            return ((196, 190, 176) if (i + j) % 2 else (150, 60, 50)) if face in faces else None
        return f
    for k, (x, y, z, rx, ry) in enumerate(((-2.4, 2.6, 2, -20, 18), (2.6, 7.2, 2, 14, -12), (-1.2, 8, 2, -8, 30))):
        a = b.part('arrow%d' % k, (x, y, z), (rx, ry, 0))
        a.box((-.5, -.5, 0), (1, 1, 7), shaft, (-.2, -.2, 0))
        a.box((-1, -.5, 5), (2, 1, 2), fletch(('top', 'bottom')), (0, FLAT, .3)).box((-.5, -1, 5), (1, 2, 2), fletch(('left', 'right')), (FLAT, 0, .3))
    plate = ra.part('plate')
    plate.box((-3, -3, -2), (4, 3, 4), rust, (.6, .1, .6)).box((-3, -.4, -2), (4, 2, 4), rust, (.7, -.1, .4))
    ra.part('bracer').box((-3, 4, -2), (4, 3, 4), leath, .25)
    la.part('mail').box((-1, -2.4, -2), (4, 3, 4), mat(RUST, 34, 1, .2, 0, .6), .3)

    def split(q, face, i, j, W, Hh):
        y, z = q[1], q[2]
        far = math.hypot(y, z)
        if far > 7.1 or (z > 1.2 + .8 * math.sin(y * 1.7) and y < 3):
            return None
        if far > 6:
            return rust(q, face, i, j, W, Hh)
        if far < 1.9:
            return mat(RUST, 36, 1, .2, .4, 1)(q, face, i, j, W, Hh)
        one = ((RED, OCHRE, GREEN)[VARIANT[0]]) if (y < 0) != (z < 0) else CREAM
        return tuple(v * (.62 if math.floor(z + 20) % 4 == 0 else 1) for v in mat(one, 93, 2, 0)(q, face, i, j, W, Hh))
    la.part('shield', (3.3, 5, 0)).box((0, -7, -7), (1, 14, 14), split).box((.8, -1.5, -1.5), (1, 3, 3), rust)
    rl.part('greave').box((-2, 2, -2.5), (4, 5, 1), rust, .2)
    return r


# which colours a soldier fought in (set while its sheet is painted)
VARIANT = [0]


# ---------------------------------------------------------------- the skins
def face_of(face, c, r, W, Hh):
    """A sheet's column and row on a face, as the paints count them (i from the high x or z, and the ends seen from above)."""
    return (W - 1 - c, r) if face in SIDES else (c, Hh - 1 - r)


def points(origin, dims):
    """Every pixel of a box's sheet: (face, x, y from the box's corner of the sheet, i, j, W, Hh, the point it lies at)."""
    w, h, d = (int(v) for v in dims)
    for face, (u, v, fw, fh) in old.faces(0, 0, w, h, d).items():
        for r in range(fh):
            for c in range(fw):
                i, j = face_of(face, c, r, fw, fh)
                x, y, z = origin
                q = {'front': (x + w - i - .5, y + j + .5, z + .5), 'back': (x + i + .5, y + j + .5, z + d - .5),
                     'right': (x + .5, y + j + .5, z + i + .5), 'left': (x + w - .5, y + j + .5, z + d - i - .5),
                     'top': (x + i + .5, y + .5, z + j + .5), 'bottom': (x + i + .5, y + h - .5, z + j + .5)}[face]
                yield face, u + c, v + r, i, j, fw, fh, q


def stamp(img, at, origin, dims, paint):
    px = img.load()
    for face, x, y, i, j, W, Hh, q in points(origin, dims):
        c = paint(q, face, i, j, W, Hh)
        if c is not None:
            px[at[0] + x, at[1] + y] = tuple(max(0, min(255, int(k))) for k in c[:3]) + (255,)


HEAD, HAT, BODY, ARM, LEG = ((0, 0), (-4, -8, -4), (8, 8, 8)), ((32, 0), (-4, -8, -4), (8, 8, 8)), ((16, 16), (-4, 0, -2), (8, 12, 4)), \
    ((40, 16), (-3, -2, -2), (4, 12, 4)), ((0, 16), (-2, 0, -2), (4, 12, 4))


def shifted(paint, by):
    """The same paint on another of a body's looks."""
    return lambda q, *a: paint((q[0] + by * 17, q[1], q[2] + by * 29), *a)


def gravebound_skin(v):
    img = Image.new('RGBA', (64, 64))
    wound = shifted(linen, v)
    shroud = art([["........", ".xxxxxx.", "xSsSSsSx", "s##ss##s", "S##SS##s", "xsSssSsx", ".x####x.", "..xxxx.."],
                  ["........", "xx......", "xSs.....", "s##ss##s", "S##Sx##s", "xsSssSx.", "xSt#Tt..", ".xTtTx.."],
                  ["........", "........", ".....sSx", "xxxxs##s", "x##xS##s", ".xxsssSx", "..x###x.", "........"]][v], wound)
    stamp(img, *HEAD, shroud)

    def veil(q, face, i, j, W, Hh):
        return None if face in ('front', 'top', 'bottom') else rag(wound, 3, 71 + v)(q, face, i, j, W, Hh)
    stamp(img, *HAT, veil)
    stamp(img, *BODY, wound)
    stamp(img, *ARM, lambda q, f, i, j, W, Hh: (skin if f == 'bottom' or f != 'top' and j >= 8 + int(H(i, v, ord(f[0])) * 2) else wound)(q, f, i, j, W, Hh))
    stamp(img, *LEG, lambda q, f, i, j, W, Hh: (dirt if f == 'bottom' or f != 'top' and j >= 9 + int(H(i, v, ord(f[0])) * 2) else wound)(q, f, i, j, W, Hh))
    return img


def soldier_skin(v):
    img = Image.new('RGBA', (64, 64))
    flesh = shifted(skin, v)
    face = [["........", "........", "........", "s##xx##s", "S##ss##x", "x.o##o.s", ".x#Tt#x.", "..xxxx.."],
            ["........", "........", "xx......", "x##xx##s", "s##Ss##x", "gm.##..s", "mgx#t#s.", ".gxxxx.."],
            ["........", "........", "........", "s##xx#x.", "S##ssbx.", "x.o##bb.", ".#tTtT#.", "..####.."]][v]
    stamp(img, *HEAD, art(face, flesh))

    def coif(q, f, i, j, W, Hh):
        if f in ('top', 'bottom', 'front') or j < 4 or f == 'right' and i < 3 or f == 'left' and i > 4:
            return None
        return (96, 84, 76) if (i + j) % 2 else (46, 40, 40)
    stamp(img, *HAT, coif)

    def quilt(q, f, i, j, W, Hh):
        k = .7 if (i + j) % 4 == 0 or (i - j) % 4 == 0 else 1
        return tuple(c * k for c in shifted(mat(CREAM, 90, 2, .1), v)(q, f, i, j, W, Hh))
    stamp(img, *BODY, quilt)
    stamp(img, *ARM, lambda q, f, i, j, W, Hh: (flesh if f == 'bottom' or f != 'top' and j >= 8 else quilt)(q, f, i, j, W, Hh))
    pants, boots = cloth(PANTS, 101 + v), mat(LEATH, 100 + v)
    stamp(img, *LEG, lambda q, f, i, j, W, Hh: (boots if f == 'bottom' or f != 'top' and j >= 8 else pants)(q, f, i, j, W, Hh))
    return img


def starveling_skin(place, land, v):
    """gen_old_dead's last stage of rot, the flesh gone from it: bare teeth over a hung jaw, one side open ribs, and arms
    and shins cut away (they're pieces, thin as bone)."""
    img = old.risen(place, land, 2, v)
    px = img.load()
    wipe = lambda x, y: px.__setitem__((x, y), (0, 0, 0, 0))
    hems = [4 + int(H(k, v, len(land)) * 3) for k in range(16)]
    for face, x, y, i, j, W, Hh, q in points(HEAD[1], HEAD[2]):
        c = i if face in ('front', 'right') else W - 1 - i
        if face == 'bottom':
            wipe(x, y)
        elif face == 'front' and j == 6:
            px[x, y] = ((232, 222, 190), (188, 168, 126))[i % 2] + (255,) if 0 < i < 7 and (i + v) % 5 else (24, 16, 20, 255)
        elif face in ('front', 'left', 'right') and j == 7 and (face == 'front' or c < 5):
            wipe(x, y)
    for face, x, y, i, j, W, Hh, q in points(BODY[1], BODY[2]):
        x, y = x + 16, y + 16
        if q[0] > 0 or face in ('top', 'bottom'):
            # the clothed side, holed
            if face in SIDES and 1 < j < 9 and H(i // 2, j // 2, v, ord(face[0])) < .1:
                wipe(x, y)
            continue
        if face in SIDES and 1 < j < 11:
            if j < 9 and j % 2 == 0 and not (face == 'front' and q[0] > -1 and j > 5):
                px[x, y] = tuple(bone(q, face, i, j, W, Hh)) + (255,)
            else:
                wipe(x, y)
    for y in range(16, 32):
        for x in range(40, 56):
            wipe(x, y)
    for face, x, y, i, j, W, Hh, q in points(LEG[1], LEG[2]):
        if face == 'bottom' or face in SIDES and j >= hems[SIDES.index(face) * 4 + i]:
            wipe(x, y + 16)
    return img


# ---------------------------------------------------------------- where it rose
# the colour its place washes it in, how much, and what lies on it
WASH = {
    'plain': None,
    'dried': ((196, 152, 98), .55, None),
    'bloated': ((132, 124, 136), .55, None),
    'pale': ((206, 206, 212), .65, None),
    'frostbitten': ((142, 176, 204), .5, (214, 232, 242)),
}


def wash(img, boxes, place, share):
    """The place's colour over a sheet (share of it); boxes, (at, dims) on it, for the snow on what faces up."""
    if WASH[place] is None:
        return img
    target, k, snow = WASH[place]
    k *= share
    t = np.asarray(img).astype(float).copy()
    lum = t[..., :3].mean(-1, keepdims=True) / 150
    red = (t[..., 0] > t[..., 1] * 1.9)[..., None]
    t[..., :3] = np.where(red, t[..., :3] * .85, t[..., :3] * (1 - k) + np.clip(lum * np.array(target), 0, 255) * k)
    if snow:
        for n, (at, dims) in enumerate(boxes):
            for face, x, y, i, j, W, Hh, q in points((0, 0, 0), dims):
                p = .8 if face == 'top' else 0 if face == 'bottom' else .45 if j == 0 else .04
                if t[at[1] + y, at[0] + x, 3] and H(i, j, n, ord(face[0])) < p:
                    t[at[1] + y, at[0] + x, :3] = snow
    return Image.fromarray(np.clip(t, 0, 255).astype(np.uint8), 'RGBA')


# ---------------------------------------------------------------- the pieces' sheet
def boxes_of(part):
    for b in part.boxes:
        yield b
    for k in part.kids:
        yield from boxes_of(k)


def pack(root):
    """Finds every box its place on the sheet: the tallest first, in rows."""
    x = y = row = 0
    for b in sorted(boxes_of(root), key=lambda b: (-(b[1][1] + b[1][2]), -(b[1][0] + b[1][2]))):
        w, h = 2 * (b[1][0] + b[1][2]), b[1][1] + b[1][2]
        if x + w > SHEET:
            x, y, row = 0, y + row, 0
        assert y + h <= SHEET_HIGH, "the sheet is full"
        b[4] = (x, y)
        x, row = x + w, max(row, h)
    return y + row


def gear(root, place, share):
    img = Image.new('RGBA', (SHEET, SHEET_HIGH))
    for origin, dims, paint, grow, at in boxes_of(root):
        stamp(img, at, origin, dims, paint)
    return wash(img, [(b[4], b[1]) for b in boxes_of(root)], place, share)


# ---------------------------------------------------------------- the Java
def num(v):
    return repr(round(float(v), 4)) + 'F'


def java(bodies):
    lines = ["package com.jaymoskingdoms.client;", "", "import net.minecraft.client.model.geom.ModelPart;", "import net.minecraft.client.model.geom.PartPose;",
             "import net.minecraft.client.model.geom.builders.CubeDeformation;", "import net.minecraft.client.model.geom.builders.CubeListBuilder;",
             "import net.minecraft.client.model.geom.builders.LayerDefinition;", "import net.minecraft.client.model.geom.builders.MeshDefinition;",
             "import net.minecraft.client.model.geom.builders.PartDefinition;", "",
             "/** The risen bodies' pieces ({@link RisenBodyLayer}). Written by kingdoms/tools/gen_risen_bodies.py: change them there. */",
             "final class RisenBodyShapes {", "\tprivate RisenBodyShapes() {", "\t}", "",
             "\tprivate static PartPose at(float x, float y, float z, float xDegrees, float yDegrees, float zDegrees) {",
             "\t\treturn PartPose.offsetAndRotation(x, y, z, (float) Math.toRadians(xDegrees), (float) Math.toRadians(yDegrees), (float) Math.toRadians(zDegrees));",
             "\t}"]
    for name, (root, doc) in bodies.items():
        lines += ["", "\t/** %s */" % doc, "\tstatic ModelPart %s() {" % name, "\t\tMeshDefinition mesh = new MeshDefinition();",
                  "\t\tPartDefinition root = mesh.getRoot();"]

        def go(part, var):
            kids = list(part.kids) + ([Part('hat')] if part.name == 'head' else [])
            for k in kids:
                pose = "PartPose.ZERO" if not any(k.pivot) and not any(k.rot) else "at(%s)" % ", ".join(num(v) for v in (*k.pivot, *k.rot))
                cubes = "CubeListBuilder.create()"
                for o, d, paint, g, at in k.boxes:
                    grow = "" if not any(g) else ", new CubeDeformation(%s)" % (num(g[0]) if g[0] == g[1] == g[2] else ", ".join(num(v) for v in g))
                    cubes += "\n\t\t\t.texOffs(%d, %d).addBox(%s%s)" % (at[0], at[1], ", ".join(num(v) for v in (*o, *d)), grow)
                held = k.kids or k.name == 'head'
                lines.append("\t\t%s%s.addOrReplaceChild(\"%s\", %s%s, %s);" % ("PartDefinition %s = " % k.name if held else "", var, k.name, cubes,
                                                                              "" if not k.boxes else "\n\t\t\t", pose))
                go(k, k.name)
        go(root, "root")
        lines += ["\t\treturn LayerDefinition.create(mesh, %d, %d).bakeRoot();" % (SHEET, SHEET_HIGH), "\t}"]
    return "\n".join(line.replace("\n\t\t\t, ", ",\n\t\t\t") for line in lines) + "\n}\n"


def save(img, *path):
    path = os.path.join(OUT, *path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


MAIN = [(b[0], b[2]) for b in (HEAD, HAT, BODY, ARM, LEG)]


def main():
    g, s = gravebound(), soldier()
    print("sheets filled to", pack(g), pack(s), end=" ")
    for place in old.PLACES:
        for v in range(VARIANTS):
            save(wash(gravebound_skin(v), MAIN, place, 1), "gravebound", "%s_%d.png" % (place, v))
            save(wash(soldier_skin(v), MAIN, place, .7), "soldier", "%s_%d.png" % (place, v))
            VARIANT[0] = v
            save(gear(s, place, .45), "soldier", "%s_%d_gear.png" % (place, v))
        save(gear(g, place, .9), "gravebound", "%s_gear.png" % place)
        for land in old.PLACE_LANDS[place]:
            t = starveling(land)
            pack(t)
            save(gear(t, place, .6), "starveling", place, "%s_gear.png" % land)
            for v in range(VARIANTS):
                save(starveling_skin(place, land, v), "starveling", place, "%s_%d.png" % (land, v))
    t = starveling("plains")
    print(pack(t))
    with open(JAVA, "w", encoding="utf-8", newline="\n") as f:
        f.write(java({"gravebound": (g, "The coffin lid and its ropes, the grave's earth and roots."),
                      "starveling": (t, "Bare arms and shins, the hung jaw, the spine in the open ribs."),
                      "soldier": (s, "The helm, tabard, plates and half shield, and what killed it.")}))
    for name, base, spot in (("gravebound", (179, 167, 137), (96, 70, 48)), ("starveling", (205, 187, 143), (92, 34, 30)), ("fallen_soldier", (124, 51, 48), (111, 90, 78))):
        vanilla_egg.save(os.path.join(ASSETS, "textures", "item", name + "_spawn_egg.png"), base, spot)


if __name__ == "__main__":
    main()

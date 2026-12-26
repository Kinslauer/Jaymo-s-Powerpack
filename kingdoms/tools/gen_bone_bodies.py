"""Four bodies of their own for skeletons (Andy, 2026-12-25): Cavegrown, Ragbones, the Bronze Guard and the Stagbone.

Made as the risen dead's are (gen_risen_bodies.py, whose paints and pieces these use): each is the game's own skeleton with
pieces hung on it (client/BoneBodyLayer), so whatever poses, cuts or breaks a skeleton does the same to these.

Writes, under textures/entity/bone_bodies/<body>/:
  <place>_<variant>_gear.png   the pieces' sheet (128 by 64). A place is plain, or whose colours it has: frosted (a stray's),
                               mossy (a bogged's) or dried (a parched's). Ragbones is only ever plain.
  <place>_<variant>.png        the bones' own skin in the game's skeleton layout (64 by 32), for the Cavegrown and Ragbones;
                               the other two are drawn on the game's own bones.
Also the spawn eggs' textures, and the pieces themselves as Java (client/BoneBodyShapes.java, never edited by hand).

    python3 kingdoms/tools/gen_bone_bodies.py
"""
import math
import os

from PIL import Image

import gen_risen_bodies as g
from gen_risen_bodies import (BONE, FLAT, GORE, H, LEATH, Part, SIDES, SKIN, WOOD, art, bone, cloth, dark, gore, hexs, leath, mat, noise, rag, ramp,
                              stamp, wash)

OUT = os.path.join(g.ASSETS, "textures", "entity", "bone_bodies")
JAVA = os.path.join(os.path.dirname(g.JAVA), "BoneBodyShapes.java")
VARIANTS = 3
# the colours each kind of skeleton washes a body in (gen_risen_bodies.py's, and a bog's moss)
g.WASH['mossy'] = ((112, 122, 78), .55, (84, 104, 48))
PLACES = {'plain': 'plain', 'frosted': 'frostbitten', 'mossy': 'mossy', 'dried': 'dried'}
# which of a body's looks is being painted
LOOK = [0]

STONE, CALCITE = hexs('4f4a44 625c54 777066 8d857a a69d90'), hexs('7d7463 978c78 b0a58e c8bda5 dcd2ba')
CRYSTAL = [hexs('4a2f6e 6b46a0 8f66c8 b893e6 e0c8fa'), hexs('2b5a63 3f8590 62b0b4 96d6d2 d2f4ec'), hexs('7a5b22 a9812f d3ab4a ecd07e fbefc0')]
LICHEN = hexs('4f7a63 6fa386 93c9a4 c4eccb')
VERDIGRIS, BRONZE = hexs('2f4a42 41655a 568174 74a08f'), hexs('4b3420 6b4a2a 8a6235 a97d45')
CREST = [hexs('3d1416 5a1c1d 772a28 8f3b35'), hexs('22303f 31475c 45627a 5f7f94'), hexs('6b6353 8a806c a89d86 c4baa2')]
CAPE = [hexs('2a1f33 3a2b47 4b3859 5c476b'), hexs('35201a 4b2d23 633d2f 79503e'), hexs('24302a 33443a 455a4c 587060')]
CREAM = hexs('8a7c60 a3946f b7a881')
HIDE = [hexs('3c2a1f 523a2a 6a4c36 836248'), hexs('2b2724 3b3632 4f4842 645c54'), hexs('4a3a28 645039 80694c 9b8361')]
FUR = [hexs('4a3a2c 6a5440 8c7258 b09878'), hexs('3a3836 55524e 74706a 969189'), hexs('6a4a30 8c6644 ad865e cba67c')]
ANTLER = hexs('6b5238 85694a a3845f bfa27c')
ROBE = [hexs('3a2a26 4b372f 5c4539 6e5344'), hexs('3a3f2c 4c5239 606748 767d5a'), hexs('2f3540 3f4754 525c69 687381')]

stone, calcite = mat(STONE, 60, 2, .2), mat(CALCITE, 61, 2, .25)


def picked(colours, *a):
    """The look's own of several colours."""
    paints = [mat(c, *a) for c in colours]
    return lambda *q: paints[LOOK[0]](*q)


def bronze(q, face, i, j, W, Hh):
    if noise(q, 2, 21 + LOOK[0] * 5) > .56:
        return ramp(VERDIGRIS, noise(q, 1, 22))
    return mat(BRONZE, 20, 2, .3)(q, face, i, j, W, Hh)


def rig():
    root = Part('root')
    return (root, root.part('head'), root.part('body'), root.part('right_arm', (-5, 2, 0)), root.part('left_arm', (5, 2, 0)),
            root.part('right_leg', (-2, 12, 0)), root.part('left_leg', (2, 12, 0)))


# ---------------------------------------------------------------- the pieces
def cavegrown():
    """It lay in a cave so long that the stone grew over it. The crust comes off in three (crust0 to crust2, on every limb)."""
    r, h, b, ra, la, rl, ll = rig()

    def crystal(q, face, i, j, W, Hh):
        return ramp(CRYSTAL[LOOK[0]], min(.99, .25 + .6 * (1 - j / max(1, Hh)) + .3 * H(i, j, 5)))

    def spike(part, name, at, turn, tiers):
        """A stalagmite: tiers of (width, height), each narrower than the last."""
        k = part.part(name, at, turn)
        y = 0
        for w, tall in tiers:
            k.box((-w / 2, -y - tall, -w / 2), (w, tall, w), calcite)
            y += tall
    # over the skull
    c = h.part('head_crust0')
    spike(c, 'spike0', (-1.8, -8, 1), (-8, 0, -8), ((3, 3), (2, 3), (1, 2)))
    c = h.part('head_crust1')
    spike(c, 'spike1', (2, -8, -.5), (6, 0, 12), ((2, 2), (1, 3)))
    c.box((1.6, -9, 1.6), (3, 3, 3), calcite, .1)
    h.part('head_crust2').box((-4, -8, 2), (8, 6, 2), stone, .35)
    # crystal through one eye, and among the ribs
    for n, (at, turn, tall) in enumerate((((2.2, -3.6, -3.8), (62, 0, 18), 4), ((3, -3.2, -3.6), (74, 0, 40), 3), ((1.4, -4.4, -3.6), (48, 0, -12), 3))):
        h.part('crystal%d' % n, at, turn).box((-.5, -tall, -.5), (1, tall, 1), crystal)
    b.box((-3, 2, -1.5), (6, 6, 3), lambda *q: crystal(*q) if noise(q[0], 1, 77) > .55 else stone(*q), (0, 0, -.1))
    # over the back and shoulders
    c = b.part('body_crust0')
    spike(c, 'spike2', (-3, 1.5, 3), (-58, 0, -24), ((3, 3), (2, 3), (1, 3)))
    spike(c, 'spike3', (3.4, 1, 3), (-50, 0, 30), ((2, 3), (1, 3)))
    c = b.part('body_crust1')
    spike(c, 'spike4', (.6, 3, 3), (-72, 0, 4), ((3, 3), (2, 3), (1, 4)))
    spike(c, 'spike5', (-1.4, 7, 3), (-84, 0, -10), ((2, 2), (1, 2)))
    c.box((-3.5, 9.4, -2), (7, 2, 4), calcite, (.1, .1, .05))
    b.part('body_crust2').box((-5, -1.4, -2.5), (10, 3, 5), stone, .2).box((-3.6, 1, 1.6), (7, 6, 2), stone)
    # over the limbs
    ra.part('right_arm_crust1').box((-1.5, -2.6, -1.5), (3, 3, 3), stone, .1)
    c = la.part('left_arm_crust0')
    spike(c, 'spike6', (2, 1, 0), (0, 0, 60), ((2, 2), (1, 3)))
    la.part('left_arm_crust2').box((-1.6, -3, -2), (4, 4, 4), stone, (0, 0, -.1)).box((-1.5, 3, -1.5), (3, 7, 3), stone)
    ll.part('left_leg_crust1').box((-1.5, 4, -1.5), (3, 8, 3), stone)
    rl.part('right_leg_crust0').box((-1.5, 8, -1.5), (3, 4, 3), stone)
    # lichen that glimmers in the dark, hung off it
    lichen = rag(lambda q, f, i, j, W, Hh: ramp(LICHEN, min(.99, .2 + .7 * H(i, j, 9) + .2 * j / Hh)), 3, 8)
    for n, (part, at, w, tall) in enumerate(((b, (-4.2, 1, -2.7), 3, 5), (b, (1.4, 1.2, -2.7), 2, 4), (la, (-1, 1, -2.1), 3, 4))):
        part.part('lichen%d' % n, at, (4, 0, 0)).box((0, 0, 0), (w, tall, 1), lichen, (0, 0, FLAT))
    return r


def ragbones():
    """A zombie that has only just finished rotting: what's left of its hair, its insides and a villager's robe."""
    r, h, b, ra, la, rl, ll = rig()
    hair = rag(mat(hexs('2f2a28 45403c 5c5650'), 20, 1, .2), 5, 21)
    h.box((0, -8, -1), (4, 2, 5), mat(SKIN, 2), .3).box((-2, -8.6, 2), (6, 1, 2), hair, .3)
    h.box((-1.4, -8, 3.5), (5, 10, 1), hair, .1).box((3.5, -8, 0), (1, 8, 4), hair)
    h.box((-3.1, -4.1, -4.4), (2, 2, 1), art(["ew", "w#"], bone, e=(236, 238, 226), w=(206, 208, 186)), (-.2, -.2, -.1))
    b.box((-2.4, 2, -1), (3, 4, 2), gore).box((-.4, 6.4, -1), (3, 4, 2), gore)
    for n, (x, y, tall) in enumerate(((-1.8, 10, 5), (.8, 10.4, 3))):
        b.part('gut%d' % n, (x, y, -1.9), (-8, 0, 6 - 12 * n)).box((0, 0, 0), (1, tall, 1), gore)
    robe = [cloth(c, 5) for c in ROBE]
    robe = (lambda paints: lambda *q: paints[LOOK[0]](*q))(robe)
    trim = mat(hexs('54432c 6e5939 8c7248'), 14)
    coat = b.part('coat')
    coat.box((.4, -.4, -2), (4, 5, 4), rag(robe, 3, 31), .3).box((-4, 0, 1.6), (8, 11, 1), rag(robe, 5, 32), (0, 0, -.1)).box((-4, 9, -2), (8, 2, 4), trim, .35)
    coat.part('coat_front', (0, 10.6, -2.6), (-7, 0, 0)).box((-4, 0, 0), (5, 7, 1), rag(robe, 5, 51), (0, 0, FLAT))
    coat.part('coat_back', (0, 10.6, 1.8), (9, 0, 0)).box((-4, 0, 0), (8, 9, 1), rag(robe, 6, 52), (0, 0, FLAT))
    coat.part('coat_side', (3.8, 10.6, 0), (0, 0, -7)).box((0, 0, -2), (1, 8, 4), rag(robe, 5, 53), (FLAT, 0, 0))
    la.part('sleeve').box((-1, -2, -1.5), (3, 6, 3), rag(robe, 3, 61), .35)
    la.box((-1, 4, -1), (2, 3, 2), mat(SKIN, 18), .3)
    rl.part('hose').box((-1, 0, -1), (2, 6, 2), rag(cloth(hexs('2b2422 39302c 473c36'), 66), 3, 62), .5)
    ll.box((-1, 3, -1), (2, 4, 2), mat(SKIN, 19), .3)
    for arm in (ra, la):
        for k in range(2):
            arm.box((-1.05 + k * 1.1, 10, -1 + k * .4), (1, 3, 1), bone, -.05)
    return r


def bronze_guard():
    """A soldier far older than any kingdom: crested helm, breastplate, greaves, a cloak and a round shield."""
    r, h, b, ra, la, rl, ll = rig()
    helm = h.part('helm')
    helm.box((-4, -9, -4), (8, 4, 8), bronze, .5).box((-4, -5.2, -4), (8, 1, 8), bronze, .75)
    helm.box((-4.5, -4.8, -4.6), (2, 5, 3), bronze).box((2.5, -4.8, -4.6), (2, 5, 3), bronze).box((-.5, -4.4, -5.1), (1, 3, 1), bronze)
    helm.box((-4, -4.4, 2.6), (8, 4, 2), bronze, .2)
    plume = picked(CREST, 15, 1, .3)
    crest = helm.part('crest', (0, -9.4, 0))
    crest.box((-.5, -1, -4.5), (1, 1, 9), bronze)
    for z, tall in ((-4.2, 2), (-2.8, 3), (-1.4, 4), (0, 4), (1.4, 4), (2.8, 4), (4.2, 3)):
        crest.box((-.5, -1 - tall, z), (1, tall, 1), plume, (0, 0, .2))
    crest.box((-.5, -3.4, 5), (1, 6, 2), rag(plume, 2, 4), (0, 0, -.2))
    plate = b.part('plate')
    muscles = ["........", ".x....x.", ".VV..VV.", ".VV..VV.", "...xx...", ".V.xx.V.", "...xx...", ".xxxxxx."]
    plate.box((-4, .6, -2), (8, 8, 4), art(muscles, bronze, V=VERDIGRIS[3], x=BRONZE[0]), .45).box((-4, 8.6, -2), (8, 2, 4), leath, .4)
    front, back = plate.part('strips_front', (0, 10.4, -2.7), (-6, 0, 0)), plate.part('strips_back', (0, 10.4, 1.9), (7, 0, 0))
    for k in range(5):
        front.box((-4 + k * 1.75, 0, 0), (1, 5 - (k in (1, 3)), 1), art(["....", "....", "....", "VVVV"], leath, V=VERDIGRIS[2]), (.25, 0, FLAT + .15))
        back.box((-4 + k * 1.75, 0, 0), (1, 5 - (k in (0, 3)), 1), leath, (.25, 0, FLAT + .15))
    wool = [cloth(c, 12) for c in CAPE]
    wool = (lambda paints: lambda *q: paints[LOOK[0]](*q))(wool)
    plate.box((-4.5, -.6, -2.8), (9, 2, 6), wool, (.1, .1, -.2)).box((-3.4, .2, -3.2), (2, 2, 1), mat(hexs('8a6a2c b08a3c d2ac57'), 42, 1, 0))
    plate.part('cape', (0, .2, 2.6), (11, 0, 0)).box((-4.5, 0, 0), (9, 19, 1), rag(wool, 8, 41), (0, 0, -.25))
    ra.part('right_pauldron').box((-2, -2.6, -2), (4, 3, 4), bronze, .1).box((-1, 5, -1), (2, 4, 2), bronze, .4)
    la.part('left_pauldron').box((-2, -2.6, -2), (4, 3, 4), bronze, .1)
    rl.part('right_greave').box((-1, 5, -1), (2, 6, 2), bronze, .45)
    ll.part('left_greave').box((-1, 5, -1), (2, 6, 2), bronze, .45)

    def face(q, f, i, j, W, Hh):
        far = math.hypot(q[1], q[2])
        if far > 6.6 or q[1] > 3.2 and q[2] < -2.4:
            return None
        if far > 5.4:
            return bronze(q, f, i, j, W, Hh)
        if far < 1.8:
            return mat(BRONZE, 23, 1, 0, .4, 1)(q, f, i, j, W, Hh)
        ray = int((math.atan2(q[1], q[2]) + math.pi) / (math.pi / 4) + .5) % 2
        return mat(CREST[LOOK[0]][1:] if ray else CREAM if LOOK[0] < 2 else VERDIGRIS, 24, 2, 0)(q, f, i, j, W, Hh)
    la.part('shield', (1.6, 5, 0)).box((0, -6.5, -6.5), (1, 13, 13), face).box((.8, -1, -1), (1, 2, 2), bronze)
    return r


def stagbone():
    """A dead hunter in furs, a stag's skull and antlers over its own."""
    r, h, b, ra, la, rl, ll = rig()
    hide, fur, antler, stag = picked(HIDE, 70, 2, .2), picked(FUR, 71, 1, .2), mat(ANTLER, 73, 1, .25), mat(BONE, 72, 2, .25, .3, 1)
    helm = h.part('helm')
    k = helm.part('stag', (0, -7, -1), (-6, 0, 0))
    k.box((-3.5, -4, -3), (7, 5, 7), stag).box((-2.5, -2.6, -8), (5, 3, 5), art([".....", "#...#", "....."], stag))
    k.box((-1.5, -2, -10.6), (3, 2, 3), art(["#.#", "..."], stag))
    hollow = lambda *a: (24, 16, 20)
    k.box((-3.7, -3, -2.4), (1, 2, 2), hollow).box((2.7, -3, -2.4), (1, 2, 2), hollow)
    for side, name in ((-1, 'right'), (1, 'left')):
        a = k.part(name + '_antler', (side * 2.6, -3.6, 1), (-14, 0, side * 34)).box((-.5, -5, -.5), (1, 5, 1), antler, .1)
        up = a.part(name + '_beam', (0, -5, 0), (-6, 0, -side * 34)).box((-.5, -6, -.5), (1, 6, 1), antler)
        for n, (y, turn, tall) in enumerate(((-2.2, side * 52, 4), (-4.2, side * 40, 3))):
            up.part('%s_tine%d' % (name, n), (0, y, 0), (22, 0, turn)).box((-.5, -tall, -.5), (1, tall, 1), antler)
        a.part(name + '_brow', (0, -2.4, 0), (58, 0, 0)).box((-.5, -4, -.5), (1, 4, 1), antler)
    helm.box((-4, -8, -1), (8, 9, 5), rag(hide, 2, 33), .45)
    furs = b.part('furs')
    furs.box((-4.5, -1, -2.5), (9, 3, 5), fur, .3).box((-4.8, 1, -2.7), (3, 4, 1), rag(fur, 3, 35)).box((1.8, 1, -2.7), (3, 3, 1), rag(fur, 2, 36))
    furs.part('cape', (0, 1, 2.6), (8, 0, 0)).box((-5, 0, 0), (10, 14, 1), rag(hide, 7, 34), (0, 0, -.15))
    furs.box((-4, 9.4, -2), (8, 1, 4), leath, .4)
    front = furs.part('strips_front', (0, 10.2, -2.6), (-6, 0, 0)).box((-2.5, 0, 0), (5, 7, 1), rag(hide, 4, 37), (0, 0, FLAT))
    furs.part('strips_back', (0, 10.2, 1.8), (7, 0, 0)).box((-3, 0, 0), (6, 6, 1), rag(hide, 3, 38), (0, 0, FLAT))
    for n, x in enumerate((-2.6, -.4, 1.8)):
        front.part('charm%d' % n, (x, 0, -.6), (0, 0, (-6, 2, 8)[n])).box((0, 0, 0), (1, 3, 1), bone, -.1)

    def wrapped(q, face, i, j, W, Hh):
        return hide(q, face, i, j, W, Hh) if (j + i // 2) % 3 else None
    la.part('left_pauldron').box((-1, 3, -1), (2, 6, 2), wrapped, .35)
    rl.part('right_greave').box((-1, 5, -1), (2, 7, 2), fur, .55)
    ll.part('left_greave').box((-1, 5, -1), (2, 7, 2), fur, .55)
    return r


# ---------------------------------------------------------------- the skins (the game's skeleton layout, 64 by 32)
HEAD, BODY, ARM, LEG = ((0, 0), (-4, -8, -4), (8, 8, 8)), ((16, 16), (-4, 0, -2), (8, 12, 4)), ((40, 16), (-1, -2, -1), (2, 12, 2)), \
    ((0, 16), (-1, 0, -1), (2, 12, 2))
SKULL = ["........", ".x......", "........", "xxxxxxxx", "x##bb##x", "b##xx##b", "bbb##bbb", "b#t#t#tb"]


def bones(base, skull_base, gone=()):
    """Skull, a trunk of open ribs on a spine, and thin limbs."""
    img = Image.new('RGBA', (64, 64))

    def trunk(q, face, i, j, W, Hh):
        if face == 'bottom':
            return None
        if face == 'top' or j >= 11 or face in ('front', 'back') and i in (W // 2 - 1, W // 2):
            return base(q, face, i, j, W, Hh)
        return base(q, face, i, j, W, Hh) if j < 9 and j % 2 == 0 and (face, j, i // 4) not in gone else None
    stamp(img, *HEAD, art(SKULL, skull_base, x=BONE[1], t=BONE[4]))
    stamp(img, *BODY, trunk)
    stamp(img, *ARM, base)
    stamp(img, *LEG, base)
    return img


def skin(body, place):
    v = LOOK[0]
    if body == 'cavegrown':
        img = bones(g.shifted(calcite, v), g.shifted(calcite, v))
    else:
        def wet(share):
            def f(q, face, i, j, W, Hh):
                q = (q[0] + v * 17, q[1], q[2] + v * 29)
                return gore(q, face, i, j, W, Hh) if noise(q, 2, 55) > share else tuple(c * k for c, k in zip(bone(q, face, i, j, W, Hh), (1, .93, .88)))
            return f
        img = bones(wet(.6), wet(.74), {('front', 4, 0), ('front', 6, 0)} if v < 2 else {('front', 2, 1), ('front', 4, 1)})
    return wash(img, [(b[0], b[2]) for b in (HEAD, BODY, ARM, LEG)], PLACES[place], 1).crop((0, 0, 64, 32))


BODIES = {
    'cavegrown': (cavegrown, "The crust of cave stone, in the three layers it breaks off in, and what grew in the bones."),
    'ragbones': (ragbones, "What's left of its hair, its insides and its robe."),
    'bronze_guard': (bronze_guard, "The crested helm, breastplate, cloak and round shield."),
    'stagbone': (stagbone, "The stag's skull and antlers, and the hunter's furs."),
}


def save(img, *path):
    path = os.path.join(OUT, *path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=True)


def main():
    shapes = {}
    for body, (make, doc) in BODIES.items():
        root = make()
        print(body, "fills its sheet to", g.pack(root))
        shapes[''.join(w.capitalize() if n else w for n, w in enumerate(body.split('_')))] = (root, doc)
        for place in ('plain',) if body == 'ragbones' else PLACES:
            for v in range(VARIANTS):
                LOOK[0] = v
                save(g.gear(root, PLACES[place], .7), body, "%s_%d_gear.png" % (place, v))
                if body in ('cavegrown', 'ragbones'):
                    save(skin(body, place), body, "%s_%d.png" % (place, v))
    text = g.java(shapes).replace("The risen bodies' pieces ({@link RisenBodyLayer}). Written by kingdoms/tools/gen_risen_bodies.py",
                                  "The skeletons' bodies' pieces ({@link BoneBodyLayer}). Written by kingdoms/tools/gen_bone_bodies.py").replace("RisenBodyShapes", "BoneBodyShapes")
    with open(JAVA, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    for name, base, spot in (("cavegrown", (141, 133, 122), (143, 102, 200)), ("ragbones", (205, 187, 143), (109, 38, 34)),
                             ("bronze_guard", (86, 129, 116), (138, 98, 53)), ("stagbone", (106, 76, 54), (224, 210, 168))):
        g.vanilla_egg.save(os.path.join(g.ASSETS, "textures", "item", name + "_spawn_egg.png"), base, spot)


if __name__ == "__main__":
    main()

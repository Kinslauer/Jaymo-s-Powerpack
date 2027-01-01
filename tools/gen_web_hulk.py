"""The symbiote's big body (the hulk): an original box model built over the player's skeleton (head, body, arms and legs
keep the player model's pivots, so every pose still drives it), and its texture, drawn here pixel by pixel (no art is
copied). Andy picked its look from pictures (2026-12-31, "The Wound" with changes): "Use the existing big suit head on
the wound, and instead of the bone white spines incorporate the tendrils and no open chest, the arms should be more
posable so give them more joints same with the legs", then "Build it with veins". A wall of black muscle about five
blocks tall: broad pecs that meet over a sunk breastbone, a stacked belly, boulder shoulders, forearms heavier than the
thighs, small tendrils of its own off the shoulders and forearms (LASHES), and lit veins (VEIN_LINES) that glow at night.
Each arm bends at the shoulder, elbow, wrist, and two joints in each of four fingers and a thumb; each leg at the hip,
knee, ankle and toes (JOINTS; client WebHulkLimbs moves them). A round ball of muscle sits in every joint, so no gap
opens as it bends. The body is laid out as the pictures were: x out from the middle, y UP from the ground, the front
-z, in model pixels (mass(), JOINTS); the mesh turns it into the player model's space.

Every muscle is its own part (its boxes together), so the equip animation can flow them on one at a time, in ORDER,
and swell them (client WebHulk.Model.build, WebSuitGrowth): the order follows the film's transformation (Andy's clip):
the chest and arms first, then the shoulders, back and hips, down the legs, the head swallowed last. Each part's pivot
is where it grows from: on the bone (the spine, the arm's or leg's axis) at the top of a limb's muscle, so it flows down
the limb and swells out round it.

Also draws web_symbiote_flesh.png: four swatches (wet black, black with its sheen, bone, the tongue's red) for the
lengths drawn in code (the tongue, the weapon arm, the tendrils that wrap the body; client WebTubes).

Also Consume's maw (client WebMouthLayer) in the same style: the big body's head grown huge, hinged to gape and snap
(it replaced tools/gen_web_maw.py's plain black box; 0.17.172: rebuilt from rounded goo masses like the body, the flat
plates scrapped, Andy: "it doesnt fit the new aesthetic").

Writes:
  src/main/resources/assets/jaymospowers/textures/entity/web_symbiote_hulk.png
  src/main/resources/assets/jaymospowers/textures/entity/web_symbiote_hulk_glow.png  (its lit veins; _white: the white strain's)
  src/main/resources/assets/jaymospowers/textures/entity/web_symbiote_flesh.png
  src/main/resources/assets/jaymospowers/textures/entity/web_symbiote_mouth.png
  src/client/java/com/jaymospowers/client/power/web/WebHulkMesh.java  (generated: don't edit by hand)
  src/client/java/com/jaymospowers/client/power/web/WebMawMesh.java  (generated: don't edit by hand)
Then run tools/gen_web_strains.py for the white and red strains' twins of the textures, and
tools/gen_symbiote_emblem_map.py (the costume emblem's place on the chest, off these boxes).
Run from the project root:  python3 -I tools/gen_web_hulk.py
"""
import math
import random
from pathlib import Path

from PIL import Image

PROJECT = Path(__file__).resolve().parent.parent
TEXTURES = PROJECT / "src" / "main" / "resources" / "assets" / "jaymospowers" / "textures" / "entity"
JAVA = PROJECT / "src" / "client" / "java" / "com" / "jaymospowers" / "client" / "power" / "web" / "WebHulkMesh.java"

TEX_W, TEX_H = 512, 128

BLACK = (14, 14, 19)
DEEP = (6, 6, 9)
SHEEN = (78, 96, 126)
TEAL = (56, 110, 132)
VEIN = (48, 38, 76)
EYE_WHITE = (240, 240, 246)
EYE_EDGE = (186, 190, 204)
BONE = (226, 222, 206)
BONE_SHADE = (168, 160, 140)
RED = (150, 22, 30)
RED_DEEP = (82, 8, 14)
RED_LIGHT = (196, 62, 70)

# The muscles: each one a part (part, name, its pivot relative to the part's, a step in the order the goo flows on,
# 0 first) holding one or more boxes (from (x, y, z) relative to the PART's pivot, size (w, h, d), paint, and the
# shape of the whole mass it belongs to, for the shading).
MUSCLES = []
# every box of every muscle, flat (for packing and painting)
BOXES = []


def cube(frm, size, paint, shape):
    return dict(frm=tuple(frm), size=tuple(size), paint=paint, shape=shape)


def muscle(part, name, pivot, order, cubes):
    MUSCLES.append(dict(part=part, name=name, pivot=tuple(pivot), order=order, cubes=cubes))


def plain(part, name, frm, size, paint, pivot, order):
    """A muscle of one plain box (the face, the fangs, bone)."""
    centre = tuple(frm[k] + size[k] / 2 for k in range(3))
    muscle(part, name, pivot, order, [cube(frm, size, paint, (centre, tuple(s / 2 for s in size)))])


def rounded(centre, size, paint, a, c=0):
    """
    The boxes of a rounded mass {@code size} (whole pixels) round {@code centre}: its edges taken in {@code a} pixels
    (a box long along each axis, the others inset), and with {@code c} its corners filled in a step further out (a
    fourth box inset {@code c} all round), so the edge steps twice. Axes too thin to round stay square.
    """
    w, h, d = size
    shape = (tuple(centre), (w / 2, h / 2, d / 2))
    axes = [k for k in range(3) if a > 0 and size[k] >= 2 * a + 1]

    def at(sz):
        return cube(tuple(centre[k] - sz[k] / 2 for k in range(3)), sz, paint, shape)

    if len(axes) < 2:
        return [at(size)]
    cubes = []
    for long in axes:
        cubes.append(at(tuple(size[k] if k == long or k not in axes else size[k] - 2 * a for k in range(3))))
    if c and len(axes) == 3:
        cubes.append(at(tuple(s - 2 * c for s in size)))
    return cubes


def mass(part, name, centre, size, paint, order, a, c=0, pivot=None):
    """A rounded muscle; its pivot (where it grows from) defaults to the bone: the spine at its height, a limb's axis at its top."""
    if pivot is None:
        pivot = (0, centre[1], 0) if part == "body" else (0, centre[1] - size[1] / 2, 0)
    muscle(part, name, pivot, order, rounded(centre, size, paint, a, c))


def mirrored(x):
    return -x


# the order the goo flows on in (the film's transformation): the chest, the arms, down them, over the shoulders and the
# back, down the legs, the head swallowed last and its jaws closing over it
CHEST, ARMS, FOREARMS, SHOULDERS, THIGHS, SHINS, FEET, HEAD, JAWS = range(9)

# ---- the frame (pixels). On the big body (client WebHulk.shift) the hips sit LEG_LIFT higher than the player's, so the
# legs run LEG down to the ground, and the neck BODY_LIFT higher, so the torso runs TORSO from the neck to the hips. ----
LEG, TORSO = 27, 20
LEG_LIFT, BODY_LIFT = LEG - 12, LEG + TORSO - 24
NECK = LEG + TORSO
# the shoulders and hips, out from the middle, and how far the shoulders hang below the neck (the player's: 5, 1.9, 2)
SHOULDER_X, SHOULDER_DOWN, HIP_X = 15, 4, 5.4

# ---- the joints: each one's name -> the joint it hangs off (its path from the root) and where it is (x out, y up from the
# ground, z back; the right side's, mirrored for the left). The first six are the player model's own parts. ----
FINGERS, FINGER_GAP = 4, 2.5
HAND_X = 17.2
FINGER_X = [HAND_X + (i - (FINGERS - 1) / 2) * FINGER_GAP for i in range(FINGERS)]
LIMB_JOINTS = {
    "arm": [("elbow", (), (16, 30.4, 1)), ("wrist", ("elbow",), (HAND_X, 18.6, -0.6)),
            ("thumb", ("elbow", "wrist"), (13.2, 16.6, -3)), ("thumb_tip", ("elbow", "wrist", "thumb"), (13.2, 13.4, -3))]
           + [j for i, x in enumerate(FINGER_X) for j in (
               ("finger%d" % i, ("elbow", "wrist"), (x, 14.4, -1.2)),
               ("finger%d_tip" % i, ("elbow", "wrist", "finger%d" % i), (x, 10.6, -1.2)))],
    "leg": [("knee", (), (6.2, 14.4, -0.6)), ("ankle", ("knee",), (6.6, 3.4, 0.8)), ("toes", ("knee", "ankle"), (6.6, 1.4, -4.4))],
}
ROOTS = {"body": (0, NECK, 0), "arm": (SHOULDER_X, NECK - SHOULDER_DOWN, 0), "leg": (HIP_X, LEG, 0)}
# every joint of both sides: its path from the root -> its place (model space's x: the wearer's right is -x)
JOINTS = {}
for limb, joints in LIMB_JOINTS.items():
    for side, sx in (("right_", -1), ("left_", 1)):
        x, y, z = ROOTS[limb]
        JOINTS[(side + limb,)] = (x * sx, y, z)
        for name, under, (x, y, z) in joints:
            JOINTS[(side + limb,) + under + (name,)] = (x * sx, y, z)
JOINTS[("body",)] = ROOTS["body"]

# the body's boxes: dicts of path (the joint it hangs off), name, order, centre, size, rot (degrees), paint, and twin (the
# right side's box a left one shares its texture with)
BODY = []


def box(path, name, order, centre, size, paint, rot=(0, 0, 0), grow=None, twin=None):
    b = dict(path=path, name=name, order=order, centre=tuple(centre), full=tuple(size), rot=tuple(rot), paint=paint, grow=grow, twin=twin,
             size=tuple(max(1, round(v)) for v in size))
    BODY.append(b)
    return b


def lump(joint, name, order, centre, size, paint, rot=(0, 0, 0)):
    """
    One box of the body, off {@code joint}: "body", or a limb's joint from its shoulder or hip down ("arm/elbow"), made
    for both sides. {@code centre} is in the layout's space (see the module notes), {@code rot} degrees about x, y, z.
    A box on the torso off its middle ("pec*") is made for both sides too, each with its own texture (the emblem's map).
    """
    x, y, z = centre
    if joint == "body":
        if "*" not in name:
            box(("body",), name, order, centre, size, paint, rot)
            return
        for side, sx in (("r", -1), ("l", 1)):
            box(("body",), name.replace("*", "_" + side), order, (x * sx, y, z), size, paint, (rot[0], rot[1] * sx, rot[2] * sx))
        return
    right = box(tuple(("right_" + joint).split("/")), name, order, (-x, y, z), size, paint, (rot[0], -rot[1], -rot[2]))
    box(tuple(("left_" + joint).split("/")), name, order, centre, size, paint, rot, twin=right)


def along(a, b):
    """The rotation (degrees) that points a box's y axis from a to b, and how long that is."""
    d = [b[k] - a[k] for k in range(3)]
    n = math.sqrt(sum(v * v for v in d))
    rx = math.asin(max(-1.0, min(1.0, d[2] / n)))
    return (math.degrees(rx), 0.0, math.degrees(math.atan2(-d[0], d[1]))), n


def claw(joint, name, order, points, widths, over=0.5):
    """A claw of bone along {@code points}, a box to each stretch."""
    for i in range(len(points) - 1):
        a, b = points[i], points[i + 1]
        rot, n = along(a, b)
        lump(joint, "%s%d" % (name, i), order, tuple((a[k] + b[k]) / 2 for k in range(3)), (widths[i], n + over, widths[i]), "bone", rot)


# ---- the torso: hips and a stacked belly under a barrel of a chest, the pecs meeting over a sunk breastbone, great traps
# up to the head, and a hard ridge down the back ----
lump("body", "hips", SHOULDERS, (0, 26.6, 0), (13, 5.4, 8.8), "flesh")
lump("body", "waist", ARMS, (0, 30.6, 0), (11, 6.6, 7.8), "flesh")
lump("body", "flank*", ARMS, (5, 30.8, -0.4), (3.4, 6.8, 7), "flesh", (0, 0, -8))
lump("body", "abs_low*", ARMS, (2, 27.8, -3.9), (3.6, 3.2, 1.8), "bright", (-3, 0, 0))
lump("body", "abs_mid*", ARMS, (2.2, 31.4, -3.9), (4, 3.4, 1.8), "bright", (3, 0, 0))
lump("body", "abs_top*", ARMS, (2.3, 35.6, -4.7), (4.3, 3.8, 2.4), "bright", (4, 0, 0))
lump("body", "core", CHEST, (0, 40, 1.8), (21, 15, 10), "flesh", (8, 0, 0))
lump("body", "rib*", CHEST, (8.6, 39.6, -1.2), (7.6, 14, 11), "flesh", (6, 0, -5))
lump("body", "pec*", CHEST, (5.1, 43, -5.6), (10, 8, 5), "flesh", (14, -9, -4))
lump("body", "pec_low*", CHEST, (5.2, 40, -6.6), (8.8, 3, 3.4), "bright", (20, -9, -6))
lump("body", "breastbone", CHEST, (0, 43, -5.6), (1.6, 8, 2.6), "sunk", (14, 0, 0))
lump("body", "lat*", FOREARMS, (10.6, 35.6, 0.8), (5.4, 10, 9.4), "flesh", (4, 0, -13))
lump("body", "serratus*", FOREARMS, (6.8, 35.6, -4.2), (4.6, 5.6, 3.6), "flesh", (4, -14, -12))
lump("body", "traps", SHOULDERS, (0, 47.4, 3.4), (18.6, 6, 10), "flesh", (14, 0, 0))
lump("body", "nape", SHOULDERS, (0, 50.8, 4.6), (12, 4.4, 8.4), "flesh", (18, 0, 0))
lump("body", "throat", SHOULDERS, (0, 48.4, -3), (10.6, 8, 8), "flesh", (30, 0, 0))
lump("body", "collar*", SHOULDERS, (6, 50, 0.4), (5.4, 5.4, 9), "flesh", (16, 14, -24))
lump("body", "back", FOREARMS, (0, 41, 7.4), (15, 13, 3.4), "flesh", (4, 0, 0))
lump("body", "spine_u", SHOULDERS, (0, 43, 9), (4, 14, 2.4), "plate", (6, 0, 0))
lump("body", "spine_l", SHOULDERS, (0, 31, 4.6), (4, 8, 2.4), "plate")

# ---- the arms: boulder shoulders, a thick upper arm, a ball at the elbow, a forearm heavier than the thigh, a ball at the
# wrist, a slab of a palm, and four fingers and a thumb that each end in a claw ----
lump("arm", "shoulder", SHOULDERS, (15.4, 43.6, 0.6), (11.4, 11, 12.4), "flesh", (6, 0, -10))
lump("arm", "shoulder_top", SHOULDERS, (16, 48, 0.8), (9.4, 4, 11.4), "plate", (6, 0, -16))
lump("arm", "shoulder_out", SHOULDERS, (19.4, 43.6, 0.4), (4.8, 7.8, 9.4), "plate", (4, 0, -14))
lump("arm", "upper", ARMS, (15.6, 36.2, 0.6), (7.8, 12, 8.4), "flesh", (0, 0, 5))
lump("arm", "bicep", ARMS, (15.3, 36.6, -3.6), (5.4, 7.4, 3.4), "bright", (0, 0, 5))
lump("arm", "tricep", ARMS, (15.6, 35.8, 4.6), (5.4, 7.4, 2.6), "bright", (0, 0, 5))
lump("arm", "elbow_ball", ARMS, (16, 30.4, 1), (6.6, 6, 6), "flesh", (45, 0, 0))
lump("arm/elbow", "fore", FOREARMS, (16.6, 25.6, 0), (9.8, 10.4, 10.4), "flesh", (0, 0, 4))
lump("arm/elbow", "fore_low", FOREARMS, (16.9, 21.6, -0.3), (7.8, 5, 8.4), "flesh")
lump("arm/elbow", "fore_out", FOREARMS, (20.2, 25.6, 0), (4.2, 10, 8), "plate", (0, 0, 2))
lump("arm/elbow", "fore_front", FOREARMS, (16.4, 26, -5), (6.4, 7.4, 2.4), "bright", (0, 0, 4))
lump("arm/elbow", "wrist_ball", FOREARMS, (HAND_X, 18.6, -0.6), (5.6, 4.8, 4.8), "flesh", (45, 0, 0))
lump("arm/elbow/wrist", "palm", SHOULDERS, (HAND_X, 16.2, -0.8), (9.6, 4.8, 5), "flesh")
lump("arm/elbow/wrist", "palm_back", SHOULDERS, (HAND_X, 16.6, -3.2), (8.6, 3.4, 1.8), "plate")
for i, x in enumerate(FINGER_X):
    reach = (4.6, 5.6, 5.4, 4.4)[i]
    f = "arm/elbow/wrist/finger%d" % i
    lump(f, "bone%d" % i, FEET, (x, 12.4, -1.2), (2.3, 5, 2.7), "flesh")
    lump(f, "knuckle%d" % i, FEET, (x, 14.2, -2.2), (2.5, 2.2, 2.2), "plate")
    claw("%s/finger%d_tip" % (f, i), "claw%d_" % i, FEET,
         [(x, 11.2, -1.2), (x, 10.6 - reach * 0.55, -1), (x, 10.6 - reach, 0.2)], (2, 1.2))
lump("arm/elbow/wrist/thumb", "thumb_bone", FEET, (13.2, 15, -3), (2.6, 4.4, 2.8), "flesh")
claw("arm/elbow/wrist/thumb/thumb_tip", "thumb_claw", FEET, [(13.2, 14, -3), (13.2, 11.6, -2.8), (13.2, 9.4, -1.8)], (2.1, 1.2))

# ---- the legs: tree trunks with a ball at the knee, a ball at the ankle, a heavy foot and clawed toes ----
lump("leg", "thigh", THIGHS, (5.8, 21, 0), (9, 14, 9.4), "flesh", (0, 0, 3))
lump("leg", "thigh_out", THIGHS, (8.4, 21.6, -0.8), (4.4, 11, 7.4), "flesh", (0, 0, 6))
lump("leg", "quad", THIGHS, (5.8, 21, -4.8), (5.6, 9, 2.4), "bright", (-4, 0, 3))
lump("leg", "knee_ball", THIGHS, (6.2, 14.4, -0.4), (6.8, 5.6, 6.2), "flesh", (45, 0, 0))
lump("leg/knee", "kneecap", SHINS, (6.2, 14.4, -4.2), (5.6, 4.8, 2.4), "plate")
lump("leg/knee", "calf", SHINS, (6.4, 10.4, 1.1), (7.4, 8, 7.4), "flesh", (6, 0, 0))
lump("leg/knee", "shin", SHINS, (6.5, 6.4, 0.6), (5.6, 5, 5.6), "flesh", (2, 0, 0))
lump("leg/knee", "shin_front", SHINS, (6.4, 8.8, -2.8), (4.4, 8.6, 2), "plate", (3, 0, 0))
lump("leg/knee", "ankle_ball", SHINS, (6.6, 3.8, 0.8), (4.8, 4.2, 4.2), "flesh", (45, 0, 0))
lump("leg/knee/ankle", "foot", FEET, (6.6, 1.6, -0.6), (7.6, 3.2, 8.8), "plate")
lump("leg/knee/ankle", "instep", FEET, (6.6, 3.4, -1.6), (5.6, 2, 5), "flesh", (12, 0, 0))
lump("leg/knee/ankle/toes", "toe_pad", FEET, (6.6, 1.2, -5.2), (7.8, 2.4, 2.8), "flesh")
for i, dx in enumerate((-2.6, 0, 2.6)):
    claw("leg/knee/ankle/toes", "toe%d_" % i, FEET, [(6.6 + dx, 1.5, -6), (6.6 + dx * 1.25, 0.7, -9.4)], (1.8,), 0.4)

# ---- its own small tendrils, where the bone spurs stood (the big ones off its back are WebTendrilLayer's): off the
# shoulders and forearms, LASH_PIECES boxes each, every one hung off the end of the one before (client WebHulkLimbs sways
# them, and grows and sinks them with the big ones). The joint, its root, how far round from straight back it points and how
# far up (radians), its thickness and its length. ----
LASH_PIECES, LASH_TAPER = 6, 0.8
LASHES = [
    ("arm", (17.4, 48, 2.5), 0.75, 0.95, 3.0, 23),
    ("arm", (21, 44.4, 2.8), 1.25, 0.55, 2.5, 18),
    ("arm/elbow", (20.2, 30.4, 3.4), 0.7, 0.5, 2.2, 15),
    ("arm/elbow", (21.4, 26, 3), 0.95, 0.15, 1.9, 12),
]


def lash_paths():
    """Each lash of both sides: its first piece's path, its side, its row in LASHES."""
    return [((side + row[0]).split("/") + ["lash%d" % i], sx, row) for side, sx in (("right_", -1), ("left_", 1)) for i, row in enumerate(LASHES)]


# every lash piece is a box of its own size, all lashes of a row sharing theirs: (row, piece) -> the box (for packing)
LASH_BOXES = {}
for i, row in enumerate(LASHES):
    for k in range(LASH_PIECES):
        width = max(1, round(row[4] * LASH_TAPER ** k))
        LASH_BOXES[i, k] = dict(size=(width, width, math.ceil(row[5] / LASH_PIECES)), thick=row[4] * LASH_TAPER ** k, long=row[5] / LASH_PIECES)
BOXES.extend(LASH_BOXES.values())


def twins():
    """A left limb's box wears its right one's texture (after pack())."""
    for b in BODY:
        if b["twin"]:
            b["uv"] = b["twin"]["uv"]


# ---- the paint: each face lit from above, dark where it meets the next mass, sinew down it, a few wet glints ----
INK, PIT, HIDE, GLINT = (27, 25, 35), (11, 10, 15), (66, 68, 92), (98, 107, 138)


def paint_flesh(face, w, h, r, k=1.0):
    streak = [r.random() for _ in range(w)]
    grain = [[r.random() for _ in range(w)] for _ in range(h)]
    gx, gy = r.randrange(w), r.randrange(max(1, h // 2))

    def at(i, j):
        if face == "top":
            c = lerp(INK, HIDE, 0.55 + 0.3 * grain[j][i])
            return lerp(c, PIT, 0.25) if i in (0, w - 1) or j in (0, h - 1) else c
        if face == "bottom":
            return lerp(PIT, INK, 0.3 * grain[j][i])
        t = j / max(1, h - 1)
        c = lerp(lerp(INK, HIDE, 0.42 * (1 - t) + 0.28 * (streak[i] > 0.7) + 0.12 * grain[j][i]), PIT, 0.75 * t * t)
        if j == 0:
            c = lerp(c, HIDE, 0.75)
        if w > 3 and i in (0, w - 1):
            c = lerp(c, PIT, 0.55)
        if h > 3 and j == h - 1:
            c = PIT
        if w > 3 and h > 3 and abs(i - gx) <= 1 and gy <= j <= gy + max(1, h // 5) and 0 < i < w - 1:
            c = lerp(c, GLINT, 0.8 if i == gx else 0.4)
        return c
    return lambda i, j: tuple(min(255, int(round(v * k))) for v in at(i, j))


def paint_plate(face, w, h, r):
    grain = [[r.random() for _ in range(w)] for _ in range(h)]

    def at(i, j):
        if face == "top":
            c = lerp(INK, HIDE, 0.85)
        else:
            c = lerp(INK, HIDE, 0.5 - 0.4 * j / max(1, h - 1) + 0.15 * grain[j][i])
        if j == 0 and face != "bottom":
            return lerp(HIDE, GLINT, 0.75)
        if i in (0, w - 1) or j in (0, h - 1):
            c = lerp(c, HIDE if j < h / 2 else PIT, 0.5)
        return c
    return at


def paint_bone(face, w, h, r):
    grain = [[r.random() for _ in range(w)] for _ in range(h)]
    return lambda i, j: lerp(BONE, BONE_SHADE, 0.55 * j / max(1, h - 1) + 0.35 * grain[j][i] + (0.3 if face == "bottom" else 0))


PAINTS = {
    "flesh": paint_flesh,
    "bright": lambda *a: paint_flesh(*a, k=1.12),
    "sunk": lambda *a: paint_flesh(*a, k=0.55),
    "plate": paint_plate,
    "bone": paint_bone,
}


def paint_body(img):
    for n, b in enumerate(b for b in BODY if not b["twin"]):
        for f, (x0, y0, w, h) in faces(b).items():
            at = PAINTS[b["paint"]](f, w, h, random.Random("%d %s" % (n, f)))
            for j in range(h):
                for i in range(w):
                    img.putpixel((x0 + i, y0 + j), at(i, j) + (255,))
    for (i, k), b in LASH_BOXES.items():
        for f, (x0, y0, w, h) in faces(b).items():
            r = random.Random("lash %d %d %s" % (i, k, f))
            for y in range(h):
                for x in range(w):
                    c = lerp(PIT, INK, 0.3 + 0.7 * r.random())
                    if r.random() < 0.14 or f == "top" and x == w // 2:
                        c = lerp(c, HIDE, 0.6)
                    img.putpixel((x0 + x, y0 + y), c + (255,))


# ---- the lit veins, on a sheet of their own GLOW_SCALE times as fine as the body's, so they're thin cracks of light and not
# whole pixels of it. Few of them, and long: a knot under the breastbone feeds two out over the pecs to the shoulders and one
# down the belly; one runs down the front, the outside and the back of each arm and leg; one runs down the spine. Each is a
# line through the layout's space (the +x side's) seen from one way ("out": the way it faces), and drawn on whatever faces
# that way or lies edge on to it, so it runs on unbroken from one mass to the next and down the step between them. ----
# {the texture's suffix: (the line's middle, its edge)}: the black strain's a cold violet (its hide's own old veins, lit), the
# white one's the pale gold its plain suit's veins are (tools/gen_web_strains.py, VEIN_COLOURS)
VEIN_GLOW = {"": ((222, 202, 255), (104, 60, 214)), "_white": ((255, 236, 170), (196, 140, 44))}
GLOW_SCALE = 4
# half a vein's width lit full, and with its edge (pixels); how far in front of or behind it the faces it's drawn on may be
VEIN_CORE, VEIN_EDGE, VEIN_DEEP = 0.24, 0.52, 4.0
FRONT, BACK, OUT = (0, 0, -1), (0, 0, 1), (1, 0, 0)
VEIN_LINES = [
    # (its joint's first part, the way it faces, on both sides of the body, the points along it, how many twigs)
    ("body", FRONT, True, [(0, 39.6, -7.5), (3, 41.4, -8), (6, 41, -8), (8.6, 43.8, -7), (12, 45.6, -5.5)], 2),
    ("body", FRONT, False, [(0, 39.6, -7.5), (-0.9, 36.6, -5.5), (1, 33.4, -5), (-0.7, 30, -5), (0.6, 26, -5)], 2),
    ("body", BACK, False, [(0, 48, 8), (0.8, 44, 9), (-0.7, 39, 9), (0.6, 33, 7), (0, 27, 5)], 0),
    ("body", BACK, True, [(0.7, 43.6, 9), (4.4, 45.4, 9), (8.4, 43.8, 8), (12, 45.4, 6)], 1),
    ("arm", FRONT, False, [(12.6, 45.6, -6), (16.4, 42, -6), (14.8, 38, -5.5), (16.6, 33, -4.5), (15, 28.4, -5.5), (17.6, 24.4, -5.5),
                           (16, 20.6, -5), (17.2, 16.6, -4)], 2),
    ("arm", OUT, False, [(21, 45, 1), (21, 40, -1.2), (20, 35, 1), (20.5, 29, -0.6), (21, 24, 1.2), (20.5, 19, 0)], 2),
    ("arm", BACK, False, [(13, 45, 6), (16.6, 41, 6), (15, 35, 5), (17, 28, 5), (16, 20, 4)], 1),
    ("leg", FRONT, False, [(5.2, 26, -5.5), (6.9, 21.4, -5.5), (5, 17.4, -5.5), (6.8, 13.6, -5), (5.6, 8.6, -4), (6.6, 3.4, -4)], 2),
    ("leg", OUT, False, [(10, 24, 0.4), (10, 19, -1.4), (10, 14, 0.6), (9, 9, -0.4), (9, 4, 0.8)], 1),
    ("leg", BACK, False, [(5.6, 24, 4), (6.8, 18, 4), (5.4, 11, 4.5), (6.6, 5, 4)], 0),
]


def vein_segments():
    """Every vein as short, wandering stretches: (joint's first part, the way it faces, a, b, the width's share)."""
    r = random.Random(1231)
    out = []
    for limb, way, both, points, twigs in VEIN_LINES:
        # across the way it faces, level
        side = (abs(way[2]), 0, abs(way[0]))
        for sx in (1, -1) if both else (1,):
            path = [points[0]]
            for a, b in zip(points, points[1:]):
                n = max(1, round(math.dist(a, b) / 1.3))
                for i in range(1, n + 1):
                    off = 0.0 if i == n else r.uniform(-0.55, 0.55)
                    path.append(tuple(a[k] + (b[k] - a[k]) * i / n + off * side[k] for k in range(3)))
            lines = [(path, 1.0)]
            for t in range(twigs):
                i = round(len(path) * (t + 1) / (twigs + 1))
                at, lean, turn = path[i], r.choice((-1, 1)), r.uniform(0.6, 1.1)
                twig = [at]
                for _ in range(3):
                    at = tuple(at[k] + side[k] * lean * math.sin(turn) * 1.3 for k in range(3))
                    at = (at[0], at[1] - math.cos(turn) * 1.3, at[2])
                    turn += r.uniform(-0.5, 0.3)
                    twig.append(at)
                lines.append((twig, 0.65))
            for line, share in lines:
                # thinning out to its end
                for i, (a, b) in enumerate(zip(line, line[1:])):
                    thin = share * (1.0 if share == 1.0 else 1.0 - 0.5 * i / (len(line) - 1))
                    out.append((limb, way, tuple((p[0] * sx, p[1], p[2]) for p in (a, b)), thin))
    return out


def turn(rot):
    """The matrix of a turn about x, then y, then z (degrees), as ModelPart turns."""
    x, y, z = (math.radians(v) for v in rot)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return ((cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx), (sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx), (-sy, cy * sx, cy * cx))


def spun(m, v):
    return tuple(sum(m[i][k] * v[k] for k in range(3)) for i in range(3))


def layout_point(b, name, xx, yy):
    """Where a texel of a body box's face is in the layout's space (the texel's middle, on the box's full size), and the face's outward way."""
    w, h, d = b["size"]
    u, v = xx + 0.5, yy + 0.5
    p, n = {
        "east": ((-w / 2, h / 2 - v, d / 2 - u), (-1, 0, 0)), "front": ((u - w / 2, h / 2 - v, -d / 2), (0, 0, -1)),
        "west": ((w / 2, h / 2 - v, u - d / 2), (1, 0, 0)), "back": ((w / 2 - u, h / 2 - v, d / 2), (0, 0, 1)),
        "top": ((u - w / 2, h / 2, d / 2 - v), (0, 1, 0)), "bottom": ((u - w / 2, -h / 2, d / 2 - v), (0, -1, 0)),
    }[name]
    m = turn(b["rot"])
    p = spun(m, tuple(p[k] * b["full"][k] / b["size"][k] for k in range(3)))
    return tuple(p[k] + b["centre"][k] for k in range(3)), spun(m, n)


def glow(colours):
    """The lit veins alone, on the body's sheet GLOW_SCALE times as fine (drawn over it at full brightness: client WebSymbioteLayer, WebHostBody)."""
    core, edge = colours
    img = Image.new("RGBA", (TEX_W * GLOW_SCALE, TEX_H * GLOW_SCALE), (0, 0, 0, 0))
    segments = vein_segments()
    for b in BODY:
        # (the limbs' sheet is the right side's, laid out here on the +x side: the left limb's boxes)
        if b["paint"] == "bone" or b["path"][0].startswith("right_"):
            continue
        limb = b["path"][0].split("_")[-1]
        flip = limb != "body"
        for name in ("east", "front", "west", "back", "top", "bottom"):
            x0, y0, w, h = faces(b)[{"east": "west", "west": "east"}.get(name, name) if flip else name]
            (centre, n), (corner, _) = layout_point(b, name, w / 2 - 0.5, h / 2 - 0.5), layout_point(b, name, -0.5, -0.5)
            near = math.dist(centre, corner) + VEIN_DEEP + 1
            mine = []
            for what, way, (a, c), share in segments:
                # facing it, or edge on to it: not turned away
                if what == limb and sum(way[k] * n[k] for k in range(3)) > -0.15 and min(math.dist(centre, a), math.dist(centre, c)) < near:
                    u, d = (0, 2) if way[2] else (2, 0)
                    mine.append((a[u], a[1], c[u] - a[u], c[1] - a[1], u, d, a[d], c[d] - a[d], share))
            if not mine:
                continue
            for yy in range(h * GLOW_SCALE):
                for xx in range(w * GLOW_SCALE):
                    p, _ = layout_point(b, name, (xx + 0.5) / GLOW_SCALE - 0.5, (yy + 0.5) / GLOW_SCALE - 0.5)
                    best = 9.0
                    for ax, ay, dx, dy, u, d, az, dz, share in mine:
                        t = max(0.0, min(1.0, ((p[u] - ax) * dx + (p[1] - ay) * dy) / (dx * dx + dy * dy + 1e-9)))
                        if abs(p[d] - az - dz * t) < VEIN_DEEP:
                            best = min(best, math.hypot(p[u] - ax - dx * t, p[1] - ay - dy * t) / share)
                    if best < VEIN_EDGE:
                        c = core + (255,) if best < VEIN_CORE else edge + (190,)
                        # a left limb wears the right one's sheet mirrored
                        img.putpixel((x0 * GLOW_SCALE + (w * GLOW_SCALE - 1 - xx if flip else xx), y0 * GLOW_SCALE + yy), c)
    return img


# ---- the head (pivot at the neck; it grows up from it): the face (the skull's front, its big eyes), the cranium
# swelling round and out at the back, a heavy muzzle, a hinged jaw, fangs, a red throat ----
plain("head", "skull", (-4.5, -8, -4.5), (9, 6, 9), "skull", (0, 0, 0), HEAD)
mass("head", "cranium", (0, -6, 1), (10, 6, 8), "goo", HEAD, 2, 1, pivot=(0, 0, 0))
plain("head", "muzzle", (-4.5, -2, -5.5), (9, 2, 10), "muzzle", (0, -1, 0), HEAD)
plain("head", "fangs", (-4.5, 0, -5.5), (9, 3, 1), "fangs_down", (0, 0, -5), JAWS)
plain("head", "fangs_r", (-4.5, 0, -4.5), (1, 3, 5), "fangs_down", (0, 0, -5), JAWS)
plain("head", "fangs_l", (3.5, 0, -4.5), (1, 3, 5), "fangs_down", (0, 0, -5), JAWS)
plain("head", "throat", (-4, 0, 1), (8, 3, 1), "red", (0, 0, 1), JAWS)
# the jaw: its own part, hinged at the back (see JAW_PIVOT); its boxes hang straight off it
JAW_PIVOT = (0, 0.5, 2)
plain("jaw", "chin", (-4.5, 0.5, -5.5), (9, 2, 8), "chin", JAW_PIVOT, JAWS)
plain("jaw", "jaw_fangs", (-4, -2, -5), (8, 3, 1), "fangs_up", JAW_PIVOT, JAWS)
plain("jaw", "jaw_fangs_r", (-4.5, -2, -4), (1, 3, 5), "fangs_up", JAW_PIVOT, JAWS)
plain("jaw", "jaw_fangs_l", (3.5, -2, -4), (1, 3, 5), "fangs_up", JAW_PIVOT, JAWS)

HEAD_BOXES = [c for m in MUSCLES for c in m["cubes"]]
for m in BODY:
    if not m["twin"]:
        BOXES.append(m)
BOXES.extend(HEAD_BOXES)

# where each part's pivot is in the player model (the jaw's is in the head's space)
PART_PIVOTS = {
    "head": (0, 0, 0), "body": (0, 0, 0), "right_arm": (-5, 2, 0), "left_arm": (5, 2, 0),
    "right_leg": (-1.9, 12, 0), "left_leg": (1.9, 12, 0),
}
# how much further out each muscle on a part sits than the one before it (pixels; see java())
OVERLAP_STEP = 0.012

EMPTY_CHILD = {"head": "hat", "body": "jacket", "right_arm": "right_sleeve", "left_arm": "left_sleeve",
               "right_leg": "right_pants", "left_leg": "left_pants"}

def footprint(size):
    w, h, d = (math.ceil(v) for v in size)
    return 2 * d + 2 * w, d + h


def pack(boxes=None, tex_w=TEX_W, tex_h=TEX_H):
    """Shelf-packs every box's UV net into the texture (biggest first)."""
    boxes = BOXES if boxes is None else boxes
    order = sorted(range(len(boxes)), key=lambda i: -footprint(boxes[i]["size"])[1] * 1000 - footprint(boxes[i]["size"])[0])
    x = y = shelf = 0
    for i in order:
        fw, fh = footprint(boxes[i]["size"])
        if x + fw > tex_w:
            x, y, shelf = 0, y + shelf, 0
        boxes[i]["uv"] = (x, y)
        x += fw
        shelf = max(shelf, fh)
    assert y + shelf <= tex_h, ("texture too small", y + shelf)


def lerp(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[k] + (b[k] - a[k]) * t)) for k in range(3))


EYES = [
    ".........",
    "WWWk.kWWW",
    "eWWWkWWWe",
    ".eWWkWWe.",
    "..eWkWe..",
    "...k.k...",
]

# fangs: per column of a plate, how long the fang is (rows); 0 = gap
FANG_ROWS = [3, 1, 2, 3, 1, 3, 2, 1, 3]


def faces(b):
    """Each face of a box's net: name -> (x0, y0, w, h), in the texture."""
    u, v = b["uv"]
    w, h, d = (math.ceil(s) for s in b["size"])
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "east": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "west": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
    }


def paint(img, rnd, boxes=None):
    boxes = BOXES if boxes is None else boxes
    for b in boxes:
        f = faces(b)
        kind = b["paint"]
        for name, (x0, y0, w, h) in f.items():
            for yy in range(h):
                for xx in range(w):
                    c = lerp(DEEP, BLACK, 0.75 + rnd.random() * 0.25)
                    a = 255
                    side = name not in ("top", "bottom")
                    v = (yy + 0.5) / h
                    if side:
                        # wet sheen high on every face, a teal rim at the outer edges
                        glow = math.exp(-((v - 0.18) / 0.22) ** 2) * 0.38
                        edge = min(xx, w - 1 - xx)
                        if edge == 0 and w > 2:
                            c = lerp(c, TEAL, 0.35)
                        c = lerp(c, SHEEN, glow)
                    elif name == "top":
                        c = lerp(c, SHEEN, 0.3)
                    if kind == "pec" and side and yy % 2 == 1 and name == "front":
                        c = lerp(c, DEEP, 0.5)
                    if kind == "abs" and name == "front":
                        if xx == w // 2 or yy in (1, 3):
                            c = lerp(c, DEEP, 0.7)
                        else:
                            c = lerp(c, SHEEN, 0.2)
                    if kind in ("fore", "muscle") and side and (xx + int(yy * 0.4)) % 3 == 0 and rnd.random() < 0.35:
                        c = lerp(c, DEEP, 0.45)
                    if kind == "knuckle":
                        c = lerp(c, DEEP, 0.5) if side else lerp(c, SHEEN, 0.2)
                    if kind == "bone":
                        c = lerp(BONE, BONE_SHADE, v * 0.8 + rnd.random() * 0.1)
                    if kind == "red":
                        c = lerp(RED_DEEP, RED, rnd.random() * 0.6)
                    if kind in ("muzzle", "maw_skull") and name == "bottom" or kind == "chin" and name == "top" or kind == "maw_muzzle" and name in ("bottom", "back"):
                        # the roof of the mouth and its floor
                        c = lerp(RED_DEEP, RED, 0.3 + rnd.random() * 0.5)
                        if (xx + yy) % 4 == 0:
                            c = lerp(c, RED_LIGHT, 0.5)
                    if kind.startswith("fangs"):
                        a = 0
                        col = xx % len(FANG_ROWS)
                        length = FANG_ROWS[col]
                        row = yy if kind == "fangs_down" else h - 1 - yy
                        if name in ("top", "bottom"):
                            a = 0
                        elif row < length:
                            a = 255
                            c = lerp(BONE, BONE_SHADE, row / 3.0 + rnd.random() * 0.15)
                    if kind in ("skull", "maw_skull") and name == "front":
                        eyes = EYES if kind == "skull" else MAW_EYES
                        ch = eyes[yy][xx] if yy < len(eyes) and xx < len(eyes[yy]) else "."
                        if ch == "W":
                            c = EYE_WHITE
                        elif ch == "e":
                            c = EYE_EDGE
                        elif ch == "k":
                            c = (2, 2, 4)
                    img.putpixel((x0 + xx, y0 + yy), c + (a,))
    # veins: a few dark threads wandering over the bigger faces
    for b in boxes:
        if b["paint"] not in ("muscle", "fore", "back", "pec", "maw_skull", "chin"):
            continue
        for name, (x0, y0, w, h) in faces(b).items():
            if w < 4 or h < 4 or rnd.random() < 0.4:
                continue
            px, py = x0 + rnd.randrange(w), y0
            for _ in range(h * 2):
                if x0 <= px < x0 + w and y0 <= py < y0 + h:
                    old = img.getpixel((px, py))
                    img.putpixel((px, py), lerp(old[:3], VEIN, 0.6) + (old[3],))
                px += rnd.choice((-1, 0, 0, 1))
                py += rnd.choice((0, 1, 1))


def flesh():
    """Four 16x16 swatches: wet black, sheen, bone, red."""
    rnd = random.Random(77)
    img = Image.new("RGBA", (32, 32))
    for sy in range(2):
        for sx in range(2):
            swatch = sy * 2 + sx
            for y in range(16):
                for x in range(16):
                    t = rnd.random()
                    if swatch == 0:
                        c = lerp(DEEP, BLACK, 0.6 + t * 0.4)
                        if y % 5 == 0:
                            c = lerp(c, SHEEN, 0.15)
                    elif swatch == 1:
                        c = lerp(BLACK, SHEEN, 0.15 + 0.35 * math.exp(-((y - 4) / 4.0) ** 2) + t * 0.1)
                        if x % 4 == 0:
                            c = lerp(c, TEAL, 0.25)
                    elif swatch == 2:
                        c = lerp(BONE, BONE_SHADE, y / 16.0 * 0.6 + t * 0.15)
                    else:
                        c = lerp(RED_DEEP, RED_LIGHT, 0.35 + 0.35 * math.sin(x * 0.7) * 0.5 + t * 0.2)
                        if x in (7, 8):
                            # the groove down the middle of the tongue
                            c = lerp(c, RED_DEEP, 0.6)
                    img.putpixel((sx * 16 + x, sy * 16 + y), c + (255,))
    return img

# ---- the big body's texture: each mass shaded as if it were round ----
# the light (model space: y down, the front -z): from above, in front, a little to the wearer's left
LIGHT = (0.3, -1.0, -0.6)
# the masses' roundness for the shading (a superellipse's exponent: 2 an egg, higher squarer)
ROUNDNESS = 4.0


def norm(v):
    n = math.sqrt(sum(c * c for c in v)) or 1.0
    return tuple(c / n for c in v)


def face_point(b, name, xx, yy):
    """Where a texel of a box's face is (part space, the texel's middle), and the face's outward normal."""
    x0, y0, z0 = b["frm"]
    w, h, d = (math.ceil(s) for s in b["size"])
    u, v = xx + 0.5, yy + 0.5
    if name == "east":
        return (x0, y0 + v, z0 + d - u), (-1, 0, 0)
    if name == "front":
        return (x0 + u, y0 + v, z0), (0, 0, -1)
    if name == "west":
        return (x0 + w, y0 + v, z0 + u), (1, 0, 0)
    if name == "back":
        return (x0 + w - u, y0 + v, z0 + d), (0, 0, 1)
    if name == "top":
        return (x0 + u, y0, z0 + d - v), (0, -1, 0)
    return (x0 + u, y0 + h, z0 + d - v), (0, 1, 0)


def goo_shade(b, name, xx, yy, rnd):
    """The black of the goo at a texel: lit as a round mass, a wet sheen on top, dark where it tucks into its neighbours."""
    p, fn = face_point(b, name, xx, yy)
    centre, half = b["shape"]
    q = [(p[k] - centre[k]) / max(0.5, half[k]) for k in range(3)]
    # the rounded mass's normal there, a little of the flat face's in it
    n = norm(tuple(math.copysign(abs(q[k]) ** (ROUNDNESS - 1), q[k]) / max(0.5, half[k]) for k in range(3)))
    n = norm(tuple(n[k] * 0.8 + fn[k] * 0.2 for k in range(3)))
    light = norm(LIGHT)
    lit = max(0.0, sum(n[k] * light[k] for k in range(3)))
    # how far out toward the mass's rim the texel is (1 the middle of a face, more toward the edges and corners)
    r = sum(abs(c) ** ROUNDNESS for c in q) ** (1.0 / ROUNDNESS)
    tuck = max(0.0, min(1.0, (r - 1.04) / 0.22))
    c = lerp(DEEP, BLACK, 0.45 + 0.55 * lit * (1.0 - 0.68 * tuck) + rnd.random() * 0.08)
    # the wet sheen: a soft highlight where the mass faces the light, crisp specular along upper curves
    gloss = (lit ** 2.6) * (1.0 - tuck)
    c = lerp(c, SHEEN, 0.72 * gloss)
    # the strain's rim along the mass's upper edges
    rim = max(0.0, 1.0 - abs(r - 1.11) / 0.06) * max(0.0, -n[1] + 0.25)
    c = lerp(c, TEAL, 0.30 * min(1.0, rim))
    return c


def paint_hulk(img, rnd, boxes=None, eyes=None):
    """The big body (or the maw, 0.17.172): the goo shaded mass by mass; the face, mouth, fangs and bone flat (see paint)."""
    boxes = BOXES if boxes is None else boxes
    eyes = EYES if eyes is None else eyes
    for b in boxes:
        kind = b["paint"]
        for name, (x0, y0, w, h) in faces(b).items():
            side = name not in ("top", "bottom")
            for yy in range(h):
                for xx in range(w):
                    c = goo_shade(b, name, xx, yy, rnd)
                    a = 255
                    v = (yy + 0.5) / h
                    if kind == "pec" and name == "front" and yy % 2 == 1:
                        # the fibres of the chest, faint
                        c = lerp(c, DEEP, 0.3)
                    if kind == "abs" and name == "front":
                        if xx == w // 2 or yy in (1, 3):
                            c = lerp(c, DEEP, 0.6)
                    if kind == "back" and name == "back" and xx == w // 2:
                        # the furrow of the spine
                        c = lerp(c, DEEP, 0.6)
                    if kind == "fore" and side and (xx + int(yy * 0.4)) % 3 == 0 and rnd.random() < 0.25:
                        c = lerp(c, DEEP, 0.35)
                    if kind == "knuckle":
                        c = lerp(c, DEEP, 0.4) if side else lerp(c, SHEEN, 0.15)
                    if kind == "bone":
                        c = lerp(BONE, BONE_SHADE, v * 0.8 + rnd.random() * 0.1)
                    if kind == "red":
                        c = lerp(RED_DEEP, RED, rnd.random() * 0.6)
                    if kind == "muzzle" and name == "bottom" or kind == "chin" and name == "top":
                        # the roof of the mouth and its floor
                        c = lerp(RED_DEEP, RED, 0.3 + rnd.random() * 0.5)
                        if (xx + yy) % 4 == 0:
                            c = lerp(c, RED_LIGHT, 0.5)
                    if kind.startswith("fangs"):
                        a = 0
                        length = FANG_ROWS[xx % len(FANG_ROWS)]
                        row = yy if kind == "fangs_down" else h - 1 - yy
                        if side and row < length:
                            a = 255
                            c = lerp(BONE, BONE_SHADE, row / 3.0 + rnd.random() * 0.15)
                    if kind == "skull" and name == "front":
                        ch = eyes[yy][xx] if yy < len(eyes) and xx < len(eyes[yy]) else "."
                        if ch == "W":
                            c = EYE_WHITE
                        elif ch == "e":
                            c = EYE_EDGE
                        elif ch == "k":
                            c = (2, 2, 4)
                    img.putpixel((x0 + xx, y0 + yy), c + (a,))
    # veins: a few dark threads wandering over the bigger faces of the goo
    for b in boxes:
        if b["paint"] not in ("goo", "fore", "back", "pec"):
            continue
        for name, (x0, y0, w, h) in faces(b).items():
            if w < 4 or h < 4 or rnd.random() < 0.55:
                continue
            px, py = x0 + rnd.randrange(w), y0
            for _ in range(h * 2):
                if x0 <= px < x0 + w and y0 <= py < y0 + h:
                    old = img.getpixel((px, py))
                    img.putpixel((px, py), lerp(old[:3], VEIN, 0.5) + (old[3],))
                px += rnd.choice((-1, 0, 0, 1))
                py += rnd.choice((0, 1, 1))


def fmt(v):
    return ("%.2f" % v).rstrip("0").rstrip(".") + "F"


def java():
    """The mesh: the joints (JOINTS) as parts hung off each other, and every box a part of its own on its joint."""
    lines = """package com.jaymospowers.client.power.web;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * GENERATED by {@code tools/gen_web_hulk.py}: don't edit by hand. The big body's masses of goo over the player model's
 * skeleton, with joints of its own under it ({@link WebHulkLimbs} bends them): every muscle its own part, flowed on in
 * {@link #ORDER} by WebSuitGrowth and WebHulk, UV-mapped onto {@code web_symbiote_hulk.png}.
 */
final class WebHulkMesh {""".split("\n")
    lines.append("\tstatic final int TEX_W = %d, TEX_H = %d;" % (TEX_W, TEX_H))
    lines.append("\t/** The jaw's hinge in the head's space (pixels). */")
    lines.append("\tstatic final float JAW_X = %s, JAW_Y = %s, JAW_Z = %s;" % tuple(fmt(v) for v in JAW_PIVOT))

    def drop(path):
        """A joint's place in the space of the one it hangs off (model space: y down)."""
        a, b = JOINTS[path[:-1]], JOINTS[path]
        return b[0] - a[0], a[1] - b[1], b[2] - a[2]

    lines.append("\t/** The left arm's joints, each in the space of the one above it (pixels; the right one's x is mirrored), and the palm's middle in the hand's. */")
    for name, path in (("ELBOW", ("left_arm", "elbow")), ("WRIST", ("left_arm", "elbow", "wrist"))):
        lines.append("\tstatic final float %s_X = %s, %s_Y = %s, %s_Z = %s;" % sum(((name, fmt(v)) for v in drop(path)), ()))
    palm = next(b for b in BODY if b["name"] == "palm" and b["path"][0] == "left_arm")
    wrist = JOINTS[("left_arm", "elbow", "wrist")]
    lines.append("\tstatic final float PALM_Y = %s, PALM_Z = %s;" % (fmt(wrist[1] - palm["centre"][1]), fmt(palm["centre"][2] - wrist[2])))
    lines.append("\t/** The left leg's joints the same way, and how far the sole is under the ankle. */")
    for name, path in (("KNEE", ("left_leg", "knee")), ("ANKLE", ("left_leg", "knee", "ankle"))):
        lines.append("\tstatic final float %s_X = %s, %s_Y = %s, %s_Z = %s;" % sum(((name, fmt(v)) for v in drop(path)), ()))
    lines.append("\tstatic final float SOLE = %s;" % fmt(JOINTS[("left_leg", "knee", "ankle")][1]))
    lines.append("\tstatic final int FINGERS = %d, LASHES = %d, LASH_PIECES = %d;" % (FINGERS, len(LASHES), LASH_PIECES))
    lines.append("\t/** How far each of an arm's own small tendrils points round from straight back (out to its side), and up (radians). */")
    lines.append("\tstatic final float[] LASH_OUT = {%s}, LASH_UP = {%s};" % (", ".join(fmt(r[2]) for r in LASHES), ", ".join(fmt(r[3]) for r in LASHES)))
    lines.append("\t/**")
    lines.append("\t * The frame (pixels): on the big body the hips sit {@code LEG_LIFT} higher than the player's and the neck {@code BODY_LIFT}")
    lines.append("\t * higher (WebHulk.shift), so the legs run {@code LEG} to the ground and the torso {@code TORSO} from the neck to the hips.")
    lines.append("\t * The arms reach {@code ARM} from the shoulder to the tips of the claws. The shoulders sit {@code ARM_OUT} further out than")
    lines.append("\t * the player's and {@code ARM_DOWN} lower on the torso, the hips {@code LEG_OUT} further out.")
    lines.append("\t */")
    arm = ROOTS["arm"][1] - min(b["centre"][1] - b["full"][1] / 2 for b in BODY if b["path"][0] == "left_arm")
    lines.append("\tstatic final float BODY_LIFT = %s, LEG_LIFT = %s, TORSO = %s, LEG = %s, ARM = %s;"
                 % (fmt(BODY_LIFT), fmt(LEG_LIFT), fmt(TORSO), fmt(LEG), fmt(arm)))
    lines.append("\tstatic final float ARM_OUT = %s, ARM_DOWN = %s, LEG_OUT = %s;" % (fmt(SHOULDER_X - 5), fmt(SHOULDER_DOWN - 2), fmt(HIP_X - 1.9)))
    names = [(b["path"] + (b["name"],), b["order"]) for b in BODY]
    names += [((m["part"], m["name"]), m["order"]) for m in MUSCLES if m["part"] != "jaw"]
    names.append((("head", "jaw"), JAWS))
    lines.append("\t/** Each muscle part (its path of parts from the root, its name last) and when the goo flows it on (0 first, to {@link #LAST_ORDER}). */")
    lines.append("\tstatic final String[][] PARTS = {")
    for path, order in names:
        lines.append("\t\t{%s}," % ", ".join("\"%s\"" % n for n in path))
    lines.append("\t};")
    lines.append("\tstatic final int[] ORDER = {%s};" % ", ".join(str(o) for _, o in names))
    lines.append("\tstatic final int LAST_ORDER = %d;" % max(o for _, o in names))
    lines.append("")
    lines.append("\tprivate WebHulkMesh() {")
    lines.append("\t}")
    lines.append("")
    lines.append("\t/** One box on its joint, turned (radians), its size grown out to {@code gx}, {@code gy}, {@code gz} more each way. */")
    lines.append("\tprivate static void box(PartDefinition joint, String name, int u, int v, boolean mirror, float px, float py, float pz, float rx, float ry, float rz,")
    lines.append("\t\tfloat x, float y, float z, float w, float h, float d, float gx, float gy, float gz) {")
    lines.append("\t\tjoint.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).mirror(mirror).addBox(x, y, z, w, h, d, new CubeDeformation(gx, gy, gz)),")
    lines.append("\t\t\tPartPose.offsetAndRotation(px, py, pz, rx, ry, rz));")
    lines.append("\t}")
    lines.append("")
    lines.append("\tprivate static PartDefinition joint(PartDefinition above, String name, float x, float y, float z) {")
    lines.append("\t\treturn above.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.offset(x, y, z));")
    lines.append("\t}")
    lines.append("")
    lines.append("\tstatic LayerDefinition create() {")
    lines.append("\t\tMeshDefinition mesh = new MeshDefinition();")
    lines.append("\t\tPartDefinition root = mesh.getRoot();")

    def var(path):
        out = "".join(p.replace("_", " ").title().replace(" ", "") for p in path)
        return out[0].lower() + out[1:]

    for part, (px, py, pz) in PART_PIVOTS.items():
        lines.append("\t\tPartDefinition %s = joint(root, \"%s\", %s, %s, %s);" % (var((part,)), part, fmt(px), fmt(py), fmt(pz)))
        lines.append("\t\t%s.addOrReplaceChild(\"%s\", CubeListBuilder.create(), PartPose.ZERO);" % (var((part,)), EMPTY_CHILD[part]))
    for path in JOINTS:
        if len(path) > 1:
            lines.append("\t\tPartDefinition %s = joint(%s, \"%s\", %s, %s, %s);" % (var(path), var(path[:-1]), path[-1], *(fmt(v) for v in drop(path))))
    lines.append("\t\tPartDefinition jaw = joint(head, \"jaw\", %s, %s, %s);" % tuple(fmt(v) for v in JAW_PIVOT))

    # each muscle on a part grown out a hair more than the last (OVERLAP_STEP), so masses that meet face to face don't
    # flicker against each other
    rank = {}
    for b in BODY:
        joint = JOINTS[b["path"]]
        n = rank[b["path"][0]] = rank.get(b["path"][0], 0) + 1
        cx, cy, cz = b["centre"][0] - joint[0], joint[1] - b["centre"][1], b["centre"][2] - joint[2]
        # it grows from the bone (the spine, a limb's axis), at the top of a limb's muscle
        torso = b["path"] == ("body",)
        pivot = (0.0, cy, 0.0) if torso else (0.0, cy - b["full"][1] / 2, 0.0)
        rot = (-b["rot"][0], b["rot"][1], -b["rot"][2])
        m = turn(rot)
        off = tuple(v - p for v, p in zip((cx, cy, cz), pivot))
        # the box's middle, seen from the turned part
        middle = tuple(sum(m[k][i] * off[k] for k in range(3)) for i in range(3))
        size = b["size"]
        grow = tuple((b["full"][k] - size[k]) / 2 + OVERLAP_STEP * n for k in range(3))
        lines.append("\t\tbox(%s, \"%s\", %d, %d, %s, %s, %s, %s, %s, %s);" % (
            var(b["path"]), b["name"], *b["uv"], "true" if b["twin"] else "false",
            ", ".join(fmt(v) for v in pivot), ", ".join("%.4fF" % math.radians(v) for v in rot),
            ", ".join("%.3fF" % (middle[k] - size[k] / 2) for k in range(3)), ", ".join("%dF" % v for v in size), ", ".join("%.3fF" % v for v in grow)))
    lines.append("\t\t// its own small tendrils: each piece along +Z, hung off the end of the one before")
    for path, sx, row in lash_paths():
        i = int(path[-1][4:])
        joint = JOINTS[tuple(path[:-1])]
        x, y, z = row[1][0] * sx - joint[0], joint[1] - row[1][1], row[1][2] - joint[2]
        above = var(path[:-1])
        for k in range(LASH_PIECES):
            b = LASH_BOXES[i, k]
            name = path[-1] if k == 0 else "s%d" % k
            here = "%s%s%d" % (var(path[:-1]), path[-1].title(), k)
            w, _, d = b["size"]
            grow = (b["thick"] - w) / 2
            lines.append("\t\tPartDefinition %s = %s.addOrReplaceChild(\"%s\", CubeListBuilder.create().texOffs(%d, %d)"
                         ".addBox(%s, %s, 0F, %dF, %dF, %dF, new CubeDeformation(%.3fF, %.3fF, %.3fF)), PartPose.offset(%s, %s, %s));" % (
                             here, above, name, *b["uv"], fmt(-w / 2), fmt(-w / 2), w, w, d, grow, grow, (b["long"] + 0.5 - d) / 2,
                             *((fmt(x), fmt(y), fmt(z)) if k == 0 else ("0F", "0F", fmt(b["long"])))))
            above = here

    # the head's old masses (hidden: WebBigHead draws the head) and the jaw's
    for n, m in enumerate(MUSCLES):
        px, py, pz = m["pivot"] if m["part"] != "jaw" else JAW_PIVOT
        out = "CubeListBuilder.create()"
        for c in m["cubes"]:
            out += ".texOffs(%d, %d).addBox(%s, %s, %s, %s, %s, %s, new CubeDeformation(%.3fF))" % (
                c["uv"][0], c["uv"][1], *(fmt(c["frm"][k] - (px, py, pz)[k]) for k in range(3)), *(fmt(math.ceil(s)) for s in c["size"]), 0.02 * (n + 1))
        pose = "PartPose.ZERO" if m["part"] == "jaw" else "PartPose.offset(%s, %s, %s)" % (fmt(px), fmt(py), fmt(pz))
        lines.append("\t\t%s.addOrReplaceChild(\"%s\", %s, %s);" % (m["part"], m["name"], out, pose))
    lines.append("\t\treturn LayerDefinition.create(mesh, TEX_W, TEX_H);")
    lines.append("\t}")
    lines.append("}")
    JAVA.write_text("\n".join(lines) + "\n")


# ---- Consume's maw (client WebMouthLayer). (0.17.172) Andy: "use the new living armor suit design for the big head that
# consumes, and scrap the old one. it doesnt fit the new aesthetic." So it's built as the big body is now: rounded
# masses of congealed goo (mass(), shaded round by paint_hulk) in place of the old flat plates: a swollen cranium with a
# crown lobe over it and heavy brows, the face a flat plate with the big eyes, cheeks of goo bulging either side of the
# muzzle, the muzzle and the chin lumpy slabs with the red mouth between, jowls under the jaw, and rows of cut-out fangs.
# Parts (all hinged at the back of the head, MAW_HINGE in the head's space): the throat (a red wall closing off the
# face behind it), the skull and the jaw. Boxes are relative to that hinge. ----
MAW_TEX_W, MAW_TEX_H = 128, 128
MAW_HINGE = (0, -3, 5)
MAW_BOXES = []


def maw_box(part, name, frm, size, paint):
    centre = tuple(frm[k] + size[k] / 2 for k in range(3))
    MAW_BOXES.append(dict(part=part, name=name, frm=tuple(frm), size=tuple(size), paint=paint, shape=(centre, tuple(v / 2 for v in size))))


def maw_mass(part, name, centre, size, paint, a, c=0):
    """A rounded mass of the maw: its boxes named name_0, name_1, ... (see rounded())."""
    for i, b in enumerate(rounded(centre, size, paint, a, c)):
        b["part"] = part
        b["name"] = "%s_%d" % (name, i)
        MAW_BOXES.append(b)


maw_box("throat", "wall", (-5, -6, -5), (10, 6, 1), "red")
# the skull: the cranium swelling out round and back, a lobe crowning it, brows humped over the eyes
maw_mass("skull", "cranium", (0, -6.5, -5), (12, 7, 12), "goo", 2, 1)
maw_mass("skull", "crown", (0, -9, -2), (8, 4, 8), "goo", 1)
for side, sx in (("r", -1), ("l", 1)):
    maw_mass("skull", "brow_" + side, (3 * sx, -9.5, -10), (5, 2, 4), "goo", 1)
    maw_mass("skull", "cheek_" + side, (6.5 * sx, -4, -6), (3, 5, 7), "goo", 1)
    maw_mass("jaw", "jowl_" + side, (5.5 * sx, 2, -4), (3, 3, 8), "goo", 1)
maw_box("skull", "face", (-5.5, -9, -11.5), (11, 6, 1), "skull")
maw_mass("skull", "snout", (0, -1.5, -6), (11, 3, 11), "muzzle", 1)
maw_box("skull", "fangs", (-5.5, 0, -11.5), (11, 3, 1), "fangs_down")
maw_box("skull", "fangs_r", (-5.5, 0, -10.5), (1, 3, 9), "fangs_down")
maw_box("skull", "fangs_l", (4.5, 0, -10.5), (1, 3, 9), "fangs_down")
# the jaw: a lumpy chin slab with the red floor of the mouth on top, jowls under it, fangs up
maw_mass("jaw", "chin", (0, 1.5, -5.5), (11, 3, 11), "chin", 1)
maw_box("jaw", "jaw_fangs", (-5, -3, -10.5), (10, 3, 1), "fangs_up")
maw_box("jaw", "jaw_fangs_r", (-5.5, -3, -9.5), (1, 3, 8), "fangs_up")
maw_box("jaw", "jaw_fangs_l", (4.5, -3, -9.5), (1, 3, 8), "fangs_up")

# the maw's eyes: 11 wide, angled in to meet over the snout
MAW_EYES = [
    "...........",
    "eWWWk.kWWWe",
    ".eWWWkWWWe.",
    "..eWWkWWe..",
    "...eWkWe...",
    "....k.k....",
]

MAW_JAVA = JAVA.with_name("WebMawMesh.java")


def maw_java():
    lines = []
    lines.append("package com.jaymospowers.client.power.web;")
    lines.append("")
    lines.append("import net.minecraft.client.model.geom.PartPose;")
    lines.append("import net.minecraft.client.model.geom.builders.CubeListBuilder;")
    lines.append("import net.minecraft.client.model.geom.builders.LayerDefinition;")
    lines.append("import net.minecraft.client.model.geom.builders.MeshDefinition;")
    lines.append("import net.minecraft.client.model.geom.builders.PartDefinition;")
    lines.append("")
    lines.append("/**")
    lines.append(" * GENERATED by {@code tools/gen_web_hulk.py}: don't edit by hand. Consume's maw (WebMouthLayer) built as the big body is")
    lines.append(" * (0.17.172): rounded masses of goo; a throat, a skull and a jaw, all hinged at the back of the head, UV-mapped onto")
    lines.append(" * {@code web_symbiote_mouth.png}.")
    lines.append(" */")
    lines.append("final class WebMawMesh {")
    lines.append("\tstatic final int TEX_W = %d, TEX_H = %d;" % (MAW_TEX_W, MAW_TEX_H))
    lines.append("")
    lines.append("\tprivate WebMawMesh() {")
    lines.append("\t}")
    lines.append("")
    lines.append("\tstatic LayerDefinition create() {")
    lines.append("\t\tMeshDefinition mesh = new MeshDefinition();")
    lines.append("\t\tPartDefinition root = mesh.getRoot();")
    hx, hy, hz = MAW_HINGE
    lines.append("\t\tPartDefinition throat = root.addOrReplaceChild(\"throat\", CubeListBuilder.create(), PartPose.offset(%s, %s, %s));" % (fmt(hx), fmt(hy), fmt(hz)))
    lines.append("\t\tPartDefinition skull = root.addOrReplaceChild(\"skull\", CubeListBuilder.create(), PartPose.offset(%s, %s, %s));" % (fmt(hx), fmt(hy), fmt(hz)))
    lines.append("\t\tPartDefinition jaw = root.addOrReplaceChild(\"jaw\", CubeListBuilder.create(), PartPose.offset(%s, %s, %s));" % (fmt(hx), fmt(hy), fmt(hz)))
    for b in MAW_BOXES:
        ox, oy, oz = b["frm"]
        lines.append("\t\t%s.addOrReplaceChild(\"%s\", CubeListBuilder.create().texOffs(%d, %d).addBox(%s, %s, %s, %d, %d, %d), PartPose.ZERO);"
                     % (b["part"], b["name"], b["uv"][0], b["uv"][1], fmt(ox), fmt(oy), fmt(oz), *(math.ceil(v) for v in b["size"])))
    lines.append("\t\treturn LayerDefinition.create(mesh, TEX_W, TEX_H);")
    lines.append("\t}")
    lines.append("}")
    MAW_JAVA.write_text("\n".join(lines) + "\n")


def maw():
    pack(MAW_BOXES, MAW_TEX_W, MAW_TEX_H)
    img = Image.new("RGBA", (MAW_TEX_W, MAW_TEX_H), (0, 0, 0, 0))
    paint_hulk(img, random.Random(4343), MAW_BOXES, MAW_EYES)
    img.save(TEXTURES / "web_symbiote_mouth.png")
    maw_java()


def main():
    pack(BOXES)
    twins()
    img = Image.new("RGBA", (TEX_W, TEX_H), (0, 0, 0, 0))
    paint_hulk(img, random.Random(4242), HEAD_BOXES)
    paint_body(img)
    TEXTURES.mkdir(parents=True, exist_ok=True)
    img.save(TEXTURES / "web_symbiote_hulk.png")
    for strain, colours in VEIN_GLOW.items():
        glow(colours).save(TEXTURES / ("web_symbiote_hulk_glow%s.png" % strain))
    flesh().save(TEXTURES / "web_symbiote_flesh.png")
    java()
    maw()
    print("body boxes:", len(BODY), "head boxes:", len(HEAD_BOXES), "maw boxes:", len(MAW_BOXES), "joints:", len(JOINTS))


if __name__ == "__main__":
    main()

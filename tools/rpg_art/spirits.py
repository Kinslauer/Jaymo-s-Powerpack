"""A body for each of the seven spirits a Sorcerer's fourth art calls (RPG classes E19, E20), in place of a tinted vex.

The fire spirit is a flame with a coal for a heart; the frost wraith a hooded robe with claws of ice; the storm hawk a hawk of cloud and
spark; the dawn wisp a small sun in a turning ring; the grave shade a tall ragged shadow with its own lantern; the blood fiend a horned imp
with a bat's wings; the wild sprite a flower that flies. Each has two movements: "idle", which loops, and "act", as it does its work.
The game draws them a fifth smaller than here (ArtSpiritRenderer.SCALE).

    python3 -m tools.rpg_art.spirits
"""
from __future__ import annotations

from . import kit, staves
from .kit import art, cloth, ramp, solid
from .rig import Rig
from .spells import AIR, BLOOD, DAWN, FIRE, ICE, LEAF, LIGHTNING, PINK, SHADE, STORM, WATER, WILD

S = staves.SETS
TAU = 6.2832


def wave(length, amount, phase=0.0, axis=0, base=(0, 0, 0), steps=4):
	"""Keys for a slow sway on one axis: a sine of `amount`, `phase` of a turn late."""
	import math
	keys = []
	for i in range(steps * 2 + 1):
		t = i / (steps * 2)
		v = list(base)
		v[axis] += round(amount * math.sin(TAU * (t - phase)), 2)
		keys.append((round(t * length, 3), *v))
	return keys


def bob(length, amount, phase=0.0):
	return wave(length, amount, phase, axis=1)


def fire(slot, top, foot):
	"""Flame in flat steps from tip to foot, a tongue brighter up the middle of each side."""
	def paint(face, x, y, w, h):
		if face == "top":
			s = top
		elif face == "bottom":
			s = foot
		else:
			s = top + (foot - top) * y / max(1, h - 1) + (1 if w > 2 and x == w // 2 and y > h // 3 else 0)
		return S[slot][max(1, min(6, round(s)))]
	return paint


def ragged(paint, gaps=(0, 2, 1, 3, 0, 1, 2)):
	"""Cloth whose foot is torn: `gaps` texels missing from column to column."""
	return lambda f, x, y, w, h: "." if f == "bottom" or f != "top" and y > h - 1 - gaps[(x + (3 if f in ("left", "right") else 0)) % len(gaps)] else paint(f, x, y, w, h)


def plane(grid, axis="front", flip=False):
	"""A flat piece: its picture on both sides, nothing on its edges."""
	g = kit.rows(grid)
	names = ("front", "back") if axis == "front" else ("top", "bottom") if axis == "top" else ("right", "left")

	def paint(face, x, y, w, h):
		if face not in names:
			return "."
		mirrored = face == "back" or face == "left" and axis == "side"
		return g[y][w - 1 - x if mirrored != flip else x]
	return paint


# ---- the fire spirit: 0-6 flame, a-g coal ------------------------------------------------------------------------------------------------------
FIRE_FACE = """
34444443
44555544
45666654
00666600
50066005
56666665
45600654
34455443
"""


def fire_spirit():
	r = Rig(64, 64)
	r.bone("root", (0, 12, 0)).bone("head", (0, -2, 0), "root").bone("crown", (0, -8, 0), "head").bone("body", (0, -2, 0), "root")
	r.bone("tail", (0, 5, 0), "body").bone("tip", (0, 4, 0), "tail").bone("right_arm", (-4, 1, 0), "body").bone("left_arm", (4, 1, 0), "body")
	r.box("head", (-4, -8, -4), (8, 8, 8), art(front=FIRE_FACE, rest=fire(0, 3, 5)))
	for x, z, tall, a, b in ((0, -1, 7, -6, 0), (-2.4, 1, 5, -14, -18), (2.4, 1, 6, -14, 16), (0, 3, 4, -34, 0)):
		r.box("crown", (-1.5, -tall, -1), (3, tall, 2), fire(0, 2, 4), pivot=(x, 0.6, z), turn=(a, 0, b))
	r.box("body", (-3, 0, -2), (6, 6, 4), fire(0, 5, 3))
	r.box("body", (-1.5, 1.5, -2.6), (3, 3, 1), lambda f, x, y, w, h: "g" if (x, y) == (1, 1) else "c" if (x + y) % 2 else "b")
	r.box("tail", (-2, 0, -1.5), (4, 5, 3), fire(0, 4, 2))
	r.box("tip", (-1, 0, -1), (2, 4, 2), fire(0, 3, 1))
	r.box("right_arm", (-2, 0, -1), (2, 5, 2), fire(0, 3, 5), pair=True)
	r.box("right_arm", (-2.5, 4.6, -1.5), (3, 3, 3), fire(0, 6, 4), pair=True)
	t = 1.6
	r.anim("idle", t, ("root", "pos", bob(t, 0.8)), ("crown", "scale", [(0, 1, 1, 1), (0.2, 0.92, 1.14, 0.92), (0.5, 1.04, 0.9, 1.04), (0.8, 0.95, 1.12, 0.95), (1.2, 1.03, 0.92, 1.03), (t, 1, 1, 1)]),
		("crown", "rot", wave(t, 7, 0.1)), ("tail", "rot", wave(t, 12, 0.2, base=(10, 0, 0))), ("tip", "rot", wave(t, 18, 0.35, base=(12, 0, 0))),
		("right_arm", "rot", wave(t, 8, 0.1, axis=2, base=(-16, 0, 16))), ("left_arm", "rot", wave(t, -8, 0.1, axis=2, base=(-16, 0, -16))))
	r.anim("act", 0.4, ("right_arm", "rot", [(0, 0, 0, 0), (0.1, 40, 0, 20), (0.2, -120, 0, 0), (0.4, 0, 0, 0)]), ("left_arm", "rot", [(0, 0, 0, 0), (0.1, 40, 0, -20), (0.2, -120, 0, 0), (0.4, 0, 0, 0)]),
		("head", "rot", [(0, 0, 0, 0), (0.1, -12, 0, 0), (0.2, 14, 0, 0), (0.4, 0, 0, 0)]), ("crown", "scale", [(0, 1, 1, 1), (0.2, 1.2, 1.5, 1.2), (0.4, 1, 1, 1)]), loop=False)
	return r, (FIRE, ramp("16110f", "2c2421", "453a35", "61534c", "a03208", "f07418", "ffd65c"))


# ---- the frost wraith and the grave shade share a hooded cut: 0-6 cloth, a-g what lies in it -------------------------------------------------------
def hood(face_grid):
	return art(front=face_grid, rest=cloth(0, mid=3, fold=4))


WRAITH_FACE = """
44444433
4a0000a3
40000003
40g00g03
4eg00gd3
30000002
3a0000a2
33333222
"""
SHADE_FACE = """
3333332
3000002
3000002
3dg0gd2
30f0f02
3000002
2000001
2222211
"""


def frost_wraith():
	r = Rig(64, 64)
	r.bone("root", (0, 7, 0)).bone("head", (0, 0, 0), "root").bone("body", (0, 0, 0), "root").bone("robe", (0, 6, 0), "body").bone("train", (0, 6, 1), "robe")
	r.bone("right_arm", (-4, 1, 0), "body").bone("left_arm", (4, 1, 0), "body")
	shard = staves.crystal(1, 4)
	r.box("head", (-4, -8, -4), (8, 8, 8), hood(WRAITH_FACE))
	r.box("head", (-2, -2, 0), (4, 4, 3), cloth(0, mid=3), pivot=(0, -6, 3.4), turn=(-30, 0, 0))
	for x, tall, b in ((0, 5, 0), (-2.4, 4, -16), (2.4, 4, 16)):
		r.box("head", (-1, -tall, -1), (2, tall, 2), shard, pivot=(x, -7.6, -2.6), turn=(-6, 0, b))
	r.box("body", (-4, 0, -2.5), (8, 6, 5), cloth(0, mid=3, fold=4))
	r.box("body", (-1, 1, -3.2), (2, 3, 1), shard)
	for x, tall, b in ((-4.4, 5, -30), (-3, 4, -12)):
		r.box("body", (-1, -tall, -1), (2, tall, 2), shard, pivot=(x, 1, 1), turn=(-10, 0, b), pair=True)
	r.box("robe", (-3.5, 0, -2), (7, 6, 4), cloth(0, mid=3, fold=3))
	r.box("train", (-3, 0, -2), (6, 6, 3), ragged(cloth(0, mid=2, fold=3)))
	r.box("right_arm", (-3, -1, -1.5), (3, 7, 3), ragged(cloth(0, mid=3), (0, 1, 0)), pair=True)
	for x, z in ((-2.8, -1.4), (-1.4, -1.6), (-1.8, 0.2)):
		r.box("right_arm", (x, 5.4, z), (1, 4, 1), shard, pair=True)
	t = 3.0
	r.anim("idle", t, ("root", "pos", bob(t, 1.1)), ("robe", "rot", wave(t, 5, 0.1, base=(6, 0, 0))), ("train", "rot", wave(t, 9, 0.2, base=(14, 0, 0))), ("head", "rot", wave(t, 3, 0.3, axis=2)),
		("right_arm", "rot", wave(t, 6, 0.15, base=(-34, 0, 10))), ("left_arm", "rot", wave(t, 6, 0.4, base=(-34, 0, -10))))
	r.anim("act", 0.5, ("right_arm", "rot", [(0, 0, 0, 0), (0.15, -110, 0, 24), (0.28, 10, 0, 0), (0.5, 0, 0, 0)]), ("left_arm", "rot", [(0, 0, 0, 0), (0.15, -110, 0, -24), (0.28, 10, 0, 0), (0.5, 0, 0, 0)]),
		("head", "rot", [(0, 0, 0, 0), (0.15, -14, 0, 0), (0.28, 12, 0, 0), (0.5, 0, 0, 0)]), loop=False)
	return r, (ramp("0b2036", "1b3f60", "2f6488", "4b8cb0", "78b6d2", "aedcec", "e8f8fd"), ICE)


def grave_shade():
	r = Rig(64, 64)
	r.bone("root", (0, 6, 0)).bone("head", (0, 0, -1), "root").bone("body", (0, 0, 0), "root", (8, 0, 0)).bone("robe", (0, 8, 0), "body").bone("train", (0, 5, 0), "robe")
	r.bone("right_arm", (-3.6, 1.5, 0), "body").bone("right_hand", (-1.5, 7, 0), "right_arm").bone("left_arm", (3.6, 1.5, 0), "body").bone("left_hand", (1.5, 7, 0), "left_arm").bone("lantern", (0, 3, -1), "left_hand")
	robe, bone = cloth(0, mid=2, fold=3), solid(2, 5, 4, 2)
	r.box("head", (-3.5, -7, -4), (7, 8, 7), art(front=SHADE_FACE, rest=robe))
	r.box("head", (-1.5, -2, 0), (3, 4, 4), robe, pivot=(0, -5, 2.6), turn=(-26, 0, 0))
	r.box("body", (-4, 0, -2), (8, 8, 4), robe)
	r.box("body", (-4.5, -1, -2.5), (9, 4, 5), ragged(cloth(0, mid=3, fold=3)))
	r.box("robe", (-3.5, 0, -1.8), (7, 5, 4), robe)
	r.box("train", (-3, 0, -1.6), (6, 7, 3), ragged(robe, (0, 3, 1, 4, 2, 0, 3)))
	for side in ("right", "left"):
		s = -1 if side == "right" else 1
		r.box(side + "_arm", (-3 if s < 0 else 0, -1, -1.5), (3, 8, 3), ragged(robe, (1, 0, 2)))
		for x in (-1, 0.2):
			r.box(side + "_hand", (x, -1, -1), (1, 4, 1), bone)
	r.box("lantern", (-0.5, 0, -0.5), (1, 2, 1), bone)
	r.box("lantern", (-1.5, 2, -1.5), (3, 4, 3), art(rest=lambda f, x, y, w, h: "b" if f in ("top", "bottom") else "a" if y in (0, h - 1) else "g" if x == 1 and y == 1 else "f" if x == 1 else "d"))
	t = 3.4
	r.anim("idle", t, ("root", "pos", bob(t, 0.9)), ("robe", "rot", wave(t, 4, 0.1, base=(4, 0, 0))), ("train", "rot", wave(t, 8, 0.25, base=(12, 0, 0))), ("head", "rot", wave(t, 5, 0.3, axis=1)),
		("right_arm", "rot", wave(t, 5, 0.2, base=(-26, 0, 6))), ("left_arm", "rot", wave(t, 4, 0.45, base=(-62, 0, -4))), ("left_hand", "rot", wave(t, 4, 0.45, base=(54, 0, 0))), ("lantern", "rot", wave(t, 12, 0.6, axis=2)))
	r.anim("act", 0.6, ("right_arm", "rot", [(0, 0, 0, 0), (0.2, -70, 0, 0), (0.4, -64, 0, 0), (0.6, 0, 0, 0)]), ("right_hand", "rot", [(0, 0, 0, 0), (0.2, -20, 0, 0), (0.4, 26, 0, 0), (0.6, 0, 0, 0)]),
		("lantern", "scale", [(0, 1, 1, 1), (0.25, 1.35, 1.35, 1.35), (0.6, 1, 1, 1)]), loop=False)
	return r, (SHADE, staves.ELEMENTS["death"][0], "bone")


# ---- the storm hawk: 0-6 spark, a-g cloud -----------------------------------------------------------------------------------------------------
WING_IN = """
cccccccccc
dedddddddd
deeededede
e5eeeee5ee
f45ffff45f
.34.f.34.f
"""
WING_OUT = """
cccccccc..
ddddddddd.
deedeeddee
5eee5eeedd
45f.45ff.e
.3..34.f..
"""
FAN = """
dcdcdcd
eededee
ee5e5ee
f45f54f
f34f43f
.3.f.3.
"""


def storm_hawk():
	r = Rig(64, 64)
	r.bone("root", (0, 14, 0)).bone("body", (0, 0, 0), "root", (14, 0, 0)).bone("head", (0, -1, -5), "body", (-14, 0, 0)).bone("tail", (0, 0, 5), "body")
	r.bone("right_wing", (-2.5, -1, -2), "body").bone("right_tip", (-10, 0, 0), "right_wing").bone("left_wing", (2.5, -1, -2), "body").bone("left_tip", (10, 0, 0), "left_wing")

	def down(f, x, y, w, h):
		s = {"top": 2, "bottom": 5}.get(f, 3 + (1 if y >= h // 2 else 0))
		if f in ("left", "right") and (x + y * 2) % 7 == 0:
			return "5"
		return S[1][max(1, s - (1 if (x + y) % 4 == 0 else 0))]
	r.box("body", (-2.5, -2.5, -5), (5, 5, 10), down)
	r.box("body", (-1.5, 2.3, -4), (3, 1, 6), lambda f, x, y, w, h: "56645"[(x + y) % 5])
	r.box("head", (-2, -4, -3), (4, 4, 4), art(front=["cddc", "0dd0", "6ee6", "defd"], side=["bccc", "cc0d", "cd6e", "ddee"], rest=down))
	r.box("head", (-1, -1.8, -5), (2, 2, 2), lambda f, x, y, w, h: "3" if y else "5")
	for x, tall, a in ((0, 4, -50), (-1.2, 3, -62), (1.2, 3, -62)):
		r.box("head", (-0.5, -tall, -0.5), (1, tall, 1), lambda f, x, y, w, h: "64"[min(1, y)] if y < 2 else "c", pivot=(x, -3.6, 0), turn=(a, 0, x * 8))
	r.box("right_wing", (-10, -0.5, 0), (10, 1, 6), plane(WING_IN, "top"), pair=True)
	r.box("right_tip", (-10, -0.5, 0), (10, 1, 6), plane([w[::-1] for w in kit.rows(WING_OUT)], "top"), pair=True)
	r.box("tail", (-3.5, -0.5, 0), (7, 1, 6), plane(FAN, "top"))
	for s in ("right", "left"):
		r.box("body", (-2 if s == "right" else 1, 2, 1), (1, 3, 1), solid(0, 5, 3, 2))
		r.box("body", (-2.5 if s == "right" else 0.5, 4.6, 0), (2, 1, 2), solid(0, 5, 3, 2))
	t = 0.9

	def flap(side):
		s = 1 if side == "right" else -1
		return ((side + "_wing", "rot", [(0, 0, 0, 34 * s), (0.36, 0, 0, -26 * s), (0.6, 0, 0, -8 * s), (t, 0, 0, 34 * s)]),
			(side + "_tip", "rot", [(0, 0, 0, 6 * s), (0.18, 0, 0, 34 * s), (0.45, 0, 0, -22 * s), (0.7, 0, 0, -30 * s), (t, 0, 0, 6 * s)]))
	r.anim("idle", t, ("root", "pos", [(0, 0, 0.9, 0), (0.36, 0, -1.1, 0), (t, 0, 0.9, 0)]), *flap("right"), *flap("left"), ("tail", "rot", wave(t, 6, 0.2)), ("head", "rot", wave(t, 3, 0.1)))
	r.anim("act", 0.4, ("body", "rot", [(0, 0, 0, 0), (0.12, -26, 0, 0), (0.24, 30, 0, 0), (0.4, 0, 0, 0)]), ("right_wing", "rot", [(0, 0, 0, 0), (0.12, 0, -10, 40), (0.24, 0, 34, -20), (0.4, 0, 0, 0)]),
		("left_wing", "rot", [(0, 0, 0, 0), (0.12, 0, 10, -40), (0.24, 0, -34, 20), (0.4, 0, 0, 0)]), loop=False)
	return r, (LIGHTNING, STORM)


# ---- the dawn wisp: 0-6 gold --------------------------------------------------------------------------------------------------------------------
WISP_FACE = """
34444443
45555554
45666654
40666604
46666664
46600664
45666654
34444443
"""
LEAF_WING = """
...3344.
..345654
.3456654
34566543
34554432
.333322.
"""


def dawn_wisp():
	r = Rig(64, 64)
	r.bone("root", (0, 13, 0)).bone("head", (0, 0, 0), "root").bone("ring", (0, 0, 0), "root", (18, 0, 12)).bone("tail", (0, 4, 1), "root").bone("tip", (0, 4, 0), "tail")
	r.bone("right_wing", (-3, -1, 2.5), "root").bone("left_wing", (3, -1, 2.5), "root")
	glow = solid(0, 6, 5, 4)
	r.box("head", (-4, -4, -4), (8, 8, 8), art(front=WISP_FACE, rest=solid(0, 6, 5, 3)))
	r.box("head", (-0.5, -4, -0.5), (1, 4, 1), glow, pivot=(0, -4, 0), turn=(-14, 0, 0))
	r.box("head", (-1, -1, -1), (2, 2, 2), solid(0, 6, 6, 5), pivot=(0, -8.4, 1), turn=(0, 45, 0))
	# the ring: a slow wheel of gold, a bead at each quarter
	for a in range(0, 360, 45):
		r.box("ring", (-3, -0.5, -8), (6, 1, 1), solid(0, 5, 3, 2), turn=(0, a, 0), grow=0.05)
		if a % 90 == 0:
			r.box("ring", (-1, -1, -8.6), (2, 2, 2), glow, turn=(0, a, 0))
	r.box("tail", (-2.5, 0, -2), (5, 4, 4), fire(0, 5, 4))
	r.box("tip", (-1.5, 0, -1), (3, 4, 2), fire(0, 4, 2))
	r.box("right_wing", (-8, -4, 0), (8, 6, 1), plane([w[::-1] for w in kit.rows(LEAF_WING)]), pair=True)
	t = 2.4
	r.anim("idle", t, ("root", "pos", bob(t, 1.2)), ("ring", "rot", [(0, 0, 0, 0), (t / 2, 0, 180, 0), (t, 0, 360, 0)]), ("head", "rot", wave(t, 4, 0.2, axis=2)), ("tail", "rot", wave(t, 9, 0.15, base=(12, 0, 0))),
		("tip", "rot", wave(t, 14, 0.3, base=(14, 0, 0))), ("right_wing", "rot", wave(t, 22, 0.0, axis=1, base=(0, 16, 0), steps=8)), ("left_wing", "rot", wave(t, -22, 0.0, axis=1, base=(0, -16, 0), steps=8)))
	r.anim("act", 0.5, ("ring", "scale", [(0, 1, 1, 1), (0.2, 1.35, 1, 1.35), (0.5, 1, 1, 1)]), ("head", "scale", [(0, 1, 1, 1), (0.1, 0.9, 0.9, 0.9), (0.25, 1.15, 1.15, 1.15), (0.5, 1, 1, 1)]), loop=False)
	return r, (DAWN,)


# ---- the blood fiend: 0-6 hide, a-g dark bone and web, h-n eyes ---------------------------------------------------------------------------------
FIEND_FACE = """
12333321
24444432
33200233
3hl23lh2
34433332
30m00m02
23e11e21
12222211
"""
FIEND_WING = """
.........aa
.......aaca
.....aabbca
...aabb2bca
..acb322bc.
.acb3322ac.
acbb332a2a.
ab.a322a.a.
a...a2a....
.....a.....
"""


def blood_fiend():
	r = Rig(64, 64)
	r.bone("root", (0, 9, 0)).bone("body", (0, 0, 0), "root", (12, 0, 0)).bone("head", (0, 0, -1), "body", (-12, 0, 0)).bone("right_wing", (-1.5, 2, 2.5), "body").bone("left_wing", (1.5, 2, 2.5), "body")
	r.bone("right_arm", (-3.5, 1.5, 0), "body").bone("left_arm", (3.5, 1.5, 0), "body").bone("right_leg", (-1.8, 8, 0), "body").bone("left_leg", (1.8, 8, 0), "body").bone("tail", (0, 7, 2), "body", (50, 0, 0)).bone("spade", (0, 8, 0), "tail", (30, 0, 0))
	hide, bone = solid(0, 5, 3, 2), solid(1, 6, 4, 2)
	r.box("head", (-4, -8, -4), (8, 8, 7), art(front=FIEND_FACE, rest=hide))
	r.box("head", (-1, -4, -1), (2, 4, 2), bone, pivot=(-3, -7, -1.5), turn=(-14, 0, -26), pair=True)
	r.box("head", (-0.5, -3, -0.5), (1, 3, 1), bone, pivot=(-4.8, -10.4, -0.6), turn=(-20, 0, 8), pair=True)
	r.box("head", (-3, -1.5, -0.5), (3, 3, 1), solid(0, 4, 3, 1), pivot=(-4, -4, 0), turn=(0, 24, 14), pair=True)
	r.box("body", (-3, 0, -2), (6, 8, 4), art(front=["233332", "343432", "324231", "233321", "322221", "232321", "322221", "122211"], rest=hide))
	r.box("body", (-3.4, -0.6, -2.4), (7, 2, 5), solid(1, 5, 3, 1))
	r.box("right_arm", (-2, 0, -1), (2, 7, 2), hide, pair=True)
	for z in (-1.2, 0.2):
		r.box("right_arm", (-1.6, 6.4, z), (1, 3, 1), bone, pair=True)
	r.box("right_leg", (-1, 0, -1), (2, 5, 2), hide, pair=True)
	r.box("right_leg", (-1.2, 4.6, -2), (2, 1, 3), bone, pair=True)
	r.box("tail", (-0.5, 0, -0.5), (1, 8, 1), hide)
	r.box("spade", (-1.5, 0, -0.5), (3, 3, 1), solid(1, 5, 3, 1))
	r.box("right_wing", (-11, -7, 0), (11, 10, 1), plane(FIEND_WING), pair=True)
	t = 0.8
	r.anim("idle", t, ("root", "pos", bob(t, 0.8, 0.25)), ("right_wing", "rot", wave(t, 30, 0, axis=1, base=(0, 28, 6))), ("left_wing", "rot", wave(t, -30, 0, axis=1, base=(0, -28, -6))),
		("right_arm", "rot", wave(t, 4, 0.2, base=(-30, 0, 12))), ("left_arm", "rot", wave(t, 4, 0.5, base=(-30, 0, -12))), ("right_leg", "rot", wave(t, 7, 0.1, base=(20, 0, 0))), ("left_leg", "rot", wave(t, 7, 0.4, base=(28, 0, 0))),
		("tail", "rot", wave(t, 8, 0.3, axis=2)), ("spade", "rot", wave(t, 12, 0.5, axis=2)))
	r.anim("act", 0.35, ("right_arm", "rot", [(0, 0, 0, 0), (0.1, -130, 0, 30), (0.2, 20, -30, 0), (0.35, 0, 0, 0)]), ("left_arm", "rot", [(0, 0, 0, 0), (0.15, -130, 0, -30), (0.25, 20, 30, 0), (0.35, 0, 0, 0)]),
		("head", "rot", [(0, 0, 0, 0), (0.1, -20, 0, 0), (0.2, 16, 0, 0), (0.35, 0, 0, 0)]), loop=False)
	return r, (BLOOD, staves.ELEMENTS["blood"][1], LIGHTNING)


# ---- the wild sprite: 0-6 violet, a-g leaf, h-n petal, A-G blue, H-N gold -------------------------------------------------------------------------
SPRITE_FACE = """
334443
444554
4G44G4
4C44C4
3l45l3
334433
"""
BIG_LEAF = """
....BBB.
..BBDEEB
.BDEFFEB
BDEFFEDB
BDEEEDB.
BCDDDB..
.BCCB...
..BB....
"""
SMALL_LEAF = """
..iii.
.ikllj
iklmli
ijkkj.
.iji..
"""


def wild_sprite():
	r = Rig(64, 64)
	r.bone("root", (0, 12, 0)).bone("head", (0, 0, 0), "root").bone("body", (0, 0, 0), "root").bone("skirt", (0, 5, 0), "body")
	r.bone("right_arm", (-2, 0.8, 0), "body").bone("left_arm", (2, 0.8, 0), "body").bone("legs", (0, 7, 0), "body")
	for s in ("right", "left"):
		x = -0.8 if s == "right" else 0.8
		r.bone(s + "_wing", (x, 1, 1.4), "body").bone(s + "_under", (x, 3, 1.4), "body")
	petal, leaf = solid(2, 6, 4, 2), solid(1, 5, 4, 2)
	r.box("head", (-3, -6, -3), (6, 6, 6), art(front=SPRITE_FACE, rest=solid(0, 5, 4, 3)))
	# a flower for a hat, two feelers
	for a in range(0, 360, 72):
		r.box("head", (-1.5, 0, -4.4), (3, 1, 4), petal, pivot=(0, -6.6, 0), turn=(20, a, 0))
	r.box("head", (-1.5, -8, -1.5), (3, 2, 3), solid(4, 6, 4, 3))
	for s in (-1, 1):
		r.box("head", (-0.5, -4, -0.5), (1, 4, 1), leaf, pivot=(1 * s, -7.4, 0), turn=(24, 0, 26 * s))
		r.box("head", (-1, -5.4, -1), (2, 2, 2), solid(4, 6, 5, 3), pivot=(1 * s, -7.4, 0), turn=(24, 0, 26 * s))
	r.box("body", (-2, 0, -1), (4, 5, 2), leaf)
	# a skirt of petals
	for i, a in enumerate(range(0, 360, 60)):
		r.box("skirt", (-1.5, 0, -1), (3, 4, 1), petal if i % 2 else solid(0, 5, 4, 2), turn=(-32, a, 0))
	r.box("right_arm", (-1, 0, -0.5), (1, 4, 1), solid(0, 5, 4, 2), pair=True)
	for x in (-1.4, 0.4):
		r.box("legs", (x, 0, -0.5), (1, 4, 1), solid(0, 5, 4, 2))
	r.box("right_wing", (-8, -8, 0), (8, 8, 1), plane([w[::-1] for w in kit.rows(BIG_LEAF)], flip=True), pair=True)
	r.box("right_under", (-6, 0, 0), (6, 5, 1), plane([w[::-1] for w in kit.rows(SMALL_LEAF)], flip=True), pair=True)
	t = 0.8
	r.anim("idle", t, ("root", "pos", bob(t, 0.7)), ("right_wing", "rot", wave(t, 34, 0, axis=1, base=(0, 24, 10))), ("left_wing", "rot", wave(t, -34, 0, axis=1, base=(0, -24, -10))),
		("right_under", "rot", wave(t, 28, 0.15, axis=1, base=(0, 20, 0))), ("left_under", "rot", wave(t, -28, 0.15, axis=1, base=(0, -20, 0))), ("legs", "rot", wave(t, 6, 0.3, base=(16, 0, 0))),
		("head", "rot", wave(t, 3, 0.25, axis=2)), ("right_arm", "rot", wave(t, 6, 0.1, base=(-14, 0, 24))), ("left_arm", "rot", wave(t, 6, 0.4, base=(-14, 0, -24))))
	r.anim("act", 0.4, ("root", "rot", [(0, 0, 0, 0), (0.2, 0, 180, 0), (0.4, 0, 360, 0)]), ("right_arm", "rot", [(0, 0, 0, 0), (0.1, 0, 0, 60), (0.3, 0, 0, 60), (0.4, 0, 0, 0)]),
		("left_arm", "rot", [(0, 0, 0, 0), (0.1, 0, 0, -60), (0.3, 0, 0, -60), (0.4, 0, 0, 0)]), loop=False)
	return r, (WILD, LEAF, PINK, WATER, DAWN)


SPIRITS = {"fire": ("fire_spirit", fire_spirit), "ice": ("frost_wraith", frost_wraith), "lightning": ("storm_hawk", storm_hawk), "restoration": ("dawn_wisp", dawn_wisp),
	"death": ("grave_shade", grave_shade), "blood": ("blood_fiend", blood_fiend), "wild": ("wild_sprite", wild_sprite)}


def build(write=True):
	out = {}
	for name, fn in SPIRITS.values():
		r, ramps = fn()
		out[name] = (r, r.write(name, *ramps) if write else r.texture(*ramps))
	return out


if __name__ == "__main__":
	build()
	print("drew the seven spirits")

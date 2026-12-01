"""T-E4 the cyclebow: a one-handed, pistol-gripped repeating crossbow. A slim walnut tiller with a leather-wrapped pistol grip
carries a round three-chamber drum (a twelve-sided steel cylinder, brass-banded, three bolt chambers with a bolt each) over
the string's track, and a recurved yew prod across the front: two limbs that sweep back from a steel riser and bend forward at
the tips, a taut string between their nocks at rest and a deep V back to the nut when it is spanned. A lever under the tiller
(the guard loop) draws the string and turns the drum a third; a brass cartridge (a disc holding three bolts) slots in behind
the drum to load all three at once.

Built as a GeckoLib gun the way the flintlock guns are (client/armory/guns: item model type jaymospowers:animated_gun,
geckolib/models/entity/gun_cyclebow.geo.json, its animations and its texture with a glow sheet): the model lies along +x
(muzzle), +y up, z across and centred at z = 8, as the dueling pistol's does, so the pistol's item frame carries over.

Bones: root > gun > (drum > bolt_f / bolt_r / bolt_l, drum bolts' chambers), cartridge, nut, lever, trigger,
prod > limb_r > limb_r_mid > limb_r_tip (and limb_l...), string_r, string_l. The drum's chambers: bolt_f is the one in line
with the string (it is the one that fires), bolt_r and bolt_l the other two; a turn of the drum is +120 degrees about x.

The standard moves of GunAnimatable are here (idle, spent, aim, reload, draw, fire) with the cyclebow's own:

  idle_2, idle_1          loaded with two or one bolts left, string drawn
  spent                   no bolts, string relaxed (taut and straight between the nocks)
  loading_1, loading_2    one or two bolts loaded, not yet drawn
  fire, fire_2, fire_1    the front bolt leaves, the string snaps and the limbs spring, the lever throws, the drum turns a third
                          and the string is drawn again (3 to 2 bolts, 2 to 1; fire_1 ends spent)
  cycle                   the lever throws and the drum turns a third, bolts as they were
  load_1, load_2, load_3  one bolt is pushed home into the front chamber and the drum turns (load_3 ends drawn and ready)
  cartridge_load          the cartridge slides in behind the drum, all three bolts load, the lever draws the string
"""
from __future__ import annotations

import math
import os

from PIL import Image

from . import common as C
from .common import ALL, H, POWERS, colours, note, save_png, write_json
from .rig import IndexedSheet, Rig, S, anim, dump_min, geckolib, tag, write_bbmodel

NAME = "gun_cyclebow"
Z0 = 8.0
HID = 0.001

WALNUT = H("2a1608", "3c200e", "54301a", "6e4424", "8a5a32", "a67444", "c28f58")
YEW = H("2e2418", "463826", "6a5a3c", "8a7852", "a8966a", "c4b284", "dccc9c")
SLOTS = {"wood": WALNUT, "grip": C.LEATHER_DK, "steel": C.STEEL, "dsteel": C.DARK_STEEL, "brass": C.BRASS, "bwood": C.BOLT_WOOD,
	"feather": C.FEATHER, "string": C.BONE, "limb": YEW, "leather": C.LEATHER}

# ---------------------------------------------------------------- measurements (model units, 1 = one texel)
AX, AY = 11.0, 10.3          # the drum's axis (x along the barrel, y up); z = 0
R_DRUM = 3.0                 # the drum's radius to its flats
R_CH = 1.8                   # a chamber's distance from the axis
Y_LINE = AY - R_CH           # the bolt line, the nut and the string all ride at this height (8.5)
NUT_DRAWN = 6.0
RISER_X = 20.0               # the prod's middle
LIMB_Z0 = 3.0                # where the limbs leave the riser (half the riser's width)
SEG = ((3.0, 16.0), (2.8, 12.0), (2.6, 10.0), (2.2, -46.0))     # limb segment: length and how far it turns back (degrees, relative)
BEND = (10.0, 12.0, 12.0, 10.0)      # how much further each limb joint turns back when the string is drawn (degrees)


def Bx(b, bone, tag_, frm, to, slot, detail=None, **kw):
	"""A box with z given relative to the model's centre line (z = 8 in the model)."""
	o = kw.get("origin")
	if o:
		kw["origin"] = (o[0], o[1], o[2] + Z0)
	return b.box(bone, tag_, (frm[0], frm[1], frm[2] + Z0), (to[0], to[1], to[2] + Z0), slot, detail, **kw)


# ---------------------------------------------------------------- painters (shading is baked lightly: the game lights each face by its normal)
def _h(a, b):
	return ((a * 73856093) ^ (b * 19349663) ^ (a * b * 83492791)) % 13


def skin(slot, top=4, side=3, grain=0, along="x", rivets=False, band=None, seam=None):
	"""A painter for one box: lit top, a lit upper rim and a dark lower rim on the sides, optional wood grain (streaks of a step more
	or less along `along`), rivets at the corners of larger faces, a `band` (slot, ends, step) at both ends along the long axis."""
	axes = {"up": ("x", "z"), "down": ("x", "z"), "north": ("x", "y"), "south": ("x", "y"), "east": ("z", "y"), "west": ("z", "y")}

	def fn(sheet, r):
		for f, (x0, y0, x1, y1) in r.items():
			w, h = x1 - x0, y1 - y0
			ha, va = axes[f]
			for j in range(h):
				for i in range(w):
					if f == "up":
						s = top
					elif f == "down":
						s = max(0, side - 2)
					else:
						s = side
						if j == 0 and h >= 3:
							s += 1
						elif j == h - 1 and h >= 2:
							s -= 1
					pos = i if ha == along else (j if va == along else None)
					perp = j if ha == along else i
					if grain and pos is not None:
						n = _h(perp + (3 if f in ("south", "west") else 0), pos // 4)
						if n in (0, 1):
							s -= 1
						elif n == 2:
							s += 1
					if band and pos is not None:
						length = w if ha == along else h
						if pos == 0 or pos == length - 1:
							sheet.put(x0 + i, y0 + j, band[0], band[1] if f != "down" else band[1] - 2)
							continue
					if seam and pos is not None:
						length = w if ha == along else h
						if pos == seam(length):
							s -= 2
					sheet.put(x0 + i, y0 + j, slot, s)
			if rivets and w >= 3 and h >= 3 and f not in ("up", "down"):
				sheet.put(x0 + 1, y0 + 1, slot, 6)
				sheet.put(x0 + w - 2, y0 + h - 2, slot, 1)
	fn.tag = f"{slot}{top}{side}{grain}{along}{int(rivets)}{band}{seam.__name__ if seam else ''}"
	return fn


def wrap(slot="grip"):
	"""A leather-wrapped grip: diagonal-ish thong bands every third row down the long (y) axis."""
	def fn(sheet, r):
		for f, (x0, y0, x1, y1) in r.items():
			w, h = x1 - x0, y1 - y0
			for j in range(h):
				for i in range(w):
					if f == "up":
						s = 4
					elif f == "down":
						s = 1
					else:
						s = (2 if (j % 3) == 2 else 4 if (j % 3) == 0 else 3)
						if (i + j // 3) % 2 and (j % 3) != 2:
							s += 0
						if i == 0 and f in ("north", "east"):
							s += 1
					sheet.put(x0 + i, y0 + j, slot, s)
	fn.tag = "wrap" + slot
	return fn


def plate():
	"""A flat steel plate: lit rim, rivets in the corners."""
	return skin("dsteel", top=4, side=3, rivets=True)


GRAINX, GRAINY, GRAINZ = skin("wood", 4, 3, 1, "x"), skin("wood", 4, 3, 1, "y"), skin("wood", 4, 3, 1, "z")
LIMBZ = skin("limb", 5, 4, 1, "z")
STEEL_X, DSTEEL_X, BRASS_X = skin("steel", 4, 3, 0, "x"), skin("dsteel", 4, 3, 0, "x", rivets=True), skin("brass", 5, 4, 0, "x")
BRASS_PLAIN = skin("brass", 5, 4)
BOLTWOOD = skin("bwood", 5, 4, 1, "x")
FEATHER = skin("feather", 5, 4)
CORD = skin("string", 5, 4, 0, "z")


def plank():
	"""A drum flat: dark steel with a lit rim and a seam a third of the way along and a rivet each side."""
	def fn(sheet, r):
		x0, y0, x1, y1 = r["up"]
		w, h = x1 - x0, y1 - y0
		for j in range(h):
			for i in range(w):
				s = 4 if j == 0 else 3
				sheet.put(x0 + i, y0 + j, "dsteel", s)
		sheet.put(x0 + 1, y0 + h // 2, "steel", 5)
		sheet.put(x0 + w - 2, y0 + h // 2, "steel", 5)
		for f in ("down", "east", "west", "north", "south"):
			a, b, c, d = r[f]
			for j in range(d - b):
				for i in range(c - a):
					sheet.put(a + i, b + j, "dsteel", 3 if j == 0 else 2)
	fn.tag = "plank"
	return fn


def ring():
	"""A brass drum band: bright face with a dark lower rim."""
	def fn(sheet, r):
		for f, (x0, y0, x1, y1) in r.items():
			for j in range(y1 - y0):
				for i in range(x1 - x0):
					sheet.put(x0 + i, y0 + j, "brass", (5 if j == 0 else 4) if f == "up" else 3)
	fn.tag = "ring"
	return fn


def collar():
	"""The mouth of a chamber: a brass ring round a dark centre on its front, plain on the sides."""
	def fn(sheet, r):
		for f, (x0, y0, x1, y1) in r.items():
			for j in range(y1 - y0):
				for i in range(x1 - x0):
					sheet.put(x0 + i, y0 + j, "steel", 4 if f in ("east", "west") and (i + j) % 2 == 0 else 3)
		for f in ("east", "west"):
			x0, y0, x1, y1 = r[f]
			if x1 - x0 >= 2 and y1 - y0 >= 2:
				sheet.put(x0 + 1, y0 + 1, "dsteel", 1)
	fn.tag = "collar"
	return fn


# ---------------------------------------------------------------- the drum's geometry
def chamber(angle):
	"""(y, z) of a chamber at `angle` degrees about the drum axis (0 = straight up the +y axis, toward +z as it grows)."""
	t = math.radians(angle)
	return (AY + R_CH * math.cos(t), R_CH * math.sin(t))


CH_POS = {"f": 180.0, "r": 60.0, "l": 300.0}   # bolt_f at the bottom (in line with the string), bolt_r toward +z, bolt_l toward -z


def limb_rest(side):
	"""Rest geometry of one limb: for each segment its pivot (x, z) in the unrotated model, the cumulative turn back (degrees), and
	the end point (x, z) of the bent limb (z is on the limb's own side, positive for the right limb)."""
	piv, a = (RISER_X, LIMB_Z0), 0.0
	out = []
	x, z = piv
	for length, turn in SEG:
		out.append(((RISER_X, LIMB_Z0 + sum(s[0] for s in SEG[:len(out)])), turn, (x, z)))
		a += turn
		x -= length * math.sin(math.radians(a))
		z += length * math.cos(math.radians(a))
	return out, (x, z)


def limb_pose(bend):
	"""Where the nock is when the limbs are bent `bend` (0 relaxed .. 1 drawn, may overshoot): (x, z) with z positive."""
	x, z, a = RISER_X, LIMB_Z0, 0.0
	for (length, turn), extra in zip(SEG, BEND):
		a += turn + extra * bend
		x -= length * math.sin(math.radians(a))
		z += length * math.cos(math.radians(a))
	return x, z


NOCK0 = limb_pose(0.0)
LIMB = ("", "_mid", "_m2", "_tip")   # the limb bones of one side, root to tip
NUT_REST = round(NOCK0[0], 2)     # the nut sits on the string where it is straight between the nocks


def build_rig():
	sheet = IndexedSheet(128, 128)
	b = Rig(NAME, sheet)
	b.bone("root", None, (0, 0, 0))
	b.bone("gun", "root", (6.0, 6.0, Z0))
	# ---- the stock: butt plate, butt, neck, a slim tiller, the foreend, brass bands
	Bx(b, "gun", "butt_plate", (-1, 4, -1.5), (0, 8, 1.5), "dsteel", DSTEEL_X)
	Bx(b, "gun", "butt_a", (0, 4, -1.5), (3, 8, 1.5), "wood", GRAINX)
	Bx(b, "gun", "butt_b", (3, 5, -1.5), (6, 8, 1.5), "wood", GRAINX)
	Bx(b, "gun", "neck", (6, 5, -1.5), (8, 8, 1.5), "wood", GRAINX)
	Bx(b, "gun", "band_neck", (2.6, 3.6, -2), (3.6, 8.4, 2), "dsteel", DSTEEL_X)
	Bx(b, "gun", "saddle", (8, 5, -2), (14, 7.3, 2), "dsteel", DSTEEL_X)
	Bx(b, "gun", "foreend", (14, 5, -2), (18.5, 8, 2), "wood", GRAINX)
	Bx(b, "gun", "band_fore", (14, 4.6, -2.5), (15, 8.4, 2.5), "dsteel", DSTEEL_X)
	# ---- the pistol grip, leaning back, leather-wrapped, a brass cap
	org = (6.5, 5.0, 0)
	Bx(b, "gun", "grip", (5, -1, -1.5), (8, 5, 1.5), "grip", wrap(), rotation=(0, 0, -16), origin=org)
	Bx(b, "gun", "grip_cap", (4.6, -1.8, -2), (8.4, -0.8, 2), "dsteel", DSTEEL_X, rotation=(0, 0, -16), origin=org)
	Bx(b, "gun", "grip_back", (4.2, 1.5, -1), (5, 4.5, 1), "wood", GRAINY, rotation=(0, 0, -16), origin=org)
	# ---- the cocking lever: the guard loop under the tiller, hinged at its rear top; and the trigger inside it
	b.bone("lever", "gun", (8.8, 5.0, Z0))
	Bx(b, "lever", "lever_bar", (8.8, 2, -0.5), (14, 3, 0.5), "dsteel", DSTEEL_X)
	Bx(b, "lever", "lever_front", (13, 3, -0.5), (14, 5, 0.5), "dsteel", DSTEEL_X)
	Bx(b, "lever", "lever_knob", (14, 2, -1), (15.2, 3.2, 1), "wood", GRAINX)
	b.bone("trigger", "gun", (10.0, 5.0, Z0))
	Bx(b, "trigger", "trig", (9.5, 3.2, -0.5), (10.5, 5, 0.5), "brass", BRASS_PLAIN)
	# ---- the drum: twelve flats, two brass bands, a core, three chambers each with a collar front and back and a bolt
	b.bone("drum", "gun", (AX, AY, Z0))
	Bx(b, "drum", "core", (8, AY - 1, -1), (14, AY + 1, 1), "dsteel", DSTEEL_X)
	for k in range(12):
		Bx(b, "drum", f"flat{k}", (8, AY + R_DRUM - 2, -0.9), (14, AY + R_DRUM, 0.9), "dsteel", plank(), rotation=(30.0 * k, 0, 0), origin=(AX, AY, 0))
	for k in range(12):
		Bx(b, "drum", f"bandf{k}", (13, AY + R_DRUM - 0.5, -1.0), (14, AY + R_DRUM + 0.4, 1.0), "brass", ring(), rotation=(30.0 * k, 0, 0), origin=(AX, AY, 0))
		Bx(b, "drum", f"bandr{k}", (8, AY + R_DRUM - 0.5, -1.0), (9, AY + R_DRUM + 0.4, 1.0), "brass", ring(), rotation=(30.0 * k, 0, 0), origin=(AX, AY, 0))
	Bx(b, "drum", "hub_f", (14, AY - 1, -1), (14.8, AY + 1, 1), "steel", STEEL_X)
	Bx(b, "drum", "hub_r", (7.2, AY - 1, -1), (8, AY + 1, 1), "steel", STEEL_X)
	for n, ang in CH_POS.items():
		cy, cz = chamber(ang)
		Bx(b, "drum", f"mouth_{n}", (14, cy - 1.2, cz - 1.2), (14.8, cy + 1.2, cz + 1.2), "steel", collar())
		Bx(b, "drum", f"tail_{n}", (7.3, cy - 1.2, cz - 1.2), (8, cy + 1.2, cz + 1.2), "dsteel", DSTEEL_X)
		b.bone(f"bolt_{n}", "drum", (11, cy, cz + Z0))
		bolt(b, f"bolt_{n}", n, cy, cz, 7.0)
	# ---- the cartridge: a brass disc held behind the drum with a leather pull and three bolts
	b.bone("cartridge", "gun", (AX, AY, Z0))
	Bx(b, "cartridge", "disc_a", (5.5, AY - 1.5, -3), (7.5, AY + 1.5, 3), "dsteel", DSTEEL_X)
	Bx(b, "cartridge", "disc_b", (5.5, AY - 3, -1.5), (7.5, AY + 3, 1.5), "dsteel", DSTEEL_X)
	Bx(b, "cartridge", "disc_c", (5.5, AY - 2.4, -2.4), (7.5, AY + 2.4, 2.4), "dsteel", DSTEEL_X)
	Bx(b, "cartridge", "pull", (3.5, AY - 0.5, -2), (5.5, AY + 0.5, 2), "grip", wrap())
	Bx(b, "cartridge", "pull_post", (4.5, AY - 1, -0.5), (5.5, AY + 1, 0.5), "dsteel", DSTEEL_X)
	for n, ang in CH_POS.items():
		cy, cz = chamber(ang)
		b.bone(f"cart_bolt_{n}", "cartridge", (11, cy, cz + Z0))
		bolt(b, f"cart_bolt_{n}", "c" + n, cy, cz, 7.5)
	# ---- the string's nut: it rides on the tiller in line with the bolts
	b.bone("nut", "gun", (NUT_REST, Y_LINE, Z0))
	Bx(b, "nut", "nut_block", (NUT_REST - 1, Y_LINE - 0.5, -0.5), (NUT_REST + 1, Y_LINE + 0.5, 0.5), "steel", STEEL_X)
	Bx(b, "nut", "nut_hook", (NUT_REST - 1.6, Y_LINE - 0.5, -1), (NUT_REST - 1, Y_LINE + 0.5, 1), "dsteel", DSTEEL_X)
	# ---- the prod: a riser with a slot for the nut and the bolts, two recurved limbs, the string
	b.bone("prod", "gun", (RISER_X, Y_LINE, Z0))
	Bx(b, "prod", "riser_floor", (RISER_X - 1.5, 5, -1), (RISER_X + 1.5, 7.5, 1), "dsteel", DSTEEL_X)
	for sz in (1, -1):
		z0, z1 = (1, LIMB_Z0) if sz > 0 else (-LIMB_Z0, -1)
		Bx(b, "prod", f"riser_{'r' if sz > 0 else 'l'}", (RISER_X - 1.5, 5, z0), (RISER_X + 1.5, 11, z1), "dsteel", plate())
	Bx(b, "prod", "riser_cap", (RISER_X + 1.5, 5, -1), (RISER_X + 2.5, 7, 1), "dsteel", DSTEEL_X)
	# stirrup under the front of the riser, for the foot that spans it
	Bx(b, "prod", "stirrup_bar", (RISER_X + 0.5, 1.5, -3.5), (RISER_X + 2.5, 2.5, 3.5), "dsteel", DSTEEL_X)
	for sz, nm in ((1, "r"), (-1, "l")):
		z0, z1 = (2.5, 3.5) if sz > 0 else (-3.5, -2.5)
		Bx(b, "prod", f"stirrup_{nm}", (RISER_X + 0.5, 2.5, z0), (RISER_X + 2.5, 5, z1), "dsteel", DSTEEL_X)
	rest, _ = limb_rest(1)
	heights = ((6, 11, 3), (6.5, 10.5, 3), (7, 10, 2), (7.5, 9.5, 2))
	for side, sz, nm in ((1, 1, "r"), (-1, -1, "l")):
		parent = "prod"
		for i, ((px, pz), turn, _) in enumerate(rest):
			bone = f"limb_{nm}{LIMB[i]}"
			b.bone(bone, parent, (px, Y_LINE, Z0 + sz * pz), rotation=(0, -sz * turn, 0))
			length = SEG[i][0]
			y0, y1, th = heights[i]
			z0, z1 = (pz, pz + length) if sz > 0 else (-(pz + length), -pz)
			Bx(b, bone, f"seg{i}_{nm}", (px - th / 2, y0, z0), (px + th / 2, y1, z1), "limb", LIMBZ)
			if i > 0:
				zf0, zf1 = (pz - 0.4, pz + 0.4) if sz > 0 else (-(pz + 0.4), -(pz - 0.4))
				Bx(b, bone, f"ferrule{i}_{nm}", (px - th / 2 - 0.3, y0 - 0.3, zf0), (px + th / 2 + 0.3, y1 + 0.3, zf1), "dsteel", DSTEEL_X)
			parent = bone
		pz_end = LIMB_Z0 + sum(s[0] for s in SEG)
		zn0, zn1 = (pz_end - 0.2, pz_end + 0.8) if sz > 0 else (-(pz_end + 0.8), -(pz_end - 0.2))
		Bx(b, f"limb_{nm}_tip", f"nock_{nm}", (RISER_X - 1, 7.5, zn0), (RISER_X + 1, 9.5, zn1), "brass", BRASS_PLAIN)
		# the string half: from the nock in to the middle, a thin cord
		b.bone(f"string_{nm}", "prod", (NOCK0[0], Y_LINE, Z0 + sz * NOCK0[1]))
		z0, z1 = (0, NOCK0[1]) if sz > 0 else (-NOCK0[1], 0)
		Bx(b, f"string_{nm}", f"cord_{nm}", (NOCK0[0] - 0.5, Y_LINE - 0.5, z0), (NOCK0[0] + 0.5, Y_LINE + 0.5, z1), "string", CORD)
	return b


def bolt(b, bone, n, cy, cz, tail):
	"""One bolt along +x at (cy, cz): a wooden shaft, crossed fletching at the tail, a brass collar and a steel head."""
	Bx(b, bone, f"shaft_{n}", (tail, cy - 0.5, cz - 0.5), (15, cy + 0.5, cz + 0.5), "bwood", BOLTWOOD)
	Bx(b, bone, f"fin_a_{n}", (tail, cy - 1.1, cz - 0.5), (tail + 2, cy + 1.1, cz + 0.5), "feather", FEATHER)
	Bx(b, bone, f"fin_b_{n}", (tail, cy - 0.5, cz - 1.1), (tail + 2, cy + 0.5, cz + 1.1), "feather", FEATHER)
	Bx(b, bone, f"head_{n}", (15, cy - 0.8, cz - 0.8), (16.4, cy + 0.8, cz + 0.8), "steel", skin("steel", 5, 4))


# ---------------------------------------------------------------- animation poses
CHN = ("f", "r", "l")


def string_pose(draw, nut_x):
	"""Every moving piece of the string for a draw (0 relaxed, 1 drawn; beyond either is an overshoot) with the nut at nut_x."""
	d = {}
	xt, zt = limb_pose(draw)
	ang = math.degrees(math.atan2(xt - nut_x, zt))
	length = math.hypot(xt - nut_x, zt) / NOCK0[1]
	for nm, sz in (("r", 1), ("l", -1)):
		beta = sz * ang                      # math angle about y (right-handed): the right half turns toward -x with the draw
		d[f"string_{nm}"] = (0, -beta, 0)    # authored y is the negative of the math angle
		d[f"string_{nm}@"] = (xt - NOCK0[0], 0, sz * (zt - NOCK0[1]))
		d[f"string_{nm}*"] = (1, 1, length)
		for k, suffix in enumerate(LIMB):
			d[f"limb_{nm}{suffix}"] = (0, sz * BEND[k] * draw, 0)
	d["nut@"] = (nut_x - NUT_REST, 0, 0)
	return d


def pose(draw=0.0, bolts=CHN, drum=0.0, lever=0.0, trigger=0.0, nut=None, cart=None, **over):
	"""Every animated bone's value for a state: the string drawn (0..1), which chambers hold a bolt, the drum's turn, the lever."""
	nut_x = NUT_REST - (NUT_REST - NUT_DRAWN) * draw if nut is None else nut
	d = {"gun": (0, 0, 0), "gun@": (0, 0, 0), "drum": (drum, 0, 0), "lever": (0, 0, lever), "trigger": (0, 0, trigger)}
	d.update(string_pose(draw, nut_x))
	for n in CHN:
		d[f"bolt_{n}*"] = (1, 1, 1) if n in bolts else (HID,) * 3
		d[f"bolt_{n}@"] = (0, 0, 0)
	d["cartridge*"] = (HID,) * 3
	d["cartridge@"] = (0, 0, 0)
	for n in CHN:
		d[f"cart_bolt_{n}*"] = (1, 1, 1)
	if cart is not None:
		d["cartridge*"] = (1, 1, 1)
		d["cartridge@"] = cart
	d.update(over)
	return d


def lift(deg, back=0.0):
	return {"gun": (0, 0, deg), "gun@": (-back, 0, 0)}


# the drum's turn (+120 about x) carries the right chamber to the front, the front one to the left, the left to the right
def turned(bolts):
	m = {"r": "f", "f": "l", "l": "r"}
	return tuple(m[n] for n in bolts)


def untouched(bolts):
	return tuple(n for n in CHN if n in bolts)


def anims():
	m = "gun_cyclebow"
	A = []
	loop = lambda short, length, ks: A.append(anim(m, short, length, "loop", ks, interp="linear"))  # noqa: E731
	once = lambda short, length, ks: A.append(anim(m, short, length, "once", ks, interp="linear", hold=True))  # noqa: E731

	def hold_pose(short, **kw):
		p0 = pose(**kw)
		p1 = S(p0, lift(0.4))
		loop(short, 2.0, [(0.0, p0), (1.0, p1), (2.0, p0)])
	hold_pose("idle", draw=1.0)
	hold_pose("idle_2", draw=1.0, bolts=("f", "r"))
	hold_pose("idle_1", draw=1.0, bolts=("f",))
	hold_pose("spent", draw=0.0, bolts=())
	hold_pose("loading_1", draw=0.0, bolts=("l",))
	hold_pose("loading_2", draw=0.0, bolts=("r", "l"))
	base = pose(draw=1.0)
	loop("aim", 2.0, [(0.0, S(base, lift(0))), (0.5, S(base, lift(0.35))), (1.0, S(base, lift(0))), (1.5, S(base, lift(-0.25))), (2.0, S(base, lift(0)))])
	once("draw", 0.45, [(0.0, S(base, lift(-55), {"gun@": (-3, 0, 0)})), (0.25, S(base, lift(6))), (0.36, S(base, lift(-2))), (0.45, base)])

	def fire_move(before, cycles):
		"""The front bolt leaves, the string snaps and the limbs spring past straight and settle; then (if cycles) the lever throws
		(drawing the string back as it goes), the drum turns a third and the bolts take their new places."""
		left = untouched(tuple(n for n in before if n != "f"))
		b0 = pose(draw=1.0, bolts=before)
		fired = pose(draw=0.0, bolts=left)
		ks = [(0.0, b0),
			(0.03, S(b0, {"trigger": (0, 0, -24)})),
			(0.06, S(b0, {"trigger": (0, 0, -24)}, lift(1.5, 0.3))),
			# the nut flies forward, pushing the bolt out of the front chamber; the limbs spring past straight
			(0.085, S(pose(draw=0.35, bolts=before), {"trigger": (0, 0, -24), "bolt_f@": (3, 0, 0)}, lift(5, 0.9))),
			(0.11, S(pose(draw=-0.35, bolts=before), {"trigger": (0, 0, -16), "bolt_f@": (11, 0, 0)}, lift(10, 1.6))),
			(0.14, S(pose(draw=-0.15, bolts=before), {"trigger": (0, 0, -8), "bolt_f@": (26, 0, 0)}, lift(8, 1.2))),
			(0.141, S(pose(draw=-0.15, bolts=left), {"trigger": (0, 0, -8)}, lift(8, 1.2))),
			(0.19, S(pose(draw=0.12, bolts=left), lift(4, 0.5))),
			(0.26, S(pose(draw=-0.05, bolts=left), lift(1.5, 0.2))),
			(0.34, S(fired, lift(0)))]
		length = 0.34
		if cycles:
			after = turned(left)
			ks += [
				(0.44, S(fired, {"lever": (0, 0, -34)})),
				(0.56, S(pose(draw=0.55, bolts=left), {"lever": (0, 0, -34)})),
				(0.66, S(pose(draw=1.0, bolts=left), {"lever": (0, 0, -34), "drum": (60, 0, 0)})),
				(0.76, S(pose(draw=1.0, bolts=left), {"lever": (0, 0, -10), "drum": (120, 0, 0)})),
				(0.761, pose(draw=1.0, bolts=after, lever=-10)),
				(0.84, pose(draw=1.0, bolts=after, lever=0)),
				(0.92, S(pose(draw=1.0, bolts=after), lift(-0.8, -0.2))),
				(1.0, pose(draw=1.0, bolts=after))]
			length = 1.0
		return length, ks

	for short, before, cyc in (("fire", CHN, True), ("fire_2", ("f", "r"), True), ("fire_1", ("f",), False)):
		length, ks = fire_move(before, cyc)
		once(short, length, ks)
	b3 = pose(draw=1.0)
	once("cycle", 0.6, [(0.0, b3), (0.1, S(b3, {"lever": (0, 0, -34)})), (0.25, S(b3, {"lever": (0, 0, -34), "drum": (60, 0, 0)})),
		(0.38, S(b3, {"lever": (0, 0, -10), "drum": (120, 0, 0)})), (0.381, S(b3, {"lever": (0, 0, -10)})), (0.5, S(b3, {"lever": (0, 0, 0)})), (0.6, b3)])

	def load(before, finish):
		"""A bolt is pushed home into the front chamber from behind, with a small shove (the gun dips forward and settles), the lever
		throws and the drum turns a third; `finish` then draws the string (the last one)."""
		p0 = pose(draw=0.0, bolts=before)
		in_f = lambda x, **kw: S(pose(draw=0.0, bolts=before + ("f",)), {"bolt_f@": (x, 0, 0)}, kw.get("extra", {}))  # noqa: E731
		ks = [(0.0, p0),
			(0.05, S(in_f(-8), lift(-3, 0.6))),
			(0.22, S(in_f(-2.2), lift(-3, 0.6))),
			(0.29, S(in_f(0.5), lift(-0.5, -0.5))),     # shoved home
			(0.34, S(in_f(0), lift(1.8, 0.3))),
			(0.40, in_f(0))]
		full = pose(draw=0.0, bolts=before + ("f",))
		ks += [(0.50, S(full, {"lever": (0, 0, -34)})), (0.64, S(full, {"lever": (0, 0, -34), "drum": (60, 0, 0)})),
			(0.74, S(full, {"lever": (0, 0, -10), "drum": (120, 0, 0)}))]
		nxt = turned(before + ("f",))
		ks += [(0.741, pose(draw=0.0, bolts=nxt, lever=-10)), (0.80, pose(draw=0.0, bolts=nxt, lever=0))]
		length = 0.80
		if finish:
			ks += [(0.95, pose(draw=0.55, bolts=nxt, lever=-30)), (1.05, pose(draw=1.0, bolts=nxt, lever=-30)), (1.15, pose(draw=1.0, bolts=nxt, lever=-4)),
				(1.22, S(pose(draw=1.0, bolts=nxt), lift(-0.8, -0.2))), (1.3, pose(draw=1.0, bolts=nxt))]
			length = 1.3
		return length, ks

	for short, before, fin in (("load_1", (), False), ("load_2", ("l",), False), ("load_3", ("r", "l"), True)):
		length, ks = load(before, fin)
		once(short, length, ks)
	# cartridge: it comes in from above and behind, seats, the three bolts are pushed in at once, it falls away, the lever draws the string
	p0 = pose(draw=0.0, bolts=())
	cx = lambda x, y: {"cartridge*": (1, 1, 1), "cartridge@": (x, y, 0)}  # noqa: E731
	full = pose(draw=0.0, bolts=CHN)
	once("cartridge_load", 1.4, [
		(0.0, S(p0, cx(-8, 8))),
		(0.06, S(p0, cx(-8, 8), lift(-3, 0.5))),
		(0.30, S(p0, cx(-3, 1.2), lift(-3, 0.5))),
		(0.40, S(p0, cx(-0.6, 0), lift(-2, 0.3))),
		(0.46, S(p0, cx(0, 0), lift(1.5, 0.2))),     # shoved home: the bolts go in all at once
		(0.50, S(full, cx(0, 0), lift(0.5))),
		(0.58, S(full, cx(-1.5, -0.5), lift(0))),
		(0.72, S(full, cx(-6, -8), lift(0))),
		(0.73, S(full, lift(0))),
		(0.82, S(full, {"lever": (0, 0, -34)})),
		(0.98, S(pose(draw=0.6, bolts=CHN), {"lever": (0, 0, -34)})),
		(1.08, S(pose(draw=1.0, bolts=CHN), {"lever": (0, 0, -34)})),
		(1.18, S(pose(draw=1.0, bolts=CHN), {"lever": (0, 0, -4)})),
		(1.26, S(pose(draw=1.0, bolts=CHN), lift(-0.8, -0.2))),
		(1.4, pose(draw=1.0, bolts=CHN))])
	# span: a part-loaded gun (one or two bolts, string slack) is drawn on what it holds: the lever throws, drawing the string, and the
	# drum turns each bolt round to the front (two bolts take one turn, one bolt takes two)
	def span(short, before):
		p0 = pose(draw=0.0, bolts=before)
		turns = 1 if len(before) == 2 else 2
		ks = [(0.0, p0), (0.1, S(p0, {"lever": (0, 0, -34)}))]
		t, cur = 0.1, before
		for k in range(turns):
			d0, d1 = k / turns, (k + 1) / turns
			ks += [(t + 0.14, S(pose(draw=(d0 + d1) / 2, bolts=cur), {"lever": (0, 0, -34), "drum": (60, 0, 0)})),
				(t + 0.26, S(pose(draw=d1, bolts=cur), {"lever": (0, 0, -34 if k == turns - 1 else -10), "drum": (120, 0, 0)}))]
			t += 0.26
			cur = turned(cur)
			ks += [(t + 0.001, pose(draw=d1, bolts=cur, lever=-34 if k == turns - 1 else -10))]
			if k < turns - 1:
				ks += [(t + 0.1, S(pose(draw=d1, bolts=cur), {"lever": (0, 0, -34)}))]
				t += 0.1
		full = pose(draw=1.0, bolts=cur)
		ks += [(t + 0.12, S(full, {"lever": (0, 0, -4)})), (t + 0.2, S(full, lift(-0.8, -0.2))), (t + 0.28, full)]
		once(short, round(t + 0.28, 3), ks)
	span("span_1", ("l",))
	span("span_2", ("r", "l"))
	# reload: the loop the state plays while a reload is under way (gun tilted up, a bolt pushed in, the drum turning)
	t = 2.4
	pr = pose(draw=0.0, bolts=())
	tilt = lift(40)
	slide = S(pr, tilt, {"bolt_f*": (1, 1, 1), "bolt_f@": (-8, 0, 0)})
	ins = S(pr, tilt, {"bolt_f*": (1, 1, 1)})
	loop("reload", t, [(0.0, S(pr, lift(0))), (0.25, S(pr, tilt)), (0.55, slide), (0.95, ins), (1.2, S(ins, {"lever": (0, 0, -34)})),
		(1.6, S(ins, {"lever": (0, 0, -10), "drum": (120, 0, 0)})), (1.601, S(pr, tilt, {"lever": (0, 0, -10)})),
		(1.8, S(pr, tilt)), (2.2, S(pr, tilt)), (2.4, S(pr, lift(0)))])
	return A


def glow_sheet(rig):
	"""No part of the cyclebow glows: a clear sheet for the renderer's glow layer, which expects the file."""
	return Image.new("RGBA", (rig.sheet.w, rig.sheet.h), (0, 0, 0, 0))


R2 = 0.7071067811865476
# the model laid in the item as the dueling pistol is (tools/gen_guns_geckolib.py FLINTLOCK_FRAME): muzzle (+x) up and to the
# left, top (+y) up and to the right, side (z) out of the sprite
PISTOL = ((-R2, R2, 0.0), (R2, R2, 0.0), (0.0, 0.0, -1.0))
MAX_SCALE, FIT = 0.78, 15.6    # the model is scaled to fill the item's 16 cube up to FIT px, never beyond MAX_SCALE


def frame_matrix(frame, pivot, centre, scale):
	rows = []
	for i in range(3):
		r = [scale * frame[i][j] for j in range(3)]
		t = (centre[i] - sum(scale * frame[i][j] * pivot[j] for j in range(3))) / 16
		rows.append([round(v, 6) for v in r] + [round(t, 6)])
	rows.append([0, 0, 0, 1])
	return [v for r in rows for v in r]


# the item's hand display: third person as the dueling pistol's (a little larger, the gun is scaled to fill the 16 cube); first
# person turned so the muzzle points ahead and well to the left with the top toward the camera, so the whole bow arc shows
DISPLAY = {
	"thirdperson_righthand": {"rotation": [10, -90, 55], "translation": [0, 2.0, 0.5], "scale": [0.95, 0.95, 0.95]},
	"thirdperson_lefthand": {"rotation": [10, 90, -55], "translation": [0, 2.0, 0.5], "scale": [0.95, 0.95, 0.95]},
	"firstperson_righthand": {"rotation": [42.3, -25.2, 73.4], "translation": [-2, 4, 0], "scale": [0.6, 0.6, 0.6]},
	"firstperson_lefthand": {"rotation": [42.3, 25.2, -73.4], "translation": [-2, 4, 0], "scale": [0.6, 0.6, 0.6]},
}


def fit_frame(art):
	"""(pivot, centre, scale) laying the model in the item: the pistol's frame, scaled so the whole of it (string drawn or slack, any
	chamber) stays inside the 16 cube with a margin, and centred."""
	from . import pv_cyclebow as P
	mod = P.Model(art)
	ident = (0.0, 0.0, 0.0)
	lo, hi = P.item_bounds(mod, PISTOL, ident, ident, 1.0, [("idle", 0.0, ()), ("spent", 0.0, ()), ("idle", 1.0, ())])
	ext = [hi[i] - lo[i] for i in range(3)]
	scale = round(min(MAX_SCALE, FIT / max(ext)) - 0.005, 2)
	mid = [(hi[i] + lo[i]) / 2 for i in range(3)]
	pivot = tuple(round(sum(PISTOL[i][j] * mid[i] for i in range(3)), 3) for j in range(3))     # F is orthonormal: F^T mid
	return pivot, (8.0, 8.0, 8.0), scale


def icon():
	"""Placeholder replaced below by the drawn icon (see icon_image)."""
	return icon_image()


def icon_image():
	from . import icon_cyclebow
	return icon_cyclebow.draw(SLOTS)


def build():
	rig = build_rig()
	an = anims()
	art = write_bbmodel(rig, an, SLOTS, NAME)
	geo, animd = geckolib(art, NAME, an)
	g = dump_min(os.path.join(POWERS, "geckolib", "models", "entity", NAME + ".geo.json"), geo)
	a = dump_min(os.path.join(POWERS, "geckolib", "animations", "entity", NAME + ".animation.json"), animd)
	img = rig.sheet.render(SLOTS)
	t = save_png(img, os.path.join(POWERS, "textures", "entity", NAME + ".png"))
	gl = save_png(glow_sheet(rig), os.path.join(POWERS, "textures", "entity", NAME + "_glow.png"))
	ic = icon()
	save_png(ic, os.path.join(POWERS, "textures", "item", "hunters_gear", "cyclebow.png"))
	from . import icon_cyclebow
	cart = icon_cyclebow.draw_cartridge(SLOTS)
	save_png(cart, os.path.join(POWERS, "textures", "item", "hunters_gear", "cyclebow_cartridge.png"))
	write_json(os.path.join(POWERS, "models", "item", "hunters_gear", "cyclebow_cartridge.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:item/hunters_gear/cyclebow_cartridge"}})
	write_json(os.path.join(POWERS, "items", "cyclebow_cartridge.json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:item/hunters_gear/cyclebow_cartridge"}})
	write_json(os.path.join(POWERS, "models", "item", "hunters_gear", "cyclebow.json"), {"parent": "minecraft:item/handheld", "textures": {"layer0": "jaymospowers:item/hunters_gear/cyclebow"}, "display": DISPLAY})
	flat = {"type": "minecraft:model", "model": "jaymospowers:item/hunters_gear/cyclebow"}
	write_json(os.path.join(POWERS, "items", "cyclebow.json"), {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
		"cases": [{"when": ["gui", "ground", "fixed"], "model": flat}],
		"fallback": {"type": "jaymospowers:animated_gun", "gun": "cyclebow", "base": "jaymospowers:item/hunters_gear/cyclebow",
			"transformation": frame_matrix(PISTOL, *fit_frame(art))}}})
	note(id="cyclebow_icon", group="T-E4 cyclebow", kind="item icon 16x16 + model + item definition (animated_gun in hand, icon in gui/ground/frame)",
		files=["textures/item/hunters_gear/cyclebow.png", "models/item/hunters_gear/cyclebow.json", "items/cyclebow.json"], colours=colours(ic))
	note(id="cyclebow", group="T-E4 cyclebow", kind="GeckoLib gun (animated_gun): model, animations, texture, glow", files=[g, a, t, gl, "art/hunters-road-8/gun_cyclebow.bbmodel"],
		colours=colours(img), bones=len(rig.bones), cubes=len(rig.elements),
		anims=[(x["short"], x["length"], x["loop"]) for x in an])
	return rig, an

"""T-E4 the cyclebow: a one-handed revolving crossbow. A three-chamber drum sits behind a short barrel and the prod (two
laminated limbs and a string); each chamber holds one short bolt, the string is drawn back behind the drum and let go, and
the drum turns a third of a way so the next bolt comes up in order. A brass cartridge loads all three at once.

Built as a GeckoLib gun the way the flintlock guns are (client/armory/guns: item model type jaymospowers:animated_gun,
geckolib/models/entity/gun_cyclebow.geo.json, its animations and its texture with a glow sheet): the model lies along +x
(muzzle), +y up, z across and centred at z = 8, as the dueling pistol's does, so FLINTLOCK_FRAME-style placement carries over.
The six standard moves of GunAnimatable are here (idle, spent, aim, reload, draw, fire) with the cyclebow's own:

  idle_2, idle_1          loaded with two or one bolts left, string drawn
  spent                   no bolts, string relaxed
  loading_1, loading_2    one or two bolts loaded, not yet drawn
  fire, fire_2, fire_1    the top bolt leaves, the string snaps, the drum cycles and the string draws again
                          (3 to 2 bolts, 2 to 1; fire_1 ends spent)
  cycle                   the drum turns a third with the cocking lever, bolts as they were
  load_1, load_2, load_3  one bolt slides into the top chamber and the drum turns (load_3 ends drawn and ready)
  cartridge_load          the cartridge slides in behind the drum, all three bolts load, the lever draws the string
"""
from __future__ import annotations

import json
import os

from PIL import Image

from . import common as C
from .common import ALL, POWERS, colours, note, save_png, write_json
from .rig import IndexedSheet, Rig, S, anim, descendants, dump_min, geckolib, tag, write_bbmodel

NAME = "gun_cyclebow"
Z0 = 8.0
SLOTS = {"grip": C.LEATHER, "wood": C.HAFT, "leatherdk": C.LEATHER_DK, "steel": C.STEEL, "dsteel": C.DARK_STEEL, "brass": C.BRASS, "bwood": C.BOLT_WOOD,
	"feather": C.FEATHER, "lamp": C.AMBER, "string": C.BONE, "limb": C.LEATHER, "silver": C.SILVER}
CH = 2.1            # chamber centre's distance from the drum axis
AXIS = (5.6, 8.0)   # drum axis (y, z in model terms: x = 5.6 along the barrel)
DRAWN_X = 8.2       # how far the nut comes back when the string is drawn
HID = 0.001


def Bx(b, bone, tag_, frm, to, slot, detail=None, **kw):
	"""A box with z given relative to the model's centre line (z = 8 in the model)."""
	return b.box(bone, tag_, (frm[0], frm[1], frm[2] + Z0), (to[0], to[1], to[2] + Z0), slot, detail, **kw)


@tag("laminate")
def p_laminate(sheet, r):
	"""Laminated limbs: a pale and a dark layer along the top and a lit edge."""
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "limb", 5 if (n == "up" and x == x0) else 4 if y == y0 else 2 if y == y1 - 1 else 3)


@tag("gripwrap")
def p_grip(sheet, r):
	"""A leather-wrapped grip: bands of dark thong every third row."""
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "grip", 2 if (y - y0) % 3 == 2 else (5 if x == x0 else 3 if (y - y0) % 3 == 0 else 4))


@tag("lamps")
def p_lamps(sheet, r):
	for n in ("north", "south", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "brass", 4 if (x + y) % 2 else 3)
		sheet.put(x0 + (x1 - x0) // 2, y0 + (y1 - y0) // 2, "lamp", 6)


@tag("bands")
def p_bands(sheet, r):
	"""The drum's flats: a dark seam a third of the way along and brass bands at both ends."""
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		w = x1 - x0
		for y in range(y0, y1):
			for x in range(x0, x1):
				lx = x - x0
				if n in ("north", "south", "up") and (lx == 0 or lx == w - 1):
					sheet.put(x, y, "brass", 4 if y == y0 else 3)
				elif n in ("north", "south", "up") and lx == w // 3:
					sheet.put(x, y, "dsteel", 2)


@tag("rivets")
def p_rivets(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "dsteel", 4 if y == y0 else 2 if (y == y1 - 1 or x == x1 - 1) else 3)
		if x1 - x0 >= 4 and y1 - y0 >= 3:
			sheet.put(x0 + 1, y0 + 1, "steel", 6)
			sheet.put(x1 - 2, y0 + 1, "steel", 6)


def chamber(theta):
	import math
	t = math.radians(theta)
	return (AXIS[0], AXIS[1] + CH * math.sin(t), CH * math.cos(t))   # (x, y, z rel)


SLOT_THETA = {"top": 90.0, "ur": 330.0, "ul": 210.0}


def build_rig():
	sheet = IndexedSheet(128, 128)
	b = Rig(NAME, sheet)
	b.bone("root", None, (0, 0, 0))
	b.bone("gun", "root", (3.0, 4.0, Z0))
	# ---- the frame, grip and barrel
	Bx(b, "gun", "grip", (0.6, 0.4, -1.2), (3.0, 6.0, 1.2), "grip", p_grip, rotation=(0, 0, -16), origin=(1.8, 6.0, Z0))
	Bx(b, "gun", "grip_cap", (0.2, -0.2, -1.5), (3.3, 0.8, 1.5), "brass", rotation=(0, 0, -16), origin=(1.8, 6.0, Z0))
	Bx(b, "gun", "butt", (-0.8, 5.6, -1.5), (2.4, 8.8, 1.5), "leatherdk")
	Bx(b, "gun", "butt_band", (-0.9, 7.8, -1.6), (2.4, 8.6, 1.6), "brass")
	Bx(b, "gun", "frame", (1.6, 4.2, -1.3), (11.0, 6.0, 1.3), "dsteel", p_rivets)
	Bx(b, "gun", "guard_f", (7.2, 2.4, -0.4), (8.0, 4.4, 0.4), "steel")
	Bx(b, "gun", "guard_b", (4.8, 2.4, -0.4), (8.0, 3.0, 0.4), "steel")
	Bx(b, "gun", "plate_r", (2.2, 4.8, -2.5), (2.8, 11.8, 2.5), "steel", p_rivets)
	Bx(b, "gun", "plate_f", (8.2, 4.8, -2.5), (8.8, 11.8, 2.5), "steel", p_rivets)
	Bx(b, "gun", "strap_a", (2.8, 4.8, -2.5), (8.2, 5.6, -2.1), "steel")
	Bx(b, "gun", "strap_b", (2.8, 4.8, 2.1), (8.2, 5.6, 2.5), "steel")
	Bx(b, "gun", "rail", (8.8, 8.6, -0.9), (12.4, 9.6, 0.9), "wood")
	Bx(b, "gun", "lip_a", (8.8, 9.6, -0.9), (12.4, 10.9, -0.5), "wood")
	Bx(b, "gun", "lip_b", (8.8, 9.6, 0.5), (12.4, 10.9, 0.9), "wood")
	Bx(b, "gun", "under", (8.8, 6.4, -1.0), (11.4, 8.6, 1.0), "dsteel")
	Bx(b, "gun", "foot_top", (12.4, 8.4, -1.6), (13.2, 9.2, 1.6), "steel")
	Bx(b, "gun", "foot_a", (12.4, 6.8, -1.6), (13.2, 8.4, -0.9), "steel")
	Bx(b, "gun", "foot_b", (12.4, 6.8, 0.9), (13.2, 8.4, 1.6), "steel")
	Bx(b, "gun", "sight", (-0.6, 9.2, -0.3), (0.2, 10.4, 0.3), "steel")
	Bx(b, "gun", "catch", (1.2, 9.2, -0.7), (2.4, 10.6, 0.7), "steel")
	# ---- the drum: a twelve-sided barrel of three boxes, a ratchet ring behind, three chambers with a bolt each
	b.bone("drum", "gun", (AXIS[0], AXIS[1], Z0))
	for i, rx in enumerate((0, 30, 60)):
		shade = ({}, dict(hi=4, mid=3, side=3, back=3, lo=2, dark=1), dict(hi=3, mid=3, side=2, back=2, lo=1, dark=1))[i]
		Bx(b, "drum", f"core{i}", (3.2, 5.8, -2.2), (8.0, 10.2, 2.2), "steel", p_bands, rotation=(rx, 0, 0), origin=(AXIS[0], AXIS[1], Z0), shade=shade)
	for i, rx in enumerate((0, 45)):
		Bx(b, "drum", f"ratchet{i}", (2.8, 5.6, -2.4), (3.3, 10.4, 2.4), "brass", p_lamps, rotation=(rx, 0, 0), origin=(AXIS[0], AXIS[1], Z0))
	Bx(b, "drum", "ring_f", (8.0, 6.2, -2.0), (8.3, 9.8, 2.0), "brass", rotation=(0, 0, 0))
	for name, th in SLOT_THETA.items():
		cx, cy, cz = chamber(th)
		Bx(b, "drum", f"tube_{name}", (3.1, cy - 0.95, cz - 0.95), (8.3, cy + 0.95, cz + 0.95), "dsteel")
		b.bone(f"bolt_{name}", "drum", (cx, cy, cz + Z0))
		Bx(b, f"bolt_{name}", f"shaft_{name}", (3.5, cy - 0.4, cz - 0.4), (8.7, cy + 0.4, cz + 0.4), "bwood")
		Bx(b, f"bolt_{name}", f"head_{name}", (8.7, cy - 0.6, cz - 0.6), (9.9, cy + 0.6, cz + 0.6), "steel")
		Bx(b, f"bolt_{name}", f"fin_a_{name}", (3.3, cy - 1.1, cz - 0.1), (4.3, cy + 1.1, cz + 0.1), "feather")
		Bx(b, f"bolt_{name}", f"fin_b_{name}", (3.3, cy - 0.1, cz - 1.1), (4.3, cy + 0.1, cz + 1.1), "feather")
	# ---- the cartridge: a brass disc with three bolt stubs, slid in behind the drum
	b.bone("cartridge", "gun", (AXIS[0], AXIS[1], Z0))
	for i, rx in enumerate((0, 30, 60)):
		Bx(b, "cartridge", f"disc{i}", (1.0, 5.6, -2.4), (2.1, 10.4, 2.4), "brass", p_lamps, rotation=(rx, 0, 0), origin=(AXIS[0], AXIS[1], Z0))
	for name, th in SLOT_THETA.items():
		cx, cy, cz = chamber(th)
		Bx(b, "cartridge", f"stub_{name}", (2.1, cy - 0.6, cz - 0.6), (4.2, cy + 0.6, cz + 0.6), "bwood")
	# ---- the prod: a boss, two laminated limbs bending forward at the tips, the string
	b.bone("prod", "gun", (10.7, 10.1, Z0))
	Bx(b, "prod", "boss", (10.0, 9.0, -1.3), (11.4, 11.2, 1.3), "dsteel", p_rivets)
	for side, sz in (("r", 1), ("l", -1)):
		b.bone(f"limb_{side}", "prod", (10.7, 10.1, Z0 + sz * 1.1))
		Bx(b, f"limb_{side}", f"limb_a_{side}", (10.1, 9.5, 1.1 if sz > 0 else -4.8), (11.3, 10.7, 4.8 if sz > 0 else -1.1), "limb", p_laminate)
		b.bone(f"limb_{side}_tip", f"limb_{side}", (10.7, 10.1, Z0 + sz * 4.8))
		Bx(b, f"limb_{side}_tip", f"limb_b_{side}", (10.4, 9.6, 4.8 if sz > 0 else -8.0), (11.4, 10.6, 8.0 if sz > 0 else -4.8), "limb", p_laminate)
		Bx(b, f"limb_{side}_tip", f"nock_{side}", (10.0, 9.9, 7.4 if sz > 0 else -8.4), (11.0, 10.9, 8.4 if sz > 0 else -7.4), "steel")
		# the string half: from the nock in to the middle, hung on the tip so it follows the limb
		b.bone(f"string_{side}", f"limb_{side}_tip", (10.5, 10.4, Z0 + sz * 8.2))
		Bx(b, f"string_{side}", f"cord_{side}", (10.3, 10.25, 0.0 if sz > 0 else -8.2), (10.7, 10.55, 8.2 if sz > 0 else 0.0), "string")
	b.bone("nut", "gun", (10.5, 10.4, Z0))
	Bx(b, "nut", "nut_block", (10.0, 9.9, -0.5), (11.0, 10.9, 0.5), "steel")
	# ---- the cocking lever and the trigger
	b.bone("lever", "gun", (4.8, 4.6, Z0))
	Bx(b, "lever", "lever_arm", (4.4, 0.6, -0.5), (5.4, 4.8, 0.5), "leatherdk")
	Bx(b, "lever", "lever_knob", (4.0, 0.0, -0.9), (5.8, 1.4, 0.9), "wood")
	b.bone("trigger", "gun", (6.2, 4.2, Z0))
	Bx(b, "trigger", "trig", (6.0, 2.8, -0.4), (6.6, 4.2, 0.4), "steel")
	return b


# ---------------------------------------------------------------- animation poses
BOLTS = ("top", "ur", "ul")


def pose(drawn=False, bolts=BOLTS, drum=0.0, **over):
	"""Every animated bone's value: string and limbs drawn or relaxed, which bolts show, the drum's turn."""
	d = {
		"gun": (0, 0, 0), "gun@": (0, 0, 0), "drum": (drum, 0, 0), "lever": (0, 0, 0), "trigger": (0, 0, 0),
		"nut@": (-DRAWN_X, 0, 0) if drawn else (0, 0, 0),
		"string_r": (0, 53, 0) if drawn else (0, 0, 0), "string_l": (0, -53, 0) if drawn else (0, 0, 0),
		"string_r*": (1, 1, 1.41) if drawn else (1, 1, 1), "string_l*": (1, 1, 1.41) if drawn else (1, 1, 1),
		"limb_r_tip": (0, -8, 0) if drawn else (0, 0, 0), "limb_l_tip": (0, 8, 0) if drawn else (0, 0, 0),
		"cartridge*": (HID,) * 3, "cartridge@": (-9, 6, 0),
	}
	for n in BOLTS:
		d[f"bolt_{n}*"] = (1, 1, 1) if n in bolts else (HID,) * 3
		d[f"bolt_{n}@"] = (0, 0, 0)
	d.update(over)
	return d


def keys(*frames):
	"""frames: (t, pose dict) pairs."""
	return list(frames)


def lift(deg):
	return {"gun": (0, 0, deg)}


def anims():
	m = "gun_cyclebow"
	A = []
	loop = lambda short, length, ks: A.append(anim(m, short, length, "loop", ks, interp="linear"))  # noqa: E731
	once = lambda short, length, ks: A.append(anim(m, short, length, "once", ks, interp="linear", hold=True))  # noqa: E731

	def hold_pose(short, **kw):
		p0 = pose(**kw)
		p1 = S(p0, {"gun": (0, 0, 0.4), "gun@": (0, 0.05, 0)})
		loop(short, 2.0, [(0.0, p0), (1.0, p1), (2.0, p0)])
	hold_pose("idle", drawn=True)
	hold_pose("idle_2", drawn=True, bolts=("top", "ur"))
	hold_pose("idle_1", drawn=True, bolts=("top",))
	hold_pose("spent", drawn=False, bolts=())
	hold_pose("loading_1", drawn=False, bolts=("ul",))
	hold_pose("loading_2", drawn=False, bolts=("ur", "ul"))
	# aim: loaded, a faint sway of the muzzle
	base = pose(drawn=True)
	loop("aim", 2.0, [(0.0, S(base, lift(0))), (0.5, S(base, lift(0.35))), (1.0, S(base, lift(0))), (1.5, S(base, lift(-0.25))), (2.0, S(base, lift(0)))])
	# draw: swung up into the hand
	once("draw", 0.45, [(0.0, S(base, lift(-55), {"gun@": (-3, 0, 0)})), (0.25, S(base, lift(6))), (0.36, S(base, lift(-2))), (0.45, base)])

	def fire_move(short, bolts_before, bolts_after, cycles):
		"""The top bolt leaves, the string snaps and the limbs spring; then (if cycles) the lever throws, the drum turns a
		third, the bolts shift into their places and the string is drawn again."""
		b0 = pose(drawn=True, bolts=bolts_before)
		fired = pose(drawn=False, bolts=tuple(n for n in bolts_before if n != "top"))
		ks = [(0.0, b0),
			(0.03, S(b0, {"trigger": (0, 0, -22)})),
			(0.05, S(b0, {"trigger": (0, 0, -22), "gun": (0, 0, 2), "gun@": (-0.6, 0, 0)})),
			# the string lets go: the bolt is pushed out front
			(0.09, S(fired, {"trigger": (0, 0, -22), "limb_r_tip": (0, 7, 0), "limb_l_tip": (0, -7, 0), "string_r": (0, -4, 0), "string_l": (0, 4, 0),
				"gun": (0, 0, 9), "gun@": (-1.4, 0, 0), "bolt_top*": (1, 1, 1), "bolt_top@": (6, 0, 0)})),
			(0.13, S(fired, {"trigger": (0, 0, -10), "limb_r_tip": (0, -3, 0), "limb_l_tip": (0, 3, 0), "gun": (0, 0, 12), "gun@": (-1.0, 0, 0),
				"bolt_top*": (HID,) * 3, "bolt_top@": (16, 0, 0)})),
			(0.30, S(fired, {"gun": (0, 0, 3), "gun@": (-0.2, 0, 0), "limb_r_tip": (0, 1.5, 0), "limb_l_tip": (0, -1.5, 0)})),
			(0.40 if cycles else 0.35, fired)]
		if cycles:
			rot = fired
			after = pose(drawn=False, bolts=bolts_after)
			drawn_after = pose(drawn=True, bolts=bolts_after)
			ks += [
				(0.5, S(rot, {"lever": (0, 0, -32)})),
				(0.62, S(rot, {"lever": (0, 0, -32), "drum": (-60, 0, 0)})),
				(0.74, S(rot, {"lever": (0, 0, -8), "drum": (-120, 0, 0)})),
				# the drum is back at its rest angle with the bolts in the places they have turned to
				(0.741, S(after, {"lever": (0, 0, -8)})),
				(0.78, S(after, {"lever": (0, 0, 0)})),
				(0.86, S(drawn_after, {"nut@": (-DRAWN_X * 0.5, 0, 0), "string_r": (0, 20, 0), "string_l": (0, -20, 0), "string_r*": (1, 1, 1.1), "string_l*": (1, 1, 1.1),
					"limb_r_tip": (0, -3, 0), "limb_l_tip": (0, 3, 0)})),
				(0.95, drawn_after)]
			length = 0.95
		else:
			length = 0.35
		return length, ks

	for short, before, after, cyc in (("fire", BOLTS, ("top", "ur"), True), ("fire_2", ("top", "ur"), ("top",), True), ("fire_1", ("top",), (), False)):
		length, ks = fire_move(short, before, after, cyc)
		once(short, length, ks)
	# cycle: the lever throws and the drum turns a third (three bolts: it looks the same afterwards)
	b3 = pose(drawn=True)
	once("cycle", 0.55, [(0.0, b3), (0.1, S(b3, {"lever": (0, 0, -32)})), (0.25, S(b3, {"lever": (0, 0, -32), "drum": (-30, 0, 0)})),
		(0.4, S(b3, {"lever": (0, 0, -8), "drum": (-120, 0, 0)})), (0.401, S(b3, {"lever": (0, 0, -8)})), (0.55, b3)])

	def load(short, before, after, finish):
		"""One bolt slides into the top chamber from behind (its fins first), the drum turns a third; `finish` then draws the
		string (the last one)."""
		p0 = pose(drawn=False, bolts=before)
		slide0 = S(p0, {"bolt_top*": (1, 1, 1), "bolt_top@": (-7, 0, 0)})
		ins = S(p0, {"bolt_top*": (1, 1, 1), "bolt_top@": (0, 0, 0)})
		ks = [(0.0, p0), (0.04, S(slide0, lift(-4))), (0.3, S(ins, lift(-1))), (0.36, S(ins, lift(1.5))), (0.42, S(ins, lift(0)))]
		turned = S(ins, {"drum": (-120, 0, 0)})
		ks += [(0.5, S(ins, {"lever": (0, 0, -32)})), (0.7, S(turned, {"lever": (0, 0, -8)}))]
		nxt = pose(drawn=False, bolts=after)
		if finish:
			dr = pose(drawn=True, bolts=after)
			ks += [(0.701, S(nxt, {"lever": (0, 0, -8)})), (0.78, S(nxt, {"lever": (0, 0, 0)})),
				(0.95, S(dr, {"nut@": (-DRAWN_X * 0.5, 0, 0), "string_r": (0, 20, 0), "string_l": (0, -20, 0), "string_r*": (1, 1, 1.1), "string_l*": (1, 1, 1.1)})),
				(1.05, dr)]
			length = 1.05
		else:
			ks += [(0.701, S(nxt, {"lever": (0, 0, -8)})), (0.78, nxt)]
			length = 0.78
		return length, ks

	for short, before, after, fin in (("load_1", (), ("ul",), False), ("load_2", ("ul",), ("ur", "ul"), False), ("load_3", ("ur", "ul"), BOLTS, True)):
		length, ks = load(short, before, after, fin)
		once(short, length, ks)
	# cartridge: it slides in from above and behind, seats, the three bolts load, it falls away, the lever draws the string
	p0 = pose(drawn=False, bolts=())
	carr = lambda x, y: {"cartridge*": (1, 1, 1), "cartridge@": (x, y, 0)}  # noqa: E731
	full = pose(drawn=False, bolts=BOLTS)
	dr = pose(drawn=True)
	once("cartridge_load", 1.2, [
		(0.0, S(p0, carr(-9, 6), lift(0))),
		(0.05, S(p0, carr(-9, 6), lift(-3))),
		(0.3, S(p0, carr(-3, 1.4), lift(-3))),
		(0.4, S(p0, carr(0, 0), lift(-1))),
		(0.46, S(p0, carr(-0.5, 0), lift(1.5))),
		(0.5, S(full, {"cartridge*": (HID,) * 3, "cartridge@": (-9, 6, 0)}, lift(0.5))),
		(0.56, S(full, lift(0))),
		(0.65, S(full, {"lever": (0, 0, -32)})),
		(0.85, S(full, {"lever": (0, 0, -8), "nut@": (-DRAWN_X * 0.6, 0, 0), "string_r": (0, 30, 0), "string_l": (0, -30, 0), "string_r*": (1, 1, 1.2), "string_l*": (1, 1, 1.2)})),
		(1.0, S(dr, {"lever": (0, 0, 0)})),
		(1.2, dr)])
	# reload: the loop the state plays while a reload is under way (gun tilted up, bolts sliding in, the drum turning)
	t = 2.4
	pr = pose(drawn=False, bolts=())
	tilt = lift(40)
	slide = S(pr, tilt, {"bolt_top*": (1, 1, 1), "bolt_top@": (-7, 0, 0)})
	ins = S(pr, tilt, {"bolt_top*": (1, 1, 1)})
	loop("reload", t, [(0.0, S(pr, lift(0))), (0.25, S(pr, tilt)), (0.55, slide), (0.95, ins), (1.2, S(ins, {"lever": (0, 0, -32)})),
		(1.6, S(ins, {"lever": (0, 0, -8), "drum": (-120, 0, 0)})), (1.601, S(pr, tilt, {"lever": (0, 0, -8)})),
		(1.8, S(pr, tilt)), (2.2, S(pr, tilt)), (2.4, S(pr, lift(0)))])
	return A


def glow_sheet(rig, palette):
	"""Only the lamp pixels, full bright (the renderer draws textures/entity/gun_cyclebow_glow.png over the model)."""
	img = Image.new("RGBA", (rig.sheet.w, rig.sheet.h), (0, 0, 0, 0))
	px = img.load()
	for y in range(rig.sheet.h):
		for x in range(rig.sheet.w):
			cell = rig.sheet.grid[y][x]
			if cell and cell[0] == "lamp":
				px[x, y] = tuple(palette["lamp"][cell[1]]) + (255,)
	return img


R2 = 0.7071067811865476
# the model laid in the item as the dueling pistol is (tools/gen_guns_geckolib.py FLINTLOCK_FRAME): muzzle (+x) up and to the
# left, top (+y) up and to the right, side (z) out of the sprite
PISTOL = ((-R2, R2, 0.0), (R2, R2, 0.0), (0.0, 0.0, -1.0))
PIVOT, CENTRE, SCALE = (6.1, 5.8, 8.0), (7.8, 8.2, 8.0), 0.78


def frame_matrix(frame, pivot, centre, scale):
	rows = []
	for i in range(3):
		r = [scale * frame[i][j] for j in range(3)]
		t = (centre[i] - sum(scale * frame[i][j] * pivot[j] for j in range(3))) / 16
		rows.append([round(v, 6) for v in r] + [round(t, 6)])
	rows.append([0, 0, 0, 1])
	return [v for r in rows for v in r]


def icon():
	"""The cyclebow as a flat icon: grip bottom left, the drum with brass bands on the rail, the prod across the tip."""
	from .m_arms import D
	s = C.Spr(16)
	d = D(s, 1.0, 15.0)
	d.rect("grip", 2.0, 4.6, 0.2, 4.6)
	d.rect("leatherdk", 0.0, 3.2, -1.6, 0.4)
	d.rect("wood", 3.0, 14.0, -0.7, 0.7)
	d.rect("dsteel", 4.4, 10.0, -2.6, 1.8)
	d.rect("steel", 5.2, 9.2, -2.0, 1.2)
	d.rect("brass", 4.4, 5.2, -2.6, 1.8)
	d.rect("brass", 9.2, 10.0, -2.6, 1.8)
	d.rect("limb", 12.6, 14.0, -6.8, 6.8)
	d.rect("steel", 12.6, 14.0, -7.4, -6.6)
	d.rect("steel", 12.6, 14.0, 6.6, 7.4)
	d.line("string", 11.4, -6.8, 11.4, 6.8, 0.8)
	d.dot("amber", 7.2, -0.4, 6)
	return s.render(dict(ALL, grip=C.LEATHER, limb=C.LEATHER, string=C.BONE, amber=C.AMBER))


def build():
	rig = build_rig()
	an = anims()
	art = write_bbmodel(rig, an, SLOTS, NAME)
	geo, animd = geckolib(art, NAME, an)
	g = dump_min(os.path.join(POWERS, "geckolib", "models", "entity", NAME + ".geo.json"), geo)
	a = dump_min(os.path.join(POWERS, "geckolib", "animations", "entity", NAME + ".animation.json"), animd)
	img = rig.sheet.render(SLOTS)
	t = save_png(img, os.path.join(POWERS, "textures", "entity", NAME + ".png"))
	gl = save_png(glow_sheet(rig, SLOTS), os.path.join(POWERS, "textures", "entity", NAME + "_glow.png"))
	ic = icon()
	save_png(ic, os.path.join(POWERS, "textures", "item", "hunters_gear", "cyclebow.png"))
	write_json(os.path.join(POWERS, "models", "item", "hunters_gear", "cyclebow.json"), {"parent": "minecraft:item/handheld", "textures": {"layer0": "jaymospowers:item/hunters_gear/cyclebow"}})
	flat = {"type": "minecraft:model", "model": "jaymospowers:item/hunters_gear/cyclebow"}
	write_json(os.path.join(POWERS, "items", "cyclebow.json"), {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
		"cases": [{"when": ["gui", "ground", "fixed"], "model": flat}],
		"fallback": {"type": "jaymospowers:animated_gun", "gun": "cyclebow", "base": "jaymospowers:item/hunters_gear/cyclebow",
			"transformation": frame_matrix(PISTOL, PIVOT, CENTRE, SCALE)}}})
	note(id="cyclebow_icon", group="T-E4 cyclebow", kind="item icon 16x16 + model + item definition (animated_gun in hand, icon in gui/ground/frame)",
		files=["textures/item/hunters_gear/cyclebow.png", "models/item/hunters_gear/cyclebow.json", "items/cyclebow.json"], colours=colours(ic))
	note(id="cyclebow", group="T-E4 cyclebow", kind="GeckoLib gun (animated_gun): model, animations, texture, glow", files=[g, a, t, gl, "art/hunters-road-8/gun_cyclebow.bbmodel"],
		colours=colours(img), bones=len(rig.bones), cubes=len(rig.elements),
		anims=[(x["short"], x["length"], x["loop"]) for x in an])
	return rig, an

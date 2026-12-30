"""
The uniforms of the Farwatch's Patrol, one for each rank: the suit under them (a clothing sheet) and the raised pieces worn
over it (a Blockbench project: plate, belt, tabard, coat, cape), all our own.

- rookie (four colours): the Patrol's old cut, a fitted suit, a pale chest plate and shoulder guards, white gloves and boots,
  with the Farwatch's star-iron pin where the gold badge was.
- officer, sergeant: the same cut in the Farwatch's colours, pale plate over charcoal, a cloth tabard under it. The officer
  adds forearm guards; the sergeant layered shoulders, knee and shin guards and a longer tabard.
- inspector: a long watch coat to the shin, a plate gorget over it, a baldric, deep cuffs.
- commander: the rookie's plate in black over a half jacket that stops at the ribs, red along its edges, with three-layer
  shoulders and light in their cracks.

Each rank has its colour (trim, belt plate, seams): gray, blue, green, gold, red.

The bones are named for PatrolUniformLayer: chest and cape, waist (the belt) with front and back (the cloth below it, which gives
way to the legs), right_arm, right_leg and right_boot (and left). Blockbench space: y up, feet at 0,
the front at -z, the wearer's right at +x.

Run from the project root: python3 -I kingdoms/tools/gen_patrol_uniforms.py   (needs Pillow)
"""
import json
import math
import os
import random
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import gen_tomb_undead as kit  # noqa: E402
import gen_zfighter_outfits as zf  # noqa: E402
from gen_tomb_undead import Builder  # noqa: E402
from gen_farwatch_looks import PIN  # noqa: E402

kit.CLEAN = True
sea, BODY, JACKET, ARMS, SLEEVES, LEGS, SIDES = zf.sea, zf.BODY, zf.JACKET, zf.ARMS, zf.SLEEVES, zf.LEGS, zf.SIDES
ROOT = kit.ROOT
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
CLOTHES = os.path.join(ASSETS, "skins", "clothing", "zfighter")

# ---- colours: a ramp each, darkest first, the hue turning cooler as it darkens
def ramp(*hexes):
	return [tuple(int(h[k:k + 2], 16) for k in (0, 2, 4)) for h in hexes]


PALE = ramp("6d6880", "928da2", "b4b0c0", "cfccd8", "e8e6ee")
WHITE = ramp("7f8494", "a6abb8", "c8ccd4", "e0e2e6", "f6f5f0")
DARK = ramp("121118", "1d1b26", "2b2936", "3f3c4c", "615c70")
LEATHER = ramp("26191a", "3a2622", "52352b", "6d4937", "8c6449")
IRON = ramp("3c3a48", "5c5a6a", "807e8e", "a8a6b4", "d2d0da")
TABARD = ramp("2f2a42", "413a5a", "544c70", "685f86", "7e759c")
COAT = ramp("1f1b31", "2c2745", "3a345a", "4a436f", "5f5788")
NIGHT = ramp("0f0d18", "181526", "231f36", "302a48", "40395c")
CAPE = ramp("1c1230", "2a1b48", "3a265f", "4c3478", "624795")
TRIM = {"gray": ramp("4c4a56", "6f6d7a", "94929f", "b4b2bd", "d6d4dc"), "blue": ramp("1c3a6e", "2c5a9e", "5692dc", "7fb2ee", "b8d8ff"),
	"green": ramp("1d4a30", "2f7446", "54b068", "82d08e", "bdf0c0"), "gold": ramp("6a451a", "a07026", "e2b446", "f2d070", "fff0b0"),
	"red": ramp("5e1420", "9a2430", "d44642", "f07a5c", "ffc89a"), "violet": ramp("3a1f60", "64409c", "966ed4", "ba92e8", "eedcff"),
	"teal": ramp("12464c", "1f7078", "3cbec8", "74dce0", "c0f6f4"), "crimson": ramp("4c1418", "7e2424", "c83c32", "e8705c", "ffb8a0")}


def dot(img, x, y, c, a=255):
	img.putpixel((x, y), tuple(c) + (a,))


def fill(r, img, c):
	for x in range(r[0], r[2]):
		for y in range(r[1], r[3]):
			dot(img, x, y, c)


# ---- how a face is painted (each returns a painter of (img, rect))
def plate(m, trim=None, edge="low", seam=0, worn=0):
	"""A plate: light along its top and leading edge, dark at its foot, a trim line on the edge asked for, panel lines."""
	def fx(img, r):
		x0, y0, x1, y1 = r
		w, h = x1 - x0, y1 - y0
		for x in range(x0, x1):
			for y in range(y0, y1):
				t = (y - y0) / max(1, h - 1)
				dot(img, x, y, m[3] if t < 0.55 else m[2])
		if seam and w >= 5:
			for x in range(x0 + seam, x1 - 1, seam):
				for y in range(y0 + 1, y1):
					dot(img, x, y, m[1])
					if x + 1 < x1:
						dot(img, x + 1, y, m[4] if (y - y0) < h // 2 else m[3])
		if h >= 2:
			for x in range(x0, x1):
				dot(img, x, y0, m[4])
				dot(img, x, y1 - 1, m[1])
		if w >= 3 and h >= 3:
			for y in range(y0 + 1, y1 - 1):
				dot(img, x1 - 1, y, m[1 if y > y0 + h // 2 else 2])
		if worn:
			for x in range(x0 + 1, x1 - 1):
				for y in range(y0 + 1, y1 - 1):
					if (x * 7 + y * 5 + x * y) % worn == 0:
						dot(img, x, y, m[1])
		if trim and h >= 3:
			y = y1 - 1 if edge == "low" else y0
			for x in range(x0, x1):
				dot(img, x, y, trim[2 if (x - x0) * 2 < w else 1])
				if h >= 5:
					dot(img, x, y - 1 if edge == "low" else y + 1, m[1])
	return fx


def cloth(m, trim=None, folds=3, torn=0, buttons=None, split=None):
	"""Cloth hanging: folds down it, darker to the hem, a trim line above the hem; torn away at the foot; a row of buttons."""
	def fx(img, r):
		x0, y0, x1, y1 = r
		w, h = x1 - x0, y1 - y0
		for x in range(x0, x1):
			f = (x - x0) % folds
			for y in range(y0, y1):
				t = (y - y0) / max(1, h - 1)
				k = (3 if f == 1 else 1 if f == folds - 1 else 2) - (1 if t > 0.75 else 0)
				if t < 0.15 and f == 1:
					k = 4
				dot(img, x, y, m[max(0, k)])
		if trim and h >= 5:
			for x in range(x0, x1):
				dot(img, x, y1 - 2, trim[2 if (x - x0) % folds else 1])
		if buttons:
			for x in buttons[0]:
				for y in range(y0 + buttons[1], y1 - 1, buttons[2]):
					dot(img, x0 + x, y, IRON[4])
					if y + 1 < y1:
						dot(img, x0 + x, y + 1, m[0])
		if split is not None:
			for y in range(y0, y1):
				dot(img, x0 + split, y, m[0])
		if torn:
			for x in range(x0, x1):
				cut = (0, 2, 1, 3, 0, 1, 3, 2, 0, 2, 1)[(x - x0) % 11] * torn // 3
				for y in range(y1 - cut, y1):
					dot(img, x, y, (0, 0, 0), 0)
	return fx


def strap(m, stud=None):
	def fx(img, r):
		x0, y0, x1, y1 = r
		for x in range(x0, x1):
			for y in range(y0, y1):
				dot(img, x, y, m[4] if y == y0 and y1 - y0 > 1 else m[1] if y == y1 - 1 and y1 - y0 > 1 else m[3 if (x - x0) % 4 == 1 else 2])
		if stud:
			for x in range(x0 + 1, x1 - 1, 3):
				dot(img, x, (y0 + y1) // 2, stud)
	return fx


def band(m):
	"""One even stripe of a colour, a shade darker at its ends."""
	def fx(img, r):
		x0, y0, x1, y1 = r
		for x in range(x0, x1):
			for y in range(y0, y1):
				dot(img, x, y, m[2 if x0 < x < x1 - 1 or x1 - x0 < 4 else 1])
	return fx


def pouch(m):
	def fx(img, r):
		x0, y0, x1, y1 = r
		strap(m)(img, r)
		if y1 - y0 >= 3:
			for x in range(x0, x1):
				dot(img, x, y0 + 1, m[0])
			if x1 - x0 >= 2:
				dot(img, (x0 + x1 - 1) // 2, y0 + 1, TRIM["gold"][2])
	return fx


def cracks(seams, turn=0):
	"""Dark plate split by cracks with light in them; {@code seams} keeps the lit pixels for the sheet drawn at full light."""
	hot = TRIM["red"]
	# from the upper corner across the plate, with two short branches: (across, down, how hot)
	path = ((1, 0, 1), (1, 1, 2), (2, 1, 3), (3, 2, 4), (4, 2, 3), (2, 2, 2), (2, 3, 1), (5, 3, 3), (6, 3, 2), (5, 4, 2), (7, 4, 1), (4, 1, 1), (4, 0, 1))

	def fx(img, r):
		plate(DARK)(img, r)
		x0, y0, x1, y1 = r
		w, h = x1 - x0, y1 - y0
		for a, d, k in path:
			a = a if not turn else w - 1 - a
			if 0 <= a < w and d < h and w >= 3 and h >= 3:
				dot(img, x0 + a, y0 + d, hot[k])
				if k > 1:
					seams.append((x0 + a, y0 + d))
	return fx


def star(under, at=None):
	"""The Farwatch's four-pointed star, laid over what {@code under} paints."""
	def fx(img, r):
		under(img, r)
		x0, y0, x1, y1 = r
		cx, cy = at or ((x1 - x0) // 2, (y1 - y0) // 2 - 1)
		for x, y, c in PIN:
			px, py = x0 + cx + x - 5, y0 + cy + y - 2
			if x0 <= px < x1 and y0 <= py < y1:
				dot(img, px, py, tuple(int(c[k:k + 2], 16) for k in (1, 3, 5)))
	return fx


ALL = ("up", "down", "north", "south", "east", "west")


class Kit:
	"""Builder with one painter for a cube's faces and others for some of them, and the bones PatrolUniformLayer knows."""

	def __init__(self, seed, size=128):
		self.b = Builder(size, size, seed)
		b = self.b
		b.bone("on_body", None, (0, 24, 0))
		b.bone("chest", "on_body", (0, 24, 0))
		b.bone("waist", "on_body", (0, 24, 0))
		b.bone("front", "waist", (0, 12, -2.6))
		b.bone("back", "waist", (0, 12, 2.6))
		b.bone("cape", "chest", (0, 23.6, 3.2))
		for side, s in (("right", 1), ("left", -1)):
			b.bone(side + "_shoulder", None, (s * 5, 22, 0))
			b.bone(side + "_arm", side + "_shoulder", (s * 5, 22, 0))
			b.bone(side + "_hip", None, (s * 1.9, 12, 0))
			b.bone(side + "_leg", side + "_hip", (s * 1.9, 12, 0))
			b.bone(side + "_boot", side + "_hip", (s * 1.9, 12, 0))
		self.seams = []

	def cube(self, bone, frm, to, fx, rot=(0, 0, 0), at=None, **faces):
		paint = {f: fx for f in ALL}
		paint.update(faces)
		return self.b.cube(bone, frm, to, "iron", faces_paint=paint, rotation=rot, origin=at)

	def both(self, part, x0, x1, y0, y1, z0, z1, fx, rot=(0, 0, 0), at=None, outer=None, **faces):
		"""The same cube on the right ({@code part} prefixed right_) and mirrored on the left."""
		for side, s in (("right", 1), ("left", -1)):
			a, c = sorted((s * x0, s * x1))
			f = dict(faces)
			if outer:
				f["east" if s > 0 else "west"] = outer
			o = None if at is None else (s * at[0], at[1], at[2])
			self.cube(f"{side}_{part}" if part in ("arm", "leg", "boot") else part, (a, y0, z0), (c, y1, z1), fx,
				(rot[0], rot[1] * s, rot[2] * s), o, **f)


# ---- the pieces they share
def breast(k, m, trim, seam=2, front=None):
	"""The chest plate, stepped down to a point over the belly as the old cut had it, a back plate, a collar."""
	p, t = plate(m), plate(m, trim)
	k.cube("chest", (-4.5, 19, -3.4), (4.5, 24, -2.4), p, north=front or plate(m, None, seam=seam))
	k.cube("chest", (-3.7, 17.4, -3.25), (3.7, 19, -2.4), t)
	k.cube("chest", (-2.1, 16, -3.1), (2.1, 17.4, -2.4), t)
	k.cube("chest", (-4.5, 17.6, 2.4), (4.5, 24, 3.2), p, south=plate(m, trim, seam=3))
	k.cube("chest", (-4.5, 23.2, -3.0), (4.5, 24.3, 3.0), p)
	k.cube("chest", (-3.4, 23.3, -3.9), (3.4, 24.4, -3.0), plate(m, trim))
	pin(k)


def pin(k, z=-3.4):
	"""The star-iron pin, raised over the heart on a dark plate of its own."""
	k.cube("chest", (-4.0, 19.8, z - 0.45), (-1.0, 22.8, z), plate(DARK), north=star(lambda img, r: fill(r, img, NIGHT[1]), (1, 1)))


def shoulders(k, m, trim, layers=1, outer=None):
	low = plate(m, trim)
	k.both("arm", 3.9, 9.1, 21.6, 25.1, -2.9, 2.9, low if layers == 1 else plate(m), (0, 0, 0), None, outer or star(low if layers == 1 else plate(m), (3, 1)))
	k.both("arm", 4.6, 8.4, 25.1, 25.7, -2.0, 2.0, plate(m))
	if layers > 1:
		k.both("arm", 4.3, 8.9, 19.3, 21.9, -2.7, 2.7, plate(m) if layers > 2 else low)
	if layers > 2:
		k.both("arm", 4.2, 8.7, 17.4, 19.6, -2.55, 2.55, plate(m))


def forearms(k, m, trim, long=False):
	k.both("arm", 3.5, 8.5, 13.4, 17.4 + (0.6 if long else 0), -2.55, 2.55, plate(m, trim, "high"))
	k.both("arm", 7.9, 9.0, 13.8, 18.4, -1.5, 1.5, plate(m))


def belt(k, buckle, pouches=2):
	k.cube("waist", (-4.6, 11.7, -2.8), (4.6, 13.7, 2.8), strap(LEATHER, IRON[3]))
	k.cube("waist", (-1.3, 11.5, -3.4), (1.3, 13.9, -2.7), plate(IRON), north=plate(IRON, buckle, "high"))
	k.cube("waist", (2.1, 10.9, -3.9), (4.3, 14, -2.7), pouch(LEATHER))
	if pouches > 1:
		k.cube("waist", (-4.2, 11.0, 2.7), (-1.8, 14, 3.9), pouch(LEATHER))
		k.cube("waist", (-4.2, 11.1, -3.6), (-2.6, 13.9, -2.7), pouch(LEATHER))


def tabard(k, m, trim, low, torn=0):
	"""The cloth under the plate: two halves at the front with a longer strip between, one piece behind."""
	c = cloth(m, trim, torn=torn)
	k.cube("front", (1.1, low + 1.5, -2.9), (4.5, 12, -2.5), c, (5, 0, 0), (0, 12, -2.6))
	k.cube("front", (-4.5, low + 1.5, -2.9), (-1.1, 12, -2.5), c, (5, 0, 0), (0, 12, -2.6))
	k.cube("front", (-1.5, low - 1, -3.3), (1.5, 12, -2.95), c, (5, 0, 0), (0, 12, -2.6))
	k.cube("back", (-4.5, low + 0.5, 2.5), (4.5, 12, 2.9), c, (-5, 0, 0), (0, 12, 2.6))
	k.cube("waist", (4.3, low + 3, -2.5), (4.7, 12, 2.5), c)
	k.cube("waist", (-4.7, low + 3, -2.5), (-4.3, 12, 2.5), c)


def shins(k, m, trim):
	k.both("leg", 0.3, 3.7, 5.6, 8.0, -3.2, -2.3, plate(m, trim, "high"))
	k.both("boot", 0.05, 4.4, 1.2, 5.6, -2.75, 2.5, plate(m), north=plate(m, trim, "high"))
	k.both("boot", 1.4, 2.6, 1.6, 6.2, -3.2, -2.7, plate(m))


def boots(k, m):
	k.both("boot", 0.04, 4.45, 0, 1.6, -3.1, 2.6, strap(m))


# ---- a uniform for each rank
def rookie(trim):
	def make():
		k = Kit(11)
		breast(k, WHITE, trim)
		shoulders(k, WHITE, trim)
		k.both("arm", 3.6, 8.4, 15.4, 16.6, -2.5, 2.5, plate(WHITE, trim))
		k.both("boot", 0.04, 4.4, 4.2, 5.4, -2.5, 2.5, plate(WHITE, trim))
		boots(k, WHITE)
		belt(k, trim, 1)
		return k
	return make


def officer():
	k = Kit(12)
	t = TRIM["blue"]
	breast(k, PALE, t)
	shoulders(k, PALE, t, 1)
	forearms(k, PALE, t)
	belt(k, t)
	tabard(k, TABARD, t, 6)
	k.both("boot", 0.04, 4.4, 4.2, 5.4, -2.5, 2.5, strap(LEATHER))
	boots(k, LEATHER)
	return k


def sergeant():
	k = Kit(13)
	t = TRIM["green"]
	breast(k, PALE, t)
	shoulders(k, PALE, t, 2)
	forearms(k, PALE, t, True)
	belt(k, t)
	tabard(k, TABARD, t, 4)
	shins(k, PALE, t)
	boots(k, LEATHER)
	return k


def inspector():
	k = Kit(14)
	t = TRIM["gold"]
	c = cloth(COAT)
	# the coat: its body, stood collar, lapels turned back, two rows of buttons
	k.cube("chest", (-4.7, 12, -2.8), (4.7, 24, 2.8), c, north=cloth(COAT, buttons=((2, 7), 5, 2), split=4), up=cloth(COAT))
	k.cube("chest", (0.6, 17.5, -3.3), (3.4, 22.4, -2.7), cloth(CAPE), (0, 0, -9), (2, 20, -3))
	k.cube("chest", (-3.4, 17.5, -3.3), (-0.6, 22.4, -2.7), cloth(CAPE), (0, 0, 9), (-2, 20, -3))
	# the plate over it: a gorget and a back plate, gold along the edge, the pin on it
	k.cube("chest", (-4.9, 21.4, -3.8), (4.9, 24.3, -2.6), plate(PALE, t), north=plate(PALE, t))
	k.cube("chest", (-4.4, 20.9, -4.2), (-1.4, 23.9, -3.75), plate(DARK), north=star(lambda img, r: fill(r, img, NIGHT[1]), (1, 1)))
	k.cube("chest", (-4.9, 20.6, 2.6), (4.9, 24.3, 3.6), plate(PALE, t))
	k.cube("chest", (-3.8, 23.6, 2.9), (3.8, 25.6, 4.4), cloth(COAT, None))
	for s in (1, -1):
		x0, x1 = sorted((s * 3.9, s * 4.9))
		k.cube("chest", (x0, 23.4, -3.9), (x1, 25.2, 4.2), cloth(COAT, None))
	# sleeves, deep cuffs, a plate cap on each shoulder
	k.both("arm", 3.7, 8.4, 14.6, 24.3, -2.45, 2.45, c)
	k.both("arm", 3.4, 8.7, 13.0, 16.2, -2.75, 2.75, plate(CAPE, t, "high"))
	k.both("arm", 4.2, 9.1, 22.4, 25.2, -2.9, 2.9, plate(PALE, t))
	# a baldric across the chest with its pouch, then the belt
	k.cube("chest", (-0.8, 12.2, -3.15), (0.8, 24.4, -2.85), strap(LEATHER, IRON[3]), (0, 0, 32), (0, 18, -3))
	k.cube("chest", (-0.8, 12.2, 2.75), (0.8, 24.4, 3.1), strap(LEATHER), (0, 0, 32), (0, 18, 3))
	belt(k, t)
	# the skirts, open at the front and split behind
	for s in (1, -1):
		x0, x1 = sorted((s * 0.5, s * 4.9))
		k.cube("front", (x0, 2.2, -3.0), (x1, 12, -2.6), cloth(COAT, t), (6, 0, 0), (0, 12, -2.6))
		x0, x1 = sorted((s * 0.1, s * 4.9))
		k.cube("back", (x0, 2.0, 2.6), (x1, 12, 3.0), cloth(COAT, t), (-6, 0, 0), (0, 12, 2.6))
		x0, x1 = sorted((s * 4.6, s * 5.0))
		k.cube("waist", (x0, 3.2, -2.6), (x1, 12, 2.6), cloth(COAT, t), (0, 0, s * 3), (s * 4.7, 12, 0))
	k.both("boot", 0.04, 4.4, 1.4, 6.6, -2.55, 2.5, strap(LEATHER))
	boots(k, LEATHER)
	return k


def commander():
	"""The rookie's plate gone black, cut as a half jacket that stops at the ribs, under three-layer shoulders with light in their cracks."""
	k = Kit(15)
	t = TRIM["red"]
	lit = cracks(k.seams)
	# the jacket: to just above the belt, a red hem flaring out all round, slightly longer behind
	k.cube("chest", (-4.6, 14.6, -2.7), (4.6, 23.6, 2.7), cloth(NIGHT))
	k.cube("chest", (-4.75, 14.9, -2.9), (4.75, 16.4, 2.9), cloth(NIGHT))
	k.cube("chest", (-4.95, 13.9, -3.05), (4.95, 14.9, 3.05), band(t))
	breast(k, DARK, t)
	# the collar's two red points
	for s in (1, -1):
		x0, x1 = sorted((s * 0.5, s * 2.5))
		k.cube("chest", (x0, 22.4, -3.75), (x1, 23.4, -3.35), band(t), (0, 0, s * 14), (s * 1.5, 22.9, -3.5))
	shoulders(k, DARK, None, 3, lit)
	# a ridge standing up off each shoulder, and the red edge of the sleeve under the lowest layer
	k.both("arm", 7.4, 8.4, 24.6, 27.2, -2.4, 2.4, plate(DARK), (0, 0, -12), (7.9, 25, 0))
	k.both("arm", 3.7, 8.4, 16.5, 17.6, -2.4, 2.4, band(t))
	# gauntlets and boots as the rookie's
	k.both("arm", 3.6, 8.4, 13.2, 14.4, -2.5, 2.5, plate(DARK))
	k.both("arm", 3.5, 8.5, 14.4, 15.4, -2.6, 2.6, band(t))
	k.both("boot", 0.04, 4.4, 4.0, 5.2, -2.5, 2.5, plate(DARK))
	k.both("boot", 0.04, 4.5, 5.2, 6.2, -2.6, 2.6, band(t))
	boots(k, DARK)
	belt(k, t, 1)
	return k


MODELS = {"rookie": rookie(TRIM["gold"]), "officer": officer, "sergeant": sergeant, "inspector": inspector, "commander": commander}


# ---- the suits under them
def suit(colour, gloves, feet, tab=None, front=None):
	def draw(img, rnd, tone):
		for part in [BODY] + ARMS + LEGS:
			sea.box(img, part, colour, 3, rnd)
		# a lighter line down the outside of the arms and legs, darker at the joints
		for arm in ARMS:
			for side in SIDES:
				x, y, w, h = arm[side]
				sea.paint(img, (x, y + 5, w, 1), sea.shade(colour, -14), 2, rnd)
				sea.paint(img, (x, y + h - 4, w, 4), gloves, 3, rnd)
				sea.paint(img, (x, y + h - 4, w, 1), sea.shade(gloves, -22), 2, rnd)
			sea.paint(img, arm["bottom"], gloves, 3, rnd)
		for leg in LEGS:
			for side in SIDES:
				x, y, w, h = leg[side]
				sea.paint(img, (x, y + 4, w, 1), sea.shade(colour, -14), 2, rnd)
				sea.paint(img, (x, y + h - 5, w, 5), feet, 3, rnd)
			sea.paint(img, leg["bottom"], feet, 3, rnd)
		x, y, w, h = BODY["front"]
		for j in range(h):
			sea.px(img, x + 3, y + j, sea.shade(colour, -14))
			sea.px(img, x + 4, y + j, sea.shade(colour, 10))
		if tab:
			# the tabard's cloth over the belly, closing to a V under the plate
			for side in SIDES:
				x, y, w, h = JACKET[side]
				sea.paint(img, (x, y + 6, w, 6), tab, 3, rnd)
				for i in range(2, w, 3):
					for j in range(6, 12):
						sea.px(img, x + i, y + j, sea.shade(tab, -16))
			x, y, w, h = JACKET["front"]
			for j in range(6, 10):
				for i in range(w):
					if abs(i - 3.5) < 10 - j - 0.4:
						img.putpixel((x + i, y + j), (0, 0, 0, 0))
	return draw


CHARCOAL = (38, 35, 48)
SUITS = {
	"rookie_0": suit((30, 34, 60), (232, 234, 238), (232, 234, 238)), "rookie_1": suit((24, 60, 64), (232, 234, 238), (232, 234, 238)),
	"rookie_2": suit((56, 22, 28), (232, 234, 238), (232, 234, 238)), "rookie_3": suit((36, 26, 54), (232, 234, 238), (232, 234, 238)),
	"officer_0": suit(CHARCOAL, (30, 28, 36), LEATHER[2], TABARD[2]), "sergeant_0": suit(CHARCOAL, (30, 28, 36), LEATHER[2], TABARD[2]),
	"inspector_0": suit(CHARCOAL, (30, 28, 36), LEATHER[1], COAT[2]), "commander_0": suit((24, 22, 31), (43, 41, 54), (43, 41, 54)),
}
# the rookies' four colours: the same pieces, the trim of each
ROOKIES = [TRIM["gold"], TRIM["teal"], TRIM["crimson"], TRIM["violet"]]


CARD = ("................", "..oooooooooooo..", ".oddddddddddddo.", ".ovvvvvvvvvsvvo.", ".ovvvvvvvvsSsvo.", ".owwwwwwwwwswwo.", ".owBBBwKKKKwwwo.", ".owBFBwwwwwwwwo.",
	".owBBBwKKKwwwwo.", ".owPPPwwwwwwwwo.", ".owwwwwKKKKKwwo.", ".oggggggggggggo.", "..oooooooooooo..", "................", "................", "................")


def card():
	"""The warrant card an officer carries (Powers' item): their likeness, what they are, the Farwatch's star on the band."""
	inks = {"o": NIGHT[0], "d": NIGHT[2], "v": CAPE[3], "s": TRIM["violet"][3], "S": TRIM["violet"][4], "w": PALE[4], "g": PALE[2], "K": NIGHT[3], "B": PALE[1],
		"F": (201, 164, 132), "P": COAT[3]}
	img = kit.Image.new("RGBA", (16, 16), (0, 0, 0, 0))
	for y, row in enumerate(CARD):
		for x, c in enumerate(row):
			if c in inks:
				dot(img, x, y, inks[c])
	return img


def project(rank):
	k = MODELS[rank]()
	return k, k.b.project("patrol_" + rank)


def main(argv):
	for rank in MODELS:
		name = "patrol_" + rank
		k, model = project(rank)
		path = os.path.join(kit.ART, name + ".bbmodel")
		with open(path, "w", encoding="utf-8", newline="\n") as f:
			json.dump(model, f)
		subprocess.check_call([sys.executable, "-I", os.path.join(ROOT, "tools", "bbmodel_bake.py"), path, ASSETS, name])
		sheets = os.path.join(ASSETS, "textures", "entity", "bb")
		if rank == "rookie":
			for i, trim in enumerate(ROOKIES):
				rookie(trim)().b.img.save(os.path.join(sheets, f"{name}_{i}.png"))
		if k.seams:
			lit = kit.Image.new("RGBA", k.b.img.size, (0, 0, 0, 0))
			for at in k.seams:
				lit.putpixel(at, k.b.img.getpixel(at))
			lit.save(os.path.join(sheets, name + "_lit.png"))
	for name, draw in SUITS.items():
		zf.drawn(draw, 9900 + len(name)).save(os.path.join(CLOTHES, f"patrol_{name}.png"))
		print("drew patrol_" + name)
	card().save(os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "textures", "item", "patrol_license.png"))


if __name__ == "__main__":
	main(sys.argv[1:])

"""Row B1: the grave gnawer and its pack leader, a flayed Heartlander gone wrong that crawls on long arms.

Andy's picks (2026-12-11): mostly bare muscle and sinew with the skin left only in scraps, but what skin is left drawn
tight over the skull, spine, knuckles, shins and fingers; torn open on the ribs, back and forearms; long grey fingers
with cracked black nails and grave dirt on the tips; a bare spine-tail; sunken eyes with an amber glint, too many
yellowed teeth on bare gums; fresh wet blood. The leader is the same sheet a shade or two darker, with its bone spines
bursting out of torn skin. Bone and animation names stay the ones the game and the ragdoll look for (head, right_arm,
left_arm, right_leg, left_leg; idle, walk, run, attack, lunge, feed, knit_back, roar).
"""
from __future__ import annotations

import math

from .common import IndexedSheet, RigBuilder, Z, closed_loop, make_anim, mirror_rot


# ---------------------------------------------------------------- painters

def _faces(rects, names=("north", "south", "east", "west")):
	for fn in names:
		yield fn, rects[fn]


def _block(sheet, rect, lx0, ly0, lx1, ly1, slot, step, rim_step=None):
	"""A clean rectangle in face-local pixels, optionally with a one-step darker rim (a scrap of skin, a wound)."""
	x0, y0, x1, y1 = rect
	for ly in range(max(0, ly0), min(y1 - y0, ly1)):
		for lx in range(max(0, lx0), min(x1 - x0, lx1)):
			rim = rim_step is not None and (lx in (lx0, lx1 - 1) or ly in (ly0, ly1 - 1))
			sheet.put(x0 + lx, y0 + ly, slot, rim_step if rim else step)


def _fibres(sheet, rect, every=2, slot="muscle"):
	"""Muscle fibre lines running the length of a limb face: every other column one step darker."""
	x0, y0, x1, y1 = rect
	w, h = x1 - x0, y1 - y0
	if w < 2 or h < 3:
		return
	for ly in range(1, h - 1):
		for lx in range(w):
			if lx % every == 1:
				cell = sheet.get(x0 + lx, y0 + ly)
				if cell and cell[0] == slot:
					sheet.put(x0 + lx, y0 + ly, slot, cell[1] - 1)


def paint_muscle_limb(scrap=None, wound=None):
	"""Flayed limb: fibre lines down every side, a scrap of skin near the top, an optional torn wound lower down."""
	def fn(sheet, rects):
		for _, r in _faces(rects):
			_fibres(sheet, r)
		if scrap:
			face, (a, b, c, d) = scrap
			_block(sheet, rects[face], a, b, c, d, "skin", 4, rim_step=2)
		if wound:
			for face, (a, b, c, d) in wound:
				_block(sheet, rects[face], a, b, c, d, "blood", 1, rim_step=3)
				# the bone showing in the bottom of the wound
				x0, y0, _, _ = rects[face]
				for ly in range(b + 1, d - 1):
					sheet.put(x0 + min(a + 1, c - 1), y0 + ly, "bone", 4)
	return fn


def paint_skull(sheet, rects):
	"""Skin drawn tight over a man's skull: sunken sockets with an amber glint, no nose, bare cheek muscle, the scalp
	torn open on top with the skull showing, blood at the mouth."""
	x0, y0, x1, y1 = rects["north"]
	w = x1 - x0
	# 6 wide: sockets in columns 1 and 4, the nose bridge between them, a dark hole where the nose was
	for lx, step in ((1, 0), (w - 2, 0)):
		sheet.put(x0 + lx, y0 + 2, "skin", step)
		sheet.put(x0 + lx, y0 + 3, "eyes", 3)
	for lx in (2, w - 3):
		sheet.put(x0 + lx, y0 + 2, "skin", 5)
		sheet.put(x0 + lx, y0 + 3, "skin", 0)
	for lx in (0, w - 1):
		sheet.put(x0 + lx, y0 + 3, "skin", 2)
		sheet.put(x0 + lx, y0 + 4, "bone", 4)
	# the lips are gone: bare muscle down to the gums
	for lx in range(1, w - 1):
		sheet.put(x0 + lx, y0 + 4, "muscle", 3 if lx in (1, w - 2) else 2)
	for lx in range(w):
		sheet.put(x0 + lx, y0 + 5, "blood" if lx in (0, 1, w - 2, w - 1) else "muscle", 4 if lx in (0, w - 1) else 1)
	# sides: skin over the temple, flayed from the cheekbone down; a dark ear hole
	for face in ("east", "west"):
		ex0, ey0, ex1, ey1 = rects[face]
		ew, eh = ex1 - ex0, ey1 - ey0
		for ly in range(3, eh):
			for lx in range(ew):
				sheet.put(ex0 + lx, ey0 + ly, "muscle", 3 if ly == 3 else 2)
		for lx in range(0, ew, 2):
			sheet.put(ex0 + lx, ey0 + 4, "muscle", 1)
		ear = 2 if face == "east" else ew - 3  # toward the back of the head
		sheet.put(ex0 + ear, ey0 + 2, "skin", 0)
		sheet.put(ex0 + ear, ey0 + 3, "muscle", 0)
	# the back of the skull: skin, the neck muscles at the bottom
	sx0, sy0, sx1, sy1 = rects["south"]
	for ly in range(4, sy1 - sy0):
		for lx in range(sx1 - sx0):
			sheet.put(sx0 + lx, sy0 + ly, "muscle", 2)
	# crown: the scalp torn back, bare skull inside a wet rim
	ux0, uy0, ux1, uy1 = rects["up"]
	for ly in range(1, 5):
		for lx in range(1, 5):
			rim = lx in (1, 4) or ly in (1, 4)
			sheet.put(ux0 + lx, uy0 + ly, "blood" if rim else "bone", 3 if rim else 5)
	sheet.put(ux0 + 2, uy0 + 2, "bone", 6)
	# underside: throat muscle
	dx0, dy0, dx1, dy1 = rects["down"]
	for y in range(dy0, dy1):
		for x in range(dx0, dx1):
			sheet.put(x, y, "muscle", 1)


def paint_jaw(sheet, rects):
	"""Hanging lower jaw: a ring of teeth on bare gums around a dark tongue, blood running off the chin."""
	ux0, uy0, ux1, uy1 = rects["up"]
	w, h = ux1 - ux0, uy1 - uy0
	for ly in range(h):
		for lx in range(w):
			rim = lx in (0, w - 1) or ly == 0
			if rim:
				sheet.put(ux0 + lx, uy0 + ly, "bone", 5 if (lx + ly) % 2 == 0 else 3)
			else:
				sheet.put(ux0 + lx, uy0 + ly, "muscle", 1 if ly > 1 else 2)
	nx0, ny0, nx1, ny1 = rects["north"]
	for lx in range(nx1 - nx0):
		sheet.put(nx0 + lx, ny0, "bone", 5 if lx % 2 == 0 else 3)
		for ly in range(1, ny1 - ny0):
			sheet.put(nx0 + lx, ny0 + ly, "blood", 4 if lx in (1, nx1 - nx0 - 2) else 3)
	dx0, dy0, dx1, dy1 = rects["down"]
	for y in range(dy0, dy1):
		for x in range(dx0, dx1):
			sheet.put(x, y, "skin", 1)
	for x in range(dx0 + 1, dx1 - 1):
		sheet.put(x, dy0, "blood", 3)


def paint_teeth(sheet, rects):
	"""Too many teeth: yellowed teeth crowded on a strip of bare gum."""
	for fn, (x0, y0, x1, y1) in rects.items():
		for ly in range(y1 - y0):
			for lx in range(x1 - x0):
				gum = fn in ("up", "down")
				sheet.put(x0 + lx, y0 + ly, "muscle" if gum else "bone", 2 if gum else (5 if lx % 2 == 0 else 3))


def paint_ribcage(sheet, rects):
	"""Ribs and spine showing through stretched skin; torn open over the ribs on one side and on the back."""
	# sides: ribs as bands of tight skin over bone, sunk muscle between them
	for face in ("east", "west"):
		x0, y0, x1, y1 = rects[face]
		w, h = x1 - x0, y1 - y0
		for ly in range(h):
			for lx in range(w):
				rib = ly % 2 == 1 and 0 < ly < h - 1
				if rib:
					sheet.put(x0 + lx, y0 + ly, "skin", 5 if ly < h // 2 else 4)
				elif 0 < ly < h - 1:
					sheet.put(x0 + lx, y0 + ly, "muscle", 2)
	# the right side is torn open: bare rib bones over a wet hollow
	x0, y0, x1, y1 = rects["east"]
	w, h = x1 - x0, y1 - y0
	for ly in range(2, h - 1):
		for lx in range(1, w - 1):
			edge = lx in (1, w - 2) or ly in (2, h - 2)
			if edge:
				sheet.put(x0 + lx, y0 + ly, "blood", 4)
			elif ly % 2 == 1:
				sheet.put(x0 + lx, y0 + ly, "bone", 5)
			else:
				sheet.put(x0 + lx, y0 + ly, "blood", 1)
	# back (south, it faces up once the body leans forward): a stripe of skin down the spine, torn wide in the middle
	sx0, sy0, sx1, sy1 = rects["south"]
	sw, sh = sx1 - sx0, sy1 - sy0
	mid = sw // 2
	for ly in range(sh):
		for lx in range(sw):
			if abs(lx - mid) <= 1 or abs(lx - (sw - 1 - mid)) <= 1:
				sheet.put(sx0 + lx, sy0 + ly, "skin", 4)
	for ly in range(sh):
		sheet.put(sx0 + mid, sy0 + ly, "bone", 5 if ly % 2 == 0 else 3)
	for ly in range(2, sh - 2):
		for lx in range(1, mid - 1):
			sheet.put(sx0 + lx, sy0 + ly, "blood", 4 if lx == 1 or ly in (2, sh - 3) else 2)
	# belly (north, faces the ground): dark muscle, a scrap of skin
	_fibres(sheet, rects["north"])
	_block(sheet, rects["north"], 1, 1, 4, 3, "skin", 3, rim_step=1)


def paint_skin_over_bone(ridge_face="north", knobs=False):
	"""Pallid skin pulled tight over bone (a shin, a knuckle, the tail): a pale bone ridge down one face."""
	def fn(sheet, rects):
		x0, y0, x1, y1 = rects[ridge_face]
		w, h = x1 - x0, y1 - y0
		col = (w - 1) // 2
		for ly in range(h):
			if knobs and ly % 2 == 1:
				continue
			sheet.put(x0 + col, y0 + ly, "bone", 5 if ly < h // 2 else 4)
		dx0, dy0, dx1, dy1 = rects["down"]
		for y in range(dy0, dy1):
			for x in range(dx0, dx1):
				sheet.put(x, y, "muscle", 1)
	return fn


def paint_finger(sheet, rects):
	"""A long grey finger lying along the ground: cracked black nail at the tip, grave dirt under it."""
	# fingers run along z, so the tip is the north face and the ends of the up/down/east/west faces nearest it
	nx0, ny0, nx1, ny1 = rects["north"]
	for y in range(ny0, ny1):
		for x in range(nx0, nx1):
			sheet.put(x, y, "dirt", 0)
	for fn in ("up", "east", "west", "down"):
		x0, y0, x1, y1 = rects[fn]
		w, h = x1 - x0, y1 - y0
		if fn == "up":
			# the nail runs along the last pixel; a knuckle crease halfway
			sheet.put(x0, y0, "dirt", 0)
			sheet.put(x0, y0 + h // 2, "skin", 2)
		elif fn == "down":
			for y in range(y0, y1):
				for x in range(x0, x1):
					sheet.put(x, y, "dirt", 2)
		else:
			# east runs back to front, west front to back: the tip is the far end of east and the near end of west
			tip, nxt = (w - 1, w - 2) if fn == "east" else (0, 1)
			for ly in range(h):
				sheet.put(x0 + tip, y0 + ly, "dirt", 0)
				if w > 2:
					sheet.put(x0 + nxt, y0 + ly, "dirt", 2)


def paint_hand(sheet, rects):
	"""Back of the hand: skin tight over the knuckles; dirt ground into the palm."""
	ux0, uy0, ux1, uy1 = rects["up"]
	w = ux1 - ux0
	for lx in range(w):
		sheet.put(ux0 + lx, uy0, "bone", 4 if lx % 2 == 0 else 3)
	for lx in range(w):
		sheet.put(ux0 + lx, uy1 - 1, "skin", 3)
	dx0, dy0, dx1, dy1 = rects["down"]
	for y in range(dy0, dy1):
		for x in range(dx0, dx1):
			sheet.put(x, y, "dirt", 2 if (x + y) % 3 else 1)


def paint_foot(sheet, rects):
	"""A bare grey foot, black toenails, sole caked in grave dirt."""
	nx0, ny0, nx1, ny1 = rects["north"]
	for x in range(nx0, nx1):
		sheet.put(x, ny0, "dirt", 0 if (x - nx0) % 2 == 0 else 2)
	dx0, dy0, dx1, dy1 = rects["down"]
	for y in range(dy0, dy1):
		for x in range(dx0, dx1):
			sheet.put(x, y, "dirt", 1)
	ux0, uy0, ux1, uy1 = rects["up"]
	for y in range(uy0, uy1):
		sheet.put(ux0 + (ux1 - ux0) // 2, y, "bone", 4)


def paint_torn_rim(sheet, rects):
	"""Torn skin around a spine bursting out: a ring of ragged skin over wet blood."""
	for fn, (x0, y0, x1, y1) in rects.items():
		for ly in range(y1 - y0):
			for lx in range(x1 - x0):
				if fn == "up":
					inner = 0 < lx < x1 - x0 - 1 and 0 < ly < y1 - y0 - 1
					sheet.put(x0 + lx, y0 + ly, "blood", 1 if inner else 4)
				else:
					sheet.put(x0 + lx, y0 + ly, "skin" if lx % 2 == 0 else "blood", 3)


def paint_spine(sheet, rects):
	"""A bone spine: blood-wet at the root, pale yellowed bone to the point."""
	for fn in ("north", "south", "east", "west"):
		x0, y0, x1, y1 = rects[fn]
		h = y1 - y0
		for ly in range(h):
			for lx in range(x1 - x0):
				if ly >= h - 1:
					sheet.put(x0 + lx, y0 + ly, "blood", 3)
				else:
					sheet.put(x0 + lx, y0 + ly, "bone", 6 if ly == 0 else (5 if ly < h // 2 else 4))


# ---------------------------------------------------------------- sheet

def make_gnawer_sheet() -> tuple[IndexedSheet, dict]:
	sheet = IndexedSheet(64, 64)
	m = dict(hi=5, mid=4, side=3, back=3, lo=2, dark=1)
	uv = {
		"head": sheet.alloc_box("head", 6, 6, 6, "skin", detail_fn=paint_skull, hi=5, mid=4, side=3, back=3, lo=2, dark=1),
		"chest": sheet.alloc_box("chest", 7, 7, 5, "muscle", detail_fn=paint_ribcage, **m),
		"abdomen": sheet.alloc_box("abdomen", 5, 5, 4, "muscle", detail_fn=paint_muscle_limb(
			scrap=("north", (1, 1, 4, 3)), wound=[("south", (1, 1, 4, 4))]), **m),
		"pelvis": sheet.alloc_box("pelvis", 6, 3, 4, "muscle", detail_fn=paint_muscle_limb(scrap=("south", (1, 0, 5, 2))), **m),
		"jaw": sheet.alloc_box("jaw", 5, 2, 5, "skin", detail_fn=paint_jaw),
		"teeth": sheet.alloc_box("teeth", 5, 1, 1, "bone", detail_fn=paint_teeth),
		"neck": sheet.alloc_box("neck", 3, 4, 3, "muscle", detail_fn=paint_muscle_limb(scrap=("south", (0, 0, 3, 2))), **m),
		"thigh": sheet.alloc_box("thigh", 3, 7, 3, "muscle", detail_fn=paint_muscle_limb(scrap=("north", (0, 0, 3, 2))), **m),
		"shin": sheet.alloc_box("shin", 2, 7, 2, "skin", detail_fn=paint_skin_over_bone("north"), **m),
		"foot": sheet.alloc_box("foot", 3, 1, 5, "skin", detail_fn=paint_foot, **m),
		"humerus": sheet.alloc_box("humerus", 2, 8, 2, "muscle", detail_fn=paint_muscle_limb(scrap=("east", (0, 0, 2, 2))), **m),
		"forearm": sheet.alloc_box("forearm", 2, 8, 2, "muscle", detail_fn=paint_muscle_limb(
			wound=[("north", (0, 2, 2, 6))]), **m),
		"hand": sheet.alloc_box("hand", 3, 1, 3, "skin", detail_fn=paint_hand, **m),
		"finger": sheet.alloc_box("finger", 1, 1, 4, "skin", detail_fn=paint_finger, hi=5, mid=4, side=4, back=3, lo=3, dark=2),
		"tail": sheet.alloc_box("tail", 2, 2, 5, "skin", detail_fn=paint_skin_over_bone("up", knobs=True), **m),
		"tail_thin": sheet.alloc_box("tail_thin", 1, 1, 5, "skin", detail_fn=paint_skin_over_bone("up", knobs=True), **m),
		"rib": sheet.alloc_box("rib", 1, 1, 4, "skin", hi=6, mid=5, side=5, back=4, lo=3, dark=2),
		"knob": sheet.alloc_box("knob", 1, 1, 1, "bone", hi=6, mid=5, side=4, back=4, lo=3, dark=2),
		"brow": sheet.alloc_box("brow", 6, 1, 1, "skin", hi=6, mid=5, side=4, back=4, lo=3, dark=2),
		# the leader's spines and the torn skin they burst through
		"spine_long": sheet.alloc_box("spine_long", 1, 7, 1, "bone", detail_fn=paint_spine),
		"spine_short": sheet.alloc_box("spine_short", 1, 4, 1, "bone", detail_fn=paint_spine),
		"rim": sheet.alloc_box("rim", 2, 1, 2, "blood", detail_fn=paint_torn_rim),
	}
	return sheet, uv


# ---------------------------------------------------------------- rig
# Built upright in each bone's own unturned space (front is -z), then the rest rotations fold it into the crawl:
# legs crouched under the hips, the body leaning forward about 58 degrees, long arms reaching down and a little
# forward to the ground, the neck carrying the skull out in front, looking ahead.

HIP_Y, HIP_Z = 11.6, 4.0
BODY_LEAN, CHEST_LEAN = -56, -10
ARM_REST = 70
# how far knit_back drops the root at its first four keys so the broken body lies on the ground (fitted with the
# renderer's posing)
KB_Y = (5.2, 5.9, -0.4, -0.7)


def _build_gnawer_rig(name: str, sheet: IndexedSheet, uv: dict, scale: float, leader: bool) -> RigBuilder:
	S = lambda v: round(v * scale, 4)
	b = RigBuilder(name, sheet)
	b.bone("root", None, (0, 0, 0))

	hy, hz = S(HIP_Y), S(HIP_Z)
	b.bone("waist", "root", (0, hy, hz))
	b.cube("waist", "pelvis", (-S(3.0), hy - S(1.6), hz - S(2.0)), (S(3.0), hy + S(1.4), hz + S(2.0)), uv["pelvis"])

	# the spine-tail: skin over knobs of bone, drooping behind
	b.bone("tail", "waist", (0, hy - S(0.2), hz + S(1.8)), (22, 0, 0))
	b.cube("tail", "base", (-S(1.0), hy - S(1.2), hz + S(1.6)), (S(1.0), hy + S(0.8), hz + S(6.4)), uv["tail"])
	b.cube("tail", "knob_0", (-S(0.5), hy + S(0.7), hz + S(3.0)), (S(0.5), hy + S(1.5), hz + S(4.0)), uv["knob"])
	b.bone("tail_mid", "tail", (0, hy - S(0.2), hz + S(6.2)), (12, 0, 0))
	b.cube("tail_mid", "seg", (-S(0.7), hy - S(0.9), hz + S(6.0)), (S(0.7), hy + S(0.5), hz + S(10.8)), uv["tail_thin"])
	b.cube("tail_mid", "knob_1", (-S(0.45), hy + S(0.4), hz + S(7.6)), (S(0.45), hy + S(1.1), hz + S(8.5)), uv["knob"])
	b.bone("tail_tip", "tail_mid", (0, hy - S(0.2), hz + S(10.6)), (14, 0, 0))
	b.cube("tail_tip", "seg", (-S(0.45), hy - S(0.65), hz + S(10.4)), (S(0.45), hy + S(0.25), hz + S(15.0)), uv["tail_thin"])

	# legs: a man's legs, crouched, knees forward, flat bare feet
	thigh_len, shin_len = S(7.2), S(7.4)
	for side, sx, mir in (("right", 1, False), ("left", -1, True)):
		lx = S(2.2) * sx
		ky = hy - S(0.4) - thigh_len
		b.bone(f"{side}_leg", "waist", (lx, hy - S(0.4), hz), (52, 0, 3 * sx))
		b.cube(f"{side}_leg", "thigh", (lx - S(1.5), ky, hz - S(1.5)), (lx + S(1.5), hy + S(0.8), hz + S(1.5)), uv["thigh"], mirror=mir)
		ay = ky - shin_len
		b.bone(f"{side}_shin", f"{side}_leg", (lx, ky, hz), (-96, 0, 0))
		b.cube(f"{side}_shin", "calf", (lx - S(1.0), ay, hz - S(1.0)), (lx + S(1.0), ky + S(0.4), hz + S(1.0)), uv["shin"], mirror=mir)
		b.bone(f"{side}_foot", f"{side}_shin", (lx, ay, hz), (44, 0, -3 * sx))
		b.cube(f"{side}_foot", "sole", (lx - S(1.5), ay - S(1.3), hz - S(4.2)), (lx + S(1.5), ay, hz + S(1.2)), uv["foot"], mirror=mir)

	# body: a starved belly, then the ribcage, leaning far forward
	by = hy + S(0.4)
	b.bone("body", "waist", (0, by, hz), (BODY_LEAN, 0, 0))
	b.cube("body", "abdomen", (-S(2.5), by - S(0.6), hz - S(2.0)), (S(2.5), by + S(5.2), hz + S(2.0)), uv["abdomen"])
	for vi, vy in enumerate((1.0, 3.2)):
		b.cube("body", f"vertebra_{vi}", (-S(0.5), by + S(vy), hz + S(1.8)), (S(0.5), by + S(vy + 1.0), hz + S(2.8)), uv["knob"])

	cy = by + S(5.0)
	b.bone("chest", "body", (0, cy, hz), (CHEST_LEAN, 0, 0))
	b.cube("chest", "ribcage", (-S(3.5), cy - S(0.4), hz - S(2.6)), (S(3.5), cy + S(6.8), hz + S(2.6)), uv["chest"])
	for ri, ry in enumerate((0.9, 2.6, 4.3)):
		for side, sx, mir in (("r", 1, False), ("l", -1, True)):
			x0, x1 = sorted((S(3.3) * sx, S(3.9) * sx))
			b.cube("chest", f"rib_{side}_{ri}", (x0, cy + S(ry), hz - S(2.2)), (x1, cy + S(ry + 0.9), hz + S(2.0)), uv["rib"], mirror=mir)
	b.bone("spine", "chest", (0, cy + S(3.0), hz + S(2.6)))
	for vi, vy in enumerate((0.2, 2.0, 3.8, 5.6)):
		b.cube("spine", f"knob_{vi}", (-S(0.55), cy + S(vy), hz + S(2.4)), (S(0.55), cy + S(vy + 1.1), hz + S(3.4)), uv["knob"])

	if leader:
		# bone spines bursting out through torn skin along the back and up the neck
		b.bone("spines", "chest", (0, cy + S(3.0), hz + S(2.6)))
		specs = [(0.4, 4.4, -10, "spine_short"), (2.0, 6.4, -4, "spine_long"), (3.7, 7.0, 4, "spine_long"), (5.4, 5.0, 12, "spine_long")]
		for si, (vy, slen, tilt, uk) in enumerate(specs):
			py, pz = cy + S(vy), hz + S(2.6)
			b.cube("spines", f"rim_{si}", (-S(1.0), py - S(0.4), pz - S(0.2)), (S(1.0), py + S(1.6), pz + S(0.5)), uv["rim"])
			b.cube("spines", f"dorsal_{si}", (-S(0.5), py, pz), (S(0.5), py + S(1.0), pz + S(slen)),
				uv[uk], rotation=(tilt, 0, 0), origin=(0, py + S(0.5), pz))
		for side, sx, mir in (("r", 1, False), ("l", -1, True)):
			px, py, pz = S(2.6) * sx, cy + S(4.6), hz + S(2.2)
			x0, x1 = sorted((px - S(0.5), px + S(0.5)))
			b.cube("spines", f"scapula_{side}", (x0, py, pz), (x1, py + S(1.0), pz + S(4.6)),
				uv["spine_short"], mirror=mir, rotation=(-6, 16 * sx, 20 * sx), origin=(px, py + S(0.5), pz))

	# neck carrying the head out in front
	ny = cy + S(6.4)
	nz = hz - S(0.2)
	b.bone("neck", "chest", (0, ny, nz), (-6, 0, 0))
	b.cube("neck", "throat", (-S(1.5), ny - S(0.6), nz - S(1.5)), (S(1.5), ny + S(3.6), nz + S(1.5)), uv["neck"])
	if leader:
		b.bone("neck_spines", "neck", (0, ny + S(1.5), nz + S(1.5)))
		for qi, qy in enumerate((0.4, 2.0)):
			py, pz = ny + S(qy), nz + S(1.4)
			b.cube("neck_spines", f"quill_{qi}", (-S(0.45), py, pz), (S(0.45), py + S(0.9), pz + S(3.4)),
				uv["spine_short"], rotation=(14, 0, 0), origin=(0, py + S(0.45), pz))

	# head: a man's skull under tight skin, a brow ridge, teeth crowding a hanging jaw
	hdy = ny + S(3.2)
	hdz = nz + S(1.0)
	b.bone("head", "neck", (0, hdy, hdz), (74, 0, 0))
	b.cube("head", "skull", (-S(3.0), hdy - S(0.4), hdz - S(5.6)), (S(3.0), hdy + S(5.6), hdz + S(0.6)), uv["head"])
	b.cube("head", "brow", (-S(3.0), hdy + S(4.1), hdz - S(6.2)), (S(3.0), hdy + S(4.9), hdz - S(5.4)), uv["brow"])
	b.cube("head", "teeth_upper", (-S(2.4), hdy - S(1.2), hdz - S(5.4)), (S(2.4), hdy - S(0.4), hdz - S(4.6)), uv["teeth"])

	jy, jz = hdy - S(0.2), hdz - S(0.6)
	b.bone("jaw", "head", (0, jy, jz), (-9, 0, 0))
	b.cube("jaw", "mandible", (-S(2.5), jy - S(1.8), jz - S(5.0)), (S(2.5), jy - S(0.2), jz + S(0.2)), uv["jaw"])
	b.cube("jaw", "teeth_lower", (-S(2.2), jy - S(0.3), jz - S(4.9)), (S(2.2), jy + S(0.5), jz - S(4.1)), uv["teeth"])

	# long arms reaching the ground, hands flat with long grey fingers splayed ahead
	sy, sz = cy + S(6.0), hz + S(0.2)
	hum_len, fore_len = S(8.2), S(8.6)
	for side, sx, mir in (("right", 1, False), ("left", -1, True)):
		ax = S(4.3) * sx
		b.bone(f"{side}_arm", "chest", (ax, sy, sz), (ARM_REST, 0, 14 * sx))
		b.cube(f"{side}_arm", "upper", (ax - S(1.1), sy - hum_len, sz - S(1.1)), (ax + S(1.1), sy + S(0.9), sz + S(1.1)), uv["humerus"], mirror=mir)
		b.cube(f"{side}_arm", "shoulder", (ax - S(0.5), sy + S(0.3), sz - S(0.5)), (ax + S(0.5), sy + S(1.3), sz + S(0.5)), uv["knob"], mirror=mir)
		ey = sy - hum_len
		b.bone(f"{side}_forearm", f"{side}_arm", (ax, ey, sz), (-22, 0, -8 * sx))
		b.cube(f"{side}_forearm", "lower", (ax - S(1.0), ey - fore_len, sz - S(1.0)), (ax + S(1.0), ey + S(0.4), sz + S(1.0)), uv["forearm"], mirror=mir)
		wy = ey - fore_len
		b.bone(f"{side}_hand", f"{side}_forearm", (ax, wy, sz), (-(ARM_REST - 22 + CHEST_LEAN + BODY_LEAN), 0, -6 * sx))
		b.cube(f"{side}_hand", "palm", (ax - S(1.6), wy - S(1.0), sz - S(1.4)), (ax + S(1.6), wy + S(0.2), sz + S(1.6)), uv["hand"], mirror=mir)
		for fi, (ox, ln, yaw) in enumerate(((-1.2, 3.4, 10), (-0.4, 4.2, 3), (0.4, 4.4, -3), (1.2, 3.8, -10))):
			fx = ax + S(ox) * sx
			x0, x1 = sorted((fx - S(0.38), fx + S(0.38)))
			b.cube(f"{side}_hand", f"finger_{fi}", (x0, wy - S(1.0), sz - S(1.4) - S(ln)), (x1, wy - S(0.25), sz - S(1.2)),
				uv["finger"], mirror=mir, rotation=(0, yaw * sx, 0), origin=(fx, wy - S(0.6), sz - S(1.3)))
		# a thumb, turned in
		tx = ax - S(1.6) * sx
		x0, x1 = sorted((tx - S(0.35), tx + S(0.35)))
		b.cube(f"{side}_hand", "thumb", (x0, wy - S(0.9), sz - S(1.0) - S(2.6)), (x1, wy - S(0.25), sz - S(0.6)),
			uv["finger"], mirror=mir, rotation=(0, 34 * sx, 0), origin=(tx, wy - S(0.6), sz - S(0.8)))
	return b


# ---------------------------------------------------------------- animations

def _gallop_side(part: str, length: float, lag: float, right):
	"""A looping track for {part} on both sides: the right as given (fractions of the loop), the left mirrored and
	{lag} of the loop behind, so the two hands (or feet) land one after the other as a galloper's do."""
	def at(keys, f):
		keys = sorted(keys)
		ext = [(k - 1.0, v) for k, v in keys] + keys + [(k + 1.0, v) for k, v in keys]
		for (f0, v0), (f1, v1) in zip(ext, ext[1:]):
			if f0 <= f <= f1:
				u = 0.0 if f1 == f0 else (f - f0) / (f1 - f0)
				return tuple(round(a + (b - a) * u, 2) for a, b in zip(v0, v1))
		return keys[0][1]
	left = sorted(((round((f + lag) % 1.0, 4), (v[0], -v[1], -v[2])) for f, v in right))
	if left[0][0] != 0.0:
		left.insert(0, (0.0, at(left, 0.0)))
	return mirror_rot(part, closed_loop(length, *right), closed_loop(length, *left))


def build_gnawer_animations(name: str, scale: float, leader: bool) -> list[dict]:
	S = lambda v: round(v * scale, 4)

	idle = make_anim(name, "idle", 2.8, "loop", {
		"root": {"position": closed_loop(2.8, (0.0, Z), (0.5, (0, -S(0.15), 0)))},
		"body": {"rotation": closed_loop(2.8, (0.0, Z), (0.5, (-3, 0, 0)))},
		"chest": {"rotation": closed_loop(2.8, (0.0, Z), (0.5, (3, 0, 0)))},
		"neck": {"rotation": closed_loop(2.8, (0.0, Z), (0.3, (-2, -10, 0)), (0.65, (2, 10, 0)))},
		"head": {"rotation": closed_loop(2.8, (0.0, (0, -4, 0)), (0.3, (-4, 8, 6)), (0.65, (3, -6, -6)))},
		"jaw": {"rotation": closed_loop(2.8, (0.0, Z), (0.45, (12, 0, 0)), (0.75, (3, 0, 0)))},
		"tail": {"rotation": closed_loop(2.8, (0.0, (0, -8, 0)), (0.5, (-3, 8, 0)))},
		"tail_mid": {"rotation": closed_loop(2.8, (0.0, (0, -6, 0)), (0.5, (-2, 8, 0)))},
		"tail_tip": {"rotation": closed_loop(2.8, (0.0, (0, -8, 0)), (0.5, (0, 10, 0)))},
		**mirror_rot("arm", closed_loop(2.8, (0.0, Z), (0.5, (2, 0, 2)))),
		**mirror_rot("forearm", closed_loop(2.8, (0.0, Z), (0.5, (-4, 0, 0)))),
		# fingers drumming on the ground
		**mirror_rot("hand", closed_loop(2.8, (0.0, Z), (0.3, (6, 0, 0)), (0.4, Z), (0.7, (4, 0, 0)))),
	})

	# walk: a slow four-limbed crawl, arms and legs on the diagonal, shoulders rolling
	L = 0.9
	walk = make_anim(name, "walk", L, "loop", {
		"root": {"position": closed_loop(L, (0.0, (0, S(1.7), 0)), (0.125, (0, S(1.1), 0)), (0.25, (0, S(0.4), 0)), (0.375, (0, -S(0.1), 0)),
			(0.5, (0, S(1.7), 0)), (0.625, (0, S(1.1), 0)), (0.75, (0, S(0.4), 0)), (0.875, (0, -S(0.1), 0)))},
		"waist": {"rotation": closed_loop(L, (0.0, (0, -5, -3)), (0.5, (0, 5, 3)))},
		"chest": {"rotation": closed_loop(L, (0.0, (-2, 8, 4)), (0.5, (-2, -8, -4)))},
		"neck": {"rotation": closed_loop(L, (0.0, (0, -5, -2)), (0.5, (0, 5, 2)))},
		"head": {"rotation": closed_loop(L, (0.0, (2, -3, -3)), (0.25, (-3, 0, 0)), (0.5, (2, 3, 3)), (0.75, (-3, 0, 0)))},
		"jaw": {"rotation": closed_loop(L, (0.0, (4, 0, 0)), (0.5, (10, 0, 0)))},
		"tail": {"rotation": closed_loop(L, (0.0, (0, 12, 0)), (0.5, (0, -12, 0)))},
		"tail_mid": {"rotation": closed_loop(L, (0.0, (0, 8, 0)), (0.5, (0, -8, 0)))},
		"tail_tip": {"rotation": closed_loop(L, (0.0, (0, 10, 0)), (0.5, (0, -10, 0)))},
		"right_leg": {"rotation": closed_loop(L, (0.0, (16, 0, 0)), (0.5, (-14, 0, 0)))},
		"left_leg": {"rotation": closed_loop(L, (0.0, (-14, 0, 0)), (0.5, (16, 0, 0)))},
		"right_shin": {"rotation": closed_loop(L, (0.0, (-18, 0, 0)), (0.5, (6, 0, 0)), (0.75, (26, 0, 0)))},
		"left_shin": {"rotation": closed_loop(L, (0.0, (6, 0, 0)), (0.25, (26, 0, 0)), (0.5, (-18, 0, 0)))},
		"right_foot": {"rotation": closed_loop(L, (0.0, (-4, 0, 0)), (0.5, (14, 0, 0)), (0.75, (-12, 0, 0)))},
		"left_foot": {"rotation": closed_loop(L, (0.0, (14, 0, 0)), (0.25, (-12, 0, 0)), (0.5, (-4, 0, 0)))},
		# arms move opposite their leg, reaching out and planting
		"right_arm": {"rotation": closed_loop(L, (0.0, (-18, 0, 0)), (0.5, (14, 0, 0)))},
		"left_arm": {"rotation": closed_loop(L, (0.0, (14, 0, 0)), (0.5, (-18, 0, 0)))},
		"right_forearm": {"rotation": closed_loop(L, (0.0, (8, 0, 0)), (0.5, (-4, 0, 0)), (0.75, (26, 0, 0)))},
		"left_forearm": {"rotation": closed_loop(L, (0.0, (-4, 0, 0)), (0.25, (26, 0, 0)), (0.5, (8, 0, 0)))},
		"right_hand": {"rotation": closed_loop(L, (0.0, (16, 0, 0)), (0.5, (-16, 0, 0)), (0.75, (-30, 0, 0)))},
		"left_hand": {"rotation": closed_loop(L, (0.0, (-16, 0, 0)), (0.25, (-30, 0, 0)), (0.5, (16, 0, 0)))},
	})

	# run: a loping gallop on all fours (Andy, 2026-12-11: "more of a gallop type run"): its hind legs kick it off, it
	# flies stretched out with its long arms flung ahead, slaps down hands first, hauls the body over them, gathers its
	# legs under it in a second leap with its arms thrashing back and forward, and lands on its feet again. The right
	# side leads, the left a beat behind.
	R = 0.5
	gallop_root = [(0.0, (0, S(1.6), S(0.2))), (0.1, (0, S(3.0), -S(0.4))), (0.24, (0, S(5.6), -S(0.2))), (0.3, (0, S(6.0), 0)), (0.38, (0, S(4.2), S(0.2))),
		(0.52, (0, S(2.8), S(0.4))), (0.68, (0, S(1.0), S(0.2))), (0.84, (0, S(1.2), S(0.2)))]
	run = make_anim(name, "run", R, "loop", {
		"root": {"position": closed_loop(R, *gallop_root)},
		"waist": {"rotation": closed_loop(R, (0.0, (2, 3, 2)), (0.1, (0, 2, 1)), (0.26, (10, -3, -2)), (0.52, (12, -4, -3)),
			(0.7, (-2, 2, 2)), (0.86, (2, 3, 2)))},
		"body": {"rotation": closed_loop(R, (0.0, (2, 0, 0)), (0.1, (0, 0, 0)), (0.26, (12, 0, 0)), (0.52, (8, 0, 0)),
			(0.7, (-4, 0, 0)), (0.86, (0, 0, 0)))},
		"chest": {"rotation": closed_loop(R, (0.0, (0, 4, 3)), (0.1, (-2, 6, 4)), (0.26, (8, -6, -4)), (0.52, (6, -4, -2)),
			(0.7, (-2, 4, 3)), (0.86, (0, 4, 3)))},
		"neck": {"rotation": closed_loop(R, (0.0, (2, 0, 0)), (0.1, (4, 0, 0)), (0.26, (-12, 0, 0)), (0.52, (-8, 0, 0)), (0.7, (6, 0, 0)))},
		"head": {"rotation": closed_loop(R, (0.0, (2, -4, -4)), (0.1, (4, -6, -6)), (0.26, (-10, 4, 4)), (0.52, (-8, 6, 6)), (0.7, (6, -4, -4)))},
		"jaw": {"rotation": closed_loop(R, (0.0, (14, 0, 0)), (0.1, (28, 0, 0)), (0.3, (4, 0, 0)), (0.56, (30, 0, 0)), (0.8, (6, 0, 0)))},
		"tail": {"rotation": closed_loop(R, (0.0, (6, 8, 0)), (0.14, (2, 4, 0)), (0.32, (18, -8, 0)), (0.56, (12, -10, 0)), (0.76, (4, 6, 0)))},
		"tail_mid": {"rotation": closed_loop(R, (0.0, (4, 6, 0)), (0.2, (-6, 8, 0)), (0.4, (14, -6, 0)), (0.62, (10, -10, 0)), (0.84, (-4, 4, 0)))},
		"tail_tip": {"rotation": closed_loop(R, (0.0, (2, 10, 0)), (0.26, (-10, 10, 0)), (0.46, (14, -10, 0)), (0.7, (10, -12, 0)), (0.9, (-6, 6, 0)))},
		**_gallop_side("leg", R, 0.06, [(0.0, (40, 0, 0)), (0.12, (48, 0, 4)), (0.26, (26, 0, 0)), (0.4, (-12, 0, -2)),
			(0.54, (-40, 0, -4)), (0.68, (-30, 0, 0)), (0.84, (6, 0, 0))]),
		**_gallop_side("shin", R, 0.06, [(0.0, (-8, 0, 0)), (0.12, (-4, 0, 0)), (0.26, (44, 0, 0)), (0.4, (50, 0, 0)),
			(0.54, (20, 0, 0)), (0.68, (-6, 0, 0)), (0.84, (-12, 0, 0))]),
		**_gallop_side("foot", R, 0.06, [(0.0, (-26, 0, 0)), (0.12, (-34, 0, 0)), (0.26, (6, 0, 0)), (0.54, (24, 0, 0)),
			(0.68, (10, 0, 0)), (0.84, (-12, 0, 0))]),
		# arms: flung ahead in the stretch, slap down and pull, then thrown back and wildly round again in the gather
		**_gallop_side("arm", R, 0.07, [(0.0, (-62, -6, 14)), (0.1, (-74, -10, 20)), (0.24, (-30, 0, 6)), (0.38, (30, 0, 6)),
			(0.5, (46, 14, 30)), (0.62, (10, 20, 40)), (0.76, (-48, -14, 30)), (0.88, (-66, -10, 18))]),
		**_gallop_side("forearm", R, 0.07, [(0.0, (-10, 0, 0)), (0.1, (-14, 0, 0)), (0.24, (8, 0, 0)), (0.38, (-6, 0, 0)),
			(0.5, (56, 0, -10)), (0.62, (66, 0, -16)), (0.76, (30, 0, 0)), (0.88, (-4, 0, 0))]),
		**_gallop_side("hand", R, 0.07, [(0.0, (30, 0, 0)), (0.1, (36, 0, 8)), (0.24, (14, 0, 0)), (0.38, (-30, 0, 0)),
			(0.5, (-40, 0, -10)), (0.62, (-10, 10, 0)), (0.76, (24, -10, 0)), (0.88, (30, 0, 0))]),
	})

	# attack: rears up on its legs and rakes with both long arms in turn, right then left, flailing over its head, jaw
	# snapping between (the right arm's raise is the tell)
	attack = make_anim(name, "attack", 0.6, "once", {
		"root": {"position": [(0.0, Z), (0.16, (0, S(1.4), S(0.8))), (0.3, (0, S(3.8), -S(1.0))), (0.42, (0, S(2.6), -S(1.4))), (0.5, (0, S(3.0), -S(0.8))), (0.6, Z)]},
		"waist": {"rotation": [(0.0, Z), (0.16, (-6, -6, 0)), (0.3, (6, 8, 0)), (0.42, (8, -8, 0)), (0.6, Z)]},
		"body": {"rotation": [(0.0, Z), (0.16, (-22, -10, -4)), (0.3, (8, 14, 4)), (0.42, (10, -14, -4)), (0.6, Z)]},
		"chest": {"rotation": [(0.0, Z), (0.16, (-10, -18, 0)), (0.3, (6, 20, 4)), (0.42, (6, -20, -4)), (0.6, Z)]},
		"neck": {"rotation": [(0.0, Z), (0.16, (12, 10, 0)), (0.3, (-10, -10, 0)), (0.42, (-8, 10, 0)), (0.6, Z)]},
		"head": {"rotation": [(0.0, Z), (0.16, (14, 10, 0)), (0.3, (-10, -10, 0)), (0.42, (-10, 10, 0)), (0.6, Z)]},
		"jaw": {"rotation": [(0.0, Z), (0.16, (32, 0, 0)), (0.26, (-2, 0, 0)), (0.36, (28, 0, 0)), (0.46, (0, 0, 0)), (0.6, Z)]},
		"tail": {"rotation": [(0.0, Z), (0.16, (-14, 12, 0)), (0.3, (10, -14, 0)), (0.42, (8, 14, 0)), (0.6, Z)]},
		"right_arm": {"rotation": [(0.0, Z), (0.16, (-118, 14, 30)), (0.28, (-44, -12, -6)), (0.38, (24, 6, 18)), (0.5, (-20, 0, 8)), (0.6, Z)]},
		"right_forearm": {"rotation": [(0.0, Z), (0.16, (40, 0, 0)), (0.28, (-4, 0, 0)), (0.38, (40, 0, -10)), (0.6, Z)]},
		"right_hand": {"rotation": [(0.0, Z), (0.16, (-30, 0, 0)), (0.28, (30, 0, 0)), (0.38, (-16, 0, 0)), (0.6, Z)]},
		"left_arm": {"rotation": [(0.0, Z), (0.16, (-30, 0, -14)), (0.28, (-120, -14, -32)), (0.4, (-56, 12, 10)), (0.5, (-20, -4, -12)), (0.6, Z)]},
		"left_forearm": {"rotation": [(0.0, Z), (0.16, (20, 0, 0)), (0.28, (44, 0, 0)), (0.4, (-4, 0, 0)), (0.6, Z)]},
		"left_hand": {"rotation": [(0.0, Z), (0.16, (10, 0, 0)), (0.28, (-30, 0, 0)), (0.4, (30, 0, 0)), (0.6, Z)]},
	})

	# lunge (the tell): drops low and coils, then springs at you with both arms flung out ahead, flailing in turn as it
	# flies, jaw wide, and lands clawing
	lunge = make_anim(name, "lunge", 0.85, "once", {
		"root": {"position": [(0.0, Z), (0.22, (0, S(2.0), S(2.0))), (0.46, (0, S(4.2), -S(4.0))),
			(0.68, (0, S(0.7), -S(1.0))), (0.85, Z)]},
		"waist": {"rotation": [(0.0, Z), (0.22, (8, 0, 0)), (0.36, (6, 4, 3)), (0.46, (10, -4, -3)), (0.56, (6, 4, 2)), (0.68, (-6, 0, 0)), (0.85, Z)]},
		"body": {"rotation": [(0.0, Z), (0.22, (8, 0, 0)), (0.36, (6, 0, 0)), (0.46, (10, 0, 0)), (0.68, (-6, 0, 0)), (0.85, Z)]},
		"chest": {"rotation": [(0.0, Z), (0.22, (4, 0, 0)), (0.34, (-6, 10, 6)), (0.44, (-6, -10, -6)), (0.54, (-6, 10, 6)), (0.66, (0, 0, 0)), (0.85, Z)]},
		"neck": {"rotation": [(0.0, Z), (0.22, (14, 0, 0)), (0.4, (16, 0, 0)), (0.68, (-4, 0, 0)), (0.85, Z)]},
		"head": {"rotation": [(0.0, Z), (0.22, (10, 0, 0)), (0.4, (12, -4, 0)), (0.54, (10, 4, 0)), (0.68, (-4, 0, 0)), (0.85, Z)]},
		"jaw": {"rotation": [(0.0, Z), (0.22, (10, 0, 0)), (0.4, (36, 0, 0)), (0.5, (30, 0, 0)), (0.62, (0, 0, 0)), (0.85, Z)]},
		"tail": {"rotation": [(0.0, Z), (0.22, (-16, 0, 0)), (0.4, (20, 10, 0)), (0.52, (18, -12, 0)), (0.85, Z)]},
		"tail_mid": {"rotation": [(0.0, Z), (0.3, (-10, 0, 0)), (0.46, (16, 12, 0)), (0.58, (14, -12, 0)), (0.85, Z)]},
		**mirror_rot("leg", [(0.0, Z), (0.22, (-18, 0, 0)), (0.36, (30, 0, 0)), (0.46, (16, 0, 6)), (0.58, (-20, 0, 0)), (0.68, (8, 0, 0)), (0.85, Z)]),
		**mirror_rot("shin", [(0.0, Z), (0.22, (-14, 0, 0)), (0.36, (-6, 0, 0)), (0.46, (30, 0, 0)), (0.58, (20, 0, 0)), (0.68, (6, 0, 0)), (0.85, Z)]),
		**mirror_rot("foot", [(0.0, Z), (0.22, (14, 0, 0)), (0.36, (-24, 0, 0)), (0.5, (20, 0, 0)), (0.85, Z)]),
		# the arms windmill out of step, reaching for you and clawing back over and over
		"right_arm": {"rotation": [(0.0, Z), (0.22, (-20, 0, 10)), (0.32, (-120, -10, 30)), (0.4, (-50, 10, 40)), (0.48, (-130, -14, 24)),
			(0.56, (-60, 10, 36)), (0.66, (-30, 0, 10)), (0.85, Z)]},
		"left_arm": {"rotation": [(0.0, Z), (0.22, (-20, 0, -10)), (0.32, (-40, -10, -40)), (0.4, (-128, 12, -26)), (0.48, (-54, -10, -40)),
			(0.56, (-124, 14, -24)), (0.66, (-30, 0, -10)), (0.85, Z)]},
		"right_forearm": {"rotation": [(0.0, Z), (0.22, (20, 0, 0)), (0.32, (-6, 0, 0)), (0.4, (50, 0, -10)), (0.48, (-10, 0, 0)), (0.56, (46, 0, -10)), (0.66, (6, 0, 0)), (0.85, Z)]},
		"left_forearm": {"rotation": [(0.0, Z), (0.22, (20, 0, 0)), (0.32, (48, 0, 10)), (0.4, (-8, 0, 0)), (0.48, (50, 0, 10)), (0.56, (-8, 0, 0)), (0.66, (6, 0, 0)), (0.85, Z)]},
		**mirror_rot("hand", [(0.0, Z), (0.22, (-10, 0, 0)), (0.32, (40, 0, 10)), (0.4, (-20, 0, 0)), (0.48, (44, 0, 10)), (0.56, (-20, 0, 0)), (0.66, (-10, 0, 0)), (0.85, Z)]),
	})

	# feed: hunched over a body, hands holding it down, head ducking in to tear and wrenching back
	feed = make_anim(name, "feed", 1.2, "loop", {
		"root": {"position": closed_loop(1.2, (0.0, (0, S(0.5), 0)), (0.55, (0, S(0.2), S(0.4))))},
		"waist": {"rotation": closed_loop(1.2, (0.0, (8, 0, 0)), (0.55, (4, 0, 0)))},
		"body": {"rotation": closed_loop(1.2, (0.0, (10, 0, 0)), (0.55, (2, 0, 0)))},
		"chest": {"rotation": closed_loop(1.2, (0.0, (10, 0, 0)), (0.55, (-4, 0, 0)))},
		"neck": {"rotation": closed_loop(1.2, (0.0, (26, -6, 0)), (0.35, (30, 6, 0)), (0.65, (-8, 0, 0)))},
		"head": {"rotation": closed_loop(1.2, (0.0, (16, -10, -6)), (0.35, (20, 10, 6)), (0.65, (-14, 0, 0)))},
		"jaw": {"rotation": closed_loop(1.2, (0.0, (26, 0, 0)), (0.30, (-4, 0, 0)), (0.65, (16, 0, 0)))},
		**mirror_rot("arm", closed_loop(1.2, (0.0, (-2, 0, 6)), (0.55, (-6, 0, 8)))),
		**mirror_rot("forearm", closed_loop(1.2, (0.0, (18, 0, 0)), (0.55, (24, 0, 0)))),
		**mirror_rot("hand", closed_loop(1.2, (0.0, (-26, 0, 0)), (0.55, (-34, 0, 0)))),
	})

	# knit_back: lying broken on its side, limbs bent wrong, it twitches, wrenches its back and limbs into place, rolls
	# onto its hands and hauls itself up into the crawl
	knit_back = make_anim(name, "knit_back", 1.5, "once", {
		"root": {"position": [(0.0, (0, -S(KB_Y[0]), 0)), (0.35, (0, -S(KB_Y[1]), 0)), (0.55, (0, S(0.4), 0)), (0.7, (0, -S(KB_Y[2]), 0)),
			(1.05, (0, -S(KB_Y[3]), 0)), (1.5, Z)]},
		"waist": {"rotation": [(0.0, (10, 20, 80)), (0.35, (6, -10, 74)), (0.7, (18, 0, 24)), (1.05, (6, 0, -4)), (1.5, Z)]},
		"body": {"rotation": [(0.0, (-10, -20, -10)), (0.35, (14, 16, -6)), (0.7, (10, -8, 0)), (1.05, (-4, 0, 0)), (1.5, Z)]},
		"chest": {"rotation": [(0.0, (12, 26, -16)), (0.35, (-14, -24, -20)), (0.7, (8, 12, 6)), (1.05, (-4, 0, 0)), (1.5, Z)]},
		"neck": {"rotation": [(0.0, (-20, -30, 20)), (0.35, (14, 28, -6)), (0.7, (-16, -10, 0)), (1.05, (6, 4, 0)), (1.5, Z)]},
		"head": {"rotation": [(0.0, (-10, -40, -34)), (0.35, (18, 30, 14)), (0.7, (-14, -10, 6)), (1.05, (4, 0, 0)), (1.5, Z)]},
		"jaw": {"rotation": [(0.0, (30, 0, 12)), (0.35, (22, 0, -10)), (0.7, (4, 0, 0)), (1.05, (26, 0, 0)), (1.5, Z)]},
		"tail": {"rotation": [(0.0, (-10, 34, 0)), (0.5, (6, -24, 0)), (1.0, (0, 10, 0)), (1.5, Z)]},
		"right_arm": {"rotation": [(0.0, (-80, -20, -40)), (0.35, (30, 20, -10)), (0.7, (0, 0, 20)), (1.05, (6, 0, 4)), (1.5, Z)]},
		"left_arm": {"rotation": [(0.0, (-90, 10, 60)), (0.35, (-50, -20, -20)), (0.7, (30, 0, 30)), (1.05, (6, 0, -4)), (1.5, Z)]},
		**mirror_rot("forearm", [(0.0, (44, 0, 24)), (0.35, (-20, 0, -14)), (0.7, (-10, 0, 0)), (1.05, (-6, 0, 0)), (1.5, Z)]),
		**mirror_rot("hand", [(0.0, (-30, 20, 0)), (0.35, (20, -10, 0)), (0.7, (-10, 0, 0)), (1.5, Z)]),
		"right_leg": {"rotation": [(0.0, (-80, 20, 20)), (0.35, (-20, -10, -6)), (0.7, (-26, 0, 6)), (1.05, (-6, 0, 0)), (1.5, Z)]},
		"left_leg": {"rotation": [(0.0, (-80, -10, 0)), (0.35, (-34, 10, 6)), (0.7, (-60, 0, -30)), (1.05, (-6, 0, 0)), (1.5, Z)]},
		**mirror_rot("shin", [(0.0, (-40, 0, 0)), (0.35, (-56, 0, 0)), (0.7, (-30, 0, 0)), (1.05, (-6, 0, 0)), (1.5, Z)]),
	})

	out = [idle, walk, run, attack, lunge, feed, knit_back]
	if leader:
		# roar: rears back on its haunches, chest up, arms flung wide, spines raised
		roar = make_anim(name, "roar", 1.0, "once", {
			"root": {"position": [(0.0, Z), (0.22, (0, S(0.4), S(0.6))), (0.48, (0, -S(0.3), S(1.2))), (0.78, (0, -S(0.3), S(1.0))), (1.0, Z)]},
			"body": {"rotation": [(0.0, Z), (0.22, (-6, 0, 0)), (0.48, (-24, 0, 0)), (0.78, (-22, 0, 0)), (1.0, Z)]},
			"chest": {"rotation": [(0.0, Z), (0.22, (-4, 0, 0)), (0.48, (-10, 0, 0)), (0.78, (-8, 0, 0)), (1.0, Z)]},
			"neck": {"rotation": [(0.0, Z), (0.22, (-8, 0, 0)), (0.48, (26, 0, 0)), (0.78, (22, 0, 0)), (1.0, Z)]},
			"head": {"rotation": [(0.0, Z), (0.22, (-8, 0, 0)), (0.48, (18, -6, 0)), (0.78, (16, 6, 0)), (1.0, Z)]},
			"jaw": {"rotation": [(0.0, Z), (0.22, (6, 0, 0)), (0.45, (40, 0, 0)), (0.78, (36, 0, 0)), (1.0, Z)]},
			"spines": {"rotation": [(0.0, Z), (0.45, (-12, 0, 0)), (0.78, (-10, 0, 0)), (1.0, Z)]},
			**mirror_rot("arm", [(0.0, Z), (0.22, (10, 0, 8)), (0.48, (40, 10, 40)), (0.78, (36, 8, 36)), (1.0, Z)]),
			**mirror_rot("forearm", [(0.0, Z), (0.48, (20, 0, 0)), (1.0, Z)]),
			**mirror_rot("hand", [(0.0, Z), (0.48, (30, 0, 0)), (1.0, Z)]),
		})
		out.append(roar)
	return out


def _rot(rx, ry, rz):
	a, b, c = (math.radians(v) for v in (rx, ry, rz))
	ca, sa, cb, sb, cc, sc = math.cos(a), math.sin(a), math.cos(b), math.sin(b), math.cos(c), math.sin(c)
	return [[cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa],
			[sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa],
			[-sb, cb * sa, cb * ca]]


def _euler_near(m, near):
	"""The Z-Y-X angles (degrees) of matrix m, picking the solution closest to near."""
	b = math.degrees(math.asin(max(-1.0, min(1.0, -m[2][0]))))
	if abs(math.cos(math.radians(b))) < 1e-6:
		a, c = math.degrees(math.atan2(-m[1][2], m[1][1])), 0.0
		sols = [(a, b, c)]
	else:
		a = math.degrees(math.atan2(m[2][1], m[2][2]))
		c = math.degrees(math.atan2(m[1][0], m[0][0]))
		sols = [(a, b, c), (a + 180, 180 - b, c + 180)]
	best = None
	for sol in sols:
		sol = tuple(v + 360 * round((n - v) / 360) for v, n in zip(sol, near))
		d = sum((v - n) ** 2 for v, n in zip(sol, near))
		if best is None or d < best[0]:
			best = (d, sol)
	return best[1]


def _as_added_angles(rig, anims):
	"""The moves here are written as a turn made after the bone's rest turn (rest first, then the move). GeckoLib
	instead adds the move's angles to the rest angles, which is only the same thing for a turn about one axis, so each
	rotation key is turned into the angles that, added to the rest, give the pose the move was written for. Keys are
	in the generator's own signs (to_bbmodel turns x and y round)."""
	for a in anims:
		for bone, chans in a["tracks"].items():
			if "rotation" not in chans or bone not in rig.bones:
				continue
			r = rig.bones[bone]["rotation"]
			out = []
			for t, g in chans["rotation"]:
				if not any(g):
					out.append((t, Z))
					continue
				rest_m, move_m = _rot(*r), _rot(-g[0], g[1], g[2])
				m = [[sum(rest_m[i][k] * move_m[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
				near = (r[0] - g[0], r[1] - g[1], r[2] + g[2])
				e = _euler_near(m, near)
				s = [e[i] - r[i] for i in range(3)]
				out.append((t, (round(-s[0], 3) + 0.0, round(-s[1], 3) + 0.0, round(s[2], 3) + 0.0)))
			chans["rotation"] = out
	return anims


def build_gnawers():
	sheet, uv = make_gnawer_sheet()
	gnawer_rig = _build_gnawer_rig("grave_gnawer", sheet, uv, scale=1.0, leader=False)
	gnawer_anims = _as_added_angles(gnawer_rig, build_gnawer_animations("grave_gnawer", scale=1.0, leader=False))

	leader_rig = _build_gnawer_rig("grave_gnawer_leader", sheet, uv, scale=1.24, leader=True)
	leader_anims = _as_added_angles(leader_rig, build_gnawer_animations("grave_gnawer_leader", scale=1.24, leader=True))
	return (gnawer_rig, gnawer_anims), (leader_rig, leader_anims)


def gnawer_eggs(item_dir: str):
	"""Both spawn eggs in the gnawers' own colours: flayed muscle spotted with the pallid skin; the leader's darker
	muscle spotted with bone."""
	import os
	import sys
	sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
	import vanilla_egg
	from .common import PALETTES
	g, lead = PALETTES["grave_gnawer"], PALETTES["grave_gnawer_leader"]
	vanilla_egg.save(os.path.join(item_dir, "grave_gnawer_spawn_egg.png"), g["muscle"][3], g["skin"][5])
	vanilla_egg.save(os.path.join(item_dir, "grave_gnawer_leader_spawn_egg.png"), lead["muscle"][3], lead["bone"][5])

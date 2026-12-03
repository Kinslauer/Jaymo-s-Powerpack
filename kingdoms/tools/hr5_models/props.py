"""Troll hold props: a toll sign (a post and a plank with the toll marked on it) and a pile of gnawed bones.

Block-centred rigs (x and z from -8 to 8, y from 0 to 16), cube turns only of 22.5 or 45 degrees about one axis, so they also
export as plain Java block models."""
from __future__ import annotations

from .common import BARK, BONE, DIRT, BLOOD, IndexedSheet, M, Rig, p_folds, p_spike, p_wraps, p_fur, tag

PALETTES = {
	"troll_toll_sign": {"wood": M["wood"], "rope": BARK, "bone": BONE, "mark": BLOOD, "dirt": DIRT, "stone": M["stone"]},
	"troll_bone_pile": {"bone": BONE, "dirt": DIRT, "blood": BLOOD, "wood": M["wood"], "stone": M["stone"]},
}


@tag("planks")
def p_planks(sheet, rects):
	"""Wood planks: a dark seam between boards, a lit rim on top, nail heads at the ends."""
	for fn, (x0, y0, x1, y1) in rects.items():
		w, h = x1 - x0, y1 - y0
		for ly in range(h):
			for lx in range(w):
				step = 5 if ly == 0 else (4 if ly < h // 2 else 3)
				if h >= 6 and ly in (h // 2, h // 2 + 1) and fn in ("north", "south"):
					step = 1 if ly == h // 2 else 4
				if lx == 0 or lx == w - 1:
					step = max(1, step - 1)
				sheet.put(x0 + lx, y0 + ly, "wood", step)


@tag("toll")
def p_toll_face(sheet, rects):
	"""The toll marked on the plank: a cut cross and three tally strokes in rust-red, the board's grain behind."""
	x0, y0, x1, y1 = rects["north"]
	w, h = x1 - x0, y1 - y0
	for ly in range(h):
		for lx in range(w):
			sheet.put(x0 + lx, y0 + ly, "wood", 4 if ly in (0, h - 1) else 3)
	cx, cy = x0 + 3, y0 + h // 2
	for d in range(-2, 3):
		sheet.put(cx + d, cy + d, "mark", 3)
		sheet.put(cx + d, cy - d, "mark", 3)
	for i in range(3):
		for dy in range(-2, 3):
			sheet.put(x0 + 9 + i * 2, cy + dy, "mark", 3)


@tag("cap")
def p_cap(sheet, rects):
	for fn, (x0, y0, x1, y1) in rects.items():
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "wood", 5 if fn == "up" else 3)


def build_toll_sign():
	sheet = IndexedSheet(64, 64)
	b = Rig("troll_toll_sign", sheet)
	b.bone("sign", None, (0, 0, 0))
	# a low mound of earth and stones at the foot, a post, two planks, a rope and a trophy skull on top
	b.box("sign", "mound", (-5, 0, -5), (5, 2, 5), "dirt", p_folds("dirt", 2))
	for i, (x, z, s) in enumerate(((-4.5, -4, 2.4), (3.5, -3.6, 2), (4.2, 3.2, 2.6), (-3.8, 3.8, 2.2))):
		b.box("sign", f"stone{i}", (x - s / 2, 0, z - s / 2), (x + s / 2, s, z + s / 2), "stone", p_folds("stone", 2))
	b.box("sign", "post", (-1.2, 0, -1.2), (1.2, 14.6, 1.2), "wood", p_planks)
	b.box("sign", "cap", (-1.6, 14.6, -1.6), (1.6, 15.6, 1.6), "wood", p_cap)
	b.box("sign", "plank_top", (-6.5, 8.6, -1.8), (6.5, 12.6, -1.2), "wood", p_toll_face, rotation=(0, 0, 22.5), origin=(0, 10.6, -1.5))
	b.box("sign", "plank_low", (-5, 4, -1.8), (5, 7, -1.2), "wood", p_planks)
	b.box("sign", "brace", (-3.8, 2.6, -1.6), (-1.2, 3.6, 1.6), "wood", p_planks, rotation=(0, 0, 45), origin=(-2.5, 3.1, 0))
	b.box("sign", "rope", (-1.5, 7.6, -1.9), (1.5, 8.6, 1.9), "rope", p_wraps("rope"))
	b.box("sign", "skull", (-1.6, 15.6, -1.6), (1.6, 18.2, 1.4), "bone", None)
	return b


@tag("bonepile")
def p_bone_end(sheet, rects):
	"""A gnawed long bone: a knobbed pale shaft with a dark marrow end and a stepped bite."""
	for fn, (x0, y0, x1, y1) in rects.items():
		w, h = x1 - x0, y1 - y0
		for ly in range(h):
			for lx in range(w):
				step = 5 if ly == 0 else (4 if ly < h // 2 else 3)
				if fn in ("up", "down"):
					step = 5 if fn == "up" else 2
				if fn in ("north", "south") and (ly in (0, h - 1) or lx in (0, w - 1)):
					step = 2
				if fn in ("east", "west") and ly >= h - 2 and lx % 2 == 0:
					step = 1
				sheet.put(x0 + lx, y0 + ly, "bone", step)


def build_bone_pile():
	sheet = IndexedSheet(96, 64)
	b = Rig("troll_bone_pile", sheet)
	b.bone("pile", None, (0, 0, 0))
	b.box("pile", "bed", (-7, 0, -6.5), (7, 2.2, 6.5), "dirt", p_folds("dirt", 2))
	b.box("pile", "bed2", (-5, 2.2, -5), (5, 3.4, 5), "dirt", p_folds("dirt", 2))
	# long bones, crossed and heaped
	bones = [
		((-7, 3.4, -1.2), (6, 5, 0.4), (0, 22.5, 0), (0, 4, 0)),
		((-6, 5, -2.5), (7, 6.6, -0.9), (0, -22.5, 0), (0, 5.6, -1.7)),
		((-4, 6.6, 1), (5, 8, 2.4), (0, 45, 0), (0, 7, 1.7)),
		((-2, 3.4, -6), (-0.6, 5, 6), (0, 0, 0), None),
		((2, 4, -6.5), (3.6, 5.6, 4), (22.5, 0, 0), (2.8, 4.8, -1)),
		((3.6, 3.4, 2.4), (5, 9.6, 3.8), (0, 0, -22.5), (4.3, 3.4, 3.1)),
	]
	for i, (f, t, r, o) in enumerate(bones):
		b.box("pile", f"long{i}", f, t, "bone", p_bone_end, rotation=r, origin=o)
	# ribs: curved as two cubes each
	for i, x in enumerate((-4.4, -2.2, 0)):
		b.box("pile", f"rib{i}a", (x, 3.4, -5.4), (x + 0.9, 9, -4.5), "bone", p_bone_end, rotation=(22.5, 0, 0), origin=(x + 0.4, 3.4, -5))
		b.box("pile", f"rib{i}b", (x, 8.4, -6.6), (x + 0.9, 9.4, -2.6), "bone", p_bone_end)
	# two skulls and a jaw
	b.box("pile", "skull_a", (-6.4, 3.4, 2.4), (-2.2, 7.6, 6.4), "bone", p_bone_end, rotation=(0, 22.5, 0), origin=(-4.3, 3.4, 4.4))
	b.box("pile", "skull_b", (1.6, 6.2, 3), (4.6, 9.2, 6), "bone", p_bone_end, rotation=(0, -45, 0), origin=(3.1, 6.2, 4.5))
	b.box("pile", "jaw", (-0.2, 3.4, 3.2), (2.8, 4.6, 6.6), "bone", p_bone_end)
	b.box("pile", "scorch", (-3, 3.4, -2.6), (0.6, 4, 0.6), "blood", p_folds("blood", 2))
	return b

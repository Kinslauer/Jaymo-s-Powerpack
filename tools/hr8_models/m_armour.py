"""E4 three armour sets (light hunter's leathers, the alchemist's coat, heavy hunter's mail): four item icons each and the
worn layers (vanilla's 64x32 humanoid and humanoid_leggings UVs, as every Powers armour set draws them), with the
equipment asset that names them and the item definitions and models for the icons."""
from __future__ import annotations

import os

from PIL import Image

from . import common as C
from .common import ALL, POWERS, Spr, Worn, colours, doll, note, save_png, write_json

PIECES = ("helmet", "chestplate", "leggings", "boots")
RAMPS = dict(ALL, mail=ALL["steel"])
ICON_DIR = "item/hunters_gear/"

CHEST = """
................
................
.#####....#####.
.#####....#####.
.######..######.
.##############.
.##############.
.##############.
...##########...
...##########...
...##########...
...##########...
...##########...
....########....
.....######.....
................
"""
COAT = """
................
................
.#####....#####.
.#####....#####.
.######..######.
.##############.
.##############.
.##############.
.##############.
...##########...
...##########...
..############..
..############..
..#####..#####..
..####....####..
................
"""
LEGS = """
................
................
....########....
...##########...
...##########...
...##########...
...##########...
...####..####...
...####..####...
...####..####...
...####..####...
...####..####...
...####..####...
...####..####...
................
................
"""
BOOTS = """
................
................
................
....###..###....
...####..####...
...####..####...
...####..####...
...####..####...
...####..####...
..#####..#####..
.######..######.
.######..######.
.####......####.
................
................
................
"""
HELM_CAP = """
................
................
................
.....######.....
....########....
...##########...
...##########...
...##########...
...##########...
...###....###...
...###....###...
................
................
................
................
................
"""
HELM_STEEL = """
................
................
.....######.....
....########....
...##########...
...##########...
...##########...
...####..####...
...####..####...
...###....###...
...###....###...
................
................
................
................
................
"""


def mask_spr(mask, slot):
	rows = mask.strip("\n").split("\n")
	assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
	s = Spr(16)
	for y, r in enumerate(rows):
		for x, ch in enumerate(r):
			if ch == "#":
				s.slot[(x, y)] = slot
	return s


# one ring of mail: a lit upper left, the body, a dark hole at the lower right
RING = {(0, 0): 4, (1, 0): 3, (0, 1): 3, (1, 1): 2}


def checker(s, slot, hi=4, lo=2, where=None):
	"""Rings of mail: alternate pixels of a slot's region step up and down (a fixed checker, no noise)."""
	for (x, y), sl in list(s.slot.items()):
		if sl == slot and not s.edge(x, y) and (where is None or where(x, y)):
			s.put(x, y, slot, RING[(x % 2, y % 2)])


# ---------------------------------------------------------------- icons
def leathers_icon(piece):
	if piece == "helmet":
		s = mask_spr(HELM_CAP, "leather")
		s.rect("leatherdk", 3, 6, 12, 6)
		s.px("brass", [(7, 6), (8, 6)])
		s.px("feather", [(13, 1), (12, 2), (11, 3), (13, 2), (12, 3)])
		s.erase([(4, 8), (4, 9), (11, 8), (11, 9)])
	elif piece == "chestplate":
		s = mask_spr(CHEST, "leather")
		s.line("leatherdk", 3.2, 4.5, 8.0, 11.0, 1.1)
		s.line("leatherdk", 12.8, 4.5, 8.0, 11.0, 1.1)
		s.rect("leatherdk", 3, 10, 12, 10)
		s.px("brass", [(7, 10), (8, 10)])
		s.px("leatherdk", [(2, 4), (3, 4)])
		for y in (7, 8):
			s.px("leatherdk", [(1, y), (2, y), (13, y), (14, y)])
	elif piece == "leggings":
		s = mask_spr(LEGS, "leather")
		s.rect("leatherdk", 4, 2, 11, 2)
		s.px("brass", [(7, 2), (8, 2)])
		s.px("leatherdk", [(4, 9), (5, 9), (6, 9), (4, 10), (5, 10), (6, 10), (9, 9), (10, 9), (11, 9), (9, 10), (10, 10), (11, 10)])
		s.rect("leatherdk", 3, 13, 6, 13)
		s.rect("leatherdk", 9, 13, 12, 13)
	else:
		s = mask_spr(BOOTS, "leather")
		s.rect("leatherdk", 3, 5, 6, 5)
		s.rect("leatherdk", 9, 5, 12, 5)
		s.px("brass", [(5, 7), (10, 7)])
		s.rect("leatherdk", 1, 12, 6, 12)
		s.rect("leatherdk", 9, 12, 14, 12)
		s.erase([(1, 12), (14, 12)])
	return s.render(RAMPS)


def alchemist_icon(piece):
	if piece == "helmet":
		s = mask_spr(HELM_CAP, "green")
		s.rect("leatherdk", 3, 5, 12, 5)
		s.px("brass", [(4, 6), (5, 6), (6, 6), (4, 7), (6, 7), (4, 8), (5, 8), (6, 8), (9, 6), (10, 6), (11, 6), (9, 7), (11, 7), (9, 8), (10, 8), (11, 8)])
		s.px("glass", [(5, 7), (10, 7)])
		s.px("leatherdk", [(7, 7), (8, 7), (3, 7), (12, 7)])
		s.erase([(3, 9), (3, 10), (12, 9), (12, 10)])
	elif piece == "chestplate":
		s = mask_spr(COAT, "green")
		s.rect("leatherdk", 4, 10, 11, 10)
		s.px("brass", [(7, 10), (8, 10)])
		s.line("leatherdk", 3.4, 4.2, 12.4, 10.2, 1.2)
		s.px("brass", [(7, 5), (7, 7), (7, 13)])
		s.px("leatherdk", [(7, 6), (7, 8), (8, 11), (7, 12), (7, 14), (8, 14)])
		for (x, y, sl, st) in ((5, 6, "glass", 5), (7, 8, "amber", 5), (9, 9, "venom", 5)):
			s.put(x, y, sl, st)
		s.px("leatherdk", [(1, 8), (2, 8), (13, 8), (14, 8)])
		s.px("leatherdk", [(8, 12), (8, 13), (8, 14)])
		s.erase([(7, 14), (8, 14), (7, 13), (8, 13)])
	elif piece == "leggings":
		s = mask_spr(LEGS, "green")
		s.rect("leatherdk", 4, 2, 11, 2)
		s.px("brass", [(7, 2), (8, 2)])
		s.rect("leatherdk", 4, 6, 6, 9)
		s.px("brass", [(5, 7)])
		s.rect("leatherdk", 3, 13, 6, 13)
		s.rect("leatherdk", 9, 13, 12, 13)
	else:
		s = mask_spr(BOOTS, "leatherdk")
		s.rect("green", 3, 4, 6, 6)
		s.rect("green", 9, 4, 12, 6)
		s.px("brass", [(4, 8), (11, 8)])
		s.rect("leather", 1, 12, 6, 12)
		s.rect("leather", 9, 12, 14, 12)
		s.erase([(1, 12), (14, 12)])
	return s.render(RAMPS)


def mail_icon(piece):
	if piece == "helmet":
		s = mask_spr(HELM_STEEL, "steel")
		s.rect("dsteel", 4, 3, 11, 5)
		s.px("steel", [(7, 5), (8, 5), (7, 6), (8, 6), (7, 7), (8, 7)])
		s.px("dsteel", [(5, 6), (6, 6), (9, 6), (10, 6)])
		s.rect("mail", 3, 7, 5, 10)
		s.rect("mail", 10, 7, 12, 10)
		s.erase([(6, 7), (9, 7), (6, 8), (9, 8)])
		s.put(7, 3, "steel", 6)
		s.put(8, 3, "steel", 5)
		checker(s, "mail", 4, 2)
	elif piece == "chestplate":
		s = mask_spr(CHEST, "mail")
		s.rect("dsteel", 1, 2, 5, 4)
		s.rect("dsteel", 10, 2, 14, 4)
		s.rect("dsteel", 5, 5, 10, 8)
		s.rect("leatherdk", 4, 9, 11, 9)
		s.px("steel", [(7, 9), (8, 9)])
		s.px("steel", [(6, 6), (9, 6), (6, 7), (9, 7)])
		checker(s, "mail", 4, 2)
	elif piece == "leggings":
		s = mask_spr(LEGS, "mail")
		s.rect("leatherdk", 4, 2, 11, 2)
		s.px("steel", [(7, 2), (8, 2)])
		s.rect("dsteel", 4, 8, 6, 9)
		s.rect("dsteel", 9, 8, 11, 9)
		checker(s, "mail", 4, 2)
	else:
		s = mask_spr(BOOTS, "dsteel")
		s.rect("steel", 3, 4, 6, 5)
		s.rect("steel", 9, 4, 12, 5)
		s.px("steel", [(4, 8), (11, 8)])
		s.rect("steel", 1, 12, 6, 12)
		s.rect("steel", 9, 12, 14, 12)
		s.erase([(1, 12), (14, 12)])
	return s.render(RAMPS)


# ---------------------------------------------------------------- worn sheets
def mail_pat(i, j, hi=4, lo=2):
	return ("steel", RING[(i % 2, j % 2)])


def paint(worn, part, fn, faces=("top", "bottom", "right", "front", "left", "back")):
	for f in faces:
		x, y, w, h = worn.face(part, f)
		for j in range(h):
			for i in range(w):
				r = fn(f, i, j, w, h)
				if r:
					worn.put(x + i, y + j, r[0], r[1])


def side_step(j, h, i, w):
	"""Fixed light on a flat face: lit top row, mid, shaded last row and right edge."""
	if j == 0:
		return 4
	if j == h - 1:
		return 2
	if i == w - 1:
		return 2
	return 3


def leathers_sheets():
	a = Worn()   # humanoid: head, body, arm, leg (boots)
	b = Worn()   # leggings: leg, body (waist)
	# helmet: a leather cap, a dark brow band, a brass stud, flaps at the sides
	def head(f, i, j, w, h):
		if f == "top":
			return ("leather", 4 if (i + j) % 4 else 5)
		if f == "bottom":
			return None
		if j >= 6 and f in ("right", "left", "back") and j < 8:
			return ("leather", 2)
		if j == 4:
			return ("leatherdk", 3) if not (f == "front" and i in (3, 4)) else ("brass", 4)
		if j == 5:
			return ("leatherdk", 1)
		return ("leather", side_step(j, h, i, w))
	paint(a, "head", head)
	# jerkin: crossed straps front and back, belt and buckle
	def body(f, i, j, w, h):
		if f == "top":
			return ("leather", 4)
		if f == "bottom":
			return ("leather", 1)
		if j >= 9 and j <= 10:
			if f == "front" and i in (3, 4) and j == 9:
				return ("brass", 5)
			return ("leatherdk", 3 if j == 9 else 1)
		if f in ("front", "back"):
			d = i - j * 0.7
			e = (w - 1 - i) - j * 0.7
			if abs(d + 0.3) < 0.8 or abs(e + 0.3) < 0.8 and j < 9:
				return ("leatherdk", 2 if j % 2 else 3)
		return ("leather", side_step(j, h, i, w))
	paint(a, "body", body)
	def arm(f, i, j, w, h):
		if f == "bottom":
			return ("leather", 1)
		if 7 <= j <= 9:
			return ("leatherdk", 3 if j == 7 else 2) if f != "top" else None
		if j == 10:
			return ("brass", 4) if f == "front" and i == 1 else ("leather", 2)
		return ("leather", side_step(j, h, i, w))
	paint(a, "arm", arm)
	def boots(f, i, j, w, h):
		if j < 7 or f == "top":
			return None
		if f == "bottom":
			return ("leatherdk", 1)
		if j == 7:
			return ("leatherdk", 3)
		if j == 9 and f == "front" and i == 1:
			return ("brass", 4)
		if j == 11:
			return ("leatherdk", 1)
		return ("leather", side_step(j, h, i, w))
	paint(a, "leg", boots)
	# leggings: leather with dark knee patches, a belt with studs at the waist
	def legs(f, i, j, w, h):
		if f == "top":
			return ("leather", 4)
		if f == "bottom":
			return None
		if j == 0:
			return ("leatherdk", 3)
		if 5 <= j <= 7 and f in ("front", "right", "left"):
			return ("leatherdk", 2 if j == 6 else 3)
		if j == 11 and f != "bottom":
			return ("leatherdk", 2)
		return ("leather", side_step(j, h, i, w))
	paint(b, "leg", legs)
	def waist(f, i, j, w, h):
		if f in ("top", "bottom"):
			return ("leatherdk", 2)
		if j > 3:
			return None
		if j == 1:
			return ("leatherdk", 3) if not (f == "front" and i in (3, 4)) else ("brass", 5)
		return ("leather", side_step(j, 4, i, w)) if j < 4 else None
	paint(b, "body", waist)
	return a, b


def alchemist_sheets():
	a, b = Worn(), Worn()
	def head(f, i, j, w, h):
		if f == "top":
			return ("green", 4)
		if f == "bottom":
			return None
		if j == 3 or j == 4:
			if f == "front":
				if i in (1, 2, 5, 6):
					return ("glass", 5 if j == 3 else 4) if i in (2, 5) or j == 4 else ("brass", 4)
				if i in (0, 3, 4, 7):
					return ("leatherdk", 3)
				return ("brass", 3)
			return ("leatherdk", 3)
		if f == "front" and j in (2, 5) and 0 < i < 7 and i not in (3, 4):
			return ("brass", 3)
		return ("green", side_step(j, h, i, w))
	paint(a, "head", head)
	def coat(f, i, j, w, h):
		if f == "top":
			return ("green", 4)
		if f == "bottom":
			return ("green", 1)
		if f == "front":
			if i in (3, 4) and j >= 1:
				if j in (2, 5, 8):
					return ("brass", 5)
				return ("green", 2)
			if j == 9:
				return ("leatherdk", 3)
			# the vial bandolier: a strap from the left shoulder across to the right hip, a vial on it every third step
			k = j - i * 0.9 - 0.3
			if abs(k) < 0.7 and j < 9:
				if i % 3 == 1:
					return [("glass", 5), ("amber", 5), ("venom", 5)][(i // 3) % 3]
				return ("leatherdk", 2)
			if j == 8 and i in (6, 7):
				return ("leatherdk", 4)
		if f == "back" and j == 9:
			return ("leatherdk", 3)
		if j >= 10:
			return ("green", 1 if i == w - 1 else 2)
		return ("green", side_step(j, h, i, w))
	paint(a, "body", coat)
	def arm(f, i, j, w, h):
		if f == "bottom":
			return ("leatherdk", 2)
		if j >= 8:
			return ("leatherdk", 3 if j == 8 else 2) if not (f == "front" and i == 1 and j == 9) else ("brass", 5)
		return ("green", side_step(j, h, i, w))
	paint(a, "arm", arm)
	def boots(f, i, j, w, h):
		if j < 7 or f == "top":
			return None
		if f == "bottom":
			return ("leatherdk", 1)
		if j in (7, 8):
			return ("green", 3 if j == 7 else 2)
		if j == 9 and f == "front" and i == 1:
			return ("brass", 5)
		if j == 11:
			return ("leatherdk", 1)
		return ("leatherdk", side_step(j, h, i, w))
	paint(a, "leg", boots)
	def legs(f, i, j, w, h):
		if f == "top":
			return ("green", 4)
		if f == "bottom":
			return None
		if f in ("front", "right") and 3 <= j <= 6 and i in (1, 2, 3) and not (f == "right" and i == 3):
			return ("leatherdk", 3) if not (j == 4 and i == 2) else ("brass", 5)
		if j == 11:
			return ("leatherdk", 2)
		return ("green", side_step(j, h, i, w))
	paint(b, "leg", legs)
	def waist(f, i, j, w, h):
		if f in ("top", "bottom"):
			return ("leatherdk", 2)
		if j > 3:
			return None
		if j == 1:
			return ("leatherdk", 3) if not (f == "front" and i in (3, 4)) else ("brass", 5)
		return ("green", side_step(j, 4, i, w))
	paint(b, "body", waist)
	return a, b


def mail_sheets():
	a, b = Worn(), Worn()
	def head(f, i, j, w, h):
		if f == "top":
			return ("dsteel", 5 if i in (3, 4) else 3)
		if f == "bottom":
			return None
		if j <= 2:
			return ("dsteel", 4 if j == 0 else 3 if j == 1 else 2) if not (f == "front" and i in (3, 4)) else ("steel", 5)
		if f == "front":
			if j == 3:
				return ("dsteel", 0) if i not in (3, 4) else ("steel", 5)
			if i in (3, 4):
				return ("steel", 5 if j < 6 else 4)
			if j >= 4 and j <= 5:
				return ("dsteel", 2 if i in (0, 7) else 1)
			return None
		if j >= 3:
			return mail_pat(i, j)
		return None
	paint(a, "head", head)
	def body(f, i, j, w, h):
		if f == "top":
			return ("dsteel", 4)
		if f == "bottom":
			return ("steel", 1)
		if j == 8:
			return ("leatherdk", 3) if not (f == "front" and i in (3, 4)) else ("steel", 6)
		if f == "front" and j <= 6 and 1 <= i <= w - 2:
			rivet = (j in (1, 5)) and i in (1, w - 2)
			return ("steel", 6) if rivet else ("dsteel", 4 if j == 0 else 3 if i not in (w - 2,) else 2)
		if f == "back" and j <= 5 and 1 <= i <= w - 2:
			return ("dsteel", 4 if j == 0 else 3 if j < 5 else 2)
		return mail_pat(i, j)
	paint(a, "body", body)
	def arm(f, i, j, w, h):
		if f == "bottom":
			return ("steel", 1)
		if j <= 3 or f == "top":
			if f == "top":
				return ("dsteel", 4)
			return ("dsteel", 4 if j == 0 else 3 if j < 3 else 2)
		if j >= 9:
			return ("dsteel", 3 if j == 9 else 2)
		return mail_pat(i, j)
	paint(a, "arm", arm)
	def boots(f, i, j, w, h):
		if j < 7 or f == "top":
			return None
		if f == "bottom":
			return ("dsteel", 1)
		if j == 7:
			return ("steel", 4)
		if j == 11:
			return ("dsteel", 1)
		if f == "front" and j in (8, 9):
			return ("dsteel", 4 if i in (0, 1) else 3)
		return ("dsteel", side_step(j, h, i, w))
	paint(a, "leg", boots)
	def legs(f, i, j, w, h):
		if f == "top":
			return ("steel", 4)
		if f == "bottom":
			return None
		if f in ("front", "right", "left") and 5 <= j <= 7:
			return ("dsteel", 4 if j == 5 else 3 if j == 6 else 2)
		if j == 11:
			return ("dsteel", 2)
		return mail_pat(i, j)
	paint(b, "leg", legs)
	def waist(f, i, j, w, h):
		if f in ("top", "bottom"):
			return ("leatherdk", 2)
		if j > 3:
			return None
		if j == 1:
			return ("leatherdk", 3) if not (f == "front" and i in (3, 4)) else ("steel", 6)
		return mail_pat(i, j)
	paint(b, "body", waist)
	return a, b


SETS = {
	"hunters_leathers": ("Light hunter's leathers", leathers_icon, leathers_sheets),
	"alchemists_coat": ("The alchemist's coat", alchemist_icon, alchemist_sheets),
	"hunters_mail": ("Heavy hunter's mail", mail_icon, mail_sheets),
}


def build():
	worn_imgs, icons = {}, {}
	for key, (title, icon_fn, sheet_fn) in SETS.items():
		a, b = sheet_fn()
		ia, ib = a.render(RAMPS), b.render(RAMPS)
		worn_imgs[key] = (ia, ib)
		pa = save_png(ia, os.path.join(POWERS, "textures", "entity", "equipment", "humanoid", key + ".png"))
		pb = save_png(ib, os.path.join(POWERS, "textures", "entity", "equipment", "humanoid_leggings", key + ".png"))
		write_json(os.path.join(POWERS, "equipment", key + ".json"), {"layers": {
			"humanoid": [{"texture": "jaymospowers:" + key}], "humanoid_leggings": [{"texture": "jaymospowers:" + key}]}})
		note(id=key + "_worn", group="E4 " + title, kind="equipment asset (worn, humanoid + humanoid_leggings 64x32)",
			files=[pa, pb, f"equipment/{key}.json"], colours=max(colours(ia), colours(ib)))
		for piece in PIECES:
			img = icon_fn(piece)
			icons[(key, piece)] = img
			iid = f"{key}_{piece}"
			save_png(img, os.path.join(POWERS, "textures", ICON_DIR, iid + ".png"))
			write_json(os.path.join(POWERS, "models", ICON_DIR, iid + ".json"), {
				"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + ICON_DIR + iid}})
			write_json(os.path.join(POWERS, "items", iid + ".json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:" + ICON_DIR + iid}})
			note(id=iid, group="E4 " + title, kind="item icon 16x16 (worn: equipment/%s.json)" % key,
				files=[f"textures/{ICON_DIR}{iid}.png", f"models/{ICON_DIR}{iid}.json", f"items/{iid}.json"], colours=colours(img))
	return worn_imgs, icons

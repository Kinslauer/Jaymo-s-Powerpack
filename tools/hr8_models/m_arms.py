"""E6 four named blades (working ids armour_piercing_blade, bleeding_blade, bane_blade, freezing_blade), T-E6 the venom club, the
bone saw and the flail, T-D3 the three forged arms (keen toxin blade, injecting scalpel, endless bandolier) with the forge's
plans, and T-E2 silver steel's ingot and tint, all as the armory draws its held things: handheld sprites (the big blades
at 32 px on models scaled up in hand, as the claymores and glaives are), item definitions, and for the flail the held model
without its ball (Lash draws the chain and the ball)."""
from __future__ import annotations

import math
import os

from PIL import Image

from . import common as C
from .common import ALL, POWERS, Spr, colours, note, save_png, write_json

K = 1 / math.sqrt(2)
DIR = "item/hunters_gear/"
R = dict(ALL, ss_front=C.SILVER_STEEL, ss_top=C.SILVER_STEEL, ss_side=C.SILVER_STEEL, blood=C.RED, ice=C.FROST, gem=C.ROYAL, venom=C.VENOM, bone=C.BONE, wood=C.HAFT, ssteel=C.SILVER_STEEL, silver=C.SILVER)


class D:
	"""Draws on a Spr along its diagonal: `a` runs from the pommel (bottom left) toward the tip (top right), `b` across,
	positive toward the lower right. Origin (ox, oy) in sprite pixels."""

	def __init__(self, s, ox, oy, scale=1.0):
		self.s, self.ox, self.oy, self.k = s, ox, oy, K * scale

	def pt(self, a, b):
		return (self.ox + (a + b) * self.k, self.oy + (-a + b) * self.k)

	def poly(self, slot, pts):
		self.s.poly(slot, [self.pt(a, b) for a, b in pts])

	def line(self, slot, a0, b0, a1, b1, w=1.0):
		x0, y0 = self.pt(a0, b0)
		x1, y1 = self.pt(a1, b1)
		self.s.line(slot, x0, y0, x1, y1, w)

	def rect(self, slot, a0, a1, b0, b1):
		self.poly(slot, [(a0, b0), (a1, b0), (a1, b1), (a0, b1)])

	def dot(self, slot, a, b, step=None):
		x, y = self.pt(a, b)
		if step is None:
			self.s.px(slot, [(int(x), int(y))])
		else:
			self.s.put(int(x), int(y), slot, step)


def grip(d, a0, a1, slot="wood", w=1.0):
	d.rect(slot, a0, a1, -w, w)


# ---------------------------------------------------------------- the four named blades (32 px)
def armour_piercing():
	"""A narrow stiff estoc: a long four-sided needle of dark steel with a lit ridge, a ring guard and a short grip."""
	s = Spr(32)
	d = D(s, 2.0, 30.0)
	grip(d, 1, 9, "leather", 0.9)
	d.poly("dsteel", [(-1, -1.2), (1.2, -1.4), (1.2, 1.4), (-1, 1.2)])
	d.rect("dsteel", 9, 10.5, -4.6, 4.6)
	d.line("dsteel", 9.6, -3.0, 9.6, 3.0, 1.0)
	# a ring guard: a loop on the lower side of the guard
	for t in range(0, 12):
		ang = t / 11 * math.pi
		d.dot("steel", 9.5 + 2.6 * math.sin(ang) * 0.0 + 1.2, 4.6 + 2.2 * math.sin(ang), 4)
	d.poly("steel", [(10.5, -1.7), (13, -1.9), (40, -0.4), (44, 0.0), (40, 0.4), (13, 1.9), (10.5, 1.7)])
	d.line("silver", 12, 0, 41, 0, 0.9)
	d.dot("steel", 11, 0, 6)
	return s


def bleeding():
	"""A curved cleaver-blade whose spine is a row of hooked teeth, a crimson groove down its belly, a knuckle guard."""
	s = Spr(32)
	d = D(s, 2.0, 30.0)
	grip(d, 1, 9, "leather", 1.0)
	d.rect("dsteel", 8.6, 10.4, -3.8, 2.6)
	d.line("dsteel", 9.4, 2.4, 6.0, 5.6, 1.0)
	d.line("dsteel", 6.0, 5.6, 2.0, 2.4, 1.0)
	# the blade sweeps toward the lower right edge; teeth line the upper left spine
	spine, belly = [], []
	for i in range(0, 25):
		a = 10.4 + i * 1.2
		off = 0.012 * (a - 10.4) ** 2 / 4.0
		half = 3.2 - 0.07 * i if i < 19 else 3.2 - 0.07 * 19 - (i - 19) * 0.4
		spine.append((a, off - half * 0.55))
		belly.append((a, off + half))
	d.poly("steel", spine + belly[::-1])
	for i in range(1, 22, 2):
		a, b = spine[i]
		d.poly("steel", [(a - 0.8, b + 0.2), (a + 0.6, b + 0.2), (a - 0.2, b - 1.6)])
	for i in range(1, 22):
		a, b = belly[i]
		d.dot("blood", a, b - 1.2, 3 if i % 2 else 4)
		d.dot("blood", a, b - 0.2, 2)
	d.dot("silver", 12.5, 1.6, 5)
	return s


def bane():
	"""A leaf-shaped silver blade with violet runes down its length, a crescent guard and a gem in the pommel."""
	s = Spr(32)
	d = D(s, 2.0, 30.0)
	grip(d, 1, 9, "silver", 0.9)
	for a in (3, 5.5, 8):
		d.dot("gem", a, 0.0, 5)
	d.poly("ssteel", [(-1.5, -1.6), (0.5, -2.0), (0.5, 2.0), (-1.5, 1.6)])
	d.dot("gem", -0.6, 0, 6)
	# crescent guard: two horns curving toward the tip
	d.poly("ssteel", [(8.6, -1.2), (11.2, -1.2), (12.6, -4.8), (10.4, -3.4), (9.2, -2.6)])
	d.poly("ssteel", [(8.6, 1.2), (11.2, 1.2), (12.6, 4.8), (10.4, 3.4), (9.2, 2.6)])
	d.rect("ssteel", 8.4, 11, -1.6, 1.6)
	pts_l = [(11, -1.2), (16, -2.6), (22, -3.4), (28, -3.0), (34, -1.9), (40, -0.7), (44, 0)]
	d.poly("silver", pts_l + [(a, -b) for a, b in pts_l[::-1]])
	d.line("ssteel", 12, 0, 42, 0, 0.8)
	for a in (15, 19.5, 24, 28.5, 33):
		d.dot("gem", a, -1.4, 5)
		d.dot("gem", a, 1.4, 4)
	for a in (17, 22, 26.5, 31):
		d.dot("gem", a, 0.0, 6)
	return s


def freezing():
	"""A blade of frozen crystal: a pale blade with icicle shards jutting from both edges and a guard of crystal points."""
	s = Spr(32)
	d = D(s, 2.0, 30.0)
	grip(d, 1, 9, "snow", 1.1)
	for a in (2, 4.5, 7):
		d.line("leather", a, -1.4, a, 1.4, 0.9)
	d.poly("ice", [(8.4, -1.6), (11.2, -1.6), (11.2, 1.6), (8.4, 1.6)])
	for ang_b in (-5.2, 5.2):
		d.poly("ice", [(8.4, ang_b * 0.2), (10.8, ang_b * 0.35), (13.4, ang_b), (9.4, ang_b * 0.5)])
	pts = [(11, -1.6), (16, -2.2), (22, -2.4), (28, -2.0), (34, -1.4), (39, -0.7), (43, 0)]
	d.poly("snow", pts + [(a, -b) for a, b in pts[::-1]])
	d.line("ice", 12, 0, 41, 0, 0.9)
	# icicle shards
	for a, b, ln in ((14, -2.0, 3.4), (19, 2.2, 3.8), (24, -2.4, 4.4), (29, 2.0, 3.6), (33, -1.5, 3.0), (37, 1.2, 2.6)):
		sgn = 1 if b > 0 else -1
		d.poly("ice", [(a - 1.0, b), (a + 0.9, b), (a - 0.4, b + sgn * ln)])
	d.dot("snow", 24, 0, 6)
	d.dot("snow", 34, 0, 6)
	return s


# ---------------------------------------------------------------- T-E6 (16 px)
def venom_club():
	"""A knotted wooden club studded with bone spikes, green venom dripping from its head."""
	s = Spr(16)
	d = D(s, 1.5, 14.5)
	grip(d, 0, 6, "wood", 0.9)
	d.poly("wood", [(5.5, -1.0), (8, -1.9), (12.5, -2.5), (15.5, -1.9), (16.4, 0), (15.5, 1.9), (12.5, 2.5), (8, 1.9), (5.5, 1.0)])
	for a, b in ((8.6, -2.6), (11.6, -3.2), (14.4, -2.6), (9.6, 2.7), (12.8, 3.1), (15.6, 2.2)):
		d.dot("bone", a, b, 5)
	d.dot("bone", 16.8, 0, 5)
	for a, b in ((9.5, 0.9), (12.0, -0.6), (13.8, 1.0)):
		d.dot("venom", a, b, 4)
	s.put(8, 8, "venom", 5)
	s.put(8, 9, "venom", 3)
	s.put(13, 11, "venom", 5)
	s.put(13, 12, "venom", 3)
	return s


def bone_saw():
	"""A butcher's saw: a bone-yellow handle and a long toothed blade, teeth along the lower edge, a steel back."""
	s = Spr(16)
	d = D(s, 1.2, 14.8)
	grip(d, 0, 5, "bone", 1.4)
	d.rect("steel", 4.4, 6, -1.8, 1.8)
	d.poly("steel", [(6, -2.0), (15.5, -2.6), (16.5, -1.8), (16.5, 0.8), (15.5, 1.6), (6, 1.6)])
	d.line("silver", 6.5, -1.6, 15.5, -2.2, 0.8)
	for a in range(7, 17, 2):
		d.dot("steel", a, 2.5, 3)
		d.dot("steel", a, 2.0, 3)
	return s


def flail(ball):
	"""The flail: a wooden handle bound in leather with an iron ring at its tip. Held (no ball) the handle runs the whole
	sprite and its tip is at (13.2, 2.6), where LashSockets.FLAIL_TIP hangs the chain (Lash draws the swinging chain and
	ball); as the icon the handle is shorter and the chain and a spiked ball hang from the ring."""
	s = Spr(16)
	d = D(s, 1.0, 15.0)
	if not ball:
		grip(d, 0, 16.4, "wood", 1.0)
		d.rect("leather", 1.5, 3.5, -1.2, 1.2)
		d.rect("leather", 7.0, 8.6, -1.2, 1.2)
		d.rect("steel", 15.4, 17.0, -1.5, 1.5)
		return s
	grip(d, 0, 7.5, "wood", 1.0)
	d.rect("leather", 1.5, 3.2, -1.2, 1.2)
	d.rect("steel", 7.0, 8.4, -1.5, 1.5)
	s.px("steel", [(7, 7), (8, 6), (9, 5)])
	s.put(6, 8, "steel", 2)
	s.disc("dsteel", 11.2, 4.0, 2.9)
	s.px("dsteel", [(11, 0), (14, 4), (11, 8), (8, 4), (14, 1), (8, 7), (14, 7), (8, 1)])
	s.px("steel", [(10, 3), (10, 2), (11, 2)])
	s.put(10, 3, "steel", 6)
	return s


# ---------------------------------------------------------------- T-D3 the forged arms
def toxin_blade():
	"""A sword that grows keener on your load: a steel blade with a green toxin vein in its fuller, a vial set in the guard."""
	s = Spr(32)
	d = D(s, 2.0, 30.0)
	grip(d, 1, 8, "leatherdk", 1.0)
	d.poly("steel", [(-1, -1.5), (1, -1.5), (1, 1.5), (-1, 1.5)])
	d.rect("dsteel", 8, 9.6, -4, 4)
	d.poly("venom", [(8.4, -1.0), (9.2, -1.0), (9.2, 1.0), (8.4, 1.0)])
	d.dot("venom", 8.8, 0, 6)
	d.poly("steel", [(9.6, -2.0), (14, -2.6), (36, -2.0), (42, 0.4), (36, 2.2), (14, 2.6), (9.6, 2.0)])
	d.line("venom", 11, 0, 38, 0.2, 1.1)
	d.line("silver", 12, -1.9, 36, -1.7, 0.7)
	for a in (14, 20, 26, 32):
		d.dot("venom", a, 1.6, 4)
	return s


def scalpel():
	"""An injecting scalpel: a glass barrel of green toxin with a plunger, a fine curved blade on the needle's end."""
	s = Spr(16)
	d = D(s, 1.5, 14.5)
	d.poly("steel", [(-1, -0.9), (0.6, -1.2), (0.6, 1.2), (-1, 0.9)])
	d.rect("glass", 1, 8, -1.3, 1.3)
	d.rect("venom", 2.5, 6.5, -0.8, 0.8)
	d.rect("steel", 7.6, 8.6, -2.0, 2.0)
	d.line("steel", 8.6, 0, 11, 0, 0.9)
	d.poly("silver", [(11, -0.8), (14.4, -1.0), (16.2, 0.8), (13, 1.4), (11, 0.8)])
	d.dot("silver", 15.5, 0.1, 6)
	d.dot("venom", 12.8, 0.2, 5)
	return s


def bandolier():
	"""The endless bandolier: a strap across the chest with four flasks of green toxin, an endless loop of brass in its buckle."""
	s = Spr(16)
	s.line("leather", 1.5, 1.5, 14.0, 14.0, 3.0)
	s.rect("leatherdk", 1, 1, 2, 2)
	for k, (x, y) in enumerate(((3, 5), (6, 8), (9, 11), (11, 3))):
		s.px("glass", [(x, y), (x + 1, y), (x, y + 1), (x + 1, y + 1)])
		s.put(x, y + 1, "venom", 5 if k % 2 else 4)
		s.put(x + 1, y + 1, "venom", 3)
		s.put(x, y - 1, "steel", 5)
	s.px("brass", [(6, 3), (7, 2), (8, 3), (7, 4)])
	s.put(7, 3, "venom", 6)
	s.px("brass", [(11, 12), (12, 11), (13, 12), (12, 13)])
	return s


def plans():
	"""The alchemical forge's found plans: a rolled sheet, a forge drawn on it in blue ink with a green flask."""
	s = Spr(16)
	s.rect("bone", 2, 3, 13, 12)
	s.rect("leather", 1, 2, 2, 13)
	s.rect("leather", 13, 2, 14, 13)
	s.rect("bone", 3, 4, 12, 5)
	for x in range(4, 12):
		s.put(x, 4, "bone", 5)
	s.px("blue", [(4, 6), (5, 6), (6, 6), (4, 7), (4, 8), (6, 7), (6, 8), (4, 9), (5, 9), (6, 9)])
	s.px("blue", [(8, 6), (9, 6), (10, 6), (8, 8), (10, 8), (9, 9), (8, 10), (10, 10)])
	s.put(9, 7, "venom", 5)
	s.put(9, 8, "venom", 3)
	s.px("blue", [(4, 11), (5, 11), (6, 11), (7, 11), (8, 11)])
	return s


def ingot():
	"""Silver steel: an ingot of the cool blue-grey the silver-and-steel alloy takes."""
	s = Spr(16)
	s.poly("ss_front", [(2, 7), (12, 7), (12, 12), (2, 12)])
	s.poly("ss_top", [(2, 7), (5, 4), (15, 4), (12, 7)])
	s.poly("ss_side", [(12, 7), (15, 4), (15, 9), (12, 12)])
	s.px("ss_top", [(6, 5), (7, 5), (8, 5)])
	s.put(6, 5, "ss_top", 6)
	s.put(7, 5, "ss_top", 6)
	return s


def nugget():
	s = Spr(16)
	s.poly("ssteel", [(5, 11), (5, 8), (7, 6), (10, 6), (11, 9), (10, 11)])
	s.put(6, 8, "ssteel", 6)
	s.put(7, 7, "ssteel", 5)
	return s


# a 4-step ramp (dark, mid, light, glint) in the format tools/weapon_parts_assets.py RAMPS and the part recolours use
SILVER_STEEL_RAMP = ((42, 54, 66), (100, 120, 138), (168, 190, 206), (232, 244, 252))

BLADES = {
	"armour_piercing_blade": (armour_piercing, "E6 armour-piercing blade", "estoc: long narrow four-sided needle, ring guard"),
	"bleeding_blade": (bleeding, "E6 bleeding blade", "curved toothed cleaver-blade, red groove, knuckle guard"),
	"bane_blade": (bane, "E6 bane-of-magic blade", "leaf-shaped silver blade, violet runes, crescent guard"),
	"freezing_blade": (freezing, "E6 freezing blade", "crystal blade with icicle shards, crystal guard"),
	"toxin_blade": (toxin_blade, "T-D3 keen toxin blade", "steel blade with green toxin vein, vial in guard"),
}
SMALL = {
	"venom_club": (venom_club, "T-E6 venom club"),
	"bone_saw": (bone_saw, "T-E6 bone saw"),
	"injecting_scalpel": (scalpel, "T-D3 injecting scalpel"),
	"endless_bandolier": (bandolier, "T-D3 endless bandolier"),
	"alchemical_forge_plans": (plans, "T-D3 alchemical forge plans"),
}


def item_files(iid, img, model_extra=None):
	save_png(img, os.path.join(POWERS, "textures", DIR + iid + ".png"))
	model = {"parent": "minecraft:item/handheld" if model_extra is not None else "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + DIR + iid}}
	if model_extra:
		model["display"] = model_extra
	write_json(os.path.join(POWERS, "models", DIR + iid + ".json"), model)
	write_json(os.path.join(POWERS, "items", iid + ".json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:" + DIR + iid}})
	return [f"textures/{DIR}{iid}.png", f"models/{DIR}{iid}.json", f"items/{iid}.json"]


def big_display():
	"""The claymore's hand display (a model drawn double size, held at vanilla's pixel density)."""
	import json
	with open(os.path.join(POWERS, "models", "item", "armory", "diamond_claymore.json"), encoding="utf-8") as f:
		return json.load(f)["display"]


def build():
	imgs = {}
	disp = big_display()
	for iid, (fn, title, shape) in BLADES.items():
		img = fn().render(R)
		imgs[iid] = img
		files = item_files(iid, img, disp)
		note(id=iid, group=title, kind="held item 32x32 sprite on a handheld model scaled x2 in hand (the claymore's display); silhouette: " + shape, files=files, colours=colours(img))
	for iid, (fn, title) in SMALL.items():
		img = fn().render(R)
		imgs[iid] = img
		# held things are drawn on the diagonal like vanilla tools; the plans and the bandolier are flat icons
		files = item_files(iid, img, {} if iid not in ("alchemical_forge_plans", "endless_bandolier") else None)
		note(id=iid, group=title, kind="held item 16x16 sprite (handheld)" if iid not in ("alchemical_forge_plans", "endless_bandolier") else "item icon 16x16 (the bandolier also has a worn look, see worn_looks.json)",
			files=files, colours=colours(img))
	# the flail: the icon with its chain and ball, and the held model without (Lash draws the chain and the ball)
	icon, held = flail(True).render(R), flail(False).render(R)
	imgs["flail_icon"], imgs["flail_held"] = icon, held
	save_png(icon, os.path.join(POWERS, "textures", DIR, "hunters_flail.png"))
	save_png(held, os.path.join(POWERS, "textures", DIR, "hunters_flail_held.png"))
	write_json(os.path.join(POWERS, "models", DIR, "hunters_flail.json"), {"parent": "minecraft:item/handheld", "textures": {"layer0": "jaymospowers:" + DIR + "hunters_flail"}})
	write_json(os.path.join(POWERS, "models", DIR, "hunters_flail_held.json"), {"parent": "minecraft:item/handheld", "textures": {"layer0": "jaymospowers:" + DIR + "hunters_flail_held"}})
	write_json(os.path.join(POWERS, "items", "hunters_flail.json"), {"model": {
		"type": "minecraft:select", "property": "minecraft:display_context",
		"cases": [{"when": ["gui", "ground", "fixed"], "model": {"type": "minecraft:model", "model": "jaymospowers:" + DIR + "hunters_flail"}}],
		"fallback": {"type": "minecraft:model", "model": "jaymospowers:" + DIR + "hunters_flail_held"}}})
	note(id="hunters_flail", group="T-E6 flail", kind="held item 16x16: ball-less handle with its tip at (13.2, 2.6) where LashSockets.FLAIL_TIP puts the chain (Lash draws the swinging chain and ball); icon, ground and frame show the chain and ball",
		files=[f"textures/{DIR}hunters_flail.png", f"textures/{DIR}hunters_flail_held.png", f"models/{DIR}hunters_flail.json", f"models/{DIR}hunters_flail_held.json", "items/hunters_flail.json"], colours=colours(icon))
	# silver steel
	ing, nug = ingot().render(R), nugget().render(R)
	imgs["silver_steel_ingot"], imgs["silver_steel_nugget"] = ing, nug
	for iid, img in (("silver_steel_ingot", ing), ("silver_steel_nugget", nug)):
		save_png(img, os.path.join(POWERS, "textures", "item", "tinkering", iid + ".png"))
		write_json(os.path.join(POWERS, "models", "item", "tinkering", iid + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:item/tinkering/" + iid}})
		write_json(os.path.join(POWERS, "items", iid + ".json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:item/tinkering/" + iid}})
		note(id=iid, group="T-E2 silver steel", kind="item icon 16x16", files=[f"textures/item/tinkering/{iid}.png", f"models/item/tinkering/{iid}.json", f"items/{iid}.json"], colours=colours(img))
	note(id="silver_steel_tint", group="T-E2 silver steel", kind="material tint ramp for upgraded parts (weapon_parts_assets RAMPS format: dark, mid, light, glint)",
		files=["tools/hr8_models/m_arms.py SILVER_STEEL_RAMP = " + str(SILVER_STEEL_RAMP)], colours=4)
	return imgs

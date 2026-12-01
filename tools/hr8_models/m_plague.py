"""T-E1 the plague doctor's outfit (coat, hood, leggings, boots) and its late netherite-grade look, for Kingdoms: worn as a
GeckoLib armour model the way the plague doctor's mask and the crust and diabolium sets are
(geckolib/models/item/<set>.geo.json, textures/armor/<set>.png, a blank equipment asset), in the mask's dark navy and grey,
and item icons."""
from __future__ import annotations

import os

from PIL import Image

from . import common as C
from .common import (
	BRASS, CLOTH_GREY, GOLD, H, KINGDOMS, LEATHER_DK, NETHERITE, Spr, colours, note, save_png, write_json,
)
from .rig import IndexedSheet, Rig, dump_min, geckolib, write_bbmodel, tag

NAVY = H("080c18", "10182a", "1c263e", "2a3a5c", "3a4e74", "5e637f", "8a90a8")     # the mask's 1c263e and 5e637f
NAVY_NETH = list(NETHERITE)
SLOTS = {
	"base": {"coat": NAVY, "trim": CLOTH_GREY, "brass": BRASS, "leather": LEATHER_DK, "bone": C.BONE, "plate": CLOTH_GREY},
	"netherite": {"coat": [NETHERITE[0], NETHERITE[0], NETHERITE[1], NETHERITE[2], NETHERITE[3], NETHERITE[4], NETHERITE[5]],
		"trim": GOLD, "brass": GOLD, "leather": NETHERITE, "bone": C.BONE, "plate": NETHERITE},
}
RAMPS = dict(C.ALL, navy=NAVY, navy_neth=NAVY_NETH)


@tag("hem")
def p_hem(sheet, r):
	"""A lighter hem band along the bottom row of every side face, and a dark seam up the middle of the front."""
	for n in ("north", "south", "east", "west"):
		x0, y0, x1, y1 = r[n]
		for x in range(x0, x1):
			sheet.put(x, y1 - 1, "trim", 3)
	x0, y0, x1, y1 = r["north"]
	if x1 - x0 >= 4:
		for y in range(y0 + 1, y1 - 1):
			sheet.put(x0 + (x1 - x0) // 2, y, "coat", 1)


@tag("buckle")
def p_buckle(sheet, r):
	for n in ("north", "south"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "leather", 3 if y == y0 else 2)
		cx = x0 + (x1 - x0) // 2
		for dx in (0, 1):
			sheet.put(cx - 1 + dx, y0, "brass", 5)
			sheet.put(cx - 1 + dx, y1 - 1, "brass", 3)


@tag("studs")
def p_studs(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0 + 1, y1 - 1, 2):
			for x in range(x0 + 1, x1 - 1, 2):
				sheet.put(x, y, "brass", 5)


@tag("buttons")
def p_buttons(sheet, r):
	for n in ("north",):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "bone", 4 if y % 2 == 0 else 3)


@tag("plateridge")
def p_plate(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				edge = x in (x0, x1 - 1) or y in (y0, y1 - 1)
				sheet.put(x, y, "plate", 2 if edge else (5 if (x + y) % 5 == 0 else 4))


def build_rig(name="plague_doctor_armor"):
	sheet = IndexedSheet(128, 96)
	b = Rig(name, sheet)
	# the eight GeckoLib armour bones (right is +x here; the exporter turns it round)
	b.bone("armorHead", None, (0, 24, 0))
	b.bone("armorBody", None, (0, 24, 0))
	b.bone("armorRightArm", None, (5, 22, 0))
	b.bone("armorLeftArm", None, (-5, 22, 0))
	b.bone("armorRightLeg", None, (2, 12, 0))
	b.bone("armorLeftLeg", None, (-2, 12, 0))
	b.bone("armorRightBoot", None, (2, 12, 0))
	b.bone("armorLeftBoot", None, (-2, 12, 0))
	b.bone("plates_head", "armorHead", (0, 24, 0))
	b.bone("plates_body", "armorBody", (0, 24, 0))
	b.bone("plates_arm_r", "armorRightArm", (5, 22, 0))
	b.bone("plates_arm_l", "armorLeftArm", (-5, 22, 0))
	b.bone("plates_leg_r", "armorRightLeg", (2, 12, 0))
	b.bone("plates_leg_l", "armorLeftLeg", (-2, 12, 0))
	b.bone("skirt", "armorBody", (0, 12, 0))
	b.bone("satchel", "armorBody", (-5.5, 16, 0), (0, 0, 8))
	# ---- the hood: a cowl over the crown, cheeks and nape, the face left open, a point drooping behind
	b.box("armorHead", "crown", (-4, 29, -4), (4, 32, 4), "coat", inflate=0.6)
	b.box("armorHead", "brow", (-4, 28.2, -4), (4, 29.2, -3), "leather", p_studs, inflate=0.7)
	b.box("armorHead", "cheek_r", (4, 24, -3), (5, 32, 4), "coat", inflate=0.3)
	b.box("armorHead", "cheek_l", (-5, 24, -3), (-4, 32, 4), "coat", mirror=True, inflate=0.3)
	b.box("armorHead", "nape", (-4, 24, 3), (4, 32, 4.4), "coat", inflate=0.3)
	b.box("armorHead", "drape", (-5, 19.6, -3.4), (5, 24, 4.8), "coat", p_hem)
	b.box("armorHead", "tip", (-1.4, 32.2, 2), (1.4, 34.2, 5), "coat", rotation=(-35, 0, 0), origin=(0, 32, 3))
	b.box("armorHead", "tip2", (-1, 34.4, 4.2), (1, 36, 6.6), "coat", rotation=(-50, 0, 0), origin=(0, 34.4, 4))
	b.box("plates_head", "head_band", (-4, 32.6, -4), (4, 33.4, 4), "plate", p_plate, inflate=0.5)
	# ---- the coat: long, waxed, high-collared, buttoned, with a belt, a mantle and a satchel
	b.box("armorBody", "torso", (-4, 12, -2), (4, 24, 2), "coat", None, inflate=0.45)
	b.box("armorBody", "buttons", (-0.6, 13, -2.7), (0.6, 24, -2.3), "bone", p_buttons)
	b.box("armorBody", "collar", (-4.6, 24, -2.8), (4.6, 26.0, 2.8), "coat", p_hem)
	b.box("armorBody", "mantle", (-6, 21.4, -3.2), (6, 24, 3.2), "trim")
	b.box("armorBody", "belt", (-4.6, 15, -2.7), (4.6, 16.8, 2.7), "leather", p_buckle)
	b.box("armorBody", "pouch_r", (3, 13.4, -3.5), (4.8, 16.4, -2.6), "leather", p_studs)
	b.box("armorBody", "pouch_l", (-4.8, 13.4, -3.5), (-3, 16.4, -2.6), "leather", p_studs)
	b.box("skirt", "skirt_front", (-4.4, 4.6, -2.7), (4.4, 12.6, -1.4), "coat", p_hem)
	b.box("skirt", "skirt_back", (-4.4, 4.2, 1.4), (4.4, 12.6, 2.7), "coat", p_hem)
	b.box("skirt", "skirt_r", (3.2, 4.6, -1.5), (4.6, 12.6, 1.5), "coat", p_hem)
	b.box("skirt", "skirt_l", (-4.6, 4.6, -1.5), (-3.2, 12.6, 1.5), "coat", p_hem, mirror=True)
	b.box("satchel", "bag", (-8.4, 12.4, -2), (-5.2, 17.2, 2), "leather", p_studs)
	b.box("satchel", "flap", (-8.6, 15.6, -2.2), (-5, 17.6, 2.2), "leather")
	b.box("satchel", "strap", (-8.2, 17, -0.4), (-7.4, 17.8, 0.4), "leather")
	b.box("plates_body", "chest_plate", (-3.2, 15.8, -3.2), (3.2, 22.4, -2.4), "plate", p_plate)
	b.box("plates_body", "back_plate", (-3.2, 15.8, 2.4), (3.2, 22.4, 3.2), "plate", p_plate)
	for side, sx in (("r", 1), ("l", -1)):
		# sleeve, flared cuff and glove, shoulder cap
		lo, hi = (4, 8) if sx > 0 else (-8, -4)
		arm = "armorRightArm" if sx > 0 else "armorLeftArm"
		b.box(arm, "sleeve_" + side, (lo, 12, -2), (hi, 24, 2), "coat", inflate=0.4, mirror=sx < 0)
		b.box(arm, "cuff_" + side, (lo - 0.2, 12, -2), (hi + 0.2, 14.4, 2), "trim", inflate=0.7, mirror=sx < 0)
		b.box(arm, "cap_" + side, (lo - 0.4, 22.6, -2.4), (hi + 0.4, 24.4, 2.4), "leather", p_studs, mirror=sx < 0)
		b.box("plates_arm_" + side, "shoulder_" + side, (lo - 1.0, 23.6, -2.8), (hi + 1.0, 26.2, 2.8), "plate", p_plate, mirror=sx < 0)
	# ---- leggings: waxed trousers with knee patches and a strap
	for side, sx in (("r", 1), ("l", -1)):
		lo, hi = (0, 4) if sx > 0 else (-4, 0)
		leg = "armorRightLeg" if sx > 0 else "armorLeftLeg"
		b.box(leg, "leg_" + side, (lo, 0.6, -2), (hi, 12, 2), "coat", inflate=0.3, mirror=sx < 0)
		b.box(leg, "knee_" + side, (lo + 0.2, 4.6, -2.7), (hi - 0.2, 7.6, -1.9), "leather", p_studs, mirror=sx < 0)
		b.box(leg, "strap_" + side, (lo, 8.8, -2.5), (hi, 9.8, 2.5), "leather", mirror=sx < 0, inflate=0.2)
		b.box("plates_leg_" + side, "thigh_" + side, (lo, 8.2, -2.9), (hi, 11.6, -2.2), "plate", p_plate, mirror=sx < 0)
	# ---- boots: tall, a folded cuff, a toe cap
	for side, sx in (("r", 1), ("l", -1)):
		lo, hi = (0, 4) if sx > 0 else (-4, 0)
		boot = "armorRightBoot" if sx > 0 else "armorLeftBoot"
		b.box(boot, "boot_" + side, (lo, 0, -2), (hi, 6.4, 2), "leather", inflate=0.4, mirror=sx < 0)
		b.box(boot, "cuff_b_" + side, (lo, 5.2, -2), (hi, 7.4, 2), "trim", inflate=0.75, mirror=sx < 0)
		b.box(boot, "toe_" + side, (lo + 0.3, 0, -3.3), (hi - 0.3, 2, -2.2), "leather", mirror=sx < 0, inflate=0.1)
		b.box(boot, "buckle_" + side, (lo + 1, 3.6, -2.6), (hi - 1, 4.6, -2.3), "brass", mirror=sx < 0)
	return b


def icon(piece, netherite=False):
	s = Spr(16)
	body, trim, plate = "navy" if not netherite else "navy_neth", "grey" if not netherite else "gold", "grey" if not netherite else "netherite"
	if piece == "hood":
		s.rect(body, 4, 4, 11, 4).rect(body, 3, 5, 12, 11)
		s.erase([(3, 5), (12, 5)])
		s.rect(body, 4, 12, 11, 13)
		s.erase([(7, 6), (8, 6), (6, 7), (7, 7), (8, 7), (9, 7), (6, 8), (7, 8), (8, 8), (9, 8), (6, 9), (7, 9), (8, 9), (9, 9), (7, 10), (8, 10)])
		s.px(body, [(7, 3), (8, 3), (8, 2), (9, 2), (9, 1)])
		s.rect("leather", 3, 5, 12, 5)
		s.px("brass", [(4, 5), (7, 5), (10, 5)])
		s.rect(trim, 4, 13, 11, 13)
		if netherite:
			s.px(plate, [(5, 2), (6, 3), (10, 3), (11, 4)])
	elif piece == "coat":
		s.rect(body, 1, 2, 5, 3).rect(body, 10, 2, 14, 3)
		s.rect(body, 1, 4, 14, 5)
		s.rect(body, 3, 6, 12, 11)
		s.rect(body, 1, 6, 2, 10).rect(body, 13, 6, 14, 10)
		s.rect(body, 2, 12, 13, 15)
		s.erase([(7, 2), (8, 2), (6, 3), (7, 3), (8, 3), (9, 3), (7, 15), (8, 15), (7, 14), (8, 14)])
		s.rect("leather", 3, 9, 12, 9)
		s.px("brass", [(7, 9), (8, 9)])
		s.px("bone", [(7, 5), (7, 7), (7, 11), (7, 13)])
		s.rect(trim, 2, 15, 6, 15).rect(trim, 9, 15, 13, 15)
		s.rect("leather", 1, 9, 2, 10).rect("leather", 13, 9, 14, 10)
		if netherite:
			s.rect(plate, 1, 2, 4, 3).rect(plate, 11, 2, 14, 3)
			s.rect(plate, 6, 6, 9, 8)
	elif piece == "leggings":
		s.rect(body, 4, 2, 11, 2).rect(body, 3, 3, 12, 6)
		s.rect(body, 3, 7, 6, 13).rect(body, 9, 7, 12, 13)
		s.rect("leather", 4, 2, 11, 2)
		s.px("brass", [(7, 2), (8, 2)])
		s.rect("leather", 3, 9, 6, 9).rect("leather", 9, 9, 12, 9)
		s.rect("leather", 4, 11, 5, 12).rect("leather", 10, 11, 11, 12)
		if netherite:
			s.rect(plate, 4, 4, 11, 5)
	else:
		s.rect("leather", 3, 4, 6, 10).rect("leather", 9, 4, 12, 10)
		s.rect("leather", 1, 10, 6, 12)
		s.rect("leather", 9, 10, 14, 12)
		s.rect(trim, 3, 4, 6, 5).rect(trim, 9, 4, 12, 5)
		s.px("brass", [(4, 8), (11, 8)])
		s.erase([(1, 10), (14, 10)])
		if netherite:
			s.rect(plate, 2, 11, 6, 11).rect(plate, 9, 11, 13, 11)
	return s.render(RAMPS)


PIECES = ("hood", "coat", "leggings", "boots")


def build():
	assets = KINGDOMS
	for look, suffix in (("base", ""), ("netherite", "_netherite")):
		name = "plague_doctor_armor" + suffix
		rig = build_rig(name)
		pal = SLOTS[look]
		drop = {"plates_head", "plates_body", "plates_arm_r", "plates_arm_l", "plates_leg_r", "plates_leg_l"} if look == "base" else set()
		art = write_bbmodel(rig, [], pal, name, namespace="jaymoskingdoms")
		from .rig import descendants
		geo, _ = geckolib(art, name, [], drop=descendants(rig, drop))
		geo_path = dump_min(os.path.join(assets, "geckolib", "models", "item", name + ".geo.json"), geo)
		img = rig.sheet.render(pal)
		tex = save_png(img, os.path.join(assets, "textures", "armor", name + ".png"))
		blank = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
		save_png(blank, os.path.join(assets, "textures", "entity", "equipment", "humanoid", name + ".png"))
		save_png(blank, os.path.join(assets, "textures", "entity", "equipment", "humanoid_leggings", name + ".png"))
		write_json(os.path.join(assets, "equipment", name + ".json"), {"layers": {
			"humanoid": [{"texture": "jaymoskingdoms:" + name}], "humanoid_leggings": [{"texture": "jaymoskingdoms:" + name}]}})
		note(id=name, group="T-E1 plague doctor's outfit" + (" (netherite-grade)" if suffix else ""),
			kind="GeckoLib armour model (one geo for the set, bones armorHead armorBody armorRightArm armorLeftArm armorRightLeg armorLeftLeg armorRightBoot armorLeftBoot)",
			files=[geo_path, tex, f"equipment/{name}.json", f"textures/entity/equipment/humanoid/{name}.png", f"art/hunters-road-8/{name}.bbmodel"],
			colours=colours(img), bones=len(rig.bones), cubes=len(rig.elements))
		for piece in PIECES:
			iid = "plague_doctor_" + piece + suffix
			im = icon(piece, bool(suffix))
			save_png(im, os.path.join(assets, "textures", "item", iid + ".png"))
			write_json(os.path.join(assets, "models", "item", iid + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + iid}})
			write_json(os.path.join(assets, "items", iid + ".json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + iid}})
			note(id=iid, group="T-E1 plague doctor's outfit" + (" (netherite-grade)" if suffix else ""), kind="item icon 16x16 (worn: geo " + name + ")",
				files=[f"textures/item/{iid}.png", f"models/item/{iid}.json", f"items/{iid}.json"], colours=colours(im))
	return

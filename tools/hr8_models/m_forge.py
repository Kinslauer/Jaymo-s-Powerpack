"""T-D3 the alchemical forge: a two-block bench (a furnace-and-anvil counter below, a hood with retorts above), each half its
own block model, each in an unlit and a lit (working) look, with a blockstate over facing, half and lit, and the item model.
Cubes are laid out on a Blockbench rig (art/hunters-road-8/alchemical_forge.bbmodel) and written as vanilla block models."""
from __future__ import annotations

import os

from . import common as C
from .common import ALL, POWERS, colours, note, save_png, write_json
from .rig import IndexedSheet, Rig, export_java_block_json, tag, write_bbmodel

ALIVE = {"stone": C.STONE, "iron": C.DARK_STEEL, "copper": C.COPPER, "brass": C.BRASS, "glass": C.GLASS, "liquid": C.VENOM, "ember": C.FIRE,
	"wood": C.HAFT, "steel": C.STEEL}
UNLIT = dict(ALIVE, ember=[C.STONE[0], C.STONE[0], C.STONE[1], C.STONE[1], C.STONE[1], C.STONE[2], C.STONE[2]], liquid=[C.VENOM[0], C.VENOM[1], C.VENOM[1], C.VENOM[2], C.VENOM[2], C.VENOM[3], C.VENOM[3]],
	glass=[C.GLASS[0], C.GLASS[1], C.GLASS[2], C.GLASS[2], C.GLASS[3], C.GLASS[3], C.GLASS[4]])


@tag("bricks")
def p_bricks(sheet, r):
	"""Courses of stone bricks: a dark mortar line every fourth row, joints offset on alternate courses."""
	for n in ("north", "south", "east", "west"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			course = (y - y0) // 4
			for x in range(x0, x1):
				if (y - y0) % 4 == 3:
					sheet.put(x, y, "stone", 1)
				elif (x - x0 + (4 if course % 2 else 0)) % 8 == 7:
					sheet.put(x, y, "stone", 1)
				elif (y - y0) % 4 == 0:
					sheet.put(x, y, "stone", 4)
				else:
					sheet.put(x, y, "stone", 3 if (x - x0 + course) % 5 else 2)


@tag("plate")
def p_plate(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				edge = x in (x0, x1 - 1) or y in (y0, y1 - 1)
				sheet.put(x, y, "iron", 2 if edge else (5 if n == "up" and y == y0 + 1 else 4 if n == "up" else 3))
		for (cx, cy) in ((x0 + 1, y0 + 1), (x1 - 2, y0 + 1), (x0 + 1, y1 - 2), (x1 - 2, y1 - 2)):
			if n in ("north", "up") and x1 - x0 > 4 and y1 - y0 > 4:
				sheet.put(cx, cy, "steel", 5)


@tag("inlay")
def p_inlay(sheet, r):
	"""A copper inlay on the counter's top: a ring and a cross, the alchemist's working mark."""
	x0, y0, x1, y1 = r["up"]
	w, h = x1 - x0, y1 - y0
	for y in range(y0, y1):
		for x in range(x0, x1):
			dx, dy = x - (x0 + (w - 1) / 2), y - (y0 + (h - 1) / 2)
			rr = (dx * dx + dy * dy) ** 0.5
			if 2.6 <= rr <= 3.6 or (abs(dx) < 0.6 and rr < 3.6) or (abs(dy) < 0.6 and rr < 3.6):
				sheet.put(x, y, "copper", 5 if rr < 3 else 4)
			else:
				sheet.put(x, y, "iron", 3)


@tag("coals")
def p_coals(sheet, r):
	for n in ("north", "up", "south", "east", "west"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "ember", 6 if (x + y) % 4 == 0 else 5 if (x * 3 + y) % 5 == 0 else 4 if (x + y) % 2 == 0 else 3)


@tag("liquid")
def p_liquid(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "liquid", 6 if (n != "up" and y == y0 + 1 and x == x0 + 1) else 5 if y < y0 + (y1 - y0) // 2 else 4)


@tag("flask")
def p_flask(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				edge = x in (x0, x1 - 1)
				sheet.put(x, y, "glass", 6 if (edge and x == x0 and y == y0 + 1) else 4 if edge else 3)


@tag("copperpipe")
def p_pipe(sheet, r):
	for n in ("north", "south", "east", "west", "up"):
		x0, y0, x1, y1 = r[n]
		for y in range(y0, y1):
			for x in range(x0, x1):
				sheet.put(x, y, "copper", 5 if x == x0 else 4 if x == x0 + 1 else 2 if x == x1 - 1 else 3)
		if (y1 - y0) >= 6:
			for x in range(x0, x1):
				sheet.put(x, y0 + 3, "brass", 4)


def build_rig():
	sheet = IndexedSheet(128, 128)
	b = Rig("alchemical_forge", sheet)
	b.bone("lower", None, (0, 0, 0))
	b.bone("upper", None, (0, 0, 0))
	# ---- the lower half: a stone body with a furnace mouth in front, an iron counter on top
	b.box("lower", "plinth", (-8, 0, -8), (8, 2, 8), "iron", p_plate)
	b.box("lower", "body", (-7, 2, -7), (7, 13, 7), "stone", p_bricks)
	b.box("lower", "mouth_l", (-6, 3, -7.4), (-4, 10, -6.6), "iron", p_plate)
	b.box("lower", "mouth_r", (4, 3, -7.4), (6, 10, -6.6), "iron", p_plate)
	b.box("lower", "mouth_t", (-6, 10, -7.4), (6, 12, -6.6), "iron", p_plate)
	b.box("lower", "coals", (-4, 3, -7.2), (4, 10, -5.4), "ember", p_coals)
	b.box("lower", "grate", (-4, 2.4, -7.6), (4, 3.2, -6.8), "steel", p_plate)
	b.box("lower", "counter", (-8, 13, -8), (8, 16, 8), "iron", p_plate)
	b.box("lower", "inlay", (-4, 16, -4), (4, 16.1, 4), "copper", p_inlay)
	b.box("lower", "vent_l", (-6, 12, 4), (-3, 13, 7), "iron", p_plate)
	# ---- the upper half: a copper hood over the heat, a shelf of retorts, a brass flue
	b.box("upper", "back_wall", (-7, 0, 5), (7, 12, 8), "stone", p_bricks)
	b.box("upper", "hood", (-8, 12, 1), (8, 16, 8), "copper", p_pipe)
	b.box("upper", "hood_lip", (-8.4, 11, -1.4), (8.4, 12, 1), "iron", p_plate)
	b.box("upper", "flue", (-2, 12, 2.5), (2, 16, 6.5), "brass", p_pipe)
	b.box("upper", "shelf", (-7, 6, 0), (7, 7, 5), "wood", p_plate)
	b.box("upper", "flask_a", (-6, 7, 1), (-3, 11, 4), "glass", p_flask)
	b.box("upper", "flask_a_liq", (-5.7, 7.3, 1.3), (-3.3, 9.6, 3.7), "liquid", p_liquid)
	b.box("upper", "flask_b", (-1.5, 7, 1), (1.5, 10, 4), "glass", p_flask)
	b.box("upper", "flask_b_liq", (-1.2, 7.3, 1.3), (1.2, 9.0, 3.7), "liquid", p_liquid)
	b.box("upper", "retort", (3, 7, 0.5), (6.5, 11, 4.5), "glass", p_flask)
	b.box("upper", "retort_liq", (3.3, 7.3, 0.8), (6.2, 9.2, 4.2), "liquid", p_liquid)
	b.box("upper", "retort_neck", (4.2, 11, 1.7), (5.2, 13, 2.7), "glass", p_flask)
	b.box("upper", "pipe_a", (4.2, 12, 1.7), (5.2, 13, 6.6), "copper", p_pipe)
	b.box("upper", "gauge", (-7, 2, 4.4), (-3, 5, 5.2), "brass", p_pipe)
	b.box("upper", "gauge_face", (-6.2, 2.8, 4.0), (-3.8, 4.4, 4.5), "steel", p_plate)
	b.box("upper", "bracket_l", (-7.4, 4, 0), (-6.4, 6, 5), "iron", p_plate)
	b.box("upper", "bracket_r", (6.4, 4, 0), (7.4, 6, 5), "iron", p_plate)
	return b


def build():
	rig = build_rig()
	art = write_bbmodel(rig, [], ALIVE, "alchemical_forge")
	lit = rig.sheet.render(ALIVE)
	dim = rig.sheet.render(UNLIT)
	p_dim = save_png(dim, os.path.join(POWERS, "textures", "block", "alchemical_forge.png"))
	p_lit = save_png(lit, os.path.join(POWERS, "textures", "block", "alchemical_forge_lit.png"))
	models = []
	for half in ("lower", "upper"):
		drop = {"upper" if half == "lower" else "lower"}
		for state, tex in (("", "alchemical_forge"), ("_lit", "alchemical_forge_lit")):
			j = export_java_block_json(rig, "block/" + tex, drop_bones=drop)
			j["credit"] = "Original Reason-style art for Jaymo's Powers; no external assets used."
			j["textures"] = {"0": "jaymospowers:block/" + tex, "particle": "jaymospowers:block/" + tex}
			name = f"alchemical_forge_{half}{state}"
			write_json(os.path.join(POWERS, "models", "block", name + ".json"), j)
			models.append(name)
	# blockstate over facing, half, lit (the model faces north; east is a quarter turn clockwise)
	variants = {}
	for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
		for half in ("lower", "upper"):
			for on in ("false", "true"):
				v = {"model": f"jaymospowers:block/alchemical_forge_{half}" + ("_lit" if on == "true" else "")}
				if y:
					v["y"] = y
				variants[f"facing={facing},half={half},lit={on}"] = v
	write_json(os.path.join(POWERS, "blockstates", "alchemical_forge.json"), {"variants": variants})
	write_json(os.path.join(POWERS, "models", "item", "alchemical_forge.json"), {"parent": "jaymospowers:block/alchemical_forge_lower"})
	write_json(os.path.join(POWERS, "items", "alchemical_forge.json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:item/alchemical_forge"}})
	note(id="alchemical_forge", group="T-D3 the alchemical forge", kind="two-block bench: block models (lower and upper halves, unlit and lit), blockstate over facing/half/lit, item model (the lower half)",
		files=[p_dim, p_lit] + [f"models/block/{m}.json" for m in models] + ["blockstates/alchemical_forge.json", "models/item/alchemical_forge.json", "items/alchemical_forge.json", "art/hunters-road-8/alchemical_forge.bbmodel"],
		colours=max(colours(dim), colours(lit)), cubes=len(rig.elements))
	return rig, art

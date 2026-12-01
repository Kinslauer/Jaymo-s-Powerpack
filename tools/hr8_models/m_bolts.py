"""E2 the five bolts (icons, in-flight textures, oiled sheen looks) and E3 the hunter's crossbow (the heavy crossbow with a
dye-tinted tiller layer and its loaded states, one per bolt kind, plain and oiled)."""
from __future__ import annotations

import os
import sys

from PIL import Image

from .common import (
	ALL, AMBER, BOLT_WOOD, COPPER, DARK_STEEL, FEATHER, FIRE, IRON, OIL, POWERS, STEEL, STONE, Spr, colours, note, save_png, write_json,
)

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
import gen_war_arms as war  # noqa: E402

KINDS = ["bolt", "blunt_bolt", "piercing_bolt", "exploding_bolt", "broadhead_bolt"]
KIND = {"bolt": "plain", "blunt_bolt": "blunt", "piercing_bolt": "piercing", "exploding_bolt": "exploding", "broadhead_bolt": "broadhead"}
RAMPS = dict(ALL)
ITEM_DIR = "item/hunters_gear/"


def bolt_icon(kind, oiled=False):
	"""A bolt on the sprite's diagonal, fletching bottom left, head top right. Each kind's head has its own outline."""
	s = Spr(16)
	# fletching: two vanes either side of the shaft's tail
	s.line("feather", 0.8, 11.8, 4.2, 8.4, 1.5)
	s.line("feather", 4.0, 15.4, 7.0, 12.4, 1.5)
	s.line("bwood", 2.6, 13.4, 11.2, 4.8, 1.5)
	if kind == "bolt":
		s.poly("steel", [(10, 6), (11.5, 3.2), (14.6, 1.4), (12.8, 4.5), (10, 6)])
		s.line("steel", 9.8, 6.2, 13.8, 2.2, 2.0)
		s.px("steel", [(14, 1), (15, 0)])
	elif kind == "blunt_bolt":
		# a stubby stone cap, square-ended
		s.poly("stone", [(9.2, 6.8), (10.6, 3.6), (13.4, 2.6), (14.4, 3.6), (13.4, 6.4), (10.6, 7.4)])
		s.px("stone", [(10, 4), (11, 3), (12, 2), (13, 2), (14, 3), (13, 4), (12, 5), (11, 6), (10, 5)])
		s.put(13, 3, "stone", 5)
	elif kind == "piercing_bolt":
		# a long thin needle of dark steel
		s.line("dsteel", 9.0, 7.0, 14.8, 1.2, 1.1)
		s.put(15, 0, "dsteel", 5)
		s.line("dsteel", 8.4, 7.6, 10.4, 5.6, 2.0)
	elif kind == "exploding_bolt":
		# a small clay-and-copper charge with a fuse spark
		s.poly("copper", [(9.4, 7.4), (9.6, 4.4), (12.2, 2.6), (14.2, 4.4), (14.0, 6.6), (11.4, 8.4)])
		s.px("copper", [(10, 5), (11, 4), (12, 3), (13, 4), (13, 5), (12, 6), (11, 7), (10, 6), (12, 5), (11, 5), (11, 6), (12, 4)])
		s.put(11, 5, "copper", 6)
		s.px("steel", [(11, 3), (12, 2)])
		s.put(14, 2, "fire", 5)
		s.put(15, 1, "fire", 6)
		s.put(13, 1, "fire", 3)
		s.put(14, 1, "fire", 4)
	elif kind == "broadhead_bolt":
		# a wide barbed head
		s.poly("steel", [(9.6, 6.6), (8.2, 3.6), (11.2, 4.4), (12.2, 0.6), (15.2, 1.8), (14.0, 4.6), (15.6, 7.6), (11.6, 6.8), (10.4, 8.2)])
		s.line("steel", 9.6, 6.8, 14.4, 2.0, 1.8)
		s.put(8, 4, "steel", 2)
		s.put(15, 7, "steel", 2)
		s.put(13, 2, "steel", 6)
	if oiled:
		oil(s, kind)
	img = s.render(RAMPS)
	return img


def oil(s, kind):
	"""The oiled sheen: a drop of oil along the shaft and a bright wet glint on the head, in oil's own amber."""
	for (x, y, st) in ((5, 11, 3), (6, 10, 5), (8, 8, 4), (9, 7, 6)):
		s.put(x, y, "oil", st)
	s.put(4, 12, "oil", 2)
	s.put(7, 10, "oil", 2)
	# a drip hanging under the shaft
	s.put(7, 10, "oil", 3)
	s.put(7, 11, "oil", 5)
	head = {"bolt": (12, 4), "blunt_bolt": (11, 4), "piercing_bolt": (12, 3), "exploding_bolt": (12, 4), "broadhead_bolt": (11, 5)}[kind]
	s.put(head[0], head[1], "oil", 6)
	s.put(head[0] - 1, head[1] + 1, "oil", 4)


# ---- the in-flight texture: vanilla's arrow layout (32x32): fletching left, shaft along row 2, head right
MASK = """
###..........................###
.###.........##..##.........###.
################################
.###.........##..##.........###.
###..........................###
..#....#........................
..#....#........................
##########......................
..#....#........................
..#....#........................
""".strip("\n").split("\n")

HEAD = {  # per kind: (columns of the head on rows 0-4 as {row: (x0, x1)}, ramp name)
	"bolt": ({0: (29, 31), 1: (28, 30), 2: (27, 31), 3: (28, 30), 4: (29, 31)}, "steel"),
	"blunt_bolt": ({0: (27, 31), 1: (27, 31), 2: (27, 31), 3: (27, 31), 4: (27, 31)}, "stone"),
	"piercing_bolt": ({0: (31, 31), 1: (29, 31), 2: (24, 31), 3: (29, 31), 4: (31, 31)}, "dsteel"),
	"exploding_bolt": ({0: (28, 31), 1: (26, 31), 2: (26, 31), 3: (26, 31), 4: (28, 31)}, "copper"),
	"broadhead_bolt": ({0: (26, 31), 1: (27, 30), 2: (25, 31), 3: (27, 30), 4: (26, 31)}, "steel"),
}


def bolt_entity(kind, oiled=False):
	img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
	px = img.load()
	head, hs = HEAD[kind]
	ramp = RAMPS
	for y, row in enumerate(MASK):
		for x, ch in enumerate(row):
			if ch != "#":
				continue
			if y in head and head[y][0] <= x <= head[y][1]:
				r = ramp[hs]
				step = 5 if y == 0 else 4 if y == 1 else 3 if y == 2 else 2 if y == 3 else 1
				if kind == "exploding_bolt" and y == 2 and x == 31:
					r, step = ramp["fire"], 5
				px[x, y] = tuple(r[step]) + (255,)
			elif x <= 3 or (y in (1, 3) and x in (13, 14, 17, 18)) or y >= 5:
				r = ramp["feather"]
				px[x, y] = tuple(r[5 if y in (0, 1, 5, 6) else 4 if y == 2 else 3 if y in (3, 7) else 2]) + (255,)
			else:
				r = ramp["bwood"]
				px[x, y] = tuple(r[4 if y == 2 else 3]) + (255,)
	if oiled:
		r = ramp["oil"]
		for x in (6, 7, 9, 10, 11, 12, 15, 16, 19, 20, 21):
			px[x, 2] = tuple(r[5 if x % 3 else 3]) + (255,)
		px[hs and head[2][0], 2] = tuple(r[6]) + (255,)
	return img


# ---- the hunter's crossbow: the heavy crossbow's own pixels, split into a tiller layer (tinted) and the rest
TILLER = {tuple(c) for c in war.DARK_WOOD}
GREY7 = [(54, 54, 54), (86, 86, 86), (118, 118, 118), (150, 150, 150), (182, 182, 182), (214, 214, 214), (246, 246, 246)]


def split(img):
	"""(tiller layer in greys to be tinted by the dye, everything else). The wood's 3 shades take 3 steps of grey."""
	tiller = Image.new("RGBA", img.size, (0, 0, 0, 0))
	rest = Image.new("RGBA", img.size, (0, 0, 0, 0))
	order = {tuple(c): i for i, c in enumerate(war.DARK_WOOD)}   # light, mid, dark
	grey = {0: GREY7[5], 1: GREY7[4], 2: GREY7[2]}
	for y in range(img.height):
		for x in range(img.width):
			p = img.getpixel((x, y))
			if p[3] == 0:
				continue
			if tuple(p[:3]) in TILLER:
				tiller.putpixel((x, y), grey[order[tuple(p[:3])]] + (255,))
			else:
				rest.putpixel((x, y), p)
	return tiller, rest


def loaded(kind, oiled):
	"""The spanned crossbow with a bolt of this kind in the groove: the bolt's pixels run along the anti-diagonal from the
	nut to the front (x + y = 15)."""
	base = war.heavy_crossbow(4.8, -1, False)
	s = Spr(16)
	for a in range(5, 14):
		x, y = a + 1, 14 - a
		s.put(x, y, "bwood", 3 if a % 2 else 4)
	for a in range(5, 7):
		s.put(a + 1, 14 - a, "feather", 5 if a == 5 else 4)
	head = {
		"bolt": [(12, 3, "steel", 5), (13, 2, "steel", 4), (14, 1, "steel", 5)],
		"blunt_bolt": [(11, 4, "stone", 4), (12, 3, "stone", 5), (12, 4, "stone", 3), (13, 3, "stone", 2), (13, 2, "stone", 4)],
		"piercing_bolt": [(12, 3, "dsteel", 4), (13, 2, "dsteel", 5), (14, 1, "dsteel", 5), (15, 0, "dsteel", 6)],
		"exploding_bolt": [(11, 4, "copper", 3), (12, 3, "copper", 4), (11, 3, "copper", 5), (12, 4, "copper", 2), (13, 2, "fire", 4), (14, 1, "fire", 6)],
		"broadhead_bolt": [(11, 4, "steel", 3), (12, 3, "steel", 5), (12, 4, "steel", 2), (11, 3, "steel", 4), (13, 2, "steel", 5), (13, 3, "steel", 3), (14, 1, "steel", 6)],
	}[kind]
	for x, y, slot, st in head:
		s.put(x, y, slot, st)
	if oiled:
		for x, y, st in ((7, 8, 5), (9, 6, 4), (10, 5, 6)):
			s.put(x, y, "oil", st)
	over = s.render(RAMPS)
	out = base.copy()
	out.alpha_composite(over)
	return out


def build(make_dir=True):
	icons = {}
	# --- the five bolts, plain and oiled
	for k in KINDS:
		for oiled in (False, True):
			name = k + ("_oiled" if oiled else "")
			img = bolt_icon(k, oiled)
			icons[name] = img
			save_png(img, os.path.join(POWERS, "textures", ITEM_DIR + name + ".png"))
			write_json(os.path.join(POWERS, "models", ITEM_DIR + name + ".json"), {
				"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:" + ITEM_DIR + name}})
			write_json(os.path.join(POWERS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "jaymospowers:" + ITEM_DIR + name}})
			ent = bolt_entity(k, oiled)
			save_png(ent, os.path.join(POWERS, "textures", "entity", "projectiles", name + ".png"))
			note(id=name, group="E2 bolts" if not oiled else "T-C4 oiled bolts", kind="item + projectile texture",
				files=[f"textures/{ITEM_DIR}{name}.png", f"models/{ITEM_DIR}{name}.json", f"items/{name}.json", f"textures/entity/projectiles/{name}.png"],
				colours=colours(img))
	# --- the hunter's crossbow: tiller (tinted) and metal layers for every state
	states = {"heavy_crossbow": war.heavy_crossbow(0.0, -1, False), "heavy_crossbow_spanned": war.heavy_crossbow(4.8, -1, True)}
	for i, (pull, crank) in enumerate(((1.6, 1), (3.2, -1), (4.8, 1))):
		states["heavy_crossbow_winding_%d" % i] = war.heavy_crossbow(pull, crank, False)
	for k in KINDS:
		for oiled in (False, True):
			states["heavy_crossbow_loaded_" + KIND[k] + ("_oiled" if oiled else "")] = loaded(k, oiled)
	parts = {}
	for name, img in states.items():
		tiller, rest = split(img)
		hunters = name.replace("heavy_crossbow", "hunters_crossbow", 1)
		save_png(tiller, os.path.join(POWERS, "textures", ITEM_DIR + hunters + "_tiller.png"))
		save_png(rest, os.path.join(POWERS, "textures", ITEM_DIR + hunters + ".png"))
		model = {"parent": "minecraft:item/crossbow", "textures": {
			"layer0": "jaymospowers:" + ITEM_DIR + hunters + "_tiller", "layer1": "jaymospowers:" + ITEM_DIR + hunters}}
		write_json(os.path.join(POWERS, "models", ITEM_DIR + hunters + ".json"), model)
		parts[name] = hunters
		note(id=hunters, group="E3 hunter's crossbow", kind="item model (2 layers: tiller layer0 dyed, rest layer1)",
			files=[f"textures/{ITEM_DIR}{hunters}_tiller.png", f"textures/{ITEM_DIR}{hunters}.png", f"models/{ITEM_DIR}{hunters}.json"],
			colours=colours(rest))
	# --- the item definition: the heavy crossbow's own (rest, winding, spanned), with the dye tint on layer 0
	tints = [{"type": "minecraft:dye", "default": -6265536}, {"type": "minecraft:constant", "value": -1}]

	def mdl(name):
		return {"type": "minecraft:model", "model": "jaymospowers:" + ITEM_DIR + parts[name], "tints": tints}
	write_json(os.path.join(POWERS, "items", "heavy_crossbow.json"), {"model": {
		"type": "minecraft:select", "property": "minecraft:charge_type",
		"cases": [{"when": ["arrow", "rocket"], "model": mdl("heavy_crossbow_spanned")}],
		"fallback": {"type": "minecraft:condition", "property": "minecraft:using_item", "on_false": mdl("heavy_crossbow"),
			"on_true": {"type": "minecraft:range_dispatch", "property": "minecraft:use_duration", "scale": 0.013333333333333334,
				"entries": [{"threshold": 0.4, "model": mdl("heavy_crossbow_winding_1")}, {"threshold": 0.8, "model": mdl("heavy_crossbow_winding_2")}],
				"fallback": mdl("heavy_crossbow_winding_0")}}}})
	return icons, states, parts

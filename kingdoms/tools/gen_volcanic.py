"""
The Volcanic family's art and structure (otherworld-12a), all our own and made here:

- kingdoms/art/cinderfowl.bbmodel: the cinderfowl, a long-legged ground bird (charcoal and ash feathers, a bare ember-red
  head, a fan tail) with idle, walk, peck and scratch, built with the helpers of gen_tomb_undead.py. Turn it into the game's
  files with: python -I tools/bbmodel_geckolib.py kingdoms/art/cinderfowl.bbmodel kingdoms/src/main/resources/assets/jaymoskingdoms cinderfowl
- the buried clutch's block texture, the warm egg's item texture and the cinderfowl's spawn egg
- data/jaymoskingdoms/structure/vent_forge/forge.nbt: the Anvil-Father's vent forge, a ruined smithy of black brick over a vent,
  with a lava channel down its floor, an anvil, a quenching cauldron, a blast furnace and a chest (loot_table/chests/vent_forge)

Blockbench space: y up, feet at 0, the front at -z. Run from the project root: python -I kingdoms/tools/gen_volcanic.py (needs Pillow).
"""
import gzip
import io
import json
import os
import random
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import gen_tomb_undead as g  # noqa: E402
import vanilla_egg  # noqa: E402
from PIL import Image  # noqa: E402

ROOT = g.ROOT
ASSETS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
DATA = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "data", "jaymoskingdoms")
Z = g.Z

g.CLEAN = True
g.PALETTE.update({"char": (52, 47, 49), "ash": (128, 124, 118), "ember": (192, 78, 36), "beak": (34, 30, 30), "toe": (150, 108, 72),
				  "crest": (230, 150, 50)})


def side_eye(img, r):
	x0, y0, x1, y1 = r
	img.putpixel((x1 - 2, y0 + 1), (255, 226, 120, 255))


def fowl():
	b = g.Builder(64, 64, 11)
	b.bone("root", None, (0, 0, 0))
	b.bone("body", "root", (0, 8, 0))
	b.cube("body", (-3, 7, -3.5), (3, 12, 4.5), "char")
	b.cube("body", (-2.5, 7, -3.9), (2.5, 10, -3.5), "ember")
	b.bone("neck", "body", (0, 11, -3))
	b.cube("neck", (-1, 11, -4), (1, 17, -2), "ash")
	b.bone("head", "neck", (0, 16.5, -3))
	b.cube("head", (-1.5, 16, -5.5), (1.5, 19, -2.5), "ember", faces_paint={"east": side_eye, "west": side_eye})
	b.cube("head", (-0.5, 16.2, -7.5), (0.5, 17.4, -5.5), "beak")
	b.cube("head", (-0.5, 19, -4.5), (0.5, 20.5, -3), "crest")
	b.bone("tail", "body", (0, 10, 4))
	b.cube("tail", (-1, 8.5, 4.5), (1, 14, 5.5), "ash")
	b.cube("tail", (-3.2, 8.5, 4.2), (-1.7, 13, 5.2), "char", rotation=(0, 0, -22), origin=(0, 10, 4.5))
	b.cube("tail", (1.7, 8.5, 4.2), (3.2, 13, 5.2), "char", rotation=(0, 0, 22), origin=(0, 10, 4.5))
	g.mirror(b, "wing", "body", (3, 11, -1), [((3, 7.5, -2.5), (4, 11.5, 3.5), "ash")])
	g.mirror(b, "leg", "body", (1.5, 7, 0.5), [((1, 0.8, 0), (2, 7, 1), "toe"), ((0.5, 0, -2), (2.5, 0.8, 1), "toe")])
	model = b.project("cinderfowl")
	walk_l = {"rotation": [(0, (32, 0, 0)), (0.3, (-32, 0, 0)), (0.6, (32, 0, 0))]}
	walk_r = {"rotation": [(0, (-32, 0, 0)), (0.3, (32, 0, 0)), (0.6, (-32, 0, 0))]}
	anims = [
		g.anim("idle", 3.0, "loop", {
			"neck": {"rotation": [(0, Z), (1.0, (4, 0, 0)), (2.0, (-3, 0, 0)), (3.0, Z)]},
			"head": {"rotation": [(0, Z), (1.5, (0, 14, 0)), (3.0, Z)]},
			"tail": {"rotation": [(0, Z), (1.5, (3, 0, 0)), (3.0, Z)]},
		}),
		g.anim("walk", 0.6, "loop", {
			"right_leg": walk_l, "left_leg": walk_r,
			"body": {"position": [(0, Z), (0.15, (0, 0.4, 0)), (0.3, Z), (0.45, (0, 0.4, 0)), (0.6, Z)],
					 "rotation": [(0, (3, 4, 0)), (0.3, (3, -4, 0)), (0.6, (3, 4, 0))]},
			"neck": {"rotation": [(0, (-8, 0, 0)), (0.3, (6, 0, 0)), (0.6, (-8, 0, 0))]},
			"tail": {"rotation": [(0, Z), (0.3, (0, 0, 6)), (0.6, Z)]},
		}),
		g.anim("peck", 0.8, "once", {
			"neck": {"rotation": [(0, Z), (0.2, (-70, 0, 0)), (0.35, (-55, 0, 0)), (0.5, (-72, 0, 0)), (0.8, Z)]},
			"body": {"rotation": [(0, Z), (0.2, (12, 0, 0)), (0.8, Z)]},
		}),
		g.anim("scratch", 1.2, "once", {
			"body": {"rotation": [(0, Z), (0.15, (-8, 0, 0)), (1.0, (-8, 0, 0)), (1.2, Z)]},
			"right_leg": {"rotation": [(0, Z), (0.15, (-35, 0, 0)), (0.3, (50, 0, 0)), (0.45, (-35, 0, 0)), (0.6, (50, 0, 0)), (0.75, (-35, 0, 0)),
									   (0.9, (50, 0, 0)), (1.2, Z)]},
			"left_leg": {"rotation": [(0, Z), (0.15, (12, 0, 0)), (1.0, (12, 0, 0)), (1.2, Z)]},
			"neck": {"rotation": [(0, Z), (0.15, (-25, 0, 0)), (1.0, (-25, 0, 0)), (1.2, Z)]},
		}),
	]
	g.add_animations(model, anims, g.bone_uuids_of(model))
	return model


def block_texture():
	"""The buried clutch: eggs showing through warm grey ash, 16x16 on every face."""
	rng = random.Random(7)
	img = Image.new("RGBA", (16, 16))
	for y in range(16):
		for x in range(16):
			ash = 112 + rng.randint(-14, 14)
			c = (ash, ash - 4, ash - 8)
			if y > 5 and (x * 3 + y * 5) % 11 < 4:
				c = (214 + rng.randint(-8, 8), 172 + rng.randint(-8, 8), 124)
			if y > 10 and (x + y) % 5 == 0:
				c = (176, 74, 34)
			img.putpixel((x, y), c + (255,))
	img.save(os.path.join(ASSETS, "textures", "block", "cinderfowl_egg.png"))


def item_textures():
	vanilla_egg.save(os.path.join(ASSETS, "textures", "item", "warm_egg.png"), (226, 188, 138), (200, 88, 40))
	vanilla_egg.save(os.path.join(ASSETS, "textures", "item", "cinderfowl_spawn_egg.png"), (52, 47, 49), (192, 78, 36))
	with open(os.path.join(ASSETS, "items", "cinderfowl_spawn_egg.json"), "w", encoding="utf-8", newline="\n") as f:
		f.write('{\n\t"model": {\n\t\t"type": "minecraft:model",\n\t\t"model": "jaymoskingdoms:item/cinderfowl_spawn_egg"\n\t}\n}\n')
	with open(os.path.join(ASSETS, "models", "item", "cinderfowl_spawn_egg.json"), "w", encoding="utf-8", newline="\n") as f:
		f.write('{\n\t"parent": "minecraft:item/generated",\n\t"textures": {\n\t\t"layer0": "jaymoskingdoms:item/cinderfowl_spawn_egg"\n\t}\n}\n')


# ---------------------------------------------------------------- structure NBT

END, BYTE, INT, LONG, STRING, LIST, COMPOUND = 0, 1, 3, 4, 8, 9, 10


def _s(o, text):
	b = text.encode("utf-8")
	o.write(struct.pack(">H", len(b)))
	o.write(b)


def _w(o, tag):
	t, v = tag
	if t == BYTE:
		o.write(struct.pack(">b", v))
	elif t == INT:
		o.write(struct.pack(">i", v))
	elif t == LONG:
		o.write(struct.pack(">q", v))
	elif t == STRING:
		_s(o, v)
	elif t == LIST:
		o.write(bytes([v[0]]))
		o.write(struct.pack(">i", len(v[1])))
		for item in v[1]:
			_w(o, (v[0], item))
	elif t == COMPOUND:
		for name, child in v.items():
			o.write(bytes([child[0]]))
			_s(o, name)
			_w(o, child)
		o.write(bytes([END]))


def save_nbt(root, path):
	o = io.BytesIO()
	o.write(bytes([COMPOUND]))
	_s(o, "")
	_w(o, (COMPOUND, root))
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "wb") as f, gzip.GzipFile(fileobj=f, mode="wb", mtime=0) as z:
		z.write(o.getvalue())


def data_version():
	raw = gzip.open(os.path.join(DATA, "structure", "magma_shrine", "shrine.nbt"), "rb").read()
	i = raw.index(b"DataVersion") + len(b"DataVersion")
	return struct.unpack(">i", raw[i:i + 4])[0]


def forge():
	"""A 15 x 7 x 11 smithy of black brick, open to the south, a lava channel down its floor."""
	W, H, D = 15, 7, 11
	rng = random.Random(482)
	grid = {}
	pb, cr, bs, bl, sm = ("minecraft:polished_blackstone_bricks", "minecraft:cracked_polished_blackstone_bricks", "minecraft:blackstone",
						  "minecraft:basalt", "minecraft:smooth_basalt")
	for x in range(W):
		for z in range(D):
			grid[(x, 0, z)] = (bs, None)
			grid[(x, 1, z)] = (sm if (x + z) % 3 else pb, None)
	for x in range(3, 12):
		grid[(x, 0, 5)] = ("minecraft:magma_block", None)
		grid[(x, 1, 5)] = ("minecraft:lava", None)
		for z in (4, 6):
			grid[(x, 1, z)] = (bs, None)
	for z in (4, 5, 6):
		grid[(2, 1, z)] = (bs, None)
		grid[(12, 1, z)] = (bs, None)
	grid[(2, 1, 5)] = (bs, None)
	for y in range(2, 5):
		for x in range(W):
			for z in range(D):
				if x in (0, W - 1) or z in (0, D - 1):
					if rng.random() < 0.12 and y > 2:
						continue
					grid[(x, y, z)] = (cr if rng.random() < 0.3 else pb, None)
	for y in (2, 3):
		for x in (6, 7, 8):
			grid.pop((x, y, 0), None)
	for z in (0, 1):
		for y in (3, 4):
			grid.pop((W - 1, y, z), None)
	for x in range(W):
		for z in range(D):
			if x in (0, W - 1) or z in (0, D - 1) or (x % 4 == 2 and z % 3 == 1):
				if rng.random() < 0.8:
					grid[(x, 5, z)] = ("minecraft:blackstone_slab[type=bottom,waterlogged=false]", None)
			elif rng.random() < 0.55 and not (6 <= x <= 8 and 4 <= z <= 6):
				grid[(x, 5, z)] = ("minecraft:blackstone_slab[type=bottom,waterlogged=false]", None)
	for x in (5, 9):
		for z in (2, 8):
			for y in range(2, 5):
				grid[(x, y, z)] = (pb, None)
	grid[(5, 4, 3)] = ("minecraft:lantern[hanging=true,waterlogged=false]", None)
	grid[(9, 4, 7)] = ("minecraft:lantern[hanging=true,waterlogged=false]", None)
	grid[(3, 2, 3)] = ("minecraft:anvil[facing=east]", None)
	grid[(3, 2, 2)] = ("minecraft:water_cauldron[level=3]", None)
	grid[(3, 2, 7)] = ("minecraft:grindstone[face=floor,facing=east]", None)
	grid[(11, 2, 3)] = ("minecraft:blast_furnace[facing=west,lit=false]", None)
	grid[(13, 2, 8)] = ("minecraft:chest[facing=west,type=single,waterlogged=false]", {"id": (STRING, "minecraft:chest"),
		"LootTable": (STRING, "jaymoskingdoms:chests/vent_forge")})
	grid[(13, 2, 2)] = ("minecraft:barrel[facing=up,open=false]", {"id": (STRING, "minecraft:barrel"),
		"LootTable": (STRING, "minecraft:chests/village/village_toolsmith")})
	grid[(1, 2, 5)] = ("minecraft:iron_block", None)
	for x in range(1, W - 1):
		for z in range(1, D - 1):
			for y in range(2, 5):
				grid.setdefault((x, y, z), ("minecraft:air", None))
	palette, index, blocks = [], {}, []
	for (x, y, z), (spec, nbt) in sorted(grid.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
		if spec not in index:
			index[spec] = len(palette)
			name, _, props = spec.partition("[")
			entry = {"Name": (STRING, name)}
			if props:
				entry["Properties"] = (COMPOUND, {k: (STRING, v) for k, v in (p.split("=") for p in props.rstrip("]").split(","))})
			palette.append(entry)
		block = {"pos": (LIST, (INT, [x, y, z])), "state": (INT, index[spec])}
		if nbt:
			block["nbt"] = (COMPOUND, nbt)
		blocks.append(block)
	root = {"DataVersion": (INT, data_version()), "size": (LIST, (INT, [W, H, D])), "palette": (LIST, (COMPOUND, palette)),
			"blocks": (LIST, (COMPOUND, blocks)), "entities": (LIST, (END, []))}
	save_nbt(root, os.path.join(DATA, "structure", "vent_forge", "forge.nbt"))


def main():
	os.makedirs(g.ART, exist_ok=True)
	with open(os.path.join(g.ART, "cinderfowl.bbmodel"), "w", encoding="utf-8", newline="\n") as f:
		json.dump(fowl(), f)
	print("wrote kingdoms/art/cinderfowl.bbmodel")
	block_texture()
	item_textures()
	forge()
	print("wrote the textures, the spawn egg and the vent forge")


if __name__ == "__main__":
	main()

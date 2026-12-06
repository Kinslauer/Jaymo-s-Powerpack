"""
The Savage family's art and structure (otherworld-12b), all our own and made here:

- kingdoms/art/aardvark.bbmodel: the aardvark, a stout long-eared digger (arched back, tube snout, thick tail, clawed
  forefeet) with idle, walk and dig, built with the helpers of gen_tomb_undead.py. Turn it into the game's files with:
  python -I tools/bbmodel_geckolib.py kingdoms/art/aardvark.bbmodel kingdoms/src/main/resources/assets/jaymoskingdoms aardvark
- the termite mound's two block textures (stocked, and an empty shell), its blockstate, models and item, and the aardvark's spawn egg
- data/jaymoskingdoms/structure/last_picket/picket.nbt: the Last Picket, a timber outpost of the Retaking that the wild took
  back: a leaning palisade in vines and thorn, a broken gate, a watch platform, a dead fire, a bedroll, the bones of the
  last of them and a chest (loot_table/chests/last_picket)

Blockbench space: y up, feet at 0, the front at -z. Run from the project root: python -I kingdoms/tools/gen_savage.py (needs Pillow).
"""
import json
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import gen_volcanic as v  # noqa: E402  (its NBT writer, and the shared Reason-look settings)
import gen_tomb_undead as g  # noqa: E402
import vanilla_egg  # noqa: E402
from PIL import Image  # noqa: E402

ASSETS, DATA, Z = v.ASSETS, v.DATA, g.Z
STRING, COMPOUND, INT, LIST, END = v.STRING, v.COMPOUND, v.INT, v.LIST, v.END

g.CLEAN = True
g.PALETTE.update({"hide": (150, 128, 108), "hide_dark": (112, 94, 80), "ear": (184, 140, 130), "nose": (198, 164, 150),
				  "claw": (60, 52, 46), "pale": (206, 188, 162)})


def side_eye(img, r):
	x0, y0, x1, y1 = r
	img.putpixel((x1 - 2, y0 + 1), (30, 24, 22, 255))


def aardvark():
	b = g.Builder(128, 128, 21)
	b.bone("root", None, (0, 0, 0))
	b.bone("body", "root", (0, 9, 0))
	b.cube("body", (-3.2, 6, -6), (3.2, 12, 5), "hide")
	b.cube("body", (-2.4, 12, -4), (2.4, 13, 3), "hide_dark")
	b.cube("body", (-2.6, 5.6, -5), (2.6, 6, 4), "pale")
	b.bone("neck", "body", (0, 10, -5.5))
	b.cube("neck", (-1.8, 7.5, -8), (1.8, 11.5, -5), "hide")
	b.bone("head", "neck", (0, 9.5, -7.5))
	b.cube("head", (-1.5, 7.5, -12), (1.5, 10.8, -7.5), "hide", faces_paint={"east": side_eye, "west": side_eye})
	b.cube("head", (-1.0, 7.8, -16), (1.0, 9.8, -12), "nose")
	g.mirror(b, "ear", "head", (1.2, 10.5, -8.2), [((0.6, 10.8, -9), (1.8, 15.8, -7.8), "ear")])
	b.bone("tail", "body", (0, 10, 5))
	b.cube("tail", (-1.6, 7, 5), (1.6, 10.5, 10), "hide")
	b.cube("tail", (-1.0, 7, 10), (1.0, 9, 14), "hide_dark")
	g.mirror(b, "foreleg", "body", (2.4, 6, -4), [((1.4, 0, -5), (3.4, 6, -3), "hide"), ((1.2, 0, -6.2), (3.6, 1, -5), "claw")])
	g.mirror(b, "hindleg", "body", (2.4, 6, 3.5), [((1.4, 0, 2.5), (3.4, 6, 4.5), "hide"), ((1.2, 0, 1.3), (3.6, 1, 2.5), "claw")])
	model = b.project("aardvark")
	pair_a = {"rotation": [(0, (28, 0, 0)), (0.35, (-28, 0, 0)), (0.7, (28, 0, 0))]}
	pair_b = {"rotation": [(0, (-28, 0, 0)), (0.35, (28, 0, 0)), (0.7, (-28, 0, 0))]}
	anims = [
		g.anim("idle", 3.0, "loop", {
			"head": {"rotation": [(0, Z), (1.0, (6, 10, 0)), (2.0, (-4, -8, 0)), (3.0, Z)]},
			"right_ear": {"rotation": [(0, Z), (1.5, (0, 0, 8)), (3.0, Z)]},
			"tail": {"rotation": [(0, Z), (1.5, (0, 6, 0)), (3.0, Z)]},
		}),
		g.anim("walk", 0.7, "loop", {
			"right_foreleg": pair_a, "left_hindleg": pair_a, "left_foreleg": pair_b, "right_hindleg": pair_b,
			"body": {"position": [(0, Z), (0.175, (0, 0.3, 0)), (0.35, Z), (0.525, (0, 0.3, 0)), (0.7, Z)]},
			"head": {"rotation": [(0, (8, 0, 0)), (0.35, (14, 0, 0)), (0.7, (8, 0, 0))]},
			"tail": {"rotation": [(0, (0, 8, 0)), (0.35, (0, -8, 0)), (0.7, (0, 8, 0))]},
		}),
		g.anim("dig", 1.0, "once", {
			"neck": {"rotation": [(0, Z), (0.2, (-40, 0, 0)), (0.9, (-40, 0, 0)), (1.0, Z)]},
			"body": {"rotation": [(0, Z), (0.2, (-8, 0, 0)), (0.9, (-8, 0, 0)), (1.0, Z)]},
			"right_foreleg": {"rotation": [(0, Z), (0.2, (-30, 0, 0)), (0.35, (55, 0, 0)), (0.5, (-30, 0, 0)), (0.65, (55, 0, 0)), (0.8, (-30, 0, 0)), (1.0, Z)]},
			"left_foreleg": {"rotation": [(0, Z), (0.2, (55, 0, 0)), (0.35, (-30, 0, 0)), (0.5, (55, 0, 0)), (0.65, (-30, 0, 0)), (0.8, (55, 0, 0)), (1.0, Z)]},
		}),
	]
	g.add_animations(model, anims, g.bone_uuids_of(model))
	return model


def mound_textures():
	rng = random.Random(11)
	for name, base, hole in (("termite_mound", (168, 108, 66), (60, 34, 22)), ("termite_mound_hollow", (190, 140, 100), (46, 28, 20))):
		img = Image.new("RGBA", (16, 16))
		for y in range(16):
			for x in range(16):
				k = 1 + rng.randint(-8, 8) / 100
				c = tuple(max(0, min(255, int(ch * k))) for ch in base)
				if y % 4 == 0 and (x + y) % 3 == 0:
					c = tuple(int(ch * 0.8) for ch in c)
				img.putpixel((x, y), c + (255,))
		holes = [(3, 4), (10, 2), (12, 9), (5, 11), (8, 7)] if name == "termite_mound" else [(2, 3, 2), (9, 2, 2), (11, 8, 2), (4, 10, 3), (8, 7, 2)]
		for h in holes:
			w = h[2] if len(h) > 2 else 1
			for dx in range(w):
				for dy in range(w):
					img.putpixel((h[0] + dx, h[1] + dy), hole + (255,))
		img.save(os.path.join(ASSETS, "textures", "block", name + ".png"))
	states = {"variants": {"stock=%d" % i: {"model": "jaymoskingdoms:block/" + ("termite_mound" if i >= 2 else "termite_mound_hollow")} for i in range(4)}}
	write_json(os.path.join(ASSETS, "blockstates", "termite_mound.json"), states)
	for name in ("termite_mound", "termite_mound_hollow"):
		write_json(os.path.join(ASSETS, "models", "block", name + ".json"),
				   {"parent": "minecraft:block/cube_all", "textures": {"all": "jaymoskingdoms:block/" + name}})
	write_json(os.path.join(ASSETS, "items", "termite_mound.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:block/termite_mound"}})


def egg():
	vanilla_egg.save(os.path.join(ASSETS, "textures", "item", "aardvark_spawn_egg.png"), (150, 128, 108), (184, 140, 130))
	write_json(os.path.join(ASSETS, "items", "aardvark_spawn_egg.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/aardvark_spawn_egg"}})
	write_json(os.path.join(ASSETS, "models", "item", "aardvark_spawn_egg.json"),
			   {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/aardvark_spawn_egg"}})


def write_json(path, obj):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(obj, f, indent=2)
		f.write("\n")


# ---------------------------------------------------------------- the Last Picket

def picket():
	"""A 13 x 8 x 13 palisade yard: gate and a fallen stretch to the south, a watch platform in the north-east corner."""
	W, H, D = 13, 8, 13
	rng = random.Random(9917)
	grid = {}
	log, strip, plank, slab = "minecraft:jungle_log[axis=y]", "minecraft:stripped_jungle_log[axis=y]", "minecraft:spruce_planks", "minecraft:spruce_slab[type=bottom,waterlogged=false]"
	floor = ["minecraft:podzol", "minecraft:coarse_dirt", "minecraft:podzol", "minecraft:moss_block", "minecraft:rooted_dirt"]
	for x in range(W):
		for z in range(D):
			grid[(x, 0, z)] = (rng.choice(floor), None)
	vine = lambda side: "minecraft:vine[%s]" % ",".join("%s=%s" % (f, "true" if f == side else "false") for f in ("east", "north", "south", "up", "west"))
	for x in range(W):
		for z in range(D):
			edge = x in (0, W - 1) or z in (0, D - 1)
			if not edge:
				continue
			if z == D - 1 and 5 <= x <= 7:
				continue  # the gate
			h = rng.choice((3, 3, 4, 2, 1)) if (z == D - 1 and x not in (0, W - 1)) else rng.choice((4, 4, 3, 3, 2))
			for y in range(1, 1 + h):
				grid[(x, y, z)] = (strip if rng.random() < 0.15 else log, None)
	# vines on the inner face of the palisade, and overgrowth of leaves on top
	for y in range(1, 5):
		for i in range(1, W - 1):
			for (x, z, side) in ((i, 1, "north"), (i, D - 2, "south"), (1, i, "west"), (W - 2, i, "east")):
				if rng.random() < 0.3 and (x, y, z) not in grid:
					wall = {"north": (x, y, z - 1), "south": (x, y, z + 1), "west": (x - 1, y, z), "east": (x + 1, y, z)}[side]
					if wall in grid:
						grid[(x, y, z)] = (vine(side), None)
	for x in range(W):
		for z in range(D):
			for y in range(1, 6):
				if (x, y, z) in grid and (x, y + 1, z) not in grid and rng.random() < 0.35 and y >= 2:
					grid[(x, y + 1, z)] = ("minecraft:jungle_leaves[distance=1,persistent=true,waterlogged=false]", None)
	# the watch platform
	for (x, z) in ((9, 1), (11, 1), (9, 3), (11, 3)):
		for y in range(1, 5):
			grid[(x, y, z)] = (log, None)
	for x in range(9, 12):
		for z in range(1, 4):
			if rng.random() < 0.85:
				grid[(x, 5, z)] = (plank, None)
	for y in range(1, 6):
		grid[(9, y, 4)] = ("minecraft:ladder[facing=south,waterlogged=false]", None)
	for (x, z) in ((9, 1), (11, 1), (11, 3)):
		grid[(x, 6, z)] = (slab, None)
	# the camp
	grid[(6, 1, 6)] = ("minecraft:campfire[facing=north,lit=false,signal_fire=false,waterlogged=false]", None)
	for (x, z) in ((5, 6), (7, 6), (6, 5)):
		grid[(x, 1, z)] = ("minecraft:cobblestone", None)
	grid[(4, 1, 7)] = ("minecraft:spruce_log[axis=x]", None)
	grid[(8, 1, 7)] = ("minecraft:spruce_log[axis=x]", None)
	grid[(2, 1, 3)] = ("minecraft:red_bed[facing=north,occupied=false,part=foot]", None)
	grid[(2, 1, 2)] = ("minecraft:red_bed[facing=north,occupied=false,part=head]", None)
	grid[(1, 1, 9)] = ("minecraft:chest[facing=east,type=single,waterlogged=false]", {"id": (STRING, "minecraft:chest"),
		"LootTable": (STRING, "jaymoskingdoms:chests/last_picket")})
	grid[(1, 1, 10)] = ("minecraft:barrel[facing=up,open=false]", {"id": (STRING, "minecraft:barrel"),
		"LootTable": (STRING, "minecraft:chests/village/village_butcher")})
	# the last of them: a heap of bone by the dead fire, a skull, a few cobwebs, and the thorn
	for (x, z) in ((7, 4), (8, 4), (7, 5)):
		grid[(x, 1, z)] = ("minecraft:bone_block[axis=y]", None)
	grid[(8, 1, 5)] = ("minecraft:skeleton_skull[powered=false,rotation=5,waterlogged=false]", None)
	for (x, y, z) in ((3, 4, 1), (10, 3, 11), (1, 3, 6)):
		grid[(x, y, z)] = ("minecraft:cobweb", None)
	for _ in range(16):
		x, z = rng.randrange(1, W - 1), rng.randrange(1, D - 1)
		if (x, 1, z) not in grid and not (x > 8 and z < 5):
			grid[(x, 1, z)] = ("minecraft:sweet_berry_bush[age=3]" if rng.random() < 0.6 else rng.choice(["minecraft:fern", "minecraft:short_grass", "minecraft:dead_bush"]), None)
	for x in range(1, W - 1):
		for z in range(1, D - 1):
			for y in range(1, 5):
				grid.setdefault((x, y, z), ("minecraft:air", None))
	palette, index, blocks = [], {}, []
	for (x, y, z), (spec, nbt) in sorted(grid.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
		if spec not in index:
			index[spec] = len(palette)
			name, _, props = spec.partition("[")
			entry = {"Name": (STRING, name)}
			if props:
				entry["Properties"] = (COMPOUND, {k: (STRING, val) for k, val in (p.split("=") for p in props.rstrip("]").split(","))})
			palette.append(entry)
		block = {"pos": (LIST, (INT, [x, y, z])), "state": (INT, index[spec])}
		if nbt:
			block["nbt"] = (COMPOUND, nbt)
		blocks.append(block)
	root = {"DataVersion": (INT, v.data_version()), "size": (LIST, (INT, [W, H, D])), "palette": (LIST, (COMPOUND, palette)),
			"blocks": (LIST, (COMPOUND, blocks)), "entities": (LIST, (END, []))}
	v.save_nbt(root, os.path.join(DATA, "structure", "last_picket", "picket.nbt"))


def main():
	os.makedirs(g.ART, exist_ok=True)
	with open(os.path.join(g.ART, "aardvark.bbmodel"), "w", encoding="utf-8", newline="\n") as f:
		json.dump(aardvark(), f)
	print("wrote kingdoms/art/aardvark.bbmodel")
	mound_textures()
	egg()
	picket()
	print("wrote the mound textures, the spawn egg and the Last Picket")


if __name__ == "__main__":
	main()

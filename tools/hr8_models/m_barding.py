"""E5 horse barding for Kingdoms: snow barding (quilted pale cloth, fur-trimmed, frosted plates) and knight's barding (blued
plate and gold trim over a dark royal caparison). Each is drawn the way the existing chain and plate barding are:
  - textures/entity/equipment/horse_body/<asset>.png (vanilla's horse armour layer, 64x64) and its equipment asset, which
    is what Icy's Better Horses and vanilla's horse draw (tools/gen_tack.py's box table);
  - textures/entity/breed_horse/armor/jaymoskingdoms/<asset>/<build>.png for each of our own horse builds, painted on the
    armour rig by tools/gen_horses.py's own routines (its armour_base) and folded to the Reason look;
  - the item icons, models and item definitions."""
from __future__ import annotations

import os
import sys

from PIL import Image

from . import common as C
from .common import KINGDOMS, ROOT, Spr, colours, note, save_png, write_json

sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))
sys.dont_write_bytecode = True

ASSETS = ("snow_barding", "knight_barding")

SNOW_STEEL = [(0.0, (40, 56, 72)), (0.35, (120, 146, 170)), (0.7, (196, 216, 232)), (1.0, (245, 250, 255))]
FUR = [(0.0, (116, 126, 140)), (0.45, (204, 212, 222)), (0.8, (240, 244, 249)), (1.0, (255, 255, 255))]
WOOL = [(0.0, (52, 72, 98)), (0.45, (128, 160, 194)), (0.8, (188, 212, 232)), (1.0, (236, 246, 252))]
WOOL_ALT = [(0.0, (88, 96, 108)), (0.45, (190, 196, 204)), (0.8, (228, 232, 238)), (1.0, (252, 253, 255))]
BLUED = [(0.0, (12, 16, 26)), (0.35, (50, 62, 88)), (0.7, (102, 118, 148)), (1.0, (196, 208, 228))]
GILT = [(0.0, (84, 56, 8)), (0.45, (200, 150, 36)), (0.8, (250, 214, 84)), (1.0, (255, 248, 196))]
DEEP_ROYAL = [(0.0, (8, 8, 24)), (0.45, (26, 32, 88)), (0.8, (52, 66, 152)), (1.0, (122, 142, 222))]
SILVER_CLOTH = [(0.0, (70, 74, 84)), (0.45, (170, 176, 188)), (0.8, (222, 226, 234)), (1.0, (250, 252, 255))]


def breed_armour():
	"""Paints both barding on every build of ours, by gen_horses' own armour pieces."""
	import gen_horses as gh
	loaded = {b: gh.bbm.load(b) for b in gh.hr.BUILDS}
	loaded[gh.moonlit.BUILD] = gh.moonlit.build()
	rigs = {b: horse for b, (horse, _) in loaded.items()}
	armour_rigs = {b: armour for b, (_, armour) in loaded.items()}
	gh.MAPPERS.update({b: gh.rhg.Mapper(parts) for b, parts in rigs.items() if b in gh.hr.BUILDS})
	for parts in rigs.values():
		gh.hr.texture_size(parts)
	written = {}
	for build in rigs:
		gh.hr.texture_size(armour_rigs[build], gh.hr.ARMOR_TEXTURE)
		apx = gh.pixels(rigs[build] + armour_rigs[build], only={p.name for p in armour_rigs[build]})
		plate = gh.armour_base(apx, False)
		quilted = gh.armour_base(apx, False, fabric=True)
		out = {
			"snow_barding": gh.ramp(quilted, SNOW_STEEL, FUR, WOOL, WOOL_ALT),
			"knight_barding": gh.ramp(plate, BLUED, GILT, DEEP_ROYAL, SILVER_CLOTH),
		}
		for asset, px in out.items():
			img = gh.image(px, gh.hr.ARMOR_TEXTURE)
			img = gh.reason_clean.clean(img, gh.FOLD)
			path = os.path.join(KINGDOMS, "textures", "entity", "breed_horse", "armor", "jaymoskingdoms", asset, build + ".png")
			save_png(img, path)
			written.setdefault(asset, []).append((build, img, os.path.relpath(path, ROOT)))
	return written


# ---- vanilla's horse armour layer (64x32 x2 = 64x64): the same boxes gen_tack.py paints for the chain and plate barding
HORSE = {"body": (0, 32, 10, 10, 22), "neck": (0, 35, 4, 12, 7), "head": (0, 13, 6, 5, 7), "muzzle": (0, 25, 4, 5, 5)}
LEGS = (48, 21, 4, 11, 4)


def faces(u, v, w, h, d):
	return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "a": (u, v + d, d, h),
		"front": (u + d, v + d, w, h), "b": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


def snow_px(part, face, i, j, fw, fh):
	"""Quilted pale cloth in diamonds, a fur edge along the hem, a blue band, frosted plates on the head."""
	S = C.SNOW
	if part in ("head", "muzzle"):
		if j == 0 or i == 0:
			return S[6]
		if j == fh - 1 or i == fw - 1:
			return S[2]
		return S[5] if face == "top" and i == fw // 2 else S[4] if (i + j) % 4 else S[3]
	if j == fh - 1:
		return C.SNOW[6] if i % 2 == 0 else C.SNOW[5]    # the fur hem
	if j == fh - 2:
		return C.FROST[4]                                 # a blue band above it
	if j == 0:
		return S[6]
	quilt = (i + j) % 4 == 0 or (i - j) % 4 == 0
	return S[3] if quilt else S[5]


def knight_px(part, face, i, j, fw, fh):
	"""Blued plate lames lapping down the body, gold rivets and edge, a silver cross quartering on the caparison."""
	B, G = C.DARK_STEEL, C.GOLD
	if j == 0 or i == 0:
		return B[6]
	if j == fh - 1 or i == fw - 1:
		return B[1]
	if (i % 5 == 2) and (j % 4 == 1) and part != "head":
		return G[4]
	if part in ("body", "neck") and face in ("a", "b", "top") and j % 4 == 3:
		return B[2]
	if part in ("head", "muzzle") and face == "top" and i == fw // 2:
		return G[3]
	return B[4] if (face in ("top",) or j % 4 == 0) else B[3]


def vanilla_layout():
	out = {}
	for asset, fn in (("snow_barding", snow_px), ("knight_barding", knight_px)):
		img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
		px = img.load()
		for part, (u, v, w, h, d) in HORSE.items():
			for face, (fx, fy, fw, fh) in faces(u, v, w, h, d).items():
				if part == "body" and face == "bottom":
					continue
				for i in range(fw):
					for j in range(fh):
						px[fx + i, fy + j] = tuple(fn(part, face, i, j, fw, fh)) + (255,)
		u, v, w, h, d = LEGS
		for face, (fx, fy, fw, fh) in faces(u, v, w, h, d).items():
			if face in ("top", "bottom"):
				continue
			for i in range(fw):
				for j in range(min(fh, 5)):
					px[fx + i, fy + j] = tuple(fn("leg", face, i, j, fw, 5)) + (255,)
		out[asset] = img
	return out


# ---- icons (vanilla's horse armour silhouette: a chanfron and crinet lying along a barrel)
ICON = """
................
................
................
...........#....
...........###..
..........##.##.
.........######.
.........######.
..##########....
.###########....
.############...
.############...
.############...
.############...
................
................
"""


def icon(asset):
	rows = ICON.strip("\n").split("\n")
	s = Spr(16)
	for y, r in enumerate(rows):
		for x, ch in enumerate(r):
			if ch == "#":
				s.slot[(x, y)] = "wool" if asset == "snow_barding" else "royal"
	if asset == "snow_barding":
		s.rect("snow", 2, 13, 11, 13)
		s.rect("frost", 2, 12, 11, 12)
		s.px("snow", [(9, 6), (10, 6), (11, 6), (10, 5), (11, 4), (10, 7), (11, 7)])
		s.px("wool", [(4, 9), (7, 9), (5, 10), (8, 10), (6, 11), (9, 11)])
		s.put(11, 5, "frost", 6)
		ramps = dict(C.ALL, wool=C.SNOW)
	else:
		s.px("dsteel", [(11, 4), (11, 5), (12, 5), (11, 6), (12, 6), (13, 6), (10, 7), (11, 7), (12, 7), (13, 7), (9, 6), (10, 6)])
		s.rect("dsteel", 3, 8, 10, 10)
		s.px("gold", [(4, 9), (6, 9), (8, 9), (11, 5), (3, 13), (6, 13), (9, 13)])
		s.rect("silver", 2, 12, 11, 12)
		ramps = dict(C.ALL, royal=C.BLUE, silver=C.SILVER)
	return s.render(ramps)


def build():
	assets = KINGDOMS
	vl = vanilla_layout()
	written = breed_armour()
	for asset in ASSETS:
		img = vl[asset]
		p1 = save_png(img, os.path.join(assets, "textures", "entity", "equipment", "horse_body", asset + ".png"))
		write_json(os.path.join(assets, "equipment", asset + ".json"), {"layers": {"horse_body": [{"texture": "jaymoskingdoms:" + asset}]}})
		ic = icon(asset)
		p2 = save_png(ic, os.path.join(assets, "textures", "item", asset + ".png"))
		write_json(os.path.join(assets, "models", "item", asset + ".json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + asset}})
		write_json(os.path.join(assets, "items", asset + ".json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + asset}})
		note(id=asset, group="E5 horse barding", kind="horse armour: equipment asset (horse_body 64x64) + per-build overlays for our horses + icon",
			files=[p1, f"equipment/{asset}.json", f"textures/item/{asset}.png", f"models/item/{asset}.json", f"items/{asset}.json"]
				+ [f"textures/entity/breed_horse/armor/jaymoskingdoms/{asset}/<build>.png (x{len(written[asset])}: " + ", ".join(b for b, _, _ in written[asset]) + ")"],
			colours=colours(ic))
	return vl, written

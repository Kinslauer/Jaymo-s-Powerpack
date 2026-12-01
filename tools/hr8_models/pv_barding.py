"""Preview sheet for the barding: each asset on a few of our builds from the front quarter and the back quarter, with the
icons and the vanilla-layout sheets."""
from __future__ import annotations

import glob
import os
import sys

from PIL import Image

from . import common as C
from .common import KINGDOMS, ROOT
from .m_barding import ASSETS, icon

sys.path.insert(0, os.path.join(ROOT, "kingdoms", "tools"))


def preview(out_path):
	import gen_horses as gh
	loaded = {b: gh.bbm.load(b) for b in ("destrier", "courser", "draft")}
	tiles = []
	for build, (horse, armour) in loaded.items():
		gh.hr.texture_size(horse)
		gh.hr.texture_size(armour, gh.hr.ARMOR_TEXTURE)
		coats = sorted(glob.glob(os.path.join(KINGDOMS, "textures", "entity", "breed_horse", build, "*.png")))
		coat = Image.open(coats[0]).convert("RGBA")
		for asset in ASSETS:
			img = Image.open(os.path.join(KINGDOMS, "textures", "entity", "breed_horse", "armor", "jaymoskingdoms", asset, build + ".png")).convert("RGBA")
			qs = gh.hp.quads(horse, coat, hidden=gh.ARMOURED_HIDDEN) + gh.hp.quads(horse + armour, img, hidden={p.name for p in horse})
			for yaw in (35.0, 150.0):
				tiles.append((f"{asset} on {build}", gh.hp.render(qs, yaw=yaw, px=5)))
	cw = max(t.width for _, t in tiles)
	ch = max(t.height for _, t in tiles)
	extra = []
	for asset in ASSETS:
		extra.append((asset + " icon", icon(asset).resize((16 * 8, 16 * 8), Image.NEAREST)))
		extra.append((asset + " horse_body", Image.open(os.path.join(KINGDOMS, "textures", "entity", "equipment", "horse_body", asset + ".png")).resize((64 * 3, 64 * 3), Image.NEAREST)))
	return C.sheet_grid(tiles + extra, out_path, 4, (max(cw, 192), max(ch, 192)))

"""The frost anchor as an item (held 3D model, on-the-back model, 16x16 inventory icon) and as a thrown entity with its chain."""
from __future__ import annotations

import os
import sys

from .anchor import add_anchor
from .common import (
	DULL_STEEL, ICE_CRYSTAL, ROOT, RUST, IndexedSheet, Rig, anim, p_chain, p_crystal, p_scrap, p_wraps, BARK, LR, S,
)

sys.path.insert(0, os.path.join(ROOT, "tools", "vanilla_style"))
from vstyle import MAT, paint  # noqa: E402

PALETTE = {"steel": DULL_STEEL, "rust": RUST, "ice": ICE_CRYSTAL, "cloth": BARK}
ITEM_G = 0.48
THROWN_G = 0.8

# 16x16 icon: digits are the iron ramp (0 darkest outline, 6 glint), r/s rust steps, I/J ice steps.
ICON = """
......0440......
......4..3......
......0330......
..r1.......1s...
.0444444444430..
.1333333333321..
..s....33....r..
.......32.......
.......32.......
..I....32....I..
..J....32....J..
..3....32....3..
..43...32...34..
...4300220034...
....444332444...
......1111......
"""


def icon():
	rows = ICON.strip("\n").split("\n")
	assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
	r = MAT["copper"]
	ice = MAT["diamond"]
	return paint(ICON, "iron", extra={"r": r[2], "s": r[1], "I": ice[4], "J": ice[3]})


def build_item():
	"""The held and back model: the anchor upright inside one block (ring top at y 16), a single bone."""
	sheet = IndexedSheet(64, 64)
	b = Rig("frost_anchor", sheet)
	b.bone("anchor", None, (0, 8, 0))
	add_anchor(b, "anchor", ITEM_G, off=(0, 14.4, 0))
	return b


def build_thrown():
	"""The thrown anchor, flying crown first along -z with its ring and a chain trailing behind (+z)."""
	sheet = IndexedSheet(96, 64)
	b = Rig("frost_anchor_thrown", sheet)
	b.bone("root", None, (0, 4, 0))
	ring_z = 12.0
	# the anchor's long axis lies along z: crown at the front. Its bone is turned a quarter over so local down is forward.
	b.bone("anchor", "root", (0, 4, ring_z), (90, 0, 0))
	add_anchor(b, "anchor", THROWN_G, off=(0, 4, ring_z))
	# the chain behind: three bones of links lying along +z
	link = 7.0
	prev = "root"
	for k in range(3):
		z0 = ring_z + 1.6 + link * k
		b.bone(f"chain_{k + 1}", prev, (0, 4, z0))
		b.box(f"chain_{k + 1}", "links", (-0.9, 3.1, z0), (0.9, 4.9, z0 + link), "steel", p_chain("steel"))
		prev = f"chain_{k + 1}"
	return b, thrown_anims()


def thrown_anims():
	name = "frost_anchor_thrown"
	a = []
	spin = lambda deg: {"anchor": (0, 0, deg)}  # noqa: E731
	# the anchor's own spin is about its long axis; keyframes here are ModelPart-way, anim() turns them over
	a.append(anim(name, "fly", 0.5, "loop", [
		(0.0, S(spin(0), {"chain_1": (0, 0, 0), "chain_2": (0, 6, 0), "chain_3": (0, -8, 0)})),
		(0.125, S(spin(90), {"chain_1": (2, 4, 0), "chain_2": (0, -6, 0), "chain_3": (0, 8, 0)})),
		(0.25, S(spin(180), {"chain_1": (0, 0, 0), "chain_2": (0, 6, 0), "chain_3": (0, -8, 0)})),
		(0.375, S(spin(270), {"chain_1": (-2, -4, 0), "chain_2": (0, -6, 0), "chain_3": (0, 8, 0)})),
		(0.5, S(spin(360), {"chain_1": (0, 0, 0), "chain_2": (0, 6, 0), "chain_3": (0, -8, 0)})),
	], interp="linear"))
	a.append(anim(name, "stuck", 1.2, "loop", [
		(0.0, {"anchor": (0, 0, 0), "chain_1": (6, 0, 0), "chain_2": (14, 0, 0), "chain_3": (22, 0, 0), "root@": (0, 0, 0)}),
		(0.1, {"anchor": (2, 0, 3), "chain_1": (5, 2, 0), "chain_2": (12, -3, 0), "chain_3": (20, 4, 0)}),
		(0.4, {"anchor": (-1, 0, -2), "chain_1": (6, -1, 0), "chain_2": (14, 2, 0), "chain_3": (22, -2, 0)}),
		(0.8, {"anchor": (0, 0, 1), "chain_1": (6, 0, 0), "chain_2": (14, 0, 0), "chain_3": (22, 0, 0)}),
	]))
	a.append(anim(name, "haul", 0.34, "loop", [
		(0.0, S(spin(0), {"chain_1": (0, 0, 0), "chain_2": (0, 0, 0), "chain_3": (0, 0, 0)})),
		(0.17, S(spin(-180), {"chain_1": (0, 2, 0), "chain_2": (0, -3, 0), "chain_3": (0, 3, 0)})),
		(0.34, S(spin(-360), {"chain_1": (0, 0, 0), "chain_2": (0, 0, 0), "chain_3": (0, 0, 0)})),
	], interp="linear"))
	return a

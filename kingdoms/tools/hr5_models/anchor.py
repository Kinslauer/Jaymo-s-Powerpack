"""The frost anchor's shape, drawn once and used three ways: on the giant's chain, as the thrown entity and as the item.

Local units: the ring's centre is the origin, the shank hangs down (-y) about 27 units, the stock crosses it near the top, the
flukes curve up from the crown. Rotations are only 22.5 or 45 degrees about one axis so the same cubes also work in a Java
item model."""
from __future__ import annotations

from .common import p_chain, p_crystal, p_scrap


def add_anchor(b, bone, g, off=(0.0, 0.0, 0.0), rime=True):
	"""Adds the anchor's cubes to `bone`, scaled by g and moved by off."""
	ox, oy, oz = off

	def P(x, y, z):
		return (round(ox + x * g, 4), round(oy + y * g, 4), round(oz + z * g, 4))

	def box(tag, frm, to, slot, detail, rotation=(0, 0, 0), origin=None, mirror_to=None):
		b.box(bone, tag, P(*frm), P(*to), slot, detail, rotation=rotation, origin=P(*origin) if origin else None)

	def both(tag, frm, to, slot, detail, rotation=(0, 0, 0), origin=None):
		"""The cube and its mirror across x = 0 (right/left flukes)."""
		box(tag + "_r", frm, to, slot, detail, rotation, origin)
		lrot = (rotation[0], -rotation[1], -rotation[2])
		b.box(bone, tag + "_l", P(-to[0], frm[1], frm[2]), P(-frm[0], to[1], to[2]), slot, detail, mirror=True, rotation=lrot,
			origin=P(-origin[0], origin[1], origin[2]) if origin else None)

	sc = p_scrap("steel", "rust")
	rs = p_scrap("rust", "steel")
	# ring
	box("ring_top", (-3, 1.2, -0.8), (3, 2.5, 0.8), "steel", sc)
	box("ring_bot", (-3, -2.5, -0.8), (3, -1.2, 0.8), "steel", sc)
	box("ring_l", (-3, -2.5, -0.8), (-1.7, 2.5, 0.8), "steel", sc)
	box("ring_r", (1.7, -2.5, -0.8), (3, 2.5, 0.8), "steel", sc)
	# shank, stock and its knobs
	box("shank", (-1.5, -27, -1.5), (1.5, -2.5, 1.5), "steel", sc)
	box("stock", (-9, -9.2, -1.3), (9, -6.8, 1.3), "steel", sc)
	both("knob", (9, -9.8, -1.8), (10.8, -6.2, 1.8), "rust", rs)
	box("collar", (-2.4, -10, -2.4), (2.4, -9.2, 2.4), "rust", rs)
	# crown and flukes
	box("crown", (-3.2, -30, -2), (3.2, -26, 2), "steel", sc)
	both("arm", (2.6, -30, -1.5), (10, -27.2, 1.5), "steel", sc, rotation=(0, 0, 22.5), origin=(2.6, -28.6, 0))
	both("fluke", (9.2, -27.6, -1.4), (12.2, -20, 1.4), "steel", sc, rotation=(0, 0, -22.5), origin=(10.7, -27.6, 0))
	both("tip", (10.6, -22, -2.2), (15.4, -16, 2.2), "rust", rs, rotation=(0, 0, -22.5), origin=(13, -22, 0))
	if rime:
		both("rime_a", (3.6, -6.6, -1.2), (6.2, -2.6, 1.2), "ice", p_crystal("ice"), rotation=(0, 0, -22.5), origin=(4.9, -6.6, 0))
		both("rime_b", (11.8, -21.6, -1.6), (14, -17.2, 1.6), "ice", p_crystal("ice"))
		box("rime_c", (-2.6, -14, 1.5), (2.6, -9.6, 3.4), "ice", p_crystal("ice"))
	return b


def add_chain(b, bone, length, thick, x=0.0, y0=0.0, z=0.0):
	"""One bone's run of chain: a column of links hanging from (x, y0, z) down `length` units."""
	h = thick / 2
	b.box(bone, "links", (x - h, y0 - length, z - h), (x + h, y0, z + h), "steel", p_chain("steel"))

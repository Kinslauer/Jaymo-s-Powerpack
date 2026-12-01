"""The cyclebow's 16x16 icon: a crossbow lying on the sprite's diagonal (stock bottom left, prod across the top right), with its
round brass-banded drum on the tiller, the string taut between the limb tips and a bolt-head showing in the drum's face."""
from __future__ import annotations

from . import common as C


def draw(slots):
	s = C.Spr(16)
	# tiller and butt, from bottom left to top right
	s.line("wood", 1.4, 14.2, 13.0, 3.2, 2.4)
	s.line("wood", 0.9, 14.9, 3.2, 12.6, 3.0)
	s.line("brass", 0.3, 15.4, 1.6, 14.1, 1.2)
	# the grip, leaning back under the tiller
	s.line("grip", 6.2, 11.6, 8.4, 14.6, 2.3)
	s.line("brass", 8.0, 14.4, 9.0, 15.6, 1.4)
	# the guard loop
	s.line("dsteel", 9.0, 10.4, 10.8, 12.0, 1.0)
	s.line("dsteel", 7.6, 11.4, 10.8, 12.0, 1.0)
	# the prod: two recurved limbs from a dark riser, tips swept back, with brass nocks
	s.line("dsteel", 12.4, 3.6, 13.8, 5.0, 2.2)
	s.line("limb", 12.2, 3.6, 10.4, 1.6, 1.7)
	s.line("limb", 10.6, 1.8, 8.2, 1.4, 1.5)
	s.line("limb", 13.8, 5.0, 15.0, 7.0, 1.7)
	s.line("limb", 14.8, 6.8, 15.2, 9.2, 1.5)
	s.px("brass", [(7, 1), (15, 10)])
	# the drum: a brass-banded round cylinder with three chambers, one bolt head showing
	s.disc("brass", 5.0, 6.2, 3.0)
	s.disc("dsteel", 5.0, 6.2, 2.3)
	s.put(4, 5, "steel", 5)
	s.put(6, 6, "steel", 4)
	s.put(4, 7, "bwood", 5)
	s.put(5, 6, "brass", 4)
	# the string, straight between the limb tips
	s.line("string", 7.6, 1.6, 15.6, 9.6, 0.7)
	return s.render(dict(C.ALL, **slots))


def draw_cartridge(slots):
	"""The cartridge's icon: a round dark steel clip seen from its face with three bolt heads in it, a brass hub and a leather pull
	tab at the top."""
	s = C.Spr(16)
	s.line("grip", 8.0, 0.8, 8.0, 3.4, 2.2)
	s.px("dsteel", [(7, 3), (8, 3)])
	s.disc("dsteel", 8.0, 9.0, 6.0)
	s.disc("steel", 8.0, 9.0, 5.1)
	s.disc("dsteel", 8.0, 9.0, 4.6)
	for x, y in ((8.0, 6.0), (5.4, 10.6), (10.6, 10.6)):
		s.disc("bwood", x, y, 1.9)
		s.disc("steel", x, y, 1.2)
		s.px("steel", [(int(x), int(y) - 1)])
	s.disc("brass", 8.0, 9.0, 1.0)
	return s.render(dict(C.ALL, **slots))

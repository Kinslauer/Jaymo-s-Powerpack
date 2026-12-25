"""The Sorcerer's element arts: a picture for each on the skill bar and a scroll for each, and the Hunter's four bar icons.

An art's icon shows what it does, in its element's colours. Its scroll is an open sheet between two rods capped in the element's colour,
with the art's sign inked on it; arts of a kind (the waves, the beams, the summoned spirits) share a sign, never within one element.

    python3 -m tools.rpg_art.spells
"""
from __future__ import annotations

import math

from . import kit, staves
from .kit import Pic, draw, ramp

WATER, FOAM = staves.ELEMENTS["water"][0], ramp("33507e", "5f84ad", "8fb2d0", "b9d2e4", "d8e8f1", "eff7fb", "ffffff")
EARTH, MOSS = staves.ELEMENTS["earth"]
AIR = ramp("4a6076", "748ca2", "9cb2c4", "c0d1dd", "dae6ee", "eff5f9", "ffffff")
FIRE, LIGHTNING, ICE, DAWN = (staves.ELEMENTS[e][0] for e in ("fire", "lightning", "ice", "restoration"))
DAWN = ramp("6e430a", "a86f16", "dea02c", "f8cc4e", "ffe588", "fff5c4", "ffffff")
DEATH, BLOOD = staves.ELEMENTS["death"][0], staves.ELEMENTS["blood"][0]
STORM = ramp("1d2036", "31375a", "4a527c", "68719c", "8d96ba", "b6bdd5", "dfe3f0")
SHADE = ramp("0c0a14", "1b1728", "2d2742", "443b60", "605483", "857aa8", "b7aed2")
WILD = ramp("35104e", "5c2184", "8a3ab8", "b45fe0", "d48df5", "ecbcff", "fdeeff")
LEAF, PINK = ramp("0f2e14", "1d5224", "2f7d35", "48a84a", "74cc67", "a8e890", "e4fcd0"), ramp("5a1038", "8c1f58", "c23c80", "ea68a4", "fb9ac4", "ffc8e0", "fff0f8")
STONE = "stone"
ASH = ramp("16110f", "2c2421", "453a35", "61534c", "806f66", "a19086", "c8bab0")


def tongue(p, x, base, tall, w, letters="2345", lean=0.0):
	"""A tongue of fire, its foot at `base`, in four shades from the rim in."""
	for i, ch in enumerate(letters):
		k = 1 - i * 0.24
		h, r = tall * k, w * k / 2
		p.poly(ch, [(x - r, base - h * 0.25), (x - r * 0.7, base - h * 0.55), (x + lean * k, base - h), (x + r * 0.8, base - h * 0.5), (x + r, base - h * 0.25), (x + r * 0.6, base), (x - r * 0.6, base)])
	return p


def ball(p, x, y, r, dark="2", mid="4", glint="6"):
	p.disc(dark, x, y, r).disc(mid, x - r * 0.15, y - r * 0.15, r * 0.72)
	return p.dots(glint, (int(x - r * 0.45), int(y - r * 0.45)))


def drop(p, x, y, r, dark="2", mid="4", glint="6"):
	p.poly(dark, [(x, y - r * 2.1), (x + r * 0.95, y), (x - r * 0.95, y)])
	return ball(p, x, y, r, dark, mid, glint)


def cloud(p, y, d, m, t):
	for ch, k in ((d, 0), (m, 0.8), (t, 1.7)):
		p.disc(ch, 4.6 - k * 0.2, y + 0.6 - k * 0.3, 3.4 - k).disc(ch, 8.6 - k * 0.3, y - 1.2 - k * 0.3, 4.2 - k).disc(ch, 12 - k * 0.3, y + 0.8 - k * 0.3, 3 - k)
	return p


def plus(p, x, y, ch, edge=None, r=1):
	for i in range(-r, r + 1):
		p.dots(ch, (x + i, y), (x, y + i))
	return p


def cone(p, rng):
	"""Yields points of a cone from the lower left, widening to the upper right."""
	for i, (t, s) in enumerate(rng):
		a = math.radians(45 + s)
		yield i, 1.5 + t * math.cos(a), 14.5 - t * math.sin(a), t


CURL = """
................
......555.......
....5555555.....
...55444455.....
..554433.455....
..54433...455...
.554332....45...
.544332.....5...
.544322....5....
.54332..........
5544322.....55..
5443322...555455
44433222.5544445
4433332223333344
3333322222223333
2222222222222222
"""


def curl(p, extra=lambda ch: ch):
	return p.stamp(0, 0, [[extra(c) for c in r] for r in kit.rows(CURL)])


# ---- water: 0-6 water, a-g foam -----------------------------------------------------------------------------------------------------------

def spring_burst():
	p = Pic(WATER, FOAM)
	p.disc("1", 8, 13, 6.5, 2.4).disc("3", 8, 12.8, 5.2, 1.5).disc("d", 8, 12.6, 2.6, 0.9)
	for s in (-1, 1):
		p.path("2", [(8, 12), (8 + 2.6 * s, 6.4), (8 + 5.4 * s, 5.6), (8 + 6.4 * s, 9)], 2, 1.2).path("4", [(8, 12), (8 + 2.6 * s, 6.4), (8 + 5.2 * s, 5.4)], 1.1, 0.8)
	p.line("2", 8, 12, 8, 2, 3.6, 2).line("4", 7.7, 12, 7.7, 2.2, 2, 1).line("f", 7.4, 10, 7.4, 3, 0.8)
	return p.dots("f", (2, 6), (13, 6), (7, 1), (4, 3), (11, 3)).outline()


def water_orbs():
	p = Pic(WATER, FOAM)
	for x, y, r in ((8, 3.6, 2.8), (3.6, 8, 2.8), (12.4, 8, 2.8), (8, 12.4, 2.8)):
		ball(p, x, y, r)
	return p.outline().dots("c", (3, 3), (12, 3), (3, 12), (12, 12))


def water_whip():
	p = Pic(WATER, FOAM)
	pts = [(2, 14), (5, 13.4), (7.6, 11), (7, 8), (4.6, 6), (5.4, 3), (9, 2), (12.6, 3.6), (13.4, 7), (11.4, 8.6)]
	p.path("2", pts, 3.4, 1.4).path("4", pts, 2, 0.8).path("5", [(x - 0.4, y - 0.4) for x, y in pts[2:8]], 0.9)
	return p.dots("f", (10, 10), (13, 10), (9, 6), (14, 2)).outline(only="2345")


def bubble_spray():
	p = Pic(WATER, FOAM)
	for x, y, r in ((2, 14, 1.2), (5, 11.4, 1.7), (3.8, 6.6, 2), (10.4, 11.8, 2.3), (10.8, 4.6, 3.7)):
		p.disc("1", x, y, r + 0.4).disc("4", x, y, r - 0.5)
		if r > 2:
			p.disc("3", x + 0.5, y + 0.5, r - 1.3)
		p.dots("g", (int(x - r * 0.45), int(y - r * 0.45)))
	return p.dots("f", (9, 2), (8, 3), (9, 3)).dots("4", (14, 9), (7, 1), (6, 14), (1, 3))


def bubble_ward():
	p = Pic(WATER, FOAM)
	p.ring("1", 8, 8, 7.2, 1.2).ring("4", 8, 8, 6.6, 1.1).ring("g", 8, 8, 6.4, 1, 195, 255).ring("2", 8, 8, 6.6, 1.1, 20, 75)
	p.poly("a", [(4, 4.4), (12, 4.4), (12, 8.5), (8, 13), (4, 8.5)]).poly("d", [(5, 5.2), (11, 5.2), (11, 8.2), (8, 11.6), (5, 8.2)])
	return p.poly("f", [(5, 5.2), (8, 5.2), (8, 11.4), (5, 8.2)])


def pressure_jet():
	p = Pic(WATER, FOAM)
	p.line("1", 1, 15, 11, 5, 5, 4.4).line("3", 1, 15, 11, 5, 3.4, 3).line("5", 0.6, 14.4, 10.6, 4.4, 1.3).line("f", 3, 12, 9, 6, 0.6)
	for x0, y0, x1, y1 in ((11, 5, 9.4, 1), (11, 5, 15, 6.8), (11, 5, 13, 1.4), (11, 5, 14.8, 3.2)):
		p.line("f", x0, y0, x1, y1, 2, 0.9)
	return p.disc("g", 11, 5, 1.5).dots("e", (7, 2), (14, 9), (15, 0)).outline(only="1345")


def rain_cloud():
	p = cloud(Pic(WATER, STORM), 5, "b", "d", "f")
	for x, y in ((4, 11), (8, 10), (12, 11), (6, 14), (10, 14)):
		p.line("3", x + 0.9, y - 0.6, x + 0.1, y + 1, 1.2).dots("5", (x, y))
	return p.outline("a", only="bdf")


def tidal_wave():
	p = curl(Pic(WATER, FOAM), lambda c: {"5": "f"}.get(c, c))
	return p.dots("f", (13, 2), (12, 4), (15, 5), (14, 8)).dots("e", (9, 8)).outline(only="f432")


def water_torrent():
	p = Pic(WATER, FOAM)
	a, b = [(1, 4), (5, 2.4), (10, 3), (13.4, 5.6), (12, 8.4), (8, 8.8)], [(8, 8.8), (4, 9.6), (2.6, 12), (6, 14), (11, 13.8), (15, 12)]
	p.path("1", a, 2, 4.4).path("3", a, 1.2, 3).path("5", [(x, y - 0.8) for x, y in a], 0.8, 1)
	p.path("1", b, 4.4, 5).path("3", b, 3, 3.6).path("5", [(x, y - 0.9) for x, y in b], 1, 1.2)
	return p.dots("f", (14, 9), (15, 10), (13, 10), (15, 13), (1, 7), (0, 2)).outline(only="135")


def focus_heal():
	p = Pic(WATER, FOAM)
	drop(p, 8, 9.6, 5.2, "2", "4", "6").dots("6", (5, 7), (5, 8), (6, 6))
	p.fill("f", lambda x, y: abs(x - 8) < 1.1 and abs(y - 10) < 3.1 or abs(y - 10) < 1.1 and abs(x - 8) < 3.1)
	return p.outline().dots("f", (2, 3), (13, 4), (1, 4), (3, 4), (2, 5))


def healing_cloud():
	p = cloud(Pic(WATER, FOAM), 6, "c", "e", "g")
	for x, y in ((4, 12), (11, 11)):
		plus(p, x, y, "4")
	return plus(p, 8, 14, "5").outline("a", only="ceg").dots("4", (13, 14), (1, 14))


def tide_pearl():
	p = Pic(WATER, FOAM)
	p.ring("1", 8, 8, 6.8, 2.4, 100, 350).ring("3", 8, 8, 6.8, 1.4, 105, 345).ring("5", 8, 8, 7, 0.8, 160, 280)
	p.disc("b", 8.4, 8.4, 3.9).disc("d", 8.2, 8.2, 3.2).disc("f", 7.6, 7.6, 2)
	return p.dots("g", (6, 6), (7, 6), (6, 7)).dots("f", (13, 12), (11, 14), (14, 10)).outline("0", only="135")


# ---- earth: 0-6 earth, a-g moss or stone, h-n magma ---------------------------------------------------------------------------------------

def spike(p, x, base, tall, w, letters="135"):
	"""A tapering spike, a texel wide at its tip: lit down its left side, dark down its right."""
	d, m, t = letters
	for i in range(int(tall)):
		half = max(0.5, w / 2 * (i + 0.6) / tall)
		x0, x1 = int(round(x - half)), int(round(x + half))
		x1 = max(x1, x0 + 1)
		for xx in range(x0, x1):
			p.dots(t if xx == x0 and x1 - x0 > 1 or i == 0 else d if xx >= x + half * 0.25 and x1 - x0 > 1 else m, (xx, int(base - tall) + i))
	return p


def stone_skin():
	p = Pic(EARTH, STONE)
	p.disc("b", 8, 4.4, 3.6).disc("d", 8, 4.4, 3).disc("f", 7, 3.6, 1.5)
	p.poly("b", [(1.5, 15.6), (2, 10.5), (5, 8.2), (11, 8.2), (14, 10.5), (14.5, 15.6)]).poly("d", [(2.4, 15), (3, 11), (5.4, 9), (10.6, 9), (13, 11), (13.6, 15)])
	p.poly("e", [(3, 13), (3.6, 11.2), (5.6, 9.4), (8, 9.4), (7, 12)])
	return p.dots("b", (9, 3), (9, 4), (10, 5), (8, 10), (9, 11), (8, 12), (9, 13), (11, 11), (4, 13), (5, 14), (7, 8), (8, 8)).outline("a")


def shatter_stone():
	p = Pic(EARTH, STONE)
	for a, r0, r1, w in ((-90, 3, 7.6, 3), (-35, 3, 7.8, 3.2), (20, 3, 7.4, 2.8), (80, 3, 7.4, 3), (140, 3, 7.8, 3.2), (200, 3, 7.6, 2.8)):
		c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
		tri = [(8 + r1 * c, 8 + r1 * s), (8 + r0 * c - w / 2 * s, 8 + r0 * s + w / 2 * c), (8 + r0 * c + w / 2 * s, 8 + r0 * s - w / 2 * c)]
		p.poly("d", tri).line("f", 8 + r0 * c + w / 3 * s, 8 + r0 * s - w / 3 * c, 8 + r1 * c, 8 + r1 * s, 0.9)
	p.outline("a").disc("1", 8, 8, 2.6).disc("4", 7.8, 7.8, 1.8)
	return p.dots("6", (7, 7)).dots("5", (3, 2), (13, 13), (1, 9), (12, 1))


def stone_spike():
	p = Pic(EARTH, STONE)
	spike(p, 8, 13, 12.4, 6.4, "bdf")
	p.outline("a").disc("1", 8, 13.4, 7, 2).disc("3", 8, 13, 6, 1.3)
	return spike(p, 8, 13.4, 3, 6, "bde").dots("5", (3, 12), (12, 13)).dots("4", (3, 9), (13, 8), (2, 7), (12, 5))


def big_spike():
	p = Pic(EARTH, STONE)
	spike(p, 3.4, 15, 6, 4, "bde")
	spike(p, 12.8, 15, 7, 4, "bde")
	spike(p, 8, 15, 14.6, 7.4, "bdf")
	return p.outline("a").dots("4", (2, 4), (13, 4), (2, 5), (13, 5), (1, 6), (14, 6), (3, 6), (12, 6)).dots("3", (2, 7), (13, 7))


def earth_spike_line():
	p = Pic(EARTH, STONE)
	for x, tall, w in ((12.6, 12.8, 5), (7.6, 8.8, 4.4), (3.2, 5, 4)):
		spike(p, x, 14, tall, w, "bdf")
	p.outline("a")
	return p.fill("2", lambda x, y: y > 14).fill("4", lambda x, y: 14 <= y < 15 and int(x) % 3).dots("5", (5, 7), (1, 8), (9, 4))


def stone_ring():
	p = Pic(EARTH, MOSS)
	stone = [".00.", "0540", "0430", "0430", "0320", "0210"]
	for x, y in ((6, 1), (2, 2), (10, 2), (0, 5), (12, 5)):
		p.stamp(x, y, stone)
	p.disc("1", 8, 11.4, 4.4, 1.9).disc("2", 8, 11.2, 3.4, 1.2)
	for x, y in ((2, 9), (10, 9), (6, 10)):
		p.stamp(x, y, stone)
	return p.dots("e", (7, 1), (3, 9), (12, 2)).dots("c", (8, 1), (4, 9))


def earthquake():
	p = Pic(EARTH, STONE, FIRE)
	for x0, y0, dy in ((0, 7, 1), (8, 5, -1)):
		for x in range(x0, x0 + 8):
			top = y0 + (dy * (x - x0)) // 4
			for y in range(top, 16):
				p.dots("5" if y == top else "4" if y == top + 1 and x % 3 else "3" if y < 12 else "2", (x, y))
	crack = [(8, 4), (6.6, 7), (8.8, 9.6), (7, 12.4), (8.4, 16)]
	p.path("0", crack, 3.4, 1.8).path("j", crack, 1.7, 0.9).path("l", crack, 0.6)
	p.path("0", [(6.8, 8), (3.6, 10), (1, 9.6)], 1.2, 0.8).path("0", [(8.8, 10), (12, 11.4), (15.4, 10)], 1.2, 0.8)
	p.outline("0", only="543")
	for x, y in ((2, 2), (6, 0), (11, 0)):
		p.stamp(x, y, [".00.", "0540", "0320", ".00."])
	return p


def earth_golem():
	p = Pic(EARTH, MOSS, FIRE)
	return p.stamp(0, 0, kit.rows("""
................
....0eee0e0.....
...0edededd0....
...05e4443de0...
...0544433320...
...00m00m0020...
...0544333220...
.00.043333200...
0ed00000000ede0.
0ed5e44443dedd0.
05430544333043d0
0443044433304320
0433054333203320
0432044322203210
0220000000000210
.00..0320320.00.
"""))


def bulwark():
	p = Pic(EARTH, MOSS, DAWN)
	p.disc("0", 8, 14.6, 7.9, 11).disc("2", 8, 14.6, 7.1, 10.2).disc("3", 7.4, 14, 6.2, 9).disc("4", 6, 12.6, 4, 6.6).disc("5", 5.4, 10, 2, 2.6)
	inside = lambda x, y: ((x + 0.5 - 8) / 7.1) ** 2 + ((y + 0.5 - 14.6) / 10.2) ** 2 < 1
	for y in range(16):
		for x in range(16):
			if inside(x, y) and (y in (7, 10, 13) or (x + (2 if y // 3 % 2 else 0)) % 5 == 3):
				p.dots("1", (x, y))
	p.dots("d", (5, 5), (6, 4), (7, 4)).dots("e", (6, 5), (8, 4))
	for x, y in ((13, 3), (2, 4)):
		plus(p, x, y, "k").dots("n", (x, y))
	return p.dots("k", (15, 1), (11, 1), (0, 2))


def pebble_barrage():
	p = Pic(EARTH, STONE)
	for x, y, r in ((12.2, 3.8, 2.6), (5.8, 5.6, 1.9), (11.6, 11, 2.2), (4.6, 12, 1.8)):
		p.line("4", x - r - 3.6, y + r + 2.2, x - 1, y + 1, 0.8, 0.9).line("5", x - r - 1.6, y + r + 2, x, y + 1, 0.8, 0.9)
		p.disc("a", x, y, r + 0.7).disc("d", x, y, r).disc("e", x - r * 0.2, y - r * 0.2, r * 0.75).dots("g", (int(x - r * 0.5), int(y - r * 0.5)))
	return p


def earth_magma_surge():
	p = Pic(EARTH, STONE, FIRE)
	p.disc("0", 8, 11.6, 7.9, 4.2).disc("2", 8, 11.4, 7.1, 3.4).disc("i", 8, 11.4, 6, 2.6).disc("k", 8, 11.2, 5.4, 2).disc("1", 8, 11.4, 3.4, 1.1).disc("3", 8, 11.6, 2.6, 0.7)
	for x, y, r in ((3.4, 5, 1.6), (8, 2.8, 2), (12.8, 5.4, 1.5)):
		p.line("i", x, y, x, 9.4, r * 1.6, r).line("k", x, y, x, 8.6, r * 0.9, 0.6)
		p.disc("0", x, y, r + 0.6).disc("3", x, y, r - 0.1).dots("5", (int(x - 0.7), int(y - 0.7)))
	return p.dots("l", (5, 7), (11, 8), (1, 7), (14, 9), (5, 10), (10, 12))


# ---- air -------------------------------------------------------------------------------------------------------------------------------------

def gust(p, pts, w=2.2, a="1", b="4", c="6"):
	return p.path(a, pts, w + 0.9, w * 0.6 + 0.6).path(b, pts, w - 0.2, w * 0.5).path(c, [(x - 0.3, y - 0.4) for x, y in pts], 0.7)


def updraft():
	p = Pic(AIR)
	for x, y0, y1, s in ((3.4, 14.6, 6, -1), (12.6, 14.6, 6, 1)):
		gust(p, [(x + s, y0), (x - s * 0.8, 11), (x + s * 0.8, 8), (x, y1)], 1.6)
	gust(p, [(8, 15), (8, 5)], 2.6)
	p.poly("1", [(8, 0), (13, 6.4), (3, 6.4)]).poly("4", [(8, 1.6), (11.4, 5.6), (4.6, 5.6)]).poly("6", [(8, 1.8), (8, 5.6), (4.8, 5.6)])
	return p.dots("5", (1, 4), (14, 4), (1, 5), (14, 5))


def air_blades():
	p = Pic(AIR)
	for cx, r in ((-0.6, 4.6), (2.8, 6), (6.6, 7.6)):
		q = Pic(AIR)
		q.fill("4", lambda x, y, cx=cx, r=r: math.hypot(x - cx, y - 8) < r and math.hypot(x - cx + 2.2, y - 8) > r)
		for x, y in list(q.g):
			if (x + 1, y) not in q.g:
				q.g[(x, y)] = "6"
		q.outline("1")
		p.g.update(q.g)
	return p.dots("5", (0, 4), (1, 13), (4, 2), (5, 15))


def twister():
	p = Pic(AIR)
	for i, (y, w, x) in enumerate(((2.4, 6.6, 8), (5.2, 5.2, 8.6), (7.8, 3.9, 7.8), (10.2, 2.7, 8.4), (12.4, 1.7, 7.8), (14.2, 0.9, 8.2))):
		p.disc("1", x, y, w + 0.6, 1.7).disc("4", x, y - 0.1, w, 1.1).disc("6", x - w * 0.25, y - 0.4, w * 0.6, 0.6)
	return p.dots("4", (1, 8), (14, 9), (3, 11), (12, 12), (13, 5)).outline("0")


def cyclone():
	p = Pic(AIR)
	for a0, ch, w in ((0, "1", 3.4), (180, "1", 3.4), (0, "4", 2.1), (180, "4", 2.1), (0, "6", 0.9), (180, "6", 0.9)):
		pts = []
		for i in range(15):
			a, r = math.radians(a0 + i * 22), 1.2 + i * 0.46
			pts.append((8 + r * math.cos(a), 8 + r * math.sin(a)))
		p.path(ch, pts, w, w * 0.7)
	return p.disc("0", 8, 8, 1.3)


def guiding_winds():
	p = Pic(AIR, "wood", "steel")
	p.line("a", 2, 14, 12, 4, 2.2).line("d", 2, 14, 12, 4, 1.1)
	p.poly("h", [(15.6, 0.4), (14.4, 6.4), (9.6, 1.6)]).poly("l", [(14.8, 1.2), (13.6, 4.8), (11.2, 2.4)])
	p.dots("5", (1, 11), (2, 12), (4, 14), (3, 13), (1, 12), (3, 15)).dots("3", (0, 11), (4, 15))
	return gust(p, [(1.4, 7), (4.4, 4), (8, 5.6), (8.4, 9.4), (11.4, 11.6), (14.6, 9.4)], 1.7)


def harrying_gale():
	p = Pic(AIR)
	gust(p, [(1, 5), (9, 5), (11.6, 3.6), (10.4, 1.4), (8.4, 2.2)], 1.7)
	gust(p, [(0.6, 8.6), (12, 8.6), (14.6, 7), (13.8, 4.8)], 1.7)
	gust(p, [(2, 12), (8.6, 12), (11, 13.2), (10, 15), (8, 14.4)], 1.7)
	return p.dots("4", (1, 14), (3, 15), (13, 12), (15, 11), (2, 2))


# ---- fire: 0-6 fire, a-g ash ------------------------------------------------------------------------------------------------------------------

def fire_wave():
	p = Pic(FIRE, ASH)
	tongue(p, 12.4, 14, 12.6, 6, lean=-1.6)
	tongue(p, 7.4, 14, 9.6, 5.6, lean=-1.4)
	tongue(p, 3, 14, 6.4, 4.6, lean=-1)
	p.fill("2", lambda x, y: 13.4 < y < 15 and 1 < x < 15).dots("4", (2, 13), (3, 13), (7, 13), (8, 13), (12, 13), (13, 13))
	return p.outline().dots("4", (1, 5), (5, 2), (8, 1))


def flame_breath():
	p = Pic(FIRE, ASH)
	for ch, k in (("1", 1), ("2", 0.86), ("4", 0.62), ("5", 0.42)):
		p.poly(ch, [(1, 15), (1 + 5 * k, 14 - 9.4 * k), (1 + 6.6 * k, 15 - 13.6 * k), (1 + 9 * k, 15 - 10.6 * k), (1 + 13 * k, 15 - 14 * k), (1 + 12.6 * k, 15 - 9.4 * k), (1 + 14.6 * k, 15 - 7 * k), (1 + 10.4 * k, 15 - 5.6 * k), (1 + 9 * k, 15 - 3 * k)])
	return p.dots("6", (2, 13), (3, 12), (3, 13)).outline().dots("4", (3, 3), (14, 12), (10, 0))


def ember_field():
	p = Pic(FIRE, ASH)
	p.disc("a", 8, 12, 7.8, 3.6).disc("c", 8, 11.8, 7, 2.9)
	p.path("3", [(2, 12), (5, 11), (7, 13), (10, 11.6), (13.6, 12.6)], 1).path("3", [(7, 13), (8, 14.6)], 1).dots("5", (5, 11), (10, 11), (7, 12))
	for x, base, t, w in ((4, 11, 6, 3.2), (11.6, 11.4, 7.6, 3.8), (8, 13, 5, 3)):
		tongue(p, x, base, t, w)
	return p.outline("1", only="2345").dots("4", (7, 3), (2, 2), (9, 1), (14, 4))


def fire_spirit():
	p = Pic(FIRE)
	tongue(p, 8, 15, 14.6, 11, "1234")
	p.poly("2", [(3.4, 9), (2, 3.6), (6, 7)]).poly("2", [(12.6, 9), (14.4, 4.4), (10, 7)]).outline()
	return p.stamp(4, 8, ["00..00", "060060", ".0..0."][:2]).dots("0", (6, 12), (7, 13), (8, 13), (9, 12)).dots("6", (5, 9), (9, 9), (7, 12), (8, 12))


def rain_of_fire():
	p = Pic(FIRE, ASH)
	for x, y, r in ((4, 11.6, 2.5), (11.6, 12, 2.1), (9.4, 6.4, 1.7)):
		p.line("1", x, y, x + 4.6, y - 7.6, r * 2 + 0.9, 0.8).line("3", x, y, x + 3.8, y - 6.2, r * 1.6, 0.6).line("5", x, y, x + 2.2, y - 3.6, r, 0.5)
		p.disc("0", x, y, r + 0.5).disc("b", x, y, r - 0.1).disc("4", x - 0.4, y - 0.4, r * 0.5)
	return p.dots("4", (2, 4), (4, 2), (1, 7), (14, 9))


def magma_surge():
	p = Pic(FIRE, ASH)
	p.disc("a", 8, 12.4, 7.8, 3.4).disc("b", 8, 12, 7, 2.7).disc("1", 8, 11.8, 5, 1.8).disc("4", 8, 11.6, 4, 1.2)
	for s in (-1, 1):
		p.path("1", [(8, 11), (8 + 3 * s, 4.6), (8 + 6 * s, 4.8), (8 + 6.8 * s, 8)], 2.4, 1.4).path("3", [(8, 11), (8 + 3 * s, 4.8), (8 + 5.8 * s, 5), (8 + 6.6 * s, 7.6)], 1.2, 0.9)
	p.line("1", 8, 11, 8, 1.6, 4.4, 2.6).line("3", 8, 11, 8, 2, 3, 1.4).line("5", 7.7, 11, 7.7, 2.6, 1.4, 0.8)
	return p.dots("5", (7, 0), (4, 2), (12, 2), (2, 9), (13, 9)).dots("d", (4, 13), (10, 14), (12, 12))


# ---- ice ---------------------------------------------------------------------------------------------------------------------------------------

def flake(p, x, y, r, a="5", b="3"):
	for i in range(3):
		t = math.radians(90 + 60 * i)
		p.line(a, x - r * math.cos(t), y - r * math.sin(t), x + r * math.cos(t), y + r * math.sin(t), 0.9)
	return p.dots("6", (int(x), int(y)))


def frost_wave():
	p = Pic(ICE)
	for x, y, t, w, l in ((3, 12, 9, 3.4, -1), (6.4, 9, 8.4, 3.4, 0.6), (10, 7.6, 7, 3, 2.6), (12.4, 9.4, 5.4, 2.6, 3)):
		p.poly("3", [(x - w / 2, y), (x + l, y - t), (x + w / 2, y)]).poly("5", [(x - w / 2, y), (x + l, y - t), (x - w * 0.1, y)])
	p.poly("2", [(0, 15.4), (1, 11), (5, 8), (10, 7), (14, 8.4), (11, 9.6), (10, 12), (12, 13.4), (16, 13), (16, 15.4)])
	p.poly("4", [(1, 14), (2, 11.6), (5.4, 9), (10, 7.8), (8, 10), (7.4, 13)])
	return p.outline().dots("6", (13, 2), (15, 6), (1, 2), (3, 10), (5, 9), (12, 12), (14, 11))


def rime_breath():
	p = Pic(ICE)
	for ch, k in (("1", 1), ("3", 0.86), ("5", 0.6)):
		p.poly(ch, [(1, 15), (1 + 5.4 * k, 15 - 13.4 * k), (1 + 9 * k, 15 - 11.6 * k), (1 + 12.4 * k, 15 - 12.4 * k), (1 + 11.8 * k, 15 - 8.6 * k), (1 + 13.6 * k, 15 - 5 * k)])
	p.outline()
	flake(p, 12.5, 3.5, 3)
	return flake(p, 6.5, 6.5, 2).dots("6", (10, 9), (3, 12), (14, 9))


def ice_field():
	p = Pic(ICE)
	p.disc("0", 8, 12, 7.9, 3.8).disc("3", 8, 11.8, 7.1, 3).disc("5", 6.4, 11, 4, 1.4)
	p.path("1", [(3, 13), (7, 12), (9, 13.6), (13, 12)], 0.8).path("1", [(7, 12), (8.6, 10)], 0.8)
	for x, base, t, w in ((4.4, 12, 7, 2.6), (11.6, 12, 10, 3), (8, 14, 6, 2.6)):
		q = spike(Pic(ICE), x, base, t, w + 0.6, "246").outline()
		p.g.update(q.g)
	return p.dots("6", (1, 5), (7, 3), (14, 6))


HOODED = """
................
.....000000.....
....05444330....
...0544333320...
..054300003320..
..05306006033...
..0430000003320.
..05330000332210
.054433333332210
.043344332322110
.04.043332210210
..0.0443322100..
....033.32210...
....02..0220....
.....0...01.....
................
"""


def frost_wraith():
	p = Pic(ICE).stamp(0, 0, [r[:16] for r in kit.rows(HOODED)])
	return p.dots("6", (2, 2), (13, 3), (1, 13), (4, 0), (12, 13)).dots("5", (3, 2), (13, 4), (2, 13))


# ---- lightning: 0-6 the spark, a-g storm ------------------------------------------------------------------------------------------------------

def bolt(p, pts, w=2, core="6", mid="4", rim="2"):
	return p.path(rim, pts, w + 0.9, w * 0.6 + 0.6).path(mid, pts, w, w * 0.6).path(core, pts, w * 0.45, 0.5)


def thunder_roll():
	p = cloud(Pic(LIGHTNING, STORM), 5, "b", "c", "e").outline("a", only="bce")
	p.poly("0", [(6.4, 7), (11.6, 7), (9.6, 10), (12, 10), (5.4, 16), (7.2, 11.6), (4.6, 11.6)])
	p.poly("4", [(7.2, 7.6), (10, 7.6), (8, 10.8), (10, 10.8), (7, 13.6), (8.2, 11), (5.8, 11)]).dots("6", (7, 8), (7, 9), (6, 10))
	p.ring("3", 8, 14.4, 5.6, 1, 140, 215).ring("3", 8, 14.4, 5.6, 1, 325, 400)
	return p


def arc_beam():
	p = Pic(LIGHTNING, STORM)
	p.disc("a", 3, 13, 2.8).disc("c", 3, 13, 2)
	bolt(p, [(3, 13), (6, 11.4), (6.4, 8.4), (9.6, 8), (10, 4.8), (13, 3)], 2.2)
	p.disc("2", 13, 3, 2.6).disc("5", 13, 3, 1.8).disc("6", 12.8, 2.8, 1)
	for a, b in (((6.4, 8.4), (3, 6)), ((9.6, 8), (12.6, 10.6)), ((13, 3), (9, 0.6)), ((13, 3), (15.6, 7))):
		p.line("3", *a, *b, 1.2, 0.8)
	return p.disc("6", 3, 13, 1)


def chain_storm():
	p = cloud(Pic(LIGHTNING, STORM), 3.6, "b", "c", "e").outline("a", only="bce")
	bolt(p, [(5, 6.4), (3.4, 9), (5, 10), (3, 13)], 1.4)
	bolt(p, [(3, 13), (6, 11.6), (8, 13.4), (10.4, 10.6)], 1.2)
	bolt(p, [(10.4, 10.6), (12, 12), (13.4, 14)], 1.2)
	for x, y in ((3, 13), (10.4, 10.6), (13.4, 14)):
		p.disc("2", x, y, 1.7).disc("6", x, y, 1)
	return p


def storm_hawk():
	p = Pic(LIGHTNING, STORM)
	return p.stamp(0, 0, kit.rows("""
................
00............00
0600........0040
.0550..00..0430.
.06550055004330.
..065505600430..
..0465555444330.
...0445543330...
....04544320....
.....054430.....
.....045320.....
....0444330.....
....0540430.....
...054..0430....
...00....000....
................
""")).dots("0", (7, 5)).dots("e", (3, 1), (12, 11), (2, 10), (13, 8)).dots("c", (3, 2), (13, 11), (2, 11))


def lightning_burst():
	p = Pic(LIGHTNING, STORM)
	for a in range(0, 360, 60):
		r = [math.radians(a + d) for d in (-70, -88, -74, -90)]
		bolt(p, [(8 + q * math.cos(t), 8 + q * math.sin(t)) for q, t in zip((1.5, 4, 5, 8), r)], 1.5)
	p.disc("2", 8, 8, 3.2).disc("4", 8, 8, 2.5).disc("6", 7.8, 7.8, 1.6)
	return p.outline("a", only="2")


def lightning_sweep():
	p = Pic(LIGHTNING, STORM)
	p.ring("a", 4, 14, 11, 4.4, 270, 360).ring("2", 4, 14, 11, 3, 272, 358).ring("4", 4, 14, 11, 1.7, 274, 356).ring("6", 4, 14, 11.2, 0.8, 280, 345)
	for a in (285, 318, 350):
		c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
		p.line("5", 4 + 8 * c, 14 + 8 * s, 4 + 4 * c, 14 + 4 * s, 1.1, 0.7)
	return p.disc("a", 3, 14, 1.8).disc("d", 3, 14, 1.1)


def electroshock():
	p = Pic(LIGHTNING, STORM)
	pts = [(8 + (6.6 if i % 2 else 4.8) * math.cos(math.radians(i * 22.5)), 8 + (6.6 if i % 2 else 4.8) * math.sin(math.radians(i * 22.5))) for i in range(17)]
	p.path("a", pts, 3.2).path("3", pts, 1.9).path("6", pts, 0.7)
	p.disc("a", 8, 8, 2.4).disc("c", 8, 8, 1.7)
	return p.dots("6", (7, 7)).dots("e", (8, 7), (7, 8))


# ---- restoration ------------------------------------------------------------------------------------------------------------------------------

def dawn_wave():
	p = Pic(DAWN)
	for a in (180, 210, 240, 270, 300, 330, 360):
		c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
		p.line("2", 8 + 5 * c, 11 + 5 * s, 8 + 8.4 * c, 11 + 9.4 * s, 1.7, 0.9)
	p.disc("1", 8, 11, 5.2).disc("3", 8, 11, 4.4).disc("5", 7.6, 10.6, 3).disc("6", 7.2, 10.2, 1.6)
	p.fill("1", lambda x, y: y > 11)
	return p.fill("4", lambda x, y: 11 < y < 12.2).fill("3", lambda x, y: 12.9 < y < 14 and 2 < x < 14).fill("2", lambda x, y: 14.8 < y < 16 and 4 < x < 12).outline("0", only="2345")


def dawn_ray():
	p = Pic(DAWN)
	for a, w in ((16, 1.6), (45, 2.4), (74, 1.6)):
		c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
		n = 15 if a == 45 else 14
		p.line("1", 2 + 4 * c, 2 + 4 * s, 2 + n * c, 2 + n * s, w + 0.8, w * 2 + 1.2).line("3", 2 + 4 * c, 2 + 4 * s, 2 + n * c, 2 + n * s, w - 0.3, w * 2).line("5", 2 + 4 * c, 2 + 4 * s, 2 + n * c, 2 + n * s, 0.7, w)
	p.disc("0", 2.6, 2.6, 5).disc("2", 2.6, 2.6, 4.2).disc("4", 2.4, 2.4, 3.4).disc("6", 2, 2, 2)
	return p


def mending_rain():
	p = cloud(Pic(DAWN), 4.8, "2", "4", "6").outline("0")
	for x, y in ((3, 11), (7, 10), (11, 11), (5, 14), (13, 14)):
		p.dots("4", (x, y)).dots("2", (x, y + 1)).dots("5", (x, y - 1))
	return plus(p, 9, 14, "3").dots("6", (9, 14))


def dawn_wisp():
	p = Pic(DAWN)
	tongue(p, 8, 15, 14.4, 11, "1", lean=3).disc("1", 8, 10, 5)
	tongue(p, 7.8, 14.2, 11.6, 8, "3", lean=2.4).disc("3", 7.8, 10, 4.1).disc("5", 7.4, 9.8, 3.2).outline()
	return p.dots("0", (5, 9), (5, 10), (9, 9), (9, 10), (7, 12)).dots("6", (5, 7), (6, 7), (4, 8)).dots("4", (2, 3), (13, 4), (1, 13), (14, 12), (4, 1), (2, 5))


# ---- death: 0-6 witch-light, a-g shade, h-n bone ------------------------------------------------------------------------------------------------
SKULL = ["..hhhhhh..", ".hmnmmllh.", "hmnmmmllkh", "hmmmmmllkh", "hmaamlaakh", "hma4alaa4h", "hlaamlaajh", ".hmmaalkh.", "..hlklkh..", "..hkhkhh.."]


def dread_wave():
	p = Pic(DEATH, SHADE, "bone")
	for y, x0, x1 in ((3, 0, 8), (6.4, 0, 6), (9.8, 0, 6), (13, 0, 9)):
		p.line("b", x0, y + 0.6, x1, y, 1, 3.4).line("d", x0 + 1, y + 0.4, x1, y, 0.6, 1.8)
	return p.stamp(5, 3, SKULL).dots("3", (1, 1), (3, 14), (2, 8)).dots("5", (4, 1), (1, 11))


def soul_siphon():
	p = Pic(DEATH, SHADE)
	pts = [(13, 3), (9, 2.4), (6, 4.4), (7.4, 7.4), (10.4, 9), (9.4, 12), (5.4, 13), (2.4, 13.6)]
	p.path("1", pts, 2.6, 2).path("3", pts, 1.5, 1.1).path("5", pts, 0.6)
	drop(p, 12.6, 3.6, 2.5, "1", "4")
	p.disc("a", 2.8, 13, 2.8).disc("c", 2.8, 13, 2).dots("5", (2, 12), (3, 13))
	return p.outline("0", only="12345").dots("0", (12, 3), (13, 3))


def grave_field():
	p = Pic(DEATH, SHADE, STONE)
	p.fill("h", lambda x, y: 4 <= x < 12 and 4.4 < y < 13 or math.hypot(x - 8, y - 5) < 4.2 and y < 6)
	p.fill("k", lambda x, y: 5 <= x < 11 and 4.4 < y < 13 or math.hypot(x - 8, y - 5) < 3.2 and y < 6).fill("m", lambda x, y: 5 <= x < 6 and 3 < y < 13).fill("j", lambda x, y: 10 <= x < 11 and 3 < y < 13)
	p.dots("h", (8, 5), (8, 6), (8, 7), (8, 8), (7, 6), (9, 6))
	for x, y, r in ((2.4, 13, 2.6), (6.4, 13.6, 2.6), (10.4, 13.2, 2.8), (13.8, 13.8, 2.2)):
		p.disc("1", x, y, r, r * 0.8)
	for x, y, r in ((2.4, 13, 1.8), (6.4, 13.6, 1.8), (10.4, 13.2, 2), (13.8, 13.8, 1.4)):
		p.disc("3", x, y, r, r * 0.7).dots("5", (int(x - 0.8), int(y - 0.8)))
	return p.dots("4", (2, 8), (13, 7), (1, 4), (14, 3))


def grave_shade():
	p = Pic(SHADE, DEATH).stamp(0, 0, [r[:16].replace("6", "f") for r in kit.rows(HOODED)])
	return p.dots("d", (6, 6), (9, 6), (2, 2), (13, 13), (1, 13)).dots("b", (2, 3), (13, 14))


# ---- blood --------------------------------------------------------------------------------------------------------------------------------------

def blood_tide():
	p = curl(Pic(BLOOD))
	drop(p, 13, 3.4, 1.4, "2", "4", "5")
	return p.dots("4", (9, 8), (10, 11)).outline()


def blood_draw():
	p = Pic(BLOOD, SHADE)
	p.path("1", [(12, 4), (8, 2.6), (3.6, 4.6), (3, 9), (6, 10)], 1.6).path("4", [(12, 4), (8, 2.6), (3.6, 4.6), (3, 9), (6, 10)], 0.7)
	p.disc("1", 7.4, 10, 3.3).disc("1", 12, 10, 3.3).poly("1", [(4.4, 11), (15, 11), (9.7, 16)])
	p.disc("3", 7.4, 10, 2.5).disc("3", 12, 10, 2.5).poly("3", [(5.4, 11), (14, 11), (9.7, 15)]).dots("5", (6, 8), (6, 9), (7, 8))
	drop(p, 12.6, 3.6, 1.8, "1", "4", "6")
	return p.outline()


def blood_mire():
	p = Pic(BLOOD)
	p.disc("0", 8, 11.6, 7.9, 4).disc("2", 8, 11.4, 7.1, 3.2).disc("3", 6.6, 10.6, 4.4, 1.6)
	for x, y, r in ((4.6, 9.6, 2), (11, 8.8, 2.6), (8.4, 12.6, 1.5)):
		p.disc("0", x, y, r + 0.5).disc("3", x, y, r - 0.2).dots("5", (int(x - r * 0.5), int(y - r * 0.5)))
	drop(p, 7, 4, 1.3, "2", "4", "5")
	return drop(p, 13, 4.6, 0.9, "2", "4", "5").dots("4", (3, 4), (2, 12), (13, 12))


def blood_fiend():
	p = Pic(BLOOD, staves.ELEMENTS["blood"][1], LIGHTNING)
	return p.stamp(0, 0, kit.rows("""
.a............a.
.ada........aca.
.aeda......acca.
..adca0000acba..
...adc4433cba...
...0554443330...
..055443333320..
..054l0330l320..
..054ll33ll220..
..044333333220..
...0433223320...
...04g0000g20...
....0g1111g0....
....04322210....
.....033220.....
......0000......
"""))


# ---- wild: 0-6 violet, a-g green, h-n pink, A-G blue, H-N gold ----------------------------------------------------------------------------------
MIX = (WILD, LEAF, PINK, WATER, DAWN)
COLOURS = ("0246", "aceg", "hkmn", "ACEG", "HJLN")


def wild_wave():
	p = Pic(*MIX)
	g = kit.rows(CURL)
	bands = {"5": "l", "4": "4", "3": "D", "2": "c"}
	p.stamp(0, 0, [[bands.get(c, c) for c in r] for r in g])
	return p.outline("0").dots("K", (13, 2), (15, 4)).dots("e", (12, 4), (14, 8)).dots("l", (10, 8), (15, 9))


def wild_surge():
	p = Pic(*MIX)
	for x, y, r, (o, d, m, t) in ((2.6, 13.4, 1.3, COLOURS[0]), (5.4, 10.4, 1.9, COLOURS[2]), (10, 11, 2.2, COLOURS[1]), (6.4, 5.4, 2.3, COLOURS[3]), (12, 4.8, 3.2, COLOURS[4])):
		p.disc(o, x, y, r + 0.6).disc(d, x, y, r - 0.1).disc(m, x - r * 0.15, y - r * 0.15, r * 0.65).dots(t, (int(x - r * 0.4), int(y - r * 0.4)))
	return p.dots("4", (14, 10), (2, 7), (9, 1)).dots("d", (13, 13), (3, 3)).dots("l", (15, 1), (8, 8))


def wild_bloom():
	p = Pic(*MIX)
	p.path("a", [(8, 9), (8.6, 12), (7.6, 16)], 2.6).path("d", [(8, 9), (8.6, 12), (7.6, 16)], 1.2)
	p.poly("a", [(8, 14.6), (2, 14.4), (1, 10.6), (5, 11)]).poly("d", [(7, 13.8), (2.8, 13.4), (2, 11.6), (5, 12)]).poly("a", [(9, 14.6), (14.4, 14.6), (15, 11), (11, 11.4)]).poly("c", [(10, 13.8), (13.8, 13.6), (14, 12), (11, 12.4)])
	for i in range(5):
		a = math.radians(-90 + 72 * i)
		p.disc("h", 8 + 3.4 * math.cos(a), 6.4 + 3.4 * math.sin(a), 2.7)
	for i, ch in enumerate("mlkkl"):
		a = math.radians(-90 + 72 * i)
		p.disc(ch, 8 + 3.4 * math.cos(a), 6.4 + 3.4 * math.sin(a), 2)
	return p.disc("I", 8, 6.4, 1.9).disc("L", 7.8, 6.2, 1.2).dots("4", (1, 3), (14, 2)).dots("E", (14, 8), (1, 7))


def wild_sprite():
	p = Pic(*MIX)
	return p.stamp(0, 0, kit.rows("""
................
.00..........00.
0EE0..0000..0EE0
0FEE00544300EED0
0FEED0444330EDC0
.0EDA06446030C0.
..000G0440G300..
...0044443300...
..hh.044330.hh..
.hmlh0ed c0hlkh.
.hllh0edc0hkkh..
..hh.0dcb0.hh...
.....0dcb0......
......0cb0......
......0b0.......
.......0........
""".replace("ed c0h", "eddc0h").replace(" ", ""))).dots("L", (3, 14), (12, 14), (14, 7)).dots("J", (3, 15), (1, 7))


def vine(p, pts, w=2.4):
	p.path("a", pts, w + 1, w * 0.5 + 0.8).path("c", pts, w - 0.2, w * 0.5).path("e", [(x - 0.4, y - 0.4) for x, y in pts], 0.7)
	return p


def leaf(p, x, y, dx, dy):
	p.poly("a", [(x, y), (x + dx * 0.5 - dy * 0.7, y + dy * 0.5 + dx * 0.7), (x + dx * 1.3, y + dy * 1.3), (x + dx * 0.5 + dy * 0.7, y + dy * 0.5 - dx * 0.7)])
	return p.line("e", x, y, x + dx * 0.9, y + dy * 0.9, 1.1)


def vine_grapple():
	p = Pic(*MIX)
	leaf(p, 5, 9, -2.6, -2.4)
	leaf(p, 8.6, 8.4, 2.6, 2.6)
	vine(p, [(1.4, 15), (4, 13), (4.6, 10), (8, 8.6), (9.6, 5.6)])
	vine(p, [(9.6, 5.6), (8, 2.4), (11, 0.9), (14.4, 2.6), (14.4, 6), (12, 7)], 1.8)
	return p.dots("l", (3, 6), (12, 11)).dots("n", (2, 5))


def vine_hook():
	p = Pic(*MIX)
	vine(p, [(1.4, 14.6), (4.4, 11.6), (7.4, 9.6), (9, 7)], 2.8)
	for pts in ([(9, 7), (8.6, 3.4), (11.4, 0.8)], [(9, 7), (12, 4.6), (15.4, 5)], [(9, 7), (13, 8.8), (13.6, 12.4)]):
		p.path("a", pts, 3, 1.2).path("c", pts, 1.8, 0.8)
	for x, y in ((11, 1), (14, 5), (13, 11)):
		p.dots("4", (x, y)).dots("6", (x, y - 1) if y > 1 else (x, y))
	for x, y in ((3, 10), (6, 13), (6, 8)):
		p.dots("e", (x, y))
	return p.dots("3", (3, 3), (12, 14), (5, 4), (15, 9)).dots("5", (4, 3), (12, 13))


# ---- the hunter -----------------------------------------------------------------------------------------------------------------------------------
BLADE = ("steel", "leather", "gold", ramp("5a2506", "93430c", "cf6a16", "f59a30", "ffc45e", "ffe49a", "fff8dc"))


def sword(p, x0, y0, x1, y1, w=3.4):
	"""A blade from its guard to its point."""
	n = math.hypot(x1 - x0, y1 - y0)
	ux, uy = (x1 - x0) / n, (y1 - y0) / n
	p.poly("0", [(x0 - uy * w / 2, y0 + ux * w / 2), (x1 - uy * w / 3 - ux * 1.5, y1 + ux * w / 3 - uy * 1.5), (x1 + ux * 0.5, y1 + uy * 0.5), (x1 + uy * w / 3 - ux * 1.5, y1 - ux * w / 3 - uy * 1.5), (x0 + uy * w / 2, y0 - ux * w / 2)])
	p.line("3", x0, y0, x1 - ux, y1 - uy, 1.7, 1).line("6", x0 + uy * 0.5, y0 - ux * 0.5, x1 - ux * 1.5, y1 - uy * 1.5, 0.8)
	gx, gy = -uy * 3, ux * 3
	p.line("a", x0, y0, x0 - ux * 4, y0 - uy * 4, 2.2).line("d", x0, y0, x0 - ux * 3.6, y0 - uy * 3.6, 1)
	return p.line("h", x0 - gx, y0 - gy, x0 + gx, y0 + gy, 2.2).line("l", x0 - gx * 0.8, y0 - gy * 0.8, x0 + gx * 0.8, y0 + gy * 0.8, 1)


def lunge():
	p = Pic(*BLADE)
	for x, y, n in ((1, 9, 5), (7, 15, 5), (1, 6, 3), (10, 15, 3)):
		p.line("4", x, y, x + n, y - n, 0.8)
	return sword(p, 5.4, 10.6, 15, 1)


def overhead():
	p = Pic(*BLADE)
	p.ring("i", 8, 9, 7, 2, 200, 340).ring("l", 8, 9, 7, 1, 205, 335)
	return sword(p, 8, 5, 8, 15.4)


def spin():
	p = Pic(*BLADE)
	for a in (0, 180):
		p.ring("0", 8, 8, 5.8, 3.6, a + 10, a + 150).ring("3", 8, 8, 5.8, 2.2, a + 16, a + 146).ring("6", 8, 8, 6.2, 0.9, a + 22, a + 140)
		c, s = math.cos(math.radians(a + 158)), math.sin(math.radians(a + 158))
		p.disc("0", 8 + 5.8 * c, 8 + 5.8 * s, 1.1)
	p.disc("a", 8, 8, 1.9).disc("e", 7.7, 7.7, 1.1)
	return p


def trance():
	p = Pic(*BLADE)
	p.fill("A", lambda x, y: abs(y - 8) < 5.6 * math.cos((x - 8) / 8 * math.pi / 2) ** 0.8 if abs(x - 8) < 8 else False)
	p.fill("D", lambda x, y: abs(y - 8) < 4.4 * math.cos((x - 8) / 7 * math.pi / 2) ** 0.8 if abs(x - 8) < 7 else False)
	p.disc("B", 8, 8, 4).disc("E", 7.8, 7.8, 3.2).disc("F", 7.2, 7.2, 1.8)
	p.fill("0", lambda x, y: abs(x - 8) / 1.2 + abs(y - 8) / 4 < 1)
	return p.dots("G", (6, 5), (6, 6)).dots("D", (3, 1), (8, 0), (12, 1), (3, 14), (8, 15), (12, 14))


HUNT = {"lunge": lunge, "overhead": overhead, "spin": spin, "trance": trance}

# ---- the scrolls: 0-6 parchment, a-g the element --------------------------------------------------------------------------------------------------
SHEET = """
.aa0000000000aa.
aeda55444433aeca
adca44333322acba
.aa0000000000aa.
...0655555540...
...0555555430...
...0555555430...
...0555555430...
...0555554430...
...0555554430...
...0555544430...
...0344433320...
.aa0000000000aa.
aeda44333322aeca
adca33222211acba
.aa0000000000aa.
"""
PARCHMENT = ramp("4a3418", "7a5a2e", "a6834a", "c8a76c", "dfc48e", "f0dcb0", "fbf0d2")
# seven rows of eight, inked in the element's own shades
SIGNS = {
	"wave": ["..bbb...", ".bccdb..", "bcd..b..", "bcb.....", "bccb..bb", "bccccccb", ".bbbbbb."],
	"beam": ["......bb", ".....bdb", "....bcb.", "...bcb..", "..bcb...", "bbcb....", "bcb....."],
	"cone": ["...b..b.", ".b..bc.b", "...bcdb.", "..bcdcb.", ".bcdcb..", "bccbb..b", "bbb....."],
	"field": ["...b....", ".b..b.b.", "..c.c...", ".bbbbbb.", "bcddddcb", "bccdcccb", ".bbbbbb."],
	"spirit": ["..bbbb..", ".bcccdb.", ".cbccbd.", "bccccccb", "bcccccdb", ".bcb.cb.", ".b...b.."],
	"burst": ["...bb...", "b..cc..b", ".b.dd.b.", "..cddc..", ".b.dd.b.", "b..cc..b", "...bb..."],
	"orbs": ["...bb...", "..bdcb..", "...bb...", "bb....bb", "dcb..bdc", "bb.bb.bb", "..bdcb.."],
	"lash": ["....bbb.", "...bc.cb", "...cb..b", "....cb..", "bb..bc..", ".cb.cb..", "..bbb..."],
	"bubble": ["..bbbb..", ".bd...b.", "bd.....b", "b......b", "b.....cb", ".b...cb.", "..bbbb.."],
	"rain": ["..bbb...", ".bcddbb.", "bcccccdb", ".bbbbbb.", "........", ".c.c.c..", "b.b.b..."],
	"spike": ["...b....", "...bb...", "..bdb...", "..bdcb..", ".bddcb..", ".bdccbb.", "bbbbbbbb"],
	"spikes": [".....b..", ".....bb.", "..b..db.", "..bb.dcb", "b.db.dcb", "bbdcbdcb", "bbbbbbbb"],
	"ring": [".bb.bb..", "bdb..bdb", "bb....bb", "........", "bb....bb", "bdb..bdb", "..bb.bb."],
	"quake": ["..b..b..", "b......b", "bbb.bbbb", "ddcb.bcc", "ccb.bccc", "cccb.bcc", "bbbb.bbb"],
	"golem": ["..bbbb..", "..dbbd..", ".bbccbb.", "bdbccbcb", "bcbccbcb", "bb.cc.bb", "..bb.bb."],
	"lift": ["...bb...", "..bddb..", ".bbddbb.", "...cc...", ".b.cc.b.", ".b.cc.b.", "...bb..."],
	"blades": [".bbb....", "...ccb..", "..bbbcb.", ".b..ccb.", "....bbcb", ".....ccb", "......b."],
	"funnel": ["bbbbbbbb", ".ddccccb", "..bbbbb.", "...dccb.", "...bbb..", "....cb..", "....b..."],
	"spiral": ["..bbbb..", ".b....b.", "b..bb..b", "b.b.cb.b", "b.b...cb", ".b.bbbb.", "..b....."],
	"arrow": ["....bbbb", "......cb", ".bb..c.b", "b..bc..b", "...cb...", "..c..bb.", "bb......"],
	"gale": ["....bb..", "...b..b.", "bbbbbbb.", "........", "cccccccc", ".......c", "bbbb.cc."],
	"heal": ["...bb...", "...cc...", ".bbccbb.", ".ccddcc.", ".bbccbb.", "...cc...", "...bb..."],
	"healcloud": ["..bbb...", ".bcddbb.", "bcccccdb", ".bbbbbb.", "...c....", "..ccc...", "...c...."],
	"ribbon": ["bb..bbb.", ".cbbc.cb", "..cc..cb", "...bbcb.", ".bcc....", "bc..bbbb", ".bbbccc."],
	"pearl": ["..bbbb..", ".b....b.", "b..dd...", "b.dccd..", "b..dd..b", ".b....b.", "..bbbb.."],
	"dome": ["..bbbb..", ".bdcccb.", "bddcbccb", "bdcbcccb", "bcccbccb", "bcbcccbb", "bbbbbbbb"],
	"pebbles": ["....bb..", "..b.dcb.", "...bbb..", ".bb...bb", "bdcb.bdb", ".bb.b.bb", "..b....."],
	"molten": ["b..b..b.", ".c.c.c..", ".bbbbbb.", "bd.bb.db", "b.bccb.b", "bd.bb.db", ".bbbbbb."],
	"meteor": ["....b..b", "...c..c.", "..c..c..", ".bb.bb..", "bddbbdb.", "bdcb.b..", ".bb....."],
	"bolt": ["....bb..", "...bdb..", "..bdb...", ".bddddb.", "...bdb..", "..bdb...", "..bb...."],
	"chain": ["bb......", "bdcb....", "...bcb..", "..bbbdb.", "bdc..bb.", "bb.cb...", "....bbdb"],
	"hawk": ["b......b", "cb.bb.bc", "ccbdbbcc", ".cccccc.", "...cc...", "..cbbc..", "..b..b.."],
	"sweep": ["bbbb....", "..ccbb..", "b...dcb.", ".b...dcb", "..c..dcb", "b.....cb", ".cb....b"],
	"shock": ["b..bb..b", ".cb..bc.", ".b.dd.b.", "b.dbbd.b", ".b.dd.b.", ".cb..bc.", "b..bb..b"],
	"bloom": ["..bb.bb.", ".bddbddb", "..bdcdb.", ".bddbddb", "..bbbbb.", "b...c.b.", ".bbbcbb."],
	"vine": ["....bbb.", "...bc..b", "....cb.b", "bb..bc..", "bdb.cb..", ".bbcb...", "bbcb...."],
	"claw": ["..b..bb.", "..cb.c..", "...cc...", "...ccccb", "..cb..c.", "bcb...b.", "bb......"],
	"heart": [".bb..bb.", "bddbbccb", "bdccccbb", "bccccccb", ".bccccb.", "..bccb..", "...bb..."],
	"mask": [".bbbbbb.", "bddccccb", "bbbccbbb", "b.bccb.b", "bbbccbbb", ".bcbbcb.", "..bbbb.."],
}
# the art: its element, its picture, its scroll's sign
ARTS = {
	"spring_burst": ("water", spring_burst, "burst"), "water_orbs": ("water", water_orbs, "orbs"), "water_whip": ("water", water_whip, "lash"),
	"bubble_spray": ("water", bubble_spray, "cone"), "bubble_ward": ("water", bubble_ward, "bubble"), "pressure_jet": ("water", pressure_jet, "beam"),
	"rain_cloud": ("water", rain_cloud, "rain"), "tidal_wave": ("water", tidal_wave, "wave"), "water_torrent": ("water", water_torrent, "ribbon"),
	"focus_heal": ("water", focus_heal, "heal"), "healing_cloud": ("water", healing_cloud, "healcloud"), "tide_pearl": ("water", tide_pearl, "pearl"),
	"stone_skin": ("earth", stone_skin, "mask"), "shatter_stone": ("earth", shatter_stone, "burst"), "stone_spike": ("earth", stone_spike, "spike"),
	"big_spike": ("earth", big_spike, "lift"), "earth_spike_line": ("earth", earth_spike_line, "spikes"), "stone_ring": ("earth", stone_ring, "ring"),
	"earthquake": ("earth", earthquake, "quake"), "earth_golem": ("earth", earth_golem, "golem"), "bulwark": ("earth", bulwark, "dome"),
	"pebble_barrage": ("earth", pebble_barrage, "pebbles"), "earth_magma_surge": ("earth", earth_magma_surge, "molten"),
	"updraft": ("air", updraft, "lift"), "air_blades": ("air", air_blades, "blades"), "twister": ("air", twister, "funnel"), "cyclone": ("air", cyclone, "spiral"),
	"guiding_winds": ("air", guiding_winds, "arrow"), "harrying_gale": ("air", harrying_gale, "gale"),
	"fire_wave": ("fire", fire_wave, "wave"), "flame_breath": ("fire", flame_breath, "cone"), "ember_field": ("fire", ember_field, "field"),
	"fire_spirit": ("fire", fire_spirit, "spirit"), "rain_of_fire": ("fire", rain_of_fire, "meteor"), "magma_surge": ("fire", magma_surge, "molten"),
	"frost_wave": ("ice", frost_wave, "wave"), "rime_breath": ("ice", rime_breath, "cone"), "ice_field": ("ice", ice_field, "field"), "frost_wraith": ("ice", frost_wraith, "spirit"),
	"thunder_roll": ("lightning", thunder_roll, "bolt"), "arc_beam": ("lightning", arc_beam, "beam"), "chain_storm": ("lightning", chain_storm, "chain"),
	"storm_hawk": ("lightning", storm_hawk, "hawk"), "lightning_burst": ("lightning", lightning_burst, "burst"), "lightning_sweep": ("lightning", lightning_sweep, "sweep"),
	"electroshock": ("lightning", electroshock, "shock"),
	"dawn_wave": ("restoration", dawn_wave, "wave"), "dawn_ray": ("restoration", dawn_ray, "beam"), "mending_rain": ("restoration", mending_rain, "rain"), "dawn_wisp": ("restoration", dawn_wisp, "spirit"),
	"dread_wave": ("death", dread_wave, "wave"), "soul_siphon": ("death", soul_siphon, "lash"), "grave_field": ("death", grave_field, "field"), "grave_shade": ("death", grave_shade, "spirit"),
	"blood_tide": ("blood", blood_tide, "wave"), "blood_draw": ("blood", blood_draw, "heart"), "blood_mire": ("blood", blood_mire, "field"), "blood_fiend": ("blood", blood_fiend, "spirit"),
	"wild_wave": ("wild", wild_wave, "wave"), "wild_surge": ("wild", wild_surge, "cone"), "wild_bloom": ("wild", wild_bloom, "bloom"), "wild_sprite": ("wild", wild_sprite, "spirit"),
	"vine_grapple": ("wild", vine_grapple, "vine"), "vine_hook": ("wild", vine_hook, "claw"),
}
INKS = {"water": WATER, "earth": EARTH, "air": ramp("2b4a62", "43688a", "5f8cb0", "8ab4d0", "b8d6e6", "def0f7", "ffffff"), "fire": FIRE, "ice": ICE, "lightning": LIGHTNING, "restoration": DAWN,
	"death": DEATH, "blood": BLOOD, "wild": WILD}


def scroll(art):
	element, _, sign = ARTS[art]
	grid = [list(r) for r in kit.rows(SHEET, 16, 16)]
	for j, line in enumerate(SIGNS[sign]):
		assert len(line) == 8, (sign, line)
		for i, ch in enumerate(line):
			if ch != ".":
				grid[4 + j][4 + i] = ch
	return draw(["".join(r) for r in grid], PARCHMENT, INKS[element])


def build(write=True):
	out = {"icons": [], "skills": [], "worn": []}
	pairs = [(e, s) for e, _, s in ARTS.values()]
	assert len(set(pairs)) == len(pairs), "two arts of one element share a sign"
	for art, (_, fn, _) in ARTS.items():
		img, sheet = fn().image(), scroll(art)
		out["skills"].append((art, img))
		out["icons"].append((art, sheet))
		if write:
			kit.spell("sorc_" + art, img)
			kit.item("scroll_of_" + art, sheet)
	for name, fn in HUNT.items():
		img = fn().image()
		out["skills"].append(("hunt_" + name, img))
		if write:
			kit.spell("hunt_" + name, img)
	return out


if __name__ == "__main__":
	build()
	print("drew the element arts' icons and scrolls, and the Hunter's")

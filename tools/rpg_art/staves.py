"""The Sorcerer's element staves and wands (RPG classes E21): nine elements, a staff and a wand of each, in four makes.

Each element has a head of its own, the same through all four makes: water a wave curled round a pearl, fire a flame in a brazier,
earth a mossy boulder, air a hoop hung with feathers, lightning a spark between two copper prongs, ice a cluster of crystals,
restoration a small sun, death a skull and blood a red stone between bat's wings. The wand has a lesser one: a drop, an ember, a
sprouting clod, a feather, a crooked bolt, an icicle, a star, a bone claw, a thorned drop. The shaft tells the make: wood, iron, steel
or netherite, with a better binding on each.

    python3 -m tools.rpg_art.staves
"""
from __future__ import annotations

from . import kit
from .kit import Cubes, art, draw, held_texture, ramp, solid

# ---- the pictures: 0-6 the shaft, a-g the element, h-n the head's other stuff, A-G the grip ------------------------------------------
STAFF_FOOT = """
....AEDA........
...AFDA.........
..0420..........
.0531...........
0420............
020.............
.0..............
"""
WAND_FOOT = """
......0420......
.....0531.......
....AEDA........
...AFDA.........
..AEDA..........
..ADA...........
...A............
"""
STAFF_HEADS = {
	"water": """
........aaaaa...
.......aeggfda..
......aegaaaeca.
......afahhhada.
......aeahnlhca.
......adahljhba.
......aecahha...
......0aca......
.....0420.......
""",
	"fire": """
..........a.....
..........aa....
.........aea.a..
........aefdaea.
........aefgfda.
.......00dfge00.
......0400ee030.
......055400420.
.....042044300..
""",
	"earth": """
.........hhhh...
........hlmkkh..
.......afhkhkja.
......aeedhaeida
......aeddcdedca
......0adccddcba
......04acdccba.
......0420abba..
.....0531.aa....
""",
	"air": """
........00000...
.......0555430..
......05400.040.
......040.ea0hh.
......040afc3mlh
......030.aa0mkh
......0430.03lh.
......004hmhhh..
.....0420hlkh...
""",
	"lightning": """
........hhh.....
.......hlmh..aaa
......hlkh..aga.
......hkh..afaa.
......hkh.agefah
......hkhaafaahl
......0hkaeahhkl
......042hhkkkjh
.....0420.hhhhh.
""",
	"ice": """
.........a...aa.
........aga.aga.
.....aa.aeaagca.
.....afaafegca..
......aedaeca.aa
......0addcaaaga
.....0400acceeca
.....0440.aabba.
.....0420...aa..
""",
	"restoration": """
..........h.....
......hm.hlh.mh.
.......hhlllhh..
......hhmefgkhh.
.....hmllfggjkmh
......hhleffjhh.
.......hhkjjhh..
......04hhjhhmh.
.....0420.h.....
""",
	"death": """
........hhhhh...
.......hmnmlkh..
......hmnmmlkjh.
......hlaamaakh.
......hlaeaeakh.
.......hlkikjh..
.......0hljkh...
......042hihh...
.....0420.......
""",
	"blood": """
.......h........
......hkh..hh...
.....hkcch.hkh..
....hkccdchaah..
....hchccdafdaa.
.....h.hhaeedaah
.......0aadcaccl
......042haahckh
.....0420..hchh.
""",
}
WAND_HEADS = {
	"water": """
................
.............a..
............aea.
...........aeda.
.........aafeeca
........aegfedca
........aeeedcba
........0adccba.
.......0420aaa..
""",
	"fire": """
................
.............a..
............aa..
...........aea..
..........aefa..
.........aefga..
.........adfea..
........00aaa...
.......0420.....
""",
	"earth": """
................
...........hh...
............hlh.
..........hhkh..
.........aeaaa..
.........adecda.
.........acdcba.
........00abba..
.......0420aa...
""",
	"air": """
................
............aaa.
..........aageca
.........aegeda.
.........afedaa.
........aeedca..
.........cdaa...
........0ha.....
.......0420.....
""",
	"lightning": """
................
...........aaaa.
..........agfa..
.........agfa...
.........aeffa..
..........aega..
.........hkea...
........0hka....
.......0420.....
""",
	"ice": """
................
.............aa.
............aga.
...........agea.
..........afeca.
.........aeeca..
........aeddba..
........0acba...
.......0420a....
""",
	"restoration": """
................
...........h....
.........h.lh.h.
..........hmlh..
........hlmgfkkh
..........hfjh..
.........0hkh.h.
........0420h...
.......0420.....
""",
	"death": """
................
..........h..h..
.........hmhhmh.
.........hlhhlh.
........hhklhkh.
.......hmhkkjh..
.......hljkjh...
........hhjh....
.......0420.....
""",
	"blood": """
................
............h...
...........hkh..
.......hh.akh...
.......hkaegah..
........haeeda..
.........adcahh.
........0aaahkh.
.......0420..hh.
""",
}

# (the element, the head's other stuff)
ELEMENTS = {
	"water": (ramp("0e1f4a", "1c3b85", "2d5fc4", "4486ea", "6fb0fa", "a9d6ff", "eaf7ff"), ramp("4a5a72", "7488a2", "9fb3c8", "c3d3e0", "dfe9f1", "f2f7fb", "ffffff")),
	"fire": (ramp("5a1306", "8e2608", "c9440c", "f07418", "ffa632", "ffd65c", "fff6c4"), "iron"),
	"earth": (ramp("2a1c12", "46301f", "654630", "856043", "a37c59", "bf9a74", "dcbd98"), ramp("16260e", "2a4317", "426523", "5e8832", "7fab48", "a5cb69", "d2e9a0")),
	"air": (ramp("5b6e80", "8398aa", "a7bac9", "c6d5e0", "dde8ef", "eff5f9", "ffffff"), ramp("6a5a44", "8f7d61", "b3a283", "d0c2a5", "e5dbc4", "f4eee0", "ffffff")),
	"lightning": (ramp("5e4306", "92690c", "cb9717", "f0c42c", "fbdf55", "fff192", "fffde0"), "copper"),
	"ice": (ramp("173a58", "2a6087", "4389b2", "69b3d6", "98d5ee", "c8eefa", "ffffff"), "silver"),
	"restoration": (ramp("8a5a12", "c28a22", "eab53c", "fbd566", "ffe892", "fff5c4", "ffffff"), "gold"),
	"death": (ramp("0e1a0c", "1e3a16", "357024", "5bab38", "8bdc55", "bdf589", "eeffd2"), "bone"),
	"blood": (ramp("2c0408", "560a10", "861019", "b41a24", "db3a3c", "f37268", "ffc6b8"), ramp("120a10", "241520", "3a2432", "523546", "6e4a5e", "8f687c", "b896a6")),
}
# (the shaft, the grip)
MAKES = {
	"wooden": ("wood", "rope"),
	"iron": ("iron", "leather"),
	"steel": ("steel", ramp("16141f", "28243a", "3e3856", "564f74", "706a92", "9089b0", "b9b4d0")),
	"netherite": ("netherite", "gold"),
}


def ramps(element, make):
	return (MAKES[make][0], *ELEMENTS[element], MAKES[make][1])


def picture(element, kind, make):
	head, foot = (STAFF_HEADS, STAFF_FOOT) if kind == "staff" else (WAND_HEADS, WAND_FOOT)
	return draw(kit.rows(head[element], 16, 9) + kit.rows(foot, 16, 7), *ramps(element, make))


def pictures(tiers=tuple(MAKES)):
	return [(e, k, t, picture(e, k, t)) for k in ("staff", "wand") for t in tiers for e in ELEMENTS]


# ---- in the hand: a cube model of each, 16 units to a block, the staff standing along y ------------------------------------------------
SETS = ("0123456", "abcdefg", "hijklmn", "ABCDEFG")


def shaft(face, x, y, w, h):
	"""A pole: lit down its left edge, a darker ring every sixth texel."""
	s = {"top": 4, "bottom": 1}.get(face)
	if s is None:
		s = (4 if x == 0 else 2) + (1 if y % 6 == 1 and x == 0 else 0) - (1 if y % 6 == 4 else 0)
	return SETS[0][s]


def grip(face, x, y, w, h):
	"""A binding wound round and round: a lit turn, its shaded lower half, a dark seam."""
	if face in ("top", "bottom"):
		return SETS[3][4 if face == "top" else 1]
	return SETS[3][(4, 3, 1)[y % 3] + (1 if x == 0 and y % 3 < 2 else 0)]


def crystal(slot, base=4):
	"""A cut stone: a bright left edge, a slanting glint, darker toward the foot."""
	def paint(face, x, y, w, h):
		s = base + (1 if x == 0 else -1 if x == w - 1 and w > 1 else 0) - (1 if y >= h * 2 // 3 else 0)
		if face == "top" or y == 0 or (x + y) % 5 == 1 and y < h // 2:
			s = 6
		return SETS[slot][max(1, min(6, s - (2 if face == "bottom" else 0)))]
	return paint


def rock(face, x, y, w, h):
	"""Clods of earth, three texels wide, under moss that hangs down unevenly."""
	hang = (2, 1, 3, 1, 2, 2, 1)[x % 7]
	if face == "top" or face != "bottom" and y < hang:
		return SETS[2][(4, 5, 3, 4, 3)[(x * 2 + y * 3) % 5] if face == "top" or y < hang - 1 else 2]
	s = (4, 3, 3, 2, 3, 4, 2)[(x + 2 * (y // 2)) % 7]
	return SETS[1][max(1, s - (1 if y == h - 1 or face == "bottom" else 0))]


def rock_moss(face, x, y, w, h):
	"""Nothing but moss, for the robes' shoulders: light above, tufts darkening below."""
	if face == "bottom":
		return SETS[2][1]
	return SETS[2][(4, 5, 3, 4, 3)[(x * 2 + y * 3) % 5] - (0 if face == "top" else 1 if y < h - 1 else 2)]


def flame(top, foot):
	"""Fire in flat steps from its foot to its tip."""
	def paint(face, x, y, w, h):
		s = top if face == "top" else foot if face == "bottom" else round(top + (foot - top) * y / max(1, h - 1))
		return SETS[1][s]
	return paint


SKULL_FRONT = """
klllkk
lmmllk
laalaa
lafaaf
klhhlk
jkllkj
"""
SKULL_SIDE = """
kkllkk
klllkk
kllkkj
kkkkjj
jkkjji
.jjji.
"""
SKULL_BACK = """
jkkkkj
kkllkk
kklkkj
jkkkjj
ijkjji
.iiii.
"""
JAW = """
ilimil
jkkkkj
"""
BIG_WING = """
..h.......
.hkh......
.hkeh.....
hkeddh....
hkedcdhh..
hkddcdcdh.
hkdcbdcbdh
.hdcbhcbbh
.hcb.hb.hh
.hb..hh..h
..h.......
"""
SMALL_WING = """
.hh...
hkeh..
hkedh.
hkdcdh
.hcbch
.hb.hh
..h...
"""
FEATHER = """
.mn.
mnmm
mlmn
nlmm
mlm.
.lm.
.l..
"""


def wing(grid, left):
	g = kit.rows(grid)

	def paint(face, x, y, w, h):
		if face in ("front", "back"):
			# the root (the grid's left) lies toward the stone on both faces
			return g[y][x if (face == "front") == left else w - 1 - x]
		return "."
	return paint


def flat(grid):
	g = kit.rows(grid)
	return lambda face, x, y, w, h: g[y][x] if face == "front" else g[y][w - 1 - x] if face == "back" else "."


def staff_head(c, element, top):
	"""An element's head on a staff whose shaft ends at `top`."""
	e, o = solid(1), solid(2)
	t = top
	if element == "water":
		# a wave that climbs, breaks and curls in over its pearl
		wave = solid(1, top=6, mid=4, low=2)
		c.box((6.5, t - 1, 6.5), (9.5, t + 2, 9.5), solid(1, 4, 3, 1))
		c.box((5, t + 1, 6.5), (8, t + 9, 9.5), wave)
		c.box((6, t + 8, 6.5), (13, t + 11, 9.5), wave)
		c.box((12, t + 3, 6.5), (15, t + 9, 9.5), wave)
		c.box((10, t + 1, 6.5), (13, t + 4, 9.5), solid(1, 5, 3, 1))
		c.box((5, t + 11, 7), (12, t + 12, 9), solid(2, 6, 5, 4))
		c.box((4, t + 8, 7), (6, t + 10, 9), solid(2, 6, 5, 4))
		c.box((8.5, t + 4.5, 6.5), (11.5, t + 7.5, 9.5), crystal(2, 5), glow=7)
	elif element == "fire":
		iron = solid(2, top=5, mid=3, low=1)
		c.box((6, t - 1, 6), (10, t + 1, 10), iron)
		c.box((5, t + 1, 5), (11, t + 2, 11), iron)
		for x in (4, 10):
			for z in (4, 10):
				c.box((x, t + 1, z), (x + 2, t + 6, z + 2), iron)
		c.box((4.5, t + 4, 4.5), (11.5, t + 5, 11.5), art(rest=lambda f, x, y, w, h: "." if f in ("top", "bottom") and 0 < x < w - 1 and 0 < y < h - 1 else "k"))
		c.box((5.5, t + 2, 5.5), (10.5, t + 6, 10.5), flame(4, 5), glow=15)
		c.box((6.5, t + 6, 6.5), (9.5, t + 9, 9.5), flame(3, 5), glow=15)
		c.box((7, t + 9, 7), (9, t + 11, 9), flame(2, 4), glow=15)
		c.box((9, t + 6, 6), (11, t + 8, 8), flame(2, 3), glow=15)
	elif element == "earth":
		c.box((4.5, t + 1, 4.5), (11.5, t + 8, 11.5), rock)
		c.box((3, t + 2, 6), (5, t + 6, 11), rock)
		c.box((10, t + 1, 4), (13, t + 5, 8), rock)
		c.box((6, t + 8, 5), (10, t + 9, 10), solid(2, 5, 4, 2))
		# roots of the shaft's own wood or metal that hold it
		for x, z in ((3.8, 7), (11.2, 7), (7, 3.8), (7, 11.2)):
			c.box((x, t - 1, z), (x + 1, t + 4, z + 2), shaft)
		c.box((6, t - 2, 6), (10, t + 1, 10), shaft)
	elif element == "air":
		hoop = solid(0, top=5, mid=4, low=2)
		c.box((6, t - 1, 6.5), (10, t + 1, 9.5), hoop)
		c.box((5, t + 1, 7), (11, t + 3, 9), hoop)
		c.box((5, t + 11, 7), (11, t + 13, 9), hoop)
		c.box((2, t + 4, 7), (4, t + 10, 9), hoop)
		c.box((12, t + 4, 7), (14, t + 10, 9), hoop)
		for x in (3, 11):
			for y in (2, 10):
				c.box((x, t + y, 7), (x + 2, t + y + 2, 9), hoop)
		c.box((6.5, t + 5.5, 6.5), (9.5, t + 8.5, 9.5), crystal(1, 4), turn=("z", 45, (8, t + 7, 8)), glow=6)
		for x, y, z in ((11, 4, 6.4), (1, 4, 9.4), (12.5, 0, 7.4)):
			c.box((x, t + y - 7, z), (x + 4, t + y, z + 0.2), flat(FEATHER), turn=("z", 22.5 if x > 8 else -22.5, (x + 2, t + y, z)))
	elif element == "lightning":
		copper = solid(2, top=5, mid=4, low=2)
		c.box((5.5, t - 1, 6), (10.5, t + 1, 10), copper)
		for a, b in (((3, 0), (6, 3)), ((2, 2), (4, 9)), ((3, 8), (5, 12)), ((10, 0), (13, 3)), ((12, 2), (14, 9)), ((11, 8), (13, 12))):
			c.box((a[0], t + a[1], 7), (b[0], t + b[1], 9), copper)
		for y in (3, 5, 7):
			for x in (1.5, 11.5):
				c.box((x, t + y, 6.5), (x + 3, t + y + 1, 9.5), solid(2, 6, 5, 3))
		spark = solid(1, top=6, mid=5, low=4)
		c.box((8, t + 9, 7.5), (10, t + 13, 8.5), spark, turn=("z", -22.5, (9, t + 9, 8)), glow=15)
		c.box((6, t + 6, 7), (10, t + 9, 9), spark, glow=15)
		c.box((6, t + 2, 7.5), (8, t + 7, 8.5), spark, turn=("z", -22.5, (7, t + 6, 8)), glow=15)
	elif element == "ice":
		c.box((5.5, t - 1, 5.5), (10.5, t + 2, 10.5), solid(2, 5, 4, 2))
		c.box((6, t + 2, 6), (10, t + 11, 10), crystal(1, 4), turn=("y", 45, (8, t, 8)), glow=5)
		c.box((7, t + 11, 7), (9, t + 13, 9), crystal(1, 5), turn=("y", 45, (8, t, 8)), glow=5)
		c.box((10, t + 1, 6.5), (13, t + 9, 9.5), crystal(1, 3), turn=("z", -22.5, (10, t + 1, 8)), glow=3)
		c.box((3, t + 1, 6.5), (6, t + 8, 9.5), crystal(1, 3), turn=("z", 22.5, (6, t + 1, 8)), glow=3)
		c.box((6.5, t + 1, 10), (9.5, t + 7, 12), crystal(1, 3), turn=("x", 22.5, (8, t + 1, 10)), glow=3)
		c.box((6.5, t + 1, 4), (9.5, t + 6, 6), crystal(1, 3), turn=("x", -22.5, (8, t + 1, 6)), glow=3)
	elif element == "restoration":
		gold, y = solid(2, top=5, mid=4, low=2), t + 6
		c.box((6.5, t - 1, 6.5), (9.5, t + 2, 9.5), gold)
		c.box((4, y - 4, 7), (12, y + 4, 9), gold)
		c.box((5, y - 5, 7.01), (11, y + 5, 8.99), gold)
		c.box((3, y - 3, 7.01), (13, y + 3, 8.99), gold)
		c.box((5.5, y - 2.5, 6), (10.5, y + 2.5, 10), solid(1, 6, 5, 3), glow=12)
		ray = solid(2, 6, 5, 3)
		for turn in (None, ("z", 45, (8, y, 8))):
			c.box((7, y + 5, 7.5), (9, y + 8, 8.5), ray, turn=turn, glow=6)
			c.box((7, y - 8, 7.5), (9, y - 5, 8.5), ray, turn=turn, glow=6)
			c.box((13, y - 1, 7.5), (16, y + 1, 8.5), ray, turn=turn, glow=6)
			c.box((0, y - 1, 7.5), (3, y + 1, 8.5), ray, turn=turn, glow=6)
	elif element == "death":
		# (it looks along +x, up at whoever holds the staff level)
		look = {"left": "front", "right": "back", "front": "right", "back": "left"}
		skull = scaled(art(front=SKULL_FRONT, side=SKULL_SIDE, back=SKULL_BACK, rest=solid(2, 5, 4, 2)), 6, 6, 8, 8)
		c.box((6.5, t - 1, 6.5), (9.5, t + 1, 9.5), solid(2, 4, 3, 1))
		c.box((6, t + 1, 6), (10, t + 2, 10), solid(2, 5, 3, 1))
		c.box((4, t + 4, 4), (12, t + 12, 12), lambda f, x, y, w, h: skull(look.get(f, f), x, y, w, h))
		c.box((7, t + 2, 5), (11.5, t + 4, 11), lambda f, x, y, w, h: kit.rows(JAW)[y][x] if f == "left" else solid(2, 4, 3, 1)(f, x, y, w, h))
		# witch-light behind the eyes
		for z in (5, 9):
			c.box((11.4, t + 7, z), (12.2, t + 9, z + 2), solid(1, 5, 4, 3, rim=False), glow=12)
		# a low crown of the shaft's own stuff
		c.box((3.5, t + 11, 3.5), (12.5, t + 13, 12.5), lambda f, x, y, w, h: "." if f in ("top", "bottom") else SETS[0][5 - y * 2 + (f == "left")])
		for x in (3.5, 10.5):
			for z in (3.5, 10.5):
				c.box((x, t + 13, z), (x + 2, t + 14, z + 2), solid(0, 6, 5, 3))
	else:
		c.box((6.5, t - 1, 6.5), (9.5, t + 2, 9.5), solid(2, 4, 3, 1))
		c.box((5.5, t + 3, 5.5), (10.5, t + 8, 10.5), crystal(1, 4), turn=("z", 45, (8, t + 5.5, 8)), glow=6)
		c.box((6.5, t + 1, 6), (9.5, t + 3, 10), solid(2, 5, 4, 2))
		c.box((10.5, t - 1, 7.9), (20.5, t + 10, 8.1), wing(BIG_WING, False), turn=("z", 22.5, (10.5, t + 4, 8)))
		c.box((-4.5, t - 1, 7.9), (5.5, t + 10, 8.1), wing(BIG_WING, True), turn=("z", -22.5, (5.5, t + 4, 8)))


def wand_head(c, element, top):
	t = top
	if element == "water":
		drop = solid(1, 6, 4, 2)
		c.box((5.5, t, 5.5), (10.5, t + 4, 10.5), drop, glow=5)
		c.box((6.5, t + 4, 6.5), (9.5, t + 6, 9.5), drop, glow=5)
		c.box((7.5, t + 6, 7.5), (8.5, t + 8, 8.5), solid(1, 6, 5, 4), glow=5)
	elif element == "fire":
		c.box((6, t - 1, 6), (10, t + 1, 10), solid(2, 4, 2, 1))
		c.box((6, t + 1, 6), (10, t + 4, 10), flame(4, 5), glow=15)
		c.box((6.5, t + 4, 6.5), (9.5, t + 6, 9.5), flame(3, 4), glow=15)
		c.box((7.5, t + 6, 7), (8.5, t + 8, 9), flame(2, 3), glow=15)
	elif element == "earth":
		c.box((5.5, t, 5.5), (10.5, t + 4, 10.5), rock)
		c.box((7.5, t + 4, 7.5), (8.5, t + 6, 8.5), solid(2, 4, 3, 2))
		c.box((8.5, t + 5, 7), (11.5, t + 6, 9), solid(2, 6, 4, 3), turn=("z", 22.5, (8.5, t + 5, 8)))
		c.box((4.5, t + 6, 7), (7.5, t + 7, 9), solid(2, 6, 5, 3), turn=("z", -22.5, (7.5, t + 6, 8)))
	elif element == "air":
		for n, line in enumerate(kit.rows(PLUME)):
			first, run = len(line) - len(line.lstrip(".")), line.strip(".")
			c.box((5.5 + first, t + 8 - n, 7.5), (5.5 + first + len(run), t + 9 - n, 8.5),
				lambda f, x, y, w, h, run=run: run[x] if f == "front" or w == len(run) and f in ("top", "bottom") else run[w - 1 - x] if f == "back" else run[0 if f == "right" else -1])
		c.box((6.5, t - 2, 6.5), (9.5, t, 9.5), solid(3, 5, 4, 2))
	elif element == "lightning":
		spark = solid(1, 6, 5, 4)
		c.box((6, t - 1, 6), (10, t + 1, 10), solid(2, 5, 4, 2))
		c.box((6, t + 1, 7), (8, t + 5, 9), spark, turn=("z", -22.5, (7, t + 1, 8)), glow=15)
		c.box((6.5, t + 4, 7), (11.5, t + 6, 9), spark, glow=15)
		c.box((9, t + 5, 7), (11, t + 10, 9), spark, turn=("z", -22.5, (10, t + 5, 8)), glow=15)
	elif element == "ice":
		c.box((6, t - 1, 6), (10, t + 1, 10), solid(2, 5, 4, 2))
		c.box((6.5, t + 1, 6.5), (9.5, t + 7, 9.5), crystal(1, 4), turn=("y", 45, (8, t, 8)), glow=5)
		c.box((7, t + 7, 7), (9, t + 10, 9), crystal(1, 5), turn=("y", 45, (8, t, 8)), glow=5)
		c.box((9, t, 7), (11, t + 4, 9), crystal(1, 3), turn=("z", -22.5, (9, t, 8)), glow=3)
	elif element == "restoration":
		y, ray = t + 4, solid(2, 6, 5, 3)
		c.box((6, y - 2, 6.5), (10, y + 2, 9.5), solid(1, 6, 5, 3), glow=12)
		c.box((7, y + 2, 7.5), (9, y + 6, 8.5), ray, glow=6)
		c.box((7, y - 5, 7.5), (9, y - 2, 8.5), ray)
		c.box((10, y - 1, 7.5), (13, y + 1, 8.5), ray, glow=6)
		c.box((3, y - 1, 7.5), (6, y + 1, 8.5), ray, glow=6)
		for a in (45, -45):
			c.box((7.5, y + 2, 7.5), (8.5, y + 4, 8.5), ray, turn=("z", a, (8, y, 8)), glow=6)
	elif element == "death":
		bone = solid(2, 5, 4, 2)
		c.box((6, t - 1, 6), (10, t + 2, 10), bone)
		for x, z, axis, a in ((5, 7, "z", 22.5), (9, 7, "z", -22.5), (7, 5, "x", -22.5), (7, 9, "x", 22.5)):
			c.box((x, t + 1, z), (x + 2, t + 5, z + 2), bone, turn=(axis, a, (8, t + 1, 8)))
		for x, z in ((3.5, 7.5), (11.5, 7.5), (7.5, 3.5), (7.5, 11.5)):
			c.box((x, t + 5, z), (x + 1, t + 8, z + 1), solid(2, 6, 5, 4))
		c.box((7, t + 3, 7), (9, t + 5, 9), solid(1, 6, 4, 3), turn=("y", 45, (8, t, 8)), glow=10)
	else:
		c.box((6.5, t - 1, 6.5), (9.5, t + 1, 9.5), solid(2, 4, 3, 1))
		c.box((6, t + 1, 6), (10, t + 5, 10), crystal(1, 4), turn=("z", 45, (8, t + 3, 8)), glow=6)
		c.box((10, t - 1, 7.9), (16, t + 6, 8.1), wing(SMALL_WING, False), turn=("z", 22.5, (10, t + 3, 8)))
		c.box((0, t - 1, 7.9), (6, t + 6, 8.1), wing(SMALL_WING, True), turn=("z", -22.5, (6, t + 3, 8)))


PLUME = """
...fg
..ffg
.efgf
eegff
fegfe
fgefe
egfe.
fgfd.
.gd..
.g...
"""


def scaled(paint, w0, h0, w1, h1):
	"""A painter drawn at one size, stretched over a bigger box by whole texels."""
	return lambda face, x, y, w, h: paint(face, x * w0 // w1, y * h0 // h1, w0, h0)


STAFF_DISPLAY = {
	"thirdperson_righthand": {"rotation": [0, -90, 10], "translation": [0, 1, 1], "scale": [0.8, 0.8, 0.8]},
	"thirdperson_lefthand": {"rotation": [0, 90, -10], "translation": [0, 1, 1], "scale": [0.8, 0.8, 0.8]},
	"firstperson_righthand": {"rotation": [0, -90, -20], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
	"firstperson_lefthand": {"rotation": [0, 90, 20], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
	"head": {"rotation": [0, 0, 0], "translation": [0, 4, 0], "scale": [0.8, 0.8, 0.8]},
}
WAND_DISPLAY = {k: dict(v, scale=[round(s * 0.75, 3) for s in v["scale"]]) for k, v in STAFF_DISPLAY.items()}


def build(element, kind, plain):
	"""The model of an element's staff or wand; the wooden one (`plain`) goes without the metal ones' collar and shoe."""
	c = Cubes(64)
	metal = solid(0, top=5, mid=4, low=2)
	if kind == "staff":
		c.box((7, -10, 7), (9, 17, 9), shaft)
		c.box((6.5, 5, 6.5), (9.5, 12, 9.5), grip)
		if not plain:
			c.box((6.5, -11, 6.5), (9.5, -7, 9.5), metal)
			c.box((6.5, 13, 6.5), (9.5, 14, 9.5), metal)
		staff_head(c, element, 17)
	else:
		c.box((7, 4, 7), (9, 17, 9), shaft)
		c.box((6.5, 4, 6.5), (9.5, 10, 9.5), grip)
		if not plain:
			c.box((6, 2, 6), (10, 4, 10), metal)
			c.box((6.5, 10, 6.5), (9.5, 11, 9.5), metal)
		wand_head(c, element, 17)
	return c


def main():
	for element in ELEMENTS:
		for kind, display in (("staff", STAFF_DISPLAY), ("wand", WAND_DISPLAY)):
			for plain in (True, False):
				shape = build(element, kind, plain)
				name = f"{element}_{kind}_shape" + ("_plain" if plain else "")
				shape.write(name, display)
				for make in MAKES:
					if (make == "wooden") == plain:
						item = f"{make}_{element}_{kind}"
						kit.item(item, picture(element, kind, make))
						kit.flat_model(item)
						held_texture(item, shape.texture(*ramps(element, make)), name)


if __name__ == "__main__":
	main()

"""The Monk's Way of Force gear (RPG classes F8, F9): the fighting knuckles from wood to netherite, the light fighter's garb (the
wraps, the wanderer's robe, the sashed jacket), and the five Force skill icons.

    python3 -m tools.rpg_art.force
"""
from __future__ import annotations

from . import kit
from .kit import Cubes, Pic, Raised, Sheet, art, cloth, draw, ramp, solid

# ---- the knuckles: 0-6 the stuff, h-n the wrap ------------------------------------------------------------------------------------
PLAIN = """
................
................
................
...0000000000...
..055555554430..
.05444444443320.
.0400h400h40030.
.040hh40hh40h20.
.040hh40hh40h20.
.0400h400h40020.
.05444333333210.
..033222222110..
...0lkkjjjih....
...0kjjjiihh....
....hhhhhhh.....
................
"""
# what each make has along its ridge
RIDGE = {
	"wooden_knuckles": ["............"],
	"stone_knuckles": ["..00..00..00", "005500550044"],
	"iron_knuckles": [".00..00..00.", "066006600550", "054005400430"],
	"steel_knuckles": [".00..00..00.", "066005500550", "054004400430"],
	"netherite_knuckles": ["0....00....0", "00..0660..00", "060.0550.050", "054004400440"],
}
MAKES = {
	"wooden_knuckles": ("wood", "rope"),
	"stone_knuckles": ("stone", "rope"),
	"iron_knuckles": ("iron", "leather"),
	"steel_knuckles": ("steel", "darkleather"),
	"netherite_knuckles": ("netherite", ramp("1f0d0b", "3c1713", "61241b", "883527", "ac4c36", "ca6c50", "e79a7c")),
}
SPIKES = {"wooden_knuckles": 0, "stone_knuckles": 1, "iron_knuckles": 2, "steel_knuckles": 3, "netherite_knuckles": 4}
# in the hand: the plate over the end of the fist, its ridge past the knuckles, a grip in the palm
DISPLAY = {
	"thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
	"thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
	"firstperson_righthand": {"rotation": [18, 12, 0], "translation": [0, 2.8, 0.5], "scale": [0.95, 0.95, 0.95]},
	"firstperson_lefthand": {"rotation": [18, 12, 0], "translation": [0, 2.8, 0.5], "scale": [0.95, 0.95, 0.95]},
}


def fist(spikes):
	"""The knuckles on a fist: the hand fills x 6-10, y 4-8, and z 8 up from its end, where the blow lands."""
	c = Cubes(32)
	metal, wrap = solid(0, top=5, mid=4, low=2), solid(2, top=4, mid=3, low=1)
	bright = solid(0, top=6, mid=5, low=3)
	# the plate over the knuckles and down the front of the fingers
	c.box((5.6, 4.4, 7.1), (10.4, 8.5, 8.0), metal)
	c.box((5.6, 7.9, 8.0), (10.4, 8.6, 10.2), metal)
	# four rings
	for i in range(4):
		x = 5.7 + 1.2 * i
		c.box((x, 5.0, 6.4), (x + 1.0, 8.3, 7.1), bright)
	if spikes == 1:
		for i in (0, 2):
			c.box((6.1 + 1.2 * i, 5.8, 5.9), (6.9 + 1.2 * i + 1, 7.4, 6.4), metal)
	elif spikes >= 2:
		for i in range(4):
			x = 5.95 + 1.2 * i
			c.box((x, 6.2, 5.7), (x + 0.5, 7.2, 6.4), bright)
			if spikes >= 3:
				c.box((x + 0.1, 6.45, 4.9 if spikes == 3 or i in (1, 2) else 4.3), (x + 0.4, 6.95, 5.7), bright)
	# the wrap round the hand
	for z in (8.7, 10.0):
		c.box((5.55, 3.55, z), (10.45, 8.45, z + 0.9), wrap)
	return c


# ---- the garb: 0-6 the cloth, a-g the binding or sash, h-n a third stuff --------------------------------------------------------------
BROW_WRAP = """
................
................
................
................
...0000000000...
..054444433320..
..0dccdccdccb0..
..044333332210..
..000000000500..
..........0430..
..........0320..
...........0430.
............00..
................
................
................
"""
CHEST_WRAPS = """
................
..000......000..
.05430....03320.
.05443000033320.
.00454444333200.
...0443dc3320...
...05543cc220...
...0334433dc0...
...0554443320...
...0cd3322210...
...05dc443320...
...033cd32210...
...0554443320...
....03322210....
.....000000.....
................
"""
SHIN_WRAPS = """
................
................
....00000000....
...0eddddccb0...
...0554443320...
...0443333220...
...0554004320...
...0cd0..0cb0...
...0550..0430...
...0330..0210...
...0550..0430...
...0dc0..0cb0...
...0330..0210...
...0000..0000...
................
................
"""
FOOT_WRAPS = """
................
................
................
................
................
...0000..0000...
...0540..0430...
...0dc0..0cb0...
...0550..0430...
..03320..03210..
.05dc40..04cb30.
.033330..022210.
.000000..000000.
................
................
................
"""
COWL = """
................
................
......0000......
.....054330.....
....05443320....
...0543003320...
...0430000320...
...0430000220...
...0443003320...
..054443333220..
.05443443322210.
.03322332221110.
..000000000000..
................
................
................
"""
ROBE = """
................
..0000....0000..
.054330..033220.
.05443000033220.
.04443330333220.
.03334433022210.
.02204443330110.
.0110ddccbb0110.
.0000443dc32000.
...0443cb3320...
...0543443220...
..054343432320..
..043333322210..
..032232221210..
..000000000000..
................
"""
TROUSERS = """
................
................
....00000000....
...0ddddcccb0...
...0554443320...
..055443333220..
..054430033220..
..05440..03320..
..05430..03220..
..04430..03220..
..04330..03210..
...0dc0..0cb0...
...0330..0210...
...0000..0000...
................
................
"""
SANDALS = """
................
................
................
................
................
................
...aaaa..aaaa...
...adca..acba...
...aaaa..aaaa...
..adada..acaba..
.adcada..acacba.
.0lkkj0..0kjji0.
.000000..000000.
................
................
................
"""
HEADBAND = """
................
................
................
................
...aaaaaaaaaa...
..afeeeedddcba..
..aeddddccccba..
..adccccbbbbaa..
..aaaaaaaaadaa..
..........adca..
..........acba..
...........adca.
............aa..
................
................
................
"""
JACKET = """
................
..0000....0000..
.055430..044320.
.05543300333320.
.05444430333220.
.04444433033220.
.03304444330220.
.0cb04444330ba0.
.000aeeddcca000.
....addccbba....
....0544dc20....
....0444dc20....
....0433cb20....
.....0332a0.....
......0000......
................
"""
WHITE_TROUSERS = """
................
................
....00000000....
...0555444330...
...0554443320...
...0544433320...
...0544003320...
...0540..0330...
...0540..0320...
...0540..0320...
...0530..0320...
...0dc0..0cb0...
...0440..0330...
...0000..0000...
................
................
"""
CLOTH_SHOES = """
................
................
................
................
................
................
...hhhh..hhhh...
...hlkh..hkjh...
...hkjh..hjih...
..hllkh..hkkjh..
.hlkkjh..hkjjih.
.055440..043320.
.000000..000000.
................
................
................
"""
OCHRE = ramp("1e140a", "3a2814", "5d4320", "83602f", "a67f46", "c7a268", "e6ca98")
BLEACHED = ramp("453b2d", "6b5e48", "918368", "b4a688", "d0c4a8", "e6ddc7", "faf6ea")
UNDYED = ramp("4c4840", "78736a", "a29d92", "c4c0b5", "dcd9cf", "eeece5", "ffffff")
SASH = ramp("33070a", "5d0e12", "8a171a", "b32925", "d1483a", "e87a5f", "fbb99c")
SETS = {
	"fighters_wraps": dict(ramps=(BLEACHED, "leather", "rope"), icons=dict(brow_wrap=BROW_WRAP, chest_wraps=CHEST_WRAPS, shin_wraps=SHIN_WRAPS, foot_wraps=FOOT_WRAPS)),
	"wanderers_robe": dict(ramps=(OCHRE, "leather", "rope"), icons=dict(wanderers_cowl=COWL, wanderers_robe=ROBE, wanderers_trousers=TROUSERS, wanderers_sandals=SANDALS)),
	"sashed_jacket": dict(ramps=(UNDYED, SASH, "black"), icons=dict(sparring_headband=HEADBAND, sashed_jacket=JACKET, sashed_trousers=WHITE_TROUSERS, sparring_shoes=CLOTH_SHOES)),
}
# turns of cloth, bound over one another a little aslant
WOUND = """
4443|44444333|33344433
2232|22332222|22223322
5444|44455444|44444433
4433|33344443|34433333
2322|32222223|22332222
4554|44444554|44455444
3443|44433333|33334433
2223|22322222|32222232
4444|55444444|44544443
3344|33344443|43334433
2222|22222322|22322222
3332|33333222|33322222
"""
WOUND4 = """
4443|4443|3443
2232|2332|2222
5444|4454|4443
4433|3344|3333
2322|3222|2322
4554|4444|4443
3443|4433|3334
2223|2232|2222
4444|5444|4443
3344|3334|3333
2222|2222|2222
3332|3332|2222
"""
CLEAR = "....|....|....\n"


def lines(grid, a, b):
	return "\n".join(kit.rows(grid)[a:b])


WORN = {
	"fighters_wraps": dict(
		head=("""
45544443|44554443|44444433
dccbdccb|dccbdccb|cddcbccd
33332222|33333222|33222222
""", 1), top=None, body=WOUND, arm=(CLEAR * 5 + lines(WOUND4, 5, 12)), feet=lines(WOUND4, 6, 12),
		leg="""
eddd|eddc|dddc
4443|4443|3443
4433|4433|3332
4332|4332|3332
""" + lines(WOUND4, 4, 12), waist="""
4443|44444333|33344433
eddc|eddffddc|dddddccc
bbbb|bbbccbbb|bbbbbbbb
3332|33333222|33322222
""", shoulders="4", sole="2"),
	"wanderers_robe": dict(
		head=("""
45443443|44555443|34443433
44333332|45444332|33433332
4333332c|c......b|33333222
4433322c|c......b|33233232
4333322b|b......b|33232232
4433222b|b......b|32232222
43332222|bb....bb|32222222
33222211|2bbbbbb2|22222211
""", 0), top=["34444433"] * 2 + ["45444333"] * 5 + ["44555433"], body="""
4443|44333444|34443433
4433|44433443|33433332
4332|44443342|33433332
4332|34444332|33332332
4332|33444332|33432332
3332|33344332|33332322
3322|33334432|33332322
nmlk|nmllmlkk|mlklmlkk
jkji|jkkjkjji|jkjijkii
4332|43343322|33433222
3322|43433232|33332322
3221|32322222|32232221
""", arm="""
5444|4443|3444
4443|4433|3443
4433|4432|3343
4433|4332|3333
4432|4332|3332
4332|4332|3332
4432|4322|3322
4332|4332|3322
4432|4332|3322
4332|3322|3222
3322|3322|3222
2211|2211|2111
""", feet="""
....|....|....
dccb|dccb|cbbb
....|.cb.|....
dccb|cdcb|cbbb
.cb.|dccb|....
lkkj|lkkj|kjji
""", leg="""
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
4432|4432|3332
4332|4332|3332
4332|4322|3322
4332|4322|3322
3322|3322|3222
dccb|dccb|cbbb
3322|3322|2222
2211|2211|1111
""", waist="""
4433|44433332|33333332
mlkk|mlkllkkk|llkklkjj
jkji|jkkjkjji|jkjijkii
3322|33333322|33332222
""", shoulders="4", sole="i"),
	"sashed_jacket": dict(
		head=("""
eeedeedd|eeeeeddd|eddeeddd
ddddcccc|deedddcc|dddccccc
bbbbbbbb|cbbbbbbb|bbbbbbbb
""", 1), top=None, body="""
5554|55444455|44554444
5544|55544454|44454443
4443|45554544|44444433
4443|44555443|44444433
4433|44455443|34444433
4433|44445543|34444333
4333|44444553|34443333
4333|34444443|33443332
eedd|eeeedddd|eedddddc
ddcc|dddddccc|dddccccc
cbbb|cccbbbbb|ccbbbbbb
3332|33333332|33333322
""", arm="""
5554|5554|4555
5544|5544|4554
4443|4444|4443
4443|4443|3443
4433|4443|3443
4433|4433|3433
4333|4433|3333
4333|4333|3333
4333|4333|3332
eddc|eddc|dcbb
....|....|....
....|....|....
""", feet="""
....|....|....
....|....|....
lkkj|lkkj|kjji
kjji|lkji|jjii
kjji|kkji|jiih
4443|5443|3332
""", leg="""
5554|5554|4555
5544|5544|4554
5443|4443|4443
4443|4443|4443
4443|4443|3443
4433|4443|3433
4433|4433|3433
4433|4433|3333
4333|4433|3333
eddc|eddc|dcbb
4333|4333|3332
3322|3332|3222
""", waist="""
4443|44444433|44444433
4433|44444433|34444333
3333|44433333|33333332
3322|33333322|33332222
""", shoulders="5", sole="3"),
}


def wraps_raised():
	s = Raised(64, 64)
	for x, y, tall, tilt in ((-1.8, -4.8, 6, 12), (0.6, -4.8, 4, -10)):
		s.box("head", "head", (0, 0, 0), (2, tall, 1), cloth(0, mid=4), pivot=(x, y, 4.7), rot=(16, 0, tilt))
	s.box("head", "head", (-1.5, -6, 4.8), (3, 2, 1), solid(0, mid=4), grow=0.1)
	# an end hanging at the hip
	s.box("chest", "body", (2.2, 9.6, -3.4), (2, 7, 1), cloth(0, mid=4), rot=(0, 0, -5))
	s.box("chest", "body", (1.6, 9, -3.6), (3, 2, 1), solid(1, mid=4), grow=0.05)
	# a cord from shoulder to hip
	s.box("chest", "body", (-6.6, -0.5, -3.45), (13, 1, 1), art(rest=lambda f, x, y, w, h: "ed"[x % 2]), pivot=(0, 5, 0), rot=(0, 0, 42), grow=-0.1)
	return s


def robe_raised():
	s = Raised(128, 64)
	coat = cloth(0, fold=4)
	# the cowl: deep folds round the neck, the hood's point behind
	s.box("chest", "body", (-5, -1.6, -3.2), (10, 3, 6), cloth(0, fold=5), grow=0.65)
	s.box("head", "head", (-3.5, -1.5, 0), (7, 5, 3), coat, pivot=(0, -6.8, 3.4), rot=(-18, 0, 0), grow=0.25)
	s.box("head", "head", (-2, -1, 0), (4, 3, 3), coat, pivot=(0, -6, 6), rot=(-44, 0, 0), grow=0.1)
	s.box("head", "head", (-4.5, -9.2, -5.7), (9, 1, 1), solid(0, mid=4), grow=0.25)
	# wide sleeves and long skirts
	s.box("chest", "right_arm", (-3.5, 4, -2.5), (5, 6, 6), coat, grow=0.4)
	s.box("chest", "right_leg", (-2.55, -0.6, -2.5), (5, 9, 5), coat, grow=0.45)
	# a rope belt's knot and its two ends
	s.box("chest", "body", (-1.5, 6.6, -4), (3, 2, 1), solid(2, mid=4), grow=0.1)
	for x, tall in ((-1.2, 7), (0.4, 5)):
		s.box("chest", "body", (x, 8.4, -3.9), (1, tall, 1), art(rest=lambda f, x, y, w, h: "j" if y == h - 1 else "lk"[y % 2]), grow=-0.1)
	# a straw hat slung on the back
	s.box("chest", "body", (-5.5, -5.5, 0), (11, 11, 1), art(back=["...kllllk..."[:11], ".kllmmmlkj."] + ["klllmmmlkkj"] * 7 + [".jkkkkkkji.", "...jjjii..."], rest=solid(2)), pivot=(0, 5.6, 3.7), rot=(6, 0, 12))
	s.box("chest", "body", (-3, -3, 1), (6, 6, 1), solid(2, mid=4), pivot=(0, 5.6, 3.7), rot=(6, 0, 12))
	s.box("chest", "body", (-1.5, -1.5, 2), (3, 3, 1), solid(2, mid=5), pivot=(0, 5.6, 3.7), rot=(6, 0, 12))
	return s


def jacket_raised():
	s = Raised(128, 64)
	band = cloth(1, mid=3)
	for x, tall, tilt in ((-1.8, 7, 14), (0.4, 5, -10)):
		s.box("head", "head", (0, 0, 0), (2, tall, 1), band, pivot=(x, -5.6, 4.7), rot=(18, 0, tilt))
	s.box("head", "head", (-1.5, -6.6, 4.8), (3, 2, 1), solid(1, mid=4), grow=0.1)
	# the lapels, one over the other, and the jacket's skirt
	s.box("chest", "body", (-1, -0.4, -3.6), (2, 9, 1), solid(0, mid=5, low=3), pivot=(2.6, 0, 0), rot=(0, 0, 24), grow=-0.05)
	s.box("chest", "body", (-1, -0.4, -3.5), (2, 5, 1), solid(0, mid=4, low=3), pivot=(-2.6, 0, 0), rot=(0, 0, -24), grow=-0.05)
	s.box("chest", "right_leg", (-2.5, -0.8, -2.5), (5, 4, 5), cloth(0, mid=4, fold=5), grow=0.45)
	# the sash: wound thick, knotted at the hip, its ends hanging
	s.box("chest", "body", (-4.5, 7.7, -2.5), (9, 3, 5), art(rest=lambda f, x, y, w, h: "edc"[y] if f not in ("top", "bottom") else "c"), grow=0.65)
	s.box("chest", "body", (1.4, 7.8, -4.2), (3, 3, 1), solid(1, mid=4), grow=0.1)
	s.box("chest", "body", (0, 0, 0), (2, 8, 1), band, pivot=(1.4, 10.2, -4.1), rot=(-4, 0, 6))
	s.box("chest", "body", (0, 0, 0), (2, 6, 1), band, pivot=(3, 10.2, -4), rot=(-4, 0, -10))
	return s


RAISED = {"fighters_wraps": wraps_raised, "wanderers_robe": robe_raised, "sashed_jacket": jacket_raised}


def look(name):
	w, rs = WORN[name], SETS[name]["ramps"]
	a, b = Sheet(*rs), Sheet(*rs)
	a.strip("head", w["head"][0], top=w["head"][1])
	if w["top"]:
		a.cap("head", w["top"])
	a.strip("body", w["body"]).cap("body", [w["shoulders"] * 8] * 4, [w["sole"] * 8] * 4)
	a.strip("arm", w["arm"])
	if "...." not in kit.rows(w["arm"])[0]:
		a.cap("arm", [w["shoulders"] * 4] * 4)
	a.strip("leg", w["feet"], top=6).face("leg", "bottom", [w["sole"] * 4] * 4)
	b.strip("leg", w["leg"]).strip("body", w["waist"], top=8)
	return a, b, RAISED[name](), rs


# ---- the skill icons: 0-6 stone or flesh of light, a-g the force's gold ------------------------------------------------------------------
FORCE = ramp("4a2f08", "7d5512", "b5842a", "deb452", "f7dc86", "fff1bd", "ffffff")
STONE_HAND = ramp("1d1d20", "3b3b3f", "5a5b5e", "7a7b7c", "9a9b9a", "bbbcb8", "e0e0da")
SKIN = ramp("3e2012", "693a22", "925637", "b97a52", "d79c70", "edbf95", "fde2c2")
FIST = [
	"..00000000..",
	".0545445430.",
	"054454453430",
	"054354353420",
	"043343342320",
	"000000004320",
	"055444430320",
	"054443320220",
	".0333333210.",
	"..000000000.",
]


def stone_fists():
	p = Pic(STONE_HAND, FORCE)
	p.ring("b", 8, 8.5, 7, 1.2, 200, 340).ring("d", 8, 8.5, 7, 0.9, 215, 320)
	p.stamp(2, 5, FIST)
	p.dots("1", (5, 6), (5, 7), (6, 8), (10, 11), (11, 12)).dots("e", (4, 7))
	return p.image()


def rushing_fists():
	p = Pic(SKIN, FORCE)
	for y, x0, w in ((3.5, 2, 1.0), (6.5, 0.5, 1.6), (9.5, 1.5, 1.2), (12.5, 0.8, 1.6)):
		p.line("c", x0, y, 8, y, 0.4, w + 0.6).line("e", x0 + 1.5, y, 8, y, 0.3, w * 0.8)
	p.stamp(4, 3, FIST)
	return p.image()


def great_palm():
	p = Pic(SKIN, FORCE)
	p.ring("b", 8, 8, 7.2, 1.3).ring("d", 8, 8, 7.2, 1.0, 180, 330).ring("c", 8, 8, 7.2, 1.0, 20, 120)
	p.stamp(3, 1, [
		"....0.0...",
		"..0040400.",
		"..0540540.",
		"000540540.",
		"054543542.",
		"054543542.",
		"0545444420",
		"0544444420",
		"0544334420",
		".054444320",
		"..0444320.",
		"..0433210.",
		"...00000..",
	])
	p.dots("e", (7, 9), (8, 9)).dots("f", (7, 8))
	return p.image()


def binding_light():
	p = Pic(FORCE, FORCE)
	p.ring("2", 8, 8, 6.4, 1.1, ry=2.8).ring("4", 8, 8, 6.4, 0.9, 30, 150, ry=2.8)
	p.poly("3", [(8, 0.8), (9.4, 6.2), (15, 8), (9.4, 9.8), (8, 15.2), (6.6, 9.8), (1, 8), (6.6, 6.2)])
	p.disc("4", 8, 8, 3).disc("5", 7.7, 7.7, 2.2).disc("6", 7.5, 7.5, 1.3)
	p.dots("6", (7, 3), (7, 4), (3, 7), (4, 7)).dots("4", (3, 3), (12, 12), (12, 3), (3, 12))
	p.outline(only="3456")
	return p.image()


def sphere():
	p = Pic(FORCE)
	p.line("2", 7, 9, 17, -1, 5, 5.6).line("3", 7, 9, 17, -1, 3.8, 4.2).line("5", 7, 9, 17, -1, 2.4, 2.6).line("6", 7, 9, 17, -1, 1.2, 1.4)
	p.disc("1", 5.6, 10.4, 5.2).disc("2", 5.6, 10.4, 4.6).disc("3", 5.4, 10.2, 3.8).disc("4", 5, 9.8, 2.9).disc("5", 4.7, 9.5, 2).disc("6", 4.4, 9.2, 1.2)
	p.outline("0").dots("5", (1, 4), (3, 2), (13, 13), (15, 10)).dots("3", (0, 7), (11, 15))
	return p.image()


SKILLS = {"stone_fists": stone_fists, "rushing_fists": rushing_fists, "great_palm": great_palm, "binding_light": binding_light, "sphere": sphere}


def knuckles_icon(name):
	g = [list(r) for r in kit.rows(PLAIN)]
	patch = RIDGE[name]
	for j, line in enumerate(patch):
		for i, ch in enumerate(line):
			if ch != ".":
				g[4 - len(patch) + j][2 + i] = ch
	stuff, wrap = MAKES[name]
	return draw(["".join(r) for r in g], stuff, "gold", wrap)


def build():
	out, table = {"knuckles": [], "icons": [], "worn": [], "skills": []}, {}
	for name, (stuff, wrap) in MAKES.items():
		img = knuckles_icon(name)
		kit.item(name, img)
		shape = fist(SPIKES[name])
		tex = shape.texture(stuff, "gold", wrap)
		shape.write(name + "_shape", DISPLAY)
		kit.held_texture(name, tex, name + "_shape")
		out["knuckles"].append((name, img, shape.elements, tex))
	for name, d in SETS.items():
		a, b, shape, ramps = look(name)
		kit.equipment(name, a, b)
		shape.write(name)
		out["worn"].append((name, a.img, b.img, shape, shape.write_texture(name, *ramps)))
		for piece, grid in d["icons"].items():
			img = draw(grid, *ramps)
			kit.item(piece, img)
			table[piece] = (name, name)
			out["icons"].append((piece, img))
	for name, fn in SKILLS.items():
		img = fn()
		kit.spell("force_" + name, img)
		out["skills"].append((name, img))
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the Way of Force's gear")

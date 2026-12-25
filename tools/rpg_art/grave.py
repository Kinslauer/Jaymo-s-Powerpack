"""The grave knight's things (RPG classes K11, K0, K2 and the skills): grave plate unfinished and in its three finishes (blood, frost,
plague), the grave altar, the carving stone and the ten grave skill icons.

    python3 -m tools.rpg_art.grave
"""
from __future__ import annotations

import math
import os

from . import kit
from .kit import Pic, Raised, art, cloth, draw, ramp, solid

GRAVE = ramp("0b0c10", "1a1c23", "2c303a", "424854", "5c6470", "7f8893", "b6bec7")
SHROUD = ramp("08070a", "131117", "1f1c25", "2e2a35", "403b48", "57515f", "777080")
FINISH = {
	"grave": ramp("131319", "23232c", "373844", "4e505e", "6b6e7d", "9094a2", "c5c9d2"),
	"grave_blood": ramp("26040a", "4a0810", "780f18", "a81a22", "d43632", "f0705a", "ffc7ae"),
	"grave_frost": ramp("0f2c42", "1d5273", "3580a6", "58b0cf", "8fd9ec", "c9f3fa", "ffffff"),
	"grave_plague": ramp("172007", "2c3d0d", "4a6315", "6e8f22", "9cbd3c", "cbe272", "f6fcc8"),
}
SET = {"grave": "grave_plate", "grave_blood": "grave_blood", "grave_frost": "grave_frost", "grave_plague": "grave_plague"}

# 0-6 grave iron, a-g the finish's inlay, h-n the shroud, A-G bone
HELM = """
...0...00...0...
..050.0450.040..
..054045540330..
..055555444330..
..0deedddccb20..
..054444433320..
..040f0440f020..
..040004400020..
..054440044320..
...0404040320...
...0404040310...
....00000000....
................
................
................
................
"""
CUIRASS = """
................
.0000......0000.
055540....044320
0554430000433320
0deedc0440ddccb0
0443204545022210
.000.0545430.000
...045fee4320...
...0543de2320...
...0ddedccbb0...
....05444320....
....0dedccb0....
....04433210....
.....000000.....
................
................
"""
GREAVES = """
................
................
...0000000000...
...0deeddccb0...
...0554443320...
...0544333220...
...0554004320...
..05550..04430..
..05fe0..0ed30..
...0440..0320...
...0550..0430...
...0540..0320...
...0430..0210...
...0000..0000...
................
................
"""
SABATONS = """
................
................
................
...0000..0000...
..05540..04430..
...0ed0..0dc0...
...0550..0430...
...0540..0320...
...0550..0430...
..05430..03420..
.0deed0..0ddcb0.
0554330..0443320
0000000..0000000
................
................
................
"""
PIECES = {"helm": HELM, "cuirass": CUIRASS, "greaves": GREAVES, "sabatons": SABATONS}
# what a finish adds to an icon: (x, y, rows)
PLUS = {
	"grave_blood": {"helm": [(4, 5, ["e..d.d", "d....c"]), (5, 12, ["d.c"])], "cuirass": [(2, 5, ["e"]), (6, 10, ["e..d", "...c"]), (12, 5, ["d"])], "greaves": [(5, 4, ["e", "d"]), (10, 9, ["d"])],
		"sabatons": [(4, 6, ["e"]), (11, 6, ["d", "c"])]},
	"grave_frost": {"helm": [(2, 0, [".g..", "gfe.", ".e.."]), (6, 0, [".gf."]), (11, 0, [".f.", ".e."])], "cuirass": [(1, 0, ["g.f", "fee"]), (12, 0, ["f.e", "edd"]), (4, 12, ["f.e.e.d."])],
		"greaves": [(4, 12, ["fe"]), (10, 12, ["ed"])], "sabatons": [(1, 10, ["f"]), (14, 10, ["e"])]},
	"grave_plague": {"helm": [(10, 2, ["ed", "dc"]), (3, 9, ["e"]), (4, 5, ["f"])], "cuirass": [(2, 2, ["fe", "ed"]), (13, 3, ["e"]), (9, 10, ["e", ".", "e"]), (6, 12, ["f"])], "greaves": [(4, 4, ["fe", "d."]), (11, 10, ["e"])],
		"sabatons": [(4, 7, ["e"]), (3, 10, [".f"]), (12, 9, ["e"])]},
}
WORN = dict(
	head="""
45544333|45544333|44443333
eddddccc|eedeeddc|ddddcccb
44443322|40000003|44333332
44433322|0ff00fe0|43333322
44333222|44400443|33333222
43333222|44000433|33332222
33322221|3e2e2d23|33222221
22222111|22222211|22222111
""", top=["44444443", "4555dd43", "4554dd33", "4444dd33", "4444dd33", "4444dd33", "4444dd33", "33333332"], body="""
5554|45555543|44554443
4443|44444443|44444433
4433|45444433|44444433
4433|45e44d33|34444432
4433|44d44c33|34444433
4332|444dc433|34434332
eddc|44444433|3dddddc2
4332|44444332|33433322
4332|44443332|33333322
jjii|kkjjjjii|jjjjiiih
4332|44433332|33333222
2221|33222221|22222211
""", arm="""
5554|5554|4544
5443|5443|4443
4433|4433|3443
4332|4432|3332
kjji|kjji|jiih
jiih|jiih|ihih
kjji|kjji|jiih
eddc|eddc|dddc
5443|5544|4433
4332|4432|3332
3322|3322|2222
2211|2211|1111
""", feet="""
eddc|eddc|dddc
4443|5554|4333
4332|4443|3322
3322|4332|2222
4333|5443|3222
1111|2211|1111
""", leg="""
5544|5554|4444
4443|4443|3433
4332|4433|3332
4332|4432|3322
eddc|eddc|jiih
4543|5665|ihih
4432|4fe3|jiih
3322|4332|ihih
4433|4543|3332
4332|4432|3322
3322|3332|2222
2211|2221|1111
""", waist="""
4433|44433332|33333322
eddc|eedffddc|dddddccc
jjih|kjjiijih|jjiijiih
iihh|jiihhiih|iihhiihh
""", shoulders="4", sole="1")


def shape_of(finish):
	s = Raised(128, 128)
	plate, inlay, bone = solid(0, top=5, mid=4, low=1), solid(1, top=5, mid=4, low=2), solid(3, mid=4, low=2)

	def edged(f, x, y, w, h):
		if f in ("front", "back", "left", "right") and y == h - 1:
			return "e" if x == 0 else "c" if x == w - 1 else "d"
		return plate(f, x, y, w, h)
	# the helm: a skull's face beaten into iron, a ridge over it, a crown of blunt spikes
	s.box("head", "head", (-4.5, -9.4, -5.9), (9, 3, 1), edged, grow=0.25)
	s.box("head", "head", (-4, -3.9, -5.9), (8, 4, 1), art(front=["54400443", "44433432", "04040402", ".4.4.3.."], rest=plate), grow=0.2)
	s.box("head", "head", (-4.9, -6.4, -5.8), (1, 5, 3), plate, grow=0.05, pair="x")
	s.box("head", "head", (-0.5, -6.6, -6.2), (1, 3, 1), plate)
	for x, tall in ((-4.4, 3), (-1.9, 4)):
		s.box("head", "head", (x, -9 - tall, -5.4), (1, tall, 1), plate, pair="x", grow=0.05)
	s.box("head", "head", (-5.2, -11.4, -0.6), (1, 3, 1), plate, pair="x", grow=0.05)
	# pauldrons: a broad cap, a lame below it, a spike standing off it
	s.box("chest", "right_arm", (-4.8, -3.8, -3), (6, 4, 6), edged, grow=0.45)
	s.box("chest", "right_arm", (-4.4, 0.8, -2.5), (5, 2, 5), edged, grow=0.4)
	s.box("chest", "right_arm", (-0.5, -4, -0.5), (1, 4, 1), plate, pivot=(-3.6, -4, 0), rot=(0, 0, -34), grow=0.1)
	# a gorget, a skull at the breast, a ragged tabard and half cape
	s.box("chest", "body", (-4.5, -1.3, -2.5), (9, 2, 5), edged, grow=0.7)
	s.box("chest", "body", (-1.5, 2.2, -4), (3, 4, 1), art(front=["454", "0e0", "434", "202"], rest=plate), grow=0.15)
	s.box("chest", "body", (-2.5, 11.4, -3.6), (5, 8, 1), art(front=["dddcc", "lkjki", "kjkji", "kjjji", "jkjih", "jijih", "j.ji.", "..i.."], rest=cloth(2, mid=3)), grow=0.05)
	s.box("chest", "body", (-4.5, 0.8, 2.9), (9, 15, 1), art(back=["ddddddccc", "lkjkkjkji", "kkjkkjkji", "kjjkjjkji", "kjjkjjjih", "kjjkjjjih", "jjikjijih", "jjijjijih", "jiijjijih", "jiijiijih", "jihjiiihh", "ji.jii.hh", "i..jih.h.", "i...i..h.", "....h...."],
		front=["hhhhhhhhh"] * 11 + ["hh.hhh.hh", "h..hhh.h.", "h...h..h.", "....h...."], rest=lambda *a: "."), rot=(4, 0, 0), grow=0.2)
	# a fauld, knees and toe caps
	s.box("chest", "right_leg", (-2.8, -0.7, -2.5), (5, 4, 5), edged, grow=0.45)
	s.box("legs", "right_leg", (-2, 4.2, -3.5), (4, 3, 1), art(front=["5554", "4fe3", "3332"], rest=plate), grow=0.25)
	s.box("feet", "right_leg", (-2.5, 10.2, -4.4), (5, 2, 2), edged, grow=0.1)
	if finish == "grave_blood":
		# blades along the shoulders and forearms, and a heart's red light in the breast
		for z in (-2.2, 0, 2.2):
			s.box("chest", "right_arm", (-1, -2.6, -0.5), (1, 3, 1), inlay, pivot=(-4.9, -2.2, z), rot=(0, 0, -52), grow=0.05)
		s.box("chest", "right_arm", (-5, 4, -0.5), (1, 5, 1), art(side=["f", "e", "e", "d", "c"], front=["f", "e", "e", "d", "c"], rest=inlay), rot=(0, 0, 0), grow=0.1)
		s.box("head", "head", (-3.4, -1, -6.5), (1, 3, 1), inlay, pair="x", grow=-0.15)
	elif finish == "grave_frost":
		# ice grown over the crown and shoulders, icicles under them
		for x, y, z, tall, tilt in ((-3.2, -9.6, -5.6, 5, -10), (-0.6, -9.8, -5.8, 6, 4), (2.4, -9.6, -5.6, 5, 14)):
			s.box("head", "head", (-0.5, -tall, -0.5), (1, tall, 1), inlay, pivot=(x + 0.5, y, z), rot=(6, 0, tilt), grow=0.2)
		for x, z, tall, tilt in ((-3.8, -1.8, 5, -30), (-1.8, 0.2, 4, -10), (-4, 1.6, 4, -38)):
			s.box("chest", "right_arm", (-1, -tall, -1), (2, tall, 2), inlay, pivot=(x, -3.6, z), rot=(0, 24, tilt), grow=-0.1)
		for x, z, tall in ((-4.6, -2.4, 3), (-4.8, 0, 4), (-4.6, 2.2, 2)):
			s.box("chest", "right_arm", (x, 0.6, z), (1, tall, 1), art(rest=lambda f, i, y, w, h: "gfedd"[min(4, y + (f != "front"))]), grow=-0.1)
	elif finish == "grave_plague":
		# swellings on the plate, a mask's filter under the helm, flasks at the belt
		for x, y, z, r in ((-5.6, -3.2, -2.4, 2), (-3.4, -5.4, 0.8, 2), (-5.4, -0.6, 1.4, 1)):
			s.box("chest", "right_arm", (x, y, z), (r, r, r), art(top=["g" * r] * r, rest=inlay), grow=0.15)
		s.box("head", "head", (2.6, -11, -1.5), (3, 3, 3), art(top=["fgf", "gfe", "eed"], rest=inlay), grow=0.05)
		s.box("head", "head", (3.8, -8.4, 1.6), (2, 2, 2), inlay)
		s.box("head", "head", (-1.5, -2.6, -8), (3, 3, 2), art(front=["454", "3d3", "232"], rest=plate), grow=0.05)
		for x in (-4, -2, 2.6):
			s.box("chest", "body", (x, 9.8, -4.2), (1, 3, 1), art(front=["l", "f", "d"], side=["k", "e", "c"], rest=inlay), grow=0.2)
	return s


# ---- the skill icons: 0-6 the way's colour, a-g steel, A-G bone, h-n the shroud ---------------------------------------------------------
BLOOD, FROST, PLAGUE = FINISH["grave_blood"], FINISH["grave_frost"], FINISH["grave_plague"]
SOUL = ramp("170a26", "321650", "55287f", "7d43ad", "a86dd4", "d0a4ee", "f6e6ff")
SKULL = [
	"..00000..",
	".0EFFEDB.",
	"0EGFEEDCB",
	"0FEEEDDCB",
	"0E00E00CB",
	"0D00D00BB",
	".0DD0DCB.",
	"..0D0C0..",
	"..0B0B0..",
]
SWORD = [
	"............aaa",
	"...........afga",
	"..........afgda",
	".........afgda.",
	"........afgda..",
	".......afgda...",
	"......afgda....",
	".aa..afgda.....",
	".aeaafgda......",
	"..aeafda.......",
	"...aeea........",
	"..ahaaea.......",
	".alha.aea......",
	"alha...aa......",
	"aha............",
]


def pic(way):
	return Pic(way, "steel", "leather", "bone")


def heartblow():
	p = pic(BLOOD)
	p.stamp(1, 0, SWORD)
	p.poly("3", [(3.6, 7), (6.4, 10.4), (6.8, 13), (5, 15.2), (2.4, 15.2), (0.8, 13), (1.2, 10.4)]).shade("3").outline(only="123456")
	p.dots("5", (2, 11), (2, 12)).dots("6", (2, 12))
	p.dots("3", (12, 6), (9, 10)).dots("4", (12, 5), (9, 9))
	return p.image()


def bloodtide():
	p = pic(BLOOD)
	p.fill("2", lambda x, y: y > 8.6 + 1.5 * math.sin(x * 0.8 + 0.6)).fill("3", lambda x, y: y > 10 + 1.4 * math.sin(x * 0.8 + 0.2) and y < 14)
	p.fill("4", lambda x, y: 0 <= y - (8.6 + 1.5 * math.sin(x * 0.8 + 0.6)) < 1.1)
	for x, y in ((3, 1), (8, 3), (12, 0)):
		p.stamp(x - 1, y, [".0.", "040", "053", "032", ".0."]).dots("5", (x, y + 1))
	p.outline("0", only="4")
	return p.image()


def bone_rend():
	p = pic(BLOOD)
	p.stamp(0, 1, ["..000.........", ".0FGE0........", "0FGFED0.......", "0EFEDCB0......", ".0EDEDCB0.....", "..00DEDCB0....", "....0DEDCB0...", ".....0DEDCB000", "......0DEDEFE0", ".......0DEGFED", ".......0EFEDCB", ".......0DDCCB0", "........00000."])
	p.line("2", 14.5, 0.8, 4, 14.8, 1.9, 1.2).line("5", 14.5, 0.8, 4, 14.8, 0.9, 0.4)
	p.dots("3", (13, 6), (2, 11), (9, 14)).dots("4", (3, 12), (12, 5))
	return p.image()


def call():
	p = Pic(SOUL, "steel", "leather", "bone")
	p.stamp(0, 3, SKULL)
	for r, letter in ((4.6, "5"), (7.2, "4"), (9.8, "3")):
		p.ring(letter, 7, 9, r, 1.3, -42, 42)
	p.outline("0", only="345")
	return p.image()


def grip():
	p = Pic(SOUL)
	p.path("2", [(15.6, 0.6), (12, 3), (10.6, 6)], 2.2, 3.4).path("4", [(15.6, 0.6), (12, 3), (10.6, 6)], 1, 1.6)
	p.stamp(1, 4, [
		"....000.00...",
		"...045403300.",
		"..0454340430.",
		".00454344430.",
		"0430444443320",
		"0542044443320",
		"0430.04433220",
		"030..0333220.",
		".0...0300200.",
		"....0430020..",
		"....030.030..",
		".....0...0...",
	])
	return p.image()


def plague_burst():
	p = Pic(PLAGUE)
	for a in range(0, 360, 45):
		c, s = math.cos(math.radians(a + 10)), math.sin(math.radians(a + 10))
		p.line("3", 8, 8, 8 + c * 6.8, 8 + s * 6.8, 2.6, 0.8)
		p.disc("4", 8 + c * 6.6, 8 + s * 6.6, 1.0)
	p.disc("3", 8, 8, 4.4).disc("4", 7.6, 7.6, 3.4).disc("5", 7.2, 7, 2).shade("3").outline()
	p.dots("2", (9, 9), (10, 8), (8, 10), (9, 6)).dots("6", (6, 6), (7, 6), (6, 7))
	return p.image()


def rime_blow():
	p = pic(FROST)
	p.stamp(1, 0, SWORD)
	p.poly("4", [(8.4, 3.4), (12.6, 1.2), (15.4, 5), (13.4, 9.4), (8.4, 10.6), (5.4, 7.2)]).shade("4").outline(only="123456")
	p.line("6", 8, 8.4, 13.4, 3, 1.0).dots("6", (8, 5), (9, 4)).dots("3", (11, 8), (12, 7), (7, 8))
	return p.image()


def winter_breath():
	p = Pic(FROST)
	p.poly("2", [(1, 7), (15.6, 0.6), (15.6, 15.4), (1, 9)]).poly("3", [(1.6, 7.4), (15.6, 2.4), (15.6, 13.6), (1.6, 8.8)]).poly("4", [(2, 7.6), (15.6, 5), (15.6, 11), (2, 8.6)])
	p.line("6", 1.5, 8, 12, 8, 1.6, 0.8)
	p.outline("0")
	for x, y in ((12, 3), (9, 6), (13, 7), (11, 11), (14, 12)):
		p.dots("6", (x, y)).dots("5", (x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))
	return p.image()


def cold():
	p = Pic(FROST)
	p.ring("2", 8, 8, 6.9, 1.6).ring("4", 8, 8, 6.9, 1.2, 150, 330).ring("3", 8, 8, 6.9, 1.2, 330, 510)
	for a in range(0, 180, 60):
		c, s = math.cos(math.radians(a + 30)), math.sin(math.radians(a + 30))
		p.line("5", 8 - c * 4.4, 8 - s * 4.4, 8 + c * 4.4, 8 + s * 4.4, 1.1)
	p.disc("6", 8, 8, 1.3)
	for a in range(0, 360, 60):
		c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
		p.dots("4", (int(8 + c * 3.2), int(8 + s * 3.2)))
	return p.image()


def ghoul():
	p = Pic(PLAGUE, "steel", "darkwood", "bone")
	p.stamp(3, 0, SKULL)
	p.dots("4", (6, 4), (9, 4), (6, 5), (9, 5)).dots("6", (6, 4), (9, 4))
	p.stamp(0, 9, ["....0E0..0D0....", "0E0.0E0000D0.0D0", "0E0E0EEEDDC0DC00", ".0EDDDDCCCCBBB0.", "hhhhhhhhhhhhhhhh", "hkljkkjjikjjiijh", "hjikjiijihjiihih"])
	return p.image()


SKILLS = {f.__name__: f for f in (heartblow, bloodtide, bone_rend, call, grip, plague_burst, rime_blow, winter_breath, cold, ghoul)}

# ---- the blocks -----------------------------------------------------------------------------------------------------------------------
BLACKSTONE = ramp("0f0d12", "1b181f", "28242d", "37323d", "47414e", "5c5563", "7b7383")
ALTAR_TOP = """
1222222222222221
2433344333343332
2343333aa3333422
23333abddba33332
233abb3443bba332
23ab33443333ba32
233b34bbbb43b332
24ad3bffeeb3da32
23ad3bfeedb3da32
233b34bbbb43b332
23ab34333343ba32
233abb3333bba332
23333abddba33332
2343333aa3333322
2433343333343232
1222222222222221
"""
ALTAR_SIDE = """
4555554545554443
3444443344444332
1111111111111111
0012222222222100
0013433443343100
00133abddba33100
00133adeeda33100
00133abddba33100
0013334334333100
1222222222222221
4544554445445443
3343344333443332
1111111111111111
1111111111111111
1111111111111111
1111111111111111
"""
CARVE_TOP = """
2222222222222222
2333333333333332
2354445444544432
2344544444445432
2344411111144432
2341122222211432
2344411111144432
2344544445444432
2354444444445432
234h444544444432
23hklm44544fe432
2344hjkl44fged32
23454hh444eed432
2344444445444432
2333333333333332
2222222222222222
"""
CARVE_SIDE = """
2222222222222222
2222222222222222
2222222222222222
2222222222222222
2222222222222222
2222222222222222
2455545555455542
2344434444344432
2111111111111112
2133433343334312
2134443444334312
2133333433333312
2133433344333212
2344344434444332
2333333333333322
2111111111111112
"""


def blocks():
	soul = ramp("1a0b2b", "331552", "522482", "7a3eb2", "a669dc", "d3a4f5", "f7e8ff")
	top, side = draw(ALTAR_TOP, BLACKSTONE, soul), draw(ALTAR_SIDE, BLACKSTONE, soul)
	kit.save(top, kit.KINGDOMS, "textures", "block", "grave_altar_top.png")
	kit.save(side, kit.KINGDOMS, "textures", "block", "grave_altar_side.png")
	ctop, cside = draw(CARVE_TOP, "stone", "steel", "wood"), draw(CARVE_SIDE, "stone")
	kit.save(ctop, kit.KINGDOMS, "textures", "block", "carving_stone_top.png")
	kit.save(cside, kit.KINGDOMS, "textures", "block", "carving_stone_side.png")

	def tier(frm, to, row, below, cull):
		"""One course of a block: its sides from rows row.. of the side picture, its top from the top picture."""
		x0, y0, z0 = frm
		x1, y1, z1 = to
		uv = [x0, row, x1, row + y1 - y0]
		out = {f: {"texture": "#side", "uv": uv} for f in ("north", "south", "west", "east")}
		out["up"] = {"texture": "#top", "uv": [x0, z0, x1, z1]}
		out["down"] = {"texture": "#bottom", "uv": [x0, z0, x1, z1]}
		if cull:
			for f in ("north", "south", "west", "east"):
				out[f]["cullface"] = f
		if below:
			out["down"]["cullface"] = "down"
		return {"from": list(frm), "to": list(to), "faces": out}
	block = lambda name, elements: kit.dump(os.path.join(kit.KINGDOMS, "models", "block", name + ".json"), {"parent": "minecraft:block/block", "textures": {
		"particle": f"{kit.NS}:block/{name}_side", "side": f"{kit.NS}:block/{name}_side", "top": f"{kit.NS}:block/{name}_top", "bottom": f"{kit.NS}:block/{name}_side"}, "elements": elements})
	# the altar: a slab on a narrower pier on a plinth; the carving stone: a slab with a foot
	plinth = tier((0, 0, 0), (16, 3, 16), 10, True, True)
	plinth["faces"]["up"] = {"texture": "#side", "uv": [0, 13, 16, 16]}
	pier = tier((2, 3, 2), (14, 9, 14), 3, False, False)
	del pier["faces"]["up"], pier["faces"]["down"]
	block("grave_altar", [plinth, pier, tier((0, 9, 0), (16, 12, 16), 0, False, True)])
	block("carving_stone", [tier((2, 0, 2), (14, 7, 14), 9, True, False), tier((1, 7, 1), (15, 10, 15), 6, False, False)])
	return [("grave altar top", top), ("grave altar side", side), ("carving stone top", ctop), ("carving stone side", cside)]


def build():
	out, table = {"icons": [], "worn": [], "skills": []}, {}
	for finish, inlay in FINISH.items():
		ramps, name = (GRAVE, inlay, SHROUD, "bone"), SET[finish]
		a, b = kit.sheets(WORN, ramps)
		shape = shape_of(finish)
		kit.equipment(name, a, b)
		shape.write(name)
		out["worn"].append((name, a.img, b.img, shape, shape.write_texture(name, *ramps)))
		for piece, grid in PIECES.items():
			g = [list(r) for r in kit.rows(grid)]
			for x0, y0, patch in PLUS.get(finish, {}).get(piece, ()):
				for j, line in enumerate(patch):
					for i, ch in enumerate(line):
						if ch != ".":
							g[y0 + j][x0 + i] = ch
			img = draw(["".join(r) for r in g], *ramps)
			kit.item(f"{finish}_{piece}", img)
			table[f"{finish}_{piece}"] = (name, name)
			out["icons"].append((f"{finish} {piece}", img))
	for name, fn in SKILLS.items():
		img = fn()
		kit.spell("grave_" + name, img)
		out["skills"].append((name, img))
	out["skills"] += blocks()
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the grave knight's things")

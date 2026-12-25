"""The Brute's berserker gear (RPG classes B8, B9): the raiding axes, flint to steel and the three named ones, the Northman furs and
bones, and the four Brute skill icons.

    python3 -m tools.rpg_art.berserker
"""
from __future__ import annotations

from . import kit
from .kit import Pic, Raised, Sheet, art, draw, fur, ramp, solid

# ---- the axes: 0-6 the head, a-g the haft, h-n the binding ------------------------------------------------------------------
KNAPPED = """
................
.....00.....aa..
....0550...aeca.
...0564300alja..
..0564433lkja...
..0544432lja....
...04430eca.....
....000eca......
.....aeca.......
....aeca........
...aeca.........
..aeca..........
.alja...........
akia............
aca.............
.a..............
"""
BEARDED = """
................
...0000.....aa..
..0655400..aeca.
..065444300eca..
..06544433320...
..0654443320....
..065430eca.....
..06530eca......
..0540dca.......
..040dca........
...aeca.........
..alja..........
.akia...........
alja............
aka.............
.a..............
"""
RAVEN = """
......000.......
.....054400.aa..
...00554443aeca.
..0554lm443eca..
.05544444332a...
.0543322332a....
.04320.aeca.....
.0430.aeca......
.030.aeca.......
.00.aeca........
...alja.........
..akia..........
.alja...........
akia............
aca.............
.a..............
"""
HEARTH = """
....0000........
...056640...aa..
..05665440.aeca.
..0654m4430eca..
..064mnl4433a...
..0544ml43320...
..054443l320....
...0440eca......
....0aeca.......
....alja........
...akia.........
..aeca..........
.alja...........
akia............
aca.............
.a..............
"""
ICE = """
..00............
..0600......aa..
..05650000.aeca.
...06554430eca..
..0655444332a...
.06554433320....
.065430aeca.....
065430aeca......
06540alja.......
0540akia........
030aeca.........
00aeca..........
.alja...........
akia............
aca.............
.a..............
"""
FLINT = ramp("17171c", "2b2b33", "42434d", "5d5f6b", "7d808c", "a3a6b0", "d0d2d8")
RAVEN_IRON = ramp("0b0912", "191525", "2a2439", "3d3551", "564c6c", "786d90", "a89fbd")
EMBER = ramp("5a1204", "8f2606", "c8450c", "ee7318", "ffa634", "ffd468", "fff6cc")
HEARTH_IRON = ramp("1e100a", "3d2115", "633522", "8a4e31", "ad6c46", "cc9066", "ebbd95")
ICEBLUE = ramp("16324e", "28577d", "3f83ad", "66aed2", "97d2ea", "c6ebf7", "fafeff")
DRIFT = ramp("2a2a2e", "46464b", "66656a", "88868a", "a8a6a8", "c5c3c2", "e2e0dc")
AXES = {
	"flint_raiding_axe": (KNAPPED, FLINT, "wood", "rope"),
	"stone_raiding_axe": (KNAPPED, "stone", "wood", "rope"),
	"iron_raiding_axe": (BEARDED, "iron", "wood", "leather"),
	"steel_raiding_axe": (BEARDED, "steel", "darkwood", "darkleather"),
	"ravenmaw": (RAVEN, RAVEN_IRON, "darkwood", ramp("240608", "4a0c10", "7a151a", "ad2426", "d8433c", "f07a62", "ffc4a8")),
	"hearthsplitter": (HEARTH, HEARTH_IRON, "darkwood", EMBER),
	"icewake": (ICE, ICEBLUE, DRIFT, ramp("0e2036", "1a3a5c", "2b5985", "437eac", "69a5cb", "9bc9e3", "d4ecf7")),
}


def axe_depth(grid):
	"""The haft two pixels thick, the head widest at the haft and tapering to its edge."""
	g = kit.rows(grid)

	def depth(x, y):
		if g[y][x] not in "0123456lmn" or g[y][x] in "lmn" and not any(c in "0123456" for c in g[y][max(0, x - 3):x]):
			return 2.0
		n = sum(1 for c in g[y][:x] if c in "0123456lmn")
		return round(0.7 + 0.32 * min(n, 6), 2)
	return depth


# ---- Northman furs: 0-6 the fur, a-g the pale ruff, h-n leather ------------------------------------------------------------------
FUR_CAP = """
................
................
.....000000.....
....04453320....
...0454343320...
...0543432320...
..afeedeedccba..
..aeedcedccbba..
..a0aaaaaaaa0a..
..0430....0320..
..0540....0430..
..0430....0320..
...00......00...
................
................
................
"""
FUR_COAT = """
................
..aaaa....aaaa..
.aefeda..aeddca.
.afedeeaaeddcba.
.aeddceeddccbca.
.0aacdeddccbaa0.
.0440adccba0330.
.05400543300420.
.00005454320000.
....hjkmmjih....
....04543320....
....05434320....
...0454343320...
...0320320320...
...00.000.000...
................
"""
FUR_BREECHES = """
................
................
...hhhhhhhhhh...
...hkkmmkjjih...
...hlkkkjjjih...
...hlkjjjjiih...
...hlkjhhkjih...
...hlkh..hjih...
...aeda..adca...
...adca..acba...
...hkjh..hjih...
...hjkh..hijh...
...hjih..hiih...
...hhhh..hhhh...
................
................
"""
FUR_BOOTS = """
................
................
................
...aaaa..aaaa...
..aefda..adeca..
..adeca..acdba..
...hlkh..hkjh...
...hmjh..hmih...
...hkmh..hjmh...
..hmkjh..hmjih..
.hlkjih..hkjjih.
.hjiiih..hiiihh.
.hhhhhh..hhhhhh.
................
................
................
"""
# ---- and the bones: 0-6 bone, a-g dark hide, h-n leather ----------------------------------------------------------------------
BONE_HELM = """
................
00............00
060...0000...040
0540005665000430
.05445665544320.
..005665544300..
...0565544330...
...05aa44aa30...
...04aa43aa20...
...0443aa3320...
...0404343020...
...0505404030...
....0.0..0.0....
................
................
................
"""
BONE_JERKIN = """
................
..0000....0000..
.056540..054320.
.05544000044320.
.0000adddca0000.
.addaededcbacba.
.adca054320acba.
.aaaaeddccbaaaa.
....05544320....
....aeddccba....
....05443320....
....aeddccba....
....hkllkjih....
....adccbbaa....
.....aaaaaa.....
................
"""
BONE_LEGS = """
................
................
...aaaaaaaaaa...
...hkllkkjjih...
...aeddddccba...
...aedccccbba...
...aedcaacbba...
...0550..0430...
...0540..0420...
...0330..0220...
...aeda..acba...
...adca..acba...
...acba..abba...
...aaaa..aaaa...
................
................
"""
BONE_BOOTS = """
................
................
................
...aaaa..aaaa...
...aeda..adca...
...0560..0430...
...0440..0320...
...aeda..acba...
...hkjh..hjih...
..aedca..adcba..
.05430a..a04320.
.03320a..a02210.
.000000..000000.
................
................
................
"""
BROWN = ramp("20140d", "3a2618", "573a25", "755235", "926d4a", "b18d67", "d2b48f")
PALE = ramp("3a342c", "615849", "8a7f6c", "ada28d", "cbc2ae", "e3dccb", "f8f4e9")
HIDE = ramp("120d0b", "231a15", "362921", "4c3b30", "655043", "816a5b", "a38c7b")
SETS = {
	"northman_fur": dict(ramps=(BROWN, PALE, "leather"), icons=dict(cap=FUR_CAP, coat=FUR_COAT, breeches=FUR_BREECHES, boots=FUR_BOOTS)),
	"northman_bone": dict(ramps=("bone", HIDE, "leather"), icons=dict(helm=BONE_HELM, jerkin=BONE_JERKIN, leggings=BONE_LEGS, boots=BONE_BOOTS)),
}
WORN = {
	"northman_fur": dict(
		head="""
45434543|45344543|34543433
34543434|44543434|34345343
54343543|43454343|53434334
eedeeded|eeddeedd|deeddedd
dcddcddc|d......c|cddccdcc
33232232|........|23223222
23323223|........|32232232
22222222|........|22222222
""", body="""
edee|eeddeede|deeddede
dedd|deedcded|cdedcded
cddc|cdeccdcc|cdccddcc
4344|45344434|34434343
3434|54343433|43434334
4343|43453343|34343433
3433|34343433|33433343
3343|43343332|33343232
kkjj|jkkmmkjj|kkkjjjii
iiih|iiillihh|iiihiihh
4343|34434332|33432322
2322|32232222|22322222
""", arm="""
eede|eede|deed
dedd|dedd|cdec
cdcd|cdcd|ccdc
4434|4434|3433
3443|3443|3342
4343|4343|3433
3434|3434|3323
3343|3343|3232
eded|eded|dcdc
dcdc|dcdc|cbcb
kkjj|kkjj|jjii
iihh|iihh|hhhh
""", feet="""
eded|eded|dcdc
dcdb|dcdb|cbcb
kmjj|kmmj|jjii
kkmj|mkkm|jiji
kjji|kkji|jiih
ihhh|iihh|hhhh
""", leg="""
lkkk|lkkj|kkjj
kkkj|kkkj|kjjj
kkjj|kkjj|jjji
kkjj|kkjj|jjii
kjjj|kjji|jjii
eded|eded|dcdc
dcdc|dcdc|cbcb
kmjj|mkkm|jjmi
jkmj|kmmk|jmji
mjkj|mkkm|mjii
jmji|kmmj|jiim
iiih|iiih|hhhh
""", top=["45434543", "54345434", "43454343", "45434534", "34543443", "43434334", "34343433", "33433433"], shoulders="e", sole="h"),
	"northman_bone": dict(
		head="""
45554443|45566543|34444433
44554333|45566543|34444332
44443332|44555433|33443332
ddddcccc|dddddccc|ccccccbb
dccddccb|d......c|cddccccb
cccccbbb|c......b|cccbbbbb
ccbccbbb|........|bccbbbbb
bbbbbbaa|........|bbbbbbaa
""", body="""
dddc|dddddccc|dddcdccc
dccb|45544433|ccc44ccb
cccb|cc4c3ccb|ccc43ccb
dccb|45544433|44444332
cccb|cc4c3ccb|ccc43ccb
ccbb|44544432|34444332
cccb|cc3c3cbb|ccc43cbb
ccbb|c443332b|c343332b
kkjj|kkkkjjjj|kkkjjjii
iiih|iihiihih|iihiihhh
cbcb|ccbccbcb|cbccbcbb
baba|bbabbaba|babbabaa
""", arm="""
dddd|dddc|ddcc
dcdc|dcdc|cccb
dccb|dccb|cccb
cccb|cccb|ccbb
cccb|cccb|cbbb
dccb|dccb|cccb
kkjj|kkjj|jjii
4544|4543|kjji
4433|4432|jjii
4544|4543|kjji
kjji|kjji|jiih
hhhh|hhhh|hhhh
""", feet="""
dcdc|dcdc|cbcb
4543|5543|cccb
3332|4432|cbbb
kjji|kkji|jiih
cccb|5443|cbbb
aaaa|2221|aaaa
""", leg="""
dddc|dddc|ddcc
dccc|dccb|cccb
dccb|dccb|cccb
cccb|cccb|ccbb
4543|5543|cccb
4433|4432|ccbb
3332|3332|cbbb
cccb|cccb|ccbb
dccb|dccb|cccb
cccb|cccb|cbbb
ccbb|ccbb|cbbb
baba|bbaa|baba
""", top=["45555443", "45665443", "45665443", "45665443", "45665443", "44665433", "44555433", "44444433"], shoulders="d", sole="a"),
}
WAIST = """
kkjj|kkkkjjjj|kkkjjjii
lkkj|lkkmmkjj|kkkkjjji
iiih|iiillihh|iiiihhhh
jjii|jjjjiiii|jjiiiihh
"""


def fur_raised():
	s = Raised(128, 64)
	brown, pale = fur(0), fur(1, base=4)
	# the hat: a deep crown, a turned-up pale brim, flaps over the ears
	s.box("head", "head", (-4.5, -11.6, -4.5), (9, 3, 9), brown, grow=0.1)
	s.box("head", "head", (-5, -8.7, -5.2), (10, 3, 10), pale, grow=0.35)
	s.box("head", "head", (-5.8, -5, -1.6), (1, 5, 4), brown, grow=0.15, pair="x")
	# the ruff: round the neck and over the shoulders, thick at the back
	s.box("chest", "body", (-5, -1.8, -3), (10, 3, 6), pale, grow=0.55)
	s.box("chest", "right_arm", (-4.2, -3.2, -2.5), (5, 4, 5), pale, grow=0.75)
	s.box("chest", "body", (-4.5, 1.2, 2.2), (9, 9, 1), brown, grow=0.45)
	# the coat's skirts, belt and cuffs
	s.box("chest", "right_leg", (-2.5, -0.8, -2.5), (5, 6, 5), brown, grow=0.5)
	s.box("chest", "body", (-1.5, 7.6, -3.7), (3, 3, 1), art(front=["mlk", "l.k", "kjj"], rest=solid(2)), grow=0.05)
	s.box("chest", "right_arm", (-3.5, 5.8, -2.5), (5, 2, 5), pale, grow=0.45)
	# tops of the boots
	s.box("feet", "right_leg", (-2.5, 4.8, -2.5), (5, 3, 5), pale, grow=0.5)
	return s


def bone_raised():
	s = Raised(128, 64)
	hide, bone = solid(1), solid(0, mid=4, low=2)
	# a beast's skull over the brow: the snout with its teeth, the eyes, and a pair of horns bent up and forward
	s.box("head", "head", (-4, -10, -4.6), (8, 3, 9), bone, grow=0.45)
	s.box("head", "head", (-3, -9.5, -8.4), (6, 3, 4), art(front=["554443", "4a33a2", "433222"], side=["5444", "4433", "3322"], rest=bone), grow=0.1)
	s.box("head", "head", (-3, -6.5, -8.2), (6, 1, 3), art(front=["5.55.5"], side=["5.5"], rest=lambda *a: "."), grow=0.05)
	s.box("head", "head", (-3.7, -9.2, -5.6), (2, 2, 1), art(front=["aa", "ab"], rest=hide), pair="x", grow=0.1)
	s.box("head", "head", (-3, -1, -1), (3, 2, 2), solid(0, mid=3, low=1), pivot=(-4.4, -8.6, -0.5), rot=(0, 0, 14), pair="x", grow=0.15)
	s.box("head", "head", (-1, -3, -1), (2, 4, 2), solid(0, mid=4), pivot=(-7.6, -9.6, -0.5), rot=(0, 0, -12), pair="x")
	s.box("head", "head", (-0.5, -3, -0.5), (1, 3, 1), solid(0, mid=5, top=6), pivot=(-8.1, -12.3, -0.7), rot=(18, 0, 10), pair="x")
	# ribs strapped across the breast, the backbone down the back
	for y, w in ((1.2, 8), (3.4, 8), (5.6, 6)):
		s.box("chest", "body", (-w / 2, y, -3.8), (w, 1, 1), solid(0, mid=4, low=2), grow=0.15)
	for y in (0.6, 2.8, 5.0, 7.2):
		s.box("chest", "body", (-1, y, 3), (2, 1, 1), solid(0, mid=4, low=2), grow=0.25)
	# shoulder bones, spiked
	s.box("chest", "right_arm", (-4.3, -3.6, -2.5), (6, 2, 5), bone, grow=0.5)
	s.box("chest", "right_arm", (-0.5, -3, -0.5), (1, 3, 1), solid(0, mid=5, top=6), pivot=(-3.6, -3.8, -1.6), rot=(8, 0, -28))
	s.box("chest", "right_arm", (-0.5, -3, -0.5), (1, 3, 1), solid(0, mid=5, top=6), pivot=(-3.6, -3.8, 1.6), rot=(-8, 0, -28))
	# a hide kilt over the hips, a bone clasp, knees and shins
	s.box("legs", "right_leg", (-2.5, -0.8, -2.5), (5, 5, 5), fur(1, base=2), grow=0.4)
	s.box("legs", "body", (-1.5, 9.4, -3.2), (3, 2, 1), solid(0, mid=4), grow=0.15)
	s.box("legs", "right_leg", (-1.5, 4.4, -3.2), (3, 3, 1), art(front=["454", "564", "343"], rest=bone), grow=0.2)
	s.box("feet", "right_leg", (-1.5, 6.4, -3.6), (3, 4, 1), solid(0, mid=4, low=2), grow=0.1)
	return s


RAISED = {"northman_fur": fur_raised, "northman_bone": bone_raised}


def look(name):
	"""A set's sheets, raised pieces and ramps."""
	w, rs = WORN[name], SETS[name]["ramps"]
	a, b = Sheet(*rs), Sheet(*rs)
	a.strip("head", w["head"]).cap("head", w["top"])
	a.strip("body", w["body"]).cap("body", [w["shoulders"] * 8] * 4, [w["sole"] * 8] * 4)
	a.strip("arm", w["arm"]).cap("arm", [w["shoulders"] * 4] * 4, [w["sole"] * 4] * 4)
	a.strip("leg", w["feet"], top=6).face("leg", "bottom", [w["sole"] * 4] * 4)
	b.strip("leg", w["leg"]).strip("body", WAIST, top=8)
	return a, b, RAISED[name](), rs


# ---- the skill icons ----------------------------------------------------------------------------------------------------------
BLOOD = ramp("2c0508", "560a10", "8c141a", "bd2424", "e0483c", "f58268", "ffd2bb")


def blood_price():
	"""A heart opened by a blade's stroke, a drop falling from it."""
	p = Pic(BLOOD, "steel")
	p.poly("3", [(8, 13.4), (1.6, 7), (1.6, 3.6), (4, 1.6), (6.4, 1.8), (8, 3.6), (9.6, 1.8), (12, 1.6), (14.4, 3.6), (14.4, 7)]).shade("3").outline()
	p.dots("5", (4, 3), (3, 4), (4, 4)).dots("6", (3, 3))
	p.line("a", 1, 12.5, 14, 1.5, 3).line("e", 1.5, 12, 13.5, 2, 1.6).line("g", 3, 10.8, 12, 3.2, 0.8)
	p.stamp(9, 12, [".0.", "040", "030"]).dots("0", (10, 15))
	return p.image()


def haul_in():
	"""An axe's hook sweeping round and in."""
	p = Pic("steel", ramp("4a1f06", "7d3a0a", "b45f14", "de8c28", "f8b94c", "ffdc88", "fff6d6"))
	p.ring("c", 8.5, 8.5, 6.2, 2.2, 170, 395).ring("e", 8.5, 8.5, 6.5, 1.1, 190, 380)
	p.poly("d", [(9.8, 9.6), (15.8, 10.4), (11.4, 15.2)]).dots("f", (11, 10), (12, 11))
	p.outline("a")
	p.poly("4", [(4, 7), (8.8, 5.2), (10.2, 9), (6.2, 10.8), (3.2, 13), (2.8, 9.8)]).shade("4").outline(only="123456")
	p.dots("6", (4, 8), (4, 9), (5, 7))
	return p.image()


def reckoning():
	"""A shield of gold with a heart in it, cracked and held together."""
	p = Pic("gold", BLOOD)
	p.poly("3", [(1.8, 2), (8, 1), (14.2, 2), (14, 8.4), (8, 14.8), (2, 8.4)]).shade("3", 2, 1).outline()
	p.poly("1", [(3.8, 3.8), (8, 3), (12.2, 3.8), (12, 7.8), (8, 12.2), (4, 7.8)])
	p.stamp(4, 4, [".dd.dd..", "deddddc.", "dedddcc.", ".dddcc..", "..dcc...", "...c...."])
	p.dots("6", (8, 4), (7, 5), (8, 6), (7, 7)).dots("5", (3, 3), (4, 2))
	return p.image()


def headsmans_leap():
	"""An axe coming down on the block."""
	p = Pic("steel", "wood", ramp("4a1f06", "7d3a0a", "b45f14", "de8c28", "f8b94c", "ffdc88", "fff6d6"))
	p.ring("k", 9, 10, 8, 1.6, 195, 285).ring("m", 9, 10, 8.2, 0.9, 205, 270)
	p.stamp(3, 11, ["aaaaaaaaaa", "aeeeddddca", "adccccccba", "adcbcbbbba", "aaaaaaaaaa"])
	p.stamp(5, 3, [".......aa.", "......aeca", ".....aeca.", "0000aeca..", "06554320..", "0654430...", "065430....", ".0650.....", "..00......"])
	return p.image()


SKILLS = {"blood_price": blood_price, "haul_in": haul_in, "reckoning": reckoning, "headsmans_leap": headsmans_leap}


def build():
	out, table = {"axes": [], "icons": [], "worn": [], "skills": []}, {}
	for name, (grid, *ramps) in AXES.items():
		img = draw(grid, *ramps)
		kit.item(name, img)
		g = kit.rows(grid)
		glow = (lambda x, y, g=g: 12 if g[y][x] in "lmn" and x < 9 else 0) if name in ("hearthsplitter", "ravenmaw") else None
		out["axes"].append((name, img, kit.voxels(name, img, axe_depth(grid), glow=glow)))
	for name, d in SETS.items():
		a, b, shape, ramps = look(name)
		kit.equipment(name, a, b)
		shape.write(name)
		out["worn"].append((name, a.img, b.img, shape, shape.write_texture(name, *ramps)))
		for piece, grid in d["icons"].items():
			img = draw(grid, *ramps)
			kit.item(f"{name}_{piece}", img)
			table[f"{name}_{piece}"] = (name, name)
			out["icons"].append((f"{name} {piece}", img))
	for name, fn in SKILLS.items():
		img = fn()
		kit.spell("brute_" + name, img)
		out["skills"].append((name, img))
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the berserker's gear")

"""The Ranger's archer crossroads (RPG classes A16 and the things of A4 and A8): the bounty hunter's leathers, the frost tracker's
furs and the war bowman's brigandine, the gas and crystal arrows, the venom flask, and the ten archer skill icons.

    python3 -m tools.rpg_art.archers
"""
from __future__ import annotations

from . import kit
from .kit import Pic, Raised, art, cloth, draw, fur, ramp, solid

DUSTER = ramp("1b100b", "35211a", "543529", "734b39", "93654d", "b38468", "d4aa8c")
RED = ramp("2b080a", "4f1114", "77201f", "9f322b", "c14c3c", "de7560", "f7ae94")
FROSTHIDE = ramp("1f2a38", "344559", "4d637b", "6b849d", "8ca5bb", "b1c5d5", "dce8f0")
SNOWFUR = ramp("6a7482", "8f9aa7", "b3bdc7", "d0d8df", "e5eaee", "f4f7f9", "ffffff")
RUST = ramp("200d0a", "3e1a14", "602a20", "813c2d", "a1523c", "bf7055", "dd9c80")
CHAIN = ramp("16181c", "2b2e34", "43474f", "5d626b", "7a7f88", "9ba0a8", "cbcfd4")

# ---- the bounty hunter: 0-6 the duster, a-g dark leather, h-n brass, A-G the red bandana ---------------------------------------------
HAT = """
................
................
.....000000.....
....05544320....
....05443320....
....0cdccbb0....
....0cbmlbb0....
.00544333322100.
0544433333222110
.00000000000000.
................
................
................
................
................
................
"""
COAT = """
................
..0000....0000..
.05543000033220.
.05443DEDC33220.
.044430DC033220.
.0430cm43330220.
.03204cm3320210.
.0cb0444cm20ba0.
.000cdckmcbb000.
...0444003320...
...0544003220...
..054430033220..
..044320023210..
..033220022110..
..000000000000..
................
"""
BREECHES = """
................
................
....00000000....
...0cdckmcbb0...
...0554443320...
...0544333220...
...0544003320...
...0430..0320...
...0cd0..0cb0...
...0cc0..0bb0...
...0430..0320...
...0430..0320...
...0330..0210...
...0000..0000...
................
................
"""
BOOTS = """
................
................
................
...aaaa..aaaa...
..aeeda..aedca..
..adcba..adcba..
...adca..acba...
...adca..acba...
...akma..amka...
..aedca..adcba..
.aeddca..adccba.
.adccba..acbbba.
.aaaaaa..aaaaaa.
................
................
................
"""
# ---- the frost tracker: 0-6 blue-grey hide, a-g white fur, h-n bone and hide thong -------------------------------------------------------
HOOD = """
................
................
....00000000....
...0555444330...
..05gfgfefed20..
..0gf000000ed0..
..0fg000000ec0..
..0gf000000dd0..
..0fe000000ec0..
..0gfe0000ddc0..
..0efefededcc0..
..055443333220..
...0000000000...
................
................
................
"""
PARKA = """
................
..aaaa....aaaa..
.agffeaaaaeedca.
.afeedgfgfedcca.
.05544feed33220.
.05443543333220.
.04430m43330220.
.0gf05443320ed0.
.0ed0m433320dc0.
.00005443320000.
....0m433220....
....05443320....
...0gfgfeedc0...
...0fedeedcb0...
....00000000....
................
"""
LEGGINGS = """
................
................
....00000000....
...0kkjjiihh0...
...0554443320...
...0544333220...
...0544003320...
...0540..0320...
...0540..0320...
...0430..0320...
...0430..0210...
...0gf0..0ed0...
...0ed0..0dc0...
...0000..0000...
................
................
"""
MUKLUKS = """
................
................
................
...aaaa..aaaa...
..agffa..aeeda..
..afeda..aedca..
...0550..0430...
...0kj0..0ji0...
...0540..0320...
..0kkj0..0jii0..
.055440..043320.
.0kjji0..0jiih0.
.000000..000000.
................
................
................
"""
# ---- the war bowman: 0-6 rust cloth, a-g iron, h-n mail, A-G leather --------------------------------------------------------------------
SALLET = """
................
................
.....aaaaaa.....
....aeffeeda....
...aeffeeeddca..
..aefeeedddccca.
..aeeeeddddccba.
.aeffeeeedddcba.
.aaaaaaaaadddcba
.aeeeeeeedacccba
..abbbbbbaadccba
...AEDCBA.aaccba
...AEDCBA...aaaa
....AAAA........
................
................
"""
BRIGANDINE = """
................
..aaaa....aaaa..
.aefdda..addcba.
.aeddca00adccba.
.aaaa0544330aaa.
.hlk0f4f4f30jih.
.hkj05443320ihh.
.hhh04f4e4e0hhh.
....ADDEDCBA....
....0f4f4e30....
....05443320....
....04f4e4e0....
....05443320....
.....0f3e20.....
......0000......
................
"""
CHAUSSES = """
................
................
....AAAAAAAA....
...ADDEDCCBBA...
...0545434320...
...0454343230...
...0543003420...
...0450..0230...
...aeda..adca...
...adca..acba...
...0450..0320...
...0540..0230...
...0430..0210...
...0000..0000...
................
................
"""
WAR_BOOTS = """
................
................
................
................
...AAAA..AAAA...
...AEDA..ADCA...
...ADCA..ACBA...
...aeda..adca...
...ADCA..ACBA...
..AEDCA..ADCBA..
.aeddCA..ACdcba.
.adcbBA..ABcbba.
.aaaaAA..AAaaaa.
................
................
................
"""
SETS = {
	"bounty_leathers": dict(ramps=(DUSTER, "darkleather", "brass", RED), icons=dict(bounty_hat=HAT, bounty_longcoat=COAT, bounty_breeches=BREECHES, bounty_boots=BOOTS)),
	"frost_furs": dict(ramps=(FROSTHIDE, SNOWFUR, "bone"), icons=dict(frost_hood=HOOD, frost_parka=PARKA, frost_leggings=LEGGINGS, frost_mukluks=MUKLUKS)),
	"bowman_brigandine": dict(ramps=(RUST, "iron", CHAIN, "leather"), icons=dict(bowman_sallet=SALLET, bowman_brigandine=BRIGANDINE, bowman_chausses=CHAUSSES,
		bowman_boots=WAR_BOOTS)),
}
WORN = {
	"bounty_leathers": dict(
		head=("""
45543433|45544433|44443333
""", 0), top=["44444443", "45554332", "45443332", "45433332", "44333332", "44333322", "43333222", "33322221"], body="""
4443|44EDDC33|34444433
4433|443DC333|33444333
4332|cm433332|33433332
4332|4cm44332|33433332
4332|44cm4332|33433332
4332|434cm332|33333332
4322|4334cm32|33333322
4322|43344cm2|33333322
dccb|dcckmccb|dddcccbb
bbaa|bbbhhbba|bbbbbaaa
4332|43300332|33422322
3221|32200221|32211221
""", arm="""
5444|4443|3444
4443|4433|3443
4433|4432|3343
4332|4332|3332
4332|4332|3332
4332|4332|3322
4332|4332|3322
4322|4322|3222
dddc|dddc|cccb
dccb|dkcb|ccbb
dccb|dccb|cbbb
bbaa|bbaa|aaaa
""", feet="""
eddd|eddc|dccc
dccb|dccb|ccbb
dccb|dkcb|ccbb
cccb|dccb|cbbb
dccb|ddcc|cbbb
aaaa|bbaa|aaaa
""", leg="""
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
4332|4332|3332
dccb|dddc|3332
dccb|dccb|3322
cbbb|cbbb|3322
4332|4332|3322
4332|4322|3222
3322|3322|3222
2211|2211|2111
""", waist="""
4433|44433332|33333332
dccc|dcckmccb|dddcccbb
bbbb|bbbhhbbb|bbbbbbbb
3322|33333322|33332222
""", shoulders="4", sole="a"),
	"frost_furs": dict(
		head="""
45544443|45555443|34444433
44443333|gfgfgfee|33433332
4433333f|g......e|33333322
4433332g|f......e|33233232
4433332f|g......d|33233232
4333322g|f......e|33232222
4333222f|gf....ed|32222222
33222211|fefefedd|22222211
""", top=["34444433"] * 1 + ["45544433"] * 5 + ["44555433", "gfgfgfed"], body="""
fefe|gfgfgfee|efefefed
eded|fefeeded|edededed
4433|44455333|34444433
4332|4445m332|33443332
4332|44454332|33433332
4332|4445m332|33433332
4322|44444332|33433322
kjji|kkjmljji|kkkjjjii
ihhh|iihiihhh|iihhihhh
4332|4445m332|33433322
fefe|gfgfeeed|fefefeed
eded|fededede|edededdc
""", arm="""
5544|5544|4544
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
4332|4332|3332
4332|4332|3322
gfgf|gfgf|fefe
fede|fede|eded
kkjj|kkjj|jjii
kjji|kjji|jiih
ihhh|ihhh|hhhh
""", feet="""
gfgf|gfgf|fefe
fede|fede|eded
kjji|kkji|jiih
4332|4432|3322
kjji|kkjj|jiih
hhhh|ihhh|hhhh
""", leg="""
5444|5444|4444
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
kjji|kkji|3332
4332|4332|3322
4332|4322|3322
4332|4332|3322
4322|4322|3222
gfgf|gfgf|fefe
eded|eded|dcdc
""", waist="""
4433|44433332|33333332
kkjj|kkjmljji|kkkjjjii
ihhh|iihiihhh|iihhihhh
3322|33333322|33332222
""", shoulders="f", sole="h"),
	"bowman_brigandine": dict(
		head="""
eeffeddd|efffeedd|deeedddc
eeeddddc|eeeeeddc|dddddccc
edddddcc|eeedddcc|ddddcccc
ddddcccc|aaaaaaaa|ddddcccc
dddcccbb|dedddccb|dddccccb
bbbccbbb|........|cccccbbb
DDCC....|........|bbbbbbbb
........|........|........
""", top=["ddeeeddc", "deefeedc", "eefffedc", "eefffedc", "eefffedc", "deefeedc", "ddeeeddc", "cddddccb"], body="""
4433|44444433|34444433
f3e2|f4f4e4e3|e4e4d3d3
4433|44444332|34443332
3e3d|4f4f4e3e|4e3e3d3d
4332|44443332|34433332
f3e2|f4f4e4e3|e4e4d3d3
4332|44443332|34433322
DCCB|DDDEDCCC|DDDCCCBB
BBBA|BBBBBBBA|BBBBBBAA
3e3d|4f4f4e3e|4e3e3d3d
4332|44443332|33433322
2221|32222221|22222211
""", arm="""
4433|4433|3443
4332|4432|3332
klkj|klkj|jkji
lkjk|lkjk|kjij
klkj|klkj|jkji
lkjk|lkjk|kjij
klkj|klkj|jkji
DDDC|DDDC|CCCB
DCCB|DCCB|CCBB
CCCB|CCCB|CBBB
DCCB|DCCB|CCBB
BBAA|BBAA|AAAA
""", feet="""
DDCC|DDCC|CCBB
DCCB|DCCB|CCBB
eddc|eddc|CBBB
CCCB|DCCB|CBBB
eddc|eedc|CBBB
bbaa|cbba|AAAA
""", leg="""
5454|5454|4343
4543|4543|3434
4343|4343|3343
3434|3434|3332
4343|4343|3323
eedc|eedc|3332
dedc|dfec|3323
cbbb|cbbb|3232
4343|4343|3323
3432|3432|3232
4332|4332|2322
2221|2221|2221
""", waist="""
4433|44433332|33333332
DDCC|DDDEDCCC|DDDCCCBB
BBBA|BBBBBBBA|BBBBBBAA
3322|33333322|33332222
""", shoulders="d", sole="A"),
}


def bounty_raised():
	s = Raised(128, 128)
	coat = cloth(0, fold=4)
	# the hat: a wide brim turned up a little at one side, a pinched crown, a band with its buckle
	s.box("head", "head", (-7.5, -8.4, -7.5), (15, 1, 15), art(rest=lambda f, x, y, w, h: ("4" if 2 < x < 12 and 2 < y < 12 else "3" if (x + y) % 7 else "2") if f == "top" else "1" if f == "bottom" else "2"))
	s.box("head", "head", (-4.5, -11.2, -4.5), (9, 3, 9), solid(0, mid=3, low=1))
	s.box("head", "head", (-3.5, -12.6, -4), (7, 2, 8), solid(0, mid=3, low=2))
	s.box("head", "head", (-4.5, -9.6, -4.5), (9, 1, 9), solid(1, mid=3), grow=0.15)
	s.box("head", "head", (-1, -10.1, -5.1), (2, 2, 1), solid(2, mid=4), grow=-0.1)
	# a bandana over the nose and mouth, a high collar behind it
	s.box("head", "head", (-4, -3.3, -4.6), (8, 4, 1), art(front=["FEEEEDDD", "EDEDEDCD", "DEDDDDCC", ".CDDDCC."], rest=solid(3)), grow=0.25)
	s.box("head", "head", (-4.8, -3.3, -3.8), (1, 2, 8), solid(3, mid=3), pair="x")
	s.box("chest", "body", (-5, -3, -0.4), (10, 3, 3), solid(0, mid=3), grow=0.4)
	# the bandolier, brass on it, and the coat's long skirts, open in front
	s.box("chest", "body", (-1, -7.5, -3.4), (2, 15, 1), art(front=["dc", "nl", "cb"] * 5, rest=solid(1)), pivot=(0, 5, 0), rot=(0, 0, -40), grow=0.05)
	s.box("chest", "right_leg", (-2.6, -0.6, -2.3), (4, 11, 5), coat, grow=0.5)
	s.box("chest", "body", (-1.5, 8, -4), (3, 2, 1), solid(2, mid=4), grow=-0.1)
	# cuffs and a holster of quarrels at the hip
	s.box("chest", "right_arm", (-3.5, 6.6, -2.5), (5, 2, 5), solid(1), grow=0.45)
	s.box("legs", "right_leg", (-4.2, 0.4, -1.5), (1, 6, 3), art(side=["ddc", "nln", "dcb", "dcb", "ccb", "bba"], rest=solid(1)), grow=0.2, pair=False)
	return s


def frost_raised():
	s = Raised(128, 64)
	pale, hide = fur(1, base=4), cloth(0, fold=4)
	# the hood's deep fur rim, round the face
	s.box("head", "head", (-5, -9.6, -6), (10, 2, 2), pale, grow=0.1)
	s.box("head", "head", (-5.4, -7.6, -6), (2, 7, 2), pale, pair="x", grow=0.05)
	s.box("head", "head", (-4, -0.8, -5.8), (8, 2, 2), pale, grow=0.05)
	s.box("head", "head", (-4, -8.4, 4.2), (8, 6, 2), hide, grow=0.35)
	# bone snow-goggles pushed up on the brow
	s.box("head", "head", (-3.5, -9, -6.9), (7, 2, 1), art(front=["lmllmlk", "k00k00j"], rest=solid(2)), grow=0.05)
	# a fur yoke, cuffs and hem
	s.box("chest", "body", (-4.5, -1, -2.6), (9, 2, 5), pale, grow=0.8)
	s.box("chest", "right_arm", (-3.6, -2.9, -2.5), (5, 3, 5), hide, grow=0.55)
	s.box("chest", "right_arm", (-3.5, 5, -2.5), (5, 2, 5), pale, grow=0.55)
	s.box("chest", "right_leg", (-2.5, -0.8, -2.5), (5, 5, 5), hide, grow=0.45)
	s.box("chest", "right_leg", (-2.5, 4.2, -2.5), (5, 2, 5), pale, grow=0.65)
	# toggles down the front, a pouch at the belt
	for y in (2.2, 4.6, 7):
		s.box("chest", "body", (-1.5, y, -3.8), (3, 1, 1), art(front=["nlk"], rest=solid(2)), grow=-0.15)
	s.box("chest", "body", (2, 8.6, -4.2), (3, 3, 2), solid(0, mid=3), grow=0)
	s.box("feet", "right_leg", (-2.5, 5, -2.5), (5, 2, 5), pale, grow=0.6)
	return s


def bowman_raised():
	s = Raised(128, 64)
	iron = solid(1, top=5, mid=4, low=2)
	riveted = lambda f, x, y, w, h: ("f" if y % 2 == 1 and x % 2 == 0 else "4" if y == 0 else "2" if y == h - 1 else "3") if f not in ("top", "bottom") else "3"
	# the sallet: a keel along the skull, a visor over the sights, a long tail over the nape
	s.box("head", "head", (-0.5, -10, -4.6), (1, 1, 9), iron, grow=0.15)
	s.box("head", "head", (-5, -5.8, -6.2), (10, 2, 2), art(front=["ffeeeeeddc", "0000000000"], side=["ee", "00"], rest=iron), grow=0.1)
	s.box("head", "head", (-5, -3.7, -6), (10, 1, 2), iron, grow=0.05)
	s.box("head", "head", (-4.5, -0.5, 0), (9, 1, 4), iron, pivot=(0, -3.2, 4.4), rot=(-24, 0, 0), grow=0.3)
	# shoulders of two lames, a leather bracer on the bow arm
	s.box("chest", "right_arm", (-4.2, -3.2, -2.6), (6, 3, 5), iron, grow=0.55)
	s.box("chest", "right_arm", (-4, 0.2, -2.5), (5, 2, 5), iron, grow=0.4)
	s.box("chest", "left_arm", (-1.5, 4.2, -2.5), (5, 5, 5), art(front=["EDDDC", "DAAAB", "DDCCB", "DAAAB", "CBBBA"], rest=solid(3)), grow=0.3)
	# the brigandine's skirt, plated in rows, and a padded collar
	s.box("chest", "right_leg", (-2.5, -0.8, -2.5), (5, 5, 5), art(rest=riveted), grow=0.45)
	s.box("chest", "body", (-4, -1.8, -2.4), (8, 2, 5), solid(0, mid=4), grow=0.5)
	# an arrow bag at the right hip, fletchings showing
	s.box("legs", "body", (-6.4, 8, -1.6), (2, 7, 3), cloth(3, mid=4), rot=(0, 0, 0), grow=0.25)
	s.box("legs", "body", (-6.3, 5.4, -1.6), (2, 3, 3), art(side=["f.g", "g.f", "dBd"], front=["g.", ".f", "dB"], back=["f.", ".g", "dB"], rest=lambda *a: "."), grow=0.05)
	s.box("legs", "right_leg", (-2, 4.6, -3.3), (4, 3, 1), art(front=["eedc", "dfec", "cccb"], rest=iron), grow=0.15)
	return s


RAISED = {"bounty_leathers": bounty_raised, "frost_furs": frost_raised, "bowman_brigandine": bowman_raised}

# ---- the arrows and the flask -------------------------------------------------------------------------------------------------------
VENOM = ramp("142407", "26420c", "3f6a14", "61951f", "8cbf35", "bbe163", "f0fbb8")
CRYSTAL = ramp("2a1c4e", "46307c", "6a4eaf", "9379d6", "b9a8ee", "ddd8fb", "ffffff")
GLASS = ramp("26343a", "42565e", "668089", "8fabb2", "b8d0d4", "dbeaec", "ffffff")
FEATHER = ramp("4a4c50", "717479", "999ca1", "bdc0c4", "d9dbde", "eeeff1", "ffffff")
FLASK = """
................
......aaaa......
......aeca......
.....hhhhhh.....
......hlkh......
.....hm33jh.....
....hm5443jh....
...hm554433jh...
...hl564333jh...
...hl443332ih...
...hk433622ih...
....hj3322ih....
.....hhhhhh.....
................
................
................
"""


def dart(p, x, y, n, dx, dy, head=("B", "E", "G"), feather=("k", "m"), shaft=("e", "b")):
	"""A small arrow with its point at (x, y), n pixels long, flying (dx, dy): along a row, a column or a diagonal."""
	steel, bright, glint = head
	if dx and dy:
		for i in range(2, n):
			p.dots(shaft[1], (x - dx * i, y - dy * (i - 1))).dots(shaft[0], (x - dx * i, y - dy * i))
		for k in range(0, 4):
			for a, b in ((0, k), (k, 0)):
				p.dots(steel, (x - dx * a, y - dy * b))
		p.dots(steel, (x - dx, y - dy * 2), (x - dx * 2, y - dy)).dots(bright, (x - dx, y - dy), (x - dx * 2, y), (x - dx, y)).dots(glint, (x, y))
		for i in (n - 1, n - 2, n - 3):
			p.dots(feather[1], (x - dx * i, y - dy * (i - 2)), (x - dx * i, y - dy * (i - 3)))
			p.dots(feather[0], (x - dx * (i - 1), y - dy * i), (x - dx * (i - 2), y - dy * i))
		return p
	side = (abs(dy), abs(dx))
	for i in range(2, n):
		p.dots(shaft[0], (x - dx * i, y - dy * i)).dots(shaft[1], (x - dx * i + side[0], y - dy * i + side[1]))
	for i, wide in enumerate((0, 1, 1, 2)):
		for k in range(-wide, wide + 2):
			if i or k in (0, 1):
				p.dots(bright if k <= 0 else steel, (x - dx * i + side[0] * k, y - dy * i + side[1] * k))
	p.dots(glint, (x - dx, y - dy))
	for i in range(n - 3, n):
		for k in (-1, 2):
			p.dots(feather[1] if k < 0 else feather[0], (x - dx * i + side[0] * k, y - dy * i + side[1] * k))
	return p


ARROW = [
	"................",
	".............AA.",
	"...........AAFA.",
	"..........AEFEA.",
	"..........ADEA..",
	".........aeAA...",
	"........aeca....",
	".......aeca.....",
	"......aeca......",
	".....aeca.......",
	"...hhdca........",
	"..hmlhaa........",
	".hmlkkh.........",
	".hlkjih.........",
	"..hhih..........",
	"...hh...........",
]


def gas_arrow():
	# a glass bulb of the poison bound behind the point
	g = laid(ARROW, 7, 3, ["..000...", ".05540..", "0564430.", "0544320.", "0443220.", ".03220..", "..000..."])
	return draw(g, VENOM, "wood", FEATHER, "iron")


def crystal_arrow():
	g = laid(ARROW, 9, 0, ["....000", "...0650", "..06540", ".065430", "0554320", ".04320.", "..030.."])
	g = laid(g, 8, 6, ["060", "0540", ".00."])
	return draw(g, CRYSTAL, "wood", ramp("33506e", "4f7698", "76a2c2", "a0c8e0", "c6e2f1", "e4f3fa", "ffffff"), CRYSTAL)


def laid(grid, x0, y0, patch):
	g = [list(r) for r in kit.rows(grid)]
	for j, line in enumerate(patch):
		for i, ch in enumerate(line):
			if ch != "." and 0 <= y0 + j < len(g) and 0 <= x0 + i < len(g[0]):
				g[y0 + j][x0 + i] = ch
	return ["".join(r) for r in g]


# ---- the skill icons: 0-6 the way's colour, a-g wood, h-n feathers, A-G steel -----------------------------------------------------------
BOUNTY = ramp("3a1d06", "66360b", "9a5a14", "cc8622", "efb23c", "ffd879", "fff5cf")
FROST = ramp("123048", "215577", "3a83ab", "5fb2d3", "93d8ec", "c9f1f9", "ffffff")
WAR = ramp("400e04", "751f08", "b43c0e", "e5681c", "fc9d34", "ffd06c", "fff4c8")


def pic(way):
	return Pic(way, "wood", FEATHER, "steel")


def ricochet():
	p = pic(BOUNTY)
	dart(p, 14, 2, 10, 1, -1)
	p.outline("0")
	for i, (x, y) in enumerate(((0, 2), (1, 4), (2, 6), (3, 8), (4, 10))):
		p.dots("345"[i // 2], (x, y), (x, y + 1))
	p.stamp(0, 12, ["....5.6.5...", "AAAA45654AAA", "AEEEEEDDDCBA", "AAAAAAAAAAAA"])
	return p.image()


def crippling_shot():
	p = pic(BOUNTY)
	dart(p, 15, 6, 16, 1, 0)
	p.outline("0")
	p.stamp(3, 1, ["..aaaaa..", "..aedca..", "..aedca..", "..aedba..", "..aFdca..", "..aAdba..", "..aedca..", "..aedba..", ".aeddcaa.", "aeddddcca", "aedcccbba", "abbbbbbba", "aaaaaaaaa"])
	p.dots("4", (3, 5), (3, 8), (12, 11), (13, 12)).dots("5", (2, 4), (2, 9))
	return p.image()


def vanish():
	p = Pic(BOUNTY, "black", FEATHER)
	p.stamp(3, 1, ["...aaaa...", "..aeddca..", ".aedaacca.", ".adaaaaca.", ".adkaakca.", ".aedaacba.", "aeeddddcba", "aeddccccba", "adddcccbba", "adccccbbba", "adc.cc.bba", ".a.c..b.a."])
	p.disc("j", 3.6, 14, 2.4, 1.7).disc("j", 12, 14.2, 2.8, 1.6).disc("j", 8, 14.6, 2.6, 1.3)
	p.disc("l", 3.2, 13.7, 1.6, 1.1).disc("l", 11.6, 13.9, 2, 1).disc("l", 7.6, 14.5, 1.6, 0.8)
	p.dots("k", (1, 10), (14, 11), (13, 9), (2, 8)).dots("n", (3, 13), (11, 13))
	return p.image()


def volley():
	p = pic(FROST)
	for x, y in ((2, 9), (7, 11), (12, 9)):
		dart(p, x, y, 10 if y == 9 else 12, 0, 1, head=("2", "5", "6"))
	p.outline("0")
	p.stamp(0, 13, ["..4....4....4...", ".454.445.44454..", "3333333333333333"])
	return p.image()


def ice_burst():
	import math
	p = Pic(FROST)
	for i in range(8):
		a = math.radians(i * 45 + 22.5 * 0)
		r = 7.4 if i % 2 == 0 else 6
		c, s = math.cos(a), math.sin(a)
		p.poly("3", [(8 - s * 1.7, 8 + c * 1.7), (8 + c * r, 8 + s * r), (8 + s * 1.7, 8 - c * 1.7)])
		p.line("5", 8, 8, 8 + c * (r - 1.5), 8 + s * (r - 1.5), 0.9)
	p.shade("3").disc("4", 8, 8, 2.6).disc("6", 7.6, 7.6, 1.5).outline()
	return p.image()


def double_nock():
	p = pic(WAR)
	dart(p, 10, 1, 10, 1, -1, feather=("2", "4"))
	dart(p, 14, 6, 10, 1, -1, feather=("2", "4"))
	p.outline("0")
	return p.image()


def fire_arrow():
	p = pic(WAR)
	p.poly("2", [(15.5, 0.5), (15.6, 6), (13, 10.4), (9.6, 12.4), (10, 10), (6.6, 11), (7.4, 8.6), (4.6, 8.4), (6.4, 6.2), (3.8, 4.4), (7, 3.4), (10, 0.6)])
	p.poly("3", [(15, 1), (14.6, 5.6), (12, 9.4), (10.6, 10), (10.4, 8.4), (8, 9.2), (8, 7.4), (6.4, 7.2), (7.6, 5.6), (6.6, 4.4), (8.4, 3.8), (10.4, 1.6)])
	p.poly("5", [(14.6, 1.4), (13.6, 5), (11.4, 7.4), (9.2, 7.4), (8.8, 5.2), (10.8, 2.6)])
	p.outline("0")
	dart(p, 14, 1, 14, 1, -1)
	return p.image()


def pinning_shot():
	p = pic(WAR)
	dart(p, 7, 14, 15, 0, 1, feather=("2", "4"))
	p.outline("0")
	p.stamp(0, 11, [".00aaa....aaa00.", "0aeedca00aedccb0", "aedcccba0adcbbca", "adcbcbbbabbbcbaa", ".aaaaaaaaaaaaaa."])
	p.dots("5", (3, 9), (12, 9), (1, 7), (14, 8)).dots("4", (4, 10), (11, 10))
	return p.image()


def line_of_fire():
	p = pic(WAR)
	tongues = ((2.2, 6), (6.2, 7.4), (10.2, 6), (14, 7.6))
	for letter, k, wide in (("2", 1.0, 2.3), ("3", 0.78, 1.7), ("5", 0.45, 1.0)):
		for x, tall in tongues:
			p.poly(letter, [(x - wide, 16), (x - wide * 0.8, 16 - tall * k * 0.5), (x - 0.2, 16 - tall * k), (x + wide * 0.8, 16 - tall * k * 0.45), (x + wide, 16)])
	dart(p, 15, 3, 15, 1, 0, feather=("2", "4"))
	p.outline("0")
	return p.image()


KEG = """
...........6....
..........5m5...
.........45.....
........k.......
.....aaakaaa....
....aedccbbba...
...adededcbcba..
...BEFEDDCCBBA..
...aedeedcbcba..
...aeddedcbbba..
...adededcbcba..
...BEFEDDCCBBA..
...adcdccbbaba..
....aaccbbbaa...
.....aaaaaaa....
................
"""


def powder_keg():
	return draw(KEG, WAR, "wood", "rope", "iron")


SKILLS = {f.__name__: f for f in (ricochet, crippling_shot, vanish, volley, ice_burst, double_nock, fire_arrow, pinning_shot, line_of_fire, powder_keg)}


def build():
	out, table = {"icons": [], "worn": [], "skills": []}, {}
	for name, img in (("gas_arrow", gas_arrow()), ("crystal_arrow", crystal_arrow()), ("venom_flask", draw(FLASK, VENOM, "wood", GLASS))):
		kit.item(name, img)
		out["icons"].append((name, img))
	for name, d in SETS.items():
		a, b = kit.sheets(WORN[name], d["ramps"])
		shape = RAISED[name]()
		kit.equipment(name, a, b)
		shape.write(name)
		out["worn"].append((name, a.img, b.img, shape, shape.write_texture(name, *d["ramps"])))
		for piece, grid in d["icons"].items():
			img = draw(grid, *d["ramps"])
			kit.item(piece, img)
			table[piece] = (name, name)
			out["icons"].append((piece, img))
	for name, fn in SKILLS.items():
		img = fn()
		kit.spell("arch_" + name, img)
		out["skills"].append((name, img))
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the archer crossroads' gear")

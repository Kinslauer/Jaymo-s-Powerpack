"""The four hunter lodges (RPG classes W8, W9, W10): each lodge's armour in three grades, its manual and medallion, and the
glyph stones.

  Glassmere   the signs: a deep-hooded robe the blue of a lake, a short mantle, glass at the throat
  Redthorn    quick bleeding cuts: laced crimson leathers, a face scarf, thorns on the shoulder, knives at the belt
  Ironbarrow  harm shrugged off: a flat-topped great helm, heavy round pauldrons, tassets
  Greyfell    balanced: grey mail under a green-grey surcoat, a wolf's pelt over the shoulders

A journeyman's set is plain and bound in hide; the adept's is edged in silver and gains a piece or two; the master's is edged in
gold and has the whole harness.

    python3 -m tools.rpg_art.lodges
"""
from __future__ import annotations

import json
import os

from PIL import Image

from . import kit
from .kit import Raised, Sheet, art, cloth, draw, fur, ramp, solid

LAKE = ramp("0d1830", "182c52", "254677", "33629b", "4a83bb", "76aad8", "b2d6ef")
GLASS = ramp("164152", "27687c", "3f97aa", "6cc4d0", "a0e2e6", "cff5f4", "ffffff")
CRIMSON = ramp("1e090c", "3b1115", "5c1b1f", "822929", "a53c37", "c65e4f", "e5937c")
DARK = "darkleather"
MAIL = ramp("1b1e22", "33383d", "4f555b", "697077", "808990", "a3abb0", "d2d8db")
SURCOAT = ramp("18211b", "2a372d", "405142", "596d5a", "758a74", "97aa94", "c0cebb")
PELT = ramp("24211e", "403b36", "625b53", "857d72", "a89f92", "c9c1b4", "e9e4da")
BARROW = ramp("0f1217", "1f242b", "343b45", "4d5663", "6a7585", "8d99a8", "c6cfd9")
UMBER = ramp("1b120c", "332216", "4e3522", "6b4b31", "876345", "a58062", "c6a487")
TRIM = {"journeyman": "hide", "adept": "silver", "master": "gold"}
GRADES = ("journeyman", "adept", "master")
PIECES = {"glassmere": ("hood", "robe", "breeches", "shoes"), "redthorn": ("cap", "jerkin", "leggings", "boots"),
	"ironbarrow": ("helm", "cuirass", "greaves", "sabatons"), "greyfell": ("coif", "hauberk", "chausses", "boots")}

# ---- Glassmere: 0-6 the cloth, a-g the trim, h-n the glass -------------------------------------------------------------------
G_HOOD = """
................
.....0000.......
....045430......
...04554330.....
..0455443330....
..0454eeed320...
..044e0000d320..
..044e0000c320..
..033d0000c220..
..033d0000c220..
..0433d00c2210..
...04333322210..
..0444333222210.
..000000000000..
................
................
"""
G_ROBE = """
................
..0000....0000..
.045430..034320.
.04544300433320.
.04444deed33220.
.044304de303320.
.03304443303220.
.0dd04443320dc0.
.000.0eddc0.000.
....04443220....
...0444433220...
...0434433220...
..043443322210..
..0dddcdcccbb0..
..000000000000..
................
"""
G_LEGS = """
................
................
....00000000....
...0eedddccb0...
...0454333220...
...0454333220...
...0443003320...
...0443003320...
...0430..0320...
...0430..0320...
...0430..0320...
...0dc0..0cb0...
...0330..0220...
...0000..0000...
................
................
"""
G_SHOES = """
................
................
................
................
................
...0000..0000...
...0ed0..0dc0...
...0430..0320...
...0430..0320...
..04430..03320..
.044320..033220.
.0ddcc0..0cccb0.
.000000..000000.
................
................
................
"""
# what a better grade adds to its icons: piece -> (x, y, rows)
PLUS = {
	"glassmere_adept": {"robe": [(7, 9, ["ed", "ed", "ed", "ed"])]},
	"glassmere_master": {"hood": [(6, 4, [".mk.", "fnle"])], "robe": [(7, 4, ["nl", "mk"]), (7, 9, ["fd", "ed", "ed", "ed"]), (1, 1, [".n..........m..", "nm..........lk."])]},
	"redthorn_adept": {"jerkin": [(10, 1, ["hhhh", "eeddh", "ihhih"])]},
	"redthorn_master": {"cap": [(3, 10, ["ijjjjjjjih", "hijjiiiihh", ".hhhhhhhh."])], "jerkin": [(9, 0, [".f.f.e", "hhhhhh", "eeddch", "ihhihh"]), (1, 6, [".eed"])]},
	"ironbarrow_adept": {"helm": [(6, 1, ["0ed0"])], "greaves": [(4, 6, ["eed..ddc"])]},
	"ironbarrow_master": {"helm": [(5, 0, [".0000.", "0feed0", ".feed."])], "cuirass": [(0, 0, [".000........000.", "0fee0......0edd0"]), (6, 7, ["fed", "ehc", "dcb"])],
		"greaves": [(4, 6, ["fed..edc", "edc..dcb"])]},
	"greyfell_adept": {"hauberk": [(5, 6, ["4e4433d3"])]},
	"greyfell_master": {"coif": [(3, 0, ["AA......AA", "AFA....ADA", "AEFFEEDDCA", "AEfEEDDfCA", ".AEEDDCCA."])], "hauberk": [(7, 5, ["fd", "ec"]), (1, 5, ["AED.......DCBA", ".AG.......GCA."])]},
}
G_WORN_HEAD = """
45544433|45555443|34444433
44433322|4eeeeee3|34333332
4443332d|e......d|33333322
4433332d|e......d|33233232
4433322d|d......c|33232232
4433322d|d......c|33232222
44333222|dd....cc|32232222
33222211|2cccccc1|22222211
"""
G_WORN_BODY = """
4444|44deed33|34444433
4433|444de333|33433333
4332|4443d333|33432332
4332|44433332|33432332
4332|43433232|33432332
4332|43433232|33332322
3322|43433232|33332322
dddc|ddddeddc|dddddccc
bbbb|bbbbbbbb|bbbbbbbb
4332|43433232|33432322
3322|43432232|33432322
3221|33222221|32222221
"""
G_WORN_ARM = """
5444|4443|3444
4443|4433|3443
4433|4432|3343
4433|4332|3343
4432|4332|3342
4332|4332|3332
4332|4332|3332
4332|4332|3332
4332|3332|3322
4332|3322|3322
eddc|eddc|dddc
bbbb|bbbb|bbbb
"""
G_WORN_FEET = """
eddd|eddc|dddc
4433|4433|3332
4332|4332|3322
4332|4432|3322
3322|3321|2221
0000|0000|0000
"""
G_WORN_LEG = """
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
4332|4332|3332
4332|4332|3332
4332|4322|3322
4332|4322|3322
3322|3322|3322
3322|3322|3222
3222|3222|2222
2211|2221|2211
"""
WAIST = """
4433|44433332|33333332
eddc|eddeeddc|ddddddcc
bbbb|bbbccbbb|bbbbbbbb
3322|33333322|33332222
"""


def g_raised(grade):
	s = Raised(128, 64)
	n = GRADES.index(grade)
	# the hood's point, falling behind in three narrowing folds, and its deep rim round the face
	s.box("head", "head", (-3.5, -1.5, 0), (7, 5, 3), cloth(0, fold=4), pivot=(0, -7, 3.4), rot=(-14, 0, 0), grow=0.3)
	s.box("head", "head", (-2.5, -1.2, 0), (5, 4, 3), cloth(0, fold=5), pivot=(0, -6.4, 6), rot=(-34, 0, 0), grow=0.15)
	s.box("head", "head", (-1.5, -0.9, 0), (3, 3, 3), cloth(0, fold=3, mid=2), pivot=(0, -4.9, 8.2), rot=(-58, 0, 0))
	s.box("head", "head", (-4.5, -9.3, -5.9), (9, 1, 1), solid(1), grow=0.2)
	s.box("head", "head", (-5.2, -8.4, -5.8), (1, 8, 1), solid(1, mid=3), grow=0.1, pair="x")
	# a short mantle round the shoulders
	s.box("chest", "body", (-5, -0.6, -3), (10, 4 + (n > 0), 6), cloth(0, hem="d"), grow=0.45)
	s.box("chest", "right_arm", (-3.5, -2.7, -2.5), (5, 5, 5), cloth(0, hem="d", fold=4), grow=0.55)
	# the skirts, one to a leg, so they part as the wearer walks
	s.box("chest", "right_leg", (-2.55, -0.6, -2.5), (5, 9, 5), cloth(0, hem="d"), grow=0.45)
	# wide cuffs
	s.box("chest", "right_arm", (-3.5, 6.4, -2.5), (5, 3, 5), cloth(0, hem="d", fold=4), grow=0.6)
	if n >= 1:
		# a stole down the front, edged
		s.box("chest", "body", (-1.5, 4, -3.5), (3, 13, 1), art(front=["d3c"] * 12 + ["ddc"], rest=solid(0)), grow=0.05)
	if n == 2:
		# a stiff collar, a glass at the throat and one at the brow, and shards of it on the shoulders
		s.box("chest", "body", (-4.5, -3, 1.6), (9, 3, 2), solid(1), grow=0.3)
		s.box("chest", "body", (-1.5, 0.3, -4.4), (3, 3, 1), art(front=["bdb", "dnd", "bkb"], rest=solid(1)), grow=0.1)
		s.box("head", "head", (-1, -10, -6.2), (2, 3, 1), art(front=["nm", "ml", "kj"], rest=solid(2)), grow=0.15)
		s.box("chest", "right_arm", (-1, -4, -1), (2, 4, 2), solid(2, top=6, mid=4, low=2), pivot=(-2.4, -2.6, 0), rot=(0, 20, -24))
		s.box("chest", "right_arm", (-0.5, -2.5, -0.5), (1, 3, 1), solid(2, top=6, mid=5, low=2), pivot=(-1.4, -2.8, -2), rot=(12, 0, -12))
	return s


# ---- Redthorn: 0-6 crimson leather, a-g the trim, h-n dark leather ------------------------------------------------------------
T_CAP = """
................
............g...
...........gf...
.....00000gfe...
....045443fe0...
...04554433d20..
...0454433320...
..0444333332210.
..0hiddeeddcih0.
..0ijjiiiiiijh0.
...0jih..hijh0..
...0jh....ijh0..
...0h0....0ih0..
................
................
................
"""
T_JERKIN = """
................
..0000....0000..
.045430..034320.
.04544300433320.
.04444h00h33220.
.0443hjeejh3320.
..0004hjjh2000..
...0443eeh320...
...0443jjh320...
...0443eeh220...
...0ijjjjjiih...
...0ijeffeiih...
...0443333220...
....04332220....
.....000000.....
................
"""
T_LEGS = """
................
................
....hhhhhhhh....
...hjjeffejih...
...0454333220...
...045h33h220...
...0443003320...
...0430..0320...
...0ij0..0ih0...
...0ej0..0ed0...
...0jj0..0ji0...
...0430..0320...
...0320..0210...
...0000..0000...
................
................
"""
T_BOOTS = """
................
................
................
................
...0000..0000...
...0jj0..0ji0...
...0430..0320...
...0ed0..0dc0...
...0430..0320...
...0430..0320...
..04430..03320..
.044320..033220.
.0iiih0..0hiih0.
.000000..000000.
................
................
"""
T_WORN_HEAD = """
45544433|45544443|34444433
44443333|44443333|33433332
44333332|44333332|33333322
iddddddc|eddeeddc|ddddddcc
ijjjjiii|ijjjjiii|jjiiiiih
44333221|h......h|33222222
33322211|........|32222221
.....211|........|22211111
"""
T_WORN_BODY = """
4444|444hh333|34444433
4433|44heeh33|33444333
4332|44hjjh32|33433332
4332|43heeh32|33433332
4332|43hjjh32|33433332
4332|43heeh32|33333322
4322|43hjjh22|33333322
4322|43344322|33333322
ijii|ijjeejih|jjjjjiii
hihh|hihffhhh|hihihihh
4332|44332332|33433322
3221|33222221|32222221
"""
T_WORN_ARM = """
5444|4443|3444
4443|4433|3443
4433|4432|3343
4332|4332|3332
4332|4332|3332
4332|4332|3322
ijii|ijji|iiih
jjji|eddc|jiih
jjji|jjji|jiih
jjji|eddc|jiih
jiih|jiih|iihh
2211|2211|1111
"""
T_WORN_FEET = """
jjji|jjji|iiih
4433|4433|3332
eddc|eddc|dcc3
4332|4332|3322
4332|4432|3322
iihh|iiih|hhhh
"""
T_WORN_LEG = """
4443|4443|3443
4433|4433|3443
4332|4432|3342
4332|4332|3332
ijji|ijji|3332
jeej|jjji|3322
jjji|jeei|3322
iiih|iiih|3322
4332|4332|3322
4332|4322|3322
3322|3322|2222
2211|2211|2211
"""


def t_raised(grade):
	s = Raised(128, 64)
	n = GRADES.index(grade)
	# the cap's peak and its feather
	s.box("head", "head", (-4.5, -4.8, -7.3), (9, 1, 3), solid(0, mid=2), grow=0.1)
	s.box("head", "head", (0, -7, 0), (1, 7, 2), art(side=["gf", "gf", "fe", "fe", "ed", "ed", "dc"], rest=solid(1, mid=4)), pivot=(-5.4, -4.5, 0.5), rot=(-38, 0, -8))
	# a scarf wound at the throat, its tail behind
	s.box("chest", "body", (-4, -1.6, -2.8), (8, 3, 6), cloth(2, mid=4), grow=0.6)
	s.box("chest", "body", (1.2, 0.6, 2.9), (3, 8, 1), cloth(2, mid=4), rot=(8, 0, -6))
	# a belt with a knife at each hip
	s.box("legs", "body", (-4.5, 9.6, -2.5), (9, 2, 5), solid(2, mid=3), grow=0.35)
	s.box("legs", "body", (-1, 9.5, -3.4), (2, 2, 1), solid(1), grow=0.15)
	s.box("legs", "body", (-5.9, 9.5, -1.5), (1, 6, 2), art(side=["ff", "dd", "jj", "ji", "ji", "ih"], front=["f", "d", "j", "j", "i", "h"], back=["f", "d", "j", "j", "i", "h"], rest=solid(2)),
		pivot=(0, 0, 0), rot=(0, 0, 0), pair="x" if n else False)
	if n >= 1:
		# a layered leather guard on the left shoulder
		for k in range(3):
			s.box("chest", "left_arm", (-1.6, -3.4 + 1.6 * k, -2.7), (6, 2, 5), solid(2 if k % 2 else 0), grow=0.65 - 0.12 * k)
		# the coat's tails
		s.box("chest", "right_leg", (-2.5, -0.4, 1.4), (4, 8, 1), cloth(0, hem="d", fold=4), grow=0.15)
	if n == 2:
		# thorns on the shoulder, a guard on the other, and a scarf drawn up over the mouth
		for x, z, tall in ((1.2, -1.7, 3), (3.2, 0.3, 4), (1.2, 2.0, 3)):
			s.box("chest", "left_arm", (-0.5, -tall, -0.5), (1, tall, 1), solid(1, top=6, mid=4, low=2), pivot=(x, -3.4, z), rot=(-10 * (z > 1) + 10 * (z < -1), 0, 18 if x > 2 else 4))
		s.box("chest", "right_arm", (-4.4, -3.2, -2.7), (6, 3, 5), solid(0), grow=0.5)
		s.box("head", "head", (-4, -3.4, -5.4), (8, 3, 1), cloth(2, mid=4), grow=0.35)
		s.box("head", "head", (-5.4, -3.4, -4.4), (1, 3, 8), cloth(2, mid=3), grow=0.2, pair="x")
		s.box("chest", "right_arm", (-3.6, 5, -2.5), (5, 4, 5), solid(2), grow=0.25)
		s.box("chest", "right_arm", (-4.3, 5.6, -0.5), (1, 3, 1), solid(1, mid=4), grow=-0.05)
	return s


# ---- Ironbarrow: 0-6 the plate, a-g the trim, h-n umber cloth -----------------------------------------------------------------
I_HELM = """
................
................
....00000000....
...0566544330...
...0455443320...
...0eeddddcc0...
...0444dd3320...
...000hddh000...
...0444dd3320...
...04h4dd3h20...
...0444dd3320...
...04h4dd3h20...
...0344dc3210...
....00000000....
................
................
"""
I_CUIRASS = """
................
.0000......0000.
045540....044320
0456540000443320
0eeddc0540edccb0
0443104555012220
.000.0455430.000
...0455443320...
...0554443320...
...0ddeeddcc0...
...0445543320...
...0ddeeddcc0...
....04433210....
.....000000.....
................
................
"""
I_GREAVES = """
................
................
...0000000000...
...0eeddddccb0..
...05544333220..
...05544333220..
...0dd0hh0cc0...
...0550..0430...
...0ede..edc0...
...0550..0430...
...0550..0430...
...0540..0420...
...0430..0310...
...0000..0000...
................
................
"""
I_SABATONS = """
................
................
................
...0000..0000...
...0ed0..0dc0...
...0550..0430...
...0550..0430...
...0dd0..0dc0...
...0550..0430...
..05540..04330..
.0ddd40..04cdc0.
0554430..0443320
0000000..0000000
................
................
................
"""
I_WORN_HEAD = """
56555443|56665543|45555443
45444333|45555433|44444333
eddddddc|edddfddc|dddddddc
45444332|44440332|34443332
444443hh|h000d000|44443332
45444332|4444dd32|34443322
44443322|4h4hd2h2|34433322
33332221|3333c221|33322221
"""
I_WORN_BODY = """
4444|45566543|44555443
5444|45566543|44555443
4433|45565433|44554433
4433|45554433|44554433
4433|44554433|44454433
4332|44554332|34444332
eddc|eddddddc|dddddddc
4433|45554433|44454433
4332|44444332|34444332
eddc|eddddddc|dddddddc
4432|45554432|34444332
3221|33332221|33222221
"""
I_WORN_ARM = """
5554|5554|4555
5544|5544|4544
5443|5443|4443
eddc|eddc|dddc
kjkj|kjkj|jiji
jiji|jiji|iiii
kjkj|kjkj|jiji
eddc|eddc|dddc
5544|5544|4444
5443|5443|4443
4433|4433|3332
3221|3221|2221
"""
I_WORN_FEET = """
eddc|eddc|dddc
5543|5554|4433
5443|5543|4433
eddc|eddc|dddc
5443|5544|3332
2211|3322|2211
"""
I_WORN_LEG = """
5544|5554|4544
5443|5544|4443
5443|5543|4443
5443|5443|4433
4433|4433|3332
eddc|eddc|hihh
5544|5665|ihih
eddc|eddc|hihh
5443|5543|4443
5443|5443|4433
4433|4433|3332
3222|3332|2222
"""


def i_raised(grade):
	s = Raised(128, 64)
	n = GRADES.index(grade)
	plate = solid(0, top=5, mid=4, low=1)

	def edged(face, x, y, w, h):
		if face in ("front", "back", "left", "right") and y == h - 1:
			return "e" if x == 0 else "c" if x == w - 1 else "d"
		return plate(face, x, y, w, h)
	# a great helm's flat crown, brow and breath plate either side of the slit, and the cross over them
	s.box("head", "head", (-4.5, -9.9, -4.5), (9, 1, 9), plate, grow=0.05)
	s.box("head", "head", (-4.5, -9, -5.9), (9, 4, 1), edged, grow=0.25)
	s.box("head", "head", (-4.5, -3.9, -5.9), (9, 4, 1), art(front=["544444443", "4h4h4h4h3", "444444432", "433333321"], rest=plate), grow=0.25)
	s.box("head", "head", (-0.5, -9, -6.5), (1, 9, 1), solid(1, mid=4), grow=0.1)
	# round pauldrons, a second lame below
	s.box("chest", "right_arm", (-4.4, -3.6, -3), (6, 4, 6), edged, grow=0.45)
	s.box("chest", "right_arm", (-4.2, 0.6, -2.5), (5, 2, 5), edged, grow=0.45)
	# a gorget, and the fauld over the hips
	s.box("chest", "body", (-4.5, -1.2, -2.5), (9, 2, 5), edged, grow=0.7)
	s.box("chest", "right_leg", (-2.8, -0.6, -2.5), (5, 3, 5), edged, grow=0.4)
	s.box("feet", "right_leg", (-2.5, 10.4, -4.3), (5, 2, 2), plate, grow=0.15)
	if n >= 1:
		# knee cops, a comb along the crown, elbow plates
		s.box("legs", "right_leg", (-2, 4.2, -3.4), (4, 3, 1), art(front=["dddc", "d54c", "bccb"], rest=plate), grow=0.25)
		s.box("head", "head", (-0.5, -11, -4), (1, 1, 8), solid(1, mid=4), grow=0.15)
		s.box("chest", "right_arm", (-4.6, 3.6, -1.5), (1, 3, 3), art(side=["ddd", "d6c", "bcb"], rest=plate), grow=0.2)
	if n == 2:
		# the barrow over the brow, guards standing off the shoulders, tassets, a boss on the breast
		s.box("head", "head", (-2.5, -11, -6), (5, 2, 1), art(front=[".efd.", "effdc"], rest=solid(1)), grow=0.2)
		s.box("chest", "right_arm", (-4.9, -5.6, -3), (1, 3, 6), art(side=["eeeddd", "d5554c", "d5544c"], rest=solid(1)), grow=0.1, rot=(0, 0, 0))
		s.box("chest", "body", (-2.5, 2, -3.6), (5, 5, 1), art(front=[".ded.", "d565c", "e5h4d", "d544c", ".cdc."], rest=solid(1)), grow=0.1)
		s.box("chest", "right_leg", (-2.4, 2.4, -3.3), (4, 4, 1), edged, grow=0.25)
		s.box("feet", "right_leg", (-2.5, 4.9, -3.4), (5, 2, 1), edged, grow=0.1)
	return s


# ---- Greyfell: 0-6 the surcoat, a-g the trim, h-n the mail, A-G the pelt ---------------------------------------------------------
F_COIF = """
................
................
.....hhhhhh.....
....hlmklkjh....
...hlmklkjkih...
...hmkljkjijh...
...hkedddddih...
...hlh0000hjh...
...hkh0000hih...
...hlh0000hjh...
...hklh00hjih...
..hlklkhhjkjih..
..hklkjkjkjiih..
...hhhhhhhhhh...
................
................
"""
F_HAUBERK = """
................
..AAAA....AAAA..
.AEFEDA..ADEDCA.
.ADEFEDAADEDCBA.
.AECDBADDABCBDA.
.hkjA0ABBA0Ajih.
.hjh04433320hih.
.hh.05443320.hh.
....05443320....
....0ddeedcb....
....0443h320....
...hk443h32jh...
...hj443032ih...
...hk000000ih...
....hhh..hhh....
................
"""
F_CHAUSSES = """
................
................
....hhhhhhhh....
...hddeeeddcb...
...hlklkjkjih...
...hklkjkjkih...
...hlkhhhhjih...
...hklh..hkih...
...hded..dcch...
...hkjh..hjih...
...hlkh..hkih...
...hkjh..hjih...
...hjih..hiih...
...hhhh..hhhh...
................
................
"""
F_BOOTS = """
................
................
................
...AAAA..AAAA...
..AEFDA..ADECA..
..ADEDA..ADCBA..
...0430..0320...
...0ed0..0dc0...
...0430..0320...
...0430..0320...
..04430..03320..
.044320..033220.
.022110..021110.
.000000..000000.
................
................
"""
F_WORN_HEAD = """
klkljkji|lklkljkj|jkjkjkji
lkjkjkij|klkjkjkj|kjkjkjij
klkjkjii|lkjkjkji|jkjkjkji
eddddddc|eddddddc|ddddddcc
lkjkjiih|h......h|kjkjkjij
klkjkjij|k......j|jkjkjkji
lkjkjiih|jk....ji|kjkjkjij
jijijihh|ijijijih|jijijijh
"""
F_WORN_BODY = """
jkjk|44444333|34444433
kjkj|44443333|33433332
jkji|44433332|33433332
kjij|44443332|33433332
jkji|44433332|33333322
kjij|44433322|33333322
jkji|44333322|33333322
ddcc|dddeeddc|ddddddcc
bbbb|bbbccbbb|bbbbbbbb
jkji|44433332|33433322
kjij|43433232|33432322
jihi|33322221|32222221
"""
F_WORN_ARM = """
lklk|lklk|klkl
klkj|klkj|lkjk
lkjk|lkjk|kjkj
klkj|klkj|jkji
lkjk|lkjk|kjij
klkj|klkj|jkji
lkjk|lkjk|kjij
eddc|eddc|dddc
4443|4443|3332
4332|4332|3322
eddc|eddc|dcc3
2211|2211|1111
"""
F_WORN_FEET = """
EDED|EDED|DCDC
DCDB|DCDB|CBCB
eddc|eddc|dddc
4332|4332|3322
4332|4432|3322
1111|1111|0000
"""
F_WORN_LEG = """
lklk|lklk|klkl
klkj|klkj|lkjk
lkjk|lkjk|kjkj
klkj|klkj|jkji
eddc|eddc|kjij
4443|4443|jkji
4332|4432|kjij
bccb|bccb|jkji
kjkj|kjkj|kjij
lkjk|lkjk|jkji
kjij|kjij|ijih
jiih|jiih|hihh
"""


def f_raised(grade):
	s = Raised(128, 64)
	n = GRADES.index(grade)
	pelt, coat = fur(3), cloth(0, hem="d", fold=4)
	# the pelt over the shoulders and a clasp at the throat
	s.box("chest", "body", (-4.5, -1.4, -2.6), (9, 3, 6), pelt, grow=0.75)
	s.box("chest", "right_arm", (-4, -3.1, -2.5), (5, 3, 5), pelt, grow=0.75)
	s.box("chest", "body", (-1, 0.2, -4.3), (2, 2, 1), solid(1, mid=4), grow=0.1)
	# the mail's hem over the thighs
	s.box("chest", "right_leg", (-2.5, -0.6, -2.5), (5, 5, 5), art(rest=lambda f, x, y, w, h: "k" if (x + y) % 2 else ("j" if y < h - 1 else "i")), grow=0.3)
	if n >= 1:
		# the surcoat's front and back
		s.box("chest", "body", (-3, 11.6, -3.6), (6, 7, 1), coat, grow=0.05)
		s.box("chest", "body", (-3, 11.6, 2.6), (6, 7, 1), coat, grow=0.05)
		# a vambrace, and a fur cuff on the boots
		s.box("chest", "right_arm", (-3.5, 5.4, -2.5), (5, 4, 5), solid(1, mid=3), grow=0.2)
		s.box("feet", "right_leg", (-2.5, 5.2, -2.5), (5, 2, 5), pelt, grow=0.6)
	if n == 2:
		# the wolf's head drawn up over the coif, its ears, brow and muzzle, and its hide down the back
		s.box("head", "head", (-4.5, -10, -4.9), (9, 4, 10), pelt, grow=0.35)
		s.box("head", "head", (-2.5, -9.6, -7.9), (5, 2, 3), art(front=["AAAAA", "GFGFG"], top=["DEEED", "CDEDC", "CDEDC"], rest=pelt), grow=0.1)
		s.box("head", "head", (-1, -9.9, -8.5), (2, 1, 1), art(rest=lambda *a: "A"), grow=0.1)
		s.box("head", "head", (-4.2, -12.6, -2), (2, 3, 1), art(front=["AD", "ED", "BC"], back=["CC", "DC", "DC"], rest=solid(3)), pair="x", rot=(0, 0, 0))
		s.box("head", "head", (-3.6, -9.4, -5.6), (1, 1, 1), art(rest=lambda *a: "f"), pair="x", grow=0.05)
		s.box("chest", "body", (-4, 1.4, 3), (8, 11, 1), art(back=["DEDEDCDC", "DDEDDCDC", "CDDEDDCB", "CDEDDCCB", "DCDEDCBC", "CDDEDCCB", ".CDEDCB.", ".CDDCCB.", "..CDCB..", "...DC...", "...CB..."], rest=pelt), grow=0.35)
		s.box("chest", "right_arm", (-2, 3, 2.6), (3, 5, 1), art(back=["DED", "CDC", "CDB", "CDB", "G.G"], front=["CCC", "CCC", "BCB", "BCB", "G.G"], rest=pelt), grow=0.1)
	return s


LODGES = {
	"glassmere": dict(ramps=(LAKE, None, GLASS), icons=(G_HOOD, G_ROBE, G_LEGS, G_SHOES), raised=g_raised,
		worn=dict(head=G_WORN_HEAD, body=G_WORN_BODY, arm=G_WORN_ARM, feet=G_WORN_FEET, leg=G_WORN_LEG, waist=WAIST),
		caps=dict(head=["44455443"] * 1 + ["45444433"] * 6 + ["33333322"], body=["44444433"] * 4, arm=["5444"] * 4, sole="1")),
	"redthorn": dict(ramps=(CRIMSON, None, DARK), icons=(T_CAP, T_JERKIN, T_LEGS, T_BOOTS), raised=t_raised,
		worn=dict(head=T_WORN_HEAD, body=T_WORN_BODY, arm=T_WORN_ARM, feet=T_WORN_FEET, leg=T_WORN_LEG, waist=WAIST),
		caps=dict(head=["44444443", "45543332", "45433332", "45433332", "44333332", "44333332", "43333322", "33332222"], body=["44444433"] * 4, arm=["5444"] * 4, sole="h")),
	"ironbarrow": dict(ramps=(BARROW, None, UMBER), icons=(I_HELM, I_CUIRASS, I_GREAVES, I_SABATONS), raised=i_raised,
		worn=dict(head=I_WORN_HEAD, body=I_WORN_BODY, arm=I_WORN_ARM, feet=I_WORN_FEET, leg=I_WORN_LEG, waist=WAIST),
		caps=dict(head=["55555554"] + ["56555443"] * 6 + ["44444433"], body=["55555444"] * 4, arm=["5554"] * 4, sole="1")),
	"greyfell": dict(ramps=(SURCOAT, None, MAIL, PELT), icons=(F_COIF, F_HAUBERK, F_CHAUSSES, F_BOOTS), raised=f_raised,
		worn=dict(head=F_WORN_HEAD, body=F_WORN_BODY, arm=F_WORN_ARM, feet=F_WORN_FEET, leg=F_WORN_LEG, waist=WAIST),
		caps=dict(head=["lklklkjk", "klkjkjkj"] * 4, body=["lkjkjkji"] * 4, arm=["lklk", "klkj"] * 2, sole="0")),
}


def look(lodge, grade):
	"""A set's worn sheets, raised pieces and their texture."""
	d = LODGES[lodge]
	ramps = tuple(TRIM[grade] if r is None else r for r in d["ramps"])
	w, c = d["worn"], d["caps"]
	a, b = Sheet(*ramps), Sheet(*ramps)
	a.strip("head", w["head"]).cap("head", c["head"])
	a.strip("body", w["body"]).cap("body", c["body"], c["body"])
	a.strip("arm", w["arm"]).cap("arm", c["arm"], [c["arm"][0]] * 4)
	a.strip("leg", w["feet"], top=6).face("leg", "bottom", [c["sole"] * 4] * 4)
	b.strip("leg", w["leg"]).cap("leg", c["arm"])
	b.strip("body", w["waist"], top=8)
	shape = d["raised"](grade)
	return a, b, shape, ramps


# ---- the manuals: a bound book, the lodge's sign on its cover -------------------------------------------------------------------
MANUAL = [
	"................",
	"................",
	"...00000000000..",
	"..0554444443320.",
	"..05dd4444dc320.",
	"..04d444444c2l0.",
	"..04444444432l0.",
	"..04444444432l0.",
	"..04444444432l0.",
	"..04444444432k0.",
	"..04d444444c2k0.",
	"..04dd4444cc2k0.",
	"..03333333332k0.",
	"..0mllllllllk0..",
	"...0000000000...",
	"................",
]
# each lodge's sign, eight wide and six high, in the trim's and the accent's letters
SIGN = {
	"glassmere": ["...ff...", "..fnmd..", ".fnmlkd.", ".dmllkc.", "..dlkc..", "...cb..."],
	"redthorn": ["f.....e.", ".f.f.e..", "..fefe..", "...ed...", "..d.dc..", ".c...cb."],
	"ironbarrow": ["........", "...ff...", "..feed..", ".fe00dc.", "fee00ddc", "cccccccb"],
	"greyfell": ["f......d", "fe.ff.dd", "feeeeddc", "e0eed0dc", ".eeeddc.", "...dc..."],
}
PAGE = {"glassmere": LAKE, "redthorn": CRIMSON, "ironbarrow": UMBER, "greyfell": SURCOAT}
PAPER = ramp("3b3224", "6a5b41", "94825f", "b8a67e", "d8c9a2", "ece1c2", "faf4e2")


def stamp(grid, patch, x0, y0):
	g = [list(r) for r in kit.rows(grid)]
	for j, line in enumerate(patch):
		for i, ch in enumerate(line):
			if ch != ".":
				g[y0 + j][x0 + i] = ch
	return ["".join(r) for r in g]


def manual(lodge):
	# (the sign's glass is drawn in the page's light steps)
	return draw(stamp(MANUAL, SIGN[lodge], 3, 5), PAGE[lodge], "gold", PAPER)


# ---- the medallions: a cord, a silver disc, the lodge's sign raised on it ----------------------------------------------------------
MEDALLION = [
	"................",
	"..H..........H..",
	"...J........I...",
	"....J......I....",
	".....J....I.....",
	"......0440......",
	".....005500.....",
	"....05666540....",
	"...0564444330...",
	"..056444444320..",
	"..054444444320..",
	"..054444444320..",
	"..044444443210..",
	"...0433333210...",
	"....00222100....",
	"......0000......",
]
BADGE = {
	"glassmere": ["..nm..", ".nmlk.", "nmllkj", "mllkji", ".lkji.", "..ih.."],
	"redthorn": ["n.nm.k", ".nm.k.", "..mk..", ".mlkj.", "l.kj.i", ".k..i."],
	"ironbarrow": ["......", "..nm..", ".nmlk.", "nmhhkj", "mlhhji", "hhhhhh"],
	"greyfell": ["n....k", "nm..lk", "nmmlkj", "mhllhj", ".mlkj.", "..hh.."],
}
ENAMEL = {"glassmere": GLASS, "redthorn": CRIMSON, "ironbarrow": UMBER, "greyfell": ramp("1a1d1f", "33383a", "525a5c", "76807f", "9ba5a2", "c0c8c4", "eef2ef")}


def medallion(lodge):
	return draw(stamp(MEDALLION, BADGE[lodge], 5, 8), "silver", "gold", ENAMEL[lodge], "gold", "hide")


# the worn medallion's face, four by four without its corners (the enamel's letters on silver)
WORN_BADGE = {
	"glassmere": [".56.", "5ml4", "4lk3", ".32."],
	"redthorn": [".56.", "m54k", "4lk3", ".j2."],
	"ironbarrow": [".56.", "5ml4", "lhhj", ".22."],
	"greyfell": [".56.", "k54j", "4ih3", ".j2."],
}


def worn_medallion(lodge):
	"""The medallion worn at the neck: two cords and a swinging disc over whatever is on the chest, as a worn look read by Jaymo's
	Powers' WornLooks (worn_looks.json; tools/gen_worn_looks.py writes that file from its own table, so this is merged in after it)."""
	img = Image.new("RGBA", (32, 16), (0, 0, 0, 0))
	ramps = ("silver", "gold", ENAMEL[lodge], "gold", "hide")
	boxes = []

	def box(uv, frm, size, paint):
		w, h, d = (int(-(-v // 1)) for v in size)
		for face, (fx, fy, fw, fh) in kit.faces(uv[0], uv[1], w, h, d).items():
			for y in range(fh):
				for x in range(fw):
					img.putpixel((fx + x, fy + y), kit.ink(paint(face, x, y), ramps))
		return dict(uv=list(uv), frm=list(frm), size=list(size), inflate=0.0, fit=False)

	def side(front):
		return lambda face, x, y: front[y][x] if face == "front" else {"top": "5", "bottom": "1", "back": "2"}.get(face, "3")

	badge = WORN_BADGE[lodge]
	cord = box((0, 0), (-0.5, 0, -0.25), (1, 5.6, 0.5), lambda face, x, y: "K" if y % 2 else "J")
	disc = [box((8, 0), (-0.5, -0.4, -0.5), (1, 1, 1), side(["4"])), box((14, 0), (-1, 0.6, -0.5), (2, 1, 1), side([badge[0][1:3]])),
		box((8, 4), (-2, 1.6, -0.5), (4, 2, 1), side(badge[1:3])), box((20, 0), (-1, 3.6, -0.5), (2, 1, 1), side([badge[3][1:3]]))]

	def part(pivot, rot, boxes, children=(), swing=None, armour=None):
		return dict(bone="body", pivot=pivot, rot=rot, boxes=boxes, swing=swing, sides="right", armour=armour, children=list(children))
	hang = part([0, 4.8, -2.5], [0, 0, 0], disc, swing=dict(axis="x", amp=0.16, phase=0.0, kind="stride"))
	look = dict(texture=f"jaymospowers:textures/entity/worn/jaymoskingdoms/{lodge}_medallion.png", width=32, height=16, hide_cape=False,
		parts=[part([0, 0, 0], [0, 0, 0], [], armour="chest", children=[part([-2.8, 0, -2.25], [0, 0, -0.5], [cord]),
			part([2.8, 0, -2.25], [0, 0, 0.5], [dict(cord)]), hang])])
	kit.save(img, kit.POWERS, "textures", "entity", "worn", "jaymoskingdoms", lodge + "_medallion.png")
	return look, img


def worn_medallions():
	path = os.path.join(kit.POWERS, "worn_looks.json")
	with open(path, encoding="utf-8") as f:
		looks = json.load(f)
	for lodge in LODGES:
		looks[f"{kit.NS}:{lodge}_medallion"], _ = worn_medallion(lodge)
	kit.dump(path, looks, indent=1)


# ---- the glyph stones: a water-worn pebble with the sign cut in it, lit; the deep one cut square and set with a second line -----------
STONE_GRID = [
	"................",
	"................",
	"................",
	".....00000......",
	"...00455430.....",
	"..0455444330....",
	"..04544443320...",
	".054444444320...",
	".0544444443320..",
	".0444444443320..",
	".0444444433210..",
	"..04443333210...",
	"...004322110....",
	".....00000......",
	"................",
	"................",
]
DEEP_GRID = [
	"................",
	"....00000000....",
	"...0566555430...",
	"..056444444320..",
	".05644444444320.",
	".05444444444320.",
	".05444444444320.",
	".05444444444320.",
	".05444444444320.",
	".04444444444320.",
	".04444444443210.",
	"..043333333210..",
	"...0322222210...",
	"....00000000....",
	"................",
	"................",
]
GLYPH = {
	"shove": ["...d...", "..fe...", ".ffedd.", "ggfeeed", ".ffedd.", "..fe...", "...d..."],
	"flame": ["...f...", "..ff...", "..fgf..", ".fgge..", ".fggfe.", ".egfed.", "..edd.."],
	"ward": ["fffffff", "f.....e", "f.ggf.e", "f.gfe.e", ".f.e.e.", "..f.e..", "...d..."],
	"glyph": ["ffffffe", ".f...e.", ".fg.fe.", "..fge..", ".fg.fe.", ".f...e.", "eeeeeed"],
	"charm": [".ff.ee.", "fggfeee", "fgffeed", "ffffeed", ".ffeed.", "..fed..", "...d..."],
}
SIGN_LIGHT = {
	"shove": ramp("2f4052", "4c6780", "7393ae", "9fbed6", "c8e0f0", "e6f4fc", "ffffff"),
	"flame": ramp("4e1606", "8a2c0a", "c44d12", "ee7d22", "ffab3e", "ffd67a", "fff6cf"),
	"ward": ramp("493708", "7f6212", "b5901f", "e0bb3a", "f8dc6a", "fff0a8", "fffce6"),
	"glyph": ramp("163a10", "2a601c", "45892d", "69b246", "93d66c", "c0f09a", "efffdc"),
	"charm": ramp("16402f", "2a6b50", "469775", "6fc29c", "9ee3c2", "ccf7e2", "f7fffb"),
}
PEBBLE = ramp("1f2126", "383b42", "555962", "737883", "9298a2", "b2b7bf", "d4d8dd")
DEEP = ramp("12141b", "242833", "393f4e", "52596b", "6d7588", "8d95a6", "b7bdc9")


def glyph_stone(sign, deep):
	g = stamp(DEEP_GRID if deep else STONE_GRID, GLYPH[sign], 4 if deep else 3, 4 if deep else 5)
	if deep:
		# four studs of the sign's light at the corners
		for x, y in ((3, 3), (12, 3), (3, 11), (12, 11)):
			g[y] = g[y][:x] + "e" + g[y][x + 1:]
	return draw(g, DEEP if deep else PEBBLE, SIGN_LIGHT[sign])


def build():
	table, out = {}, {"icons": [], "worn": [], "small": []}
	for lodge, d in LODGES.items():
		for grade in GRADES:
			a, b, shape, ramps = look(lodge, grade)
			name = f"{lodge}_{grade}"
			kit.equipment(name, a, b)
			shape.write(name)
			tex = shape.write_texture(name, *ramps)
			out["worn"].append((name, a.img, b.img, shape, tex))
			for piece, grid in zip(PIECES[lodge], d["icons"]):
				g = kit.rows(grid)
				for x, y, patch in PLUS.get(name, {}).get(piece, ()):
					g = stamp(g, patch, x, y)
				img = draw(g, *ramps)
				kit.item(f"{name}_{piece}", img)
				table[f"{name}_{piece}"] = (name, name)
				out["icons"].append((f"{grade} {piece}", img))
		out["small"].append((lodge + " manual", manual(lodge)))
		out["small"].append((lodge + " medallion", medallion(lodge)))
		kit.item(f"{lodge}_lodge_manual", manual(lodge))
		kit.item(f"{lodge}_medallion", medallion(lodge))
	for sign in GLYPH:
		for deep in (False, True):
			img = glyph_stone(sign, deep)
			kit.item(("deep_" if deep else "") + "glyph_stone_" + sign, img)
			out["small"].append((("deep " if deep else "") + sign, img))
	worn_medallions()
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the hunter lodges")

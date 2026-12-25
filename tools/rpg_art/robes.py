"""The Sorcerer's element robes (RPG classes E22): nine sets of hood, robe, trousers and shoes, one for each element with a staff.

They are cut alike, a deep hood, a robe crossed over and belted, wide sleeves and long skirts, and each is told apart by its cloth, its
trim, the hem of its shoulder cape and what it carries: water a breaking wave and a pearl, earth moss and leaves, air a long scarf and a
feather, fire tongues of flame, ice icicles and fur, lightning pointed shoulders and rods, restoration a sun behind the head, death
bones and rags, blood a bat's collar.

    python3 -m tools.rpg_art.robes
"""
from __future__ import annotations

from . import kit, staves
from .kit import Raised, art, cloth, draw, ramp, sheets, solid

# ---- the pictures: 0-6 the cloth, a-g the trim, h-n what the element adds -----------------------------------------------------------------
HOOD = """
................
.......000......
......054300....
.....05443320...
....0544433320..
....0544433320..
...05feeedd320..
...05e0000c3220.
...04e0aaac2210.
...04d0aaab2210.
...04d0aaab2210.
..0544d0ab03320.
..05444dcb33210.
.04433322222110.
.00000000000000.
................
"""
ROBE = """
................
...000....000...
..05430..04320..
.0554e40044c320.
.05444e44dc3320.
.054344ed433210.
.04430443303210.
.0ed004433200dc.
.0dc00feedc00cb.
..00.0dcccb0.00.
.....044d320....
....0544d3320...
....0444d3320...
...05434c32210..
...0edededcdcb..
...00000000000..
"""
TROUSERS = """
................
................
...0000000000...
...0feeddddc0...
...0444433320...
...0544333220...
...0543003320...
...0540..0320...
...0540..0320...
...0430..0310...
...0430..0310...
...0ed0..0dc0...
...0dc0..0cb0...
...0000..0000...
................
................
"""
SHOES = """
................
................
................
................
................
...0000..0000...
...0ed0..0dc0...
...0430..0320...
...0440..0330...
..05430..04320..
.0ed430..04dcb0.
.0dc320..03cba0.
.000000..000000.
................
................
................
"""
# small things laid over the hood and the robe: (x, y, rows)
MARKS = {
	"water": ((8, 0, ["...hhh.", "..hmmlh", ".hmlkkh", "hmlkhh.", ".hhh..."]), (6, 7, [".hh.", "hmlh", "hlkh", ".hh."])),
	"earth": ((6, 0, ["hh..hhh", "hmhhmlh", ".hllkh.", "..hhh.."]), (2, 2, ["hmlh......hlkh", "h.hh......hh.h"])),
	"air": ((10, 0, ["...hhh", "..hmlh", ".hmlkh", ".hlkh.", "hlkh..", "hhh..."]), (4, 1, ["hmmlllkh", ".hkmlkh.", "...hmkh.", "...hlkh.", "....hh.."])),
	"fire": ((4, 0, ["...h.h...", ".h.hmhkh.", "hlhmnlklh", ".hmnnmmh."]), (6, 7, [".hh.", "hnmh", "hmlh", ".hh."])),
	"ice": ((4, 5, ["hnlhnlhnkh", ".hh.hh.hh."]), (1, 2, ["hlkhkh...hlhkhh", ".hkhh.....hkhh.", "..h........h..."])),
	"lightning": ((4, 0, ["hh.....hh", "hmh...hlh", ".hmh.hlh.", "..hmhlh..", "...hlh..."]), (1, 1, ["hh..........hh", "hmhh......hhkh", ".hmlh....hlkh."])),
	"restoration": ((2, 0, ["..h..h..h..", "h.hm.m.mh.h", ".hm.....mh."]), (6, 7, ["hmmh", "mnnl", "mnnl", "hllh"])),
	"death": ((3, 1, ["hh......hh", "hlh....hkh", ".hlhhhhkh.", "..hmmlkh..", "..h0lk0h..", "...hljh..."]), (4, 4, ["hlkh.hkjh", ".hlkhkjh.", "..hlkjh.."])),
	"blood": ((3, 0, ["hh......hh", "hmh....hkh", "hlkh..hkjh", ".hh....hh."]), (3, 0, ["hh......hh", "hkhh..hhjh", "hkkkhhkjjh", ".hkjh.hjh."])),
}
ELEMENTS = {
	"water": (ramp("0c1838", "162a5c", "223f84", "3158a8", "4877c6", "6e9cdd", "a6c8f0"), ramp("2c5a74", "4a86a0", "74afc4", "a0d0de", "c6e6ee", "e4f5f8", "ffffff"),
		ramp("3a4a68", "66799a", "94a6c0", "bccada", "dbe4ec", "f1f5f8", "ffffff")),
	"earth": (ramp("1f140c", "39261a", "543a27", "6f4f36", "8a6748", "a78360", "c8a683"), ramp("3c2c0e", "624a18", "8a6b26", "af8c3a", "cdab54", "e4c97c", "f7e7b4"),
		ramp("16260e", "2a4317", "426523", "5e8832", "7fab48", "a5cb69", "d2e9a0")),
	"air": (ramp("4d5b6b", "728397", "95a6b7", "b5c3d0", "d0dae3", "e6edf2", "ffffff"), ramp("17405e", "266285", "3d87ab", "60abcb", "8ecae2", "bfe4f2", "ecf9fd"),
		ramp("6a5a44", "8f7d61", "b3a283", "d0c2a5", "e5dbc4", "f4eee0", "ffffff")),
	"fire": (ramp("2a0808", "4b0f0c", "721a10", "9a2a16", "bd4120", "d96636", "f09a62"), ramp("4a2606", "7c440a", "b06a12", "da9420", "f4ba3a", "fdda6e", "fff5c0"),
		ramp("5a1306", "a03208", "d9560e", "f58220", "ffae3a", "ffd966", "fff6c4")),
	"ice": (ramp("1e3e58", "33607f", "4e86a6", "71a9c5", "98c8de", "c0e2ef", "eaf8fc"), ramp("6b7a8c", "94a4b3", "b7c4cf", "d3dce3", "e8eef2", "f6f9fb", "ffffff"),
		ramp("173a58", "2a6087", "4389b2", "69b3d6", "98d5ee", "c8eefa", "ffffff")),
	"lightning": (ramp("120f2c", "211c4c", "332c70", "483f94", "6358b4", "867dd0", "b7b0ea"), ramp("4c3408", "7e5a0e", "b48618", "dfb12c", "f6d24c", "ffea86", "fffbd0"),
		ramp("391a10", "7a3a22", "b4643a", "d98a52", "f0ae74", "fbcfa0", "fff0da")),
	"restoration": (ramp("6a5c44", "938369", "b8a98c", "d6caae", "ebe2ca", "f8f3e4", "ffffff"), ramp("4a2a08", "80500f", "b57b1c", "dda532", "f4c852", "fde48a", "fff8d2"),
		ramp("8a5a12", "c28a22", "e6ae38", "fbcf5c", "ffe588", "fff3bc", "ffffff")),
	"death": (ramp("08080b", "121216", "1e1d24", "2c2a35", "3d3a48", "545062", "777286"), ramp("1a0d28", "301848", "4b276c", "693b93", "8a57b6", "ae80d3", "d8b8ee"), "bone"),
	"blood": (ramp("1c0406", "35070b", "530b11", "751219", "992025", "bd3a38", "e07163"), ramp("0a080a", "171316", "272025", "3a3037", "52444d", "705f69", "99878f"),
		ramp("0f080c", "231319", "3d1e27", "5a2a35", "7c3a45", "a3545b", "cc7f80")),
}
PIECES = {"hood": HOOD, "robe": ROBE, "trousers": TROUSERS, "shoes": SHOES}

# ---- the worn layers ------------------------------------------------------------------------------------------------------------------------
# the trim's pattern on each element's hems, four texels round
HEMS = {
	"water": ("eccd", "dede"), "earth": ("cdcb", "dccd"), "air": ("eeee", "cdcd"), "fire": ("dfde", "cdcd"), "ice": ("fefe", "edee"),
	"lightning": ("dbfb", "fbdb"), "restoration": ("ffff", "dcdc"), "death": ("cbcb", "babc"), "blood": ("cccc", "bdbd"),
}
WORN = dict(
	head="""
44443333|44555433|34443433
44333332|4eeeeed3|33433332
4333332e|e......d|33333222
4433322e|e......d|33233232
4333322d|d......d|33232232
4433222d|d......c|32232222
43332222|dd....cc|32222222
33222211|2cccccc2|22222211
""",
	top=["34444433"] * 2 + ["45444333"] * 5 + ["44555433"],
	body="""
4443|4e4334d4|34443433
4433|44e43d43|33443332
4432|443ed433|33433332
4332|4443d332|33432332
4332|3444d332|33332332
4432|3444d332|33432322
3332|3344c322|33332322
feed|fgedeedc|feddeddc
bcba|cbbabbba|bbcabbaa
4332|4334d322|33432322
3322|4333d232|33332322
2221|22222111|22222211
""",
	arm="""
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
""",
	feet="""
....|....|....
....|....|....
eeed|eeed|dddc
4433|4433|3332
4332|4332|3322
dcba|dcba|cbaa
""",
	leg="""
4443|4443|3443
4433|4433|3443
4432|4432|3342
4332|4332|3332
4432|4432|3332
4332|4332|3332
4332|4322|3322
4332|4322|3322
3322|3322|3222
eddc|eddc|dccb
3322|3322|2222
2211|2211|1111
""",
	waist="""
4433|44433332|33333332
feed|feeddddc|eeddeddc
bcba|cbbabbba|bbcabbaa
3322|33333322|33332222
""", shoulders="4", sole="1")
# on the back of the robe, five rows of six
BACKS = {
	"water": ["..ee..", ".e..e.", ".e.ee.", "e....e", "eeeeee"], "earth": ["..ll..", ".lmkl.", "..kk..", ".kddk.", "..dd.."],
	"air": [".eee..", "....e.", "eeeee.", "......", ".eeee."], "fire": ["..m...", ".mm.m.", ".mnmm.", "mnnnm.", ".mnm.."],
	"ice": ["..e...", "e.e.e.", ".eee..", "e.e.e.", "..e..."], "lightning": ["...ee.", "..ee..", ".eeee.", "..ee..", ".ee..."],
	"restoration": ["e.e.e.", ".eee..", "eefee.", ".eee..", "e.e.e."], "death": [".lll..", "lmmml.", "l0m0l.", ".mlm..", ".l.l.."],
	"blood": ["m....m", "ml..lm", "mlmmlm", ".mllm.", "..mm.."],
}


def worn(element):
	w = {k: v for k, v in WORN.items()}
	body = [r.split("|") for r in kit.rows(w["body"])]
	for j, line in enumerate(BACKS[element]):
		row = list(body[1 + j][2])
		for i, ch in enumerate(line):
			if ch != ".":
				row[1 + i] = ch
		body[1 + j][2] = "".join(row)
	hem = HEMS[element]
	body[10] = [hem[0], hem[0] * 2, hem[0] * 2]
	w["body"] = ["|".join(r) for r in body]
	return sheets(w, ELEMENTS[element])


# ---- the raised pieces ----------------------------------------------------------------------------------------------------------------------

def hemmed(element, fold=4, mid=3, ragged=None):
	"""Hanging cloth that ends in the element's trim, two rows deep; `ragged` leaves gaps in the last row where its pattern is clear."""
	base, (upper, lower) = cloth(0, fold=fold, mid=mid), HEMS[element]

	def paint(face, x, y, w, h):
		if face in ("top", "bottom"):
			return base(face, x, y, w, h) if face == "top" else "."
		if ragged and y == h - 1:
			return lower[x % 4] if ragged[x % len(ragged)] != "." else "."
		if y >= h - (3 if ragged else 2):
			return (upper if y == h - (3 if ragged else 2) else lower)[x % 4]
		return base(face, x, y, w, h)
	return paint


# the last row of each shoulder cape: where it hangs a texel lower
RAGS = {"water": "xx..", "earth": "x.xx.", "air": ".x", "fire": "x..x.", "ice": "x.x", "lightning": "xx...", "restoration": "x", "death": "x.xx..x", "blood": "x...x"}


def common(s, element):
	coat = cloth(0, fold=4)
	# the hood: folds round the neck, a rolled brim, its point fallen behind
	s.box("chest", "body", (-5, -1.6, -3.2), (10, 3, 6), cloth(0, fold=5), grow=0.65)
	s.box("head", "head", (-3.5, -1.5, 0), (7, 5, 3), coat, pivot=(0, -6.8, 3.4), rot=(-18, 0, 0), grow=0.25)
	s.box("head", "head", (-2, -1, 0), (4, 3, 3), coat, pivot=(0, -6, 6), rot=(-44, 0, 0), grow=0.1)
	s.box("head", "head", (-4.5, -9.2, -5.7), (9, 1, 1), solid(1, mid=4), grow=0.25)
	# the shoulder cape, wide cuffs, long skirts
	s.box("chest", "right_arm", (-3.6, -2.7, -2.5), (5, 6, 5), hemmed(element, ragged=RAGS[element]), grow=0.75)
	s.box("chest", "right_arm", (-3.5, 5, -2.5), (5, 5, 5), hemmed(element), grow=0.4)
	s.box("chest", "right_leg", (-2.55, -0.6, -2.5), (5, 9, 5), hemmed(element, ragged=RAGS[element]), grow=0.45)
	# the belt's clasp
	s.box("chest", "body", (-1.5, 6.6, -4), (3, 3, 1), solid(1, mid=4, top=6), grow=0.1)


FIN = """
ff.......
eff......
deef.....
cdeef....
bcddeef..
abcccddee
"""


def tongue(s, slot, bone, at, size, rot, paint, pair=True):
	"""A piece that stands up from a point: its foot there, tilted."""
	w, h, d = size
	s.box(slot, bone, (-w / 2, -h, -d / 2), size, paint, pivot=at, rot=rot, pair=pair)


def water(s):
	pearl = solid(2, 6, 5, 3)
	# a fin along the hood, as a wave rises
	s.box("head", "head", (-0.5, -14.4, -3.4), (1, 6, 9), art(side=FIN, rest=lambda f, x, y, w, h: "e" if f == "back" or f == "front" and y == h - 1 or f == "top" and y < 2 else "."))
	# fins at its sides
	for i, (tall, a) in enumerate(((6, 18), (4, 42))):
		tongue(s, "head", "head", (-5, -2.5 - i, 1), (1, tall, 3), (-a, 0, -22), solid(1, 5, 3, 2), pair="x")
	s.box("chest", "body", (-2, 1.2, -4.2), (4, 4, 1), pearl, grow=-0.1)
	s.box("chest", "body", (-1, 2.2, -5), (2, 2, 1), solid(2, 6, 6, 4))


def earth(s):
	leaf, moss = solid(2, 6, 4, 2), solid(2, 5, 3, 1)
	s.box("head", "head", (-5, -9.8, -3), (10, 2, 5), staves.rock_moss, grow=0.15)
	for x, tall, a in ((-3, 4, -24), (-1.6, 3, 10)):
		tongue(s, "head", "head", (x, -9.4, -1), (1, tall, 1), (8, 0, a), solid(1, 4, 3, 1))
		tongue(s, "head", "head", (x, -11.6, -1), (3, 3, 1), (8, 0, a - 30), leaf)
	s.box("chest", "right_arm", (-3.6, -4.2, -2.2), (4, 2, 4), staves.rock_moss, grow=0.4)
	s.box("chest", "right_arm", (-5.2, -2.6, -1), (2, 3, 3), staves.rock_moss, grow=0.1)
	# a root for a belt, its ends hanging
	for x, tall in ((-1.8, 6), (0.8, 4)):
		s.box("chest", "body", (x, 9.2, -4), (1, tall, 1), solid(1, 4, 2, 1))
	s.box("chest", "body", (1.6, 9, -4.1), (2, 2, 1), moss)


def air(s):
	scarf, quill = cloth(1, mid=4, fold=3), solid(2, 6, 5, 3)
	s.box("chest", "body", (-4.5, -2, -3.4), (9, 3, 7), scarf, grow=0.8)
	# the scarf's two ends, streaming behind
	for x, tall, a, b in ((-2.4, 12, 34, 10), (1.6, 9, 50, -8)):
		s.box("chest", "body", (-1.5, 0, 0), (3, tall, 1), lambda f, x, y, w, h: "g" if y == h - 2 else "." if y == h - 1 and x % 2 else scarf(f, x, y, w, h), pivot=(x, 0.4, 4), rot=(a, 0, b))
	# feathers at the hood
	for a, tall, z in ((-16, 8, 0), (-34, 6, 1.5)):
		tongue(s, "head", "head", (5.3, -5.5, z), (1, tall, 2), (a, 0, 14), lambda f, x, y, w, h: "nmmlmmlk"[min(y, 7)], pair=False)
	s.box("head", "head", (4.9, -6.4, -1), (1, 2, 3), solid(1, 5, 4, 2), pair=False)


def fire(s):
	def burn(f, x, y, w, h):
		return "nmlkji"[5 - min(5, y * 6 // h)] if f not in ("top", "bottom") else "j" if f == "top" else "m"
	for x, z, tall, a, b in ((0, -2.5, 6, 6, 0), (0, 1.5, 5, -18, 0)):
		tongue(s, "head", "head", (x, -8.6, z), (3, tall, 2), (a, 0, b), burn)
	for z, tall, a in ((-2, 4, 6), (1.5, 3, -18)):
		tongue(s, "head", "head", (-2.8, -8.6, z), (2, tall, 2), (a, 0, -16), burn, pair="x")
	for z, tall, a in ((-1.6, 4, 12), (0.4, 6, 0), (2.2, 4, -14)):
		tongue(s, "chest", "right_arm", (-3, -2.6, z), (2, tall, 1), (a, 0, -28), burn)
	s.box("chest", "body", (-1.5, 1.4, -4.2), (3, 3, 1), solid(1, 5, 4, 2))
	s.box("chest", "body", (-0.5, 2.4, -4.8), (1, 1, 1), solid(2, 6, 6, 5))


def ice(s):
	shard = staves.crystal(2, 4)
	s.box("chest", "body", (-5, -2, -3.4), (10, 3, 7), kit.fur(1, 5), grow=0.75)
	s.box("head", "head", (-5, -9.4, -5.6), (10, 2, 2), kit.fur(1, 5), grow=0.2)
	for x, tall in ((0, 6), (-2.6, 4)):
		tongue(s, "head", "head", (x, -8.8, -4.4), (2, tall, 2), (6, 0, x * 5), shard, pair="x" if x else False)
	for x, z, tall, b in ((-3.2, -1.2, 5, -34), (-1.8, 1, 7, -16), (-3, 2, 4, -40)):
		tongue(s, "chest", "right_arm", (x, -2.4, z), (2, tall, 2), (0, 0, b), shard)
	# icicles under the cuffs
	for x, tall in ((-3.4, 3), (-1.4, 2)):
		s.box("chest", "right_arm", (x, 9.6, -2.8), (1, tall, 1), shard)
	s.box("chest", "body", (-1, 1.6, -4.3), (2, 4, 1), shard)


def lightning(s):
	rod, gold = solid(2, 6, 4, 2), solid(1, 6, 4, 2)
	# shoulders that stand out in two points, a rod through each
	s.box("chest", "right_arm", (-6, 0, -3), (6, 2, 6), art(rest=lambda f, x, y, w, h: "e" if f in ("front", "back") and y == h - 1 or f == "top" and y in (0, h - 1) else solid(0, 5, 4, 2)(f, x, y, w, h)), pivot=(0.6, -3.4, 0), rot=(0, 0, 14))
	s.box("chest", "right_arm", (-4.4, 0, -2.4), (4, 2, 5), solid(0, 6, 5, 3), pivot=(0.6, -5, 0), rot=(0, 0, 14))
	tongue(s, "chest", "right_arm", (-3.6, -3.2, 0), (1, 6, 1), (0, 0, -20), rod)
	tongue(s, "chest", "right_arm", (-5.7, -8.6, 0), (2, 2, 2), (0, 0, -20), gold)
	# a bolt down the breast
	for x, y, w in ((0, 0.4, 3), (-1, 2, 3), (-2.4, 3.4, 4), (-1, 4.8, 2)):
		s.box("chest", "body", (x, y, -3.9), (w, 1, 1), solid(1, 6, 5, 4), grow=0.2)
	# a forked crest
	s.box("head", "head", (-1, -10, -5.8), (2, 4, 1), gold, grow=0.1)
	tongue(s, "head", "head", (-1, -9, -5.2), (1, 6, 1), (0, 0, -30), gold, pair="x")
	tongue(s, "head", "head", (-3.8, -13.6, -5.2), (1, 3, 1), (0, 0, 16), gold, pair="x")


def restoration(s):
	gold, sun = solid(1, 6, 4, 2), solid(2, 6, 5, 3)
	# the sun behind the head: a ring and its rays
	at = (0, -6, 6.4)
	for a in range(0, 360, 45):
		s.box("head", "head", (-3, -7.6, 0), (6, 1, 1), sun, pivot=at, rot=(0, 0, a), grow=0.06)
		s.box("head", "head", (-0.5, -10.6 if a % 90 == 0 else -9.4, 0), (1, 3 if a % 90 == 0 else 2, 1), gold, pivot=at, rot=(0, 0, a))
	# a long stole
	stole = art(rest=lambda f, x, y, w, h: "." if f in ("bottom",) else "f" if y in (1, h - 2) else "d" if x in (0, w - 1) else "4" if y % 4 == 3 else "5")
	s.box("chest", "body", (-3.4, -0.4, -3.8), (2, 14, 1), stole, pair="x")
	s.box("chest", "body", (-1.5, 1.4, -4), (3, 3, 1), sun)


def death(s):
	bone = solid(2, 6, 4, 2)
	# a beast's skull over the brow
	s.box("head", "head", (-2.5, -10.4, -6.6), (5, 3, 4), art(front=["lmmmk", "0lm0k", "klklj"], rest=solid(2, 5, 4, 2)), grow=0.15)
	s.box("head", "head", (-1.5, -7.8, -6.8), (3, 2, 2), art(front=["l0k", "kjk"], rest=solid(2, 5, 3, 2)))
	tongue(s, "head", "head", (-2.6, -9.6, -5), (1, 5, 1), (-24, 0, -40), bone, pair="x")
	tongue(s, "head", "head", (-5.6, -13, -3), (1, 3, 1), (-40, 0, 10), bone, pair="x")
	# ribs clasped over the breast
	s.box("chest", "body", (-0.5, 0.6, -4), (1, 6, 1), bone, grow=0.1)
	for y in (1, 3, 5):
		s.box("chest", "body", (-4, y, -3.9), (3, 1, 1), bone, pair="x")
	# a ragged cape
	rag = cloth(0, mid=2, fold=3)
	s.box("chest", "body", (-5, 0, 0), (10, 16, 1), lambda f, x, y, w, h: "." if f in ("front", "back") and y > h - 1 - (0, 3, 1, 4, 2, 0, 3, 1, 5, 2)[x % 10] else "c" if y == h - 7 and x % 3 == 1 else rag(f, x, y, w, h), pivot=(0, 0.2, 3.6), rot=(7, 0, 0))
	s.box("chest", "right_arm", (-3.4, -4, -1), (3, 2, 3), bone, grow=0.3)


def blood(s):
	bone = solid(2, 5, 4, 2)

	def web(f, x, y, w, h):
		if f in ("top", "bottom"):
			return "k"
		if y > h - 1 - (0, 2, 3, 2, 0, 2, 3, 2)[x % 8]:
			return "."
		return "k" if x % 4 == 0 or y == 0 else "432"[min(2, y * 3 // h)]
	# a collar that stands up like wings behind the head
	for y0, z, a, b in ((0, 3.6, 20, 0),):
		s.box("chest", "body", (-4, -8, 0), (8, 8, 1), lambda f, x, y, w, h: "." if f in ("front", "back") and y < (0, 2, 3, 2, 2, 3, 2, 0)[x % 8] else "k" if x in (0, 4, 7) else "432"[min(2, (h - 1 - y) * 3 // h)], pivot=(0, 0.4, z), rot=(-a, 0, 0))
	s.box("chest", "body", (0, -8, -1), (1, 9, 6), lambda f, x, y, w, h: "." if f in ("right", "left") and y < ((5, 4, 2, 1, 0, 0) if f == "left" else (0, 0, 1, 2, 4, 5))[x % 6] else "k" if y <= 1 or x == 0 else "3" if f == "right" else "4", pivot=(-5.4, 0.4, -1.4), rot=(0, 0, -14), pair="x")
	# a cape cut like a wing
	s.box("chest", "body", (-4, 0, 0), (8, 16, 1), web, pivot=(0, 0.2, 3.7), rot=(7, 0, 0), grow=0.4)
	# the stone at the throat, in dark claws
	s.box("chest", "body", (-1.5, 1.2, -4.2), (3, 4, 1), bone)
	s.box("chest", "body", (-1, 2, -4.8), (2, 2, 1), solid(0, 6, 5, 4))
	tongue(s, "head", "head", (-3.4, -8.6, -3), (2, 4, 2), (-10, 0, -20), bone, pair="x")
	tongue(s, "head", "head", (-4.6, -12, -2.4), (1, 2, 1), (-10, 0, 8), bone, pair="x")
	tongue(s, "chest", "right_arm", (-3.6, -2.4, 0), (1, 4, 2), (0, 0, -40), bone)


OWN = {"water": water, "earth": earth, "air": air, "fire": fire, "ice": ice, "lightning": lightning, "restoration": restoration, "death": death, "blood": blood}


def raised(element):
	s = Raised(128, 128)
	common(s, element)
	OWN[element](s)
	return s


def picture(element, piece):
	grid = [list(r) for r in kit.rows(PIECES[piece], 16, 16)]
	if piece in ("hood", "robe"):
		x0, y0, mark = MARKS[element][0 if piece == "hood" else 1]
		for j, line in enumerate(mark):
			for i, ch in enumerate(line):
				if ch != "." and x0 + i < 16:
					grid[y0 + j][x0 + i] = ch
	return draw(["".join(r) for r in grid], *ELEMENTS[element])


def build():
	out, table = {"icons": [], "worn": [], "skills": []}, {}
	for element, ramps in ELEMENTS.items():
		name = element + "_weave"
		a, b = worn(element)
		kit.equipment(name, a, b)
		shape = raised(element)
		shape.write(name)
		out["worn"].append((name, a.img, b.img, shape, shape.write_texture(name, *ramps)))
		for piece in PIECES:
			img = picture(element, piece)
			kit.item(f"{name}_{piece}", img)
			table[f"{name}_{piece}"] = (name, name)
			out["icons"].append((f"{element} {piece}", img))
	kit.raised_table(table)
	return out


if __name__ == "__main__":
	build()
	print("drew the element robes")

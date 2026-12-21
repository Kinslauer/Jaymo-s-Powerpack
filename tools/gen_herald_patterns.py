"""Draws Kingdoms' herald banner patterns (Andy's pick m2: new banner patterns for sale) and writes their data.

Twelve old-heraldry devices of our own, in vanilla's banner and shield pattern layout (white on transparent, one
grey value, like our owl / horse-man / legion chevron):
    tower, lion, sun, key, ship, crown, chequer, shell, boar, star, oak, bridge
grouped three to a pattern item (the loom shows every pattern in the item's tag):
    court   - crown, key, chequer
    field   - lion, boar, oak
    town    - tower, bridge, ship
    pilgrim - sun, star, shell

Writes, under kingdoms/src/main/resources:
  assets/jaymoskingdoms/textures/entity/banner/<pattern>.png   64x64, front face (1,1)-(20,40), back mirrored at 22..41
  assets/jaymoskingdoms/textures/entity/shield/<pattern>.png   64x64, face (1,1)-(12,22)
  assets/jaymoskingdoms/textures/item/<group>_banner_pattern.png, models/item, items
  data/jaymoskingdoms/banner_pattern/<pattern>.json, tags/banner_pattern/pattern_item/<group>.json
  data/jaymoskingdoms/villager_trade/cartographer/4/sell_<group>_banner_pattern.json and the cartographer's level 4 tag
  assets/jaymoskingdoms/lang/parts/banner_patterns.json
and, with --preview <png>, a scaled sheet of every device to look at.

Devices sit inside a 12x18 box on the banner (x 5..16, y 12..29) and an 8x11 box on the shield, so a realm's
bordure or indented chief and base ({@code Outfits}) never touch them. The chequer covers the whole field.

Run from the repo root:

    python3 -I tools/gen_herald_patterns.py [--preview out.png]
"""
import json
import math
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
MCDATA = os.path.join(RES, "data", "minecraft")
NS = "jaymoskingdoms"

GREY = 235
# banner face and device box
BANNER_FACE = (1, 1, 20, 40)
BANNER_BOX = (5, 12, 12, 18)  # x, y, w, h
SHIELD_FACE = (1, 1, 12, 22)
SHIELD_BOX = (3, 6, 8, 11)

# ---- hand-drawn devices: (banner 12 wide, shield 8 wide); '#' is cloth ------------------------------------------------

TOWER = ("""
##..####..##
##..####..##
############
.##########.
.####..####.
.####..####.
.##########.
.##########.
.##########.
.##########.
.####..####.
.####..####.
.##########.
.####..####.
.###....###.
.###....###.
####....####
####....####
""", """
#.#..#.#
########
.######.
.##..##.
.######.
.######.
.##..##.
.######.
.##..##.
##....##
##....##
""")

LION = ("""
...###......
..#####.....
.##.###.....
######......
.#####...#..
#.####..#.#.
##.####...#.
...#####..#.
..########..
#.#######...
.#.######...
....######..
....##..###.
...##....##.
..##.....##.
.##.......#.
##........##
""", """
..##....
.####...
##.#....
.####.#.
#.###..#
.#####.#
..#####.
...####.
..##.##.
.##...#.
##....##
""")

KEY = ("""
...######...
..##....##..
..#..##..#..
..##....##..
...######...
.....##.....
.....##.....
.....##.....
.....##.....
.....##.....
.....##.....
.....#####..
.....##.##..
.....#####..
.....##.....
.....####...
.....####...
""", """
..####..
.#....#.
.#....#.
..####..
...##...
...##...
...##...
...####.
...##.#.
...####.
...##...
""")

SHIP = ("""
.....####...
.....##.....
.##########.
.##########.
.##########.
.##########.
..########..
.....##.....
.....##.....
##...##...##
############
.##########.
..########..
............
.##..##..##.
#..##..##..#
""", """
...####.
...##...
.######.
.######.
..####..
...##...
#..##..#
########
.######.
........
##..##..
""")

CROWN = ("""
#....##....#
#...####...#
##...##...##
###.####.###
############
############
#.##.##.##.#
############
############
""", """
#..##..#
#..##..#
##.##.##
########
#.#..#.#
########
""")

BOAR = ("""
.....#.#.#..
...#######..
..#########.
.###########
#.##########
###########.
##########..
#.########..
..##.#..##..
..##.##.##..
.###.##.###.
""", """
...#.#..
..######
.#######
#.######
#######.
.######.
.#.#..#.
""")

OAK = ("""
...##..##...
..########..
.##########.
############
.##########.
############
############
.##########.
..###..###..
.....##.....
.....##.....
....####....
...##..##...
..##....##..
""", """
.##..##.
########
########
.######.
########
.##..##.
...##...
...##...
..####..
.##..##.
""")

SUN_SHIELD = """
#..##..#
.#....#.
..####..
#.####.#
#.####.#
..####..
.#....#.
#..##..#
"""

STAR_SHIELD = """
...##...
...##...
..####..
########
.######.
..####..
.##..##.
##....##
"""

BRIDGE = ("""
##.##..##.##
############
############
##..####..##
#....##....#
#....##....#
#....##....#
#....##....#
............
.##..##..##.
#..##..##..#
""", """
#.#..#.#
########
##.##.##
#..##..#
#..##..#
........
##..##..
..##..##
""")


def parse(text):
	rows = [r for r in text.strip("\n").split("\n")]
	w = max(len(r) for r in rows)
	return [[c == "#" for c in r.ljust(w, ".")] for r in rows]


# ---- drawn by rule ---------------------------------------------------------------------------------------------------

def grid(w, h, inside):
	"""A w x h mask of the pixels whose centres {@code inside(x, y)} holds for (x, y in pixel-centre units)."""
	return [[inside(x + 0.5, y + 0.5) for x in range(w)] for y in range(h)]


def sun(n):
	c = n / 2.0
	disc = n * 0.27
	gap = disc + max(1.0, n / 12.0)

	def inside(x, y):
		dx, dy = x - c, y - c
		r = math.hypot(dx, dy)
		if r <= disc:
			return True
		if r < gap or r > c:
			return False
		a = math.degrees(math.atan2(dy, dx)) % 45.0
		# sixteen rays: the long eight straight, the short eight between
		near = min(a, 45.0 - a)
		if near <= 7.0:
			return True
		return abs(a - 22.5) <= 4.0 and r <= c * 0.8

	return grid(n, n, inside)


def star(n):
	c = n / 2.0
	outer, inner = c + 0.4, c * 0.44
	pts = []
	for i in range(10):
		ang = math.radians(-90 + i * 36)
		r = outer if i % 2 == 0 else inner
		pts.append((c + r * math.cos(ang), c + 0.6 + r * math.sin(ang)))

	def inside(x, y):
		hit = False
		j = len(pts) - 1
		for i in range(len(pts)):
			xi, yi = pts[i]
			xj, yj = pts[j]
			if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
				hit = not hit
			j = i
		return hit

	return grid(n, n, inside)


SHELL = ("""
...######...
.##########.
##.#.##.#.##
##.#.##.#.##
.##.#..#.##.
..##.##.##..
...######...
....####....
..########..
..###..###..
""", """
.######.
##.##.##
#.#..#.#
.#.##.#.
..####..
.######.
.##..##.
""")


DEVICES = {
	"tower": (parse(TOWER[0]), parse(TOWER[1])),
	"lion": (parse(LION[0]), parse(LION[1])),
	"sun": (sun(12), parse(SUN_SHIELD)),
	"key": (parse(KEY[0]), parse(KEY[1])),
	"ship": (parse(SHIP[0]), parse(SHIP[1])),
	"crown": (parse(CROWN[0]), parse(CROWN[1])),
	"shell": (parse(SHELL[0]), parse(SHELL[1])),
	"boar": (parse(BOAR[0]), parse(BOAR[1])),
	"star": (star(12), parse(STAR_SHIELD)),
	"oak": (parse(OAK[0]), parse(OAK[1])),
	"bridge": (parse(BRIDGE[0]), parse(BRIDGE[1])),
}

ORDER = ["tower", "lion", "sun", "key", "ship", "crown", "chequer", "shell", "boar", "star", "oak", "bridge"]
NAMES = {
	"tower": "Tower", "lion": "Lion", "sun": "Sun in Splendour", "key": "Key", "ship": "Cog", "crown": "Crown",
	"chequer": "Chequer", "shell": "Scallop", "boar": "Boar", "star": "Mullet", "oak": "Oak", "bridge": "Bridge",
}
GROUPS = {
	"court": ["crown", "key", "chequer"],
	"field": ["lion", "boar", "oak"],
	"town": ["tower", "bridge", "ship"],
	"pilgrim": ["sun", "star", "shell"],
}
GROUP_NAMES = {"court": "Court", "field": "Field", "town": "Town", "pilgrim": "Pilgrim"}
DYES = [("white", "White"), ("orange", "Orange"), ("magenta", "Magenta"), ("light_blue", "Light Blue"), ("yellow", "Yellow"),
	("lime", "Lime"), ("pink", "Pink"), ("gray", "Gray"), ("light_gray", "Light Gray"), ("cyan", "Cyan"), ("purple", "Purple"),
	("blue", "Blue"), ("brown", "Brown"), ("green", "Green"), ("red", "Red"), ("black", "Black")]

# ---- the item icons: our pattern paper, a glyph of the group in ink ----------------------------------------------------

PAPER, EDGE, INK = (222, 207, 170, 255), (178, 160, 120, 255), (112, 68, 49, 255)
GLYPHS = {
	"court": """
#..##..#
#..##..#
##.##.##
########
#.#..#.#
########
""",
	"field": """
.##..##.
########
########
.######.
..#..#..
...##...
...##...
..####..
""",
	"town": """
#.#..#.#
########
.######.
.##..##.
.######.
.######.
.##..##.
.##..##.
""",
	"pilgrim": """
..####..
.#.##.#.
#.#..#.#
#.#..#.#
.#.##.#.
..####..
.##..##.
""",
}

# a pattern's price (emeralds; a trade city or a realm's town asks it in its own coin) and how often it sells
PRICE, USES, XP = 8, 4, 15


def place(img, mask, box):
	x0, y0, bw, bh = box
	h, w = len(mask), len(mask[0])
	ox = x0 + (bw - w) // 2
	oy = y0 + (bh - h) // 2
	for y in range(h):
		for x in range(w):
			if mask[y][x]:
				img.putpixel((ox + x, oy + y), (GREY, 255))


def chequer(img, face, size):
	fx, fy, fw, fh = face[0], face[1], face[2], face[3]
	for y in range(fh):
		for x in range(fw):
			if (x // size + y // size) % 2 == 0:
				img.putpixel((fx + x, fy + y), (GREY, 255))


def mirror_back(img):
	"""The banner's back face (x 22..41) is the front (x 1..20) seen from behind."""
	for y in range(1, 41):
		for x in range(1, 21):
			img.putpixel((42 - x, y), img.getpixel((x, y)))


def banner_texture(name):
	img = Image.new("LA", (64, 64), (0, 0))
	if name == "chequer":
		chequer(img, BANNER_FACE, 4)
	else:
		place(img, DEVICES[name][0], BANNER_BOX)
	mirror_back(img)
	return img


def shield_texture(name):
	img = Image.new("LA", (64, 64), (0, 0))
	if name == "chequer":
		chequer(img, SHIELD_FACE, 3)
	else:
		place(img, DEVICES[name][1], SHIELD_BOX)
	return img


def icon(group):
	img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
	for y in range(2, 14):
		for x in range(2, 14):
			img.putpixel((x, y), EDGE if x == 13 or y == 13 else PAPER)
	glyph = parse(GLYPHS[group])
	h = len(glyph)
	oy = 3 + (8 - h) // 2 + 1
	for y in range(h):
		for x in range(8):
			if glyph[y][x]:
				img.putpixel((3 + x, oy + y), INK)
	return img


def write(path, obj):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(obj, f, indent=2, ensure_ascii=False)
		f.write("\n")


def save(img, path):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	img.save(path)


def merge_tag(path, entries):
	tag = {"replace": False, "values": []}
	if os.path.exists(path):
		with open(path, encoding="utf-8") as f:
			tag = json.load(f)
	ids = [v["id"] if isinstance(v, dict) else v for v in tag["values"]]
	for e in entries:
		if e["id"] not in ids:
			tag["values"].append(e)
	write(path, tag)


def preview(path):
	scale = 6
	cols = len(ORDER)
	sheet = Image.new("RGBA", (cols * 24 * scale, 66 * scale), (40, 60, 120, 255))
	for i, name in enumerate(ORDER):
		b = banner_texture(name).convert("RGBA").crop((1, 1, 21, 41))
		s = shield_texture(name).convert("RGBA").crop((1, 1, 13, 23))
		bg = Image.new("RGBA", (20, 40), (150, 30, 30, 255))
		bg.alpha_composite(b)
		sheet.paste(bg.resize((20 * scale, 40 * scale), Image.NEAREST), (i * 24 * scale, 0))
		sg = Image.new("RGBA", (12, 22), (30, 90, 40, 255))
		sg.alpha_composite(s)
		sheet.paste(sg.resize((12 * scale, 22 * scale), Image.NEAREST), (i * 24 * scale + 4 * scale, 42 * scale))
	icons = Image.new("RGBA", (len(GROUPS) * 20 * scale, 20 * scale), (90, 90, 90, 255))
	for i, group in enumerate(GROUPS):
		icons.paste(icon(group).resize((16 * scale, 16 * scale), Image.NEAREST), (i * 20 * scale, 2 * scale))
	out = Image.new("RGBA", (sheet.width, sheet.height + icons.height), (0, 0, 0, 255))
	out.paste(sheet, (0, 0))
	out.paste(icons, (0, sheet.height))
	out.save(path)


def main():
	for name in ORDER:
		save(banner_texture(name), os.path.join(ASSETS, "textures", "entity", "banner", name + ".png"))
		save(shield_texture(name), os.path.join(ASSETS, "textures", "entity", "shield", name + ".png"))
		write(os.path.join(DATA, "banner_pattern", name + ".json"), {
			"asset_id": NS + ":" + name,
			"translation_key": "block." + NS + ".banner." + name,
		})
	lang = {}
	trades = []
	for group, names in GROUPS.items():
		item = group + "_banner_pattern"
		write(os.path.join(DATA, "tags", "banner_pattern", "pattern_item", group + ".json"), {"values": [NS + ":" + n for n in names]})
		save(icon(group), os.path.join(ASSETS, "textures", "item", item + ".png"))
		write(os.path.join(ASSETS, "models", "item", item + ".json"), {
			"parent": "minecraft:item/generated",
			"textures": {"layer0": NS + ":item/" + item},
		})
		write(os.path.join(ASSETS, "items", item + ".json"), {"model": {"type": "minecraft:model", "model": NS + ":item/" + item}})
		write(os.path.join(DATA, "villager_trade", "cartographer", "4", "sell_" + item + ".json"), {
			"gives": {"id": NS + ":" + item},
			"max_uses": USES,
			"reputation_discount": 0.05,
			"wants": {"count": PRICE, "id": "minecraft:emerald"},
			"xp": XP,
		})
		trades.append({"id": NS + ":cartographer/4/sell_" + item, "required": False})
		lang["item." + NS + "." + item] = GROUP_NAMES[group] + " Banner Pattern"
		lang["item." + NS + "." + item + ".desc"] = ", ".join(NAMES[n] for n in names)
		for n in names:
			for dye, dye_name in DYES:
				lang["block." + NS + ".banner." + n + "." + dye] = dye_name + " " + NAMES[n]
	merge_tag(os.path.join(MCDATA, "tags", "villager_trade", "cartographer", "level_4.json"), trades)
	write(os.path.join(ASSETS, "lang", "parts", "banner_patterns.json"), lang)
	if "--preview" in sys.argv:
		preview(sys.argv[sys.argv.index("--preview") + 1])
	print("Wrote", len(ORDER), "banner patterns on", len(GROUPS), "pattern items.")


if __name__ == "__main__":
	main()

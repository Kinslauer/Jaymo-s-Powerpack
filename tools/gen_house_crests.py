"""Draws the crests of Mohknee's houses (Andy's Mohknee pick mo-crest: "Every house its own crest") and writes their data.

Twelve crests of our own drawing after the old family marks, one to a house under the two clans ({@code HouseCrests}), and the
marks of the two clans' own realms (sun, disc), which only go on clothes: their banners bear them already. Each is a grid of
'#': 12 wide for a banner and for cloth, 8 wide for a shield.

Writes, under kingdoms/src/main/resources:
  assets/jaymoskingdoms/textures/entity/banner/crest_<name>.png, shield/crest_<name>.png  (gen_herald_patterns.py's layout)
  assets/jaymoskingdoms/textures/entity/crest/<name>.png                                  (12x12, white, tinted when drawn)
  data/jaymoskingdoms/banner_pattern/crest_<name>.json, assets/jaymoskingdoms/lang/parts/house_crests.json
The order is HouseCrests.NAMES': only ever add to its end.

Run from the repo root:

    python3 tools/gen_house_crests.py
"""
import importlib.util
import os

from PIL import Image

spec = importlib.util.spec_from_file_location("herald", os.path.join(os.path.dirname(os.path.abspath(__file__)), "gen_herald_patterns.py"))
herald = importlib.util.module_from_spec(spec)
spec.loader.exec_module(herald)

COLOURS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"]

# name: (its title, the 12 wide grid, the 8 wide grid)
CRESTS = {
	"blossom": ("Blossom Crest", """
....###.....
...#####....
.#########..
###########.
#####.#####.
.###...###..
.####.####..
.#########..
.####.####..
..##...##...
............
............
""", """
..###...
.#####..
###.###.
##...##.
.##.##..
.#####..
.##.##..
........
"""),
	"tomoe": ("Three Commas Crest", """
......##....
..#..#####..
.#..####.##.
.#..####..#.
##...##....#
##.#....#...
#####..###..
#####..####.
.####..####.
...#....###.
.......###..
....####....
""", """
....##..
...####.
#..##..#
#.......
###..##.
###..##.
.....##.
...###..
"""),
	"moon": ("Moon Crest", """
....####....
..####......
.####.......
.###........
####........
####........
####.......#
#####.....##
.#####...##.
.##########.
..########..
....####....
""", """
..###...
.##.....
##......
##......
##.....#
###...##
.######.
..####..
"""),
	"scales": ("Three Scales Crest", """
.....##.....
.....##.....
....####....
....####....
...######...
............
..##....##..
..##....##..
.####..####.
.####..####.
#####..#####
............
""", """
...##...
...##...
..####..
........
.#....#.
.##..##.
###..###
###..###
"""),
	"diamonds": ("Four Diamonds Crest", """
.....##.....
....####....
...######...
....####....
.##..##..##.
####....####
####....####
.##..##..##.
....####....
...######...
....####....
.....##.....
""", """
...##...
..####..
#..##..#
###..###
###..###
#..##..#
..####..
...##...
"""),
	"crane": ("Crane Crest", """
.....###....
.....#......
#....##....#
##...##...##
###..##..###
####.##.####
############
.##########.
..###..###..
...#....#...
..##....##..
............
""", """
...##...
...#....
#..##..#
##.##.##
########
.######.
..#..#..
........
"""),
	"wave": ("Wave Crest", """
....####....
..########..
.###....###.
.##..##..##.
##..####..##
##..#..#..##
##..##....##
###..#######
.###.......#
############
.####..####.
..########..
""", """
..####..
.##..##.
##.#..##
##.##.##
##....##
.#######
##.##.##
.######.
"""),
	"fan": ("Fan Crest", """
..########..
.##########.
############
##.#.##.#.##
.#.#.##.#.#.
..#.#..#.#..
..##.##.##..
...######...
....####....
.....##.....
.....##.....
............
""", """
.######.
########
#.#..#.#
.##..##.
..####..
...##...
...##...
........
"""),
	"maple": ("Maple Crest", """
.....##.....
....####....
.#..####..#.
.###.##.###.
..########..
############
.##########.
..########..
.####..####.
.##..##..##.
.....##.....
.....##.....
""", """
...##...
.#.##.#.
.######.
########
.######.
.##..##.
...##...
...##...
"""),
	"bamboo": ("Bamboo Crest", """
.....##.....
.....##.....
.##..##..##.
.###.##.###.
..###..###..
#...####...#
###..##..###
.####..####.
...######...
.##.####.##.
####.##.####
.....##.....
""", """
...##...
.#.##.#.
.##..##.
#..##..#
###..###
..####..
.#.##.#.
...##...
"""),
	"mountain": ("Mountain Crest", """
.....##.....
....####....
...######...
...#.##.#...
.....##.....
..#......#..
..##.##.##..
.##########.
.##########.
############
############
............
""", """
...##...
..####..
..#.##..
.#....#.
.##.###.
########
########
........
"""),
	"eyes": ("Four Eyes Crest", """
#####.#####.
#...#.#...#.
#.#.#.#.#.#.
#...#.#...#.
#####.#####.
............
#####.#####.
#...#.#...#.
#.#.#.#.#.#.
#...#.#...#.
#####.#####.
............
""", """
###.###.
#.#.#.#.
###.###.
........
###.###.
#.#.#.#.
###.###.
........
"""),
}
# the clans' own marks, on cloth only
CLANS = {
	"sun": """
.....##.....
..#..##..#..
.###....###.
..#.####.#..
...######...
##.######.##
##.######.##
...######...
..#.####.#..
.###....###.
..#..##..#..
.....##.....
""",
	"disc": """
.....##.....
...######...
..########..
.##########.
.##########.
############
############
.##########.
.##########.
..########..
...######...
.....##.....
""",
}


def grid(text):
	rows = [[c == "#" for c in r] for r in text.split()]
	assert all(len(r) == len(rows) for r in rows), text
	return rows


def trim(rows):
	"""Without the empty columns and rows at the edges, so it sits in the middle."""
	ys = [y for y, r in enumerate(rows) if any(r)]
	xs = [x for x in range(len(rows)) if any(r[x] for r in rows)]
	return [r[xs[0]:xs[-1] + 1] for r in rows[ys[0]:ys[-1] + 1]]


def cloth(name, rows):
	img = Image.new("RGBA", (12, 12), (0, 0, 0, 0))
	for y, r in enumerate(rows):
		for x, on in enumerate(r):
			if on:
				img.putpixel((x, y), (255, 255, 255, 255))
	herald.save(img, os.path.join(herald.ASSETS, "textures", "entity", "crest", name + ".png"))


def main():
	lang = {}
	for name, (title, banner, shield) in CRESTS.items():
		key = "crest_" + name
		big = Image.new("LA", (64, 64), (0, 0))
		herald.place(big, trim(grid(banner)), herald.BANNER_BOX)
		herald.mirror_back(big)
		herald.save(big, os.path.join(herald.ASSETS, "textures", "entity", "banner", key + ".png"))
		small = Image.new("LA", (64, 64), (0, 0))
		herald.place(small, trim(grid(shield)), herald.SHIELD_BOX)
		herald.save(small, os.path.join(herald.ASSETS, "textures", "entity", "shield", key + ".png"))
		cloth(name, grid(banner))
		herald.write(os.path.join(herald.DATA, "banner_pattern", key + ".json"),
			{"asset_id": "jaymoskingdoms:" + key, "translation_key": "block.jaymoskingdoms.banner." + key})
		for c in COLOURS:
			lang["block.jaymoskingdoms.banner.%s.%s" % (key, c)] = c.replace("_", " ").title() + " " + title
	for name, text in CLANS.items():
		cloth(name, grid(text))
	herald.write(os.path.join(herald.ASSETS, "lang", "parts", "house_crests.json"), lang)


if __name__ == "__main__":
	main()

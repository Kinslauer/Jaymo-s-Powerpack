"""The earth Sorcerer's golem (RPG classes E14) and the stone ring's block (E11).

The golem's body is the iron golem's shape in packed earth: clods and buried stones, roots down its limbs, moss where rain would lie, amber
light in its eyes and in the cracks of its breast. Over it go boulders for shoulders, fists and feet, a mossy hump, and a sapling on its head
(bbmodels/golem_gear_earth.json, worn through the town golems' gear layer).

    python3 -m tools.rpg_art.golem
"""
from __future__ import annotations

from PIL import Image

from . import kit, staves
from .kit import ramp, solid
from .rig import Rig

EARTH, MOSS = staves.ELEMENTS["earth"]
RAMPS = ("stone", EARTH, MOSS, ramp("5a2a06", "95480a", "d07812", "f7a52a", "ffcc58", "ffe69a", "fffbe0"))
S = staves.SETS

# the iron golem's boxes on its 128x128 skin: (u, v, w, h, d)
BOXES = {"head": (0, 0, 8, 10, 8), "nose": (24, 0, 2, 4, 2), "body": (0, 40, 18, 12, 11), "waist": (0, 70, 9, 5, 6), "right_arm": (60, 21, 4, 30, 6), "left_arm": (60, 58, 4, 30, 6),
	"right_leg": (37, 0, 6, 16, 5), "left_leg": (60, 0, 6, 16, 5)}
# stones set in the earth, each lit from the upper left
STONES = (["011.", "0541", "0431", ".00."], [".000..", "054430", "043320", "033210", ".000.."], ["00.", "053", "032"])


def earth(face, x, y, w, h, seed=0, hang=True):
	"""Packed earth in clods four texels wide, staggered like laid stones, a dark seam under each."""
	row, cx = (y + seed) // 4, (x + ((y + seed) // 4 % 2) * 2 + seed) % 5
	s = 3 + ((row * 3 + (x + row * 2 + seed) // 5) % 3 - 1)
	if (y + seed) % 4 == 3:
		s -= 1
	elif cx == 0:
		s -= 1
	elif (y + seed) % 4 == 0 and cx in (1, 2):
		s += 1
	if face == "bottom":
		s -= 2
	if face == "top" and hang or hang and y < (2, 1, 3, 2, 1, 1, 2)[(x + seed) % 7]:
		return S[2][(3, 4, 2, 4, 3)[(x * 2 + y * 3 + seed) % 5]]
	return S[1][max(1, min(5, s))]


EYES = ["........", ".cccccc.", ".aa..aa.", "aDFaaFDa", "aCDaaDCa", ".aa..aa."]
# the light in its breast, 18 across from the fourth row
CRACKS = [
	"..................",
	"......aa..........",
	".....aDDa....a....",
	"......aEDa..aDa...",
	"...aa..aEDaaDDa...",
	"..aDDaaDFGEDaa....",
	"...aaDDaEFDaDDa...",
	".....aaaDEa.aaa...",
	"........aDa.......",
	".........a........",
]


def skin():
	img = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
	for n, (part, (u, v, w, h, d)) in enumerate(BOXES.items()):
		for face, (fx, fy, fw, fh) in kit.faces(u, v, w, h, d).items():
			seed = n * 3 + {"front": 0, "right": 2, "left": 5, "back": 1, "top": 0, "bottom": 0}[face]
			grid = [[earth(face, x, y, fw, fh, seed, part in ("head", "body")) for x in range(fw)] for y in range(fh)]
			if face in ("front", "back", "left", "right") and part != "nose":
				# a buried stone or two on each side
				spots = {"head": [(1, 6, 0)] if face != "front" else [], "body": [(2, 7, 1), (11, 3, 0)] if face != "front" else [(0, 7, 0), (13, 8, 0)], "waist": [(1, 1, 2)]}.get(part)
				if spots is None:
					spots = [(0, 6, 0), (fw - 3, 13, 2), (0, 22, 0)] if "arm" in part else [(1, 3, 2), (fw - 4, 10, 0)]
				for x0, y0, k in spots:
					for j, line in enumerate(STONES[k]):
						for i, ch in enumerate(line):
							if ch != "." and 0 <= x0 + i < fw and y0 + j < fh:
								grid[y0 + j][x0 + i] = ch
				if "arm" in part or "leg" in part:
					# a root winding down the limb
					for y in range(2, fh - 2):
						x = fw // 2 + (0, 1, 1, 0, -1, -1)[(y // 2 + n) % 6]
						if 0 <= x < fw:
							grid[y][x] = "b"
							if x > 0 and y % 3:
								grid[y][x - 1] = "e"
			for top, at, part_face in ((EYES, 2, ("head", "front")), (CRACKS, 2, ("body", "front"))):
				if (part, face) == part_face:
					for j, line in enumerate(top):
						for i, ch in enumerate(line):
							if ch != ".":
								grid[at + j][i] = ch
			for y, line in enumerate(grid):
				for x, ch in enumerate(line):
					img.putpixel((fx + x, fy + y), kit.ink(ch, RAMPS))
	return img


def boulder(moss=True):
	"""A weathered stone: broad facets, a crack, moss over its top."""
	def paint(face, x, y, w, h):
		if moss and (face == "top" or face != "bottom" and y < (2, 3, 1, 2, 1, 1, 2, 3)[x % 8]):
			return S[2][(3, 4, 2, 5, 3)[(x * 2 + y * 3) % 5]]
		s = 4 - (x * 3 + y * 2) // (w + h + 1)
		if (x + 2 * y) % 13 == 0 and 1 < y < h - 1:
			s -= 1
		if face == "bottom" or y == h - 1:
			s -= 1
		if x == w - 1:
			s -= 1
		return S[0][max(1, min(5, s))]
	return paint


def gear():
	"""What it wears over its body, on the iron golem's own bones (each in that bone's space)."""
	r = Rig(128, 128)
	for b in ("helm.head", "chest.body", "shoulders.right_arm", "shoulders.left_arm", "legs.right_leg", "legs.left_leg"):
		r.bone(b)
	clod, stone, bare = staves.rock, boulder(), boulder(False)
	bark, leaf = solid(1, 5, 2, 1), solid(2, 6, 4, 2)
	# the head: a mossy crown, a heavy brow, a stone jaw, a sapling with two leaves
	r.box("helm.head", (-5, -13.5, -6), (10, 3, 9), staves.rock_moss, grow=0.1)
	r.box("helm.head", (-4.5, -10.6, -7), (9, 2, 2), bare)
	r.box("helm.head", (-4.5, -4.6, -6.6), (9, 3, 4), bare)
	r.box("helm.head", (0.6, -18, -1), (1, 5, 1), bark, pivot=(0, 0, 0), turn=(0, 0, 0))
	r.box("helm.head", (0, -2, -2), (5, 1, 4), leaf, pivot=(1.4, -17.4, -0.5), turn=(0, 14, -28))
	r.box("helm.head", (-4, -1, -1.5), (4, 1, 3), leaf, pivot=(0.8, -18, -0.5), turn=(0, -10, 24))
	# the body: a hump of turf behind, stones over the ribs, a belt of roots
	r.box("chest.body", (-8, -6, 1.5), (16, 11, 6), clod)
	r.box("chest.body", (-5, -8.4, 2.5), (10, 3, 5), staves.rock_moss)
	r.box("chest.body", (-10, -3, -7), (6, 6, 5), stone, turn=(0, 0, 0))
	r.box("chest.body", (4, -3, -7), (6, 5, 5), stone)
	r.box("chest.body", (-6, 9.4, -4.2), (12, 2, 8), bark, grow=0.2)
	for x, tall in ((-4, 5), (-0.6, 3), (3, 6)):
		r.box("chest.body", (x, 11, -4.6), (1, tall, 1), bark)
	# shoulders like boulders, fists of stone
	r.box("shoulders.right_arm", (-15.4, -6, -4.5), (8, 8, 9), stone, pair=True)
	r.box("shoulders.right_arm", (-14, 6, -4), (6, 4, 8), clod, pair=True)
	r.box("shoulders.right_arm", (-14.4, 19, -4.4), (7, 9, 9), bare, pair=True)
	r.box("shoulders.right_arm", (-9.6, 22, -5.4), (3, 5, 4), bare, pair=True)
	# feet
	r.box("legs.right_leg", (-4.6, 6.4, -4.6), (8, 7, 8), stone, pair=False)
	r.box("legs.left_leg", (-4.4, 6.4, -4.6), (8, 7, 8), stone)
	r.box("legs.right_leg", (-4, -2, -3.6), (7, 4, 6), clod)
	r.box("legs.left_leg", (-3.8, -2, -3.6), (7, 4, 6), clod)
	return r


def ring_block():
	"""Four courses of rough stones bedded in earth, tiling every way."""
	img = Image.new("RGBA", (16, 16))
	for y in range(16):
		for x in range(16):
			img.putpixel((x, y), kit.ink("dcbc"[(x + 3 * (y // 2)) % 4], RAMPS))
	stones = [(0, 0, 7, 5), (8, 1, 7, 4), (3, 6, 6, 5), (10, 6, 5, 4), (0, 12, 5, 4), (6, 12, 8, 4), (15, 7, 3, 4)]
	for x0, y0, w, h in stones:
		for j in range(h):
			for i in range(w):
				corner = (i in (0, w - 1)) and (j in (0, h - 1))
				if corner:
					continue
				edge = i in (0, w - 1) or j in (0, h - 1)
				s = 1 if edge and (i == w - 1 or j == h - 1) else 5 if j == 0 or i == 0 else 4 - (i + j) // 4
				img.putpixel(((x0 + i) % 16, (y0 + j) % 16), kit.ink(S[0][max(1, s)], RAMPS))
	return img


def build(write=True):
	body, r, ring = skin(), gear(), ring_block()
	if write:
		kit.save(body, kit.KINGDOMS, "textures", "entity", "earth_golem.png")
		kit.save(ring, kit.KINGDOMS, "textures", "block", "stone_ring.png")
		r.write("golem_gear_earth", *RAMPS)
	return body, r, ring


if __name__ == "__main__":
	build()
	print("drew the earth golem and the stone ring")

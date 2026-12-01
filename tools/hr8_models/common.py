"""Shared pieces for the Hunter's Road 8 models: ramps from tools/vanilla_style/vstyle.py (MAT) and the repo's own hide
palette, a pixel-sprite painter that outlines and shades by fixed rules (no noise, no gradients, lit from the top left),
a worn-armour sheet painter on vanilla's 64x32 humanoid UVs, and output paths."""
from __future__ import annotations

import json
import math
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, "tools", "vanilla_style"))
from vstyle import MAT, hx  # noqa: E402

POWERS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
KINGDOMS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
PREVIEW_DIR = os.path.join(ROOT, "docs", "previews", "hunters-road-8-models")
ART_DIR = os.path.join(ROOT, "art", "hunters-road-8")
MANIFEST: list[dict] = []


def H(*cs):
	return [hx(c) for c in cs]


def mix(a, b, t=0.5):
	return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


# ---------------------------------------------------------------- ramps (index 0 darkest .. 6 lightest)
IRON = list(MAT["iron"])
STONE = list(MAT["stone"])
WOOD = list(MAT["wood"])
GOLD = list(MAT["gold"])
COPPER = list(MAT["copper"])
DIAMOND = list(MAT["diamond"])
NETHERITE = list(MAT["netherite"])
STEEL = [IRON[1], IRON[2], IRON[3], IRON[3], IRON[4], IRON[5], IRON[6]]
DARK_STEEL = list(NETHERITE)
# the repo's own hide palette (tools/vanilla_style/hide_sets.py)
LEATHER = H("2a1814", "382321", "52322a", "664133", "79503d", "946247", "ab7657")
LEATHER_DK = H("2c1812", "33201a", "40271d", "482c21", "553428", "633d2f", "784b39")
HAFT = H("201810", "382814", "54401c", "745a28", "90743a", "ae9250", "ccb070")
BONE = H("3b3226", "5c5040", "8a7c64", "b3a68a", "cfc4a8", "e6dcc4", "f4ecd8")
CLOTH_DK = H("14121a", "22202c", "34303f", "4a4558", "625c72", "7d768e", "9a93ab")
CLOTH_GREY = H("1c1c20", "2e2e34", "47474f", "62626c", "7c7c88", "979aa6", "b4b6c2")
RED = H("2a0a0c", "4a1218", "6e1c22", "922a2e", "b53a3a", "d25a52", "ec8a7c")
BLUE = H("0b1424", "142440", "1f3a68", "2d5490", "4373b8", "6a9ad8", "a0c4ee")
GREEN = H("0c1a10", "16301c", "244a2c", "35683c", "4c8a52", "72ae70", "a4d4a0")
AMBER = H("3a2208", "5e380a", "8a5410", "b87a1a", "dca02c", "f2c850", "fde89a")
OIL = H("1a1008", "2e1c0c", "4a2e10", "6a4414", "8c5e1c", "c28a2c", "f0c860")
VENOM = H("0c2010", "163a1c", "245a28", "36803a", "52a850", "86d070", "c4f0a0")
SILVER = H("30343c", "50565f", "7a828e", "a2aab6", "c4ccd6", "e0e6ee", "f8fbff")
SILVER_STEEL = H("2a3038", "424c58", "62707e", "8496a8", "a6bccc", "c8dae6", "eef6fb")
FROST = H("0e2a38", "164860", "1e6c8c", "2e92b4", "58b8d4", "96d8ea", "d6f4fb")
FIRE = H("3a0c04", "661a08", "98300c", "c8501a", "ec7a2a", "faa63c", "fed882")
BRASS = H("3a2808", "5a400e", "80601a", "a6822a", "ccaa40", "e8cc64", "fae9a4")
SNOW = H("3a4656", "56687c", "7a90a8", "a4bad0", "c8d8e6", "e6f0f8", "ffffff")
ROYAL = H("100c2c", "1c1648", "2e2470", "443698", "5e50bc", "8678d8", "b8aef0")
GLASS = H("0e2a28", "164a46", "226e68", "34968c", "5cc0b0", "96e0cc", "d4faee")
BOLT_WOOD = H("2c2010", "463414", "644a1c", "86642a", "a4823c", "c4a458", "e0c880")
FEATHER = H("4a4a4a", "6e6e6e", "9a9a9a", "c4c4c4", "e0e0e0", "f2f2f2", "ffffff")

ALL = dict(iron=IRON, stone=STONE, wood=WOOD, gold=GOLD, copper=COPPER, diamond=DIAMOND, netherite=NETHERITE, steel=STEEL,
	dsteel=DARK_STEEL, leather=LEATHER, leatherdk=LEATHER_DK, haft=HAFT, bone=BONE, cloth=CLOTH_DK, grey=CLOTH_GREY, red=RED,
	blue=BLUE, green=GREEN, amber=AMBER, oil=OIL, venom=VENOM, silver=SILVER, ssteel=SILVER_STEEL, frost=FROST, fire=FIRE,
	brass=BRASS, snow=SNOW, royal=ROYAL, glass=GLASS, bwood=BOLT_WOOD, feather=FEATHER)


class Spr:
	"""A pixel sprite built from filled shapes on named slots (a slot is one ramp). Shapes are drawn in order, later ones
	over earlier; at render each pixel is shaded by its slot's neighbours: dark outline on the lower right edge, lit
	outline on the upper left, a glint just inside the lit edge. `put` fixes a pixel's step by hand."""

	def __init__(self, n=16):
		self.n = n
		self.slot: dict[tuple[int, int], str] = {}
		self.fixed: dict[tuple[int, int], tuple[str, int]] = {}
		self.flat: set[str] = set()

	def inside(self, x, y):
		return 0 <= x < self.n and 0 <= y < self.n

	def px(self, slot, pts):
		for x, y in pts:
			if self.inside(x, y):
				self.slot[(x, y)] = slot
				self.fixed.pop((x, y), None)
		return self

	def rect(self, slot, x0, y0, x1, y1):
		return self.px(slot, [(x, y) for y in range(y0, y1 + 1) for x in range(x0, x1 + 1)])

	def line(self, slot, x0, y0, x1, y1, w=1.0):
		"""A stroke w pixels wide (pixel centres within w/2 of the segment)."""
		pts = []
		dx, dy = x1 - x0, y1 - y0
		L2 = dx * dx + dy * dy or 1
		for y in range(int(min(y0, y1) - w - 1), int(max(y0, y1) + w + 2)):
			for x in range(int(min(x0, x1) - w - 1), int(max(x0, x1) + w + 2)):
				t = max(0.0, min(1.0, ((x + 0.5 - x0) * dx + (y + 0.5 - y0) * dy) / L2))
				if math.hypot(x + 0.5 - (x0 + t * dx), y + 0.5 - (y0 + t * dy)) <= w / 2:
					pts.append((x, y))
		return self.px(slot, pts)

	def poly(self, slot, verts):
		pts = []
		xs = [v[0] for v in verts]
		ys = [v[1] for v in verts]
		for y in range(int(min(ys)), int(max(ys)) + 1):
			for x in range(int(min(xs)), int(max(xs)) + 1):
				cx, cy = x + 0.5, y + 0.5
				ins = False
				j = len(verts) - 1
				for i in range(len(verts)):
					xi, yi = verts[i]
					xj, yj = verts[j]
					if (yi > cy) != (yj > cy) and cx < (xj - xi) * (cy - yi) / (yj - yi) + xi:
						ins = not ins
					j = i
				if ins:
					pts.append((x, y))
		return self.px(slot, pts)

	def disc(self, slot, cx, cy, r):
		return self.px(slot, [(x, y) for y in range(self.n) for x in range(self.n) if math.hypot(x + 0.5 - cx, y + 0.5 - cy) <= r])

	def put(self, x, y, slot, step):
		if self.inside(x, y):
			self.fixed[(x, y)] = (slot, step)
			self.slot[(x, y)] = slot
		return self

	def erase(self, pts):
		for p in pts:
			self.slot.pop(p, None)
			self.fixed.pop(p, None)
		return self

	def edge(self, x, y):
		"""True for a pixel on the silhouette's rim (a 4-neighbour is empty)."""
		g = self.slot
		return any((x + dx, y + dy) not in g for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))

	def shaded(self):
		"""Outline on the silhouette (dark lower right, lit upper left), a one-pixel inner line where two slots meet (dark
		on the far side, lit on the near side), a glint inside the lit corner, the slot's body tone elsewhere."""
		out = {}
		g = self.slot
		for (x, y), s in g.items():
			if (x, y) in self.fixed:
				out[(x, y)] = self.fixed[(x, y)]
				continue
			if s in self.flat:
				out[(x, y)] = (s, 3)
				continue
			up, left, down, right = (x, y - 1) not in g, (x - 1, y) not in g, (x, y + 1) not in g, (x + 1, y) not in g
			if (down or right) and not (up or left):
				step = 1
			elif (up or left) and not (down or right):
				step = 4
			elif up or left or down or right:
				step = 2
			else:
				dn = g.get((x, y + 1)) != s or g.get((x + 1, y)) != s
				lt = g.get((x, y - 1)) != s or g.get((x - 1, y)) != s
				if (x - 1, y - 1) not in g:
					step = 5
				elif dn:
					step = 2
				elif lt:
					step = 4
				else:
					step = 3
			out[(x, y)] = (s, step)
		return out

	def render(self, ramps):
		img = Image.new("RGBA", (self.n, self.n), (0, 0, 0, 0))
		px = img.load()
		for (x, y), (s, step) in self.shaded().items():
			r = ramps[s]
			px[x, y] = tuple(r[max(0, min(len(r) - 1, step))]) + (255,)
		return img


def colours(img):
	return len({img.getpixel((x, y))[:3] for y in range(img.height) for x in range(img.width) if img.getpixel((x, y))[3] > 0})


def save_png(img, path):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	img.save(path)
	return os.path.relpath(path, ROOT)


def write_json(path, data):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(data, f, indent=2)
		f.write("\n")
	return os.path.relpath(path, ROOT)


def note(**kw):
	MANIFEST.append(kw)


# ---------------------------------------------------------------- worn armour on vanilla's 64x32 humanoid UVs
def box_faces(u, v, w, h, d):
	"""(x, y, w, h) of each face of a box at texture (u, v)."""
	return {
		"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
		"right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
		"left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
	}


# head 8x8x8 at (0,0) (hat layer at (32,0)), body 8x12x4 at (16,16), right arm 4x12x4 at (40,16), legs 4x12x4 at (0,16)
PARTS = {"head": (0, 0, 8, 8, 8), "hat": (32, 0, 8, 8, 8), "body": (16, 16, 8, 12, 4), "arm": (40, 16, 4, 12, 4), "leg": (0, 16, 4, 12, 4)}


class Worn:
	"""One 64x32 worn-armour sheet painted face by face with slot ramps (no noise)."""

	def __init__(self):
		self.cell: dict[tuple[int, int], tuple[str, int]] = {}

	def put(self, x, y, slot, step):
		if 0 <= x < 64 and 0 <= y < 32:
			self.cell[(x, y)] = (slot, max(0, min(6, step)))

	def face(self, part, face):
		return box_faces(*PARTS[part])[face]

	def fill_face(self, part, face, slot, top=4, mid=3, low=2):
		"""A face in one slot: a lit top row, the mid tone, a shaded last row and a shaded right column."""
		x, y, w, h = self.face(part, face)
		for j in range(h):
			for i in range(w):
				if face == "top":
					step = top
				elif face == "bottom":
					step = low - 1
				else:
					step = mid
					if j == 0:
						step = top
					elif j == h - 1:
						step = low
					elif i == w - 1 and w > 2:
						step = low
					elif i == 0 and w > 2:
						step = min(6, mid + 1)
				self.put(x + i, y + j, slot, step)

	def box_all(self, part, slot, **kw):
		for f in ("top", "bottom", "right", "front", "left", "back"):
			self.fill_face(part, f, slot, **kw)

	def rect(self, part, face, i0, j0, i1, j1, slot, step):
		x, y, w, h = self.face(part, face)
		for j in range(j0, j1 + 1):
			for i in range(i0, i1 + 1):
				if 0 <= i < w and 0 <= j < h:
					self.put(x + i, y + j, slot, step)

	def dot(self, part, face, i, j, slot, step):
		self.rect(part, face, i, j, i, j, slot, step)

	def render(self, ramps):
		img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
		px = img.load()
		for (x, y), (s, st) in self.cell.items():
			r = ramps[s]
			px[x, y] = tuple(r[min(len(r) - 1, st)]) + (255,)
		return img


def doll(sheet, back=False):
	"""A flat front (or back) view of a worn sheet on a player-shaped figure, for preview sheets: head, body, arms, legs
	drawn from their UV faces, 16 px wide x 32 tall, transparent where there is nothing."""
	out = Image.new("RGBA", (16, 32), (0, 0, 0, 0))
	face = "back" if back else "front"

	def paste(part, fc, dx, dy, mirror=False):
		x, y, w, h = box_faces(*PARTS[part])[fc]
		tile = sheet.crop((x, y, x + w, y + h))
		if mirror:
			tile = tile.transpose(Image.FLIP_LEFT_RIGHT)
		out.alpha_composite(tile, (dx, dy))
	for part, dx, dy, m in (("head", 4, 0, False), ("body", 4, 8, False), ("arm", 0, 8, False), ("arm", 12, 8, True),
			("leg", 4, 20, False), ("leg", 8, 20, True)):
		paste(part, face, dx, dy, m)
	return out


def sheet_grid(tiles, out_path, cols, cell, title="", bg=(32, 35, 42, 255), scale=1, labels=True):
	"""tiles: [(label, PIL image)] pasted in a grid (each scaled by `scale`, nearest) with labels."""
	pad, head, lab = 10, 26 if title else 0, 18 if labels else 0
	rows = (len(tiles) + cols - 1) // cols
	cw, ch = cell
	W = cols * (cw + pad) + pad
	Hh = head + rows * (ch + lab + pad) + pad
	sheet = Image.new("RGBA", (W, Hh), bg)
	d = ImageDraw.Draw(sheet)
	if title:
		d.text((pad, 7), title, fill=(242, 238, 228, 255))
	for i, (lbl, im) in enumerate(tiles):
		if scale != 1:
			im = im.resize((im.width * scale, im.height * scale), Image.NEAREST)
		ox = pad + (i % cols) * (cw + pad)
		oy = head + (i // cols) * (ch + lab + pad) + pad
		if labels:
			d.text((ox, oy), lbl, fill=(224, 220, 212, 255))
		sheet.alpha_composite(im.convert("RGBA"), (ox + (cw - im.width) // 2, oy + lab + (ch - im.height) // 2))
	os.makedirs(os.path.dirname(out_path), exist_ok=True)
	sheet.convert("RGB").save(out_path)
	return os.path.relpath(out_path, ROOT)

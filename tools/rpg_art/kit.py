"""The kit the RPG classes' gear is drawn with: hand-placed pixel grids, raised armour pieces, and previews.

Everything is original and drawn from nothing here, to docs/Vanilla-Style.md: 16x16 icons lit from the top left, outlined in
the darkest shade of their own colour, a few steps of one ramp per material, no noise, no gradients, no half-clear pixels.

Grids
  A grid is rows of letters; a letter is one step (0 darkest .. 6 lightest) of one of up to five ramps:
    0-6  the first ramp      a-g  the second      h-n  the third      A-G  the fourth      H-N  the fifth      . clear
  The same grid drawn with other ramps is another grade, finish or element.

Worn layers
  A 64x32 sheet on vanilla's humanoid UVs, given as strips: "right|front|back" rows for the head, body, arm and leg (the left
  side is the right one mirrored), and small grids for the tops.

Raised pieces
  Boxes that ride the wearer's bones, drawn over the flat layer by the client's ArmoryLayer from
  assets/jaymoskingdoms/armory/<shape>.json, as tools/gen_armory.py's sets are. Each box gets its own patch of texture.
"""
from __future__ import annotations

import json
import math
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
KINGDOMS = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms")
POWERS = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers")
NS = "jaymoskingdoms"


def ramp(*colours):
	assert len(colours) == 7, colours
	return [tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) for c in colours]


# seven steps each, 0 the outline .. 6 the glint; shadows lean cool, lights lean warm
R = {
	"iron": ramp("1c1d21", "3b3d44", "5f626b", "868a93", "aeb2b9", "d0d3d8", "f6f7f8"),
	"steel": ramp("14171d", "2c323c", "4a5361", "6b7686", "919dac", "b9c4cf", "eaf0f5"),
	"darkiron": ramp("0f1015", "1e2028", "31343f", "484c59", "646976", "868c98", "b3b9c2"),
	"silver": ramp("2b303a", "4f5764", "7a8492", "a3adb9", "c6ced7", "e2e8ed", "ffffff"),
	"gold": ramp("3f2508", "74480f", "a8721a", "d49b2a", "f0c247", "fce07a", "fff7cf"),
	"bronze": ramp("2e1a0c", "553216", "7f5022", "a87032", "cb934a", "e6b873", "fbe1af"),
	"brass": ramp("33240a", "5c4414", "86681f", "b08c2f", "d2b04a", "ebd077", "fbf0b8"),
	"copper": ramp("391a10", "642e1c", "8f452a", "b8613c", "d98459", "f0ab84", "fbd6bf"),
	"hide": ramp("241711", "3e291c", "583b28", "735036", "8e6747", "aa815c", "c79f79"),
	"leather": ramp("20110c", "3a2015", "56321f", "72462b", "8e5c3a", "a9764f", "c6966d"),
	"darkleather": ramp("140d0b", "251814", "38251e", "4c332a", "624538", "7b5a4a", "987463"),
	"bone": ramp("3d3427", "655843", "918265", "b9aa88", "d6caa9", "ebe3ca", "fdfaef"),
	"wood": ramp("20160b", "3a2813", "543c1e", "6f522b", "8b6a3b", "a78451", "c4a36f"),
	"darkwood": ramp("140e0a", "261a12", "39281c", "4e3828", "654a36", "7e6049", "9a7b60"),
	"stone": ramp("202123", "3b3c3f", "56585b", "737577", "909294", "aeb0b1", "cfd0d0"),
	"netherite": ramp("120e11", "241e22", "382f34", "4e444a", "665b61", "82767c", "a4999e"),
	"black": ramp("0a090d", "15131b", "221f2a", "322e3c", "464152", "5f596c", "7f788c"),
	"linen": ramp("4c4437", "71674f", "968b70", "b8ad91", "d3cab0", "e8e2cd", "faf7ec"),
	"white": ramp("555a66", "7e8592", "a7aeb9", "c9ced5", "e1e5e9", "f1f4f6", "ffffff"),
	"rope": ramp("38260f", "5a4020", "7d5e34", "9d7b49", "b99762", "d2b583", "ead5ab"),
}


def mix(a, b, t):
	return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


LETTERS = {}
for _n, _set in enumerate(("0123456", "abcdefg", "hijklmn", "ABCDEFG", "HIJKLMN")):
	for _s, _ch in enumerate(_set):
		LETTERS[_ch] = (_n, _s)


def rows(grid, w=None, h=None):
	r = [line.strip() for line in grid.strip("\n").split("\n")] if isinstance(grid, str) else list(grid)
	r = [line for line in r if line]
	if w:
		assert all(len(line) == w for line in r), [(i, len(line), line) for i, line in enumerate(r) if len(line) != w]
	if h:
		assert len(r) == h, (len(r), h)
	return r


def ink(ch, ramps):
	if ch == ".":
		return (0, 0, 0, 0)
	n, step = LETTERS[ch]
	assert n < len(ramps), f"letter {ch!r} needs ramp {n + 1}"
	r = ramps[n]
	return tuple((R[r] if isinstance(r, str) else r)[step]) + (255,)


def draw(grid, *ramps, w=16, h=16):
	r = rows(grid, w, h)
	img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
	for y, line in enumerate(r):
		for x, ch in enumerate(line):
			img.putpixel((x, y), ink(ch, ramps))
	return img


def save(img, *path):
	full = os.path.join(*path)
	os.makedirs(os.path.dirname(full), exist_ok=True)
	img.save(full)
	return full


def item(name, img):
	return save(img, KINGDOMS, "textures", "item", name + ".png")


def spell(name, img):
	return save(img, KINGDOMS, "textures", "spell", name + ".png")


def dump(path, obj, indent=2):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(obj, f, indent=indent)
		f.write("\n")


# ---- worn layers ------------------------------------------------------------------------------------------------------------

# part -> (u, v, w, h, d)
BOX = {"head": (0, 0, 8, 8, 8), "hat": (32, 0, 8, 8, 8), "body": (16, 16, 8, 12, 4), "arm": (40, 16, 4, 12, 4), "leg": (0, 16, 4, 12, 4)}


def faces(u, v, w, h, d):
	return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
		"left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h)}


class Sheet:
	"""One 64x32 worn layer."""

	def __init__(self, *ramps):
		self.ramps = ramps
		self.img = Image.new("RGBA", (64, 32), (0, 0, 0, 0))

	def face(self, part, face, grid, top=0):
		x, y, w, h = faces(*BOX[part])[face]
		for j, line in enumerate(rows(grid)):
			assert len(line) == w, (part, face, j, line, w)
			for i, ch in enumerate(line):
				if top + j < h:
					self.img.putpixel((x + i, y + top + j), ink(ch, self.ramps))
		return self

	def strip(self, part, grid, top=0):
		"""Rows of "right|front|back" (the left face is the right one mirrored) or "right|front|left|back"; `top` is the first row's height."""
		cols = [line.split("|") for line in rows(grid)]
		names = ("right", "front", "back") if len(cols[0]) == 3 else ("right", "front", "left", "back")
		for i, name in enumerate(names):
			self.face(part, name, [c[i] for c in cols], top)
		if len(names) == 3:
			self.face(part, "left", [c[0][::-1] for c in cols], top)
		return self

	def cap(self, part, grid, bottom=None):
		self.face(part, "top", grid)
		if bottom:
			self.face(part, "bottom", bottom)
		return self


def equipment(name, worn, legs):
	save(worn.img, KINGDOMS, "textures", "entity", "equipment", "humanoid", name + ".png")
	save(legs.img, KINGDOMS, "textures", "entity", "equipment", "humanoid_leggings", name + ".png")


# ---- raised pieces ----------------------------------------------------------------------------------------------------------

def solid(slot, top=5, mid=3, low=1, rim=True):
	"""A plain face painter: a light top, a lit upper edge, the mid tone, a dark lower edge and shaded far sides."""
	letters = ("0123456", "abcdefg", "hijklmn", "ABCDEFG", "HIJKLMN")[slot]

	def paint(face, x, y, w, h):
		if face == "top":
			s = top if not (rim and w > 2 and h > 2 and (x in (0, w - 1) or y in (0, h - 1))) else top - 1
		elif face == "bottom":
			s = low
		else:
			s = mid
			if rim and h > 1 and y == 0:
				s = min(6, mid + 1)
			elif h > 1 and y == h - 1:
				s = max(0, mid - 2) if h > 2 else mid - 1
			if w > 2 and x == w - 1 and face != "right":
				s = max(0, s - 1)
			if face == "back":
				s = max(0, s - 1)
		return letters[max(0, min(6, s))]
	return paint


def fur(slot, base=3):
	"""Fur: tufts two or three pixels long in a fixed pattern, darker toward their roots and the hem."""
	letters = ("0123456", "abcdefg", "hijklmn", "ABCDEFG", "HIJKLMN")[slot]
	tuft = ((1, 0, -1), (0, 1, 0), (-1, 1, 1), (1, -1, 0), (0, 0, -1))

	def paint(face, x, y, w, h):
		s = base + tuft[x % 5][(y + (x // 5)) % 3]
		if face == "bottom":
			s = base - 2
		elif face == "top":
			s += 1
		elif h > 2 and y == h - 1:
			s = base - 2 if x % 2 else base - 1
		return letters[max(0, min(6, s))]
	return paint


def cloth(slot, hem=None, mid=3, fold=3):
	"""Hanging cloth: folds down its length, a hem row in another letter."""
	letters = ("0123456", "abcdefg", "hijklmn", "ABCDEFG", "HIJKLMN")[slot]

	def paint(face, x, y, w, h):
		if face == "top":
			return letters[min(6, mid + 1)]
		if face == "bottom":
			return letters[max(0, mid - 2)]
		if hem and y == h - 1:
			return hem
		s = mid + (1 if x % fold == 0 else -1 if x % fold == fold - 1 else 0)
		if y == 0:
			s += 1
		elif y >= h - 2:
			s -= 1
		return letters[max(0, min(6, s))]
	return paint


def art(**given):
	"""Faces given as grids (front=..., side=..., back=..., top=..., bottom=...), the rest from `rest`."""
	rest = given.pop("rest", solid(0))
	g = {k: rows(v) for k, v in given.items()}

	def paint(face, x, y, w, h):
		key = face if face in g else "side" if face in ("right", "left") and "side" in g else "front" if face == "back" and "back" not in g and "both" in g else None
		if key is None:
			return rest(face, x, y, w, h)
		if key == "side" and face == "left":
			x = w - 1 - x
		grid = g[key]
		assert len(grid) == h and all(len(line) == w for line in grid), (face, w, h, [len(line) for line in grid], len(grid))
		return grid[y][x]
	return paint


class Raised:
	"""A set's raised pieces, their texture laid out as they are added."""

	def __init__(self, width=64, height=64):
		self.w, self.h = width, height
		self.pieces = []
		self.shelf = [0, 0, 0]
		self.cells = {}

	def _room(self, bw, bh):
		x, y, tall = self.shelf
		if x + bw > self.w:
			x, y, tall = 0, y + tall, 0
		assert y + bh <= self.h, f"the texture is full: {y + bh} > {self.h}"
		self.shelf = [x + bw, y, max(tall, bh)]
		return x, y

	def box(self, slot, bone, pos, size, paint, grow=0.0, pivot=None, rot=None, pair=True):
		"""A box on a bone. On a right limb (or with a "right" side given as pair="x" on the head or body) its mirror image goes on the
		other side too. Rotations in degrees."""
		self._add(slot, bone, pos, size, paint, grow, pivot, rot, False)
		if bone.startswith("right_") and pair or pair == "x":
			px, py, pz = pos
			w, h, d = size
			mp = (-px - w, py, pz)
			self._add(slot, bone.replace("right_", "left_"), mp, size, paint, grow, None if pivot is None else (-pivot[0], pivot[1], pivot[2]),
				None if rot is None else (rot[0], -rot[1], -rot[2]), True)
		return self

	def _add(self, slot, bone, pos, size, paint, grow, pivot, rot, flip):
		w, h, d = (int(math.ceil(s)) for s in size)
		u, v = self._room(2 * (w + d), h + d)
		for face, (fx, fy, fw, fh) in faces(u, v, w, h, d).items():
			for y in range(fh):
				for x in range(fw):
					f, xx = face, x
					if flip:
						f = {"right": "left", "left": "right"}.get(face, face)
						xx = fw - 1 - x
					self.cells[(fx + x, fy + y)] = paint(f, xx, y, fw, fh)
		piece = {"slot": slot, "bone": bone, "layer": "main", "pos": [round(p, 3) for p in pos], "size": [w, h, d], "uv": [u, v]}
		if pivot:
			piece["pivot"] = [round(p, 3) for p in pivot]
		if rot:
			piece["rot"] = [round(math.radians(a), 4) for a in rot]
		if grow:
			piece["grow"] = grow
		self.pieces.append(piece)

	def texture(self, *ramps):
		img = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
		for (x, y), ch in self.cells.items():
			img.putpixel((x, y), ink(ch, ramps))
		return img

	def write(self, shape):
		lines = ",\n".join("    " + json.dumps(p) for p in self.pieces)
		path = os.path.join(KINGDOMS, "armory", shape + ".json")
		with open(path, "w", encoding="utf-8", newline="\n") as f:
			f.write('{\n  "texture_size": [%d, %d],\n  "cloth_texture_size": [16, 16],\n  "cloth_color": 16777215,\n  "pieces": [\n%s\n  ]\n}\n'
				% (self.w, self.h, lines))

	def write_texture(self, look, *ramps):
		img = self.texture(*ramps)
		save(img, KINGDOMS, "textures", "entity", "armory", look + ".png")
		return img


def raised_table(entries):
	"""Records which items wear which raised shape and texture (read by WornShapes): {item: [shape, texture]}."""
	path = os.path.join(KINGDOMS, "armory", "worn_shapes.json")
	table = {}
	if os.path.exists(path):
		with open(path, encoding="utf-8") as f:
			table = json.load(f)
	table.update({f"{NS}:{k}": list(v) for k, v in entries.items()})
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		f.write("{\n" + ",\n".join(f"  {json.dumps(k)}: {json.dumps(table[k])}" for k in sorted(table)) + "\n}\n")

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


def sheets(w, ramps):
	"""A set's two worn sheets from its strips: head (rows, or (rows, first row)), top (the head's), body, arm, feet, leg, waist, and the
	letters of its shoulders and soles."""
	a, b = Sheet(*ramps), Sheet(*ramps)
	head, first = w["head"] if isinstance(w["head"], tuple) else (w["head"], 0)
	a.strip("head", head, top=first)
	if w.get("top"):
		a.cap("head", w["top"])
	a.strip("body", w["body"]).cap("body", [w["shoulders"] * 8] * 4, [w["sole"] * 8] * 4)
	a.strip("arm", w["arm"])
	if "...." not in rows(w["arm"])[0]:
		a.cap("arm", [w["shoulders"] * 4] * 4, [w["sole"] * 4] * 4 if "...." not in rows(w["arm"])[-1] else None)
	a.strip("leg", w["feet"], top=6).face("leg", "bottom", [w["sole"] * 4] * 4)
	b.strip("leg", w["leg"]).cap("leg", [w["shoulders"] * 4] * 4)
	b.strip("body", w["waist"], top=8)
	return a, b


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


# ---- pictures drawn from shapes (skill icons) -------------------------------------------------------------------------------

class Pic:
	"""A 16x16 picture built from shapes, each in one letter; later shapes lie over earlier ones. A pixel belongs to a shape when
	its middle does, so edges stay hard."""

	def __init__(self, *ramps):
		self.ramps, self.g = ramps, {}

	def fill(self, letter, inside):
		for y in range(16):
			for x in range(16):
				if inside(x + 0.5, y + 0.5):
					self.g[(x, y)] = letter
		return self

	def disc(self, letter, cx, cy, r, ry=None):
		ry = ry or r
		return self.fill(letter, lambda x, y: ((x - cx) / r) ** 2 + ((y - cy) / ry) ** 2 <= 1)

	def ring(self, letter, cx, cy, r, w=1.0, a0=0, a1=360, ry=None):
		"""An arc `w` wide from angle a0 to a1 (degrees, clockwise from three o'clock)."""
		k = r / (ry or r)

		def inside(x, y):
			dx, dy = x - cx, (y - cy) * k
			a = math.degrees(math.atan2(dy, dx)) % 360
			return abs(math.hypot(dx, dy) - r) <= w / 2 and ((a - a0) % 360) <= (a1 - a0)
		return self.fill(letter, inside)

	def line(self, letter, x0, y0, x1, y1, w=1.0, w1=None):
		"""A stroke from `w` wide at its start to `w1` at its end."""
		dx, dy = x1 - x0, y1 - y0
		n = dx * dx + dy * dy or 1
		w1 = w if w1 is None else w1

		def inside(x, y):
			t = max(0.0, min(1.0, ((x - x0) * dx + (y - y0) * dy) / n))
			return math.hypot(x - x0 - t * dx, y - y0 - t * dy) <= (w + (w1 - w) * t) / 2
		return self.fill(letter, inside)

	def path(self, letter, points, w=1.0, w1=None):
		w1 = w if w1 is None else w1
		n = len(points) - 1
		for i in range(n):
			self.line(letter, *points[i], *points[i + 1], w + (w1 - w) * i / n, w + (w1 - w) * (i + 1) / n)
		return self

	def poly(self, letter, points):
		def inside(x, y):
			hit, j = False, len(points) - 1
			for i, (xi, yi) in enumerate(points):
				xj, yj = points[j]
				if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
					hit = not hit
				j = i
			return hit
		return self.fill(letter, inside)

	def dots(self, letter, *points):
		for x, y in points:
			if 0 <= x < 16 and 0 <= y < 16:
				self.g[(x, y)] = letter
		return self

	def stamp(self, x0, y0, grid):
		for j, line in enumerate(grid):
			for i, ch in enumerate(line):
				if ch != ".":
					self.dots(ch, (x0 + i, y0 + j))
		return self

	def clear(self, *points):
		for p in points:
			self.g.pop(p, None)
		return self

	def outline(self, letter="0", only=None):
		"""Rings the picture so far (or just the pixels in `only`'s letters) in one letter."""
		edge = set()
		for (x, y), ch in self.g.items():
			if only and ch not in only:
				continue
			for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
				p = (x + dx, y + dy)
				if p not in self.g and 0 <= p[0] < 16 and 0 <= p[1] < 16:
					edge.add(p)
		for p in edge:
			self.g[p] = letter
		return self

	def shade(self, letters, lit=1, dark=1):
		"""Lights a shape's upper-left rim and darkens its lower-right rim by whole steps (before its outline goes on)."""
		mine = {p for p, ch in self.g.items() if ch in letters}
		out = {}
		for x, y in mine:
			n, s = LETTERS[self.g[(x, y)]]
			up = (x - 1, y) not in mine or (x, y - 1) not in mine
			low = (x + 1, y) not in mine or (x, y + 1) not in mine
			s += lit if up and not low else -dark if low and not up else 0
			out[(x, y)] = ("0123456", "abcdefg", "hijklmn", "ABCDEFG", "HIJKLMN")[n][max(1, min(6, s))]
		self.g.update(out)
		return self

	def image(self):
		img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
		for p, ch in self.g.items():
			img.putpixel(p, ink(ch, self.ramps))
		return img


# ---- held in 3D ----------------------------------------------------------------------------------------------------------------

FLAT = ["gui", "ground", "fixed", "on_shelf"]


def flat_model(name, parent="minecraft:item/handheld"):
	dump(os.path.join(KINGDOMS, "models", "item", name + ".json"), {"parent": parent, "textures": {"layer0": f"{NS}:item/{name}"}})


def flat_item(name):
	"""One flat picture everywhere, in the hand too, as the game's own tools are."""
	flat_model(name)
	dump(os.path.join(KINGDOMS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})


def held(name):
	"""The item's definition: its flat picture in the inventory, on the ground and in frames, <name>_held in the hand."""
	dump(os.path.join(KINGDOMS, "items", name + ".json"), {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
		"cases": [{"when": FLAT, "model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}}],
		"fallback": {"type": "minecraft:model", "model": f"{NS}:item/{name}_held"}}})


def voxels(name, img, depth, parent="minecraft:item/handheld", display=None, glow=None):
	"""<name>_held: the picture with body, every pixel as thick as depth(x, y) says (0 leaves it out), the picture's own texture on it,
	as tools/gen_held_3d.py does the game's tools. glow(x, y) gives a pixel its own light (0-15)."""
	elements = []
	for y in range(16):
		x = 0
		while x < 16:
			d = depth(x, y) if img.getpixel((x, y))[3] else 0
			if not d:
				x += 1
				continue
			g, x0 = glow(x, y) if glow else 0, x
			while x < 16 and img.getpixel((x, y))[3] and depth(x, y) == d and (glow(x, y) if glow else 0) == g:
				x += 1
			uv = [x0, y, x, y + 1]
			face = {"south": uv, "north": [x, y, x0, y + 1], "up": uv, "down": uv, "west": [x0, y, x0 + 1, y + 1], "east": [x - 1, y, x, y + 1]}
			e = {"from": [x0, 15 - y, round(8 - d / 2, 3)], "to": [x, 16 - y, round(8 + d / 2, 3)],
				"faces": {k: {"uv": v, "texture": "#l"} for k, v in face.items()}}
			if g:
				e["light_emission"] = g
			elements.append(e)
	model = {"parent": parent, "textures": {"l": f"{NS}:item/{name}", "particle": f"{NS}:item/{name}"}, "gui_light": "front"}
	if display:
		model["display"] = display
	write_model(name + "_held", model, elements)
	held(name)
	return elements


def write_model(name, model, elements):
	"""A cube model, one element to a line."""
	head = json.dumps(model, indent=1)[:-2]
	path = os.path.join(KINGDOMS, "models", "item", name + ".json")
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		f.write(head + ',\n "elements": [\n  ' + ",\n  ".join(json.dumps(e) for e in elements) + "\n ]\n}\n")


class Cubes:
	"""A held model built from boxes (16 units to a block, y up), each face painted a texel to a unit onto one shared texture."""

	def __init__(self, size=32):
		self.size, self.elements, self.cells, self.shelf = size, [], {}, [0, 0, 0]

	def _room(self, w, h):
		x, y, tall = self.shelf
		if x + w > self.size:
			x, y, tall = 0, y + tall, 0
		assert y + h <= self.size, f"the texture is full: {y + h} > {self.size}"
		self.shelf = [x + w, y, max(tall, h)]
		return x, y

	def box(self, frm, to, paint, turn=None, glow=0, fine=1):
		"""A box from one corner to the other. `paint` is a face painter as Raised takes (its front is the box's north side, -z, its right
		the west side, -x). `turn`: (axis, angle, origin). `fine` texels to a unit."""
		dims = [max(1, int(math.ceil(round((b - a) * fine, 3)))) for a, b in zip(frm, to)]
		w, h, d = dims
		names = {"north": ("front", w, h), "south": ("back", w, h), "west": ("right", d, h), "east": ("left", d, h), "up": ("top", w, d), "down": ("bottom", w, d)}
		k, out = 16 / self.size, {}
		for face, (name, fw, fh) in names.items():
			u, v = self._room(fw, fh)
			for y in range(fh):
				for x in range(fw):
					self.cells[(u + x, v + y)] = paint(name, x, y, fw, fh)
			# (the texel edges pulled in a hair, so a neighbour's colour never bleeds over the seam)
			e = 0.02
			out[face] = {"uv": [round(c, 4) for c in ((u + e) * k, (v + e) * k, (u + fw - e) * k, (v + fh - e) * k)], "texture": "#t"}
		e = {"from": [round(c, 3) for c in frm], "to": [round(c, 3) for c in to], "faces": out}
		if turn:
			e["rotation"] = {"axis": turn[0], "angle": turn[1], "origin": list(turn[2])}
		if glow:
			e["light_emission"] = glow
		self.elements.append(e)
		return self

	def texture(self, *ramps):
		img = Image.new("RGBA", (self.size, self.size), (0, 0, 0, 0))
		for p, ch in self.cells.items():
			img.putpixel(p, ink(ch, ramps))
		return img

	def write(self, model, display):
		"""The shape alone, as a parent for the models that give it a texture."""
		write_model(model, {"gui_light": "front", "textures": {"particle": "#t"}, "display": display}, self.elements)


def held_texture(name, img, shape):
	"""<name>_held: `shape` (a model written by Cubes.write) in this item's own texture."""
	save(img, KINGDOMS, "textures", "item", "held", name + ".png")
	dump(os.path.join(KINGDOMS, "models", "item", name + "_held.json"), {"parent": f"{NS}:item/{shape}", "textures": {"t": f"{NS}:item/held/{name}"}})
	held(name)

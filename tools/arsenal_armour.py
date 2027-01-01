"""
The plate the folded wing spines of Riftstrider, Void Sovereign and Dimensional Convergence carry (SpineArmour), cut like the
harness in Kingdoms (kingdoms/tools/gen_heraldry_armour.py and gen_heraldry_body.py).

Writes assets/jaymospowers/spine_armour/<form>.json and textures/entity/spine_armour/<form>.png.
Every piece belongs to one finger of one pair of wings, and the finger's spine is laid along its edge. Only the left side is
made; the game mirrors it.

Plates are given as the harness gives its cubes: y up, feet at 0, front at -z, out from the spine at +x. A plate runs
from one ring to another, and a ring is (inner x, outer x, height at each, how far forward at each, how far back).
Run from the project root: python3 -I tools/arsenal_armour.py   (needs Pillow)
"""
import json
import math
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / "src/main/resources/assets/jaymospowers"
SIZE = 64
# how many texels to a model pixel
FINE = 2


def shade(img, top, foot):
	"""From one brightness at the upper edge to another at the lower."""
	w, h = img.size
	for y in range(h):
		for x in range(w):
			mul(img, x, y, top + (foot - top) * y / max(1, h - 1))


def mul(img, x, y, k):
	c = img.getpixel((x, y))
	img.putpixel((x, y), tuple(min(255, max(0, round(v * k))) for v in c[:3]) + (255,))


def row(img, y, k):
	for x in range(img.size[0]):
		mul(img, x, y, k)


def hammered(img):
	"""Small dints, the same wherever the plate lies."""
	w, h = img.size
	for y in range(h):
		for x in range(w):
			mul(img, x, y, 0.93 + 0.14 * ((x * 37 + y * 61 + x * y * 7) % 11) / 10)


def flutes(img, count):
	"""Ridges running down the plate. They keep their place across it, so they run on from one band into the next and fan out with it."""
	w, h = img.size
	for x in range(w):
		k = (1.5, 1.0, 0.68)[int(x / w * count * 3) % 3]
		for y in range(h):
			mul(img, x, y, k)


def bands(img, step=4):
	"""Narrow lames, each lapping over the next."""
	for y in range(1, img.size[1] - 1):
		row(img, y, (1.35, 1.05, 0.9, 0.62)[(y - 1) % step * 4 // step])


def rivets(img, edge, y):
	for x in range(1, img.size[0] - 1, 4):
		img.putpixel((x, y), blend(img.getpixel((x, y)), edge, 0.5))
		mul(img, x, y + 1, 0.55)


def inlay(img, edge):
	"""A crack of light let into the metal, wandering down it."""
	w, h = img.size
	x = w // 3
	for y in range(h):
		to = min(w - 1, max(0, x + (0, 1, 0, 0, -1, 0, 0, -1, 0, 1)[(y + w) % 10]))
		for at in {x, to}:
			img.putpixel((at, y), blend(img.getpixel((at, y)), edge, 0.55 if y % 5 == 4 else 0.85))
		x = to


def blend(a, b, k):
	return tuple(round(p * (1 - k) + q * k) for p, q in zip(a[:3], b)) + (255,)


def fluted(img, edge, low):
	"""Convergence's: fluted from top to foot."""
	flutes(img, max(2, round(img.size[0] / 4)))


def cracked(img, edge, low):
	"""Riftstrider's: beaten, with its light showing through."""
	if img.size[0] >= 6:
		inlay(img, edge)


def riveted(img, edge, low):
	"""Void Sovereign's: broad flutes, and rivets along the foot."""
	flutes(img, 2)
	if low and img.size[1] >= 6:
		rivets(img, edge, img.size[1] - 4)


# Each of these paints a plate's face in its metal, given the edges' colour and the form's own work.

def crown(img, edge, work):
	"""The upper half of a plate made in two bands: a lit upper edge, and no line where it runs on into the lower."""
	shade(img, 1.35, 1.1)
	work(img, edge, False)
	row(img, 0, 1.3)


def skirt(img, edge, work):
	"""The lower half, or a whole plate that comes out from under another: dark at the foot, in the rim's shade."""
	shade(img, 1.1, 0.85)
	work(img, edge, True)
	row(img, img.size[1] - 1, 0.6)


def plain(img, edge, work):
	"""A whole plate."""
	shade(img, 1.3, 0.85)
	work(img, edge, True)
	row(img, 0, 1.35)
	row(img, img.size[1] - 1, 0.6)


def banded(img, edge, work):
	"""A limb in narrow lames."""
	shade(img, 1.3, 1.0)
	bands(img)


def cuff(img, edge, work):
	"""A plate with its lower edge turned out bright."""
	shade(img, 1.1, 0.85)
	for x in range(img.size[0]):
		img.putpixel((x, img.size[1] - 1), edge + (255,))


def flat(img, edge, work):
	"""The top or foot of a plate."""
	shade(img, 1.1, 1.0)


def point(img, edge, work):
	"""The end of a blade, brighter to its tip."""
	w, h = img.size
	flutes(img, 1)
	for y in range(h):
		for x in range(w):
			img.putpixel((x, y), blend(img.getpixel((x, y)), edge, 1 - y / max(1, h - 1)))


class Suit:
	"""The plates, and the line each finger lies along: by pair of wings, then finger."""

	def __init__(self, metal, edge, work):
		self.metal, self.edge, self.work, self.plates, self.spines = metal, edge, work, [], {}

	def slab(self, pair, finger, on, top, foot, paint=plain):
		self.plates.append((pair, finger, on, top, foot, paint))

	def rim(self, pair, finger, on, ring, off=0.15):
		"""The spine rolled round a plate's edge, from the back past both outer corners to the front."""
		x0, x1, y0, y1, f0, f1, b = ring
		x0, x1, f0, f1, b = x0 + 0.2, x1 + off, f0 + off, f1 + off, b + off
		self.ridge(pair, finger, on, (x0, y0, b), ((x0 + x1) / 2, (y0 + y1) / 2, b), (x1, y1, b), (x1, y1, (b - f1) / 2), (x1, y1, -f1),
			((x0 + x1) / 2, (y0 + y1) / 2, -(f0 + f1) / 2), (x0, y0, -f0))

	def hem(self, pair, finger, on, ring, off=0.15):
		"""The same from the outer corner at the back, with nothing across the back itself."""
		x0, x1, y0, y1, f0, f1, b = ring
		x1, f0, f1, b = x1 + off, f0 + off, f1 + off, b + off
		at = lambda k: (x1 + (x0 - x1) * k, y1 + (y0 - y1) * k, -f1 + (f1 - f0) * k)
		self.ridge(pair, finger, on, (x1, y1, b), (x1, y1, (b - f1) / 2), at(0), at(0.25), at(0.5), at(0.75), at(1))

	def ridge(self, pair, finger, on, *points):
		"""The spine through exactly these seven points."""
		assert len(points) == 7
		self.spines[pair, finger] = (on, list(points))


# ---- pieces -------------------------------------------------------------------------------------------------------

def dome(s, finger, size=1.0):
	"""A round shoulder plate in two bands."""
	o = lambda v: 6.3 + (v - 6.3) * size
	top, mid, foot = (4.6, o(7.6), 26.2, 25.9, 1.5, 1.2, 1.5), (3.9, o(9.0), 25.0, 24.3, 2.7 * size, 2.3 * size, 2.7 * size), (3.5, o(9.8), 22.3, 21.2, 3.4 * size, 2.9 * size, 3.4 * size)
	s.slab(0, finger, "arm", top, mid, crown)
	s.slab(0, finger, "arm", mid, foot, skirt)
	s.rim(0, finger, "arm", foot)


def lame(s, finger, size=1.0):
	"""A second plate showing under the first."""
	o = lambda v: 6.3 + (v - 6.3) * size
	foot = (3.9, o(9.5), 20.3, 19.2, 3.1 * size, 2.7 * size, 3.1 * size)
	s.slab(0, finger, "arm", (3.9, o(9.2), 22.6, 21.5, 2.9 * size, 2.5 * size, 2.9 * size), foot, skirt)
	s.rim(0, finger, "arm", foot)


def upper_arm(s, finger, foot=17.4):
	"""Closes the arm between the shoulder and the vambrace."""
	ring = (4.2, 8.3, foot, foot - 0.3, 2.4, 2.2, 2.4)
	s.slab(0, finger, "arm", (4.2, 8.4, 21.0, 20.4, 2.4, 2.2, 2.4), ring, banded)
	s.rim(0, finger, "arm", ring)


def vambrace(s, finger):
	s.slab(0, finger, "arm", (4.0, 8.6, 18.0, 18.4, 2.6, 2.4, 2.6), (4.2, 8.1, 13.4, 13.4, 2.1, 2.1, 2.1), banded)
	s.slab(0, finger, "arm", (4.2, 8.1, 13.4, 13.4, 2.1, 2.1, 2.1), (3.9, 8.6, 12.0, 12.0, 2.5, 2.5, 2.5), cuff)
	s.ridge(0, finger, "arm", (6.4, 18.6, 2.7), (7.6, 18.7, 2.5), (8.6, 18.6, 1.4), (8.8, 17.9, 0.2), (8.6, 16.0, 0.0), (8.3, 14.0, 0.0), (8.7, 12.0, 0.0))


def open_breast(s, pair):
	"""One short plate to a point, with the void open under it between a pair of ribs."""
	neck, swell, foot = (0.0, 3.7, 22.8, 23.9, 3.0, 2.6, 2.7), (0.0, 4.5, 19.8, 20.0, 4.1, 3.3, 2.9), (0.0, 4.1, 15.6, 18.2, 3.4, 2.9, 2.7)
	s.slab(pair, 0, "body", neck, swell, crown)
	s.slab(pair, 0, "body", swell, foot, skirt)
	s.hem(pair, 0, "body", foot)
	s.ridge(pair, 1, "body", (1.0, 24.0, 2.9), (2.6, 24.2, 2.6), (3.5, 24.3, 1.2), (3.7, 24.2, -1.0), (3.4, 23.9, -2.7), (1.9, 23.3, -3.0), (0.2, 22.7, -3.2))
	rib = (1.6, 4.2, 13.4, 15.2, 3.1, 2.8, 2.6)
	s.slab(pair, 2, "body", (1.5, 4.2, 14.6, 16.6, 2.9, 2.6, 2.5), rib, skirt)
	s.hem(pair, 2, "body", rib)


def legs(s, pair):
	"""A plain fauld, and legs closed all the way round."""
	hoop = (0.0, 5.0, 9.6, 10.4, 4.0, 3.4, 3.3)
	s.slab(pair, 0, "body", (0.0, 4.3, 12.6, 12.9, 3.2, 2.8, 2.7), hoop)
	s.hem(pair, 0, "body", hoop)
	s.slab(pair, 1, "leg", (-0.1, 4.6, 11.4, 11.6, 2.9, 2.6, 2.8), (-0.1, 4.3, 7.0, 7.0, 2.7, 2.4, 2.6))
	s.slab(pair, 1, "leg", (-0.1, 4.6, 8.0, 8.2, 3.0, 2.7, 0.8), (-0.1, 4.7, 5.6, 5.6, 3.9, 3.1, 1.0), crown)
	s.ridge(pair, 1, "leg", (4.8, 10.6, 0.4), (4.7, 8.2, 0.2), (4.9, 5.6, 0.0), (4.9, 5.6, -3.2), (3.3, 5.6, -3.6), (1.6, 5.6, -3.9), (0.0, 5.6, -4.1))
	s.slab(pair, 2, "leg", (-0.1, 4.5, 7.4, 7.4, 3.0, 2.6, 2.8), (-0.1, 4.1, 1.6, 1.6, 2.5, 2.2, 2.4))
	s.slab(pair, 2, "leg", (-0.1, 4.1, 1.6, 1.6, 2.5, 2.2, 2.4), (-0.1, 4.4, 0.4, 0.4, 2.9, 2.6, 2.7), skirt)
	s.ridge(pair, 2, "leg", (4.7, 10.4, 2.5), (4.5, 6.6, 2.5), (4.3, 2.4, 2.2), (4.6, 0.4, 1.6), (4.6, 0.4, -2.7), (2.3, 0.4, -2.9), (0.0, 0.4, -3.0))


def framed(s, finger, inner, low, out, tip=0.0):
	"""A breastplate split down the middle round whatever glows in the chest, {@code inner} from the spine and {@code out} deep."""
	top, mid, foot = (inner - 0.7, 3.9, 22.6, 24.0, out, out - 0.5, 2.8), (inner, 4.7, 19.4, 19.6, out + 0.5, out, 2.9), (inner + tip, 4.3, low, low + 1.6, out, out - 0.4, 2.8)
	s.slab(0, finger, "body", top, mid, crown)
	s.slab(0, finger, "body", mid, foot, skirt)
	s.ridge(0, finger, "body", (3.6, 24.4, 2.2), (3.8, 24.5, -0.6), (3.0, 23.8, -out), (inner - 0.6, 22.4, -out - 0.2), (inner, 19.4, -out - 0.7), (inner + tip, low, -out - 0.2), (4.5, low + 1.6, -out + 0.2))


# ---- forms ----------------------------------------------------------------------------------------------------------

def convergence():
	s = Suit((14, 27, 36), (70, 150, 146), fluted)
	dome(s, 0, 1.08)
	upper_arm(s, 1, 19.2)
	upper_arm(s, 2, 17.4)
	vambrace(s, 3)
	open_breast(s, 1)
	legs(s, 2)
	return s


def riftstrider():
	s = Suit((44, 35, 68), (165, 84, 236), cracked)
	dome(s, 0, 0.86)
	lame(s, 1, 0.86)
	framed(s, 2, 2.2, 15.4, 2.7, 1.0)
	vambrace(s, 3)
	return s


def void():
	s = Suit((49, 31, 72), (228, 166, 255), riveted)
	dome(s, 0, 1.02)
	# two spikes, one from the top and one from the side
	for top, foot in (((8.6, 8.8, 29.4, 29.3, 0.1, 0.1, 1.2), (6.4, 8.0, 24.9, 24.4, 1.9, 1.7, 1.9)),
			((11.8, 11.9, 25.9, 25.7, 0.1, 0.1, 1.0), (8.2, 9.2, 24.0, 21.8, 1.9, 1.6, 1.9))):
		s.slab(0, 0, "arm", top, foot, point)
	upper_arm(s, 1, 18.6)
	framed(s, 2, 2.4, 13.4, 3.6, 0.4)
	vambrace(s, 3)
	return s


FORMS = {"convergence": convergence, "riftstrider": riftstrider, "void": void}

# How each limb of these forms differs from the plain body the harness is cut for: its joint, then its middle and its slimness.
ARM, SHOULDER, LEG = ((5.0, 22.0), 1.0, 0.72, 0.82, 1.1), ((5.0, 22.0), 1.0, 0.9, 0.95, 1.0), ((1.9, 12.0), 0.0, 0.0, 0.8, 1.0)


def place(on, finger, p):
	"""From the harness's space into that of the limb it's on."""
	x, y, z = p
	if on == "body":
		return x, 24.0 - y, z
	(jx, jy), mid, at, slim, long = (SHOULDER if finger < 3 else ARM) if on == "arm" else LEG
	return (x - jx - mid) * slim + at, (jy - y) * long, z * slim


def bake(name, s, assets=ASSETS):
	"""The form's quads, each with its texels, and the painted faces packed into one sheet."""
	pairs, faces = [], []
	for pair, finger in sorted(s.spines):
		on, points = s.spines[pair, finger]
		if pair == len(pairs):
			pairs.append([])
		pairs[pair].append({"on": on, "spine": [[round(v, 3) for v in place(on, finger, p)] for p in points], "quads": []})
	for pair, finger, on, top, foot, paint in s.plates:
		whole = top[0] == 0.0 and on == "body"
		corners = {}
		for end, (x0, x1, y0, y1, f0, f1, b) in (("t", top), ("b", foot)):
			corners |= {end + "if": (x0, y0, -f0), end + "of": (x1, y1, -f1), end + "ib": (x0, y0, b), end + "ob": (x1, y1, b)}
		corners = {k: place(on, finger, p) for k, p in corners.items()}
		middle = [sum(p[i] for p in corners.values()) / 8 for i in range(3)]
		# each face's corners: top left, bottom left, bottom right, top right
		quads = {"front": "tif bif bof tof", "back": "tob bob bib tib", "outer": "tof bof bob tob", "inner": "tib bib bif tif",
			"up": "tib tif tof tob", "down": "bif bib bob bof"}
		for face, at in quads.items():
			if whole and face == "inner":
				continue
			placed = [corners[k] for k in at.split()]
			w, h = (max(1, round(FINE * max(math.dist(placed[i], placed[j]) for i, j in ends))) for ends in (((0, 3), (1, 2)), ((0, 1), (3, 2))))
			key = (w, h, flat if face in ("up", "down") else paint)
			if key not in faces:
				faces.append(key)
			pairs[pair][finger]["quads"].append((on, placed, key, outward(placed, middle)))
	spot, x, y, row = {}, 0, 0, 0
	sheet = Image.new("RGBA", (SIZE, SIZE))
	for key in sorted(faces, key=lambda k: -k[1]):
		w, h, paint = key
		if x + w > SIZE:
			x, y, row = 0, y + row, 0
		spot[key] = (x, y, w, h)
		img = Image.new("RGBA", (w, h), s.metal + (255,))
		hammered(img)
		paint(img, s.edge, s.work)
		sheet.paste(img, (x, y))
		x, row = x + w, max(row, h)
	assert y + row <= SIZE, (name, y + row)
	out = assets / "textures/entity/spine_armour"
	out.mkdir(parents=True, exist_ok=True)
	sheet.save(out / f"{name}.png")
	for fingers in pairs:
		for f in fingers:
			packed = []
			for on, at, key, right in f["quads"]:
				x, y, w, h = spot[key]
				uv = [(x, y), (x, y + h), (x + w, y + h), (x + w, y)]
				order = (0, 1, 2, 3) if right else (0, 3, 2, 1)
				at, uv = [at[i] for i in order], [uv[i] for i in order]
				packed.append([["body", "arm", "leg"].index(on)] + [round(v, 4) for p, (u, t) in zip(at, uv) for v in (*p, u / SIZE, t / SIZE)])
			f["quads"] = packed
	out = assets / "spine_armour"
	out.mkdir(parents=True, exist_ok=True)
	(out / f"{name}.json").write_text(json.dumps(pairs, separators=(",", ":")) + "\n")
	print(name, sum(len(f["quads"]) for p in pairs for f in p), "quads", len(faces), "faces")


def outward(at, middle):
	"""Whether the corners run so that the face looks away from the cube's middle."""
	u, v = ([q - p for p, q in zip(at[0], at[i])] for i in (1, 3))
	n = (u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
	return sum(k * (sum(p[i] for p in at) / 4 - middle[i]) for i, k in enumerate(n)) > 0


if __name__ == "__main__":
	for form, make in FORMS.items():
		bake(form, make())

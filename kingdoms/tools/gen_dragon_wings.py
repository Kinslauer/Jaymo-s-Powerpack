"""Paints the dragons' grown wings (GrownWings.java): one flat skin for each hide, and its glowing seams or stars for each marking.

How each wing is built comes from assets/jaymoskingdoms/wings/<name>.json, which the game reads too. The skin is painted one
texel to a model pixel, as the wing lies held out still and seen from above, with two rows each of arm, finger and claw colours
under it. The first hide's colours are chosen here; every other hide's are looked up in its own body texture (the same spots, so
the same change of colour), and the glow's in its marking sheet. All our own work.

Writes textures/entity/dragon/<species>/wing_<hide>.png and wing_marks_<marks>.png.
Run from kingdoms/:  python -I tools/gen_dragon_wings.py
"""
import json
import math
import os

from PIL import Image

ASSETS = 'src/main/resources/assets/jaymoskingdoms/'
ALONG, ACROSS, SAIL, STRIP = 7, 4, 6, 6
# species: the wing it has, how it's painted, and its first hide's colours: skin (dark to light), bone, seams, tip or claw
SPECIES = {
	'eurus': ('kintsugi', 'kintsugi', 3, ['1e212b', '262a37', '2a2e3c', '34394a', '434a61'], ['292e3b', '34394a', '4e566f'], ['7cc2d2', '94e8fc', 'a5ffff'], '9aaadb'),
	'aeolus': ('kintsugi', 'kintsugi', 3, ['7c7973', '86837e', '908d88', '9c9892', 'b2aea7'], ['908d88', 'b2aea7', 'd5d0c4'], ['d2a53a', 'e7b53f', 'ffda4c'], 'f8f2dd'),
	'aetherion': ('aetherion', 'stars', 5, ['2b2350', '332a60', '3a2e69', '433a72', '50468a'], ['202849', '2c3662', '3d4a80'], ['759ede', 'c8e1f8', 'fbfbfb'], 'fbfbfb'),
	'wyvern': ('wyvern', 'hide', 9, ['33200f', '3b2415', '442717', '4a2a1b', '5c3422'], ['462918', '5c3422', '89562a'], ['331f10', '2a180c', '1e1108'], '171010'),
}
# the four winds' colours, patched over the second of Aeolus's markings (as in gen_kintsugi_dragons.py)
WINDS, PATCH = [(255, 120, 40), (150, 220, 255), (150, 255, 70), (170, 110, 255)], 24


def i32(n):
	n &= 0xFFFFFFFF
	return n - (1 << 32) if n & 0x80000000 else n


def spot(x, y, s):
	"""A fixed random number for a place (0-1)."""
	n = i32(i32(x * 374761393) + i32(y * 668265263) + i32(s * 1274126177))
	n = i32((n ^ ((n & 0xFFFFFFFF) >> 13)) * 1274126177)
	return ((n ^ ((n & 0xFFFFFFFF) >> 16)) & 0xFFFFFFFF) / 4294967296


def noise(x, y, s):
	i, j = math.floor(x), math.floor(y)
	f, g = x - i, y - j
	u, v = f * f * (3 - 2 * f), g * g * (3 - 2 * g)
	return (spot(i, j, s) * (1 - u) + spot(i + 1, j, s) * u) * (1 - v) + (spot(i, j + 1, s) * (1 - u) + spot(i + 1, j + 1, s) * u) * v


def cells(x, y, s, c):
	"""How far a place is from the crack between two cells (texels)."""
	x, y, a, b = x / c, y / c, 9, 9
	i, j = math.floor(x), math.floor(y)
	for p in (-1, 0, 1):
		for q in (-1, 0, 1):
			d = math.hypot(i + p + spot(i + p, j + q, s) - x, j + q + spot(i + p, j + q, s + 9) - y)
			if d < a:
				a, b = d, a
			elif d < b:
				b = d
	return (b - a) * c


def add(a, b, s=1.0):
	return [p + q * s for p, q in zip(a, b)]


def lerp(a, b, t):
	return [p * (1 - t) + q * t for p, q in zip(a, b)]


def way(rise, sweep):
	r, s = math.radians(rise), math.radians(sweep)
	return [math.cos(r) * math.cos(s), -math.sin(r), math.cos(r) * math.sin(s)]


def still(w):
	"""The skin of the wing held out still, as GrownWings.stretch hangs it with no beat: pieces of rows of points."""
	elbow = add(w['shoulder'], way(w['arm'][0], w['arm'][1]), w['upper'])
	wrist = add(elbow, way(w['arm'][2], w['arm'][3]), w['fore'])
	fingers = []
	for i, length in enumerate(w['fingers']):
		f = [wrist]
		for k in range(ALONG):
			t = (k + 0.5) / ALONG
			f.append(add(f[-1], way(w['rise'][i] + w['droop'] * (0.45 - t), w['sweep'][i] + w['curl'] * (t - 0.3)), length / ALONG))
		fingers.append(f)

	def along(f, s):
		k = min(ALONG - 1, int(s * ALONG))
		return lerp(f[k], f[k + 1], s * ALONG - k)
	out = []
	for near, far in zip(fingers, fingers[1:]):
		out.append([[lerp(along(near, s), along(far, s), c / ACROSS) for c in range(ACROSS + 1)
			for s in [a / ALONG * (1 - w['cut'] * math.sin(math.pi * c / ACROSS))]] for a in range(ALONG + 1)])
	last, tip, shoulder, hip, bend = fingers[-1], fingers[-1][ALONG], w['shoulder'], w['hip'], w['upper'] / (w['upper'] + w['fore'])
	sail = []
	for a in range(ALONG + 1):
		v, row = a / ALONG, []
		for c in range(SAIL + 1):
			u = c / SAIL
			top = lerp(shoulder, elbow, u / bend) if u < bend else lerp(elbow, wrist, (u - bend) / (1 - bend))
			foot = lerp(lerp(hip, tip, u), top, w['cut'] * 1.3 * math.sin(math.pi * u))
			inner, outer = lerp(shoulder, hip, v), last[a]
			row.append([top[i] * (1 - v) + foot[i] * v + inner[i] * (1 - u) + outer[i] * u
				- shoulder[i] * (1 - u) * (1 - v) - wrist[i] * u * (1 - v) - hip[i] * (1 - u) * v - tip[i] * u * v for i in range(3)])
		sail.append(row)
	return out + [sail]


def laid(w):
	"""Which piece of the skin each texel is in, and where on it: {(x, y): (piece, across, down)}, and the painting's size."""
	skin = still(w)
	flat = [p for piece in skin for row in piece for p in row]
	x0, z0, dense = min(p[0] for p in flat), min(p[2] for p in flat), w.get('dense', 1)
	width = math.ceil((max(p[0] for p in flat) - x0) * dense) + 2
	height = math.ceil((max(p[2] for p in flat) - z0) * dense) + 2 + STRIP
	own = {}
	for bay, g in enumerate(skin):
		rows, columns = len(g) - 1, len(g[0]) - 1
		for a in range(rows):
			for c in range(columns):
				at = [(a, c), (a, c + 1), (a + 1, c + 1), (a + 1, c)]
				q = [((g[i][j][0] - x0) * dense + 1, (g[i][j][2] - z0) * dense + 1) for i, j in at]
				for tri in ((0, 1, 2), (0, 2, 3)):
					(ax, ay), (bx, by), (dx, dy) = (q[i] for i in tri)
					va, vb, vd = ((at[i][1] / columns, at[i][0] / rows) for i in tri)
					area = (bx - ax) * (dy - ay) - (dx - ax) * (by - ay)
					if abs(area) < 1e-6:
						continue
					for y in range(max(0, math.floor(min(ay, by, dy) - 1)), int(min(height - STRIP - 1, max(ay, by, dy) + 1)) + 1):
						for x in range(max(0, math.floor(min(ax, bx, dx) - 1)), int(min(width - 1, max(ax, bx, dx) + 1)) + 1):
							px, py = x + 0.5, y + 0.5
							m = ((px - ax) * (dy - ay) - (dx - ax) * (py - ay)) / area
							n = ((bx - ax) * (py - ay) - (px - ax) * (by - ay)) / area
							e, o = min(m, n, 1 - m - n), own.get((x, y))
							if e > -0.35 and (not o or o[0] < e) and (e >= 0 or not o or o[0] < 0):
								own[x, y] = (e, bay, va[0] * (1 - m - n) + vb[0] * m + vd[0] * n, va[1] * (1 - m - n) + vb[1] * m + vd[1] * n)
	return {k: v[1:] for k, v in own.items()}, width, height


def pick(l):
	return max(0, min(4, math.floor(l + 0.5)))


def painting(w, kind, seed):
	"""What each texel is, for any hide to colour: ('m', shade), ('s', seam), ('b', bone) or ('t', dimmed); none where there's a hole."""
	own, width, height = laid(w)
	scale, out, last = w['fingers'][0], {}, len(w['fingers']) - 1
	for (x, y), (bay, u, v) in own.items():
		sail, u, v = bay == last, max(0, min(1, u)), max(0, min(1, v))
		side = min(u, 1 - u)
		length = scale * 0.5 if sail else w['fingers'][bay]
		gap = min((1 - u) * 40, u * 40, v * 30) if sail else side * v * length * 0.5
		# light runs out from the bones to the middle of each bay, in streaks along it
		l = 1.1 + min(1, gap / (scale * 0.13)) * 1.4 + (noise(u * 9 + bay * 17, v * 2.5, seed) - 0.5) * 1.7 + (noise(x / 5, y / 5, seed + 1) - 0.5) * 0.8
		if v < 0.16:
			l -= 1
		# veins: off each finger, slanting down to the free edge
		if abs((v * length / (scale * 0.16) + abs(u - 0.5) * 2.2 + noise(u * 3, v * 3 + bay * 5, seed + 2) * 0.5) % 1 - 0.5) > 0.455 and gap > 1.2:
			l -= 1.1
		tatter = spot(math.floor(u * max(5, math.floor((60 if sail else length * 0.5) / 3 + 0.5))) + bay * 31, 3, seed)
		edge = 1 - v
		if kind == 'kintsugi':
			torn = tatter * 0.085 + noise(u * 4 + bay * 9, 1, seed + 4) * 0.10
			if edge < torn and side >= 0.035 or v > 0.45 and gap > 4 and noise(x / 4.2, y / 4.2, seed + 6) > 0.86:
				continue
			c = ('t', 0) if edge < torn + 0.035 else ('m', pick(l))
			if v < 0.93 - torn and cells(x + 3 * noise(x / 6, y / 6, seed + 7), y + 3 * noise(x / 6, y / 6, seed + 8), seed, 25) < 1.15:
				c = ('s', min(2, math.floor(noise(x / 7, y / 7, seed + 3) * 3.4)))
		elif kind == 'stars':
			if edge < 0.03 + tatter * 0.045 and side > 0.06:
				continue
			c, r, band = ('m', pick(l + (noise(x / 16, y / 11, seed + 5) - 0.5) * 2.6)), spot(x, y, seed + 11), noise(x / 15 + y / 40, y / 9, seed + 12)
			if r > 0.985 - band * 0.035:
				c = ('s', 2)
			elif r > 0.95 - band * 0.05 and band > 0.5:
				c = ('s', 1)
			c = threads(x, y, seed, c)
		else:
			if edge < 0.02 + tatter * 0.06 and side > 0.06:
				continue
			c = ('d', 0) if edge < 0.09 + tatter * 0.03 else ('m', pick(l))
		out[x, y] = c
	for k in range(3):
		for r in range(2):
			for x in range(width):
				c = ('b', max(0, min(2, r + (spot(x >> 1, k, seed) > 0.62)))) if k < 2 else ('c', r)
				if k < 2 and kind == 'kintsugi' and spot(x >> 1, k + r * 3, seed + 40) > 0.965:
					c = ('s', 1)
				out[x, height - STRIP + k * 2 + r] = c
	return out, width, height


def threads(x, y, seed, c):
	"""Threads between the great star of each cell and its neighbours'."""
	g = 14
	i, j = x // g, y // g

	def star(p, q):
		return (p + 0.15 + 0.7 * spot(p, q, seed + 20)) * g, (q + 0.15 + 0.7 * spot(p, q, seed + 21)) * g
	for p in range(i - 1, i + 2):
		for q in range(j - 1, j + 2):
			a = star(p, q)
			if abs(x + 0.5 - a[0]) < 1 and abs(y + 0.5 - a[1]) < 1:
				c = ('s', 2)
			if spot(p, q, seed + 22) < 0.62:
				z = (1, 0) if spot(p, q, seed + 23) < 0.5 else (1 if spot(p, q, seed + 24) < 0.5 else -1, 1)
				b = star(p + z[0], q + z[1])
				e = b[0] - a[0], b[1] - a[1]
				t = max(0, min(1, ((x + 0.5 - a[0]) * e[0] + (y + 0.5 - a[1]) * e[1]) / (e[0] ** 2 + e[1] ** 2)))
				if math.hypot(x + 0.5 - a[0] - e[0] * t, y + 0.5 - a[1] - e[1] * t) < 0.52 and c != ('s', 2):
					c = ('s', 0)
	return c


def rgb(h):
	return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def body(species, name):
	return Image.open(ASSETS + 'textures/entity/dragon/%s/%s.png' % (species, name)).convert('RGBA')


def worn(colour, first, other):
	"""What {colour} of the first hide has become in the other: the colour of the spots nearest to it, at the same places."""
	near = sorted(first, key=lambda k: sum((a - b) ** 2 for a, b in zip(first[k][0], colour)))[:3]
	total = sum(first[k][1] for k in near)
	turned = [sum(other[k][i] * first[k][1] for k in near) / total for i in range(3)]
	base = [sum(first[k][0][i] * first[k][1] for k in near) / total for i in range(3)]
	return tuple(max(0, min(255, round(t + c - b))) for t, b, c in zip(turned, base, colour))


def match(a, b):
	"""The first hide's commonest colours with how common each is, and the mean colour of the same spots in another."""
	seen = {}
	step = max(1, a.width // 256)
	pa, pb = a.load(), b.load()
	for y in range(0, a.height, step):
		for x in range(0, a.width, step):
			if pa[x, y][3] and pb[x, y][3]:
				k = tuple(c >> 3 for c in pa[x, y][:3])
				s = seen.setdefault(k, [0] * 7)
				s[0] += 1
				for i in range(3):
					s[1 + i] += pa[x, y][i]
					s[4 + i] += pb[x, y][i]
	seen = {k: s for k, s in seen.items() if s[0] >= 6}
	return {k: (tuple(c / s[0] for c in s[1:4]), s[0]) for k, s in seen.items()}, {k: tuple(c / s[0] for c in s[4:7]) for k, s in seen.items()}


def glow(species, n):
	"""The seams' three colours from a marking sheet, dim to bright."""
	px = [p[:3] for p in body(species, 'marks_%d' % n).get_flattened_data() if p[3]]
	px.sort(key=sum)
	return [px[int(len(px) * s)] for s in (0.15, 0.55, 0.95)]


def main():
	for species, (wing, kind, seed, skin, bone, seam, tip) in SPECIES.items():
		with open(ASSETS + 'wings/%s.json' % wing) as f:
			drawn, width, height = painting(json.load(f), kind, seed)
		first = body(species, 'hide_0')
		dragon = ASSETS + 'textures/entity/dragon/' + species + '/'
		for n in range(4):
			a, b = match(first, body(species, 'hide_%d' % n))
			as_worn = (lambda c: c) if n == 0 else lambda c: worn(c, a, b)
			mem, bones, seams, end = [as_worn(rgb(c)) for c in skin], [as_worn(rgb(c)) for c in bone], [rgb(c) for c in seam], rgb(tip)
			if kind == 'kintsugi':
				end = as_worn(end)
			elif kind == 'hide':
				seams = [as_worn(c) for c in seams]
			claw = seams[2] if kind == 'kintsugi' else end
			colour = {'m': mem.__getitem__, 'b': bones.__getitem__, 's': seams.__getitem__, 'd': seams.__getitem__, 't': lambda i: end,
				'c': lambda i: claw if i else tuple(round(c * 0.8) for c in claw)}
			out = Image.new('RGBA', (width, height))
			for at, (k, i) in drawn.items():
				out.putpixel(at, colour[k](i) + (255,))
			out.save(dragon + 'wing_%d.png' % n, optimize=True)
		if kind == 'hide':
			continue
		for n in range(4):
			light, out = glow(species, n), Image.new('RGBA', (width, height))
			for (x, y), (k, i) in drawn.items():
				if k == 's':
					c = light[i]
					if species == 'aeolus' and n == 1:
						c = tuple(round(q * (0.7 + 0.15 * i)) for q in WINDS[(x // PATCH + y // PATCH) % 4])
					out.putpixel((x, y), c + (255,))
			out.save(dragon + 'wing_marks_%d.png' % n, optimize=True)
		print(species, width, height)


if __name__ == '__main__':
	main()

"""Paints the winged creatures' wings: the skin wings of the imps, manticores, bat horses, night horror, vampires and Skyward
Valors, the feathers of the winged horses and the Avian, and the Faerie's and Sprite's clear panes; and browns the Harpy.

The shapes are in assets/jaymoskingdoms/wings/<name>.json, which the game reads too (GrownWings, FeatherWings and PaneWings.java).
A skin is painted flat as in gen_dragon_wings.py, feathers and panes a column to each kind, `dense` texels to a model pixel.
All our own work.

The Harpy is the exception: the peak harpy's sheet (Mythos & Mortals, MIT) in the browns of a cliff bird, her skin and eyes kept.

Writes textures/entity/wings/<skin>.png, with valor_<design>_veins.png's white lines for a Valor's coating and the fae's _glow.png.
Run from kingdoms/:  python tools/gen_creature_wings.py
"""
import json
import math
import os

from PIL import Image

from gen_dragon_wings import ASSETS, STRIP, cells, laid, match, noise, pick, rgb, spot, worn

OUT = ASSETS + 'textures/entity/wings/'


def hide(wing, seed, mem, bone, seam, tip, **more):
	return dict(wing=wing, kind='hide', seed=seed, mem=mem, bone=bone, seam=seam, tip=tip, **more)


# skin: its wing, and its colours: skin (dark to light), bone (dark to light), the free edge's (or the cracks'), claws
SKINS = {
	'imp': hide('imp', 4, ['4f1414', '5c1719', '691b1e', '761f22', '862a2a'], ['3a1712', '4f1f18', '6b2a20'], ['3d0f10'], '241a18', ragged=1.5),
	'zombified_imp': hide('imp', 9, ['2c3a26', '37472d', '435436', '52643f', '617449'], ['2a2620', '3a352b', '52493a'], ['202b1c'], '241a18',
		ragged=3.2, holes=True),
	'manticore': hide('manticore', 12, ['3a0a06', '4b0d08', '5d120b', '70180f', '852015'], ['1a0a08', '2a0f0b', '43170f'], ['1c0705'], 'cfc7b4'),
	'bat_horse': hide('bat_horse', 17, ['241b1b', '302424', '3d2d2b', '4c3733', '60463f'], ['171213', '231b1c', '3b2f2e'], ['191214'], 'b9ab94', ragged=2.0),
	'vampire': hide('vampire', 31, ['1f0d12', '2a1017', '35141d', '421a24', '55222c'], ['0e0a0c', '171012', '241a1d'], ['17080c'], 'd8d2c2', ragged=2.4),
	'night_horror': hide('night_horror', 33, ['231a1f', '2f2329', '3c2d33', '4b3a40', '5f4b50'], ['55504f', '7b7674', 'a7a19c'], ['1b1317'], 'd8d2c2',
		ragged=2.4),
}
# the same wing on the same creature's other coats: the coats, and where their sheets are coloured as the wing was
COATS = {
	'manticore': ('moc/manticore', ('dark', 'blue', 'green'), (52, 178, 256, 256)),
	'night_horror': ('night_horror', ('pale', 'dusk', 'russet', 'ebon'), (0, 36, 64, 60)),
}
# a Valor's four designs, each in the look it was drawn for first (ValorWings.DESIGNS, Valor.Look); how see-through they all are
SEE = 0.82
VALOR = {
	'wyrm': ('lacquer', hide('valor_wyrm', 41, ['0c0c12', '121219', '191922', '22222d', '2e2e3c'], ['1b1b24', '2a2a38', '454560'], ['6a5aa8'], 'c9c4e6')),
	'notus': ('iron', hide('valor_notus', 42, ['3a3f47', '464c56', '555c68', '68707e', '848d9c'], ['2b2f36', '3a3f47', '5b626e'], ['2b2f36'], 'd9dde4')),
	'zephyrus': ('scale', hide('valor_zephyrus', 43, ['12251c', '183226', '1f3f30', '29513e', '37684f'], ['14261c', '203a2c', '35573f'], ['0f1f17'], '9fb98c',
		ragged=4, holes=True)),
	'eurus': ('stone', dict(wing='valor_eurus', kind='kintsugi', seed=3, mem=['4e4b48', '5b5855', '6e6b67', '827f7a', '9a968f'],
		bone=['5b5855', '827f7a', 'b2aea7'], seam=['e0a04a', 'f0bd68', 'ffdf9a'], tip='d9d4c9', crack=0.55)),
}
# the other looks: dark, light, and how much of SEE shows
LOOKS = {
	'iron': ('2a2e36', 'a0a8b6', 1.0), 'stone': ('3a352f', '9a9284', 1.0), 'scale': ('0e221a', '5e9e7a', 1.0), 'ash': ('403e3e', 'c4c0ba', 0.92),
	'haze': ('a04810', 'ffd880', 0.62), 'lacquer': ('050508', '606088', 1.0),
}
# feathers: shaft, edge, tip, arm, the vane's colours (dark to light), the coverts' (the vane's if none) and bars across them (or none)
FEATHERS = {
	'wonder_horse': dict(seed=5, col=['dde7ec', 'ebf2f5', 'f6fafc', 'ffffff'], shaft='c6d4dc', edge='b9c9d3', tip='f8fcff', arm='e8f1f5'),
	'avian': dict(seed=6, col=['5a4128', '70522f', '8a683c', 'a8824f'], shaft='3d2b19', edge='3a2918', tip='efe3c8', bar='4a3520', arm='c29a5e',
		cov=['a47c48', 'bb9259', 'cfa96f', 'e0c08a']),
}
# panes: each one's outline, and the colours from root to tip, the veins' and the rim's
PANES = {
	'faerie': dict(seed=7, shapes=['fore', 'hind'], hue=[(240, 140, 205), (170, 120, 225), (252, 226, 160)], vein='7a3f9e', rim='5a2f86', glow='ffd2fa'),
	'sprite': dict(seed=8, shapes=['fly'] * 3, hue=[(130, 225, 200), (150, 215, 240), (235, 255, 225)], vein='3d8f86', rim='2f766f', glow='c8fff0'),
}
MEM, BONE, EDGE = (0.12, 0.22, 0.34, 0.48, 0.68), (0.02, 0.14, 0.42), 0.0


def shape(name):
	"""The wing's shape, its skin moved to where it lies before the wing is tilted up a back (GrownWings.turned)."""
	with open(ASSETS + 'wings/%s.json' % name) as f:
		w = json.load(f)
	if w['tilt']:
		t = math.radians(w['tilt'])
		o, c, s = w['shoulder'], math.cos(t), math.sin(t)
		for n in ('spine', 'hip'):
			y, z = w[n][1] - o[1], w[n][2] - o[2]
			w[n] = [w[n][0], o[1] + y * c - z * s, o[2] + y * s + z * c]
	return w


def paint(s):
	"""The skin's texels: {(x, y): (colour, which)}, which being a vein, a bone or neither; and the painting's size."""
	w, seed = shape(s['wing']), s['seed']
	own, width, height = laid(w)
	mem, bone, seam, tip = [rgb(c) for c in s['mem']], [rgb(c) for c in s['bone']], [rgb(c) for c in s['seam']], rgb(s['tip'])
	scale, last, out = w['fingers'][0], len(w['fingers']) - 1, {}
	for (x, y), (bay, u, v) in own.items():
		sail, u, v = bay == last, max(0, min(1, u)), max(0, min(1, v))
		side, edge, which = min(u, 1 - u), 1 - v, ''
		length = scale * 0.5 if sail else w['fingers'][bay]
		gap = min((1 - u) * 40, u * 40, v * 30) if sail else side * v * length * 0.5
		l = 1.1 + min(1, gap / (scale * 0.13)) * 1.4 + (noise(u * 9 + bay * 17, v * 2.5, seed) - 0.5) * 1.7 + (noise(x / 5, y / 5, seed + 1) - 0.5) * 0.8
		if v < 0.16:
			l -= 1
		if abs((v * length / (scale * 0.16) + abs(u - 0.5) * 2.2 + noise(u * 3, v * 3 + bay * 5, seed + 2) * 0.5) % 1 - 0.5) > 0.455 and gap > 1.2:
			l, which = l - 1.1, 'vein'
		tatter = spot(math.floor(u * max(5, math.floor((60 if sail else length * 0.5) / 3 + 0.5))) + bay * 31, 3, seed)
		c = mem[pick(l)]
		if s['kind'] == 'kintsugi':
			which, torn = '', tatter * 0.085 + noise(u * 4 + bay * 9, 1, seed + 4) * 0.10
			if edge < torn and side >= 0.035 or v > 0.45 and gap > 4 and noise(x / 4.2, y / 4.2, seed + 6) > 0.86:
				continue
			if edge < torn + 0.035:
				c = tip
			if v < 0.93 - torn and cells(x + 3 * noise(x / 6, y / 6, seed + 7), y + 3 * noise(x / 6, y / 6, seed + 8), seed, 25) < 1.15 * s['crack']:
				c, which = seam[min(2, math.floor(noise(x / 7, y / 7, seed + 3) * 3.4))], 'vein'
		else:
			ragged = s.get('ragged', 1)
			if edge < 0.02 * ragged + (tatter * 0.06 + (noise(u * 5 + bay * 9, 1, seed + 4) * 0.05 if ragged > 1 else 0)) * ragged and side > 0.05:
				continue
			if s.get('holes') and v > 0.4 and gap > 1.5 * w['dense'] and noise(x / 3.4, y / 3.4, seed + 6) > 0.84:
				continue
			if edge < 0.09 + tatter * 0.03:
				c = seam[0]
		out[x, y] = c, which
	claw = seam[2] if s['kind'] == 'kintsugi' else tip
	for k in range(3):
		for r in range(2):
			for x in range(width):
				c = bone[max(0, min(2, r + (spot(x >> 1, k, seed) > 0.62)))] if k < 2 else claw if r else tuple(math.floor(q * 0.8 + 0.5) for q in claw)
				if k < 2 and s['kind'] == 'kintsugi' and spot(x >> 1, k + r * 3, seed + 40) > 0.965:
					c = seam[1]
				out[x, height - STRIP + k * 2 + r] = c, 'bone'
	return out, width, height


def save(name, texels, width, height, see=1.0):
	out = Image.new('RGBA', (width, height))
	for at, (c, _) in texels.items():
		out.putpixel(at, c + (round(255 * see),))
	out.save(OUT + name + '.png', optimize=True)


def blend(a, b, t):
	return '%02x%02x%02x' % tuple(max(0, min(255, round(p + (q - p) * t))) for p, q in zip(rgb(a), rgb(b)))


def looked(skin, look):
	"""A Valor's wing in another look: the look's own dark and light, with Eurus's gold left in its cracks."""
	dark, light, _ = LOOKS[look]
	out = dict(skin, mem=[blend(dark, light, t) for t in MEM], bone=[blend(dark, light, t) for t in BONE], tip=blend(light, 'ffffff', 0.5))
	if skin['kind'] == 'hide':
		out['seam'] = [blend(dark, light, EDGE)]
	return out


def near(x):
	return math.floor(x + 0.5)


def feathers(name, s):
	"""One column to each kind of feather (FeatherWings' own order), its root at the top, and a strip of bare arm at the right."""
	with open(ASSETS + 'wings/%s.json' % name) as f:
		w = json.load(f)
	p, q, t, seed = w['pri'], w['sec'], w['ter'], s['seed']
	kinds = [('p', p['w'], p['len'])] * 2 + [('s', q['w'], q['len'])] * 2 + [('t', t['w'], t['len'])] + [('c', q['w'] * 1.05, q['len'] * 0.56)] * 2 \
		+ [('c', q['w'] * 1.05, q['len'] * 0.36)]
	columns, x0 = [], 1
	for kind, wide, long in kinds:
		columns.append((kind, x0, max(3, near(wide * w['dense'])), near(long * w['dense'])))
		x0 += columns[-1][2] + 1
	width, height = x0 + 5, max(c[3] for c in columns) + 2
	vane, covert = [rgb(c) for c in s['col']], [rgb(c) for c in s.get('cov', s['col'])]
	shaft, edge, tip, arm, bar, out = rgb(s['shaft']), rgb(s['edge']), rgb(s['tip']), rgb(s['arm']), rgb(s['bar']) if 'bar' in s else None, {}
	for n, (kind, x0, wide, long) in enumerate(columns):
		middle, over, colours = (wide - 1) / 2, kind == 'c', covert if kind == 'c' else vane
		for y in range(long):
			t, left, point = (y + 0.5) / long, long - y - 0.5, wide * (1.3 if kind == 'p' else 0.75)
			half = wide / 2 * math.sqrt(max(0, 1 - (1 - left / point) ** 2)) if left < point else wide / 2 * (0.7 if y < 2 and not over else 1)
			for x in range(wide):
				o = abs(x - middle)
				if o > half + 0.05:
					continue
				l = (1.2 if over else 1) + t * 1.3 + (noise(x * 0.9 + n * 9, y / 4, seed) - 0.5) * 1.5 + (0.35 if x < middle else -0.25)
				c = colours[max(0, min(3, near(l)))]
				if bar and not over and (y + o * 0.7) % (6 if kind == 'p' else 5) < 1.4 and 0.18 < t < 0.86:
					c = bar
				if half - o < 0.75 and not over:
					c = edge
				if over and (half - o < 0.75 or left < 1.6):
					c = edge if left < 1.6 else colours[1]
				if left < (long * 0.14 if kind == 'p' else 1.9) and not over and half - o >= 0.75:
					c = bar if kind == 'p' and bar else tip
				if o < 0.55 and t < 0.92 and not (over and wide < 5):
					c = shaft
				out[x0 + x, y + 1] = c + (255,)
	for y in range(height):
		for x in range(x0 + wide + 1, width):
			v = 0.88 + 0.2 * noise(x, y / 2, seed + 5)
			out[x, y] = tuple(min(255, near(c * v)) for c in arm) + (255,)
	return out, width, height


def panes(name, s):
	"""One column to each pane, its root at the top and its leading edge at the left; and what glows on them in the dark."""
	with open(ASSETS + 'wings/%s.json' % name) as f:
		w = json.load(f)
	hue, vein, rim, seed, x0, out, glow = s['hue'], rgb(s['vein']), rgb(s['rim']), s['seed'], 1, {}, {}
	for i, (pane, shape) in enumerate(zip(w['panes'], s['shapes'])):
		wide, long, fly = near(pane['w'] * w['dense']), near(pane['len'] * w['dense']), shape == 'fly'

		# the outline: the leading edge near straight, the back one full (a butterfly's) or slim (a dragonfly's)
		def lead(t):
			if fly:
				return 0.28 - 0.16 * math.sin(math.pi * min(1, t * 1.05)) * 0.9
			return 0.30 - 0.28 * math.sin(math.pi * 0.5 * min(1, t * 1.5)) if shape == 'fore' else 0.28 - 0.16 * math.sin(math.pi * t)

		def back(t):
			r = math.sqrt(max(0, 1 - ((t - 0.86) / 0.14) ** 2)) if t > 0.86 else 1
			b = 0.36 + 0.58 * math.sin(math.pi * 0.5 * min(1, t * 1.7)) ** 0.9 if fly else 0.36 + 0.56 * t ** 0.75 + 0.07 * math.sin(t * 19) if shape == 'fore' \
				else 0.34 + 0.60 * math.sin(math.pi * 0.62 * t + 0.1) + 0.05 * math.sin(t * 17)
			return lead(t) + (min(0.99, b) - lead(t)) * r

		def inside(x, y):
			t, u = (y + 0.5) / long, (x + 0.5) / wide
			return 0 < t < 1 and max(0, lead(t)) <= u <= back(t)
		for y in range(long):
			for x in range(wide):
				if not inside(x, y):
					continue
				t, u = (y + 0.5) / long, (x + 0.5) / wide
				z = (u - lead(t)) / max(0.01, back(t) - lead(t))
				g = max(0, t * 1.5 + (noise(x / 5, y / 6, seed + i) - 0.5) * 0.5)
				a, b, f = hue[min(2, math.floor(g))], hue[min(2, math.floor(g) + 1)], g % 1
				c, clear, lit = tuple(near(p * (1 - f) + q * f) for p, q in zip(a, b)), 96 if fly else 128, False
				# veins fan from the root, with cross veins making cells toward the back edge
				if abs((z * (3 if fly else 4) + 0.5 + t * 0.25) % 1 - 0.5) < 0.5 * (4 if fly else 5) / wide and t > 0.05:
					c, clear, lit = vein, 170, True
				elif abs((t * (7 if fly else 5) + z * 0.8 + math.floor(z * 4) % 2 * 0.5) % 1 - 0.5) < 0.55 * (7 if fly else 5) / long and z > 0.25:
					c, clear = vein, 130
				if not (inside(x - 1, y) and inside(x + 1, y) and inside(x, y + 1) and inside(x, y - 1)):
					c, clear, lit = rim, 225, False
				elif not fly and t > 0.74 and z > 0.6 and noise(x / 2.5, y / 2.5, seed + 9) > 0.55:
					c, clear, lit = (255, 246, 225), 190, True
				out[x0 + x, y + 1] = c + (clear,)
				if lit:
					glow[x0 + x, y + 1] = rgb(s['glow']) + (150,)
		x0 += wide + 1
	height = max(near(p['len'] * w['dense']) for p in w['panes']) + 2
	return out, glow, x0, height


def plain(name, texels, width, height):
	out = Image.new('RGBA', (width, height))
	for at, c in texels.items():
		out.putpixel(at, c)
	out.save(OUT + name + '.png', optimize=True)


# a harpy's browns by how light the peak harpy's grey was there, and her gold's
BROWN = [(20, '2c1a10'), (50, '5a361f'), (75, '84532f'), (100, 'a87343'), (130, 'd8b184'), (165, 'eed3ad'), (255, 'fff4e2')]
GILT = [(40, '8a6420'), (90, 'b8913f'), (130, 'd6b45c')]


def along(stops, at):
	"""The colour a way along a run of them."""
	at = max(stops[0][0], min(stops[-1][0], at))
	for (a, from_), (b, to) in zip(stops, stops[1:]):
		if at <= b:
			return tuple(p + (q - p) * (at - a) / (b - a) for p, q in zip(rgb(from_), rgb(to)))


def harpy():
	sheet = Image.open(ASSETS + 'textures/entity/mythos/peak_harpy.png').convert('RGBA')
	px = sheet.load()
	for y in range(sheet.height):
		for x in range(sheet.width):
			r, g, b, a = px[x, y]
			light, blue = (r + g + b) / 3.0, b > r + 6
			vivid = max(r, g, b) - min(r, g, b) > 75 or blue and light < 70
			if blue and light >= 70:
				c = (92, 52, 30)
			elif vivid:
				c = along(GILT, light) if r > 150 and g < 150 and b < 90 else (r, g, b)
			else:
				c = along(BROWN, light)
			px[x, y] = tuple(int(v) for v in c) + (a,)
	sheet.save(ASSETS + 'textures/entity/creatures/harpy.png')


def main():
	os.makedirs(OUT, exist_ok=True)
	harpy()
	for name, skin in SKINS.items():
		save(name, *paint(skin))
	for name, (sheet, coats, box) in COATS.items():
		first = Image.open(ASSETS + 'textures/entity/%s.png' % sheet).convert('RGBA').crop(box)
		for coat in coats:
			a, b = match(first, Image.open(ASSETS + 'textures/entity/%s_%s.png' % (sheet, coat)).convert('RGBA').crop(box))
			turned = {n: ['%02x%02x%02x' % worn(rgb(c), a, b) for c in SKINS[name][n]] for n in ('mem', 'bone', 'seam')}
			print(name, coat, turned)
			save(name + '_' + coat, *paint(dict(SKINS[name], **turned)))
	for design, (first, skin) in VALOR.items():
		for look in LOOKS:
			save('valor_%s_%s' % (design, look), *paint(skin if look == first else looked(skin, look)), SEE * LOOKS[look][2])
		texels, width, height = paint(skin)
		save('valor_%s_veins' % design, {k: ((255, 255, 255), '') for k, (_, which) in texels.items() if which}, width, height)
	for name, s in FEATHERS.items():
		plain(name, *feathers(name, s))
	for name, s in PANES.items():
		out, glow, width, height = panes(name, s)
		plain(name, out, width, height)
		plain(name + '_glow', glow, width, height)


if __name__ == '__main__':
	main()

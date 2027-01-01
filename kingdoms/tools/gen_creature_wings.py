"""Paints the winged creatures' wings: the skin wings of the imps, manticores, night horror, vampires and Skyward Valors.

The shapes are in assets/jaymoskingdoms/wings/<name>.json, which the game reads too (GrownWings.java); each is painted flat as in
gen_dragon_wings.py, `dense` texels to a model pixel. All our own work.

Writes textures/entity/wings/<skin>.png, and wings_<design>_veins.png's white lines for a Valor's coating beside them.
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


def main():
	os.makedirs(OUT, exist_ok=True)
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


if __name__ == '__main__':
	main()

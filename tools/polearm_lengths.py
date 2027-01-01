"""Polearm lengths in hand (Andy, 2026-12-17: "standardize ... polearm length on anything that looks like this").

Every pole weapon is drawn in the hand at its kind's length (blocks, tip to butt): spears, pikes and lances
SPEAR, the axe- and blade-headed polearms HAFTED, staves and the twinblade STAFF, the thick-headed harpoons HARPOON
and the whaler's own WHALING.
The script measures each in-hand model as it is drawn (a flat sprite by its opaque pixels' diagonal, a cube model by its
two furthest corners, since one may be drawn corner to corner like a sprite) and scales its third- and first-person
display to the length about the middle of the fist, so the hand keeps hold of the same point of the shaft.

    python3 tools/polearm_lengths.py            # report today's lengths
    python3 tools/polearm_lengths.py --write    # set them

WeaponMod's halberds have no model of ours: --write copies its jar's models (MIT) into the held_3d pack first,
from the jar given with --weaponmod-jar. Measuring a model whose textures live in another jar (WeaponMod's, vanilla's)
needs them unpacked under /tmp/wm/assets and /tmp/vanilla/assets.
"""
import argparse, copy, glob, itertools, json, math, os, sys, zipfile

SPEAR, HAFTED, STAFF, HARPOON, WHALING = 3.0, 2.6, 2.3, 2.5, 1.8
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'blockbench'))
from display import GRIP_ANCHOR
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(ROOT, 'src/main/resources/assets')
H = os.path.join(ROOT, 'src/main/resources/resourcepacks/held_3d/assets')
K = os.path.join(ROOT, 'kingdoms/src/main/resources/assets')
METALS = ['wooden', 'stone', 'iron', 'golden', 'diamond', 'netherite']
WM = ['wood', 'stone', 'copper', 'iron', 'gold', 'diamond', 'netherite']

# vanilla's own parents' hand displays (26.3), for a model that leaves them to its parent
PARENTS = {
	'minecraft:item/handheld': {
		'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
		'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
		'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
		'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
	},
	'minecraft:item/generated': {
		'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': [0, 3, 1], 'scale': [0.55, 0.55, 0.55]},
		'thirdperson_lefthand': {'rotation': [0, 0, 0], 'translation': [0, 3, 1], 'scale': [0.55, 0.55, 0.55]},
		'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
		'firstperson_lefthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
	},
}
PARENTS['item/handheld'] = PARENTS['minecraft:item/handheld']
PARENTS['item/generated'] = PARENTS['minecraft:item/generated']
HANDS = ['thirdperson_righthand', 'thirdperson_lefthand', 'firstperson_righthand', 'firstperson_lefthand']


def table():
	"""(model file, length) for every pole weapon's in-hand model."""
	rows = []
	a = f'{P}/jaymospowers/models/item/armory'
	for m in METALS:
		rows.append((f'{a}/{m}_lance.json', SPEAR))
		rows.append((f'{a}/{m}_glaive.json', HAFTED))
		rows.append((f'{a}/{m}_war_scythe.json', HAFTED))
	for n in ['huntsmans_spear', 'leaf_spear', 'bronze_leaf_spear', 'primitive_spear_in_hand', 'pitchfork']:
		rows.append((f'{a}/{n}.json', SPEAR))
	rows.append((f'{a}/harpoon.json', HARPOON))
	rows.append((f'{a}/bec_de_corbin.json', HAFTED))
	rows.append((f'{a}/twinblade.json', STAFF))
	for m in ['wooden', 'iron']:
		rows.append((f'{a}/{m}_quarterstaff.json', STAFF))
	rows.append((f'{P}/jaymospowers/models/item/tinkering/pike_tool.json', SPEAR))
	rows.append((f'{K}/jaymoskingdoms/models/item/harpoon.json', HARPOON))
	rows.append((f'{K}/jaymoskingdoms/models/item/whaling_harpoon.json', WHALING))
	rows.append((f'{P}/minecraft/models/item/spear_in_hand.json', SPEAR))
	j = f'{H}/jaymospowers/models/item/held_3d/jmb'
	rows.append((f'{j}/glaive_template.json', HAFTED))
	for f in sorted(glob.glob(f'{j}/*quarterstaff*.json')):
		rows.append((f, STAFF))
	for w in WM:
		rows.append((f'{H}/weaponmod/models/item/spear.{w}.json', SPEAR))
		rows.append((f'{H}/weaponmod/models/item/halberd.{w}.json', HAFTED))
		rows.append((f'{H}/weaponmod/models/item/halberd.{w}_state.json', HAFTED))
	return rows


def texture_file(ref, near):
	ns, path = ref.split(':') if ':' in ref else ('minecraft', ref)
	for base in (P, K, H, '/tmp/wm/assets', '/tmp/vanilla/assets'):
		f = f'{base}/{ns}/textures/{path}.png'
		if os.path.exists(f):
			return f
	return None


def model_file(ref):
	ns, path = ref.split(':') if ':' in ref else ('minecraft', ref)
	for base in (P, K, H, '/tmp/wm/assets'):
		f = f'{base}/{ns}/models/{path}.json'
		if os.path.exists(f):
			return f
	return None


def resolved(m):
	"""The model's elements, textures and hand displays, its parents' filled in."""
	out = {'display': {}, 'textures': {}, 'elements': None}
	chain = [m]
	while 'parent' in chain[-1]:
		par = chain[-1]['parent']
		if par in PARENTS:
			out['display'].update(copy.deepcopy(PARENTS[par]))
			break
		f = model_file(par)
		if not f:
			break
		chain.append(json.load(open(f)))
	for c in reversed(chain):
		out['display'].update(copy.deepcopy(c.get('display', {})))
		out['textures'].update(c.get('textures', {}))
		if c.get('elements'):
			out['elements'] = c['elements']
	return out


def far_apart(elements):
	"""The two furthest corners of a cube model's boxes (model pixels). A box's own turn is left out: only small parts have one."""
	corners = {c for e in elements for c in itertools.product(*zip(e['from'], e['to']))}
	return max(math.dist(a, b) for a, b in itertools.combinations(corners, 2))


def length(m):
	"""How long the model is drawn in the right hand in third person (blocks), or None."""
	from PIL import Image
	r = resolved(m)
	s = r['display'].get('thirdperson_righthand', {}).get('scale', [1, 1, 1])
	if r['elements']:
		return far_apart(r['elements']) / 16 * max(s)
	best = 0.0
	for k, ref in r['textures'].items():
		if not k.startswith('layer'):
			continue
		f = texture_file(ref, None)
		if not f:
			continue
		im = Image.open(f).convert('RGBA')
		box = im.getbbox()
		if box:
			best = max(best, math.hypot(box[2] - box[0], box[3] - box[1]) / im.size[0] * max(s[0], s[1]))
	return best or None


def tinker_pike_layers(m):
	"""The pike tool model holds no layers of its own: measure it with the iron head and handle laid over each other."""
	m = copy.deepcopy(m)
	m.setdefault('textures', {})
	m['textures']['layer0'] = 'jaymospowers:item/tinkering/pike/handle_iron'
	m['textures']['layer1'] = 'jaymospowers:item/tinkering/pike/head_iron'
	return m


def set_length(m, now, want):
	r = resolved(m)
	ratio = want / now
	disp = m.setdefault('display', {})
	for hand in HANDS:
		# (a hand with no display anywhere is drawn as the model stands: scale 1)
		d = copy.deepcopy(disp.get(hand) or r['display'].get(hand) or {})
		d['scale'] = [round(v * ratio, 3) for v in d.get('scale', [1, 1, 1])]
		if 'translation' in d:
			fist = GRIP_ANCHOR[hand.split('_')[0]]
			d['translation'] = [round(a + (v - a) * ratio, 3) for a, v in zip(fist, d['translation'])]
		disp[hand] = d
	return ratio


def copy_halberds(jar):
	z = zipfile.ZipFile(jar)
	for w in WM:
		for n in (f'halberd.{w}', f'halberd.{w}_state'):
			dst = f'{H}/weaponmod/models/item/{n}.json'
			if not os.path.exists(dst):
				os.makedirs(os.path.dirname(dst), exist_ok=True)
				open(dst, 'wb').write(z.read(f'assets/weaponmod/models/item/{n}.json'))


def main():
	ap = argparse.ArgumentParser()
	ap.add_argument('--write', action='store_true')
	ap.add_argument('--weaponmod-jar')
	a = ap.parse_args()
	if a.write and a.weaponmod_jar:
		copy_halberds(a.weaponmod_jar)
	for f, want in table():
		if not os.path.exists(f):
			print(f'missing  {os.path.relpath(f, ROOT)}')
			continue
		m = json.load(open(f))
		measured = tinker_pike_layers(m) if f.endswith('pike_tool.json') else m
		if f.endswith('minecraft/models/item/spear_in_hand.json'):
			# each spear's in-hand model sets its own texture: measure with the iron one (all are the same shape)
			measured = dict(m, textures={'layer0': 'minecraft:item/iron_spear_in_hand'})
		now = length(measured)
		if not now:
			print(f'unmeasured {os.path.relpath(f, ROOT)}')
			continue
		line = f'{now:5.2f} -> {want:4.2f}  {os.path.relpath(f, ROOT)}'
		if a.write and abs(now - want) > 0.03:
			ratio = set_length(m, now, want)
			text = json.dumps(m, indent='\t' if '\t' in open(f).read()[:200] else 2)
			open(f, 'w').write(text + '\n')
			line += f'  (x{ratio:.2f})'
		print(line)


if __name__ == '__main__':
	main()

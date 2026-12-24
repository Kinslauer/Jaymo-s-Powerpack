"""
The armour and arms the towns' iron golems wear (GolemGear, drawn by the client's GolemGearLayer): nine sets, one for
each kind of town, put together from models and textures the pack already ships. Nothing here is painted: each set's
sheet is its pieces' own textures stacked one under another, and each piece's cubes are its own, sized up and moved
from a person's bones onto an iron golem's.

Where the pieces come from:
* frontier_*: Frontier Armaments by cleannrooster (MIT, licenses/frontier-armaments-MIT.txt);
* reverent_warplate, kintsugi_armour, primal_visage: eanncrod's, Blockbench Workshop (CC BY 4.0, textures/entity/bb/CREDITS.txt);
* heraldry_*, vigil_plate: our own (gen_heraldry_armour.py, gen_fortress_knight.py);
* jaymospowers held_3d/jmb/*: JMB's Better Weapons by jmb19905 (MIT); the forge hammers: Frontier Armaments (MIT);
  the longsword, claymore and shields: our own.
* the chapel hammer: Marium's Soulslike Weaponry's Kirkhammer (CC0).
Lanterns, chains, bells, the reveler's keg, bark, moss and the earth golem's stones are drawn at run time with the
game's own textures, so no file of the game's is copied here: a bone says which with @<name> (GAME below, and
GolemGearLayer.GAME).

Writes assets/jaymoskingdoms/bbmodels/golem_gear_<set>.json and textures/entity/bb/golem_gear_<set>.png. A bone is named
<piece>[~<variant>].<golem bone>[.dye][@<game texture>]: a golem wears one variant of a piece that has any (GolemGear.Kind
says how many), .dye is cloth the realm's colour tints, and the quads are in the golem bone's own space, about the hand's grip
for what is held.

Run from the project root: python3 kingdoms/tools/gen_golem_gear.py   (needs Pillow and numpy)
"""
import json
import math
import os

import numpy as np
from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')) + '/'
KINGDOMS = ROOT + 'kingdoms/src/main/resources/assets/jaymoskingdoms/'
SPACES = {
	'jaymospowers': [ROOT + 'src/main/resources/resourcepacks/held_3d/assets/jaymospowers/', ROOT + 'src/main/resources/assets/jaymospowers/'],
	'jaymoskingdoms': [KINGDOMS],
}

# An iron golem's bones: where each turns, in the model's space (y down, the ground at 24).
PIVOTS = {'head': (0, -7, -2), 'body': (0, -7, 0), 'right_arm': (0, -7, 0), 'left_arm': (0, -7, 0), 'right_leg': (-4, 11, 0), 'left_leg': (5, 11, 0)}

# A person's part -> the golem's: (golem bone, a point on the person, the same point on the golem, scale).
FIT = {
	'armorHead': ('head', (0, 0, 0), (0, -9.6, -3.5), (1.1, 1.22, 1.1)),
	'visor': ('head', (0, 0, 0), (0, -9.6, -3.5), (1.1, 1.22, 1.1)),
	'armorBody': ('body', (0, 0, 0), (0, -9.2, -0.5), (2.3, 1.1, 2.75)),
	'armorWaist': ('body', (0, 12, 0), (0, 5.0, -0.5), (1.95, 1.15, 1.8)),
	'armorRightArm': ('right_arm', (-6, 0, 0), (-11.2, -9.8, 0), (1.55, 1.75, 1.75)),
	'armorLeftArm': ('left_arm', (6, 0, 0), (11.2, -9.8, 0), (1.55, 1.75, 1.75)),
	'armorRightLeg': ('right_leg', (-2, 24, 0), (-4.5, 24, -0.5), (1.55, 1.33, 1.35)),
	'armorLeftLeg': ('left_leg', (2, 24, 0), (4.5, 24, -0.5), (1.55, 1.33, 1.35)),
}
FIT['cape'] = FIT['armorBody']
FIT['seg'] = FIT['seg2'] = FIT['bone'] = FIT['armorBody']
FIT['hat'] = FIT['armorHead']
FIT['armorRightBoot'] = FIT['armorRightLeg']
FIT['armorLeftBoot'] = FIT['armorLeftLeg']

HAND = {'right_arm': (-11, 18.5, -1), 'left_arm': (11, 18.5, -1)}


# The game's own textures some bones are drawn with.
GAME = {
	'lantern': 'block/lantern', 'chain': 'block/iron_chain', 'keg': 'block/barrel_side', 'keg_top': 'block/barrel_top', 'bell': 'entity/bell/bell_body',
	'bark': 'block/spruce_log', 'moss': 'block/moss_block', 'stone': 'block/mossy_cobblestone', 'mud': 'block/packed_mud'}


def turn(rx, ry, rz):
	c, s = math.cos, math.sin
	x = np.array([[1, 0, 0], [0, c(rx), -s(rx)], [0, s(rx), c(rx)]])
	y = np.array([[c(ry), 0, s(ry)], [0, 1, 0], [-s(ry), 0, c(ry)]])
	z = np.array([[c(rz), -s(rz), 0], [s(rz), c(rz), 0], [0, 0, 1]])
	return z @ y @ x


def degrees(x, y, z):
	return turn(math.radians(x), math.radians(y), math.radians(z))


def worn(name):
	"""A baked worn model's quads by bone, in the wearer's space: {bone: [4 corners of x, y, z, u, v]}."""
	with open(KINGDOMS + 'bbmodels/' + name + '.json') as f:
		model = json.load(f)
	placed, out = [], {}
	for bone in model['bones']:
		r, p = turn(*bone['rot']), np.array(bone['pivot'], float)
		if bone['parent'] >= 0:
			pr, pp = placed[bone['parent']]
			p, r = pr @ p + pp, pr @ r
		placed.append((r, p))
		for quad in bone['quads']:
			v = np.array(quad[:20], float).reshape(4, 5)
			v[:, :3] = v[:, :3] @ r.T + p
			out.setdefault(bone['name'], []).append(v)
	return out


def find(what, kind, ext):
	space, path = what.split(':')
	for base in SPACES.get(space, []):
		if os.path.exists(base + kind + '/' + path + ext):
			return base + kind + '/' + path + ext
	raise FileNotFoundError(what)


def held(name):
	"""An item model's quads by texture, y down, its middle at the origin."""
	model, at = {}, name
	while at and ':' in at and not at.startswith('minecraft:'):
		with open(find(at, 'models', '.json')) as f:
			j = json.load(f)
		textures = {**j.pop('textures', {}), **model.get('textures', {})}
		model = {**j, **model, 'textures': textures}
		at = j.get('parent')
	out = {}
	for e in model['elements']:
		(x0, y0, z0), (x1, y1, z1) = e['from'], e['to']
		r, o = np.eye(3), np.zeros(3)
		if 'rotation' in e:
			rot = e['rotation']
			o = np.array(rot['origin'], float)
			r = degrees(*[rot['angle'] if rot['axis'] == a else 0 for a in 'xyz']) if 'axis' in rot else degrees(*[rot.get(a, 0) for a in 'xyz'])
		corners = {
			'north': [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)], 'south': [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
			'west': [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)], 'east': [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
			'up': [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], 'down': [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)]}
		for side, face in e['faces'].items():
			u0, v0, u1, v1 = [c / 16 for c in face['uv']]
			uv = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
			k = face.get('rotation', 0) // 90
			uv = [uv[(i - k) % 4] for i in range(4)]
			texture = face['texture']
			while texture.startswith('#'):
				texture = model['textures'][texture[1:]]
			p = (np.array(corners[side], float) - o) @ r.T + o - 8
			p[:, 1:] *= -1
			out.setdefault(texture, []).append(np.hstack([p, np.array(uv)]))
	return out


def box(x, y, z, w, h, d, uv):
	"""A box's six faces, y down; uv: {side: (u0, v0, u1, v1)} (0 to 1), 'side' for the four sides."""
	x1, y1, z1 = x + w, y + h, z + d
	corners = {
		'north': [(x1, y, z), (x, y, z), (x, y1, z), (x1, y1, z)], 'south': [(x, y, z1), (x1, y, z1), (x1, y1, z1), (x, y1, z1)],
		'west': [(x, y, z), (x, y, z1), (x, y1, z1), (x, y1, z)], 'east': [(x1, y, z1), (x1, y, z), (x1, y1, z), (x1, y1, z1)],
		'up': [(x, y, z), (x1, y, z), (x1, y, z1), (x, y, z1)], 'down': [(x, y1, z1), (x1, y1, z1), (x1, y1, z), (x, y1, z)]}
	out = []
	for side, p in corners.items():
		u0, v0, u1, v1 = uv.get(side, uv.get('side'))
		out.append(np.hstack([np.array(p, float), np.array([(u0, v0), (u1, v0), (u1, v1), (u0, v1)])]))
	return out


# ---- the sets -----------------------------------------------------------------------------------------------------------

class Gear:
	def __init__(self, name):
		self.name, self.bones, self.sheets, self.grips = name, {}, [], {}

	def sheet(self, path):
		if path not in self.sheets:
			self.sheets.append(path)
		return self.sheets.index(path)

	def add(self, piece, bone, quads, sheet, dye=False):
		self.bones.setdefault(piece + '.' + bone + ('.dye' if dye else ''), []).extend((sheet, q) for q in quads)

	def wear(self, piece, model, bones, finish=None, grow=1.0, dye=False, up=0.0):
		"""``bones`` of a worn ``model`` (its ``finish``'s texture), on the golem's own."""
		found = worn(model)
		sheet = self.sheet(KINGDOMS + 'textures/entity/bb/' + (finish or model) + '.png')
		for name in bones.split():
			if name not in found:
				raise KeyError(model + ' has no ' + name + ', only ' + ' '.join(found))
			bone, a, b, s = FIT[name]
			quads = []
			for q in found[name]:
				q = q.copy()
				q[:, :3] = (q[:, :3] - np.array(a)) * np.array(s) * grow + np.array(b) - (0, up, 0)
				quads.append(q)
			self.add(piece, bone, quads, sheet, dye)
		return self

	def game(self, piece, bone, texture, quads):
		"""Quads drawn with one of the game's own textures (GAME)."""
		self.bones.setdefault(piece + '.' + bone + '@' + texture, []).extend((None, q) for q in quads)
		return self

	def hold(self, piece, bone, model, grip, tip, scale, lean=40.0, roll=0.0, at=None):
		"""An item model held in a golem's hand: its ``grip`` in the fist, its ``tip`` up and ``lean`` degrees forward."""
		along = np.array(tip, float) - np.array(grip, float)
		along /= np.linalg.norm(along)
		up = np.array([0.0, -1.0, 0.0])
		axis, dot = np.cross(along, up), float(along @ up)
		k = np.array([[0, -axis[2], axis[1]], [axis[2], 0, -axis[0]], [-axis[1], axis[0], 0]])
		r = np.eye(3) + k + k @ k / (1 + dot) if dot > -0.999 else degrees(180, 0, 0)
		r = degrees(lean, 0, 0) @ degrees(0, roll, 0) @ r
		self.grips[piece + '.' + bone] = at or HAND[bone]
		for texture, quads in held(model).items():
			sheet = self.sheet(find(texture, 'textures', '.png'))
			moved = []
			for q in quads:
				q = q.copy()
				q[:, :3] = (q[:, :3] - np.array(grip)) * scale @ r.T + np.array(at or HAND[bone])
				moved.append(q)
			self.add(piece, bone, moved, sheet)
		return self

	def mount(self, piece, bone, model, middle, at, scale, angles=(0, 0, 0)):
		"""An item model fixed to a bone: its ``middle`` put ``at`` a place, turned."""
		for texture, quads in held(model).items():
			sheet = self.sheet(find(texture, 'textures', '.png'))
			moved = []
			for q in quads:
				q = q.copy()
				q[:, :3] = (q[:, :3] - np.array(middle)) * np.array(scale) @ degrees(*angles).T + np.array(at)
				moved.append(q)
			self.add(piece, bone, moved, sheet)
		return self


P = 'jaymospowers:item/'
JMB = P + 'held_3d/jmb/'


# ---- small things in the game's own textures -----------------------------------------------------------------------------

def tiled(x, y, z, w, h, d, texture=16.0):
	"""A box with the texture at its own size on every side (none longer than the texture: longer ones are cut up)."""
	out = []
	for i in range(math.ceil(w / texture)):
		for j in range(math.ceil(h / texture)):
			for k in range(math.ceil(d / texture)):
				a, b, c = [min(texture, full - texture * n) for full, n in ((w, i), (h, j), (d, k))]
				a, b, c = max(a, 0.01), max(b, 0.01), max(c, 0.01)
				u, v, t = a / texture, b / texture, c / texture
				quads = box(x + i * texture, y + j * texture, z + k * texture, a, b, c, {
					'north': (0, 0, u, v), 'south': (0, 0, u, v), 'west': (0, 0, t, v), 'east': (0, 0, t, v), 'up': (0, 0, u, t), 'down': (0, 0, u, t)})
				# (no faces inside, where two cut pieces meet)
				keep = [k == 0, (k + 1) * texture >= d, i == 0, (i + 1) * texture >= w, j == 0, (j + 1) * texture >= h]
				out += [q for q, ok in zip(quads, keep) if ok]
	return out


def moved(quads, at=(0, 0, 0), angles=(0, 0, 0), scale=1.0):
	out = []
	for q in quads:
		q = q.copy()
		q[:, :3] = q[:, :3] * scale @ degrees(*angles).T + np.array(at, float)
		out.append(q)
	return out


def lantern(at, scale=1.0):
	"""The game's lantern hanging by its ring from ``at``, its flame the first frame of its strip (three high)."""
	def uv(u0, v0, u1, v1):
		return u0 / 16, v0 / 48, u1 / 16, v1 / 48
	quads = box(-3, 4, -3, 6, 7, 6, {'side': uv(0, 2, 6, 9), 'up': uv(0, 9, 6, 15), 'down': uv(0, 9, 6, 15)})
	quads += box(-2, 2, -2, 4, 2, 4, {'side': uv(1, 0, 5, 2), 'up': uv(1, 10, 5, 14), 'down': uv(1, 10, 5, 14)})
	ring = [np.hstack([np.array([(-1.5, 0, 0), (1.5, 0, 0), (1.5, 2, 0), (-1.5, 2, 0)], float), np.array([uv(11, 1, 14, 3)[:2], (14 / 16, 1 / 48), (14 / 16, 3 / 48), (11 / 16, 3 / 48)])])]
	quads += moved(ring, angles=(0, 45, 0)) + moved(ring, angles=(0, -45, 0))
	return moved(quads, at, scale=scale)


def chain(top, links, angles=(0, 0, 0), scale=1.0):
	"""``links`` pixels of the game's chain hanging from ``top``."""
	flat = np.array([(-1.5, 0, 0), (1.5, 0, 0), (1.5, links, 0), (-1.5, links, 0)], float)
	one = [np.hstack([flat, np.array([(0, 0), (3 / 16, 0), (3 / 16, links / 16), (0, links / 16)])])]
	two = [np.hstack([flat, np.array([(3 / 16, 0), (6 / 16, 0), (6 / 16, links / 16), (3 / 16, links / 16)])])]
	return moved(moved(one, angles=(0, 45, 0)) + moved(two, angles=(0, -45, 0)), top, angles, scale)


def bell(at, scale):
	"""The game's bell (its body, then its lip) hanging from ``at``."""
	def unfold(u, v, w, h, d):
		u, v, w, h, d = [c / 32 for c in (u, v, w, h, d)]
		return {'west': (u, v + d, u + d, v + d + h), 'north': (u + d, v + d, u + d + w, v + d + h), 'east': (u + d + w, v + d, u + 2 * d + w, v + d + h),
			'south': (u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h), 'up': (u + d, v, u + d + w, v + d), 'down': (u + d + w, v, u + d + 2 * w, v + d)}
	return moved(box(-3, 0, -3, 6, 7, 6, unfold(0, 0, 6, 7, 6)) + box(-4, 7, -4, 8, 2, 8, unfold(0, 13, 8, 2, 8)), at, scale=scale)


def halved(quads, right=True, at=0.0):
	"""What of ``quads`` lies on the golem's right (x below ``at``) or left, cut through where one crosses."""
	out = []
	for q in quads:
		sign = 1 if right else -1
		side = (at - q[:, 0]) * sign
		if (side <= 1e-6).all():
			continue
		if (side < 0).any():
			corners = []
			for i in range(4):
				a, b, sa, sb = q[i], q[(i + 1) % 4], side[i], side[(i + 1) % 4]
				if sa >= 0:
					corners.append(a)
				if (sa < 0) != (sb < 0):
					corners.append(a + (b - a) * sa / (sa - sb))
			if len(corners) == 3:
				corners.append(corners[-1])
			if len(corners) != 4:
				continue
			q = np.array(corners)
		out.append(q)
	return out


# ---- weapons --------------------------------------------------------------------------------------------------------------

def sword(g, piece, bone='right_arm', what='longsword', metal='steel', scale=1.75):
	return g.hold(piece, bone, P + 'held_3d/jaymospowers/' + metal + '_' + what, (-5.5, 5.5, 0), (8, -8, 0), scale, roll=90)


def axe(g, piece, bone, metal, scale=0.82):
	return g.hold(piece, bone, JMB + 'battleaxe_' + metal, (0, 18, 0), (0, -21, 0), scale, lean=32, roll=0)


def glaive(g, piece, metal, scale=0.85):
	return g.hold(piece, 'right_arm', JMB + metal + '_glaive', (0, 18, 0), (0, -22, 0), scale, lean=18, roll=90)


def shield(g, piece, bone, model, middle, scale=1.6, y=8.0):
	"""A shield before the forearm, its face forward."""
	side = 1 if bone == 'left_arm' else -1
	g.grips[piece + '.' + bone] = (11.5 * side, y, -6)
	return g.mount(piece, bone, P + 'armory/' + model, (middle, 8, 6.5), (11.5 * side, y, -6), scale)


def realms(g, piece, bone):
	"""A tall shield, its face covered in the realm's cloth: the giornea's own pale weave, which the game tints."""
	shield(g, piece, bone, 'tall_shield', -8)
	side = 11.5 if bone == 'left_arm' else -11.5
	x0, x1, y0, y1, z = side - 6.6, side + 6.6, 8 - 14.6, 8 + 14.6, -6.95
	u0, u1, v0, v1 = 23 / 128, 33 / 128, 1 / 128, 19 / 128
	face = np.array([(x1, y0, z, u0, v0), (x0, y0, z, u1, v0), (x0, y1, z, u1, v1), (x1, y1, z, u0, v1)], float)
	g.add(piece, bone, [face], g.sheet(KINGDOMS + 'textures/entity/bb/heraldry_giornea.png'), dye=True)


def plate(g, finish, helm, chest, shoulders, legs='heraldry_plate_cuisses', skirt='heraldry_faulds_and_tassets', greaves='heraldry_plate_greaves'):
	"""A suit of our own plate in one finish."""
	f = '_' + finish if finish else ''
	if helm:
		g.wear('helm', helm, 'armorHead', helm + f)
		if 'visor' in worn(helm):
			g.wear('helm', helm, 'visor', helm + f)
	if chest:
		g.wear('chest', chest, 'armorBody', chest + f)
	if shoulders:
		g.wear('shoulders', shoulders, 'armorRightArm armorLeftArm', shoulders + f)
	for model in (legs, skirt, greaves):
		if model:
			have = worn(model)
			g.wear('legs', model, ' '.join(b for b in have if b in FIT), model + f)
	return g


# ---- the nine towns, and the sorcerer's earth golem -----------------------------------------------------------------------

def noble():
	g = plate(Gear('noble'), '', 'heraldry_close_helm', 'heraldry_gilt_banded_cuirass', 'heraldry_gilt_banded_spaulders', skirt=None, greaves=None)
	g.wear('legs', 'heraldry_faulds_and_tassets', 'armorBody armorRightLeg armorLeftLeg', 'heraldry_faulds_and_tassets_gilt_banded')
	g.wear('legs', 'heraldry_plate_greaves', 'armorRightLeg armorLeftLeg', 'heraldry_plate_greaves_gilt_banded')
	g.wear('helm~0', 'heraldry_crest_plume', 'armorHead')
	g.wear('helm~1', 'heraldry_crest_eagle', 'armorHead')
	sword(g, 'weapon~0')
	glaive(g, 'weapon~1', 'iron')
	realms(g, 'extra', 'left_arm')
	return g


def tyrant():
	g = Gear('tyrant')
	g.wear('helm', 'vigil_plate', 'armorHead').wear('chest', 'vigil_plate', 'armorBody').wear('shoulders', 'vigil_plate', 'armorRightArm armorLeftArm')
	g.wear('legs', 'vigil_plate', 'armorRightLeg armorLeftLeg armorRightBoot armorLeftBoot')
	g.wear('shoulders', 'heraldry_spiked_spaulders', 'armorRightArm armorLeftArm', 'heraldry_spiked_spaulders_blackened', grow=1.08)
	for x, y, n in ((-7, 0, 11), (-3.5, 1, 15), (6.5, 0, 13)):
		g.game('chest', 'body', 'chain', chain((x, y, -8.3), n))
	axe(g, 'weapon~0', 'right_arm', 'netherite')
	sword(g, 'weapon~1', what='claymore', metal='netherite')
	return g


def warlord():
	g = Gear('warlord')
	g.wear('helm', 'heraldry_nasal_helm', 'armorHead', 'heraldry_nasal_helm_russeted').wear('helm', 'heraldry_crest_horns', 'armorHead')
	g.wear('chest', 'frontier_hedge', 'armorBody', 'frontier_hedge_elite')
	g.wear('shoulders', 'frontier_hedge', 'armorRightArm armorLeftArm', 'frontier_hedge_elite')
	g.wear('legs', 'frontier_hedge', 'armorWaist armorRightLeg armorLeftLeg armorRightBoot armorLeftBoot', 'frontier_hedge_elite')
	for bone in list(g.bones):
		if bone == 'chest.body':
			pairs = g.bones[bone]
			g.bones[bone] = [(sheet, q) for sheet, one in pairs for q in halved([one], at=1.0)]
	axe(g, 'weapon~0', 'right_arm', 'iron')
	axe(g, 'weapon~0', 'left_arm', 'iron')
	axe(g, 'weapon~1', 'right_arm', 'iron')
	axe(g, 'weapon~1', 'left_arm', 'netherite')
	return g


def paranoid():
	g = plate(Gear('paranoid'), 'blued', 'heraldry_visored_great_helm', 'heraldry_kastenbrust', 'heraldry_plate_spaulders')
	realms(g, 'weapon', 'right_arm')
	realms(g, 'extra', 'left_arm')
	# a lantern on a pole over the shoulder
	g.game('shoulders', 'body', 'bark', moved(tiled(-0.75, 0, -0.75, 1.5, 26, 1.5), (6, -27, 8)) + moved(tiled(-0.75, 0, -0.75, 1.5, 14, 1.5), (6, -26, -5.5), (90, 0, 0)))
	g.game('shoulders', 'body', 'lantern', lantern((6, -25.5, -4), 1.0))
	return g


def reveler():
	g = plate(Gear('reveler'), 'bronze', 'heraldry_kettle_hat', 'heraldry_muscle_cuirass', 'heraldry_rondel_spaulders')
	g.game('extra', 'body', 'keg', moved(tiled(-7, -7, 0, 14, 14, 12), (0, -1, 7)))
	g.game('extra', 'body', 'keg_top', box(-7, -8, 19.05, 14, 14, 0.4, {'side': (0, 0, 1, 1), 'up': (0, 0, 1, 0.05), 'down': (0, 0, 1, 0.05)}))
	for x in (-7, -2.4, 2.4, 7):
		g.game('legs', 'body', 'bell', bell((x, 9.5, -6.6), 0.45))
	g.hold('weapon', 'right_arm', P + 'tinkering/smithing/copper_forge_hammer', (-6, 6, 0), (4, -6, 0), 2.1, roll=0)
	return g


def purist():
	g = Gear('purist')
	g.wear('helm', 'frontier_templar', 'armorHead').wear('chest', 'frontier_templar', 'armorBody').wear('shoulders', 'frontier_templar', 'armorRightArm armorLeftArm')
	g.wear('legs', 'frontier_templar', 'armorWaist armorRightLeg armorLeftLeg armorRightBoot armorLeftBoot')
	glaive(g, 'weapon~0', 'iron')
	sword(g, 'weapon~1')
	shield(g, 'extra', 'left_arm', 'iron_round_shield', -8, 1.05, 10)
	return g


def noble_tyrant():
	g = Gear('noble_tyrant')
	g.wear('helm', 'kintsugi_armour', 'armorHead').wear('helm', 'heraldry_crest_crown', 'armorHead', up=1.0)
	g.wear('chest', 'kintsugi_armour', 'armorBody').wear('shoulders', 'kintsugi_armour', 'armorRightArm armorLeftArm')
	g.wear('legs', 'kintsugi_armour', 'armorWaist armorRightLeg armorLeftLeg armorRightBoot armorLeftBoot')
	g.wear('extra', 'vigil_plate', 'cape')
	sword(g, 'weapon~0', what='claymore', metal='netherite')
	sword(g, 'weapon~1', what='claymore', metal='golden')
	return g


def faith():
	g = Gear('faith')
	g.wear('helm', 'reverent_warplate', 'armorHead').wear('chest', 'reverent_warplate', 'armorBody').wear('shoulders', 'reverent_warplate', 'armorRightArm armorLeftArm')
	have = worn('reverent_warplate')
	g.wear('legs', 'reverent_warplate', ' '.join(b for b in have if b in FIT and b not in ('armorHead', 'visor', 'armorBody', 'armorRightArm', 'armorLeftArm', 'cape')))
	g.hold('weapon', 'right_arm', P + 'chapel_hammer', (0, 7, 0), (0, -8, 0), 1.5, roll=90)
	g.game('extra', 'left_arm', 'lantern', lantern((11, 11.5, -6.5), 1.0))
	return g


def haven():
	g = Gear('haven')
	g.wear('helm', 'primal_visage', 'armorHead').wear('helm~0', 'heraldry_crest_antlers', 'armorHead').wear('helm~1', 'heraldry_laurel_wreath', 'armorHead')
	g.wear('shoulders', 'primal_visage', 'armorRightArm armorLeftArm').wear('legs', 'primal_visage', 'armorWaist armorRightBoot armorLeftBoot')
	g.game('chest', 'body', 'bark', tiled(-10, -9, -7.4, 6, 11, 2) + tiled(-3.4, -10, -7.8, 6.8, 13, 2.4) + tiled(4, -9, -7.4, 6, 11, 2) + tiled(-10, -9.6, 5, 20, 12, 1.6))
	g.game('chest', 'body', 'moss', tiled(-10.4, -10, -7.9, 6, 3, 2.6) + tiled(2, -10.6, -8.2, 5, 2.4, 2.8) + tiled(-5, 1.5, -8.2, 4, 2, 2.6) + tiled(-7, -10.2, 5, 11, 4, 2))
	g.game('shoulders', 'right_arm', 'moss', tiled(-14.2, -10.6, -3.8, 5.6, 1.6, 7.6) + tiled(-14.4, -9, -2, 1, 5, 4))
	g.game('shoulders', 'left_arm', 'moss', tiled(8.6, -10.6, -3.8, 5.6, 1.6, 7.6) + tiled(13.4, -9, -3, 1, 4, 3))
	shield(g, 'extra', 'left_arm', 'old_round_shield', -8, 1.35, 9)
	g.game('weapon', 'right_arm', 'bark', moved(tiled(-1, -33, -1, 2, 40, 2), HAND['right_arm'], (12, 0, 0)) + moved(tiled(-0.7, -0.7, -10, 1.4, 1.4, 10), (-11, -13, -7.5), (-12, 0, 0)))
	g.game('weapon', 'right_arm', 'lantern', lantern((-11, -14.6, -16), 1.1))
	return g


def earth():
	"""The earth sorcerer's golem: no smith's work, but the ground's own stones grown over it."""
	g = Gear('earth')
	g.game('helm', 'head', 'stone', tiled(-5, -20.4, -8.6, 10, 4, 10) + tiled(-5.4, -16.5, -5, 1.6, 7, 6) + tiled(3.8, -16.5, -5, 1.6, 7, 6))
	g.game('helm', 'head', 'moss', tiled(-4, -21.2, -7, 6, 1, 7))
	g.game('chest', 'body', 'stone', tiled(-9.8, -5, -7.6, 8, 8, 2.4) + tiled(-1, -3, -7.9, 10.6, 9, 2.6) + tiled(-9.8, -4, 4.6, 19.6, 12, 2))
	g.game('chest', 'body', 'moss', tiled(1, -3.6, -8.2, 7, 2, 3) + tiled(-9.9, 2, -7.9, 4, 2, 2.4))
	for side, bone in ((-1, 'right_arm'), (1, 'left_arm')):
		x = 11 * side
		g.game('shoulders', bone, 'stone', tiled(x - 3.4, -5.4 if side < 0 else -4.4, -4.4, 6.8, 9, 8.8) + tiled(x - 3, 11, -4, 6, 11, 8))
		g.game('shoulders', bone, 'moss', tiled(x - 2.6, -6.2 if side < 0 else -5.2, -3, 5, 1, 6))
	for x, bone in ((-4.5, 'right_leg'), (4.5, 'left_leg')):
		g.game('legs', bone, 'mud', tiled(x - 3.6, 17, -4, 7.2, 7, 7))
	return g


def cannon(g):
	"""The shoulder gun of a warlord's or a tyrant's town, laid along the golem's left shoulder, its mouth forward."""
	return g.hold('cannon', 'body', 'jaymoskingdoms:item/fire_cannon', (0.6, 1, 0), (-5.4, -6.6, 0), 1.7, lean=90, roll=-90, at=(8.5, -17.5, -3))


SETS = [noble, lambda: cannon(tyrant()), lambda: cannon(warlord()), paranoid, reveler, purist, noble_tyrant, faith, haven, earth]


# ---- writing them ---------------------------------------------------------------------------------------------------------

def num(x):
	x = round(float(x), 4)
	return int(x) if x == int(x) else x


def pack(g):
	"""The set's sheet (its textures one under another), and its model: {bone: quads in the golem bone's own space}."""
	images = [Image.open(p).convert('RGBA') for p in g.sheets]
	# (an animated texture's first frame only)
	width, height = max([i.width for i in images] or [16]), sum(i.height for i in images) or 16
	sheet, tops, y = Image.new('RGBA', (width, height)), [], 0
	for i in images:
		sheet.paste(i, (0, y))
		tops.append(y)
		y += i.height
	bones = []
	for name, quads in g.bones.items():
		bone = name.split('.')[1].split('@')[0]
		pivot, out = np.array(PIVOTS[bone], float), []
		# (what is held turns about the hand that holds it)
		grip = np.array(g.grips.get(name.split('.')[0] + '.' + bone, pivot), float)
		for index, q in quads:
			q = q.copy()
			normal = np.cross(q[1, :3] - q[0, :3], q[2, :3] - q[1, :3])
			if np.linalg.norm(normal) < 1e-7:
				normal = np.cross(q[2, :3] - q[1, :3], q[3, :3] - q[2, :3])
			length = np.linalg.norm(normal)
			if length < 1e-7:
				continue
			q[:, :3] -= grip
			if index is not None:
				q[:, 3] *= images[index].width / width
				q[:, 4] = (q[:, 4] * images[index].height + tops[index]) / height
			out.append([num(c) for c in q.ravel()] + [num(c) for c in normal / length])
		bones.append({'name': name, 'parent': -1, 'pivot': [num(c) for c in grip - pivot], 'rot': [0, 0, 0], 'quads': out})
	return sheet, {'tex': [width, height], 'bones': bones, 'anims': {}}


def main():
	made = []
	for make in SETS:
		g = make()
		sheet, model = pack(g)
		if g.sheets:
			sheet.save(KINGDOMS + 'textures/entity/bb/golem_gear_' + g.name + '.png')
		with open(KINGDOMS + 'bbmodels/golem_gear_' + g.name + '.json', 'w') as f:
			json.dump(model, f, separators=(',', ':'))
			f.write('\n')
		made.append(g)
		print(g.name, sheet.size, sum(len(b['quads']) for b in model['bones']), 'faces')


if __name__ == '__main__':
	main()

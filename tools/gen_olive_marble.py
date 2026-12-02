#!/usr/bin/env python3
"""Jaymo's Kitchen, Bronze and Sellswords k7: the olive tree and its wood, olives, olive oil, the amphora, marble and the
boldness effect. Writes their textures (painted the Reason look's way: vanilla's own pixels in new ramps, or hand grids
shaded by tools/vanilla_style) and every model, blockstate, item definition, loot table, recipe, tag and worldgen file.

    python3 tools/gen_olive_marble.py <vanilla textures dir>     (the folder holding block/ and item/ of the 26.3 client jar)

Run it again after changing a ramp or a grid; it overwrites what it wrote and nothing else.
"""
import json
import os
import sys
from collections import Counter

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'vanilla_style'))
from PIL import Image  # noqa: E402
from vstyle import hx, parts  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'kitchen', 'src', 'main', 'resources')
ASSETS = os.path.join(RES, 'assets', 'jaymoskitchen')
DATA = os.path.join(RES, 'data', 'jaymoskitchen')
VAN = None
NS = 'jaymoskitchen'


def H(*cs):
    return [hx(c) for c in cs]


# ---- ramps (dark to light) -------------------------------------------------------------------------------------------
BARK = H('3a362c', '4d483c', '625c4c', '777060', '8d8673')          # olive bark: grey, a little green
HEART = H('7a5a2e', '94713c', 'ad884c', 'c4a060', 'd6b678')         # olive heartwood, end grain
PLANK = H('6e5430', '8a6b3f', 'a5844f', 'bd9c63', 'd1b47c')         # olive planks: warm, honey-coloured
LEAF = H('3b4a35', '52624a', '6b7a60', '869478', '9fab8f')          # olive leaves: grey-green, silvery
GREEN_OLIVE = H('4a5a1c', '6b7d2a', '8e9f3c')
RIPE_OLIVE = H('22162a', '3b2742', '5a3d5e')
# 7-step ramps for the hand-drawn icons (vstyle.parts: 0 outline ... 6 glint)
LEAF7 = H('26301f', '3b4a35', '52624a', '6b7a60', '869478', '9fab8f', 'bcc6ad')
GREEN7 = H('2c3610', '3f4d17', '55661f', '6b7d2a', '7f9233', '93a640', 'bccb78')
RIPE7 = H('140c18', '22162a', '2f1f37', '3b2742', '4b3352', '5a3d5e', '8a6a8c')
MARBLE = H('a9a59c', 'c4c0b8', 'd6d3cb', 'e5e3dc', 'f2f0ea', 'fbfaf6')
VEIN = H('8f8a82', 'a6a198')
GOLD = H('9a6a12', 'd59a1c', 'f0c43a', 'fbe27a')
CLAY = H('6e2f17', '8c3d1e', 'aa5129', 'c1683a', 'd5824f', 'e39d6a')  # amphora terracotta
FIGURE = H('1c1512', '2c221c')                                        # black-figure paint
FIGURE7 = H('140f0c', '1c1512', '241b16', '2c221c', '342820', '3c2e25', '4a3a2e')
OIL = H('5e5a10', '807a1a', 'a39b28', 'c2b941', 'd9d168')
WINE = H('3d0b14', '5e1320', '7e1c2b', 'a02a3a', 'c0444f')


def van(name):
    return Image.open(os.path.join(VAN, name + '.png')).convert('RGBA')


def lum(c):
    return .299 * c[0] + .587 * c[1] + .114 * c[2]


def recolor(im, ramp, keep=lambda c: True):
    """Each colour of {im} (that {keep} picks) onto {ramp} by its brightness rank: vanilla's pixels, new material."""
    px = im.load()
    cols = sorted({px[x, y][:3] for y in range(im.height) for x in range(im.width) if px[x, y][3] and keep(px[x, y][:3])}, key=lum)
    m = {c: ramp[min(len(ramp) - 1, round(i * (len(ramp) - 1) / max(1, len(cols) - 1)))] for i, c in enumerate(cols)}
    for y in range(im.height):
        for x in range(im.width):
            c = px[x, y]
            if c[3] and c[:3] in m:
                px[x, y] = m[c[:3]] + (255,)
    return im


def warm(c):
    """An orange-ish (wood) colour, not a grey (bark) one."""
    return c[0] - c[2] > 40


def dots(im, pts, col):
    px = im.load()
    for x, y in pts:
        px[x, y] = col + (255,)
    return im


def save(im, path):
    full = os.path.join(ASSETS, 'textures', path + '.png')
    os.makedirs(os.path.dirname(full), exist_ok=True)
    im.save(full)


# ---- textures --------------------------------------------------------------------------------------------------------
def wood():
    save(recolor(van('block/acacia_log'), BARK), 'block/olive_log')
    top = van('block/acacia_log_top')
    recolor(top, HEART, warm)
    recolor(top, BARK, lambda c: not warm(c) and c not in HEART)
    save(top, 'block/olive_log_top')
    save(recolor(van('block/oak_planks'), PLANK), 'block/olive_planks')


# where the olives hang on a leaves face: (x, y) of each olive's lit pixel; the one below it is its shade
OLIVE_SPOTS = [(2, 2), (9, 1), (13, 4), (5, 7), (11, 9), (1, 11), (7, 12), (14, 13)]


def leaves():
    base = recolor(van('block/oak_leaves'), LEAF)
    save(base, 'block/olive_leaves')
    for name, ramp in (('olive_leaves_green', GREEN_OLIVE), ('olive_leaves_ripe', RIPE_OLIVE)):
        im = base.copy()
        for x, y in OLIVE_SPOTS:
            dots(im, [(x, y)], ramp[2])
            dots(im, [(x, y + 1)], ramp[1])
            dots(im, [(x + 1, y + 1)], ramp[0])
        save(im, 'block/' + name)
    sap = van('block/acacia_sapling')
    px = sap.load()
    greenish = {px[x, y][:3] for y in range(16) for x in range(16) if px[x, y][3] and px[x, y][1] > px[x, y][0]}
    recolor(sap, LEAF, lambda c: c in greenish)
    recolor(sap, BARK, lambda c: c not in greenish and c not in LEAF)
    save(sap, 'block/olive_sapling')


# marble veins: hand-placed strokes, (x, y, shade index into VEIN)
VEINS = [(0, 3, 1), (1, 3, 0), (2, 4, 0), (3, 4, 1), (4, 5, 0), (5, 6, 0), (6, 6, 1), (7, 7, 0), (8, 8, 1),
         (11, 0, 1), (11, 1, 0), (12, 2, 0), (12, 3, 1), (13, 4, 0), (14, 5, 1), (15, 5, 0),
         (9, 11, 1), (10, 12, 0), (11, 12, 0), (12, 13, 1), (13, 14, 0), (14, 15, 1),
         (2, 12, 1), (3, 13, 0), (3, 14, 1)]
GOLD_VEINS = [(1, 2, 2), (2, 3, 3), (3, 3, 2), (4, 4, 1), (5, 5, 2), (6, 5, 3), (7, 6, 2), (8, 7, 1), (9, 8, 2), (10, 8, 3),
              (11, 9, 2), (12, 10, 1), (13, 11, 2), (14, 12, 3), (15, 12, 2), (6, 13, 2), (7, 14, 3), (8, 14, 2), (10, 2, 2),
              (11, 3, 3), (12, 3, 2)]


def marble():
    m = recolor(van('block/calcite'), MARBLE[1:])
    px = m.load()
    for x, y, s in VEINS:
        px[x, y] = VEIN[s] + (255,)
    save(m, 'block/marble')
    save(recolor(van('block/quartz_bricks'), MARBLE), 'block/marble_bricks')
    save(recolor(van('block/quartz_pillar_side'), MARBLE), 'block/marble_pillar')
    save(recolor(van('block/quartz_pillar_top'), MARBLE), 'block/marble_pillar_top')
    smooth = recolor(van('block/quartz_block_bottom'), MARBLE[2:])
    save(smooth, 'block/smooth_marble')
    gold = smooth.copy()
    gp = gold.load()
    for x, y, s in GOLD_VEINS:
        gp[x, y] = GOLD[s] + (255,)
    save(gold, 'block/gold_veined_marble')


def amphora():
    """The jar's block texture, laid out for its model (see amphora_model): rim, neck, the black-figure band, body, foot."""
    rows = [
        'rrrrrrrrrrrrrrrr',  # 0 rim (lip top/sides)
        'nnnnnnnnnnnnnnnn',  # 1 neck
        'nnnnnnnnnnnnnnnn',  # 2
        'kkkkkkkkkkkkkkkk',  # 3 neck band
        'nnnnnnnnnnnnnnnn',  # 4
        'ssssssssssssssss',  # 5 shoulder
        'kkkkkkkkkkkkkkkk',  # 6 line
        'kbkkkbkkkbkkkbkk',  # 7 the band: a running key, orange on black
        'kbbbkbbbkbbbkbbb',  # 8
        'kkkbkkkbkkkbkkkb',  # 9
        'kkkkkkkkkkkkkkkk',  # 10 line
        'bbbbbbbbbbbbbbbb',  # 11 body
        'bbbbbbbbbbbbbbbb',  # 12
        'dddddddddddddddd',  # 13 lower body, in shade
        'kkkkkkkkkkkkkkkk',  # 14 foot line
        'ffffffffffffffff',  # 15 foot
    ]
    col = {'r': CLAY[2], 'n': CLAY[4], 's': CLAY[5], 'b': CLAY[4], 'd': CLAY[3], 'f': CLAY[2], 'k': FIGURE[0]}
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            px[x, y] = col[c] + (255,)
    # a little light down the left of each band, shade down the right, as vanilla's pots are lit
    for y, r in enumerate(rows):
        if r[0] in 'nbsd':
            px[0, y] = CLAY[5] + (255,)
            px[15, y] = CLAY[2] + (255,)
    save(im, 'block/amphora')


def items():
    # the olive: a green one and a ripe one on a twig, with a leaf
    olive = parts('''
................
................
.........LL.....
........LLLL....
.......LLLLLL...
.......LLLLL....
......//LL......
.....//.........
....//..........
...OOO.//.......
..OOOOO.PPP.....
..OOOOOPPPPP....
..OOOOOPPPPP....
...OOO.PPPPP....
........PPP.....
................''', {'L': LEAF7, 'O': GREEN7, 'P': RIPE7},
                  glints={'O': [(3, 10)], 'P': [(8, 11)]}, order=['/', 'L', 'O', 'P'])
    save(olive, 'item/olive')
    # olive oil: vanilla's honey bottle, its honey made oil
    bottle = van('item/honey_bottle')
    recolor(bottle, OIL, warm)
    save(bottle, 'item/olive_oil')
    # the amphora's icon: a tall jar, two handles from the neck to the shoulder, the black band round its belly
    jar = parts('''
................
......RRRR......
.......NN.......
....H..NN..H....
....H.SSSS.H....
....HSSSSSSH....
....SSSSSSSS....
...KKKKKKKKKK...
...KBKKBKKBKK...
...KKKKKKKKKK...
....BBBBBBBB....
.....BBBBBB.....
......BBBB......
.......BB.......
......FFFF......
................''', {'R': CLAY_RAMP, 'N': CLAY_RAMP, 'H': CLAY_RAMP, 'S': CLAY_RAMP, 'B': CLAY_RAMP, 'F': CLAY_RAMP,
                      'K': FIGURE7}, order=['H', 'R', 'N', 'S', 'B', 'F', 'K'])
    save(jar, 'item/amphora')


# a 7-step ramp for parts(): outline, then the clay from shade to glint
CLAY_RAMP = [CLAY[0], CLAY[1], CLAY[2], CLAY[3], CLAY[4], CLAY[5], hx('f0b88a')]


def effect():
    """Boldness's effect icon (18x18): a red-figure wine cup, a kylix, seen from the side."""
    rows = [
        '..................',
        '..................',
        '..................',
        '..................',
        '..oooooooooooooo..',
        '.oWWWWWWWWWWWWWWo.',
        '.oCCCCCCCCCCCCCCo.',
        'hoCCKKCCCCCCKKCCoh',
        'h.oCCCCCCCCCCCCo.h',
        '.h.oCCCCCCCCCCo.h.',
        '....ooCCCCCCoo....',
        '......ooCCoo......',
        '.......oCCo.......',
        '.......oCCo.......',
        '.....ooCCCCoo.....',
        '....oCCCCCCCCo....',
        '....oooooooooo....',
        '..................',
    ]
    col = {'o': CLAY[0], 'C': CLAY[3], 'K': FIGURE[0], 'W': WINE[3], 'h': CLAY[1]}
    im = Image.new('RGBA', (18, 18))
    px = im.load()
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c in col:
                px[x, y] = col[c] + (255,)
    for x in range(3, 8):
        if rows[6][x] == 'C':
            px[x, 6] = CLAY[5] + (255,)
    full = os.path.join(ASSETS, 'textures', 'mob_effect', 'boldness.png')
    os.makedirs(os.path.dirname(full), exist_ok=True)
    im.save(full)


# ---- JSON ------------------------------------------------------------------------------------------------------------
def write(base, path, obj):
    full = os.path.join(base, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def model(name, obj):
    write(ASSETS, f'models/block/{name}.json', obj)


def state(name, obj):
    write(ASSETS, f'blockstates/{name}.json', obj)


def item_def(name, mdl):
    write(ASSETS, f'items/{name}.json', {'model': {'type': 'minecraft:model', 'model': mdl}})


def b(name):
    return f'{NS}:block/{name}'


def cube_all(name, tex=None):
    model(name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': b(tex or name)}})
    state(name, {'variants': {'': {'model': b(name)}}})
    item_def(name, b(name))


def pillar(name, side, end):
    model(name, {'parent': 'minecraft:block/cube_column', 'textures': {'end': b(end), 'side': b(side)}})
    model(name + '_horizontal', {'parent': 'minecraft:block/cube_column_horizontal', 'textures': {'end': b(end), 'side': b(side)}})
    state(name, {'variants': {
        'axis=x': {'model': b(name + '_horizontal'), 'x': 90, 'y': 90},
        'axis=y': {'model': b(name)},
        'axis=z': {'model': b(name + '_horizontal'), 'x': 90}}})
    item_def(name, b(name))


def from_oak(kind):
    """Oak's stairs, slab, fence or gate models and blockstate, made olive."""
    vm = os.path.join(os.path.dirname(VAN), 'models', 'block')
    vs = os.path.join(os.path.dirname(VAN), 'blockstates')
    with open(os.path.join(vs, f'oak_{kind}.json')) as f:
        text = f.read()
    names = set()
    for part in text.split('"minecraft:block/oak_')[1:]:
        names.add('oak_' + part.split('"')[0])
    if kind == 'fence':
        names.add('oak_fence_inventory')
    for n in names:
        with open(os.path.join(vm, n + '.json')) as f:
            m = f.read()
        m = m.replace('minecraft:block/oak_planks', b('olive_planks')).replace('block/oak_planks', b('olive_planks'))
        model(n.replace('oak_', 'olive_'), json.loads(m))
    text = text.replace('minecraft:block/oak_', f'{NS}:block/olive_').replace('minecraft:block/oak_planks', b('olive_planks'))
    state(f'olive_{kind}', json.loads(text))
    inv = f'olive_{kind}_inventory' if kind == 'fence' else f'olive_{kind}'
    item_def(f'olive_{kind}', b(inv))


def leaves_models():
    for name, tex in (('olive_leaves', 'olive_leaves'), ('olive_leaves_green', 'olive_leaves_green'), ('olive_leaves_ripe', 'olive_leaves_ripe')):
        # vanilla's leaves cube without the tint: these leaves are their own colour
        faces = {d: {'uv': [0, 0, 16, 16], 'texture': '#all', 'cullface': d} for d in ('down', 'up', 'north', 'south', 'west', 'east')}
        model(name, {'parent': 'minecraft:block/block', 'textures': {'all': b(tex), 'particle': b(tex)},
                     'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]})
    state('olive_leaves', {'variants': {'fruit=0': {'model': b('olive_leaves')}, 'fruit=1': {'model': b('olive_leaves_green')},
                                        'fruit=2': {'model': b('olive_leaves_ripe')}}})
    item_def('olive_leaves', b('olive_leaves'))
    model('olive_sapling', {'parent': 'minecraft:block/cross', 'render_type': 'minecraft:cutout', 'textures': {'cross': b('olive_sapling')}})
    state('olive_sapling', {'variants': {'': {'model': b('olive_sapling')}}})
    write(ASSETS, 'models/item/olive_sapling.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': b('olive_sapling')}})
    item_def('olive_sapling', f'{NS}:item/olive_sapling')


def box(frm, to, uvs, tex='#jar'):
    """An element whose four sides use uv {uvs['side']} and top and bottom {uvs['end']}."""
    faces = {}
    for d in ('north', 'south', 'east', 'west'):
        faces[d] = {'uv': uvs['side'], 'texture': tex}
    faces['up'] = {'uv': uvs['end'], 'texture': tex}
    faces['down'] = {'uv': uvs['end'], 'texture': tex}
    return {'from': frm, 'to': to, 'faces': faces}


def amphora_model():
    body = [
        box([6, 0, 6], [10, 1, 10], {'side': [6, 15, 10, 16], 'end': [6, 15, 10, 16]}),     # foot
        box([5, 1, 5], [11, 3, 11], {'side': [5, 13, 11, 15], 'end': [5, 12, 11, 13]}),     # lower body
        box([4, 3, 4], [12, 6, 12], {'side': [4, 10, 12, 13], 'end': [4, 11, 12, 12]}),     # belly under the band
        box([3, 6, 3], [13, 10, 13], {'side': [3, 6, 13, 10], 'end': [3, 11, 13, 12]}),     # the band
        box([4, 10, 4], [12, 12, 12], {'side': [4, 4, 12, 6], 'end': [4, 5, 12, 6]}),       # shoulder
        box([6, 12, 6], [10, 15, 10], {'side': [6, 1, 10, 4], 'end': [6, 1, 10, 2]}),       # neck
        box([5, 15, 5], [11, 16, 11], {'side': [5, 0, 11, 1], 'end': [5, 0, 11, 1]}),       # lip
        box([2, 9, 7], [3, 15, 9], {'side': [0, 1, 1, 7], 'end': [0, 1, 1, 2]}),            # handles
        box([13, 9, 7], [14, 15, 9], {'side': [0, 1, 1, 7], 'end': [0, 1, 1, 2]}),
        box([3, 14, 7], [6, 15, 9], {'side': [0, 1, 3, 2], 'end': [0, 1, 3, 2]}),
        box([10, 14, 7], [13, 15, 9], {'side': [0, 1, 3, 2], 'end': [0, 1, 3, 2]}),
    ]
    model('amphora', {'parent': 'minecraft:block/block', 'textures': {'jar': b('amphora'), 'particle': b('amphora')}, 'elements': body})
    stopper = box([6, 16, 6], [10, 17, 10], {'side': [0, 0, 4, 1], 'end': [0, 0, 4, 4]}, '#seal')
    model('amphora_sealed', {'parent': 'minecraft:block/block', 'textures': {'jar': b('amphora'), 'seal': 'minecraft:block/clay',
                                                                               'particle': b('amphora')}, 'elements': body + [stopper]})
    state('amphora', {'variants': {'sealed=false': {'model': b('amphora')}, 'sealed=true': {'model': b('amphora_sealed')}}})
    write(ASSETS, 'models/item/amphora.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/amphora'}})
    item_def('amphora', f'{NS}:item/amphora')


def simple_items():
    for name in ('olive', 'olive_oil'):
        write(ASSETS, f'models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{name}'}})
        item_def(name, f'{NS}:item/{name}')


def loot_self(name, item=None):
    write(DATA, f'loot_table/blocks/{name}.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/{name}',
        'pools': [{'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                   'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{item or name}'}]}]})


def loot():
    for n in ('olive_log', 'olive_planks', 'olive_stairs', 'olive_fence', 'olive_fence_gate', 'olive_sapling',
              'marble', 'marble_bricks', 'marble_pillar', 'smooth_marble', 'gold_veined_marble'):
        loot_self(n)
    write(DATA, 'loot_table/blocks/olive_slab.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/olive_slab',
        'pools': [{'rolls': 1, 'bonus_rolls': 0, 'entries': [{'type': 'minecraft:item', 'name': f'{NS}:olive_slab', 'functions': [
            {'function': 'minecraft:set_count', 'count': 2, 'add': False,
             'conditions': [{'condition': 'minecraft:block_state_property', 'block': f'{NS}:olive_slab', 'properties': {'type': 'double'}}]},
            {'function': 'minecraft:explosion_decay'}]}]}]})
    write(DATA, 'loot_table/blocks/amphora.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/amphora',
        'pools': [{'rolls': 1, 'bonus_rolls': 0, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                   'entries': [{'type': 'minecraft:item', 'name': f'{NS}:amphora', 'functions': [
                       {'function': 'minecraft:copy_components', 'source': 'block_entity', 'include': [f'{NS}:amphora_contents']}]}]}]})
    # leaves: themselves to shears or silk touch; else a sapling now and then, sticks, and the olives on them
    shears_or_silk = {'condition': 'minecraft:any_of', 'terms': [
        {'condition': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}},
        {'condition': 'minecraft:match_tool', 'predicate': {'predicates': {'minecraft:enchantments': [
            {'enchantments': 'minecraft:silk_touch', 'levels': {'min': 1}}]}}}]}
    not_shears = {'condition': 'minecraft:inverted', 'term': shears_or_silk}

    def fruit(level, count):
        return {'rolls': 1, 'bonus_rolls': 0, 'conditions': [
            not_shears, {'condition': 'minecraft:block_state_property', 'block': f'{NS}:olive_leaves', 'properties': {'fruit': str(level)}}],
            'entries': [{'type': 'minecraft:item', 'name': f'{NS}:olive',
                         'functions': [{'function': 'minecraft:set_count', 'count': count, 'add': False}]}]}
    write(DATA, 'loot_table/blocks/olive_leaves.json', {
        'type': 'minecraft:block', 'random_sequence': f'{NS}:blocks/olive_leaves',
        'pools': [
            {'rolls': 1, 'bonus_rolls': 0, 'entries': [{'type': 'minecraft:alternatives', 'children': [
                {'type': 'minecraft:item', 'name': f'{NS}:olive_leaves', 'conditions': [shears_or_silk]},
                {'type': 'minecraft:item', 'name': f'{NS}:olive_sapling', 'conditions': [
                    {'condition': 'minecraft:survives_explosion'},
                    {'condition': 'minecraft:table_bonus', 'enchantment': 'minecraft:fortune', 'chances': [0.05, 0.0625, 0.083333336, 0.1]}]}]}]},
            {'rolls': 1, 'bonus_rolls': 0, 'conditions': [not_shears], 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:stick', 'conditions': [
                {'condition': 'minecraft:table_bonus', 'enchantment': 'minecraft:fortune', 'chances': [0.02, 0.022222223, 0.025, 0.033333335, 0.1]}],
                'functions': [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}, 'add': False},
                              {'function': 'minecraft:explosion_decay'}]}]},
            fruit(1, 1), fruit(2, 2)]})


def shaped(name, pattern, key, result, count=1):
    write(DATA, f'recipe/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': pattern, 'key': key,
                                       'result': {'id': result, 'count': count}})


def recipes():
    olive = f'{NS}:'
    write(DATA, 'recipe/olive_planks.json', {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'group': 'planks',
                                            'ingredients': [f'#{NS}:olive_logs'], 'result': {'id': olive + 'olive_planks', 'count': 4}})
    p = olive + 'olive_planks'
    shaped('olive_stairs', ['#  ', '## ', '###'], {'#': p}, olive + 'olive_stairs', 4)
    shaped('olive_slab', ['###'], {'#': p}, olive + 'olive_slab', 6)
    shaped('olive_fence', ['W#W', 'W#W'], {'W': p, '#': 'minecraft:stick'}, olive + 'olive_fence', 3)
    shaped('olive_fence_gate', ['#W#', '#W#'], {'W': p, '#': 'minecraft:stick'}, olive + 'olive_fence_gate', 1)
    write(DATA, 'recipe/amphora.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['B B', 'B B', ' B '],
                                       'key': {'B': 'minecraft:brick'}, 'result': {'id': olive + 'amphora', 'count': 1}})
    shaped('marble_bricks', ['##', '##'], {'#': olive + 'marble'}, olive + 'marble_bricks', 4)
    shaped('marble_pillar', ['#', '#'], {'#': olive + 'marble'}, olive + 'marble_pillar', 2)
    write(DATA, 'recipe/gold_veined_marble.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['###', '#G#', '###'],
                                                  'key': {'#': olive + 'smooth_marble', 'G': 'minecraft:gold_ingot'},
                                                  'result': {'id': olive + 'gold_veined_marble', 'count': 8}})
    for name, ing, out in (('marble_from_calcite', 'minecraft:calcite', 'marble'), ('smooth_marble', olive + 'marble', 'smooth_marble')):
        write(DATA, f'recipe/{name}.json', {'type': 'minecraft:smelting', 'category': 'blocks', 'ingredient': ing,
                                           'result': {'id': olive + out}, 'experience': 0.1, 'cookingtime': 200})
    for out, n in (('marble_bricks', 1), ('marble_pillar', 1)):
        write(DATA, f'recipe/{out}_from_marble_stonecutting.json', {'type': 'minecraft:stonecutting', 'ingredient': olive + 'marble',
                                                                     'result': {'id': olive + out, 'count': n}})


def tags():
    def tag(kind, name, values, ns='minecraft'):
        base = os.path.join(RES, 'data', ns, 'tags', kind)
        full = os.path.join(base, name + '.json')
        old = []
        if os.path.exists(full):
            with open(full) as f:
                old = json.load(f).get('values', [])
        vals = old + [v for v in values if v not in old]
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, 'w') as f:
            json.dump({'replace': False, 'values': vals}, f, indent=2)
            f.write('\n')
    k = f'{NS}:'
    wood = [k + 'olive_log', k + 'olive_planks', k + 'olive_stairs', k + 'olive_slab', k + 'olive_fence', k + 'olive_fence_gate']
    marbles = [k + 'marble', k + 'marble_bricks', k + 'marble_pillar', k + 'smooth_marble', k + 'gold_veined_marble']
    tag('block', 'olive_logs', [k + 'olive_log'], NS)
    tag('item', 'olive_logs', [k + 'olive_log'], NS)
    for kind in ('block', 'item'):
        tag(kind, 'logs_that_burn', [f'#{NS}:olive_logs'])
        tag(kind, 'planks', [k + 'olive_planks'])
        tag(kind, 'wooden_stairs', [k + 'olive_stairs'])
        tag(kind, 'wooden_slabs', [k + 'olive_slab'])
        tag(kind, 'wooden_fences', [k + 'olive_fence'])
        tag(kind, 'fence_gates', [k + 'olive_fence_gate'])
        tag(kind, 'leaves', [k + 'olive_leaves'])
        tag(kind, 'saplings', [k + 'olive_sapling'])
    tag('block', 'mineable/axe', wood)
    tag('block', 'mineable/hoe', [k + 'olive_leaves'])
    tag('block', 'mineable/pickaxe', marbles + [k + 'amphora'])


def worldgen():
    write(DATA, 'worldgen/feature/olive_tree.json', {
        'type': 'minecraft:tree', 'below_trunk_provider': 'minecraft:soil_beneath_tree', 'decorators': [],
        'foliage_placer': {'type': 'minecraft:acacia_foliage_placer', 'offset': 0, 'radius': 2},
        'foliage_provider': {'id': f'{NS}:olive_leaves', 'properties': {'distance': '7', 'fruit': '0', 'persistent': 'false', 'waterlogged': 'false'}},
        'ignore_vines': True, 'minimum_size': {'type': 'minecraft:two_layers_feature_size', 'upper_size': 2},
        'trunk_placer': {'type': 'minecraft:forking_trunk_placer', 'base_height': 3, 'height_rand_a': 1, 'height_rand_b': 1},
        'trunk_provider': {'id': f'{NS}:olive_log', 'properties': {'axis': 'y'}}})
    write(DATA, 'worldgen/placed_feature/wild_olive_tree.json', {'feature': f'{NS}:olive_tree', 'placement': [
        {'type': 'minecraft:rarity_filter', 'chance': 48}, {'type': 'minecraft:in_square'},
        {'type': 'minecraft:surface_water_depth_filter', 'max_water_depth': 0}, {'type': 'minecraft:heightmap', 'heightmap': 'OCEAN_FLOOR'},
        {'type': 'minecraft:block_predicate_filter', 'predicate': {'type': 'minecraft:would_survive', 'state': {'Name': f'{NS}:olive_sapling'}}},
        {'type': 'minecraft:biome'}]})
    write(DATA, 'worldgen/feature/ore_marble.json', {'type': 'minecraft:ore', 'discard_chance_on_air_exposure': 0.0, 'size': 48, 'targets': [
        {'state': {'Name': f'{NS}:marble'}, 'target': {'predicate_type': 'minecraft:tag_match', 'tag': 'minecraft:base_stone_overworld'}}]})
    write(DATA, 'worldgen/placed_feature/ore_marble.json', {'feature': f'{NS}:ore_marble', 'placement': [
        {'type': 'minecraft:count', 'count': 3}, {'type': 'minecraft:in_square'},
        {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform', 'min_inclusive': {'absolute': 0}, 'max_inclusive': {'absolute': 80}}},
        {'type': 'minecraft:biome'}]})


def main():
    global VAN
    VAN = sys.argv[1]
    wood()
    leaves()
    marble()
    amphora()
    items()
    effect()
    for name, side, end in (('olive_log', 'olive_log', 'olive_log_top'), ('marble_pillar', 'marble_pillar', 'marble_pillar_top')):
        pillar(name, side, end)
    for name in ('olive_planks', 'marble', 'marble_bricks', 'smooth_marble', 'gold_veined_marble'):
        cube_all(name)
    for kind in ('stairs', 'slab', 'fence', 'fence_gate'):
        from_oak(kind)
    leaves_models()
    amphora_model()
    simple_items()
    loot()
    recipes()
    tags()
    worldgen()
    print('olive, marble and amphora assets written')


if __name__ == '__main__':
    main()

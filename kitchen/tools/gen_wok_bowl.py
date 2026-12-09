#!/usr/bin/env python3
"""Wok & Bowl's assets and data (docs/WokBowl-Plan.md).

Block models are built from textures already in the Kitchen (Farmer's Delight's skillet and bamboo basket, MIT) and
vanilla wool; no new block art. Item icons are CC0 sprites from OpenGameArt, downscaled to 16px with a box filter and
nothing else (see textures/item/CREDITS-wok.txt). Pass the folder the CC0 packs were unpacked into to refresh them:

    python3 kitchen/tools/gen_wok_bowl.py [--cc0 /path/to/cc0]

Without --cc0 only the JSON is written.
"""
import argparse
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources')
A = os.path.join(ROOT, 'assets', 'jaymoskitchen')
D = os.path.join(ROOT, 'data')
NS = 'jaymoskitchen'
COLORS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple',
          'blue', 'brown', 'green', 'red', 'black']

# item id -> (source file under the CC0 folder, pack)
ICONS = {
    'stir_fry': ('glitch/32x32/misc/fry_up.png', 'glitch'),
    'stir_fried_noodles': ('glitch/32x32/pasta/fried_noodles.png', 'glitch'),
    'noodle_bowl': ('z1/food/soup_miso.png', 'food16'),
    'mixed_stir_fry': ('glitch/32x32/misc/pad_tii.png', 'glitch'),
    'steamed_sticky_rice': ('glitch/32x32/grain/rice_bowl.png', 'glitch'),
    'pork_bun': ('z1/food/dumpling.png', 'food16'),
    'sweet_bean_bun': ('z1/food/mochi.png', 'food16'),
    'fish_broth': ('glitch/32x32/condiment/sauce_stock.png', 'glitch'),
    'rice_ball': ('z1/food/rice_ball.png', 'food16'),
    'rice_cake': ('z1/food/dango.png', 'food16'),
    'bean_sauce': ('glitch/32x32/condiment/oil_sesame.png', 'glitch'),
    'noodles': ('glitch/32x32/pasta/spaghetti_01.png', 'glitch'),
    # a 32px cell of the sheet (the bag of white grain)
    'sticky_rice': ('Seeds_Cereals_1.png@0,96,32,128', 'seeds'),
}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


def face(tex, uv):
    return {'texture': tex, 'uv': uv}


def box(frm, to, tex_side, tex_top, tex_bottom, name=None):
    h = to[1] - frm[1]
    w = to[0] - frm[0]
    d = to[2] - frm[2]
    faces = {
        'north': face(tex_side, [frm[0], 16 - to[1], to[0], 16 - frm[1]]),
        'south': face(tex_side, [frm[0], 16 - to[1], to[0], 16 - frm[1]]),
        'east': face(tex_side, [frm[2], 16 - to[1], to[2], 16 - frm[1]]),
        'west': face(tex_side, [frm[2], 16 - to[1], to[2], 16 - frm[1]]),
        'up': face(tex_top, [frm[0], frm[2], to[0], to[2]]),
        'down': face(tex_bottom, [frm[0], frm[2], to[0], to[2]]),
    }
    e = {'from': frm, 'to': to, 'faces': faces}
    if name:
        e['name'] = name
    return e


def ring(y0, y1, lo, hi, side, top):
    """Four walls one pixel thick round [lo, hi] (x and z), from y0 to y1."""
    return [
        box([lo, y0, lo], [hi, y1, lo + 1], side, top, side),
        box([lo, y0, hi - 1], [hi, y1, hi], side, top, side),
        box([lo, y0, lo + 1], [lo + 1, y1, hi - 1], side, top, side),
        box([hi - 1, y0, lo + 1], [hi, y1, hi - 1], side, top, side),
    ]


def wok_model():
    side, inner, bottom = '#side', '#inner', '#bottom'
    els = [box([4, 0, 4], [12, 1, 12], side, inner, bottom, 'base')]
    els += ring(1, 2, 3, 13, side, inner)
    els += ring(2, 3, 2, 14, side, inner)
    els += ring(3, 5, 1, 15, side, inner)
    # two loop handles, a long wooden one and a short iron ear
    els.append(box([15, 4, 7], [16, 5, 9], side, side, side, 'ear'))
    els.append(box([0, 4, 7.5], [1, 5, 8.5], side, side, side, 'handle_root'))
    return {
        'parent': 'minecraft:block/block', 'ambientocclusion': False,
        'textures': {'particle': f'{NS}:block/skillet_side', 'side': f'{NS}:block/skillet_side',
                     'inner': f'{NS}:block/skillet_top', 'bottom': f'{NS}:block/skillet_bottom'},
        'elements': els,
    }


def steamer_model(baskets):
    els = []
    for b in range(baskets):
        y = b * 4
        els.append(box([2, y, 2], [14, y + 4, 14], '#side', '#top', '#bottom', f'basket{b}'))
    top = baskets * 4
    els.append(box([3, top, 3], [13, top + 1, 13], '#side', '#top', '#top', 'lid'))
    els.append(box([7, top + 1, 7], [9, top + 2, 9], '#handle', '#handle', '#handle', 'knob'))
    return {
        'parent': 'minecraft:block/block', 'ambientocclusion': False,
        'textures': {'particle': f'{NS}:block/bamboo_basket_side', 'side': f'{NS}:block/bamboo_basket_side',
                     'top': f'{NS}:block/bamboo_basket_top', 'bottom': f'{NS}:block/bamboo_basket_bottom',
                     'handle': f'{NS}:block/bamboo_basket_handle'},
        'elements': els,
    }


def cushion_template():
    return {
        'parent': 'minecraft:block/block',
        'textures': {'particle': '#wool'},
        'elements': [
            box([1, 0, 1], [15, 3, 15], '#wool', '#wool', '#wool', 'cushion'),
            box([2, 3, 2], [14, 4, 14], '#wool', '#wool', '#wool', 'puff'),
        ],
    }


def loot_self(block, item=None, modifier=None):
    """26.3's loot shape: "condition" and "modifier", each entry typed by "type"."""
    entry = {'type': 'minecraft:item', 'name': f'{NS}:{item or block}'}
    if modifier:
        entry['modifier'] = modifier
    return {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [entry], 'condition': 'minecraft:survives_explosion'}],
            'random_sequence': f'{NS}:blocks/{block}'}


def gen_json():
    # the wok
    write(f'{A}/models/block/wok.json', wok_model())
    write(f'{A}/blockstates/wok.json', {'variants': {
        f'facing={f},heated={h}': ({'model': f'{NS}:block/wok', 'y': r} if r else {'model': f'{NS}:block/wok'})
        for f, r in (('north', 0), ('east', 90), ('south', 180), ('west', 270)) for h in ('false', 'true')}})
    write(f'{A}/items/wok.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:block/wok'}})
    write(f'{D}/{NS}/loot_table/blocks/wok.json', loot_self('wok'))
    # the steamer
    for b in (1, 2, 3):
        write(f'{A}/models/block/bamboo_steamer_{b}.json', steamer_model(b))
    write(f'{A}/blockstates/bamboo_steamer.json', {'variants': {
        f'baskets={b}': {'model': f'{NS}:block/bamboo_steamer_{b}'} for b in (1, 2, 3)}})
    write(f'{A}/items/bamboo_steamer.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:block/bamboo_steamer_1'}})
    write(f'{D}/{NS}/loot_table/blocks/bamboo_steamer.json', loot_self('bamboo_steamer', modifier=[
        {'type': 'minecraft:set_count', 'count': b, 'condition': {'type': 'minecraft:match_block',
         'blocks': f'{NS}:bamboo_steamer', 'state': {'baskets': str(b)}}} for b in (2, 3)]))
    write(f'{D}/{NS}/recipe/bamboo_steamer.json', {
        'type': 'minecraft:crafting_shaped', 'category': 'misc',
        'key': {'B': 'minecraft:bamboo', 'S': 'minecraft:string'},
        'pattern': ['BSB', 'B B', 'BBB'], 'result': {'id': f'{NS}:bamboo_steamer'}})
    # sticky rice: rice's own models (no new art), grain at the end
    write(f'{A}/blockstates/sticky_rice_crop.json', {'variants': {
        f'age={a}': {'model': f'{NS}:block/rice_stage{a // 2}'} for a in range(8)}})
    write(f'{D}/{NS}/loot_table/blocks/sticky_rice_crop.json', {
        'type': 'minecraft:block', 'modifier': {'type': 'minecraft:explosion_decay'},
        'pools': [
            {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{NS}:sticky_rice'}]},
            {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{NS}:sticky_rice', 'modifier': [
                {'type': 'minecraft:apply_bonus', 'enchantment': 'minecraft:fortune',
                 'formula': 'minecraft:binomial_with_bonus_count', 'parameters': {'extra': 2, 'probability': 0.5714286}}]}],
             'condition': {'type': 'minecraft:match_block', 'blocks': f'{NS}:sticky_rice_crop', 'state': {'age': '7'}}},
        ], 'random_sequence': f'{NS}:blocks/sticky_rice_crop'})
    # cushions
    write(f'{A}/models/block/floor_cushion.json', cushion_template())
    for c in COLORS:
        cid = f'{c}_floor_cushion'
        write(f'{A}/models/block/{cid}.json', {'parent': f'{NS}:block/floor_cushion', 'textures': {'wool': f'minecraft:block/{c}_wool'}})
        write(f'{A}/blockstates/{cid}.json', {'variants': {'': {'model': f'{NS}:block/{cid}'}}})
        write(f'{A}/items/{cid}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:block/{cid}'}})
        write(f'{D}/{NS}/loot_table/blocks/{cid}.json', loot_self(cid))
        write(f'{D}/{NS}/recipe/{cid}.json', {
            'type': 'minecraft:crafting_shaped', 'category': 'building', 'group': 'floor_cushion',
            'key': {'W': f'minecraft:{c}_wool', 'F': 'minecraft:feather'}, 'pattern': ['WFW'],
            'result': {'id': f'{NS}:{cid}', 'count': 2}})
    # item icons (CC0) and the two drawn from vanilla's
    for item in ICONS:
        write(f'{A}/models/item/{item}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{item}'}})
        write(f'{A}/items/{item}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{item}'}})
    write(f'{A}/models/item/fish_bones.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'minecraft:item/bone'}})
    write(f'{A}/items/fish_bones.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/fish_bones'}})
    # the burnt wok dish is the stir-fry's icon, drawn charred by a tint (no repainted art)
    write(f'{A}/items/burnt_wok_dish.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/stir_fry',
                                                       'tints': [{'type': 'minecraft:constant', 'value': -11977412}]}})
    write(f'{A}/models/item/stir_fry.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/stir_fry'}})
    write(f'{D}/{NS}/recipe/bone_meal_from_fish_bones.json', {
        'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'group': 'bonemeal',
        'ingredients': [f'{NS}:fish_bones'], 'result': {'id': 'minecraft:bone_meal'}})


def gen_icons(cc0):
    from PIL import Image
    for item, (src, _pack) in ICONS.items():
        crop = None
        if '@' in src:
            src, rect = src.split('@')
            crop = tuple(int(v) for v in rect.split(','))
        im = Image.open(os.path.join(cc0, src)).convert('RGBA')
        if crop:
            im = im.crop(crop)
        if im.size != (16, 16):
            im = im.resize((16, 16), Image.BOX)
            px = im.load()
            for y in range(16):
                for x in range(16):
                    r, g, b, a = px[x, y]
                    px[x, y] = (r, g, b, 255 if a >= 128 else 0)
        im.save(f'{A}/textures/item/{item}.png')


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--cc0')
    args = ap.parse_args()
    gen_json()
    if args.cc0:
        gen_icons(args.cc0)

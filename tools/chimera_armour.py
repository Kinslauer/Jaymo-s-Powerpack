"""Run from the repo root with the private Chimera's Knights archive as the only argument.
Run tools/gen_armour_kinds.py afterwards to refresh warmth tags.
Read in memory. Emit only Kingdoms' baked models, Java resources and item catalogue.
"""
from collections import Counter, defaultdict
from io import BytesIO
import json
from pathlib import Path
import re
import sys
from zipfile import ZipFile

from PIL import Image
import bbmodel_bake
import gen_guns_geckolib as bb

root = Path('kingdoms/src/main/resources')
assets = root / 'assets/jaymoskingdoms'
data = root / 'data'
pack = ZipFile(sys.argv[1])
ns = 'jaymoskingdoms:'
catalogue = {}
lang = {}
tags = defaultdict(list)


def read(path):
    return json.loads(pack.read(path).decode('utf-8-sig'))


def image(path):
    return Image.open(BytesIO(pack.read('RP copy/' + path + '.png'))).convert('RGBA')


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(obj, Image.Image):
        obj.save(path)
    else:
        compact = 'bbmodels' in path.parts or 'elements' in obj
        path.write_text(json.dumps(obj, indent=None if compact else 2) + '\n', encoding='utf8')


def files(folder):
    return sorted(n for n in pack.namelist() if n.startswith(folder + '/') and n.endswith('.json'))


def cube(c):
    e = bb.frontier_cube(c, (0, 0, 0), (0, 0, 0), 1)
    if c.get('mirror') and isinstance(c['uv'], list):
        faces = e['faces']
        faces['east'], faces['west'] = faces['west'], faces['east']
        for face in faces.values():
            u, v, x, y = face['uv']
            face['uv'] = [x, v, u, y]
    return e


def bake(model, geo, skin):
    # Keep the six moving limbs separate. The renderer supplies their animated pivots.
    desc = geo['description']
    size = desc['texture_width'], desc['texture_height']
    nodes = {}
    roots = []
    for b in geo['bones']:
        x, y, z = b['pivot']
        i, j, k = b.get('rotation', (0, 0, 0))
        pieces = [cube(c) for c in b.get('cubes', [])]
        nodes[b['name']] = bb.group(b['name'], (-x, y, z), pieces, (-i, -j, k))
    for b in geo['bones']:
        parent = nodes.get(b.get('parent'))
        (parent['children'] if parent else roots).append(nodes[b['name']])
    project = bb.project(model, roots, [bb.texture_entry(model, skin, size)], size)
    mesh, atlas, _ = bbmodel_bake.bake(project)
    for b in mesh['bones']:
        if b['parent'] < 0:
            if b['name'] == 'root_item':
                # The large standard has only a planted model. Sling it like the smaller one.
                b.update(name='body', pivot=[0, 9, 3.8], rot=[-0.175, 0, 0])
                for child in mesh['bones'][1:]:
                    if child['parent'] == 0:
                        child['pivot'][1] += 16
                    child['pivot'] = [round(v * .56, 5) for v in child['pivot']]
                    for quad in child['quads']:
                        for i in range(0, 20, 5):
                            quad[i:i+3] = [round(v * .56, 5) for v in quad[i:i+3]]
            else:
                assert b['name'] in ('head', 'body', 'rightArm', 'leftArm', 'rightLeg', 'leftLeg')
                b['pivot'][:2] = [0, 0]
    assert any(b['quads'] for b in mesh['bones'])
    save(assets / f'bbmodels/blossom/{model}.json', mesh)
    return atlas


def placed(name, geo, skin, big):
    # Two baked halves. Split only the pole, keeping the original crossbar, ties and cloth UVs.
    halves = {'lower': [], 'upper': []}
    scale = .39 if big else .51
    for b in geo['bones']:
        for c in b.get('cubes', []):
            e = cube(c)
            def point(p):
                return [round(8 + p[0]*scale, 5), round(p[1]*scale, 5), round(5 + p[2]*scale, 5)]
            grow = e.get('inflate', 0)
            lo = point([v-grow for v in e['from']])
            hi = point([v+grow for v in e['to']])
            half = 'lower' if hi[1] <= 16 else 'upper'
            faces = {}
            for side, face in e['faces'].items():
                uv = [round(v/8, 6) for v in face['uv']]
                if uv[0] != uv[2] and uv[1] != uv[3]:
                    faces[side] = dict(texture='#flag', uv=uv, rotation=face.get('rotation', 0))
            if not faces:
                continue
            if b['name'] == 'Pole':
                halves['lower'].append({'from': [lo[0], 0, lo[2]], 'to': [hi[0], 16, hi[2]], 'faces': faces})
                lo[1] = 16
            shift = 16 if half == 'upper' else 0
            lo[1] -= shift
            hi[1] -= shift
            element = {'from': lo, 'to': hi, 'faces': faces}
            if 'rotation' in c:
                origin = point(e['origin'])
                origin[1] -= shift
                element['rotation'] = dict(axis='x', angle=e['rotation'][0], origin=origin)
            assert all(-16 <= x <= 32 for x in lo + hi)
            halves[half].append(element)
    save(assets / f'textures/block/{name}.png', skin)
    variants = {}
    for half, elements in halves.items():
        model = f'{name}_{half}'
        save(assets / f'models/block/{model}.json', dict(textures=dict(particle='#flag', flag=ns+'block/'+name),
                                                         elements=elements, ambientocclusion=False))
        for i, facing in enumerate(('north', 'east', 'south', 'west')):
            variants[f'facing={facing},half={half}'] = dict(model=ns+'block/'+model, y=i*90)
    save(assets / f'blockstates/{name}.json', dict(variants=variants))
    condition = dict(type='minecraft:match_block', blocks=ns+name, state=dict(half='lower'))
    pool = dict(rolls=1, condition=condition, entries=[dict(type='minecraft:item', name=ns+name)])
    save(data / f'jaymoskingdoms/loot_table/blocks/{name}.json', dict(type='minecraft:block', pools=[pool]))


def title(name):
    if name.startswith('ronin_attire_'):
        return name[13:].replace('_', ' ').title() + ' Ronin Attire'
    if name.startswith('daimyo_samurai_armour_'):
        return name.split('_')[-1].title() + ' Daimyo Armour'
    if name == 'samurai_armour_jinbaori':
        return 'Daimyo Armour with Jinbaori'
    if 'kabuto' in name:
        number = re.search(r'\d', name)
        colour = next((c.title()+' ' for c in ('red', 'black') if c in name), '')
        return colour + name.split('_')[0].title() + ' Kabuto ' + ('I','II','III','IV','V','VI','VII')[int(number[0])-1 if number else 0]
    return name.replace('_', ' ').title()


def item(name, label, kind, source, look):
    model = look['geometry']['default'].split('.')[1].removeprefix('knights_')
    skin = image(look['textures']['default'])
    atlas = bake(model, geometries[look['geometry']['default']], skin)
    save(assets / f'textures/entity/bb/blossom/{name}.png', atlas)
    save(assets / f'textures/item/{name}.png', image(icons[source]['textures']))
    save(assets / f'items/{name}.json', dict(model=dict(type='minecraft:model', model=ns+'item/'+name)))
    save(assets / f'models/item/{name}.json', dict(parent='minecraft:item/generated', textures=dict(layer0=ns+'item/'+name)))
    lang['item.jaymoskingdoms.'+name] = label
    catalogue[name] = dict(model=model, kind=kind)
    if kind == 'banner':
        lang['block.jaymoskingdoms.'+name] = label
        return
    metal = kind in ('helm', 'suit', 'mask')
    tags['jaymoskingdoms/tags/item/light_armor'].append(ns+name)
    # Kitchen's warmth tags are generated by gen_armour_kinds.kingdoms from this catalogue.
    if metal:
        tags['jaymospowers/tags/item/mail_armor'].append(ns+name)
    slot = dict(helm='head', suit='chest', robes='chest', mask='foot', mino='foot')[kind]
    tags['minecraft/tags/item/'+slot+'_armor'].append(ns+name)


icons = read('RP copy/textures/item_texture.json')['texture_data']
looks = {d['identifier'].split(':')[1]: d for n in files('RP copy/attachables')
         for d in [read(n)['minecraft:attachable']['description']]}
geometries = {}
for n in files('RP copy/models/entity'):
    if re.search('kabuto|ronin|mask|sashimono|samurai|menpo|jinbaori', n, re.I):
        for geo in read(n)['minecraft:geometry']:
            geometries[geo['description']['identifier']] = geo

for path in files('BP/items/Armour'):
    entry = read(path)['minecraft:item']
    name = entry['description']['identifier'].split(':')[1]
    if name == 'sugegasa':
        continue
    slot = entry['components']['minecraft:wearable']['slot'].split('.')[-1]
    kind = dict(head='helm', chest='suit', feet='mask')[slot]
    if name.startswith('ronin_'):
        kind = 'mino' if name == 'ronin_mino' else 'robes'
    item(name, title(name), kind, entry['components']['minecraft:icon'], looks[name])

for path in files('RP copy/entity/Banners'):
    entity = read(path)['minecraft:client_entity']['description']
    source = Path(path).stem
    colour = 'red' if 'yakedo' in source else 'black'
    big = 'big' in source
    prefix = 'ruined_big_' if 'ruined' in source else 'big_' if big else ''
    name = 'sashimono_'+prefix+colour
    label = (prefix+colour+'_lacquer_sashimono').replace('_', ' ').title()
    item(name, label, 'banner', source, entity if big else looks[source])
    placed(name, geometries[entity['geometry']['default']], image(entity['textures']['default']), big)

counts = Counter(v['kind'] for v in catalogue.values())
assert counts == dict(helm=25, suit=6, robes=14, mask=12, mino=1, banner=6), counts
assert len(set(lang.values())) == len(catalogue)
for path, values in tags.items():
    target = data / (path+'.json')
    existing = json.loads(target.read_text()) if target.exists() else dict(values=[])
    ids = {v if isinstance(v, str) else v['id'] for v in existing['values']}
    additions = [v for v in values if v not in ids]
    if additions:
        if target.exists():
            text = target.read_text()
            end = text.rindex(']')
            indent = '\t' if '\n\t' in text else '  '
            values = (',\n'+indent*2).join(map(json.dumps, additions))
            target.write_text(text[:end].rstrip()+',\n'+indent*2+values+'\n'+indent+text[end:])
        else:
            save(target, dict(values=values))
lang['item.jaymoskingdoms.blossom_wear.mask'] = 'Wear in the boots slot to keep your helmet on.'
lang['item.jaymoskingdoms.blossom_wear.mino'] = 'Wear in the boots slot over your armour.'
lang['item.jaymoskingdoms.blossom_wear.banner'] = 'Wear in the leggings slot or plant on firm ground.'
lang['tailor.jaymoskingdoms.wear_set.ronin'] = 'Ronin clothes'
lang['tailor.jaymoskingdoms.wear_set.sashimono'] = 'Sashimono'
save(assets / 'lang/parts/blossom_armour.json', lang)
save(root / 'blossom_armour.json', catalogue)
print(counts)

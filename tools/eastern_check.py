#!/usr/bin/env python3
"""Checks theblackchimera's Epic Knights pieces in Kingdoms (tools/chimera_eastern.py), from the repo root:

    python tools/eastern_check.py

Every item is registered (its catalogue, or EasternArms), and has an item model, the models and textures that names, a
worn shape and skin if it is armour, a name, its tags, and a way to come by it: a recipe, the smithing anvil or a tailor. And
no bench recipe of theirs asks for the same thing as another in the repo. Exits 1 with a list if anything is missing."""
import glob
import json
from pathlib import Path
import re
import sys

ROOT = Path('kingdoms/src/main/resources')
ASSETS, DATA = ROOT / 'assets/jaymoskingdoms', ROOT / 'data'
NS = 'jaymoskingdoms:'
wrong = []


def load(path):
    return json.loads(Path(path).read_text(encoding='utf8'))


def names(node, key):
    """Every string under {key} anywhere in a json."""
    if isinstance(node, dict):
        for k, v in node.items():
            if k == key and isinstance(v, str):
                yield v
            else:
                yield from names(v, key)
    elif isinstance(node, list):
        for v in node:
            yield from names(v, key)


lang = load(ASSETS / 'lang/parts/eastern_armour.json')
worn = load(ROOT / 'eastern_armour.json')
items = [k.split('.')[2] for k in lang if k.startswith('item.') and k.count('.') == 2]

# --- registered ---
java = Path('kingdoms/src/main/java/com/jaymoskingdoms/EasternArms.java').read_text(encoding='utf8')
arms = re.findall(r'new Arm\("(\w+)"', java)
tiers = re.findall(r'new Tier\("(\w+)"', java)
registered = set(worn) | {f'{t}_{a}' for t in tiers for a in arms} | {t + '_katana_blade' for t in tiers if t != 'netherite'}
registered |= set(re.findall(r'item\("(\w+)"', java)) | set(re.findall(r'"(\w+)"', java[java.index('MAKINGS = {'):java.index('};')]))
for i in sorted(set(items) ^ registered):
    wrong.append(f'{i}: ' + ('named but not registered' if i in items else 'registered but has no name'))

# --- how it is come by ---
got = {}
for path in glob.glob(str(DATA / 'jaymoskingdoms/recipe/epic_knights/*.json')):
    r = load(path)
    if r['type'] != 'minecraft:crafting_dye':
        got.setdefault(r['result']['id'].removeprefix(NS), 'smithing table' if 'smithing' in r['type'] else 'bench')
forge = Path('src/main/java/com/jaymospowers/tinkering/smithing/HeraldryForging.java').read_text(encoding='utf8')
forged_arms = re.findall(r'CHIMERA_ARMS\.put\("(\w+)"', forge)
metals = re.findall(r'ARM_METALS\.put\("(\w+)"', forge)
assets = set(re.findall(r'"jaymoskingdoms", "(blossom_steel|knights_\w+)"', forge))
blossom = Path('kingdoms/src/main/java/com/jaymoskingdoms/BlossomArmour.java').read_text(encoding='utf8')
stuff = dict(re.findall(r'"(\w+)", Armory\.material\("(\w+)"', blossom), samurai='blossom_steel', cloth='blossom_cloth')
tailor = Path('kingdoms/src/main/java/com/jaymoskingdoms/TailorWear.java').read_text(encoding='utf8')
sewn = tuple(s + '_' for s in re.findall(r'blossom\("(\w+)"\)', tailor))
sewn_odd = set(re.findall(r'"(\w+)"', tailor[tailor.index('EASTERN = {'):tailor.index('};', tailor.index('EASTERN = {'))]))
for m in metals:
    for a in forged_arms:
        got.setdefault(f'{m}_{a}', 'anvil')
for name, piece in worn.items():
    if stuff[piece['stuff']] in assets:
        got.setdefault(name, 'anvil')
    if name.startswith(sewn) or name in sewn_odd:
        got[name] = 'tailor'
# diamond gear is never made or found (Powers' NoDiamondGear)
never = {i for i in items if i.startswith('diamond_')}
for i in items:
    if i not in got and i not in never:
        wrong.append(f'{i}: no way to come by it')
for i in never & set(got):
    wrong.append(f'{i}: diamond gear can be made')

# --- art ---
def art(i, model, seen=()):
    if not model.startswith(NS):
        return
    path = ASSETS / 'models' / (model.removeprefix(NS) + '.json')
    if not path.exists():
        wrong.append(f'{i}: no model {model}')
        return
    m = load(path)
    for t in m.get('textures', {}).values():
        if t.startswith(NS) and not (ASSETS / 'textures' / (t.removeprefix(NS) + '.png')).exists():
            wrong.append(f'{i}: no texture {t}')
    for d in m.get('display', {}).values():
        if any(abs(v) > 80 for v in d.get('translation', ())) or any(abs(v) > 4 for v in d.get('scale', ())):
            wrong.append(f'{i}: the game cuts this display short')


for i in items:
    path = ASSETS / f'items/{i}.json'
    if not path.exists():
        wrong.append(f'{i}: no item model')
        continue
    for model in names(load(path), 'model'):
        art(i, model)
for name, piece in worn.items():
    for path in [f'bbmodels/blossom/{piece["model"]}.json', f'textures/entity/bb/blossom/{name}.png'] + (
            [f'textures/entity/bb/blossom/{name}_dyed.png'] if piece.get('dyed') else []):
        if not (ASSETS / path).exists():
            wrong.append(f'{name}: no {path}')

# --- tags ---
tagged = {}
for path in glob.glob(str(DATA / '*/tags/item/**/*.json'), recursive=True):
    where = Path(path).relative_to(DATA).as_posix().replace('/tags/item/', ':').removesuffix('.json')
    for v in load(path)['values']:
        tagged.setdefault(v if isinstance(v, str) else v['id'], set()).add(where)
SLOT = dict(helm='head', hat='head', suit='chest', robes='chest', legs='leg', mask='foot', coat='foot')
for i in items:
    have = tagged.get(NS + i, set())
    if i in worn:
        p = worn[i]
        need = {f'minecraft:{SLOT[p["kind"]]}_armor', f'jaymospowers:{p["make"]}_armor', f'jaymoskitchen:armour_kind/{p["make"]}'}
        if not have & {'jaymoskingdoms:light_armor', 'jaymoskingdoms:heavy_armor'}:
            wrong.append(f'{i}: neither light nor heavy armour')
    elif i in ('yumi', 'saracen_bow'):
        need = {'minecraft:enchantable/bow'}
    elif i.endswith('bo_staff'):
        need = {'jaymoskingdoms:form_staves', 'jaymospowers:crushing'}
    elif i.endswith('_bardiche'):
        need = {'minecraft:axes'}
    elif i.endswith(tuple('_' + a for a in arms)) and not i.endswith('_pattern'):
        need = {'minecraft:swords'}
    else:
        need = set()
    for t in sorted(need - have):
        wrong.append(f'{i}: not in {t}')

# --- two bench recipes for one grid ---
def grid(r):
    rows = r['pattern']
    width = max(map(len, rows))
    rows = [row.ljust(width) for row in rows]
    cells = [[json.dumps(r['key'][c]) if c != ' ' else '' for c in row] for row in rows]
    while cells and not any(cells[0]):
        cells.pop(0)
    while cells and not any(cells[-1]):
        cells.pop()
    while all(not row[0] for row in cells):
        cells = [row[1:] for row in cells]
    while all(not row[-1] for row in cells):
        cells = [row[:-1] for row in cells]
    return min(json.dumps(cells), json.dumps([row[::-1] for row in cells]))


grids = {}
for path in glob.glob('*/src/main/resources/data/*/recipe/**/*.json', recursive=True) + glob.glob('src/main/resources/data/*/recipe/**/*.json', recursive=True) \
        + [p for extra in sys.argv[1:] for p in glob.glob(extra + '/**/*.json', recursive=True)]:
    r = load(path)
    if r.get('type') in ('minecraft:crafting_shaped', 'crafting_shaped'):
        grids.setdefault(grid(r), []).append(path)
for paths in grids.values():
    if len(paths) > 1 and any('epic_knights' in Path(p).parts for p in paths):
        wrong.append('the same grid: ' + ', '.join(Path(p).name for p in paths))

counts = {}
for i in items:
    counts[got.get(i, 'never made (diamond)')] = counts.get(got.get(i, 'never made (diamond)'), 0) + 1
print(len(items), 'items,', len(worn), 'of them worn;', ', '.join(f'{n} by {w}' if w != 'never made (diamond)' else f'{n} {w}' for w, n in sorted(counts.items())))
print('\n'.join(wrong) if wrong else 'all there')
sys.exit(bool(wrong))

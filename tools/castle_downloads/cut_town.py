"""Set a castle's houses round it as its town, and write the worldgen files of the lot.

Usage: python3 cut_town.py builds/<castle>.town.json   (run where cut_land.py was, after it cut the castle)

A map's houses stand scattered over its hills, too far off for one structure. Each is cut on its own with a patch of its
ground (cut_land.py, one tile), then all are set down the castle's two long sides, level with its floor. A build that reaches
further than one structure may (127 blocks from its middle) is written as four, one to a quarter (MapBuilds)."""
import sys, json, os, subprocess
here = os.path.dirname(os.path.abspath(__file__))
t = json.load(open(sys.argv[1])); name = t['castle']
castle = json.load(open(os.path.join(here, 'builds', name + '.json')))
data = sys.argv[2] if len(sys.argv) > 2 else os.path.join(here, '../../kingdoms/src/main/resources/data/jaymoskingdoms')
parts = json.load(open(name + '.parts.json'))
from nbtlib import load
def size(p): return [int(v) for v in load(os.path.join('out', p['template'].split(':')[1].split('/', 1)[1] + '.nbt'))['size']]
hx = max(abs(p['dx']) + size(p)[0] // 2 for p in parts); hz = max(abs(p['dz']) + size(p)[2] // 2 for p in parts)
import numpy as np
AH, AD, AW = np.load(castle['area'] + '.npy', mmap_mode='r').shape; AX, _, AZ = castle['origin']
jobs = []
for i, (x0, x1, z0, z1, floor) in enumerate(t.get('houses', [])):
    m = 9
    c = {k: castle[k] for k in ('area', 'origin', 'chunk_entities', 'swap', 'skin') if k in castle}
    c |= {'box': [max(AX, x0 - m), min(AX + AW, x1 + m), max(AZ, z0 - m), min(AZ + AD, z1 + m)], 'bottom': floor - 7, 'top': floor + 60, 'ground': floor, 'blend': 5, 'margin': 2, 'close': 5, 'rise': 3, 'crag': 5, 'tile': 96, 'floating': 2500,
          'id': castle['id'], 'name': f'house_{i}', 'out': castle['out']} | t.get('house', {})
    json.dump(c, open(f'house_{name}_{i}.json', 'w'))
    c_dir = f'w_{name}_{i}'; os.makedirs(c_dir, exist_ok=True)
    for d in ('area', 'out'):
        if not os.path.lexists(os.path.join(c_dir, d)): os.symlink(os.path.abspath(d), os.path.join(c_dir, d))
    jobs.append((i, c_dir, subprocess.Popen([sys.executable, '-I', os.path.join(here, 'cut_land.py'), os.path.abspath(f'house_{name}_{i}.json')], cwd=c_dir, stdout=subprocess.PIPE, text=True)))
    if len(jobs) % 4 == 0:
        for j in jobs[-4:]: j[2].wait()
houses = []
for i, d, p in jobs:
    out = p.communicate()[0]
    if p.returncode: raise SystemExit(f'house {i} failed: {out[-400:]}')
    q = json.load(open(f'{d}/house_{i}.parts.json')); assert len(q) == 1, (i, q); houses.append((q[0], size(q[0]), [l for l in out.split('\n') if 'beds' in l][0].strip()))
# half to the west, half to the east, big ones first so that the two rows come out as long
rows = [[], []]
for h in sorted(houses, key=lambda h: -h[1][2]): min(rows, key=lambda r: sum(x[1][2] for x in r)).append(h)
for side, row in zip((-1, 1), rows):
    if not row: continue
    row.sort(key=lambda h: h[0]['template'])
    long = sum(h[1][2] for h in row); gap = max(2, min(14, (2 * hz - long) // len(row))); z = -(long + gap * (len(row) - 1)) // 2
    for n, (p, s, beds) in enumerate(row):
        p['dx'] = side * (hx + 3 + s[0] // 2 + (n * 5) % 9); p['dz'] = z + s[2] // 2; z += s[2] + gap
        parts.append(p); print(' ', p['template'], s, beds, (p['dx'], p['dz']))
far = [max(abs(p[k]) + size(p)[i] // 2 + 1 for p in parts) for k, i in (('dx', 0), ('dz', 2))]
print(name, 'parts', len(parts), 'reach', far)
g = os.path.join(data, 'worldgen'); s = t['structure']
base = {'type': 'jaymoskingdoms:map_build', 'biomes': f'#jaymoskingdoms:has_structure/{name}', 'step': 'surface_structures', 'terrain_adaptation': 'beard_box', 'spawn_overrides': {}} | s
place = {'type': 'minecraft:random_spread', 'spacing': t['spacing'], 'separation': t['spacing'] * 2 // 5, 'salt': t['salt']} | ({'exclusion_zone': {'other_set': 'minecraft:villages', 'chunk_count': 10}} if t.get('off_villages', True) else {})
def put(path, d):
    with open(os.path.join(g, path), 'w') as f: json.dump(d, f, indent=2); f.write('\n')
if max(far) <= 127 - 8:
    put(f'structure/{name}.json', base | {'parts': parts}); put(f'structure_set/{name}s.json', {'structures': [{'structure': 'jaymoskingdoms:' + name, 'weight': 1}], 'placement': place})
else:
    assert max(far) <= 127 + 96 - 8, far
    for q, qx, qz in (('nw', 0, 0), ('ne', 1, 0), ('sw', 0, 1), ('se', 1, 1)):
        put(f'structure/{name}_{q}.json', base | {'quarter': [qx, qz], 'parts': parts})
        put(f'structure_set/{name}s_{q}.json', {'structures': [{'structure': f'jaymoskingdoms:{name}_{q}', 'weight': 1}],
            'placement': {'type': 'jaymoskingdoms:quarter', 'of': place, 'dx': 6 if qx else -6, 'dz': 6 if qz else -6}})

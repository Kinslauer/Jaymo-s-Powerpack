"""Put a household's villagers into a cut template, one by each bed (head end), as the game's own villager entities."""
import sys, json, nbtlib
from nbtlib import Compound, List, Int, Double, String, Byte, Float
cfg = json.load(open(sys.argv[1]))
t = nbtlib.load(cfg['out'])
pal = t['palette']
def name(i):
    p = pal[i]; return str(p.get('Name', p.get('id'))), p.get('Properties', p.get('properties', {}))
beds = []
for b in t['blocks']:
    n, props = name(int(b['state']))
    if n.endswith('_bed') and str(props.get('part', '')) == 'head':
        beds.append([int(v) for v in b['pos']] + [0.6])
beds.sort(key=lambda p: (p[1], p[0], p[2]))
folk = cfg.get('folk', [])
print('beds', len(beds), beds[:8])
if len(beds) < len(folk):
    # (no bed for them: they stand on the floor nearest the middle, inside)
    import numpy as np
    W, H, D = [int(v) for v in t['size']]
    grid = {}
    for b in t['blocks']:
        grid[tuple(int(v) for v in b['pos'])] = name(int(b['state']))[0]
    fy = cfg['floor'] - cfg['bottom']
    AIRS = ('minecraft:air', 'minecraft:cave_air')
    spots = []
    for (x, y, z), n in grid.items():
        if fy <= y <= fy + 8 and n in AIRS and grid.get((x, y + 1, z)) in AIRS:
            under = grid.get((x, y - 1, z), '')
            if under and under not in AIRS and 'leaves' not in under and 'water' not in under and 'fence' not in under and 'wall' not in under:
                roofed = any(grid.get((x, yy, z), 'minecraft:air') not in AIRS for yy in range(y + 2, min(H, y + 8)))
                if roofed:
                    spots.append((abs(x - W / 2) + abs(z - D / 2) + y, [x, y, z, 0.0]))
    spots.sort()
    for _, p in spots[:len(folk) - len(beds)]:
        beds.append(p)
    print('floor spots', beds)
ents = [e for e in t['entities'] if str(e['nbt']['id']) != 'minecraft:villager']
for i, f in enumerate(folk):
    x, y, z, dy = beds[i]
    nbt = Compound({'id': String('minecraft:villager'), 'PersistenceRequired': Byte(1), 'Xp': Int(1),
                    'VillagerData': Compound({'level': Int(2), 'profession': String(f['profession']), 'type': String(f['type'])}),
                    'Rotation': List[Float]([Float(0), Float(0)]), 'Motion': List[Double]([Double(0)] * 3)})
    if f.get('baby'):
        nbt['Age'] = Int(-24000)
    pos = [x + 0.5, y + dy, z + 0.5]
    nbt['Pos'] = List[Double]([Double(v) for v in pos])
    ents.append(Compound({'pos': List[Double]([Double(v) for v in pos]), 'blockPos': List[Int]([Int(x), Int(y), Int(z)]), 'nbt': nbt}))
t['entities'] = List[Compound](ents)
t.save(cfg['out'], gzipped=True)
print('entities', [(str(e['nbt']['id'])) for e in t['entities']])

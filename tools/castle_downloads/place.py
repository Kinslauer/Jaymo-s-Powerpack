"""Bring cut builds into the mod: their tiles, beds and chests where they have too few, and their worldgen files.

Usage: python3 -I place.py <folder of Volume.java's arrays> <folder the builds were cut in> <name>...   (after cut_land.py)

places.json says for each what kind of place it wants, how rare it is, the box of its main hall (`seat`, from the build's middle
and its ground), how many beds (`beds`) and chests by room (`chests`) to set in it. Beds and chests go indoors, on whole floors
against a wall with room to walk by, spread out. `mills` puts Jaymo's Kitchen's windmills on a wall: each a hub in the open air,
the way its shaft runs in, how many blocks level, and the height of the grindstone it turns below. A build wider than one structure may reach is written as a square of them
(`split` each way: MapBuilds' quarter and grid)."""
import glob, json, os, re, shutil, sys, zlib
import numpy as np, nbtlib
from nbtlib import Compound, Int, List, String
from scipy import ndimage as nd

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, '../../kingdoms/src/main/resources/data/jaymoskingdoms')
PLACES = json.load(open(os.path.join(HERE, 'places.json')))
LAND = ['plains', 'sunflower_plains', 'meadow', 'cherry_grove', 'forest', 'flower_forest', 'birch_forest', 'old_growth_birch_forest', 'dark_forest', 'taiga', 'old_growth_pine_taiga',
        'old_growth_spruce_taiga', 'windswept_hills', 'windswept_forest', 'windswept_gravelly_hills', 'savanna', 'savanna_plateau', 'jungle', 'sparse_jungle', 'bamboo_jungle', 'grove', 'snowy_plains',
        'snowy_taiga', 'swamp']
OPEN = re.compile(r'^(none|air|cave_air|void_air)$|carpet|torch|button|_sign|pressure|banner|flower|grass$|vine|candle|redstone_wire')
WHOLE = re.compile(r'(planks|stone|bricks?|cobble\w*|andesite|granite|diorite|deepslate|tuff|terracotta|concrete|quartz_block|smooth_quartz|_log|_wood|wool|tiles|sandstone|prismarine|calcite|blackstone|mud_bricks|dirt|grass_block|podzol|obsidian|_ore|purpur_block)$')
STEP = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}




def spots(vol, meta, want, seed, seat, long):
    """`want` places for a bed (`long`: two blocks) or a chest: (x, y, z, facing) of its foot, facing its head or the room."""
    H, D, W = vol.shape
    names = [s.split('[')[0].split(':')[-1] for s in meta['palette']]
    free = np.array([bool(OPEN.search(n)) for n in names])[vol]
    whole = np.array([bool(WHOLE.search(n)) for n in names])[vol]
    clear = np.array([n in ('none', 'air', 'cave_air') for n in names])[vol]
    stand = np.zeros_like(free)
    stand[1:-1] = whole[:-2] & clear[1:-1] & free[2:]
    solid = ~free
    roofed = np.zeros_like(free)
    for up in range(2, 9):
        roofed[:-up] |= solid[up:]
    stand &= roofed
    stand[:max(0, -meta['origin'][1] - 5)] = False                      # (not down in the footings)
    rng = np.random.default_rng(zlib.crc32(seed.encode()))
    ys, zs, xs = np.nonzero(stand[:, 3:-3, 3:-3]); zs = zs + 3; xs = xs + 3
    order = rng.permutation(len(ys)); out = []
    x0, y0, z0 = meta['origin']
    for apart in (9, 6, 4, 3):
        for i in order:
            if len(out) >= want:
                return out
            y, z, x = int(ys[i]), int(zs[i]), int(xs[i])
            if seat and seat[0] - 2 <= x + x0 <= seat[3] + 2 and seat[1] - 2 <= y + y0 <= seat[4] and seat[2] - 2 <= z + z0 <= seat[5] + 2:
                continue
            if any(abs(x - a[0]) + abs(z - a[2]) + 2 * abs(y - a[1]) < apart for a in out):
                continue
            if any('door' in names[vol[y, z + b, x + a]] or 'ladder' in names[vol[y, z + b, x + a]] for a in (-2, -1, 0, 1, 2) for b in (-2, -1, 0, 1, 2)):
                continue
            for face, (dx, dz) in STEP.items():
                if long:
                    hz, hx = z + dz, x + dx
                    # its head against a wall, a floor under both halves, and a way by it on one side
                    if stand[y, hz, hx] and solid[y, hz + dz, hx + dx] and (stand[y, z + dx, x + dz] and stand[y, hz + dx, hx + dz] or stand[y, z - dx, x - dz] and stand[y, hz - dx, hx - dz]):
                        out.append((x, y, z, face)); break
                elif solid[y, z - dz, x - dx] and stand[y, z + dz, x + dx] and stand[y, z + 2 * dz, x + 2 * dx]:
                    out.append((x, y, z, face)); break
    return out


def windmill(hub, way, level, stone):
    """A windmill's blocks: its hub, a level shaft in through the wall, a corner, a shaft down to a grindstone on a plinth, and a step up to it."""
    dx, dz = STEP[way]; back = next(f for f, d in STEP.items() if d == (-dx, -dz)); K = 'jaymoskitchen:'
    x, y, z = hub; cx, cz = x + dx * level, z + dz * level
    out = [((x, y, z), K + 'windmill', {'facing': way}, None)]
    out += [((x + dx * i, y, z + dz * i), K + 'shaft', {'axis': 'x' if dx else 'z', 'turning': 'false'}, None) for i in range(1, level)]
    out.append(((cx, y, cz), K + 'shaft_corner', {'facing': back, 'up': 'false', 'turning': 'false'}, None))
    out += [((cx, q, cz), K + 'shaft', {'axis': 'y', 'turning': 'false'}, None) for q in range(stone + 1, y)]
    out.append(((cx, stone, cz), K + 'grindstone', {'facing': way}, None))
    out += [((cx, q, cz), 'minecraft:chiseled_stone_bricks', {}, None) for q in range(2, stone)]
    out.append(((cx + dx, 2, cz + dz), 'minecraft:stone_brick_stairs', {'facing': back, 'half': 'bottom', 'shape': 'straight', 'waterlogged': 'false'}, None))
    return out


def main(arrays, cut, name):
    p = PLACES[name]
    parts = json.load(open(f'{cut}/{name}/{name}.parts.json'))
    files = {os.path.basename(f)[:-4]: f for f in glob.glob(f'{cut}/{name}/out/**/*.nbt', recursive=True)}
    out = f'{DATA}/structure/download/{name}'
    shutil.rmtree(out, ignore_errors=True); os.makedirs(out)
    for q in parts:
        t = q['template'].split('/')[-1]
        shutil.copyfile(files[t], f'{out}/{t}.nbt')
    if p.get('beds') or p.get('chests') or p.get('mills'):
        meta = json.load(open(f'{arrays}/{name}.json'))
        vol = np.fromfile(f'{arrays}/{name}.i16', '<i2').reshape(meta['shape'])
        x0, y0, z0 = meta['origin']
        puts = []
        for x, y, z, face in spots(vol, meta, p.get('beds', 0), name + 'bed', p.get('seat'), True):
            dx, dz = STEP[face]; bed = f"minecraft:{p['bed']}_bed"
            puts.append(((x + x0, y + y0, z + z0), bed, {'facing': face, 'occupied': 'false', 'part': 'foot'}, None))
            puts.append(((x + dx + x0, y + y0, z + dz + z0), bed, {'facing': face, 'occupied': 'false', 'part': 'head'}, None))
            vol[y, z, x] = vol[y, z + dz, x + dx] = -1 % len(meta['palette'])
        beds = len(puts) // 2
        for mill in p.get('mills', []):
            puts += windmill(*mill)
        rooms = [r for r, n in p.get('chests', {}).items() for _ in range(n)]
        for (x, y, z, face), room in zip(spots(vol, meta, len(rooms), name + 'chest', p.get('seat'), False), rooms):
            table = room if '_' in room else 'castle_' + room
            puts.append(((x + x0, y + y0, z + z0), 'minecraft:chest', {'facing': face, 'type': 'single', 'waterlogged': 'false'}, f'jaymoskingdoms:chests/{table}'))
        print(name, 'beds', beds, 'chests', sum(u[3] is not None for u in puts), 'of', len(rooms), 'mills', len(p.get('mills', [])))
        left = list(puts)
        import gzip, struct
        for q in parts:
            t = f"{out}/{q['template'].split('/')[-1]}.nbt"
            with gzip.open(t) as g:
                head = g.read()
            i = head.find(b'\x09\x00\x04size\x03\x00\x00\x00\x03')
            w, h, d = struct.unpack('>3i', head[i + 12:i + 24]) if i >= 0 else [int(v) for v in nbtlib.load(t)['size']]
            cx, cz = q['dx'] - w // 2, q['dz'] - d // 2
            mine = [u for u in left if cx <= u[0][0] < cx + w and cz <= u[0][2] < cz + d]
            if not mine:
                continue
            f = nbtlib.load(t); at = {tuple(int(v) for v in b['pos']): b for b in f['blocks']}
            key = 'id' if 'id' in f['palette'][0] else 'Name'; props = 'properties' if any('properties' in e for e in f['palette']) else 'Properties'
            for (x, y, z), block, state, loot in mine:
                e = Compound({key: String(block), props: Compound({k: String(v) for k, v in state.items()})})
                f['palette'].append(e)
                pos = (x - cx, y + q['ground'], z - cz)
                b = at.get(pos)
                if b is None:
                    b = Compound({'pos': List[Int]([Int(v) for v in pos]), 'state': Int(0)}); f['blocks'].append(b)
                b['state'] = Int(len(f['palette']) - 1)
                b.pop('nbt', None)
                if loot:
                    b['nbt'] = Compound({'id': String(block), 'LootTable': String(loot)})
            f.save(t)
            left = [u for u in left if u not in mine]
        assert not left, left[:3]
    seat = p.get('seat')
    if seat:
        mx, mz = (seat[0] + seat[3]) / 2, (seat[2] + seat[5]) / 2
        min(parts, key=lambda q: (q['dx'] - mx) ** 2 + (q['dz'] - mz) ** 2)['seat'] = seat
    base = {'type': 'jaymoskingdoms:map_build', 'biomes': f'#jaymoskingdoms:has_structure/{name}', 'step': 'surface_structures',
            'terrain_adaptation': 'none' if p['structure']['where'] in ('sky', 'sea') else 'beard_box', 'spawn_overrides': {}} | p['structure']
    if p['structure']['where'] == 'sky':
        base['footing'] = 'minecraft:air'
    place = dict(p['set'])
    spread = lambda s: {'type': 'minecraft:random_spread', 'spacing': s['spacing'], 'separation': s['spacing'] * 2 // 5, 'salt': s['salt']} | (
        {} if p['structure']['where'] == 'sky' or name == 'rust_factory' else {'exclusion_zone': {'other_set': 'minecraft:villages', 'chunk_count': 10}})
    if 'type' not in place:
        place = spread(place)
    elif 'of' in place:
        place['of'] = spread(place['of'])
    b = p['biomes']
    values = [b] if isinstance(b, str) and b[0] == '#' else ['minecraft:' + v for v in (LAND if b == 'mohknee' else b)]
    if values[0].startswith('#jaymospowers'):
        values = [{'id': values[0], 'required': False}]
    put(f'tags/worldgen/biome/has_structure/{name}.json', {'replace': False, 'values': values})
    n = p.get('split', 1)
    for old in glob.glob(f'{DATA}/worldgen/structure/{name}*.json') + glob.glob(f'{DATA}/worldgen/structure_set/{name}*.json'):
        os.remove(old)
    for i in range(n):
        for j in range(n):
            tail, more, at = '', {}, place
            if n == 2:
                tail = '_' + 'ns'[j] + 'we'[i]; more = {'quarter': [i, j]}; off = (12 * i - 6, 12 * j - 6)
            elif n > 2:
                tail = f'_{i}_{j}'; more = {'grid': [i, j, n]}; off = (i * 10 - (n - 1) * 5, j * 10 - (n - 1) * 5)
            if n > 1:
                at = place | {'dx': off[0], 'dz': off[1]} if place['type'].endswith(':lone') else {'type': 'jaymoskingdoms:quarter', 'of': place, 'dx': off[0], 'dz': off[1]}
            put(f'worldgen/structure/{name}{tail}.json', base | more | {'parts': parts})
            put(f'worldgen/structure_set/{name}{tail}.json', {'structures': [{'structure': f'jaymoskingdoms:{name}{tail}', 'weight': 1}], 'placement': at})


def put(path, d):
    path = os.path.join(DATA, path); os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(d, f, indent=2); f.write('\n')


if __name__ == '__main__':
    for n in sys.argv[3:]:
        main(sys.argv[1], sys.argv[2], n)

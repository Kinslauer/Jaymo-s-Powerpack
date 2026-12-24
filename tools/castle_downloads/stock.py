"""Put something in a few of a cut castle's chests and barrels, by the room they stand in; the rest stay empty.

Usage: python3 stock.py <castle>=<most a room kind> ... [ruin:<castle>=<how many>]   (after cut_land.py / cut_town.py)

The maps' own contents were left out as they were cut. A container counts only if someone can stand beside it, under a roof
(a ruin: anywhere), and what stands within six blocks says the room: stoves and cauldrons a kitchen, shelves a library,
anvils and armour stands an armory, gold and bars a treasury. Those picked are spread out, chests before barrels; each gets
the loot table chests/castle_<room> (a ruin's: chests/castle_ruin). Running it again picks the same ones."""
import glob, os, re, sys
import nbtlib
from collections import Counter
from nbtlib import Compound, String

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../kingdoms/src/main/resources/data/jaymoskingdoms/structure/download')
BOX = re.compile(r'minecraft:(chest|barrel)$')
ROOMS = {'kitchen': r'smoker|furnace|cauldron|campfire|cake$', 'library': r'bookshelf|lectern|cartography_table',
         'armory': r'anvil|grindstone|smithing_table|target$|fletching_table', 'treasury': r'gold_block|iron_bars|iron_door|vault$'}
SOFT = re.compile(r'air$|carpet|button|torch|_sign|lantern|candle|banner|pressure_plate|vine|flower|petals')
APART = 7


def stock(name, most, ruin):
    tiles = []
    for f in sorted(glob.glob(f'{HERE}/{name}/*.nbt')):
        d = nbtlib.load(f)
        pal = [str(p.get('id', p.get('Name'))) for p in d['palette']]
        at = {tuple(int(v) for v in b['pos']): b for b in d['blocks']}
        tiles.append((f, d, pal, at))
    found, got = {}, Counter()
    for t, (f, d, pal, at) in enumerate(tiles):
        solid = lambda p: p in at and not SOFT.search(pal[int(at[p]['state'])])
        stands = [tuple(int(v) for v in e['blockPos']) for e in d['entities'] if 'armor_stand' in str(e['nbt'].get('id'))]
        for (x, y, z), b in at.items():
            kind = pal[int(b['state'])]
            if not BOX.match(kind):
                continue
            if 'nbt' in b and 'LootTable' in b['nbt']:
                del b['nbt']
            beside = any(not solid((x + dx, y, z + dz)) and not solid((x + dx, y + 1, z + dz)) and solid((x + dx, y - 1, z + dz))
                         for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if not beside or solid((x, y + 1, z)) or not ruin and not any(solid((x, q, z)) for q in range(y + 2, y + 16)):
                continue
            near = Counter()
            for dx in range(-6, 7):
                for dz in range(-6, 7):
                    for dy in range(-1, 4):
                        o = at.get((x + dx, y + dy, z + dz))
                        if o is not None:
                            for room, rx in ROOMS.items():
                                near[room] += bool(re.search(rx, pal[int(o['state'])]))
            near['armory'] += 2 * sum(abs(a - x) < 7 and abs(c - z) < 7 and abs(e - y) < 4 for a, e, c in stands)
            room, n = near.most_common(1)[0]
            if ruin:
                room = 'ruin'
            elif not n:
                continue
            found.setdefault(room, []).append((kind.endswith('barrel'), -n, t, (x, y, z), kind))
    for room, boxes in found.items():
        taken = []
        for barrel, n, t, p, kind in sorted(boxes):
            if len(taken) < most and all(o != t or sum(abs(a - b) for a, b in zip(p, q)) >= APART for o, q in taken):
                taken.append((t, p))
                tiles[t][3][p]['nbt'] = Compound({'id': String(kind), 'LootTable': String(f'jaymoskingdoms:chests/castle_{room}')})
                got[room] += 1
    for f, d, pal, at in tiles:
        d.save(f)
    print(name, dict(got))


for a in sys.argv[1:]:
    n, most = a.split('=')
    stock(n.removeprefix('ruin:'), int(most), n.startswith('ruin:'))

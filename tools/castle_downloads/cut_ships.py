"""Cut the three flying ships out of Silveran666's Fantasy Universe, each whole and with a helm set on her deck, for the
Solmeri to sail between their cities (SolmereShips.java).

Usage: python3 -I cut_ships.py <folder with g1/g2/g3 .npy and .json volumes (y, z, x) from y 48> <out folder> <data version>
A ship is one piece of blocks joined by faces, edges or corners, with the water, plants and land left behind."""
import sys, os, re, json, numpy as np, nbtlib
from nbtlib import Compound, List, Int, String, File
from scipy import ndimage

src, out, version = sys.argv[1], sys.argv[2], int(sys.argv[3])
# volume, name, a block of her (her helm's place: y up from the volume's floor, z, x), the way her bow points
# and her boarding ladders: how far along her from the bow, and the height of her rail there (from her keel)
SHIPS = [('g1', 'great', (29, 72, 50), 'north', 35, 14), ('g2', 'swift', (24, 19, 54), 'west', 24, 6), ('g3', 'light', (20, 19, 42), 'west', 24, 3)]
LOOSE = re.compile(r'(cave_|void_)?air|water|.*seagrass|kelp.*|bubble_column|lava')
SWAP = {'dragon_egg': 'amethyst_block', 'gravel': 'cobblestone', 'dirt': 'cobblestone', 'grass_block': 'cobblestone', 'sand': 'cobblestone',
        'iron_ore': 'stone', 'gold_ore': 'stone', 'end_portal_frame': 'end_stone_bricks'}  # (a ship can't sail with a block nobody can break)
STEP = {'north': (1, 0), 'west': (0, 1)}  # aft of the helm (z, x): where her helmsman stands


def tag(s):
    m = re.match(r'([^\[]+)(?:\[(.*)\])?$', s); name = m.group(1).split(':')[-1]
    t = Compound({'Name': String('jaymoskingdoms:' + name if name == 'ship_helm' else 'minecraft:' + SWAP.get(name, name))})
    if m.group(2) and name not in SWAP:
        t['Properties'] = Compound({k: String('false' if k == 'waterlogged' else v) for k, v in (kv.split('=') for kv in m.group(2).split(','))})
    return t


os.makedirs(out, exist_ok=True)
for vol, name, (hy, hz, hx), bow, along, rail in SHIPS:
    v = np.load(f'{src}/{vol}.npy').astype(int); states = json.load(open(f'{src}/{vol}.json'))
    solid = np.array([not LOOSE.fullmatch(s.split('[')[0].split(':')[-1]) for s in states])[v]
    lab, n = ndimage.label(solid, np.ones((3, 3, 3)))
    dz, dx = STEP[bow]
    spots = [(hy, hz, hx), (hy + 1, hz, hx), (hy, hz + dz, hx + dx), (hy + 1, hz + dz, hx + dx)]
    assert not any(solid[p] for p in spots), (name, [states[v[p]] for p in spots])
    under = lab[hy - 1, hz, hx]
    assert under and lab[hy - 1, hz + dz, hx + dx] == under, (name, 'no deck there')
    keep = lab == under
    v = np.where(keep, v, -1); states.append(f'ship_helm[facing={bow}]'); v[hy, hz, hx] = len(states) - 1
    at = np.argwhere(v >= 0); lo, hi = at.min(0), at.max(0)
    # a ladder down each side amidships, from her rail to her keel, close along her planks up to her widest
    for side in (-1, 1):
        rows = [np.nonzero((v[lo[0] + h, :, lo[2] + along] if bow == 'west' else v[lo[0] + h, lo[1] + along, :]) >= 0)[0] for h in range(rail + 1)]
        edge = [None if not len(r) else int(r.max() if side > 0 else r.min()) for r in rows]
        out_at = max((e for e in edge if e is not None), key=lambda e: e * side); widest = max(h for h, e in enumerate(edge) if e == out_at)
        rungs = {(h, out_at + side) for h in range(widest + 1)}
        last = out_at + side
        for h in range(widest + 1, rail + 1):
            here = edge[h] + side if edge[h] is not None else last
            rungs |= {(h, c) for c in range(min(here, last), max(here, last) + 1)}; last = here
        facing = {('west', 1): 'south', ('west', -1): 'north', ('north', 1): 'east', ('north', -1): 'west'}[bow, side]
        states.append(f'ladder[facing={facing},waterlogged=false]')
        for h, c in rungs:
            spot = (lo[0] + h, c, lo[2] + along) if bow == 'west' else (lo[0] + h, lo[1] + along, c)
            if v[spot] < 0:
                v[spot] = len(states) - 1
        print(name, 'ladder', side, sorted(rungs))
    at = np.argwhere(v >= 0); lo, hi = at.min(0), at.max(0)
    pal, pid, blocks = [], {}, []
    for y, z, x in at:
        s = v[y, z, x]
        if s not in pid:
            pid[s] = len(pal); pal.append(tag(states[s]))
        blocks.append(Compound({'pos': List[Int]([Int(int(x - lo[2])), Int(int(y - lo[0])), Int(int(z - lo[1]))]), 'state': Int(pid[s])}))
    size = hi - lo + 1
    File(Compound({'DataVersion': Int(version), 'size': List[Int]([Int(int(q)) for q in (size[2], size[0], size[1])]),
                   'palette': List[Compound](pal), 'blocks': List[Compound](blocks), 'entities': List[Compound]([])}),
         gzipped=True).save(f'{out}/{name}.nbt')
    count = np.bincount(v[v >= 0], minlength=len(states))
    print(name, 'blocks', len(blocks), 'size xyz', size[2], size[0], size[1], 'helm', hx - lo[2], hy - lo[0], hz - lo[1], 'bow', bow,
          'keel at', int(lo[0]) + 48, [(states[i], int(count[i])) for i in np.argsort(-count)[:12]])
    names = {states[i].split('[')[0].split(':')[-1] for i in np.nonzero(count)[0]}
    print('   check:', sorted(q for q in names if re.search(r'diamond|gold|iron_block|emerald|netherite|beacon|command|spawner|barrier|ore|egg|chest|barrel|sign|head|banner|portal|tnt', q)))

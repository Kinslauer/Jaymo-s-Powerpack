"""Draw the steam airship the Solmeri took from a people they beat and fly over the kingdoms they come for
(Kingdoms' SolmereRaidShip.java). Our own build, all of it from the game's own blocks.

Usage: python3 draw_prize.py <out folder> <data version> [<picture folder>]
Bow north (-z). The picture folder gets prize.cut.npz for tools/castle_downloads/view.py."""
import json, math, os, re, sys
import nbtlib, numpy as np
from nbtlib import Compound, File, Int, List, String

out, version = sys.argv[1], int(sys.argv[2])
B = {}
LEN, MID = 47, 0                     # her hull lies z 0..46, x about 0
DECK, KEEL = 12, 6                   # her main deck's planks; her keel (a boarding ladder hangs below it)
HULL, BAND, TRIM = 'dark_oak_planks', 'waxed_cut_copper', 'stripped_dark_oak_log[axis=z]'
BAG_Y, BAG_R = 27, 8.4               # the middle of her bag, and how thick it is


def put(x, y, z, s, over=True):
    if over or (x, y, z) not in B:
        B[x, y, z] = s


def half(z, y):
    """How wide her hull is each side of its middle, at z along her and y up: sharp in the bow, squarer astern."""
    t = z / (LEN - 1)
    fore = min(1.0, max(0.0, (z + 1) / 15.0)) ** 0.55
    aft = min(1.0, max(0.0, (LEN - z + 5) / 12.0)) ** 0.5
    up = min(1.0, (y - KEEL + 1.2) / (DECK - KEEL)) ** 0.5
    return 5.6 * fore * aft * up


# ---- her hull: dark planks, a copper band at each rib and along her rail
for z in range(LEN):
    for y in range(KEEL, DECK + 1):
        h = half(z, y)
        if y - KEEL < (0 if z > 5 else 5 - z):          # (her forefoot rises to the bow)
            continue
        w = int(h)
        inner = int(min(half(max(z - 1, 0), y), half(min(z + 1, LEN - 1), y), half(z, max(y - 1, KEEL)) if y > KEEL else 0)) - 1
        for x in range(-w, w + 1):
            shell = abs(x) == w or abs(x) > inner or y == KEEL or z in (0, LEN - 1)
            if y == DECK:
                put(x, y, z, TRIM if abs(x) == w else 'spruce_planks')
            elif shell:
                put(x, y, z, BAND if z % 9 == 4 or y == DECK - 1 else 'waxed_exposed_cut_copper' if y <= KEEL + 1 else HULL)
    w = int(half(z, DECK))
    for x in {-w, w}:                                   # her rail
        put(x, DECK + 1, z, 'iron_bars' if z % 9 != 4 else 'waxed_copper_block')
for x in range(-1, 2):                                  # her ram
    put(x, DECK, -1, 'waxed_copper_block')
put(0, DECK - 1, -1, 'waxed_copper_block')
for z in (-2, -3, -4):
    put(0, DECK, z, 'waxed_lightning_rod[facing=north,powered=false,waterlogged=false]' if z == -4 else 'waxed_cut_copper')

# ---- her hold: the way down, chests, her boiler's fires
for z in range(18, 23):
    for x in (-1, 0, 1):
        B.pop((x, DECK, z), None)
for i, z in enumerate(range(18, 23)):                   # a stair down aft
    for x in (-1, 0, 1):
        put(x, DECK - i, z, 'spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]')
        for y in range(KEEL + 1, DECK - i):
            put(x, y, z, HULL)
for z in range(16, 25):
    for x in (-2, 2):
        put(x, DECK + 1, z, 'dark_oak_fence[east=false,north=true,south=true,west=false,waterlogged=false]')
for z in range(2, 45):                                  # the floor of it, a step up from her keel
    for x in range(-5, 6):
        if abs(x) <= int(half(z, KEEL + 1)) - 1 and (x, KEEL + 1, z) not in B:
            put(x, KEEL + 1, z, 'spruce_planks')
CHESTS = []
for z in (29, 31, 33):
    for x, face in ((-3, 'east'), (3, 'west')):
        put(x, KEEL + 2, z, f'chest[facing={face},type=single,waterlogged=false]'); CHESTS.append((x, KEEL + 2, z))
        put(x, KEEL + 2, z + 1, 'barrel[facing=up,open=false]' if x < 0 else 'waxed_copper_grate[waterlogged=false]')
for z in (26, 36):
    put(0, DECK - 1, z, 'lantern[hanging=true,waterlogged=false]')

# ---- her engine house amidships: a copper boiler on deck, two funnels, the shafts out to her side screws
for z in range(27, 34):
    for x in range(-2, 3):
        for y in range(DECK + 1, DECK + 5):
            r = math.hypot(x, y - DECK - 2.4)
            if r <= 2.6:
                put(x, y, z, 'waxed_copper_block' if z % 3 == 0 else 'waxed_cut_copper')
for x in (-1, 1):
    put(x, DECK + 1, 34, 'blast_furnace[facing=south,lit=true]')
    put(x, DECK + 2, 34, 'waxed_copper_grate[waterlogged=false]')
put(0, DECK + 1, 34, 'waxed_copper_block'); put(0, DECK + 2, 34, 'waxed_copper_bulb[lit=true,powered=false]')
for z in (28, 32):                                      # funnels, leaned out past her bag on each side
    for s in (-1, 1):
        put(3 * s, DECK + 3, z, 'polished_blackstone'); put(4 * s, DECK + 3, z, 'polished_blackstone')
        for y in range(DECK + 3, DECK + 7):
            put(5 * s, y, z, 'polished_blackstone' if y < DECK + 6 else 'waxed_weathered_cut_copper')
for s in (-1, 1):                                       # the side screws
    for z, d in ((12, 1), (38, 1)):
        w = int(half(z, DECK))
        for x in range(w, w + 4):
            put(s * x, DECK - 1, z, 'waxed_copper_block' if x == w + 3 else 'stripped_dark_oak_log[axis=x]')
        hub = s * (w + 3)
        put(hub, DECK - 1, z + 1, 'waxed_copper_bulb[lit=false,powered=false]')
        for dy, dx in ((1, 0), (2, 0), (-1, 0), (-2, 0), (0, 1), (0, 2), (0, -1), (0, -2)):
            put(hub + dx, DECK - 1 + dy, z + 1, 'iron_trapdoor[facing=north,half=bottom,open=true,powered=false,waterlogged=false]')

# ---- her quarterdeck: a cabin under it, the wheel on top, a gallery of lights astern
Q = DECK + 4
for z in range(37, LEN):
    w = int(half(z, DECK))
    for x in range(-w, w + 1):
        put(x, Q, z, TRIM if abs(x) == w or z == 37 else 'spruce_planks')
        for y in range(DECK + 1, Q):
            if abs(x) == w or z in (37, LEN - 1):
                window = y == DECK + 2 and (z % 3 == 0 if abs(x) == w and z != 37 else z == LEN - 1 and x % 2 == 0 and abs(x) < w)
                put(x, y, z, 'waxed_copper_bulb[lit=true,powered=false]' if window and z == LEN - 1 else
                    'light_gray_stained_glass' if window else BAND if abs(x) == w and z % 9 == 4 else HULL)
    for x in {-w, w}:
        put(x, Q + 1, z, 'iron_bars')
for x in range(-int(half(46, DECK)) + 1, int(half(46, DECK))):
    put(x, Q + 1, 46, 'iron_bars')
for y in (DECK + 1, DECK + 2):                          # the cabin's doorway
    B.pop((0, y, 37), None)
put(0, DECK + 3, 40, 'lantern[hanging=true,waterlogged=false]')
put(-2, DECK + 1, 44, 'cartography_table'); put(2, DECK + 1, 44, 'barrel[facing=up,open=false]')
for s in (-1, 1):                                       # a stair up each side to the wheel
    for i in range(4):
        for k in range(i):
            put(3 * s, DECK + 1 + k, 33 + i, HULL)
        put(3 * s, DECK + 1 + i, 33 + i, 'spruce_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]')
HELM = (0, Q + 1, 40)
put(*HELM, 'jaymoskingdoms:ship_helm[facing=north]')
for x in (-3, 3):
    put(x, Q + 1, 39, 'waxed_copper_block'); put(x, Q + 2, 39, 'lantern[hanging=false,waterlogged=false]')
# her rudder
for y in range(KEEL, DECK + 3):
    for z in range(LEN, LEN + 3):
        put(0, y, z, 'waxed_cut_copper' if y in (KEEL, DECK + 2) or z == LEN + 2 else 'white_wool')

# ---- her bag: grey and white cloth in copper hoops, a spike before and fins behind
MIDZ, REACH = 23, 29
for z in range(MIDZ - REACH, MIDZ + REACH + 1):
    t = (z - MIDZ) / REACH
    r = BAG_R * max(0.0, 1 - abs(t) ** 2.6) ** 0.5
    nxt = min(BAG_R * max(0.0, 1 - abs((q - MIDZ) / REACH) ** 2.6) ** 0.5 for q in (z - 1, z + 1))
    for x in range(-10, 11):
        for y in range(BAG_Y - 10, BAG_Y + 11):
            d = math.hypot(x, y - BAG_Y)
            if d > r + 0.2 or r < 0.6:
                continue
            if d > r - 1.0 or d > nxt - 0.6:            # (hollow: cloth over hoops)
                hoop = (z - MIDZ) % 8 == 0
                seam = abs(x) <= 0 and y > BAG_Y or y == BAG_Y and abs(x) > r - 1.2
                put(x, y, z, 'waxed_cut_copper' if hoop else 'waxed_exposed_cut_copper' if seam else
                    'light_gray_wool' if y < BAG_Y - 2 else 'white_wool')
for i, z in enumerate(range(MIDZ - REACH - 3, MIDZ - REACH + 2)):
    put(0, BAG_Y, z, 'waxed_lightning_rod[facing=north,powered=false,waterlogged=false]' if i == 0 else 'waxed_copper_block')
for i in range(10):                                     # fins
    z = MIDZ + REACH - 9 + i
    for k in range(4, 6 + i // 2 + 3):
        s = 'waxed_cut_copper' if k >= 7 + i // 2 or i == 9 else 'gray_wool'
        put(0, BAG_Y + k, z, s, False); put(0, BAG_Y - k, z, s, False) if k < 8 else None
        put(k, BAG_Y, z, s, False); put(-k, BAG_Y, z, s, False)

# ---- the chains she hangs by, from her rail to the hoops
for z in range(MIDZ - 16, MIDZ + 17, 8):
    w = int(half(z, DECK)); low = min((y for (x, y, q) in B if q == z and abs(x) == w and y > DECK + 7), default=None)
    if low is None:
        continue
    top = Q + 2 if z >= 37 else DECK + 2
    for s in (-1, 1):
        for y in range(top, low):
            put(s * w, y, z, 'iron_chain[axis=y,waterlogged=false]', False)

# ---- a ladder down each side amidships, from her rail to well below her keel, for whoever climbs from the roofs
Z = 24
for s, face in ((-1, 'west'), (1, 'east')):
    w = int(half(Z, DECK))
    B.pop((s * w, DECK + 1, Z), None)
    for y in range(0, DECK + 1):
        put(s * (w + 1), y, Z, f'ladder[facing={face},waterlogged=false]')
        if (s * w, y, Z) not in B:
            put(s * w, y, Z, 'iron_chain[axis=y,waterlogged=false]' if y < DECK - 1 else HULL)

# ---- one piece of her: whatever touches nothing of her would be left hanging in the sky
seen, todo = {HELM}, [HELM]
while todo:
    x, y, z = todo.pop()
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                n = (x + dx, y + dy, z + dz)
                if n in B and n not in seen:
                    seen.add(n); todo.append(n)
print('blocks', len(B), 'loose', len(B) - len(seen), [k for k in B if k not in seen][:10])
assert len(B) == len(seen)
assert (0, Q + 2, 40) not in B and (0, Q + 1, 41) not in B and (0, Q + 2, 41) not in B and (0, Q, 41) in B

lo = [min(p[i] for p in B) for i in range(3)]; hi = [max(p[i] for p in B) for i in range(3)]
size = [hi[i] - lo[i] + 1 for i in range(3)]


def tag(s):
    m = re.match(r'([^\[]+)(?:\[(.*)\])?$', s); name = m.group(1)
    t = Compound({'Name': String(name if ':' in name else 'minecraft:' + name)})
    if m.group(2):
        t['Properties'] = Compound({k: String(v) for k, v in (kv.split('=') for kv in m.group(2).split(','))})
    return t


pal, pid, blocks = [], {}, []
for (x, y, z), s in sorted(B.items(), key=lambda q: (q[0][1], q[0][2], q[0][0])):
    if s not in pid:
        pid[s] = len(pal); pal.append(tag(s))
    blocks.append(Compound({'pos': List[Int]([Int(x - lo[0]), Int(y - lo[1]), Int(z - lo[2])]), 'state': Int(pid[s])}))
os.makedirs(out, exist_ok=True)
File(Compound({'DataVersion': Int(version), 'size': List[Int]([Int(q) for q in size]), 'palette': List[Compound](pal),
               'blocks': List[Compound](blocks), 'entities': List[Compound]([])}), gzipped=True).save(f'{out}/prize.nbt')
print('size', size, 'helm', [HELM[i] - lo[i] for i in range(3)], 'keel', KEEL - lo[1], 'chests', len(CHESTS))
if len(sys.argv) > 3:
    states = ['air'] + list(pid); a = np.zeros((size[1], size[2], size[0]), int)
    for (x, y, z), s in B.items():
        a[y - lo[1], z - lo[2], x - lo[0]] = states.index(s)
    np.savez(f'{sys.argv[3]}/prize.cut.npz', sub=a); json.dump(states, open(f'{sys.argv[3]}/prize.cutstates.json', 'w'))
    b = a.copy(); b[BAG_Y - 9 - lo[1]:] = 0             # (and with her bag off, to see her decks)
    np.savez(f'{sys.argv[3]}/open.cut.npz', sub=b); json.dump(states, open(f'{sys.argv[3]}/open.cutstates.json', 'w'))
    c = a[:, ::-1, ::-1]
    np.savez(f'{sys.argv[3]}/bow.cut.npz', sub=c); json.dump(states, open(f'{sys.argv[3]}/bow.cutstates.json', 'w'))

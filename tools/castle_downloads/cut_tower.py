"""Cut the tower of light out of Silveran666's Fantasy Medieval City: the tower, the platforms hung round it and the great
seal over it, without the lake, the town or the clock tower beside it. (`cut_land.py` keeps land; this has none.)

Usage: python3 -I cut_tower.py <area made by ../paleotech_steadings/cut3d.py, box -262 50 -166 -82 270 14> <out folder>
Writes the tiles and prints the parts for worldgen/structure/light_tower.json."""
import sys, os, re, json, pickle, numpy as np, nbtlib
from nbtlib import Compound, List, Int, String, File

area, out = sys.argv[1], sys.argv[2]
X0, Y0, Z0 = -262, 50, -166
MX, MZ = -172, -76          # the tower's middle
WATER = 62                  # the map's top water block: the ground the structure's json sets the tower on
BASE_R, HANG_R, HANG_Y, SEAL_Y = 34, 58, 72, 190
TILE, DATA_VERSION = 48, int(sys.argv[3])

arr = np.load(area + '.npy'); states = json.load(open(area + '.states.json'))
states = [s.replace('dragon_egg', 'amethyst_block') for s in states]  # (ornaments on the platforms; the egg is the End's one prize)
names = [s.split('[')[0].split(':')[1] for s in states]
flag = lambda rx: np.array([bool(re.fullmatch(rx, n)) for n in names])
WILD = flag(r'air|cave_air|void_air|water|kelp.*|.*seagrass|bubble_column|lily_pad|vine|.*leaves|.*_log|sand|gravel|dirt|clay|grass_block|'
            r'coarse_dirt|podzol|mud|.*_grass|fern|sugar_cane|.*_ore|granite|diorite|andesite|stone|deepslate|tuff|bedrock|lava|'
            r'.*mushroom.*|.*_tulip|poppy|dandelion|.*coral.*|sea_pickle|cobweb')
H, D, W = arr.shape
y, z, x = np.ogrid[:H, :D, :W]
r2 = (x + X0 - MX) ** 2 + (z + Z0 - MZ) ** 2; y = y + Y0
keep = ~WILD[arr] & (((r2 <= BASE_R ** 2) & (y >= WATER - 6)) | ((r2 <= HANG_R ** 2) & (y >= HANG_Y)) | (y >= SEAL_Y))
low = int(np.argmax(keep.any((1, 2))))
os.makedirs(out, exist_ok=True)
parts, total = [], 0


def tag(s):
    m = re.match(r'([^\[]+)(?:\[(.*)\])?$', s); t = Compound({'Name': String(m.group(1))})
    if m.group(2):
        t['Properties'] = Compound({k: String(v) for k, v in (kv.split('=') for kv in m.group(2).split(','))})
    return t


for tz in range(0, D, TILE):
    for tx in range(0, W, TILE):
        k = keep[low:, tz:tz + TILE, tx:tx + TILE]
        if not k.any():
            continue
        v = arr[low:, tz:tz + TILE, tx:tx + TILE]; high = H - low - int(np.argmax(k[::-1].any((1, 2))))
        pal, pid, blocks = [], {}, []
        for a, b, c in np.argwhere(k):
            s = states[v[a, b, c]]
            if s not in pid:
                pid[s] = len(pal); pal.append(tag(s))
            blocks.append(Compound({'pos': List[Int]([Int(int(c)), Int(int(a)), Int(int(b))]), 'state': Int(pid[s])}))
        size = (k.shape[2], high, k.shape[1]); name = f'light_tower_{tx // TILE}_{tz // TILE}'
        File(Compound({'DataVersion': Int(DATA_VERSION), 'size': List[Int]([Int(q) for q in size]), 'palette': List[Compound](pal),
                       'blocks': List[Compound](blocks), 'entities': List[Compound]([])}), gzipped=True).save(os.path.join(out, name + '.nbt'))
        total += len(blocks)
        parts.append({'template': 'jaymoskingdoms:download/light_tower/' + name, 'ground': WATER - Y0 - low,
                      'dx': tx + size[0] // 2 + X0 - MX, 'dz': tz + size[2] // 2 + Z0 - MZ})
print(json.dumps(parts)); print('blocks', total, 'lowest', low + Y0, 'tiles', len(parts))
top = np.bincount(arr[keep], minlength=len(states)); print([(names[i], int(top[i])) for i in np.argsort(-top)[:40]])

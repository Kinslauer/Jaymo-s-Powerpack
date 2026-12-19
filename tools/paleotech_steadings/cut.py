"""Cut Fall Hall's manor out of the extracted area into a 26.3 structure template (gzipped NBT).

Kept: every block in the castle's footprint (its columns with built blocks from the main floor up, widened by MARGIN),
from the plinth (BOTTOM) to the spire. Left out (structure void, so the world's own blocks stay): everything outside
that footprint. Taken out: trees whose leaves and logs stand mostly outside the castle, loose mobs, container contents
and loot tables, spawners and other dungeon blocks. Kept: paintings and cushions."""
import sys, json, re, numpy as np, nbtlib
from nbtlib import Compound, List, Int, Double, String, File
from scipy import ndimage  # noqa
import json as _j
cfg = _j.load(open(sys.argv[1]))
base, out = cfg['area'], cfg['out']
X0, Y0, Z0 = cfg['origin']                        # the area's origin
XA, XB, ZA, ZB = cfg['box']                       # the build's box (x, z), end exclusive
BOTTOM, TOP, FLOOR = cfg['bottom'], cfg['top'], cfg['floor']
MARGIN = cfg.get('margin', 2)
DV = cfg['data_version']
OLD = DV < 4500
arr = np.load(base + '.npy'); states = json.load(open(base + '.states.json')); built = np.load(base + '.built.npy')
sub = arr[BOTTOM-Y0:TOP-Y0, ZA-Z0:ZB-Z0, XA-X0:XB-X0].copy()
bsub = built[BOTTOM-Y0:TOP-Y0, ZA-Z0:ZB-Z0, XA-X0:XB-X0]
H, D, W = sub.shape
name = lambda i: states[i].split('[')[0]
foot = bsub[FLOOR-BOTTOM:].any(axis=0)
if 'foot_extra' in cfg:
    for (fx0, fx1, fz0, fz1) in cfg['foot_extra']:
        foot[fz0-ZA:fz1-ZA, fx0-XA:fx1-XA] = True
wide = ndimage.binary_dilation(foot, iterations=MARGIN)
if cfg.get('whole_box'):
    # (a hill with its buildings: every column of the box, the hillside too)
    wide[:] = True
if 'north' in cfg:
    # (north of this line only the build's own footprint inside these boxes: the land behind it is left to the world)
    nz = max(0, cfg['north']['z'] - ZA)
    keepn = np.zeros_like(wide)
    for (kx0, kx1, kz0, kz1) in cfg['north']['keep']:
        keepn[max(0, kz0-ZA):max(0, kz1-ZA), max(0, kx0-XA):max(0, kx1-XA)] = True
    wide[:nz] = (ndimage.binary_dilation(foot, iterations=MARGIN) & keepn)[:nz]
    foot &= wide
if cfg.get('one_piece', True):
    # (only the build's own grounds: stray poles and trees standing off by themselves are left out)
    lab0, n0 = ndimage.label(ndimage.binary_closing(wide, iterations=3) | wide)
    if n0 > 1:
        big = 1 + int(np.argmax(ndimage.sum(np.ones_like(lab0), lab0, range(1, n0 + 1))))
        wide &= lab0 == big
        foot &= wide
# trees: leaves/logs components mostly outside the footprint
tree = np.array([('leaves' in s or re.search(r'(?<!stripped_)\w*_log\b', s) is not None) and 'stripped' not in s for s in states])
tmask = tree[sub]
lab, n = ndimage.label(tmask)
air = states.index('minecraft:air')
removed_trees = 0
KEEP_TREES = cfg.get('keep_trees', False)
if KEEP_TREES:
    # (the map's own trees, trunks built of walls and fences, are kept whole where they stand in the grounds: their
    # leaves would otherwise be cut off and leave bare poles)
    trunk = np.array([bool(re.search(r'(_wall|_fence|stripped_\w+_(wood|log))$', s.split('[')[0])) and 'gate' not in s for s in states])
    tmask = tmask | trunk[sub]
    lab, n = ndimage.label(tmask)
for k in range(1, n + 1):
    m = lab == k
    zs, xs = np.where(m.any(axis=0))
    inside = wide[zs, xs].mean() if KEEP_TREES else foot[zs, xs].mean()
    if KEEP_TREES:
        if inside > 0 and m.sum() < 4000:
            wide[zs, xs] = True
        continue
    if inside < 0.5:
        sub[m] = air; removed_trees += m.sum()
DROP = {'minecraft:spawner', 'minecraft:trial_spawner', 'minecraft:vault', 'minecraft:structure_block', 'minecraft:jigsaw',
        'minecraft:command_block', 'minecraft:barrier', 'minecraft:light', 'minecraft:sculk_shrieker', 'minecraft:sculk_sensor',
        'minecraft:calibrated_sculk_sensor', 'minecraft:sculk_catalyst', 'minecraft:suspicious_sand', 'minecraft:suspicious_gravel'}
extra = nbtlib.load(base + '.extra.nbt')
bes = {(int(b['x']), int(b['y']), int(b['z'])): b for b in extra['bes']}
STRIP = ('Items', 'LootTable', 'LootTableSeed', 'item', 'bees', 'x', 'y', 'z', 'keepPacked')
EMPTIED = {'minecraft:chest', 'minecraft:trapped_chest', 'minecraft:barrel', 'minecraft:furnace', 'minecraft:smoker',
           'minecraft:blast_furnace', 'minecraft:campfire', 'minecraft:soul_campfire', 'minecraft:hopper', 'minecraft:dispenser',
           'minecraft:dropper', 'minecraft:brewing_stand', 'minecraft:beehive', 'minecraft:bee_nest'}
KEEP_ITEMS = {'minecraft:chiseled_bookshelf', 'minecraft:shelf', 'minecraft:lectern'}
pal, pid, blocks = [], {}, []
def state_tag(s):
    m = re.match(r'([^\[]+)(?:\[(.*)\])?$', s)
    t = Compound({('Name' if OLD else 'id'): String(m.group(1))})
    if m.group(2):
        t['Properties' if OLD else 'properties'] = Compound({k: String(v) for k, v in (kv.split('=') for kv in m.group(2).split(','))})
    return t
dropped = {}
# 'unlit': campfires go out; 'sign_text': a sign side with any of 'blank' in it is wiped, 'replace' swaps a whole line;
# 'frame_strip': these items are taken out of item frames
UNLIT = cfg.get('unlit', False)
# 'swap': block names put in place of others, their properties kept (a moat's lava as water; to air, none kept); a key may
# be a whole state too ('minecraft:lava[level=0]'), which swaps whole. 'swap_in': boxes [x0, x1, y0, y1, z0, z1] (end
# exclusive) with their own swap, used in place of 'swap' there (the first box a block is in). 'props': properties set
# on every block of a name (an end portal frame's eye out)
SWAP = cfg.get('swap', {})
SWAP_IN = cfg.get('swap_in', [])
PROPS = cfg.get('props', {})
def swapped(s, m):
    if s in m:
        return m[s]
    n = s.split('[')[0]
    if n in m:
        return m[n] if m[n] == 'minecraft:air' else m[n] + s[len(n):]
    return s
def with_props(s):
    n = s.split('[')[0]
    if n not in PROPS or '[' not in s:
        return s
    kv = dict(p.split('=') for p in s[len(n) + 1:-1].split(','))
    kv.update(PROPS[n])
    return n + '[' + ','.join(k + '=' + v for k, v in kv.items()) + ']'
SIGNS = cfg.get('sign_text', {})
FRAME_STRIP = set(cfg.get('frame_strip', []))
def fix_sign(tag):
    for side in ('front_text', 'back_text'):
        if side not in tag or 'messages' not in tag[side]:
            continue
        msgs = [str(m) for m in tag[side]['messages']]
        msgs = [SIGNS.get('replace', {}).get(m, m) for m in msgs]
        if any(b in m for m in msgs for b in SIGNS.get('blank', [])):
            msgs = [''] * len(msgs)
        tag[side]['messages'] = List[String]([String(m) for m in msgs])
# 'shell': of the land's own ground only its top few blocks are kept (the game fills under them, ReadySteadings' underfill);
# 'no_air': air is left out (the beard clears the box)
SHELL = cfg.get('shell'); NO_AIR = cfg.get('no_air', False)
keep = np.ones(sub.shape, bool)
if SHELL is not None:
    soft = np.array([s0.split('[')[0] in ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:water')
                     or bool(re.search(r'(leaves|_log|_wood|grass|fern|flower|bush|vine|sapling|tulip|poppy|dandelion|orchid|allium|bluet|daisy|cornflower|lily|rose|peony|lilac|sunflower|snow)$', s0.split('[')[0]))
                     for s0 in states])
    ground = ~soft[sub] & ~bsub
    Hh = sub.shape[0]
    surf = np.where(ground.any(0), Hh - 1 - np.argmax(ground[::-1], 0), -1)
    ys = np.arange(Hh)[:, None, None]
    keep = ~(ground & (ys < surf[None] - SHELL))
# 'erase': boxes [x0, x1, z0, z1] whose built blocks are left out (a building the cut would halve)
for (ex0, ex1, ez0, ez1) in cfg.get('erase', []):
    keep[:, max(0, ez0-ZA):max(0, ez1-ZA), max(0, ex0-XA):max(0, ex1-XA)] &= ~bsub[:, max(0, ez0-ZA):max(0, ez1-ZA), max(0, ex0-XA):max(0, ex1-XA)]
for y in range(H):
    for z in range(D):
        for x in range(W):
            if not wide[z, x] or not keep[y, z, x]:
                continue
            i = int(sub[y, z, x]); s = states[i]
            if NO_AIR and s.split('[')[0] in ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'):
                continue
            wx, wy, wz = XA + x, BOTTOM + y, ZA + z
            m = next((b['swap'] for b in SWAP_IN if b['box'][0] <= wx < b['box'][1] and b['box'][2] <= wy < b['box'][3]
                      and b['box'][4] <= wz < b['box'][5]), SWAP)
            s = with_props(swapped(s, m))
            if UNLIT and name(i) in ('minecraft:campfire', 'minecraft:soul_campfire') and 'lit=true' in s:
                s = s.replace('lit=true', 'lit=false')
            if name(i) in DROP:
                dropped[name(i)] = dropped.get(name(i), 0) + 1; s = 'minecraft:air'
            if s not in pid:
                pid[s] = len(pal); pal.append(state_tag(s))
            b = Compound({'pos': List[Int]([Int(x), Int(y), Int(z)]), 'state': Int(pid[s])})
            be = bes.get((XA + x, BOTTOM + y, ZA + z))
            if be is not None and s != 'minecraft:air':
                tag = Compound(be)
                for k in STRIP:
                    if k in ('Items', 'item') and str(be['id']) in KEEP_ITEMS:
                        continue
                    tag.pop(k, None)
                # an emptied container or hive keeps no data at all: the game makes it fresh, and it goes down with the
                # walls (a block with data is placed after everything else, so a rail resting on a stove would drop)
                if str(be['id']) in EMPTIED and 'CustomName' not in tag:
                    tag = None
                if tag is not None and 'sign' in str(be['id']) and SIGNS:
                    fix_sign(tag)
                if tag is not None:
                    b['nbt'] = tag
            blocks.append(b)
ents = []
LIVING_SKIP = {'minecraft:creeper', 'minecraft:skeleton', 'minecraft:zombie', 'minecraft:villager'}
KEEP_ENTS = {'minecraft:painting', 'minecraft:cushion', 'minecraft:item_frame', 'minecraft:glow_item_frame', 'minecraft:armor_stand',
             'minecraft:leash_knot', 'minecraft:block_display', 'minecraft:item_display', 'minecraft:text_display'} | set(cfg.get('keep_ents', []))
skipped = {}
for e in extra['ents']:
    p = [float(v) for v in e['Pos']]
    if not (XA <= p[0] < XB and BOTTOM <= p[1] < TOP and ZA <= p[2] < ZB):
        continue
    eid = str(e['id'])
    if eid not in KEEP_ENTS or not wide[int(p[2]) - ZA, int(p[0]) - XA]:
        skipped[eid] = skipped.get(eid, 0) + 1; continue
    tag = Compound(e); tag.pop('UUID', None)
    if 'Item' in tag and str(tag['Item'].get('id')) in FRAME_STRIP:
        tag.pop('Item')
    for k in ('Leash', 'leash', 'Owner', 'Brain', 'Motion'):
        tag.pop(k, None)
    rel = [p[0] - XA, p[1] - BOTTOM, p[2] - ZA]
    if 'block_pos' in e:
        # (a painting hangs from its block, not from where its middle is: as the game saves one)
        bp = [int(v) for v in e['block_pos']]
        bpos = [bp[0] - XA, bp[1] - BOTTOM, bp[2] - ZA]
        # and is put back by its block's middle: placing it snaps it to the block its position falls in, so a tall
        # one's own middle (half a block up) would hang it a block too high, off its wall
        rel = [v + 0.5 for v in bpos]
    else:
        bpos = [int(np.floor(v)) for v in rel]
    ents.append(Compound({'pos': List[Double]([Double(v) for v in rel]),
                          'blockPos': List[Int]([Int(v) for v in bpos]), 'nbt': tag}))
root = Compound({'DataVersion': Int(DV), 'size': List[Int]([Int(W), Int(H), Int(D)]),
                 'palette': List[Compound](pal), 'blocks': List[Compound](blocks), 'entities': List[Compound](ents)})
File(root, gzipped=True).save(out)
print('size', W, H, D, 'footprint', int(foot.sum()), 'wide', int(wide.sum()), 'blocks', len(blocks), 'palette', len(pal),
      'entities', len(ents), 'trees removed', int(removed_trees), 'dropped', dropped, 'skipped', skipped)

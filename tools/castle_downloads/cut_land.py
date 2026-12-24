"""Cut a build out of a map's area together with the land it stands on, in tiles small enough to place quickly.

Usage: python3 cut_land.py <build>.json   (run where the area/ folder made by ../paleotech_steadings/cut3d.py is)

The build's mask is every column with built blocks (built2.py), closed and widened by `margin`, or the whole box. Inside it
the map's own ground is kept as a skin (`shell` blocks deep on every face of it, inside cellars too; what is buried deeper
and has nothing hollow under it is left out, and the lowest block of each column that stood on ground is the `footing`
block, from which MapBuilds fills down to the world's). Hollows under the ground are cut as air; over it MapBuilds clears.
Round the mask, `blend` blocks of the land itself are cut too, their ground eased from the map's height to the site's floor
(`ground`), so the edge meets the world instead of standing as a cliff. `sea` (the map's top water block) leaves the sea to
the world: a site in water keeps only what stands in it. `taper` slopes the land into it, this many blocks deep, where the map
itself ends. Prints the parts for the structure's json, their middles measured
from the box's middle, as ReadySteadings' `together` sites want them."""
import sys, json, re, os, numpy as np, nbtlib
from collections import Counter
from nbtlib import Compound, List, Int, Double, String, File, Byte, Float
from scipy import ndimage

cfg = json.load(open(sys.argv[1]))
base, X0, Y0, Z0 = cfg['area'], *cfg['origin']
XA, XB, ZA, ZB = cfg['box']
BOTTOM, TOP, GROUND = cfg['bottom'], cfg['top'], cfg['ground']   # GROUND: the map's y of the block a visitor stands on outside
SEA = cfg.get('sea'); BLEND = cfg.get('blend', 0); SHELL = cfg.get('shell', 4); TILE = cfg.get('tile', 48)
DV = 5023
arr = np.load(base + '.npy', mmap_mode='r'); built = np.load(base + '.built.npy', mmap_mode='r'); states = json.load(open(base + '.states.json'))
box = np.s_[BOTTOM-Y0:TOP-Y0, ZA-Z0:ZB-Z0, XA-X0:XB-X0]
sub, bsub = np.array(arr[box]), np.array(built[box])
H, D, W = sub.shape
names = [s.split('[')[0].split(':')[1] for s in states]
flag = lambda rx: np.array([bool(re.fullmatch(rx, n)) for n in names])
AIR = flag(r'air|cave_air|void_air'); WATER = flag(r'water|kelp|kelp_plant|seagrass|tall_seagrass|bubble_column')
PLANT = flag(r'.*(leaves|_log|_wood|_stem|_hyphae|grass|fern|flower|bush|vine|vines|vines_plant|sapling|tulip|poppy|dandelion|orchid|allium|bluet|daisy|cornflower|lily_of_the_valley|lily_pad|rose|peony|lilac|sunflower|snow|roots|cobweb|sprouts|petals|bamboo|sugar_cane|mushroom|lichen|carpet|fire|litter|coral|coral_fan|dripleaf|dripleaf_stem|azalea|propagule)$') & ~flag(r'grass_block|snow_block|muddy_mangrove_roots|stripped.*')
extra_built = cfg.get('built')                      # (more names to take for built: the map's own hand-laid ground)
if extra_built:
    bsub |= flag(extra_built)[sub]
unbuilt = cfg.get('not_built')
if unbuilt:
    bsub &= ~flag(unbuilt)[sub]
for (ex0, ex1, ez0, ez1) in cfg.get('erase', []):
    r = np.s_[:, max(0, ez0-ZA):max(0, ez1-ZA), max(0, ex0-XA):max(0, ex1-XA)]
    sub[r] = 0; bsub[r] = False
soft = AIR | WATER | PLANT | flag('lava')
solid = ~soft[sub]
if 'crag' in cfg:                                   # (a hillside behind a house stays on its hill: the ground is cut off this high over the floor)
    lid = GROUND - BOTTOM + cfg['crag']
    lost = solid & ~bsub; lost[:lid] = False
    skin_at = lost[lid] & solid[lid] & solid[lid - 1] & ~bsub[lid - 1]
    sub[lost] = 0
    states.append(cfg.get('skin', 'minecraft:grass_block[snowy=false]')); names.append(states[-1].split('[')[0].split(':')[1])
    AIR, WATER, PLANT, soft = (np.append(f, False) for f in (AIR, WATER, PLANT, soft))
    sub[lid - 1][skin_at] = len(states) - 1
    solid = ~soft[sub]
top = np.where(solid.any(0), H - 1 - np.argmax(solid[::-1], 0), -1)
ys = np.arange(H)[:, None, None]
if cfg.get('taper'):                                # (land that ends where the map was never made slopes into the sea there instead)
    reach = cfg['taper']; line = SEA - BOTTOM
    unmade = AIR[sub[:line + 1]].all(0)
    near = ndimage.distance_transform_edt(~unmade) if unmade.any() else np.full((D, W), 1e9)
    rng = np.random.default_rng(11); rough = ndimage.gaussian_filter(rng.normal(size=(D, W)), 4); rough /= np.abs(rough).max()
    most = np.rint(line - 5 + near * .7 + 4 * rough).astype(int)
    slope = (near < reach) & (top > most) & ~ndimage.binary_dilation(bsub.any(0), iterations=2) & (most > 0)
    lab, k = ndimage.label(PLANT[sub] & ~flag(r'.*(grass|fern|flower|snow|carpet|roots|lichen)$')[sub], np.ones((3, 3, 3)))
    fell = np.zeros(k + 1, bool); fell[np.unique(lab[:, slope])] = True; fell[0] = False
    sub[fell[lab]] = 0
    for nm_ in (cfg.get('skin', 'minecraft:grass_block[snowy=false]'), 'minecraft:sand'):
        if nm_ not in states:
            states.append(nm_); names.append(nm_.split('[')[0].split(':')[1]); AIR, WATER, PLANT, soft = (np.append(f, False) for f in (AIR, WATER, PLANT, soft))
    sub[slope[None] & (ys > most)] = 0
    turf = states.index(cfg.get('skin', 'minecraft:grass_block[snowy=false]')); sand = states.index('minecraft:sand')
    sz, sx = np.nonzero(slope); sy = most[sz, sx]
    sub[sy, sz, sx] = np.where(sy <= line + 1, sand, turf); sub[np.maximum(sy - 1, 0), sz, sx] = np.where(sy <= line + 1, sand, sub[np.maximum(sy - 1, 0), sz, sx])
    solid = ~soft[sub]; top = np.where(solid.any(0), H - 1 - np.argmax(solid[::-1], 0), -1)
    print('tapered', int(slope.sum()), 'columns')

# ---- which columns
if cfg.get('whole_box'):
    mask = np.ones((D, W), bool)
elif cfg.get('land'):
    # (an island: all of it that stands out of the sea, and whatever is built over the water)
    mask = (top + BOTTOM > SEA) | (bsub & (ys + BOTTOM > SEA)).any(0)
    mask = ndimage.binary_dilation(ndimage.binary_closing(np.pad(mask, 8), iterations=3), iterations=cfg.get('margin', 1))[8:-8, 8:-8]
else:
    n = (bsub & (ys + BOTTOM >= GROUND)).sum(0)
    mask = n >= cfg.get('least', 1)
    mask = ndimage.binary_opening(mask, iterations=1) | (n >= 4)
    p = cfg.get('close', 6)
    mask = ndimage.binary_closing(np.pad(mask, 2 * p), iterations=p)[2*p:-2*p, 2*p:-2*p]
    mask = ndimage.binary_dilation(mask, iterations=cfg.get('margin', 2))
mask = ndimage.binary_fill_holes(mask)
if cfg.get('keep_largest', True):
    lab, k = ndimage.label(ndimage.binary_dilation(mask, iterations=cfg.get('join', 1)))
    if k > 1:
        size = ndimage.sum(mask, lab, range(1, k + 1))
        mask &= np.isin(lab, [i + 1 for i in range(k) if size[i] >= cfg.get('island', size.max())])
for (ex0, ex1, ez0, ez1) in cfg.get('drop', []):
    mask[max(0, ez0-ZA):max(0, ez1-ZA), max(0, ex0-XA):max(0, ex1-XA)] = False

# ---- trees standing mostly outside go, whole ones stay
tree = flag(r'.*(_leaves|(?<!stripped_)\w+_log|(?<!stripped_)\w+_wood|mangrove_roots|vine)$')[sub] & ~bsub
lab, k = ndimage.label(tree)
gone = 0
if k:
    inside = ndimage.mean(np.broadcast_to(mask, tree.shape), lab, range(1, k + 1))
    bad = np.concatenate([[False], np.asarray(inside) < 0.97])
    cut = bad[lab] & tree
    sub[cut] = 0; gone = int(cut.sum())

if 'lift' in cfg:                                   # (a dip in the land round a build isn't cut as a hole: filled to this far under the floor)
    level = GROUND - BOTTOM - cfg['lift']; low_ = mask & (np.where(solid.any(0), H - 1 - np.argmax(solid[::-1], 0), -1) < level) & ~bsub[:level].any(0)
    for nm_ in (cfg.get('skin', 'minecraft:grass_block[snowy=false]'), cfg.get('under', 'minecraft:dirt')):
        if nm_ not in states:
            states.append(nm_); names.append(nm_.split('[')[0].split(':')[1]); AIR, WATER, PLANT, soft = (np.append(f, False) for f in (AIR, WATER, PLANT, soft))
    fill = low_[None] & (ys <= level) & ~solid
    sub[fill] = states.index(cfg.get('under', 'minecraft:dirt')); sub[level][low_] = states.index(cfg.get('skin', 'minecraft:grass_block[snowy=false]'))
    solid = ~soft[sub]; top = np.where(solid.any(0), H - 1 - np.argmax(solid[::-1], 0), -1)

# ---- what is kept
keep = np.broadcast_to(mask, sub.shape) & ~AIR[sub]
if cfg.get('floating'):                             # (bits of trees whose trunks were left out: gone, if smaller than this)
    lab, k = ndimage.label(keep, np.ones((3, 3, 3)))
    size = ndimage.sum(keep, lab, range(k + 1))
    foot = np.zeros(k + 1, bool); foot[np.unique(lab[:GROUND - BOTTOM + 1])] = True
    keep &= ~((size < cfg['floating']) & ~foot)[lab]
if cfg.get('sky'):                                  # (this high over the ground only the build itself stays: a cloud or a rainbow hung there goes)
    lab, k = ndimage.label(keep, np.ones((3, 3, 3)))
    size = np.bincount(lab.ravel()); size[0] = 0
    keep[GROUND - BOTTOM + cfg['sky']:] &= (lab == size.argmax())[GROUND - BOTTOM + cfg['sky']:]
if cfg.get('hang'):                                 # (it floats in the high sky: its ground becomes an island, this deep under its middle)
    d = ndimage.distance_transform_edt(np.pad(mask, 1))[1:-1, 1:-1]
    rng = np.random.default_rng(7); rough = ndimage.gaussian_filter(rng.normal(size=(D, W)), 3); rough /= np.abs(rough).max()
    deep_to = cfg['hang'] * (1 - np.exp(-d / (.35 * cfg['hang']))) * (1 + .45 * rough) + 1
    floor = GROUND - BOTTOM
    for nm_ in ('minecraft:stone', cfg.get('skin', 'minecraft:grass_block[snowy=false]'), cfg.get('under', 'minecraft:dirt')):
        if nm_ not in states:
            states.append(nm_); names.append(nm_.split('[')[0].split(':')[1]); AIR, WATER, PLANT, soft = (np.append(f, False) for f in (AIR, WATER, PLANT, soft))
    keep[:floor + 1] &= bsub[:floor + 1] | solid[:floor + 1] | WATER[sub[:floor + 1]]
    body = mask[None] & (ys <= floor) & (ys > floor - deep_to[None])
    keep &= (ys > floor - deep_to[None]) | bsub
    fill = body & ~bsub & ~(solid & keep)
    if cfg.get('pools'): fill &= ~(WATER[sub] & (ys > floor - 3))
    fill &= ~(ndimage.binary_dilation(bsub, iterations=2) & AIR[sub] & (ys < floor))     # (rooms under the floor stay open)
    sub[fill] = states.index('minecraft:stone')
    sub[fill & (ys > floor - 4)] = states.index(cfg.get('under', 'minecraft:dirt'))
    bare = fill & (ys == floor); bare[floor] &= ~solid[floor + 1]
    sub[bare] = states.index(cfg.get('skin', 'minecraft:grass_block[snowy=false]'))
    keep |= fill; solid = ~soft[sub] & keep | solid & keep
ground = solid & ~bsub
# (a natural cave nobody built in and that never meets the sky counts as rock)
hollow_lab, k = ndimage.label(~solid)
sky = np.zeros(k + 1, bool)
for face in (hollow_lab[-1], hollow_lab[:, 0], hollow_lab[:, -1], hollow_lab[:, :, 0], hollow_lab[:, :, -1]):
    sky[np.unique(face)] = True
sky[np.unique(hollow_lab[ndimage.binary_dilation(bsub) & ~solid])] = True
cave = ~solid & ~sky[hollow_lab]
rock = solid | cave
deep = ndimage.binary_erosion(rock, np.ones((3, 3, 3)), iterations=SHELL, border_value=1)
if cfg.get('sides', True) and 'lift' in cfg:       # (the hill's cut side stands higher than the land eased round it: no looking in under its skin)
    deep &= ndimage.binary_erosion(mask, iterations=3)
if not cfg.get('hollow'):                          # (a whole mountain or island may be left empty inside: solid, it is too much to load)
    deep &= np.logical_and.accumulate(rock, 0)          # (nothing hollow under it: a ledge or a cellar's roof stays whole)
if cfg.get('hang'): deep[:] = False
keep &= ~(ground & deep) & ~cave
stood = np.concatenate([np.ones((1, D, W), bool), rock[:-1]]) & solid      # (blocks with ground right under them)
if SEA is not None:
    # the sea is the world's own; pools and moats above it are the build's
    keep &= ~(WATER[sub] & (ys + BOTTOM <= SEA))
    dry = cfg.get('dry', [])
if cfg.get('no_water'):
    keep &= ~WATER[sub]

# ---- the land round it, eased to the floor
if BLEND:
    pad = np.pad(mask, BLEND); D2, W2 = pad.shape
    dist, (iz, ix) = ndimage.distance_transform_edt(~pad, return_indices=True)
    ring = (dist > 0) & (dist < BLEND)
    out = np.zeros((H, D2, W2), sub.dtype); okeep = np.zeros((H, D2, W2), bool)
    out[:, BLEND:-BLEND, BLEND:-BLEND] = sub; okeep[:, BLEND:-BLEND, BLEND:-BLEND] = keep
    tp = np.pad(ndimage.median_filter(top, 5), BLEND, mode='edge'); edge = tp[iz, ix].astype(float)
    # (the mask's edge heights smoothed round it, so the ease isn't in ribs)
    w = ndimage.gaussian_filter(ring.astype(float), 3) + 1e-6
    edge = np.where(ring, ndimage.gaussian_filter(np.where(ring, edge, 0.0), 3) / w * np.clip(dist / 4, 0, 1) + edge * (1 - np.clip(dist / 4, 0, 1)), edge)
    t = dist / BLEND; t = t * t * (3 - 2 * t)
    if 'rise' in cfg:                               # (a tree or a crag at the edge isn't the land's height: eased from this much over the floor at most)
        edge = np.minimum(edge, GROUND - BOTTOM + cfg['rise'])
    want = np.rint(edge * (1 - t) + (GROUND - BOTTOM) * t).astype(int)
    sid = {s: i for i, s in enumerate(states)}
    def st(s):
        if s not in sid:
            sid[s] = len(states); states.append(s)
        return sid[s]
    skin, under = st(cfg.get('skin', 'minecraft:grass_block[snowy=false]')), st(cfg.get('under', 'minecraft:dirt'))
    lay = ring[None] & (ys <= want) & (ys > want - 1 - SHELL)
    out[lay] = under; okeep |= lay
    rock = np.pad(rock, ((0, 0), (BLEND, BLEND), (BLEND, BLEND))); stood = np.pad(stood, ((0, 0), (BLEND, BLEND), (BLEND, BLEND))) | lay
    out[ring[None] & (ys == want)] = skin
    sub, keep, mask = out, okeep, pad | ring
    XA -= BLEND; ZA -= BLEND; D, W = D2, W2
    top = np.where(ring, want, np.pad(top, BLEND, constant_values=-1))
    bsub = np.pad(bsub, ((0, 0), (BLEND, BLEND), (BLEND, BLEND)))

# ---- the footing: under each column that stood on the map's ground
if cfg.get('hang'): stood[:] = False                # (nothing under a floating island to fill down to)
footing = cfg.get('footing', 'minecraft:blackstone' if cfg.get('nether') else 'minecraft:stone')
if footing not in states: states.append(footing)
low = np.argmax(keep, 0); has = keep.any(0)
fz, fx = np.nonzero(has); fy = low[fz, fx]
sel = stood[fy, fz, fx] & ~bsub[fy, fz, fx] & (fy + BOTTOM <= (SEA or GROUND) + 1) & (fy < top[fz, fx])
sub[fy[sel], fz[sel], fx[sel]] = states.index(footing)

# ---- swaps, extras
if len(names) != len(states):
    names = [s.split('[')[0].split(':')[1] for s in states]
SWAP, PROPS = cfg.get('swap', {}), cfg.get('props', {})
# (blocks set by hand, map x y z: an altar, the beds a household needs)
for px, py, pz, ps in cfg.get('place', []):
    if ps not in states: states.append(ps); names.append(ps.split('[')[0].split(':')[1])
    q = (py - BOTTOM, pz - ZA, px - XA)
    if keep[q]: raise SystemExit(f'{ps} at {px} {py} {pz}: {states[sub[q]]} stands there')
    sub[q] = states.index(ps); keep[q] = True
WATER = np.append(WATER, np.zeros(len(states) - len(WATER), bool))
DROP = {'spawner', 'trial_spawner', 'vault', 'structure_block', 'jigsaw', 'command_block', 'chain_command_block', 'repeating_command_block', 'barrier', 'light', 'sculk_shrieker',
        'sculk_sensor', 'calibrated_sculk_sensor', 'sculk_catalyst', 'suspicious_sand', 'suspicious_gravel', 'nether_portal', 'end_portal', 'end_gateway', 'structure_void', 'tnt'} - set(cfg.get('stays', [])) | set(cfg.get('gone', []))
RICH = re.compile(r'(diamond|netherite|emerald|gold|iron|lapis|redstone|coal|copper)_(block|ore)|raw_\w+_block|ancient_debris|nether_gold_ore|beacon|enchanting_table|dragon_egg|conduit|\w*shulker_box|ender_chest')
KEEP_RICH = re.compile(cfg.get('keep_rich', r'(coal|copper|redstone|lapis|gold)_block|(coal|copper|iron|redstone|lapis)_ore|enchanting_table'))
def change(s):
    n = s.split('[')[0].split(':')[1]
    for rx, to in SWAP.items():
        if re.fullmatch(rx, n):
            if to == 'air': return None
            keepprops = to.endswith('*')
            s = 'minecraft:' + to.rstrip('*') + (s[s.index('['):] if keepprops and '[' in s else '')
            n = s.split('[')[0].split(':')[1]
            break
    if n in DROP: return None
    if n.startswith('infested_'): s = s.replace('infested_', '')
    if RICH.fullmatch(n) and not KEEP_RICH.fullmatch(n):
        rich[n] += 1
        s = 'minecraft:' + cfg.get('rich_to', 'barrel') if 'shulker' in n or n == 'ender_chest' else 'minecraft:' + cfg.get('ore_to', {'gold': 'yellow_terracotta', 'iron': 'light_gray_concrete', 'diamond': 'light_blue_terracotta', 'emerald': 'green_concrete'}.get(n.split('_')[0], 'polished_andesite')) if n.endswith('_block') else 'minecraft:stone'
    if '[' in s:
        h, p = s[:-1].split('['); kv = dict(x.split('=') for x in p.split(','))
        if SEA is not None and 'waterlogged' in kv and cfg.get('nether'): kv['waterlogged'] = 'false'
        if n in PROPS: kv.update(PROPS[n])
        if 'distance' in kv and 'persistent' in kv: kv['persistent'] = 'true'
        s = h + '[' + ','.join(f'{k}={v}' for k, v in kv.items()) + ']'
    return s
rich = Counter(); final = [change(s) for s in states]
extra = nbtlib.load(base + '.extra.nbt')
bes = {(int(b['x']), int(b['y']), int(b['z'])): b for b in extra['bes']}
EMPTIED = re.compile(r'minecraft:(chest|trapped_chest|barrel|furnace|smoker|blast_furnace|campfire|soul_campfire|hopper|dispenser|dropper|brewing_stand|beehive|bee_nest|shulker_box|ender_chest|decorated_pot|crafter|shelf|chiseled_bookshelf|jukebox)')
LOOT = cfg.get('loot', {}); looted = Counter()      # (a block's name: its loot table, and how many of them have it: one in so many)
BLANK = cfg.get('blank_signs', True); SAY = cfg.get('signs', {})
signs = Counter()
def entity_data(b, s, y):
    n = s.split('[')[0]
    if EMPTIED.fullmatch(str(b['id'])):
        for rx, (table, every) in LOOT.items():
            if re.fullmatch('minecraft:' + rx, n):
                looted[rx] += 1
                if looted[rx] % every == 1 % every:
                    return Compound({'id': String('minecraft:barrel' if n.endswith('barrel') else 'minecraft:chest'), 'LootTable': String(table)})
        return None
    t = Compound({k: v for k, v in b.items() if k not in ('x', 'y', 'z', 'keepPacked', 'LootTable', 'LootTableSeed', 'Items', 'item', 'components', 'Book', 'RecordItem', 'Lock', 'lock')})
    if 'sign' in str(b['id']):
        for side in ('front_text', 'back_text'):
            if side in t:
                m = [x if isinstance(x, str) else x.get('text', x.get('', '')) for x in t[side].get('messages', [])]
                m = [re.sub(r'^"|"$', '', str(x)) for x in m]
                text = ' '.join(x.strip() for x in m if x.strip())
                new = SAY.get(text)
                signs[(text, 'kept' if new else 'wiped')] += bool(text)
                side_t = Compound(t[side]); side_t.pop('filtered_messages', None)
                side_t['messages'] = List[String]([String(x) for x in (new or ['', '', '', ''])])
                t[side] = side_t
    if 'skull' in str(b['id']):
        for k in ('profile', 'SkullOwner', 'custom_name'): t.pop(k, None)
    return t

# ---- entities: what hangs on the walls and stands in the rooms
KEEP = {'minecraft:painting', 'minecraft:item_frame', 'minecraft:glow_item_frame', 'minecraft:armor_stand'} | set(cfg.get('keep_ents', []))
GOOD = re.compile(r'minecraft:(leather|chainmail|iron|golden|stone|wooden|bread|apple|cod|salmon|carrot|potato|map|book|paper|clock|compass|shears|bucket|bowl|bow|arrow|fishing_rod|lantern|torch|flower|wheat|string|feather|candle|bone|skeleton|wither|player|zombie|creeper|carved|gold|brick|nether|blaze|crossbow|shield|.*_banner|.*_dye|.*_wool|cooked|porkchop|beef|mutton|chicken|rabbit|melon|pumpkin|sweet|glow|egg|cake|cookie|sugar|poppy|dandelion).*')
NO = re.compile(r'.*(netherite|diamond|enchanted_golden|totem|elytra|nether_star|golden_apple|spawn_egg|command|_block|player_head|filled_map|nether_wart).*')
def item_ok(i):
    s = str(i.get('id', ''))
    if not GOOD.fullmatch(s) or NO.fullmatch(s): return None
    return Compound({'id': String(s), 'count': Int(1)})
ents = list(extra['ents'])
for p in cfg.get('chunk_entities', []):
    import glob
    for f in glob.glob(p + '/*.nbt'):
        ents += list(nbtlib.File.parse(open(f, 'rb')).get('entities', []))
placed, seen = [], set()
for e in ents:
    if str(e['id']) not in KEEP: continue
    p = [float(v) for v in e['Pos']]
    if not (XA <= p[0] < XA + W and BOTTOM <= p[1] < TOP and ZA <= p[2] < ZA + D) or not mask[int(p[2] // 1) - ZA, int(p[0] // 1) - XA]: continue
    key = (str(e['id']), *[round(v, 2) for v in p])
    if key in seen: continue
    seen.add(key)
    drop = {'UUID', 'Leash', 'leash', 'Owner', 'Motion', 'CustomName', 'CustomNameVisible', 'Tags', 'Invulnerable', 'components', 'data', 'fall_distance', 'WorldUUIDMost', 'WorldUUIDLeast', 'attributes', 'active_effects', 'LootTable'}
    t = Compound({k: v for k, v in e.items() if k not in drop})
    if 'Item' in t:
        i = item_ok(t['Item'])
        if i: t['Item'] = i
        else: t.pop('Item')
    if 'equipment' in t:
        t['equipment'] = Compound({k: v for k, v in ((k, item_ok(v)) for k, v in t['equipment'].items()) if v})
    bp = [int(v) for v in e['block_pos']] if 'block_pos' in e else [int(np.floor(v)) for v in p]
    placed.append((bp, p, 'block_pos' in e, t))

# ---- the tiles
ox, oz = XA, ZA
os.makedirs(cfg['out'], exist_ok=True)
for f in os.listdir(cfg['out']):
    if re.fullmatch(cfg['name'] + r'_\d+_\d+\.nbt', f): os.remove(os.path.join(cfg['out'], f))
nonempty = np.array([f is not None for f in final])
keep &= nonempty[sub]
# (hollows from each column's lowest block up to the ground: cellars, moats and valleys the world would otherwise fill)
lowsolid = np.where(keep.any(0), np.argmax(keep, 0), H)
airy = mask[None] & ~keep & ~rock & (ys > lowsolid[None]) & (ys + BOTTOM <= GROUND)
if SEA is not None: airy &= ~(WATER[sub] & (ys + BOTTOM <= SEA))
if cfg.get('nether'): final = [f if f is None or 'minecraft:water' not in f else 'minecraft:lava[level=0]' for f in final]
parts, total = [], 0
SEAT = cfg.get('seat')                               # (the main hall's box in the map, x0 x1 y0 y1 z0 z1: its tile's part carries it)
beds = 0; EVERY = cfg.get('folk_every')              # (a villager to every so many beds)
TRADES = cfg.get('folk_trades', ['none'])
def villager(x, y, z, trade):
    return Compound({'pos': List[Double]([Double(x + .5), Double(y), Double(z + .5)]), 'blockPos': List[Int]([Int(x), Int(y), Int(z)]), 'nbt': Compound({
        'id': String('minecraft:villager'), 'PersistenceRequired': Byte(1), 'Xp': Int(1), 'Rotation': List[Float]([Float(0), Float(0)]),
        'VillagerData': Compound({'level': Int(2 if trade != 'none' else 1), 'profession': String('minecraft:' + trade), 'type': String('minecraft:' + cfg.get('folk_type', 'plains'))})})})
folk = 0
def tag(s):
    m = re.match(r'([^\[]+)(?:\[(.*)\])?$', s); t = Compound({'id': String(m.group(1))})
    if m.group(2): t['properties'] = Compound({k: String(v) for k, v in (kv.split('=') for kv in m.group(2).split(','))})
    return t
used = np.zeros(len(states), np.int64)
midx, midz = W // 2, D // 2
# the bottom every tile shares, so one floor sets them all
lowest = int(np.argmax(keep.any((1, 2)))); highest = int(H - np.argmax((keep | airy)[::-1].any((1, 2))))
DOOR = cfg.get('entrance'); marked = 0                # (a ground block before the main gate, map x y z, and the way out: a pattern book's front)
for tz in range(0, D, TILE):
    for tx in range(0, W, TILE):
        s = np.s_[lowest:highest, tz:min(D, tz + TILE), tx:min(W, tx + TILE)]
        k, a, v = keep[s], airy[s], sub[s]
        if not k.any(): continue
        pal, pid, blocks, here_folk = [], {}, [], []
        def ref(st):
            if st not in pid: pid[st] = len(pal); pal.append(tag(st))
            return pid[st]
        th = v.shape[0] - int(np.argmax((k | a)[::-1].any((1, 2))))
        for y, z, x in np.argwhere(k | a):
            y, z, x = int(y), int(z), int(x)
            if not k[y, z, x]:
                blocks.append(Compound({'pos': List[Int]([Int(x), Int(y), Int(z)]), 'state': Int(ref('minecraft:air'))})); continue
            st = final[int(v[y, z, x])]; used[int(v[y, z, x])] += 1
            b = Compound({'pos': List[Int]([Int(x), Int(y), Int(z)]), 'state': Int(ref(st))})
            be = bes.get((XA + tx + x, BOTTOM + lowest + y, ZA + tz + z))
            if be is not None:
                d = entity_data(be, st, y)
                if d is not None: b['nbt'] = d
            if DOOR and [XA + tx + x, BOTTOM + lowest + y, ZA + tz + z] == DOOR[:3]:
                b['state'] = Int(ref('minecraft:jigsaw[orientation=' + DOOR[3] + '_up]'))
                b['nbt'] = Compound({'id': String('minecraft:jigsaw'), 'name': String('minecraft:building_entrance'), 'final_state': String(st)}); marked += 1
            blocks.append(b)
            if '_bed[' in st and 'part=head' in st:
                beds += 1
                if EVERY and beds % EVERY == 0:
                    here_folk.append(villager(x, y + 0.6, z, TRADES[folk % len(TRADES)])); folk += 1
        sz = (v.shape[2], th, v.shape[1])
        es = here_folk
        for fx_, fy_, fz_, trade in cfg.get('folk', []):
            r = [fx_ - XA - tx, fy_ - BOTTOM - lowest, fz_ - ZA - tz]
            if 0 <= r[0] < sz[0] and 0 <= r[2] < sz[2]: es.append(villager(*r, trade)); folk += 1
        for bp, p, hung, t in placed:
            r = [bp[0] - XA - tx, bp[1] - BOTTOM - lowest, bp[2] - ZA - tz]
            if 0 <= r[0] < sz[0] and 0 <= r[2] < sz[2] and 0 <= r[1] < th:
                rel = [q + 0.5 for q in r] if hung else [p[0] - XA - tx, p[1] - BOTTOM - lowest, p[2] - ZA - tz]
                es.append(Compound({'pos': List[Double]([Double(q) for q in rel]), 'blockPos': List[Int]([Int(q) for q in r]), 'nbt': t}))
        f = f"{cfg['name']}_{tx // TILE}_{tz // TILE}"
        File(Compound({'DataVersion': Int(DV), 'size': List[Int]([Int(q) for q in sz]), 'palette': List[Compound](pal), 'blocks': List[Compound](blocks),
                       'entities': List[Compound](es)}), gzipped=True).save(os.path.join(cfg['out'], f + '.nbt'))
        total += len(blocks)
        parts.append({'template': cfg['id'] + f, 'ground': GROUND - BOTTOM - lowest, 'dx': tx + sz[0] // 2 - midx, 'dz': tz + sz[2] // 2 - midz})
        if SEAT and XA + tx <= (SEAT[0] + SEAT[1]) // 2 < XA + tx + TILE and ZA + tz <= (SEAT[4] + SEAT[5]) // 2 < ZA + tz + TILE:
            parts[-1]['seat'] = [SEAT[0] - XA - midx, SEAT[2] - GROUND, SEAT[4] - ZA - midz, SEAT[1] - XA - midx, SEAT[3] - GROUND, SEAT[5] - ZA - midz]
json.dump(parts, open(cfg['name'] + '.parts.json', 'w'))
np.savez_compressed(cfg['name'] + '.cut.npz', sub=np.where(keep, sub, 0), mask=mask); json.dump(states, open(cfg['name'] + '.cutstates.json', 'w'))
print(cfg['name'], 'size', W, highest - lowest, D, 'tiles', len(parts), 'blocks', total, 'entities', len(placed), 'tree blocks out', gone, 'rich', dict(rich),
      'reach', max(max(abs(p['dx']), abs(p['dz'])) for p in parts) + TILE // 2, 'middle of the map', (XA + midx, ZA + midz))
if DOOR and not marked: raise SystemExit('the entrance is on no kept block')
print('  beds', beds, 'folk', folk, 'footings', int(sel.sum()))
print('  signs', [k for k in signs if k[0]][:60])
print('  top states', [(names[i], int(used[i])) for i in np.argsort(-used)[:14]])

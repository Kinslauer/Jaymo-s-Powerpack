"""Makes Kingdoms' dog and cat breed coats (Wayfarers part 6) from the game's own wolf and cat textures.

    python3 tools/breed_textures.py <minecraft-client.jar>

Writes kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/{wolf,cat}/ and the matching
data/jaymoskingdoms/{wolf,cat}_variant/*.json:
  - our 4 dogs and 4 cats: the game's coats recoloured (and a blaze, brindle, mottle, stripes or dark points drawn on);
  - a crossbreed for every pair of breeds: the head (and muzzle and ears) of the first, the body of the second. Its pups
    wear the second's pup coat. Crossbreeds never spawn in the wild: they're only bred.
The breed list must match kingdoms Breeds.java (same ids, same order).
"""
import io, json, os, sys, zipfile
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'kingdoms', 'src', 'main', 'resources')
TEX = os.path.join(ROOT, 'assets', 'jaymoskingdoms', 'textures', 'entity')
DATA = os.path.join(ROOT, 'data', 'jaymoskingdoms')

DOGS = ['pale', 'woods', 'ashen', 'black', 'chestnut', 'rusty', 'spotted', 'striped', 'snowy',
        'moorhound', 'brindle', 'mirewood', 'fenhound']
CATS = ['tabby', 'black', 'red', 'siamese', 'british_shorthair', 'calico', 'persian', 'ragdoll', 'white', 'jellie', 'all_black',
        'dune', 'frostpaw', 'tigerstripe', 'lynxpoint']
OURS = {'moorhound', 'brindle', 'mirewood', 'fenhound', 'dune', 'frostpaw', 'tigerstripe', 'lynxpoint'}
# where ours live (wolf spawns are added to these biomes in Breeds.java); priority 1, as the game's own wolves
DOG_BIOMES = {'moorhound': 'minecraft:meadow', 'brindle': 'minecraft:birch_forest', 'mirewood': 'minecraft:dark_forest',
              'fenhound': 'minecraft:swamp'}
CAT_BIOMES = {'dune': 'minecraft:desert', 'frostpaw': 'minecraft:snowy_plains', 'tigerstripe': 'minecraft:savanna',
              'lynxpoint': 'minecraft:taiga'}
# the head of the adult texture (and muzzle, ears), taken from the first of a cross
WOLF_HEAD = [(0, 0, 20, 10), (0, 10, 14, 17), (16, 14, 22, 17)]
CAT_HEAD = [(0, 0, 20, 9), (0, 10, 12, 13), (0, 24, 10, 28)]
# the front of the head, where the eyes are
WOLF_FACE = (4, 4, 10, 10)
CAT_FACE = (5, 5, 10, 9)

jar = zipfile.ZipFile(sys.argv[1])


def game(path):
    return Image.open(io.BytesIO(jar.read('assets/minecraft/textures/entity/' + path + '.png'))).convert('RGBA')


def wolf_name(breed, kind, baby):
    base = 'wolf' if breed == 'pale' else 'wolf_' + breed
    return base + ('' if kind == 'wild' else '_' + kind) + ('_baby' if baby else '')


def remap(im, dark, light, face=None):
    """Each pixel's lightness onto a dark..light colour ramp; on the face ({@code face} box) the eyes keep their own colours."""
    out = im.copy()
    px = out.load()
    src = im.load()
    lums = [0.299 * r + 0.587 * g + 0.114 * b for (r, g, b, a) in im.get_flattened_data() if a > 0]
    lo, hi = (min(lums), max(lums)) if lums else (0, 255)
    span = max(1.0, hi - lo)
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            t = ((0.299 * r + 0.587 * g + 0.114 * b) - lo) / span
            px[x, y] = tuple(int(dark[i] + (light[i] - dark[i]) * t) for i in range(3)) + (a,)
    if face:
        x0, y0, x1, y1 = face
        for y in range(y0, y1):
            for x in range(x0, x1):
                r, g, b, a = src[x, y]
                lum = 0.299 * r + 0.587 * g + 0.114 * b
                if a and (g > r + 30 or b > r + 30 or lum < 35 or lum > 235):
                    px[x, y] = (r, g, b, a)
    return out


def shade(im, boxes, test, factor):
    px = im.load()
    for (x0, y0, x1, y1) in boxes:
        for y in range(y0, min(y1, im.height)):
            for x in range(x0, min(x1, im.width)):
                r, g, b, a = px[x, y]
                if a and test(x, y):
                    px[x, y] = (int(r * factor), int(g * factor), int(b * factor), a)
    return im


def paint(im, boxes, colour):
    px = im.load()
    for (x0, y0, x1, y1) in boxes:
        for y in range(y0, y1):
            for x in range(x0, x1):
                if px[x, y][3]:
                    px[x, y] = colour + (px[x, y][3],)
    return im


# Fenhound blots: fixed diamond patches on the body (Reason look: patterns are fixed shapes).
FEN_BLOTS = [(46, 27), (47, 14), (30, 5), (48, 20), (29, 3), (46, 9), (27, 2), (20, 19), (43, 14), (28, 19),
             (18, 26), (22, 1), (20, 6), (33, 19)]


def our_dog(breed, kind, baby):
    if breed == 'moorhound':
        im = remap(game('wolf/' + wolf_name('pale', kind, baby)), (58, 44, 40), (196, 170, 156), None if baby else WOLF_FACE)
        if not baby:
            paint(im, [(6, 4, 8, 10), (4, 14, 7, 17)], (236, 232, 226))  # white blaze and muzzle
    elif breed == 'brindle':
        im = game('wolf/' + wolf_name('chestnut', kind, baby))
        if not baby:
            shade(im, [(18, 14, 42, 29), (21, 0, 51, 13), (0, 18, 17, 28)], lambda x, y: (x + y) % 4 == 0, 0.55)
    elif breed == 'mirewood':
        im = remap(game('wolf/' + wolf_name('woods', kind, baby)), (30, 20, 14), (128, 86, 58), None if baby else WOLF_FACE)
    else:  # fenhound
        im = remap(game('wolf/' + wolf_name('pale', kind, baby)), (52, 58, 44), (178, 184, 152), None if baby else WOLF_FACE)
        if not baby:
            blots = FEN_BLOTS
            shade(im, [(18, 0, 51, 29)], lambda x, y: any(abs(x - bx) + abs(y - by) < 2 for bx, by in blots), 0.6)
    return im


def our_cat(breed, baby):
    suffix = '_baby' if baby else ''
    if breed == 'dune':
        return remap(game('cat/cat_red' + suffix), (118, 92, 58), (236, 216, 172), None if baby else CAT_FACE)
    if breed == 'frostpaw':
        return remap(game('cat/cat_white' + suffix), (78, 90, 112), (192, 204, 222), None if baby else CAT_FACE)
    if breed == 'tigerstripe':
        im = game('cat/cat_red' + suffix)
        if not baby:
            shade(im, [(20, 0, 40, 22)], lambda x, y: y % 3 == 0, 0.35)
        return im
    im = remap(game('cat/cat_british_shorthair' + suffix), (92, 68, 44), (212, 178, 128), None if baby else CAT_FACE)  # lynxpoint
    if not baby:
        paint(im, [(0, 10, 12, 13)], (30, 24, 20))  # dark ear tufts
    return im


def dog(breed, kind, baby):
    return our_dog(breed, kind, baby) if breed in OURS else game('wolf/' + wolf_name(breed, kind, baby))


def cat(breed, baby):
    return our_cat(breed, baby) if breed in OURS else game('cat/cat_' + breed + ('_baby' if baby else ''))


def cross(a, b, head):
    out = b.copy()
    for box in head:
        out.paste(a.crop(box), box[:2])
    return out


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def save(im, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path, optimize=True)


def dog_asset(breed, kind, baby):
    if breed in OURS:
        return 'jaymoskingdoms:entity/wolf/' + breed + ('' if kind == 'wild' else '_' + kind) + ('_baby' if baby else '')
    return 'minecraft:entity/wolf/' + wolf_name(breed, kind, baby)


def cat_asset(breed, baby):
    return ('jaymoskingdoms:entity/cat/' if breed in OURS else 'minecraft:entity/cat/cat_') + breed + ('_baby' if baby else '')


KINDS = ['wild', 'tame', 'angry']
# our dogs and cats
for d in DOGS:
    if d in OURS:
        for k in KINDS:
            for baby in (False, True):
                save(our_dog(d, k, baby), os.path.join(TEX, 'wolf', d + ('' if k == 'wild' else '_' + k) + ('_baby' if baby else '') + '.png'))
        write_json(os.path.join(DATA, 'wolf_variant', d + '.json'), {
            'assets': {k: dog_asset(d, k, False) for k in KINDS},
            'baby_assets': {k: dog_asset(d, k, True) for k in KINDS},
            'spawn_conditions': [{'condition': {'type': 'minecraft:biome', 'biomes': DOG_BIOMES[d]}, 'priority': 1}]})
for c in CATS:
    if c in OURS:
        for baby in (False, True):
            save(our_cat(c, baby), os.path.join(TEX, 'cat', c + ('_baby' if baby else '') + '.png'))
        write_json(os.path.join(DATA, 'cat_variant', c + '.json'), {
            'asset_id': cat_asset(c, False), 'baby_asset_id': cat_asset(c, True),
            'spawn_conditions': [{'condition': {'type': 'minecraft:biome', 'biomes': CAT_BIOMES[c]}, 'priority': 1}]})
# the crosses: every pair, the first's head on the second's body; never in the wild
for i, a in enumerate(DOGS):
    for b in DOGS[i + 1:]:
        name = 'cross_' + a + '_' + b
        for k in KINDS:
            save(cross(dog(a, k, False), dog(b, k, False), WOLF_HEAD),
                 os.path.join(TEX, 'wolf', name + ('' if k == 'wild' else '_' + k) + '.png'))
        write_json(os.path.join(DATA, 'wolf_variant', name + '.json'), {
            'assets': {k: 'jaymoskingdoms:entity/wolf/' + name + ('' if k == 'wild' else '_' + k) for k in KINDS},
            'baby_assets': {k: dog_asset(b, k, True) for k in KINDS},
            'spawn_conditions': []})
for i, a in enumerate(CATS):
    for b in CATS[i + 1:]:
        name = 'cross_' + a + '_' + b
        save(cross(cat(a, False), cat(b, False), CAT_HEAD), os.path.join(TEX, 'cat', name + '.png'))
        write_json(os.path.join(DATA, 'cat_variant', name + '.json'), {
            'asset_id': 'jaymoskingdoms:entity/cat/' + name, 'baby_asset_id': cat_asset(b, True), 'spawn_conditions': []})
print('dogs', len(DOGS), 'cats', len(CATS))

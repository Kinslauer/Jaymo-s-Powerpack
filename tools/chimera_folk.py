"""Run from the repo root with the private Chimera's Knights archive as the only argument, then tools/gen_armour_kinds.py.
theblackchimera's road folk (his bandit, his wandering monk) wear their clothes on the skin of their own body. This takes the
clothes off it: the two layers of the coat, the sleeves, the skirt and the trousers become one worn chest piece, and the skin
that shows through a tear or at the neck is cut out, so the wearer's own shows there. The archive is read in memory; only
Kingdoms' baked model, textures, icons, item files, tags, names and the road_armour.json catalogue are written.
"""
from io import BytesIO
import json
from pathlib import Path
import sys
from zipfile import ZipFile

from PIL import Image
import chimera_bake

ROOT = Path('kingdoms/src/main/resources')
ASSETS = ROOT / 'assets/jaymoskingdoms'
DATA = ROOT / 'data'
NS = 'jaymoskingdoms:'
MODEL = 'road_clothes'
# our id: his skin, the name in game
CLOTHES = {
    'road_rags_earth': ('bandit/bandit1', 'Torn Brown Road Rags'),
    'road_rags_indigo': ('bandit/bandit2', 'Indigo Road Rags'),
    'road_rags_indigo_scarf': ('bandit/bandit3', 'Torn Indigo Road Rags'),
    'road_rags_moss': ('bandit/bandit4', 'Moss Road Rags'),
    'road_rags_earth_scarf': ('bandit/bandit5', 'Patched Brown Road Rags'),
    'road_rags_ash': ('bandit/bandit6', 'Ash Road Rags'),
    'guardian_habit_brown': ('monk/monk_brown', "Guardian Monk's Brown Habit"),
    'guardian_habit_grey': ('monk/monk_grey', "Guardian Monk's Grey Habit"),
    'guardian_habit_blue': ('monk/monk_blue', "Guardian Monk's Blue Habit"),
}
# how far the trousers stand off the wearer's own legs
TROUSERS = 0.28
# the skin's colour range on his bodies: warm, light, and redder than it is blue
SKIN_LIGHT, SKIN_WARM = 120, 38

pack = ZipFile(sys.argv[1])


def read(path):
    return json.loads(pack.read(path).decode('utf-8-sig'))


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(obj, Image.Image):
        obj.save(path)
    else:
        compact = 'bbmodels' in path.parts
        path.write_text(json.dumps(obj, indent=None if compact else 2, ensure_ascii=False) + '\n', encoding='utf8')


def clothes(geo):
    """His body's bones with only the clothes left on them, the lower sleeves on the arms they move with."""
    limbs = {b['name']: b for b in geo['bones']}
    limbs['rightArm']['cubes'] += limbs['lowerrarm3']['cubes']
    limbs['leftArm']['cubes'] += limbs['lowerlarm3']['cubes']
    out = []
    for name in ('body', 'rightArm', 'leftArm', 'rightLeg', 'leftLeg'):
        bone = dict(name=name, pivot=limbs[name]['pivot'], cubes=[])
        for c in limbs[name]['cubes']:
            if c['uv'] == [0, 48]:
                continue  # the bare arm
            if c['uv'] == [0, 16]:
                c = dict(c, inflate=TROUSERS)
            bone['cubes'].append(c)
        out.append(bone)
    return dict(geo, bones=out)


def bare(skin):
    """The clothes' skin with the body's own cut out of it."""
    out = skin.copy()
    px = out.load()
    for y in range(16, 48):
        for x in range(64):
            r, g, b, a = px[x, y]
            if a and r > SKIN_LIGHT and r - b > SKIN_WARM and r > g > b and g > 85:
                px[x, y] = 0, 0, 0, 0
    return out


ICON_COLOURS = 12


def icon(skin):
    """The coat laid flat: its front, sleeves out, the skirt under it."""
    out = Image.new('RGBA', (16, 16))
    for layer in (skin.crop((20, 20, 28, 32)), skin.crop((20, 36, 28, 48))):
        out.alpha_composite(layer, (4, 1))
    sleeve = skin.crop((44, 20, 48, 30))
    out.alpha_composite(sleeve, (0, 1))
    out.alpha_composite(sleeve.transpose(Image.Transpose.FLIP_LEFT_RIGHT), (12, 1))
    skirt = skin.crop((49, 41, 54, 45))
    out.alpha_composite(skirt, (3, 12))
    out.alpha_composite(skirt.transpose(Image.Transpose.FLIP_LEFT_RIGHT), (8, 12))
    # (an icon is painted in few, distinct colours: tools/art_audit.py)
    flat = out.convert('RGB').quantize(ICON_COLOURS, dither=Image.Dither.NONE).convert('RGBA')
    flat.putalpha(out.getchannel('A').point(lambda a: 255 if a >= 128 else 0))
    flat.paste((0, 0, 0, 0), mask=flat.getchannel('A').point(lambda a: 255 - a))
    return flat


def tag(path, names):
    target = DATA / (path + '.json')
    text = target.read_text(encoding='utf8')
    have = {v if isinstance(v, str) else v['id'] for v in json.loads(text)['values']}
    new = [NS + n for n in names if NS + n not in have]
    if new:
        end = text.rindex(']')
        indent = '\t' if '\n\t' in text else '  '
        lines = (',\n' + indent * 2).join(map(json.dumps, new))
        target.write_text(text[:end].rstrip() + ',\n' + indent * 2 + lines + '\n' + indent + text[end:], encoding='utf8')


def main(prefixes):
    geo = clothes(read('RP copy/models/entity/bandit.geo.json')['minecraft:geometry'][0])
    chosen = {k: v for k, v in CLOTHES.items() if k.startswith(tuple(prefixes))}
    mesh = None
    lang = {}
    for name, (source, label) in chosen.items():
        skin = bare(Image.open(BytesIO(pack.read(f'RP copy/textures/entity/{source}.png'))).convert('RGBA'))
        made, atlas = chimera_bake.mesh(MODEL, geo, skin)
        for bone in made['bones']:
            chimera_bake.on_limb(bone)
        assert mesh is None or made == mesh, 'every coat is the same shape'
        mesh = made
        save(ASSETS / f'textures/entity/bb/blossom/{name}.png', atlas)
        save(ASSETS / f'textures/item/{name}.png', icon(skin))
        save(ASSETS / f'items/{name}.json', dict(model=dict(type='minecraft:model', model=NS + 'item/' + name)))
        save(ASSETS / f'models/item/{name}.json', dict(parent='minecraft:item/generated', textures=dict(layer0=NS + 'item/' + name)))
        lang['item.jaymoskingdoms.' + name] = label
    save(ASSETS / f'bbmodels/blossom/{MODEL}.json', mesh)
    tag('jaymoskingdoms/tags/item/light_armor', chosen)
    tag('minecraft/tags/item/chest_armor', chosen)
    words = ASSETS / 'lang/parts/road_armour.json'
    kept = json.loads(words.read_text(encoding='utf8')) if words.exists() else {}
    save(words, kept | lang)
    save(ROOT / 'road_armour.json', {n: dict(model=MODEL, kind='robes') for n in CLOTHES if n in chosen or
                                     (ASSETS / f'items/{n}.json').exists()})
    print(len(chosen), 'pieces')


if __name__ == '__main__':
    main(sys.argv[2:] or [''])

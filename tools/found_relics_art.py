"""Paints the icons of the four found relics (foundrelics/), each a hand-drawn 16x16 grid, and writes their item models: the storm
compass (32 needle turns), the guardian's gaze lens, the void-rift shard and the tide-caller's diadem.

    python3 tools/found_relics_art.py            # writes textures, models and item definitions in src/main/resources
    python3 tools/found_relics_art.py <png>      # also writes a preview sheet there

The compass is a ship's: a verdigris case with a brass ring to hang it by and a face the colour of a storm. The lens is a
guardian's orange eye set in prismarine. The shard is a splinter of End night with the light of the other side down its edge.
The diadem is old gold under sea growth with one pearl of sea light. Light comes from the top left; outlines are the darkest
shade of what they wrap.
"""
import json
import math
import os
import sys

from PIL import Image

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'jaymospowers')
TEXTURES = os.path.join(ASSETS, 'textures', 'item', 'found_relics')

COMPASS = '''
.....obbbo......
.....bo.ob......
....oobbboo.....
..oohhlllmmoo...
.ohllffffffmmo..
.olffFFFFFffmo..
ohlfFFFFFFFfmdo.
olfFFFFFFFFFfdo.
olfFFFFFFFFFfdo.
olfFFFFFFFFFfdo.
omlfFFFFFFFfddo.
.omffFFFFFffdo..
.ommffffffddDo..
..oommmdddDoo...
....ooooooo.....
................
'''
COMPASS_COLORS = dict(o='1c2f2b', D='28463f', d='356056', m='4b8576', l='72ad9a', h='a9d8c4', b='c08a3a', f='1b2436', F='2a3850')
# where the needle turns, its bright and dark ends
MIDDLE, TIP, NEAR, TAIL = (6, 8), 'e8f6ff', '8fcdf2', '5a6f94'

LENS = '''
......oooo......
....ooplllpo....
...oplmmmmmpo...
..oplmoooomdpo..
.oplmokEEkomdo..
.olmokEYYEkomdo.
oplmoEYWYEEomdo.
olmmoEYYkkEomdo.
olmmoEYYkkEomdo.
opmdoeEEkkeomdo.
.omdokeEEekodDo.
.opmdokeekoddo..
..omddoooodDo...
...oddddddDo....
....ooDDDoo.....
......ooo.......
'''
LENS_COLORS = dict(o='17332f', D='234f49', d='34726a', m='4f9c8f', l='8fd0c0', p='6db5a6', k='3a1420', e='8f3a1c', E='d9702a', Y='f7b04a', W='fff0c0')

SHARD = '''
..........oo....
.........oHlo...
........oHHlo...
.......oHHHlvo..
......oHHHllvo..
......oHHlllvo..
.....oHHlllvvdo.
....oHHplllvvdo.
....oHHlplvvddo.
...oHHlllpvvdo..
...oHlllvpvddo..
...ollvvvpvdo...
....olvovvddo...
....ovo.ovdo....
.....o..odo.....
.........o......
'''
SHARD_COLORS = dict(o='150a22', d='2a1440', v='4b2470', p='35c9b4', l='8a4fc4', H='d9a8ff')

DIADEM = '''
................
................
.......oo.......
......oTTo......
.....oTWttO.....
..o..oTttSO..o..
.oho.oTtSSO.oho.
.olo..ossO..olO.
.olho.ohlo.ohmO.
.ollhohllmohmmO.
.oglllllmmmmgdO.
.oGglmmmmmmgGdO.
.omGgmmddddGddO.
..oommmmddddOO..
....ooOOOOOO....
................
'''
DIADEM_COLORS = dict(o='5a3a10', O='3f2a0c', d='946018', m='c98f26', l='ecc04a', h='fff0a0', g='3f8a5a', G='28603f',
                     T='7fe6da', t='43bdb4', S='23807f', s='1d6664', W='f0fffb')


def paint(grid, colors):
    rows = grid.strip('\n').split('\n')
    assert len(rows) == 16 and all(len(row) == 16 for row in rows), [len(row) for row in rows]
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != '.':
                img.putpixel((x, y), rgb(colors[key]))
    return img


def rgb(code):
    return tuple(int(code[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def compass(frame):
    """Frame 16 points up the face and each frame after it a 32nd of a turn clockwise, as the plain compass's do."""
    img = paint(COMPASS, COMPASS_COLORS)
    turn = (frame - 16) / 32.0 * 2.0 * math.pi
    ahead = (math.sin(turn), -math.cos(turn))
    for reach, color in ((-2, TAIL), (-1, TAIL), (0, NEAR), (1, NEAR), (2, NEAR), (3, TIP), (4, TIP)):
        img.putpixel((MIDDLE[0] + round(ahead[0] * reach), MIDDLE[1] + round(ahead[1] * reach)), rgb(color))
    return img


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', newline='\n') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


def model(name):
    write(os.path.join(ASSETS, 'models', 'item', name + '.json'),
          {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'jaymospowers:item/found_relics/{name}'}})
    return {'type': 'minecraft:model', 'model': f'jaymospowers:item/{name}'}


def main():
    os.makedirs(TEXTURES, exist_ok=True)
    icons = {'guardians_gaze_lens': paint(LENS, LENS_COLORS), 'void_rift_shard': paint(SHARD, SHARD_COLORS),
             'tide_callers_diadem': paint(DIADEM, DIADEM_COLORS)}
    for name in list(icons):
        write(os.path.join(ASSETS, 'items', name + '.json'), {'model': model(name)})
    turns = []
    for frame in range(32):
        name = f'storm_compass_{frame:02d}'
        icons[name] = compass(frame)
        turns.append(model(name))
    entries = [{'threshold': 0.0 if step == 0 else step - 0.5, 'model': turns[(16 + step) % 32]} for step in range(33)]
    write(os.path.join(ASSETS, 'items', 'storm_compass.json'), {'model': {
        'type': 'minecraft:range_dispatch', 'property': 'minecraft:compass', 'target': 'lodestone', 'scale': 32.0, 'entries': entries}})
    for name, img in icons.items():
        img.save(os.path.join(TEXTURES, name + '.png'))
    if len(sys.argv) > 1:
        shown = ['storm_compass_16', 'storm_compass_19', 'storm_compass_24', 'storm_compass_02', 'guardians_gaze_lens', 'void_rift_shard', 'tide_callers_diadem']
        sheet = Image.new('RGBA', (len(shown) * 136, 176), (139, 139, 139, 255))
        for i, name in enumerate(shown):
            big = icons[name].resize((128, 128), Image.NEAREST)
            sheet.paste(big, (i * 136 + 4, 4), big)
            sheet.paste(icons[name], (i * 136 + 4, 148), icons[name])
        sheet.save(sys.argv[1])


if __name__ == '__main__':
    main()

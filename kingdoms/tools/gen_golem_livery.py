"""Paint original cutout sheets on the vanilla IronGolemModel UV grid."""
from pathlib import Path
from PIL import Image

OUT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/jaymoskingdoms/textures/entity/golem_livery'
OUT.mkdir(parents=True, exist_ok=True)
ramps = {
    'g': '89501f d08b30 f3c550 fff1a1', 'v': '371d55 53287a 743fa3 9558ba',
    'k': '24212d 343142 49465a 747187', 'r': '641d2c 922338 c9393f f16a52',
    'b': '152e50 204679 306ba6 599ccd', 'w': '997e68 cbb599 e9dbbe fff6db',
    't': '15443e 1b6660 299785 61ceaa', 'l': '234936 387042 6a983e abd35c',
    'p': '872e57 b53f69 eb6990 ffb3ac',
}
colors = {k: ['#'+c for c in v.split()] for k, v in ramps.items()}


def dot(x, y, hue, tone=2):
    sheet.putpixel((x, y), tuple(bytes.fromhex(colors[hue][tone][1:])) + (255,))


def stamp(x, y, rows, hue):
    for j, row in enumerate(rows):
        for i, c in enumerate(row):
            if c != '.':
                dot(x+i, y+j, hue, int(c))


def band(y, hue, edge, rivets=False):
    for v in (27, 64):
        for x in range(20):
            light = x in (0, 6, 7, 16)
            dot(60+x, v+y, edge, 3 if light else 2)
            dot(60+x, v+y+1, hue, 2 if light else 1)
            dot(60+x, v+y+2, edge, 0)
            if rivets and x % 5 == 2:
                dot(60+x, v+y+1, 'g', 3)


def leaf(x, y, flower=False):
    stamp(x, y, ['.32.', '3211', '.10.'], 'l')
    if flower:
        stamp(x, y, ['.3.', '323', '.2.'], 'w')
        dot(x+1, y+1, 'g')


def paint(style):
    if style == 'haven':
        for v in (27, 64):
            for x in range(0, 18, 3):
                leaf(60+x, v+x%4, x == 6)
            for j in range(5):
                leaf(66+j%2, v+4+j*3, j == 3)
        for x in (10, 14, 18, 22):
            leaf(x, 8, x == 14)
        for x in range(11, 26, 3):
            leaf(x, 42+x%4)
    elif style in ('faith', 'noble_tyrant'):
        cloth = 'v' if style == 'faith' else 'k'
        band(3, cloth, 'g')
        for x in range(14, 26):
            for y in range(40, 51):
                dot(x, y, 'g' if x in (14, 25) else cloth, 1+x%3)
        for u in (6, 21):
            for x in range(9):
                for y in range(5-abs(x-4)//2):
                    hem = y == 4-abs(x-4)//2
                    dot(u+x, 76+y, 'g' if hem or x in (0, 8) else cloth, 1+x%3)
    elif style == 'warlord':
        band(2, 'k', 'g', True)
        band(18, 'k', 'r', True)
    elif style == 'tyrant':
        band(5, 'r', 'k', True)
    elif style == 'noble':
        band(15, 'b', 'g')
    elif style == 'paranoid':
        band(4, 'k', 'b')
    elif style == 'purist':
        band(6, 'w', 't')
        for x in (13, 22):
            for j in range(11):
                stamp(x, 40+j, ['1321'], 'w')
    elif style == 'reveler':
        band(3, 'p', 'g')
        for v in (27, 64):
            for j in range(8):
                dot(67+j//3, v+6+j, 'p', 3-j%2)
                dot(66, v+6+j//2, 't')
    # Front and back of the chest. Reverse the sash where it crosses the shoulder.
    for u in (11, 40):
        if style == 'haven':
            for x in range(0, 15, 2):
                leaf(u+x, 51+min(x, 14-x)//2, x in (2, 10))
            for j in range(3):
                leaf(u+2+j%2, 55+j*2)
        elif style in ('faith', 'noble_tyrant'):
            for y in range(12):
                edge = 3+min(2, y//4)
                for x in range(edge, 18-edge):
                    trim = x in (edge, 17-edge) or y == 11
                    dot(u+x, 51+y, 'g' if trim else cloth, [1, 2, 3, 2, 1, 2][x%6])
            if style == 'faith':
                stamp(u+5, 52, ['...33...', '.2.32.2.', '..2332..', '12333321',
                                '..2332..', '.2.32.2.', '...32...', '...21...'], 'g')
            else:
                stamp(u+5, 53, ['...33...', '3..22..3', '23.22.32', '12233221',
                                '.111111.', '.323323.', '...22...', '...1....'], 'g')
                stamp(u+8, 56, ['32'], 'r')
        elif style == 'noble':
            for y in range(12):
                x = 1+y if u == 11 else 12-y
                stamp(u+x, 51+y, ['03210'], 'b')
                dot(u+x, 51+y, 'g', 2)
            stamp(u+6, 53, ['..3..', '3.2.3', '.323.', '2.1.2', '.212.', '..1..'], 'g')
        elif style == 'tyrant':
            for x in range(18):
                y = 51+min(x, 17-x)//3
                stamp(u+x, y, ['3', '1', '0'], 'k')
                dot(u+x, y+3+x%2, 'r', 3-x%2)
            stamp(u+6, 56, ['.3221.', '32..21', '21..10', '.2110.'], 'r')
            stamp(u+7, 59, ['.32.', '2..1', '.10.'], 'k')
        elif style == 'warlord':
            for x in range(18):
                for j in (0, 4):
                    stamp(u+x, 51+j+min(x, 17-x)//2, ['3', '2', '0'], 'r')
        elif style == 'paranoid':
            for x in range(18):
                for j in range(3+min(x, 17-x)):
                    dot(u+x, 51+j, 'b' if j%3 else 'k', 1+x%2)
            stamp(u+4, 54, ['...2332...', '.23....32.', '3........2', '.21....12.', '...1111...'], 'g')
            stamp(u+7, 55, ['.33.', '3221', '.11.'], 't')
        elif style == 'purist':
            for x in (2, 11):
                for y in range(12):
                    stamp(u+x, 51+y, ['13231'], 'w')
                for y in (52, 56):
                    stamp(u+x, y, ['..2..', '.3.2.', '2...1', '.2.1.', '..1..'], 't')
                stamp(u+x, 61, ['22222', '10101'], 't')
        elif style == 'reveler':
            for x in range(18):
                dot(u+x, 51+min(x, 17-x)//3, 'g')
            for i, hue in enumerate('ptgbrt'):
                stamp(u+i*3, 52+min(i, 5-i), ['321', '221', '.1.'], hue)


for name in 'faith haven noble_tyrant tyrant warlord noble paranoid purist reveler'.split():
    sheet = Image.new('RGBA', (128, 128))
    paint(name)
    sheet.save(OUT / (name+'.png'))

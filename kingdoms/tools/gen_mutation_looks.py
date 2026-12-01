#!/usr/bin/env python3
"""Hunter's Road, mutagens: the marks each mutation (and each of its three steps) leaves on a body.

Writes, into assets/jaymoskingdoms/textures/entity/mutation/, for each of the six kinds:
  <kind>_<step>.png       64x64 skin-shaped marks (laid over any skin; clear where there is nothing)
  <kind>_<step>_glow.png  the lit part of them (drawn emissive, pulsing)
  <kind>_eyes.png         slit pupils in the kind's colour (drawn lit over a hunter's eyes)
Every step draws the same marks as the one before and more (one random stream per kind), so a body grows into its look.
Run: python3 -I kingdoms/tools/gen_mutation_looks.py
"""
import os, random
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'jaymoskingdoms', 'textures', 'entity', 'mutation')

# skin regions (x, y, w, h): forearms (lower), upper arms, torso, face, head sides
FOREARMS = [(44, 26, 4, 6), (40, 26, 4, 6), (48, 26, 4, 6), (52, 26, 4, 6), (36, 58, 4, 6), (40, 58, 4, 6), (32, 58, 4, 6), (44, 58, 4, 6)]
UPPER = [(44, 20, 4, 6), (40, 20, 4, 6), (48, 20, 4, 6), (52, 20, 4, 6), (36, 52, 4, 6), (40, 52, 4, 6), (32, 52, 4, 6), (44, 52, 4, 6)]
TORSO = [(20, 20, 8, 12), (32, 20, 8, 12), (16, 20, 4, 12), (28, 20, 4, 12)]
FACE = [(8, 8, 8, 8)]
SIDES = [(0, 8, 8, 8), (16, 8, 8, 8), (24, 8, 8, 8)]
LEGS = [(4, 20, 4, 12), (20, 52, 4, 12)]

# per kind: colour of the marks, colour of the lit parts, eyes, and the style
KINDS = {
    'beast':    dict(skin=(120, 86, 40), skin2=(78, 54, 26), glow=(255, 190, 70), eyes=(255, 196, 64), style='stripes'),
    'water':    dict(skin=(48, 150, 150), skin2=(30, 96, 120), glow=(120, 245, 240), eyes=(150, 250, 255), style='scales'),
    'hollow':   dict(skin=(150, 170, 190), skin2=(98, 116, 140), glow=(190, 225, 255), eyes=(215, 238, 255), style='cracks'),
    'necrotic': dict(skin=(98, 128, 76), skin2=(64, 82, 52), glow=(150, 235, 90), eyes=(170, 240, 90), style='stitches'),
    'infernal': dict(skin=(40, 30, 28), skin2=(24, 18, 18), glow=(255, 120, 30), eyes=(255, 140, 40), style='cracks_hot'),
    'spirit':   dict(skin=(150, 120, 220), skin2=(110, 84, 180), glow=(205, 170, 255), eyes=(225, 200, 255), style='swirls'),
}


def px(img, x, y, c, a=255):
    if 0 <= x < 64 and 0 <= y < 64:
        img.putpixel((x, y), (c[0], c[1], c[2], a))


def pick(rng, regions):
    x, y, w, h = rng.choice(regions)
    return x + rng.randrange(w), y + rng.randrange(h), (x, y, w, h)


def walk(rng, img, region_list, start, c, length, a=255):
    x, y, _ = start
    for _ in range(length):
        px(img, x, y, c, a)
        x += rng.choice((-1, 0, 0, 1))
        y += rng.choice((0, 1, 1, -1))
        if not any(rx <= x < rx + rw and ry <= y < ry + rh for rx, ry, rw, rh in region_list):
            break


def draw(kind, step):
    """Step n holds every piece of the steps before it: each piece has a stream of its own (kind, stage, zone, index)."""
    cfg = KINDS[kind]
    skin, glow = Image.new('RGBA', (64, 64), (0, 0, 0, 0)), Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    stages = [
        [(FOREARMS, 14)],
        [(UPPER + TORSO, 12), (FACE + SIDES, 4)],
        [(FOREARMS, 10), (UPPER + TORSO, 8), (FACE + SIDES + LEGS, 10)],
    ]
    for si, stage in enumerate(stages, 1):
        if si > step:
            break
        for zi, (regions, n) in enumerate(stage):
            for i in range(n):
                rng = random.Random(f'mutagen-{kind}-{si}-{zi}-{i}')
                x, y, _ = pick(rng, regions)
                paint(rng, skin, glow, cfg, cfg['style'], x, y, regions)
    return skin, glow


def paint(rng, skin, glow, cfg, style, x, y, regions):
    a = rng.choice((150, 190, 230))
    c1, c2, g = cfg['skin'], cfg['skin2'], cfg['glow']
    if style == 'stripes':
        # claw-scratch bands and tufts
        for i in range(rng.randrange(2, 5)):
            px(skin, x + i, y, c1 if rng.random() < 0.6 else c2, a)
        px(skin, x, y + 1, c2, a)
    elif style == 'scales':
        # a small scale: a diamond of two shades with a lit rim point
        px(skin, x, y, c1, 235)
        px(skin, x + 1, y, c2, 220)
        px(skin, x, y + 1, c2, 220)
        px(skin, x + 1, y + 1, c1, 235)
        if rng.random() < 0.25:
            px(glow, x, y, g, 160)
    elif style == 'cracks':
        walk(rng, skin, regions, (x, y, None), c2, rng.randrange(3, 7), 220)
        if rng.random() < 0.5:
            walk(rng, glow, regions, (x, y, None), g, rng.randrange(2, 5), 170)
    elif style == 'stitches':
        if rng.random() < 0.5:
            # a blotch of rot
            for dx in (0, 1):
                for dy in (0, 1):
                    px(skin, x + dx, y + dy, c1 if (dx + dy) % 2 == 0 else c2, a)
            px(glow, x, y, g, 120)
        else:
            # a stitch: a short line with cross ticks
            for i in range(3):
                px(skin, x + i, y, c2, 235)
            px(skin, x, y - 1, c2, 235)
            px(skin, x + 2, y - 1, c2, 235)
    elif style == 'cracks_hot':
        # char patches, and lava through the cracks between them
        for dx in (0, 1):
            px(skin, x + dx, y, c1, 235)
            px(skin, x + dx, y + 1, c2, 235)
        walk(rng, glow, regions, (x, y, None), g, rng.randrange(3, 6), 255)
    elif style == 'swirls':
        # half-clear violet swirls, with a lit rune dot in some
        for i, (dx, dy) in enumerate(((0, 0), (1, 0), (2, 1), (2, 2), (1, 2))):
            px(skin, x + dx, y + dy, c1 if i % 2 == 0 else c2, 120)
        if rng.random() < 0.4:
            px(glow, x + 1, y + 1, g, 220)


def eyes(kind):
    cfg = KINDS[kind]
    img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    e = cfg['eyes']
    dim = tuple(int(v * 0.6) for v in e)
    for x in (10, 13):
        for y in (11, 12, 13):
            px(img, x, y, e)
    px(img, 9, 12, dim)
    px(img, 14, 12, dim)
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    for kind in KINDS:
        for step in (1, 2, 3):
            skin, glow = draw(kind, step)
            skin.save(os.path.join(OUT, f'{kind}_{step}.png'))
            glow.save(os.path.join(OUT, f'{kind}_{step}_glow.png'))
        eyes(kind).save(os.path.join(OUT, f'{kind}_eyes.png'))
    print('wrote', len(KINDS) * 7, 'textures to', os.path.normpath(OUT))


if __name__ == '__main__':
    main()

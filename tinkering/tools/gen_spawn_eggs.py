#!/usr/bin/env python3
"""Draws the spawn eggs of Tinkers' slimes: our own pictures, as vanilla no longer tints one egg for every mob.

Run from anywhere: python3 tinkering/tools/gen_spawn_eggs.py
"""
import pathlib
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources/assets/tconstruct/textures/item/spawn_egg'

# o outline, O outline in shade, d dark, m middle, l light, h shine, e eye or crack, k core, K core in shade
SLIME = '''
......oooo......
.....olhhlo.....
....olhhllmo....
...olhhllllmo...
...ollllllmmO...
..olleelleemdO..
..olleelleemdO..
.ollllllllllmdO.
.olllllellllmdO.
.omlkkkkkkkkmdO.
.omlkkkkkkkKmdO.
.ommkkkkkkKKddO.
.ommmKKKKKKmddO.
..odmmmmmmmddO..
...oOddddddOO...
.....OOOOOO.....
'''
CLAY = '''
......oooo......
.....ollhlo.....
....oeeeeeeo....
...ollhhllmmo...
...olllhllmmO...
..oeeeeeeeeeeO..
..ollhlllllmdO..
.ollkklllkklmdO.
.oeekKeeekKeeeO.
.ollllllllllmdO.
.olllllllllmmdO.
.oeeeeeeeeeeeeO.
.ommllllllmmddO.
..odmmmmmmmddO..
...oOeeeeeeOO...
.....OOOOOO.....
'''

EGGS = {
    'sky_slime': (SLIME, dict(o='1b7f86', O='14626b', d='2aa9ae', m='3ccfd2', l='6fe9e6', h='c4fbf4', e='0f4a55', k='46b9d8', K='2f93b8')),
    'ender_slime': (SLIME, dict(o='3c0a68', O='2c064f', d='5f1b98', m='7d2fc0', l='a157dd', h='dba6fb', e='1f0338', k='c667f0', K='9a3fce')),
    'terracube': (CLAY, dict(o='5e6476', O='494e5e', d='8087a0', m='959db4', l='abb3c8', h='c8cede', e='6f768b', k='e8b45a', K='b9743a')),
}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (rows, colours) in EGGS.items():
        image = Image.new('RGBA', (16, 16))
        for y, row in enumerate(rows.strip().split('\n')):
            assert len(row) == 16, (name, y, row)
            for x, key in enumerate(row):
                if key != '.':
                    image.putpixel((x, y), tuple(bytes.fromhex(colours[key])) + (255,))
        image.save(OUT / f'{name}.png')


if __name__ == '__main__':
    main()

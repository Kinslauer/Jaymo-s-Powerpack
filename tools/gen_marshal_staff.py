"""Paints Kingdoms' marshal's staff (16x16, vanilla tool style): a stick shaft on the diagonal with a gold band, a gold
finial over a gold crossbar, and a red swallow-tailed pennant hung from the crossbar. Shaded with tools/vanilla_style (vanilla's stick and gold ramps).
Run: python3 tools/gen_marshal_staff.py"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'vanilla_style'))
from vstyle import MAT, parts, ramp

OUT = 'kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/marshal_staff.png'
# vanilla red wool/banner, darkest to lightest
RED = ramp('3d0d0c', '5e1513', '8a1f1d', 'a12722', 'b02e26', 'c8433a', 'dc5f52')

GRID = """
................
..............g.
.............ggg
.....gggggggggg.
.....rrrrrrr//..
.....rrrrrr//...
.....rrrrr//....
.....r.rr//.....
.....r..//......
.......gg.......
......//........
.....//.........
....//..........
...//...........
..//............
.//.............
"""

img = parts(GRID, {'g': MAT['gold'], 'r': RED}, order=['/', 'r', 'g'])
# the gold is one pixel thick: lit by hand from the gold ramp, light along the top and left, dark at the far ends
G = {k: tuple(int(v[i:i + 2], 16) for i in (0, 2, 4)) + (255,) for k, v in
     dict(dark='825d16', mid='dc9613', lit='e9b115', glint='fdff76').items()}
gpx = img.load()
for x in range(5, 15):
    gpx[x, 3] = G['dark'] if x == 5 else G['lit'] if x < 12 else G['mid']
gpx[14, 1] = G['lit']
gpx[13, 2], gpx[14, 2], gpx[15, 2] = G['lit'], G['glint'], G['dark']
gpx[7, 9], gpx[8, 9] = G['lit'], G['dark']
img.save(OUT)
px = img.load()
for y in range(16):
    print(''.join('#' if px[x, y][3] else '.' for x in range(16)))
print('colours:', len({px[x, y] for x in range(16) for y in range(16) if px[x, y][3]}))

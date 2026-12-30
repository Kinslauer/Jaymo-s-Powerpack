#!/usr/bin/env python3
"""The ten peoples of the uncharted worlds (power/zfighter/outer/folk): their shapes and skins, all our own.

Writes, for each people, its cubes (one file for all of them, read by OuterFolkModel), three skins of cloth and hide, and what glows.
    python3 tools/gen_outer_folk.py            writes them
    python3 tools/gen_outer_folk.py --look OUT  draws them all, front and side, into the picture OUT
A shape is a list of boxes: (part, x, y, z, w, h, d, paint). Pixels, y down, feet at 24, facing -z, from the part's own pivot.
"""
import colorsys, json, math, os, random, sys

from PIL import Image

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = HERE + '/src/main/resources/assets/jaymospowers/textures/entity/outer_folk/'
SHAPES = HERE + '/src/main/resources/assets/jaymospowers/outer_folk/shapes.json'
SIZE = 128
VARIANTS = 3


def rgb(h):
    return (h >> 16 & 255, h >> 8 & 255, h & 255)


def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def turned(c, by, sat=1.0, val=1.0):
    h, s, v = colorsys.rgb_to_hsv(*(max(0, min(255, x)) / 255 for x in c))
    return tuple(255 * x for x in colorsys.hsv_to_rgb((h + by) % 1, min(1, s * sat), min(1, v * val)))


class People:
    """pivots: where each part turns; boxes: the shape; tones: its colours by name; cloth: which of them change from one to the next."""

    def __init__(self, key, tones, cloth, turn, pivots=None):
        self.key, self.tones, self.cloth, self.turn = key, {k: rgb(v) for k, v in tones.items()}, cloth, turn
        self.pivots = {'body': (0, 0, 0), 'head': (0, 0, 0), 'right_arm': (-5, 2, 0), 'left_arm': (5, 2, 0), 'right_leg': (-2, 12, 0), 'left_leg': (2, 12, 0)}
        self.pivots.update(pivots or {})
        self.boxes = []

    def box(self, part, x, y, z, w, h, d, paint, **more):
        self.boxes.append((part, x, y, z, w, h, d, paint, more))
        return self

    def both(self, part, x, y, z, w, h, d, paint, **more):
        """The same on the right and, mirrored, on the left; part is 'arm', 'leg' or 'arm2', or a part of its own ('head', 'body')."""
        right, left = (part, part) if part in ('head', 'body') else ('right_' + part, 'left_' + part)
        self.box(right, x, y, z, w, h, d, paint, **more)
        self.box(left, -x - w, y, z, w, h, d, paint, **more)
        return self


def peoples():
    out = []
    # ---- the Velari: glass skin with a reef growing in it
    p = People('velari', dict(skin=0x5FC9C4, deep=0x2B7F92, coral=0xF07F86, pale=0xD9FFF2, robe=0xE9E3C8, trim=0xE8A84C, eye=0xB8FFF6), ('robe', 'trim', 'coral'), 0.12)
    p.box('head', -3.5, -9, -3.5, 7, 9, 7, 'skin').box('head', -2.5, -1, -2, 5, 2, 4, 'deep')
    for x, h, z in ((-3, 5, -1), (-1, 8, 0), (1, 6, 1), (2.5, 4, -1)):
        p.box('head', x - .5, -9 - h, z - .5, 1, h, 1, 'coral')
    p.box('head', -3, -13, -.5, 2, 1, 1, 'coral').box('head', 1, -14, .5, 3, 1, 1, 'coral').box('head', -1, -16, -.5, 3, 1, 1, 'coral')
    p.both('head', -5.5, -7, -1, 2, 4, 3, 'fin')
    p.box('body', -4, 0, -2, 8, 7, 4, 'robe').box('body', -3.5, 7, -1.5, 7, 4, 3, 'robe').box('body', -4.5, 10, -2.5, 9, 9, 5, 'robe', hem=True).box('body', -4.5, 6, -2.5, 9, 1, 5, 'trim')
    p.both('arm', -2.5, -2, -1.5, 3, 12, 3, 'skin').both('arm', -3, -2.5, -2, 4, 5, 4, 'robe').both('arm', -3.5, 5, -.5, 1, 5, 3, 'fin')
    p.both('leg', -1.5, 0, -1.5, 3, 12, 3, 'skin')
    out.append(p)
    # ---- the Korrun: slabs of living stone
    p = People('korrun', dict(stone=0x9A7F68, dark=0x5F4A3E, moss=0x7E8A4A, vein=0xE8B25A, cloth=0xA6442E, eye=0xFFC45A), ('cloth', 'moss'), 0.3,
               {'head': (0, -3, -2), 'right_arm': (-8, -1, 0), 'left_arm': (8, -1, 0), 'right_leg': (-3.5, 14, 0), 'left_leg': (3.5, 14, 0)})
    p.box('head', -4, -7, -4, 8, 7, 7, 'stone').box('head', -4.5, -8, -4.5, 9, 3, 8, 'dark').box('head', -3, -2, -5, 6, 3, 2, 'stone')
    p.box('body', -7.5, -4, -4, 15, 11, 9, 'stone').box('body', -6, 7, -3, 12, 5, 7, 'dark').box('body', -6.5, 9, -3.5, 13, 7, 8, 'cloth', hem=True)
    p.both('body', -10, -6, -3.5, 5, 5, 8, 'moss').box('body', -4, -5.5, 2, 8, 9, 4, 'dark')
    p.both('arm', -4, -2, -3, 6, 9, 6, 'stone').both('arm', -5, 7, -3.5, 7, 8, 7, 'dark')
    p.both('leg', -3, 0, -3, 6, 10, 6, 'stone')
    out.append(p)
    # ---- the Ixi: four arms, and a great deal to do with them
    p = People('ixi', dict(shell=0x3A2A22, gold=0xE9A12B, pale=0xF7E3A6, sash=0x7A3FA0, eye=0x7CF0B0, wax=0xFFC95A), ('sash', 'gold'), 0.22,
               {'head': (0, -1, -1), 'right_arm': (-4, 1.5, 0), 'left_arm': (4, 1.5, 0), 'right_arm2': (-3.5, 5.5, 0), 'left_arm2': (3.5, 5.5, 0), 'right_leg': (-2, 11, 0), 'left_leg': (2, 11, 0)})
    p.box('head', -4, -7, -3.5, 8, 6, 6, 'shell').box('head', -2.5, -2, -3.5, 5, 2, 4, 'pale')
    p.both('head', -5, -6.5, -4, 3, 4, 4, 'facets').both('head', -2.5, -12, -2, 1, 5, 1, 'shell').both('head', -4.5, -13, -2.5, 3, 2, 2, 'gold')
    p.box('body', -3.5, -1, -2, 7, 8, 5, 'bands').box('body', -2.5, 7, -1.5, 5, 4, 3, 'shell').box('body', -3.5, 6, 1, 7, 7, 8, 'bands').box('body', -4, 0, -2.5, 8, 4, 6, 'sash')
    p.both('arm', -2, -1, -1, 2, 7, 2, 'shell').both('arm', -2.5, 6, -1.5, 3, 6, 3, 'gold')
    p.both('arm2', -2, -1, -1, 2, 6, 2, 'shell').both('arm2', -2.5, 5, -1.5, 3, 5, 3, 'pale')
    p.both('leg', -1.5, 0, -1.5, 3, 6, 3, 'shell').both('leg', -1, 6, 0, 2, 7, 2, 'gold')
    out.append(p)
    # ---- the Lumenid: robes, and a light in them
    p = People('lumenid', dict(night=0x2A2350, robe=0x4C3F8C, light=0xE6D0FF, shard=0xB48CF0, trim=0xF0E6FF, eye=0xFFFFFF), ('robe', 'shard'), 0.2,
               {'head': (0, -2, 0), 'right_arm': (-4.5, 0, 0), 'left_arm': (4.5, 0, 0)})
    p.box('head', -3, -8, -3, 6, 8, 6, 'night').box('head', -3.5, -8.5, -2, 7, 9, 6, 'robe')
    for i in range(7):
        a = math.pi * (0.06 + i / 6.8)
        p.box('head', -math.cos(a) * 8 - 1, -5 - math.sin(a) * 9, 3, 2, 4 if i % 2 == 0 else 3, 1, 'shard')
    p.box('body', -4, -2, -2, 8, 8, 4, 'robe').box('body', -1, -1, -2.6, 2, 6, 1, 'heart').box('body', -4.5, 6, -2.5, 9, 7, 5, 'robe').box('body', -5.5, 13, -3.5, 11, 9, 7, 'robe', hem=True)
    p.both('arm', -3, -1.5, -2, 4, 8, 4, 'robe').both('arm', -3.5, 6, -2.5, 5, 4, 5, 'robe', hem=True).both('arm', -2, 9, -1, 2, 4, 2, 'light')
    p.both('leg', -1, 0, -1, 2, 12, 2, 'night')
    out.append(p)
    # ---- the Sennith: long-necked, crowned with branches in flower
    p = People('sennith', dict(fur=0xE6D3C2, dark=0x7A5648, horn=0xA98A6C, bloom=0xF9B4D0, robe=0xF3EEF2, trim=0x7FA68A, eye=0x3A2A40), ('robe', 'trim'), 0.3,
               {'head': (0, -5, -1), 'right_arm': (-4.5, 1, 0), 'left_arm': (4.5, 1, 0)})
    p.box('head', -3, -6, -3, 6, 6, 6, 'fur').box('head', -2, -3.5, -7, 4, 3.5, 4, 'fur').box('head', -1, -3.5, -7.4, 2, 1, 1, 'dark').both('head', -6, -6, 0, 3, 2, 1, 'fur')
    for s in (-1, 1):
        x = lambda a, w: a if s > 0 else -a - w
        p.box('head', x(1.5, 1), -13, 0, 1, 7, 1, 'horn').box('head', x(2.5, 3), -11, 0, 3, 1, 1, 'horn').box('head', x(5, 1), -15, 0, 1, 5, 1, 'horn')
        p.box('head', x(0.5, 3), -15, -1, 3, 2, 3, 'bloom').box('head', x(4, 3), -17, -1, 3, 2, 3, 'bloom').box('head', x(4, 2), -12, -1.4, 2, 2, 2, 'bloom')
    p.box('body', -1.5, -6, -2, 3, 7, 3, 'fur').box('body', -4, 0, -2, 8, 8, 4, 'robe').box('body', -4.5, 7, -2.5, 9, 2, 5, 'trim').box('body', -4.5, 9, -2.5, 9, 11, 5, 'robe', hem=True).box('body', -5, 0, -2.6, 10, 2, 5, 'trim')
    p.both('arm', -2.5, -1, -1.5, 3, 7, 3, 'robe').both('arm', -3.5, 5, -2.5, 4, 5, 5, 'robe', hem=True).both('arm', -2, 9, -1, 2, 3, 2, 'fur')
    p.both('leg', -1.5, 0, -1.5, 3, 10, 3, 'fur').both('leg', -1.5, 10, -2, 3, 2, 3, 'dark')
    out.append(p)
    # ---- the Corundi: black hide, red stones, and a fire under both
    p = People('corundi', dict(hide=0x33272B, plate=0x5A4448, gem=0xE0284A, ember=0xFF8A2A, apron=0x8A5A32, metal=0xB08A5A, eye=0xFFB040), ('gem', 'apron'), 0.42,
               {'head': (0, -1, 0), 'right_arm': (-6, 1, 0), 'left_arm': (6, 1, 0), 'right_leg': (-2.5, 13, 0), 'left_leg': (2.5, 13, 0)})
    p.box('head', -4, -7, -4, 8, 7, 8, 'hide').box('head', -3, -2, -5, 6, 3, 2, 'plate').both('head', -4.5, -10, -2, 2, 4, 2, 'gem').box('head', -1, -11, -2, 2, 5, 2, 'gem').box('head', -1, -9, 2, 2, 4, 2, 'gem')
    p.box('body', -5.5, -1, -3, 11, 9, 6, 'plate').box('body', -4.5, 8, -2.5, 9, 5, 5, 'hide').box('body', -4, 3, -3.6, 8, 13, 1, 'apron').box('body', -5, 7.5, -3.2, 10, 1.5, 6.4, 'metal')
    p.both('body', -8, -4, -1.5, 3, 5, 3, 'gem').box('body', -2, -2, 3, 4, 9, 3, 'gem')
    p.both('arm', -3, -2, -2, 4, 8, 4, 'hide').both('arm', -3.5, 5, -2.5, 5, 7, 5, 'plate')
    p.both('leg', -2, 0, -2, 4, 11, 4, 'hide')
    out.append(p)
    # ---- the Thalloi: grown, not born
    p = People('thalloi', dict(bark=0x6E5136, leaf=0x5E9A3E, young=0xA9D46A, cap=0xC96A3A, spots=0xF6E2C0, moss=0x44702E, eye=0xF8F2A0), ('leaf', 'cap'), 0.16,
               {'head': (0, -1, 0)})
    p.box('head', -3.5, -7, -3.5, 7, 7, 7, 'bark').box('head', -6, -10, -6, 12, 3, 12, 'cap').box('head', -4, -12, -4, 8, 2, 8, 'cap').both('head', -5, -7, -1, 2, 7, 4, 'leaf').box('head', -3, -7, 3.2, 6, 10, 2, 'leaf')
    p.box('body', -4, -1, -2.5, 8, 13, 5, 'bark').box('body', -5, -1.5, -3, 10, 4, 6, 'leaf').box('body', -5, 9, -3, 10, 8, 6, 'leaf', hem=True).box('body', -4.5, 6, -2.8, 9, 1, 5.6, 'moss')
    p.both('arm', -2.5, -2, -1.5, 3, 9, 3, 'bark').both('arm', -3, 7, -2, 4, 6, 4, 'bark').both('arm', -3.5, -2.5, -2.5, 4, 4, 5, 'leaf').both('arm', -4, 5, -1, 1, 4, 2, 'young')
    p.both('leg', -2, 0, -2, 4, 9, 4, 'bark').both('leg', -2.5, 9, -3, 5, 3, 6, 'moss')
    out.append(p)
    # ---- the Kaavi: feathers, and a way of looking at you
    p = People('kaavi', dict(down=0xF2EAD8, feather=0x2F6FB4, tip=0xF2B63A, beak=0x4A3A32, scale=0xD98A34, wrap=0xB8452F, eye=0xFFD84A), ('feather', 'wrap'), 0.36,
               {'head': (0, -1, 0), 'right_arm': (-4.5, 1, 0), 'left_arm': (4.5, 1, 0), 'right_leg': (-2, 12, 0), 'left_leg': (2, 12, 0)})
    p.box('head', -3, -7, -3, 6, 7, 6, 'down').box('head', -1.5, -4.5, -7, 3, 2, 4, 'beak').box('head', -1, -2.5, -5.5, 2, 1, 3, 'beak')
    for i, h in enumerate((5, 7, 6, 4)):
        p.box('head', -.5, -7 - h, -2 + i * 2, 1, h, 2, 'plume')
    p.both('head', -4, -6, 0, 1, 4, 4, 'feather')
    p.box('body', -4, -1, -2.5, 8, 9, 5, 'down').box('body', -4.5, 1, -3, 9, 3, 6, 'wrap').box('body', -3.5, 8, -2, 7, 4, 4, 'feather').box('body', -3, 9, 2, 6, 11, 1, 'plume')
    p.both('arm', -2.5, -1.5, -1.5, 3, 11, 3, 'feather').both('arm', -3, 0, 1, 1, 15, 6, 'plume')
    p.both('leg', -1.5, 0, -1.5, 3, 5, 3, 'feather').both('leg', -1, 5, -.5, 2, 6, 2, 'scale').both('leg', -2, 11, -3.5, 4, 1, 5, 'scale')
    out.append(p)
    # ---- the Murrel: fur, whiskers and a very good coat
    p = People('murrel', dict(fur=0x7A5C48, belly=0xD9C3A4, coat=0x3F6E9A, lining=0xF2EDE4, nose=0x2A2024, eye=0x18141A), ('coat',), 0.27,
               {'head': (0, 1, -1), 'right_arm': (-5.5, 4, 0), 'left_arm': (5.5, 4, 0), 'right_leg': (-3, 17, 0), 'left_leg': (3, 17, 0)})
    p.box('head', -4, -7, -4, 8, 7, 7, 'fur').box('head', -2.5, -3.5, -6, 5, 3.5, 2, 'belly').box('head', -1, -4, -6.5, 2, 1.5, 1, 'nose').both('head', -4.6, -7.6, -1, 2, 2, 1, 'fur').both('head', -5.5, -2.6, -5.4, 3, .6, .4, 'lining')
    p.box('body', -5, 1, -3.5, 10, 7, 7, 'coat').box('body', -6, 7, -4.5, 12, 10, 9, 'coat', hem=True).box('body', -5, 0, -4, 10, 2, 8, 'lining').box('body', -2, 2, -4.6, 4, 14, 1, 'belly').box('body', -2.5, 13, 3, 5, 3, 11, 'fur')
    p.both('arm', -3, -1.5, -2, 4, 7, 4, 'coat').both('arm', -3.4, 4.6, -2.4, 4.8, 2, 4.8, 'lining').both('arm', -2.5, 6, -2, 3, 3, 4, 'fur')
    p.both('leg', -2, 0, -2, 4, 5, 4, 'fur').both('leg', -2.5, 5, -4, 5, 2, 7, 'fur')
    out.append(p)
    # ---- the Ferrik: small, riveted, and in the middle of something
    p = People('ferrik', dict(rust=0xB4643A, iron=0x6E6A6C, dark=0x3A3638, brass=0xD8A94A, suit=0x4E6A5A, glass=0x9AE8FF, eye=0xBFF4FF), ('suit', 'rust'), 0.3,
               {'head': (0, 5, 0), 'right_arm': (-5.5, 7, 0), 'left_arm': (5.5, 7, 0), 'right_leg': (-2.5, 17, 0), 'left_leg': (2.5, 17, 0)})
    p.box('head', -4.5, -8, -4, 9, 8, 8, 'rust').box('head', -5, -9, -4.5, 10, 2, 9, 'iron').both('head', -4, -6.5, -5.2, 3.6, 3.6, 1.4, 'goggle').box('head', -2.5, -2, -4.5, 5, 1.5, 1, 'dark').box('head', 2.5, -14, 0, 1, 5, 1, 'iron').box('head', 2, -15, -.5, 2, 1.5, 2, 'glass')
    p.box('body', -4.5, 5, -2.5, 9, 9, 5, 'suit').box('body', -4, 14, -2, 8, 3, 4, 'dark').box('body', -5, 12, -3, 10, 1.5, 6, 'brass').box('body', -3.5, 5, 2.5, 7, 8, 4, 'iron').box('body', 1.5, -1, 4, 2, 6, 2, 'brass')
    p.both('arm', -2.5, -1.5, -1.5, 3, 6, 3, 'suit').box('right_arm', -4, 4, -2.5, 5, 6, 5, 'iron').box('right_arm', -3.5, 10, -2.5, 1.5, 3, 4, 'brass').box('right_arm', -.5, 10, -2.5, 1.5, 3, 4, 'brass').box('left_arm', -.5, 4, -1.5, 3, 5, 3, 'rust')
    p.both('leg', -2, 0, -2, 4, 5, 4, 'suit').both('leg', -2.5, 5, -3, 5, 2, 5, 'iron')
    out.append(p)
    return out


def pack(boxes):
    """A place in the sheet for each box: rows, the tallest first. Boxes alike in size and paint share one."""
    places, seen, x, y, row = [None] * len(boxes), {}, 0, 0, 0
    for i in sorted(range(len(boxes)), key=lambda i: -(math.ceil(boxes[i][5]) + math.ceil(boxes[i][6]))):
        part, _, _, _, w, h, d, paint, more = boxes[i]
        w, h, d = math.ceil(w), math.ceil(h), math.ceil(d)
        key = (w, h, d, paint, tuple(more.items()), 'head' in part)
        if key in seen:
            places[i] = seen[key]
            continue
        wide, tall = 2 * (w + d), h + d
        if x + wide > SIZE:
            x, y, row = 0, y + row, 0
        assert y + tall <= SIZE, 'too much for one sheet'
        places[i] = seen[key] = (x, y)
        x, row = x + wide, max(row, tall)
    return places


FACES = ('up', 'down', 'right', 'front', 'left', 'back')


def faces(u, v, w, h, d):
    """Where each face of a box is in the sheet, as the game lays it out."""
    return {'up': (u + d, v, w, d), 'down': (u + d + w, v, w, d), 'right': (u, v + d, d, h), 'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}


SHADE = {'up': 1.12, 'down': 0.62, 'front': 1.0, 'back': 0.9, 'right': 0.84, 'left': 0.84}


def paint(p, tones, name, face, x, y, w, h, more, rnd, n):
    """One pixel of a face: (colour, how much of it glows, how solid)."""
    t = tones
    edge = x == 0 or y == 0 or x == w - 1 or y == h - 1
    plain = lambda c, much=0.10: (mix(c, (0, 0, 0), max(0, -n) * much * 2) if n < 0 else mix(c, (255, 255, 255), n * much), 0, 255)
    c = t.get(name)
    if name == 'fin':
        return mix(t['coral'], t['pale'], x / max(1, w - 1)), 0, 230
    if name == 'coral':
        return (mix(t['coral'], (255, 255, 255), 0.45) if rnd < 0.2 or y == 0 else plain(t['coral'])[0]), 0, 255
    if name == 'skin' and p.key == 'velari':
        g = n + 0.5 * math.sin(x * 1.7 + y * 0.6)
        return mix(t['deep'], t['skin'], 0.5 + 0.5 * g) if g < 0.75 else t['pale'], 0, 255
    if name in ('stone', 'plate'):
        crack = abs(math.sin(x * 0.9 + y * 0.55 + n * 1.5)) < 0.10 and rnd < 0.8
        if crack:
            return (t['vein'], 0.6, 255) if name == 'stone' and rnd < 0.25 else (t['ember'], 0.9, 255) if name == 'plate' and rnd < 0.5 else (mix(c, (0, 0, 0), 0.45), 0, 255)
        return plain(mix(c, (0, 0, 0), 0.22 if edge else 0), 0.2)
    if name == 'moss' and p.key == 'korrun':
        return plain(t['moss'] if n > -0.25 else t['stone'], 0.25)
    if name == 'facets':
        return mix(t['eye'], t['shell'], 0.55 if (x + y) % 2 else 0.1), 0.0 if (x + y) % 2 else 0.8, 255
    if name == 'bands':
        return plain(t['gold'] if (y // 2) % 2 == 0 else t['shell'], 0.15)
    if name == 'heart':
        return mix(t['light'], (255, 255, 255), 0.5), 1.0, 255
    if name in ('shard', 'gem'):
        lit = (x + y) % 3 == 0
        return mix(c, (255, 255, 255), 0.55 if lit else 0.1 + 0.2 * max(0, n)), 0.75 if name == 'shard' else 0.35, 255
    if name == 'light':
        return t['light'], 0.9, 255
    if name == 'bloom':
        return (mix(t['bloom'], (255, 255, 255), 0.55) if rnd < 0.3 else mix(t['bloom'], rgb(0xC0507A), 0.4) if rnd < 0.42 else t['bloom']), 0, 255
    if name == 'cap':
        spot = (x * 7 + y * 13 + (x // 3) * 5) % 17 < 2
        return (t['spots'], 0, 255) if spot and face == 'up' else (mix(t['cap'], (0, 0, 0), 0.5 if face == 'down' and (x + y) % 2 else 0.05), 0, 255)
    if name == 'leaf':
        return (t['young'] if (x + 2 * y) % 5 == 0 else plain(t['leaf'], 0.22)[0]), 0, 0 if more.get('hem') and y > h - 3 and (x * 5 + y) % 3 == 0 else 255
    if name == 'bark':
        return plain(mix(t['bark'], (0, 0, 0), 0.3 if (x + int(2 * n)) % 3 == 0 else 0), 0.2)
    if name == 'plume':
        return mix(t['feather'], t['tip'], 1.0 if y > h - 3 else 0.0 if (x + y) % 3 else 0.25), 0, 0 if y == h - 1 and x % 2 else 255
    if name == 'feather':
        return plain(mix(t['feather'], t['down'], 0.25 if (x + (y // 2)) % 3 == 0 else 0), 0.15)
    if name in ('fur', 'down', 'belly', 'lining'):
        return plain(mix(c, (0, 0, 0), 0.10 if (x * 3 + y * 5) % 7 < 2 else 0), 0.18)
    if name == 'goggle':
        return (t['brass'], 0, 255) if edge else (mix(t['glass'], (255, 255, 255), 0.6 if x + y < 3 else 0), 0.8, 255)
    if name == 'glass':
        return t['glass'], 0.8, 255
    if name in ('rust', 'iron', 'metal', 'brass'):
        rivet = (x in (0, w - 1)) and y % 3 == 1
        return (mix(c, (255, 255, 255), 0.35), 0, 255) if rivet else plain(mix(c, rgb(0x7A3A20), 0.4 if n < -0.35 else 0), 0.16)
    # cloth: a weave, a darker edge, and a hem
    c = c or t['robe']
    if more.get('hem') and y >= h - 2:
        return plain(t.get('trim', mix(c, (0, 0, 0), 0.35)))
    fold = 0.16 if (x + int(1.5 * n)) % 4 == 0 and h > 4 else 0
    return plain(mix(c, (0, 0, 0), fold), 0.08)


def noise(rnd):
    """Soft lumps, -1 to 1, over the whole sheet."""
    small = Image.new('L', (SIZE // 4 + 2, SIZE // 4 + 2))
    small.putdata([rnd.randrange(256) for _ in range(small.width * small.height)])
    big = small.resize((SIZE + 8, SIZE + 8), Image.BICUBIC).load()
    return lambda x, y: max(-1.0, min(1.0, (big[x, y] - 128) / 90 + rnd.uniform(-0.18, 0.18)))


def sheet(p, places, variant):
    tones = dict(p.tones)
    for name in p.cloth:
        tones[name] = turned(tones[name], p.turn * variant, 1.0 if variant != 2 else 0.8, 1.0 if variant != 1 else 0.92)
    rnd = random.Random(p.key + str(variant))
    lump = noise(random.Random(p.key))
    skin, glow = Image.new('RGBA', (SIZE, SIZE)), Image.new('RGBA', (SIZE, SIZE))
    for box, (u, v) in zip(p.boxes, places):
        part, _, _, _, w, h, d, name, more = box
        for face, (fx, fy, fw, fh) in faces(u, v, math.ceil(w), math.ceil(h), math.ceil(d)).items():
            for y in range(fh):
                for x in range(fw):
                    c, lit, solid = paint(p, tones, name, face, x, y, fw, fh, more, rnd.random(), lump(fx + x, fy + y))
                    c = mix((0, 0, 0), c, SHADE[face] * (1 - 0.12 * y / max(1, fh - 1))) if not lit else c
                    put = tuple(int(max(0, min(255, q))) for q in c)
                    skin.putpixel((fx + x, fy + y), put + (solid,))
                    if lit:
                        glow.putpixel((fx + x, fy + y), tuple(int(q * lit) for q in put) + (255,))
    face_of(p, places, tones, skin, glow)
    return skin, glow


def face_of(p, places, tones, skin, glow):
    """The eyes (and whatever else is only on the front of the head), over the first box of the head."""
    i = next(i for i, b in enumerate(p.boxes) if b[0] == 'head')
    w, h, d = (math.ceil(q) for q in p.boxes[i][4:7])
    fx, fy, fw, fh = faces(*places[i], w, h, d)['front']
    eye = tuple(int(q) for q in tones['eye'])

    def dot(x, y, c, lit=True):
        for at in (x, fw - 1 - x):
            skin.putpixel((fx + at, fy + y), tuple(int(q) for q in c) + (255,))
            if lit:
                glow.putpixel((fx + at, fy + y), tuple(int(q) for q in c) + (255,))
    if p.key == 'velari':
        for y in (4, 5):
            dot(1, y, eye), dot(2, y, mix(eye, tones['deep'], 0.3))
        dot(3, 7, tones['deep'], False)
    elif p.key == 'korrun':
        dot(1, 3, eye), dot(2, 3, eye)
    elif p.key == 'lumenid':
        dot(1, 3, eye), dot(1, 4, eye), dot(2, 5, tones['light'])
    elif p.key == 'sennith':
        dot(0, 2, eye, False), dot(1, 2, eye, False), dot(0, 3, eye, False)
    elif p.key == 'corundi':
        dot(1, 3, eye), dot(2, 3, eye), dot(1, 2, tones['ember'])
    elif p.key == 'thalloi':
        dot(1, 3, eye), dot(1, 4, eye), dot(2, 5, mix(tones['bark'], (0, 0, 0), 0.6), False)
    elif p.key == 'kaavi':
        dot(0, 2, eye), dot(1, 2, tones['beak'], False), dot(0, 3, tones['beak'], False)
    elif p.key == 'murrel':
        dot(1, 2, eye, False), dot(1, 3, eye, False), dot(1, 1, mix(tones['fur'], (0, 0, 0), 0.3), False)


def look(out):
    """All of them from the front and turned, drawn a texel at a time."""
    from PIL import ImageDraw
    all_of, scale = peoples(), 9
    board = Image.new('RGB', (len(all_of) // 2 * 330, 2 * 420), (54, 58, 70))
    draw = ImageDraw.Draw(board)
    for i, p in enumerate(all_of):
        places = pack(p.boxes)
        skin, glow = sheet(p, places, i % VARIANTS)
        for view, yaw in enumerate((0.0, 0.7)):
            quads, c, s = [], math.cos(yaw), math.sin(yaw)
            at = lambda x, y, z: (x * c - z * s, y - (x * s + z * c) * 0.18, x * s + z * c)
            for box, (u, v) in zip(p.boxes, places):
                part, bx, by, bz, w, h, d = box[:7]
                px, py, pz = p.pivots[part]
                x0, y0, z0, x1, y1, z1 = px + bx, py + by, pz + bz, px + bx + w, py + by + h, pz + bz + d
                shown = {'front': lambda a, b: (x0 + a * w, y0 + b * h, z0), 'up': lambda a, b: (x0 + a * w, y0, z1 - b * d), 'left': lambda a, b: (x1, y0 + b * h, z0 + a * d)}
                f = faces(u, v, math.ceil(w), math.ceil(h), math.ceil(d))
                for face, where in shown.items():
                    if face == 'left' and yaw == 0.0:
                        continue
                    fx, fy, fw, fh = f[face]
                    for ty in range(fh):
                        for tx in range(fw):
                            col = skin.getpixel((fx + tx, fy + ty))
                            if col[3] < 30:
                                continue
                            corners = [at(*where(a / fw, b / fh)) for a, b in ((tx, ty), (tx + 1, ty), (tx + 1, ty + 1), (tx, ty + 1))]
                            quads.append((sum(q[2] for q in corners), corners, tuple(int(k * (1.0 if face != 'left' else 0.95)) for k in col[:3])))
            quads.sort(key=lambda q: -q[0])
            ox, oy = (i % (len(all_of) // 2)) * 330 + 85 + view * 165, (i // (len(all_of) // 2)) * 420 + 178
            for _, corners, col in quads:
                draw.polygon([(ox + q[0] * scale * 0.88, oy + q[1] * scale * 0.88) for q in corners], fill=col)
    board.save(out)


def main():
    if '--look' in sys.argv:
        look(sys.argv[sys.argv.index('--look') + 1])
        return
    os.makedirs(ART, exist_ok=True)
    os.makedirs(os.path.dirname(SHAPES), exist_ok=True)
    shapes = {}
    for p in peoples():
        places = pack(p.boxes)
        for variant in range(VARIANTS):
            skin, glow = sheet(p, places, variant)
            skin.save(ART + f'{p.key}_{variant}.png', optimize=True)
            if variant == 0:
                glow.save(ART + f'{p.key}_glow.png', optimize=True)
        shapes[p.key] = {'pivots': p.pivots, 'boxes': [[b[0], *places[i], *b[1:7]] for i, b in enumerate(p.boxes)]}
    with open(SHAPES, 'w') as f:
        f.write('{\n' + ',\n'.join(f'  {json.dumps(k)}: {{\n    "pivots": {json.dumps(v["pivots"])},\n    "boxes": [\n' + ',\n'.join('      ' + json.dumps(b) for b in v['boxes']) + '\n    ]\n  }' for k, v in shapes.items()) + '\n}\n')


if __name__ == '__main__':
    main()

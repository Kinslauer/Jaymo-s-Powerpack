#!/usr/bin/env python3
"""Draws the Mage's school spell icons (16x16) for the class tree screen, from shapes in code: each shape is shaded in four
steps with the light from the top-left, and outlined in the darkest step of its own colour (Vanilla-Style rules as in
gen_hunter_signs.py: no black outline, no half-transparent pixels). Our own art; nothing is copied.

Output: kingdoms/src/main/resources/assets/jaymoskingdoms/textures/gui/school/<spell id>.png
The names are the tree nodes' keys without "school_" (ClassTreeTab draws textures/gui/school/<name>.png on each school_* node).
"""
import math
import os
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), "..", "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms",
                   "textures", "gui", "school")
N = 16

# school colours (the effects' own, MageSchools.*_COLOUR)
CONJ, DIV, ENCH, ILLU, WARD, MEND = 0x7FD6E8, 0xF2D98A, 0xE0609A, 0xB69CFF, 0xE8C45A, 0x7CD68A
STEEL, WOOD, WHITE, NIGHT, BLOOD = 0x9AA8BC, 0x9C6B3A, 0xF4F4F8, 0x3A2F55, 0xD84A4A


def ramp(c):
    r, g, b = c >> 16 & 255, c >> 8 & 255, c & 255
    mix = lambda k: tuple(int(v * k) for v in (r, g, b))
    lite = tuple(int(v + (255 - v) * 0.45) for v in (r, g, b))
    return [mix(0.32) + (255,), mix(0.62) + (255,), (r, g, b, 255), lite + (255,)]


# ---- shapes: sets of pixels ----
def pix(pred):
    return {(x, y) for y in range(N) for x in range(N) if pred(x + 0.5, y + 0.5)}


def disc(cx, cy, r):
    return pix(lambda x, y: (x - cx) ** 2 + (y - cy) ** 2 <= r * r)


def ellipse(cx, cy, rx, ry):
    return pix(lambda x, y: ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0)


def ring(cx, cy, r0, r1):
    return pix(lambda x, y: r0 * r0 <= (x - cx) ** 2 + (y - cy) ** 2 <= r1 * r1)


def rect(x0, y0, x1, y1):
    return pix(lambda x, y: x0 <= x < x1 and y0 <= y < y1)


def poly(*pts):
    def inside(x, y):
        c = False
        j = len(pts) - 1
        for i in range(len(pts)):
            xi, yi = pts[i]
            xj, yj = pts[j]
            if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
                c = not c
            j = i
        return c
    return pix(inside)


def line(x0, y0, x1, y1, w=0.6):
    def near(x, y):
        dx, dy = x1 - x0, y1 - y0
        t = max(0.0, min(1.0, ((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)))
        return (x - x0 - t * dx) ** 2 + (y - y0 - t * dy) ** 2 <= w * w
    return pix(near)


class Canvas:
    def __init__(self):
        self.px = {}

    def add(self, shape, colour, outline=True):
        """Paints {shape} shaded in {colour}; then the empty pixels touching it take its darkest step."""
        if not shape:
            return self
        rp = ramp(colour)
        xs, ys = [p[0] for p in shape], [p[1] for p in shape]
        x0, y0, w, h = min(xs), min(ys), max(xs) - min(xs) + 1, max(ys) - min(ys) + 1
        for (x, y) in shape:
            t = ((x - x0) + (y - y0)) / float(max(1, w + h - 2))
            self.px[(x, y)] = rp[3] if t < 0.22 else rp[2] if t < 0.58 else rp[1]
        if outline:
            for (x, y) in shape:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    q = (x + dx, y + dy)
                    if q not in shape and 0 <= q[0] < N and 0 <= q[1] < N and q not in self.px:
                        self.px[q] = rp[0]
        return self

    def cut(self, shape):
        for p in shape:
            self.px.pop(p, None)
        return self

    def image(self):
        img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        for (x, y), c in self.px.items():
            img.putpixel((x, y), c)
        return img


def person(cv, colour, solid=True):
    head, body = disc(8, 5, 2.4), poly((3, 14), (4, 10), (6, 8.5), (10, 8.5), (12, 10), (13, 14))
    if solid:
        return cv.add(body, colour).add(head, colour)
    # unseen: only the dotted edge of a body
    dots = {p for p in (head | body) if (p[0] + p[1]) % 2 == 0}
    return cv.add(dots, colour, False)


def icons():
    out = {}
    # ---- conjuration ----
    cv = Canvas()
    cv.add(poly((4, 14), (4, 8), (6, 3), (9, 2), (10, 4), (13, 7), (13, 9), (10, 9), (9, 11), (8, 14)), CONJ)
    cv.add(poly((6, 3), (7, 0.8), (8, 3)), CONJ)
    cv.add(rect(9, 4, 10, 5), NIGHT, False)
    cv.add(line(4, 5, 4, 11, 0.5), WHITE, False)
    out["spectral_steed"] = cv

    cv = Canvas()
    cv.add(poly((3, 14), (3, 6), (4, 3.5), (8, 2), (12, 3.5), (13, 6), (13, 14)), CONJ)
    cv.add(poly((5.5, 14), (5.5, 7), (6.5, 5.5), (8, 5), (9.5, 5.5), (10.5, 7), (10.5, 14)), NIGHT, False)
    cv.add(rect(7, 9, 9, 14), WHITE, False)
    out["dimension_door"] = cv

    cv = Canvas()
    for s in (1, -1):
        m = lambda x: 8 + s * (x - 8)
        cv.add(poly((m(8.5), 6), (m(11), 2.5), (m(15), 2), (m(14.5), 7), (m(12.5), 11), (m(11), 8.5), (m(10), 10.5), (m(9), 8.5)), STEEL)
        cv.add(line(m(9), 5.5, m(13.5), 3, 0.5), CONJ, False)
    cv.add(poly((6.8, 7), (9.2, 7), (8, 14.5)), CONJ)
    out["stonewings"] = cv

    cv = Canvas()
    cv.add(poly((3, 3), (5.5, 6), (10.5, 6), (13, 3), (13.5, 8), (11, 13), (8, 14.5), (5, 13), (2.5, 8)), CONJ)
    cv.add(poly((6, 11), (10, 11), (9, 13), (7, 13)), NIGHT, False)
    cv.add(rect(5, 8, 7, 9), NIGHT, False)
    cv.add(rect(9, 8, 11, 9), NIGHT, False)
    out["spectral_hounds"] = cv

    # ---- divination ----
    cv = Canvas()
    cv.add(ellipse(8, 8, 6.4, 4.0), DIV)
    cv.add(disc(8, 8, 2.8), CONJ, False)
    cv.add(disc(8, 8, 1.3), NIGHT, False)
    cv.add(rect(6, 6, 7, 7), WHITE, False)
    out["seers_sight"] = cv

    cv = Canvas()
    cv.add(poly((8, 2), (13, 6), (8, 14), (3, 6)), DIV)
    cv.add(poly((8, 2), (13, 6), (3, 6)), WHITE, False)
    cv.add(rect(13, 2, 14, 3), WHITE, False)
    cv.add(rect(2, 10, 3, 11), WHITE, False)
    out["ore_sense"] = cv

    cv = Canvas()
    cv.add(ring(7, 7, 3.0, 5.2), DIV)
    cv.add(line(11, 11, 14, 14, 0.9), WOOD)
    cv.add(rect(6, 5, 8, 9), BLOOD, False)
    cv.add(rect(5, 6, 9, 8), BLOOD, False)
    out["read_weakness"] = cv

    # ---- enchantment ----
    cv = Canvas()
    cv.add(ring(8, 8, 5.0, 6.6), ENCH)
    cv.add(ring(8, 8, 1.4, 3.0), ENCH)
    cv.add(disc(8, 8, 0.6), WHITE, False)
    out["calm_emotions"] = cv

    cv = Canvas()
    for i in range(46):
        a = i * 0.34
        r = 0.4 + i * 0.13
        x, y = int(8 + math.cos(a) * r), int(8 + math.sin(a) * r)
        cv.add({(x, y)}, ENCH, i < 2)
    out["hypnotic_pattern"] = cv

    cv = Canvas()
    cv.add(poly((8, 14), (2, 8), (2, 5), (4, 3), (6.5, 3), (8, 5), (9.5, 3), (12, 3), (14, 5), (14, 8)), ENCH)
    cv.add(rect(4, 5, 6, 6), WHITE, False)
    out["charm"] = cv

    cv = Canvas()
    cv.add(ring(8, 6, 2.6, 4.4).difference({(x, y) for x in range(N) for y in range(8, N)}), STEEL)
    cv.add(rect(3, 8, 13, 14), ENCH)
    cv.add(disc(8, 10.5, 1.2), NIGHT, False)
    cv.add(rect(7.5, 11, 8.5, 13), NIGHT, False)
    out["hold"] = cv

    # ---- illusion ----
    cv = Canvas()
    person(cv, ILLU, solid=False)
    out["invisibility"] = cv

    cv = Canvas()
    cv.add(line(11, 11, 14, 14, 0.8), WOOD)
    cv.add(ellipse(7.5, 7, 4.8, 5.8), ILLU)
    cv.add(ellipse(7.5, 7, 3.2, 4.3), WHITE, False)
    cv.add(line(5, 10, 9, 4, 0.4), ILLU, False)
    out["mirror_image"] = cv

    cv = Canvas()
    cv.add(poly((8, 1.5), (13, 14), (3, 14)), NIGHT)
    cv.add(poly((8, 1.5), (13, 14), (11.5, 14), (8, 4)), ILLU, False)
    cv.add(rect(6, 7, 7, 8), WHITE, False)
    cv.add(rect(9, 7, 10, 8), WHITE, False)
    out["looming_image"] = cv

    # ---- warding ----
    cv = Canvas()
    cv.add(poly((3, 2), (13, 2), (13, 8), (10.5, 12), (8, 14.5), (5.5, 12), (3, 8)), WARD)
    cv.add(poly((5, 4), (11, 4), (11, 7.5), (8, 12), (5, 7.5)), STEEL, False)
    cv.add(rect(7.5, 5, 8.5, 10), WHITE, False)
    out["warding"] = cv

    cv = Canvas()
    cv.add(rect(2, 3, 4, 13), WARD)
    cv.add(rect(12, 3, 14, 13), WARD)
    cv.add(rect(4, 7.5, 12, 8.5), WHITE, False)
    cv.add(rect(6, 6, 7, 7), STEEL, False)
    cv.add(rect(9, 9, 10, 10), STEEL, False)
    out["ward_line"] = cv

    cv = Canvas()
    cv.add(poly((2, 13), (2, 9), (3.5, 5), (8, 2.5), (12.5, 5), (14, 9), (14, 13)), WARD)
    cv.add(poly((4.5, 13), (4.5, 9.5), (5.5, 6.5), (8, 5), (10.5, 6.5), (11.5, 9.5), (11.5, 13)), STEEL, False)
    cv.add(rect(7, 8, 9, 13), WARD, False)
    out["hush_ward"] = cv

    # ---- mending ----
    cv = Canvas()
    cv.add(poly((6, 2), (10, 2), (10, 6), (14, 6), (14, 10), (10, 10), (10, 14), (6, 14), (6, 10), (2, 10), (2, 6), (6, 6)), MEND)
    cv.add(rect(7, 6, 9, 10), WHITE, False)
    out["mending"] = cv

    cv = Canvas()
    cv.add(ellipse(8, 12, 6.2, 2.2), MEND)
    cv.add(ellipse(8, 12, 4.0, 1.2), WHITE, False)
    cv.add(poly((6.5, 11), (9.5, 11), (11, 1.5), (5, 1.5)), WHITE, False)
    out["sanctuary"] = cv

    cv = Canvas()
    cv.add(poly((7, 2), (9, 2), (9, 6), (12.5, 11), (11.5, 14), (4.5, 14), (3.5, 11), (7, 6)), MEND)
    cv.add(rect(6, 1, 10, 3), WOOD)
    cv.add(rect(5, 10, 11, 12), WHITE, False)
    out["restoration"] = cv
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, cv in icons().items():
        cv.image().save(os.path.join(OUT, name + ".png"))
    print(len(icons()), "icons")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Draws the world an incursion brings (Powers client.power.zfighter.sky.FallingWorldClient): five discs side by side,
a living world with its cities lit, a dead one split with fire, only the cracks, laid over any as it breaks, the
Wroth, a world like ours gone to ash, and a stripped world picked down to grey rock with a few camp lamps.

Each cell is 64x64 with its disc 60 across. A few flat colours, lit from the upper left, with hard pixel edges.
Run: python3 tools/gen_falling_world.py
"""
import math
import os
import random

from PIL import Image

CELL, RADIUS = 64, 30.0
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers", "textures",
                   "environment", "falling_world.png")
# shade steps, dark limb to lit face
LIVING_SEA = ((28, 18, 34), (43, 27, 45), (62, 38, 54), (80, 50, 62))
LIVING_LAND = ((58, 30, 28), (92, 46, 36), (128, 66, 44), (160, 90, 56))
LIVING_ICE = ((120, 92, 92), (158, 128, 122), (196, 168, 156), (222, 200, 184))
CLOUD = ((92, 66, 68), (128, 96, 94), (164, 130, 122), (194, 162, 148))
LIGHTS = ((255, 206, 120), (255, 158, 84))
DEAD_ROCK = ((16, 12, 15), (28, 21, 24), (42, 32, 34), (58, 45, 46))
DEAD_PLAIN = ((24, 17, 19), (38, 28, 30), (55, 42, 42), (74, 57, 55))
WROTH_SEA = ((26, 8, 10), (46, 14, 16), (70, 22, 22), (94, 32, 28))
WROTH_LAND = ((22, 20, 22), (38, 34, 35), (58, 51, 50), (80, 70, 66))
WROTH_SMOKE = ((34, 24, 25), (54, 38, 38), (78, 55, 53), (104, 74, 69))
STRIPPED_BASIN = ((34, 36, 39), (56, 59, 63), (84, 88, 92), (114, 118, 122))
STRIPPED_ROCK = ((48, 46, 44), (76, 73, 69), (110, 106, 100), (144, 139, 132))
STRIPPED_SCAR = ((26, 22, 24), (42, 35, 36), (62, 52, 52), (82, 68, 66))
CAMP_LAMP = ((188, 228, 214), (242, 196, 118))
FIRE = ((122, 28, 18), (206, 62, 28), (255, 146, 62))


def noise(seed):
    """Smooth noise on a small lattice, -1 to 1."""
    rng = random.Random(seed)
    grid = {}

    def at(ix, iy):
        return grid.setdefault((ix, iy), rng.uniform(-1, 1))

    for iy in range(-20, 21):
        for ix in range(-20, 21):
            at(ix, iy)

    def value(x, y):
        ix, iy = math.floor(x), math.floor(y)
        fx, fy = x - ix, y - iy
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        top = at(ix, iy) * (1 - fx) + at(ix + 1, iy) * fx
        low = at(ix, iy + 1) * (1 - fx) + at(ix + 1, iy + 1) * fx
        return top * (1 - fy) + low * fy

    return value


def layered(field, x, y):
    return field(x, y) + 0.5 * field(x * 2.1 + 5, y * 2.1 - 3) + 0.25 * field(x * 4.3 - 7, y * 4.3 + 2)


def shade(nx, ny, nz, x, y):
    light = nx * -0.5 + ny * -0.55 + nz * 0.67
    # one step of checker between shades, as hand pixel art does
    light += 0.05 if (x + y) % 2 else -0.05
    return 3 if light > 0.72 else 2 if light > 0.42 else 1 if light > 0.12 else 0


def disc(paint):
    """Every pixel of the disc: its place, its facing and its place on the ball."""
    for y in range(CELL):
        for x in range(CELL):
            dx, dy = (x + 0.5 - CELL / 2) / RADIUS, (y + 0.5 - CELL / 2) / RADIUS
            flat = dx * dx + dy * dy
            if flat <= 1.0:
                nz = math.sqrt(1.0 - flat)
                bulge = 1.0 / (0.55 + 0.45 * nz)
                paint(x, y, dx, dy, nz, dx * bulge, dy * bulge)


def living(image):
    land, sky, rng = noise(2611), noise(87), random.Random(5)

    def paint(x, y, nx, ny, nz, bx, by):
        step = shade(nx, ny, nz, x, y)
        ground = layered(land, bx * 2.2 + 3, by * 2.2 + 1)
        colours = LIVING_ICE if abs(by) > 0.93 + 0.08 * ground else LIVING_LAND if ground > 0.12 else LIVING_SEA
        colour = colours[step]
        if layered(sky, bx * 1.4, by * 5.0) > 0.62:
            colour = CLOUD[step]
        elif colours is LIVING_LAND and step < 3 and rng.random() < (0.2 if step < 2 else 0.07):
            colour = LIGHTS[rng.random() < 0.35]
        image.putpixel((x, y), (*colour, 255))

    disc(paint)


def dead(image):
    rock, split = noise(913), noise(414)

    def paint(x, y, nx, ny, nz, bx, by):
        step = shade(nx, ny, nz, x, y)
        colour = (DEAD_PLAIN if layered(rock, bx * 2.6, by * 2.6) > 0.1 else DEAD_ROCK)[step]
        crack = abs(layered(split, bx * 1.7 + 9, by * 1.7 - 4))
        if crack < 0.035:
            colour = FIRE[2]
        elif crack < 0.075:
            colour = FIRE[1]
        elif crack < 0.12:
            colour = FIRE[0]
        image.putpixel((CELL + x, y), (*colour, 255))

    disc(paint)
    # craters: a dark floor, its far rim lit
    for cx, cy, r in ((22, 20, 4), (43, 27, 3), (28, 45, 5), (14, 34, 2), (46, 43, 3)):
        for y in range(-r, r + 1):
            for x in range(-r, r + 1):
                far = math.hypot(x, y)
                if far <= r and image.getpixel((CELL + cx + x, cy + y))[3]:
                    edge = far > r - 1.1
                    image.putpixel((CELL + cx + x, cy + y), (*((DEAD_PLAIN[3] if x + y > 0 else DEAD_ROCK[0]) if edge else DEAD_ROCK[1]), 255))


def cracks(image):
    split = noise(77)

    def paint(x, y, nx, ny, nz, bx, by):
        crack = abs(layered(split, bx * 2.4 + 2, by * 2.4 + 6))
        if crack < 0.13:
            image.putpixel((CELL * 2 + x, y), (*FIRE[2 if crack < 0.05 else 1 if crack < 0.09 else 0], 255))

    disc(paint)


def wroth(image):
    land, smoke, rng = noise(1206), noise(1887), random.Random(9)

    def paint(x, y, nx, ny, nz, bx, by):
        step = shade(nx, ny, nz, x, y)
        ground = layered(land, bx * 1.9 + 1, by * 1.9 - 2)
        colour = (WROTH_LAND if ground > 0.02 else WROTH_SEA)[step]
        if layered(smoke, bx * 1.2 + 4, by * 4.0) > 0.55:
            colour = WROTH_SMOKE[step]
        elif 0.02 < ground < 0.09 or ground > 0.02 and rng.random() < 0.05:
            # the shores and the towns, still burning
            colour = FIRE[2 if rng.random() < 0.2 else 1 if rng.random() < 0.5 else 0]
        image.putpixel((CELL * 3 + x, y), (*colour, 255))

    disc(paint)


def stripped(image):
    land, scars = noise(4041), noise(717)

    def paint(x, y, nx, ny, nz, bx, by):
        step = shade(nx, ny, nz, x, y)
        ground = layered(land, bx * 2.1 - 2, by * 2.1 + 3)
        scar = abs(layered(scars, bx * 3.2 + 1, by * 1.4 - 2))
        colours = STRIPPED_SCAR if scar < 0.085 else STRIPPED_ROCK if ground > 0.05 else STRIPPED_BASIN
        image.putpixel((CELL * 4 + x, y), (*colours[step], 255))

    disc(paint)
    # a few tiny camp lamps on the rim of the stripped basins (raiders watching down)
    for cx, cy, kind in ((38, 26, 0), (40, 27, 1), (45, 39, 1), (26, 44, 0)):
        if image.getpixel((CELL * 4 + cx, cy))[3]:
            image.putpixel((CELL * 4 + cx, cy), (*CAMP_LAMP[kind], 255))


def main():
    image = Image.new("RGBA", (CELL * 5, CELL), (0, 0, 0, 0))
    living(image)
    dead(image)
    cracks(image)
    wroth(image)
    stripped(image)
    image.save(OUT, optimize=True)


if __name__ == "__main__":
    main()

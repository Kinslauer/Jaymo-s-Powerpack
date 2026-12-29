#!/usr/bin/env python3
"""Draws the Parthenon (Powers client.power.zfighter.sky.ParthenonSky): a ball of ships' hulls welded edge to edge, and
beside it the fires in its seams alone, drawn over it at full light. The top left corner of the picture is plain white,
for its roots. And the ground it leaves, with the heat gone out of it (block/spent_ground, three of them).

Each cell is 128x128 with the ball 120 across. Hulls in a few flat colours, each ship's own paint, lit from the upper
left, with hard pixel edges. Run: python3 tools/gen_parthenon.py
"""
import math
import os
import random

from PIL import Image

CELL, RADIUS = 128, 60.0
ASSETS = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "jaymospowers")
# paint of the ships it's made of, dark limb to lit face: bare iron, rust, old white, olive, raiders' red, patrol blue, brass
PAINTS = (
    ((26, 26, 30), (44, 45, 50), (68, 70, 76), (96, 99, 104)),
    ((34, 20, 16), (60, 34, 24), (92, 52, 34), (124, 74, 48)),
    ((40, 38, 38), (72, 69, 66), (110, 106, 99), (146, 141, 130)),
    ((24, 26, 18), (42, 46, 30), (66, 71, 46), (92, 98, 64)),
    ((38, 14, 14), (66, 24, 22), (98, 38, 33), (130, 56, 46)),
    ((18, 24, 38), (30, 42, 62), (47, 65, 90), (68, 92, 120)),
    ((36, 28, 14), (64, 50, 24), (98, 78, 38), (132, 108, 58)),
)
SEAM, WELD = (10, 9, 11), (150, 130, 108)
FIRE = ((132, 44, 18), (214, 92, 30), (255, 178, 84))
GROUND = ((86, 85, 86), (98, 97, 97), (110, 109, 108), (124, 122, 120))


def shade(nx, ny, nz, x, y):
    light = nx * -0.5 + ny * -0.55 + nz * 0.67 + (0.04 if (x + y) % 2 else -0.04)
    return 3 if light > 0.72 else 2 if light > 0.42 else 1 if light > 0.12 else 0


def star(image):
    rng = random.Random(2912)
    # the ships: each a stretched cell round its middle, on the ball's face
    ships = []
    for _ in range(74):
        a, r = rng.uniform(0, math.tau), math.sqrt(rng.random()) * 1.25
        paint = rng.choices(range(len(PAINTS)), (7, 6, 4, 3, 2, 2, 1))[0]
        ships.append((math.cos(a) * r, math.sin(a) * r, rng.uniform(0, math.pi), rng.uniform(1.0, 2.6), paint, rng.random()))
    lit = [s for s in ships if s[5] < 0.3]
    for y in range(CELL):
        for x in range(CELL):
            dx, dy = (x + 0.5 - CELL / 2) / RADIUS, (y + 0.5 - CELL / 2) / RADIUS
            flat = math.hypot(dx, dy)
            if flat > 1.0:
                continue
            nz = math.sqrt(1.0 - flat * flat)
            bulge = 1.0 / (0.55 + 0.45 * nz)
            bx, by = dx * bulge, dy * bulge
            near = []
            for i, (sx, sy, turn, long, _, _) in enumerate(ships):
                ox, oy = bx - sx, by - sy
                along, over = ox * math.cos(turn) + oy * math.sin(turn), oy * math.cos(turn) - ox * math.sin(turn)
                near.append((math.hypot(along / long, over), i, along, over))
            near.sort()
            (d0, ship, along, over), (d1, other, _, _) = near[0], near[1]
            _, _, _, long, paint, roll = ships[ship]
            # its rim is broken: a hull sticks out here, a gap goes in there
            if flat > 0.955 and (ship * 7 + int(math.atan2(dy, dx) * 9)) % 3 == 0:
                continue
            step, edge = shade(dx, dy, nz, x, y), d1 - d0
            colour = PAINTS[paint][step]
            if edge < 0.012:
                colour = SEAM
            elif edge < 0.026 and (x * 3 + y * 5) % 4 == 0:
                # the welds, a bead at a time
                colour = tuple(c * (step + 2) // 5 for c in WELD)
            else:
                # ribs along each hull, and plates gone out of it
                rib = int(math.floor(along * 26 / long))
                if rib % 4 == 0 or int(math.floor(over * 30)) % 7 == 0:
                    colour = PAINTS[paint][max(0, step - 1)]
                if (rib * 31 + int(math.floor(over * 14)) * 17 + ship * 7) % 23 == 0:
                    colour = SEAM
            image.putpixel((x, y), (*colour, 255))
            fire = None
            if ships[ship] in lit or ships[other] in lit:
                if edge < 0.012:
                    fire = FIRE[2 if (x * 7 + y * 3 + ship) % 5 == 0 else 1]
                elif edge < 0.022:
                    fire = FIRE[0]
            rows = int(math.floor(over * 40)), int(math.floor(along * 40))
            if fire is None and roll > 0.72 and rows[0] % 5 == 2 and rows[1] % 3 == 0 and edge > 0.05 and (rows[1] * 13 + ship) % 4 != 0:
                # a ship with its lights still on
                fire = FIRE[2]
            if fire:
                image.putpixel((CELL + x, y), (*fire, 255))
    for x in range(3):
        for y in range(3):
            image.putpixel((x, y), (255, 255, 255, 255))


def ground(seed):
    rng = random.Random(seed)
    tile = [[1 + (rng.random() < 0.45) for _ in range(16)] for _ in range(16)]
    for _ in range(7):
        # flakes of it, lighter above and darker under
        x, y, w = rng.randrange(16), rng.randrange(16), rng.randint(2, 4)
        for i in range(w):
            tile[y][(x + i) % 16] = 3
            tile[(y + 1) % 16][(x + i) % 16] = 0
    image = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), GROUND[tile[y][x]])
    return image


def main():
    image = Image.new("RGBA", (CELL * 2, CELL), (0, 0, 0, 0))
    star(image)
    image.save(os.path.join(ASSETS, "textures", "environment", "parthenon.png"))
    for i in range(3):
        ground(410 + i).save(os.path.join(ASSETS, "textures", "block", f"spent_ground{i or ''}.png"))


if __name__ == "__main__":
    main()

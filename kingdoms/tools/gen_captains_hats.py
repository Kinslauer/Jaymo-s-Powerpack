#!/usr/bin/env python3
"""The captains' cocked hats: three items (a navy captain's, a pirate captain's, a master's), each with its texture and its model, all ours.
The hats used to be painted on the captains' clothes, where nothing could knock them off: this takes that paint away (the hat layer
of the head in skins/clothing/crew) so the item can be worn instead (ShipHats).

Run from the project root: python3 kingdoms/tools/gen_captains_hats.py   (needs Pillow)"""
import glob, json, math, os, random
from PIL import Image

ASSETS = "kingdoms/src/main/resources/assets/jaymoskingdoms"
HATS = {"sea_captains_hat": ((27, 30, 54), (224, 176, 60)), "pirate_captains_hat": ((38, 32, 31), (224, 176, 60)), "masters_hat": ((92, 62, 38), (190, 142, 78))}


def ramp(base, steps):
    """One colour's ramp, dark to light: the darks lean cool, the lights warm."""
    return [tuple(max(0, min(255, round(c * k + w))) for c, w in zip(base, ((k - 1) * 10, 0, (1 - k) * 14))) + (255,) for k in steps]


def texture(name, felt, trim):
    """Felt in five flat shades, worn in clusters of a few pixels, under a braid of four."""
    random.seed(name)
    cloth, braid = ramp(felt, (0.62, 0.8, 1.0, 1.24, 1.5)), ramp(trim, (0.6, 0.82, 1.0, 1.25))
    im = Image.new("RGBA", (32, 32), cloth[2])
    im.paste(cloth[1], (0, 15, 32, 32))
    for _ in range(46):  # wear: a patch a step lighter or darker than the felt round it
        x, y, step = random.randrange(32), random.randrange(3, 32), random.choice((-1, -1, 1))
        w, h = random.choice(((2, 1), (3, 1), (2, 2), (1, 2)))
        for px in range(x, min(32, x + w)):
            for py in range(y, min(32, y + h)):
                im.putpixel((px, py), cloth[(1 if py > 14 else 2) + step])
    for x in range(32):  # a braid along the top of the turned-up brim, in stitches of three, its shadow under it
        im.putpixel((x, 0), braid[3 if x % 6 < 2 else 2])
        im.putpixel((x, 1), braid[0 if x % 6 == 5 else 1])
        im.putpixel((x, 2), cloth[0])
    im.save(f"{ASSETS}/textures/item/{name}.png")


def box(lo, hi, uv, rot=None):
    e = {"from": [round(v, 3) for v in lo], "to": [round(v, 3) for v in hi],
         "faces": {f: {"uv": uv.get(f, uv["all"]), "texture": "#hat"} for f in ("north", "south", "east", "west", "up", "down")}}
    if rot is not None:
        e["rotation"] = {"origin": [round((a + b) / 2, 3) for a, b in zip(lo, hi)], "axis": "y", "angle": round(rot, 2)}
    return e


def flap(p, q, low, high, thick=0.9):
    """A side of the brim turned up from p to q (x, z), the braid along its top."""
    length = math.hypot(q[0] - p[0], q[1] - p[1])
    mid = ((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)
    angle = math.degrees(math.atan2(q[0] - p[0], q[1] - p[1]))
    while angle > 90:
        angle -= 180
    while angle <= -90:
        angle += 180
    w = min(16.0, length * 0.6)
    face = [0, 0, w, 3.5]
    return box((mid[0] - thick / 2, low, mid[1] - length / 2), (mid[0] + thick / 2, high, mid[1] + length / 2),
               {"all": [0, 0, 1, 3.5], "east": face, "west": face, "up": [0, 0, 0.5, w], "down": [0, 8, 0.5, 8 + w / 2]}, angle)


def model(name):
    felt = [0, 8, 8, 16]
    e = [box((1, 12.2, 1.4), (15, 18.2, 15.4), {"all": [0, 8, 8, 11], "up": felt, "down": felt}),
         box((2.6, 18.2, 3), (13.4, 19.5, 13.8), {"all": [0, 4, 6, 4.6], "up": felt, "down": felt}),
         box((-2, 12, 0), (18, 12.7, 17.6), {"all": [0, 4, 10, 4.4], "up": [0, 6, 10, 15], "down": [0, 6, 10, 15]}),
         *(box((8 - w, 12, z), (8 + w, 12.7, z + 1.6), {"all": [0, 4, 6, 4.4], "up": [0, 6, w, 7], "down": [0, 6, w, 7]})
           for w, z in ((8.2, -1.5), (6.2, -3.1), (4.0, -4.7), (1.9, -6.2)))]
    back, side, front = 17.6, 0.2, -6.4
    for s in (-1, 1):
        e.append(flap((8 + s * 11, back), (8 + s * 9.2, side), 12, 17.4))
        e.append(flap((8 + s * 9.2, side), (8 + s * 0.3, front), 12, 16.6))
    e.append(flap((-3, back), (19, back), 12, 18.2))
    json.dump({"textures": {"hat": f"jaymoskingdoms:item/{name}", "particle": f"jaymoskingdoms:item/{name}"}, "elements": e,
               "display": {"gui": {"rotation": [25, 145, 0], "translation": [0, -3.4, 0], "scale": [0.5, 0.5, 0.5]},
                           "ground": {"translation": [0, 1, 0], "scale": [0.3, 0.3, 0.3]},
                           "fixed": {"rotation": [0, 180, 0], "translation": [0, -3, 0], "scale": [0.55, 0.55, 0.55]},
                           "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 0, 1], "scale": [0.3, 0.3, 0.3]},
                           "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]}}},
              open(f"{ASSETS}/models/item/{name}.json", "w"), indent=2)
    json.dump({"model": {"type": "minecraft:model", "model": f"jaymoskingdoms:item/{name}"}}, open(f"{ASSETS}/items/{name}.json", "w"), indent=2)


for hat, (cloth, braid) in HATS.items():
    texture(hat, cloth, braid)
    model(hat)
for who in ("sea_captain", "pirate_captain", "master"):
    for path in glob.glob(f"{ASSETS}/skins/clothing/crew/{who}_*.png"):
        skin = Image.open(path).convert("RGBA")
        if skin.crop((32, 0, 64, 16)).getbbox():
            skin.paste((0, 0, 0, 0), (32, 0, 64, 16))
            skin.save(path)

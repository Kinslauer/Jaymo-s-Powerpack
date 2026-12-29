#!/usr/bin/env python3
"""Draws what the Parthenon's roots are built of and the soldier that guards them (Powers power.zfighter.parthenon).

Blocks: wreck plating in five states (bare, rusted, frosted, sooted, mossed), the hot weld, the rungs and the knot, open and shut, with their
models, blockstates, items and loot. The soldier: scrap on two legs with one lamp for a face; its cubes are listed here and written into
client LampSoldierModel between its cubes: marks, so the shape and the sheet stay together.
Run: python3 tools/gen_parthenon_roots.py
"""
import json
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..")
RES = os.path.join(ROOT, "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymospowers")
MODEL = os.path.join(ROOT, "src", "client", "java", "com", "jaymospowers", "client", "power", "zfighter", "sky", "LampSoldierModel.java")
SHEET = (128, 64)
# dark to light
STEEL = ((38, 38, 42), (58, 58, 62), (80, 79, 82), (104, 102, 102), (130, 127, 124))
RUST = ((58, 28, 20), (90, 44, 28), (124, 64, 38), (152, 88, 52), (178, 112, 70))
PAINT = ((36, 48, 50), (52, 70, 70), (72, 94, 92), (96, 120, 114), (122, 146, 136))
FROST = ((112, 134, 152), (150, 176, 194), (190, 212, 224), (226, 240, 246))
SOOT = ((14, 12, 14), (24, 21, 22), (36, 32, 32), (50, 45, 44))
MOSS = ((34, 48, 22), (50, 70, 30), (70, 94, 40), (94, 120, 54))
FIRE = ((112, 34, 12), (184, 72, 20), (240, 132, 40), (255, 196, 96), (255, 240, 190))
RED = ((80, 8, 8), (150, 18, 14), (220, 40, 28), (255, 100, 70), (255, 200, 170))
LOOKS = ("bare", "rust", "frost", "soot", "moss")


def plates(seed, colours=STEEL, patch=RUST):
    """Three plates off three ships, lapped, each with its own edge light, rivets and wear."""
    rng = random.Random(seed)
    img = Image.new("RGBA", (16, 16))
    cut, side = rng.randint(6, 9), rng.randint(5, 10)
    for y in range(16):
        for x in range(16):
            if y < cut:
                kind, ex, ey, w, h = 0, x, y, 16, cut
            elif x < side:
                kind, ex, ey, w, h = 1, x, y - cut, side, 16 - cut
            else:
                kind, ex, ey, w, h = 2, x - side, y - cut, 16 - side, 16 - cut
            paint = (colours, patch, colours)[kind] if seed % 2 else (colours, colours, patch)[kind]
            tone = 2 + (kind == 1 and paint is colours)
            if ey == 0 or ex == 0:
                tone += 1
            elif ey == h - 1 or ex == w - 1:
                tone = 0
            elif (ex in (2, w - 3)) and ey in (2, h - 3):
                tone += 1
            elif rng.random() < 0.14:
                tone -= 1
            img.putpixel((x, y), paint[max(0, min(4, tone))] + (255,))
    return img


def grown(img, look, seed):
    """What the land has put on it: rust in runs, frost from the top, soot from below, moss in the seams."""
    rng = random.Random(seed)
    if look == 0:
        return img
    for x in range(16):
        run = rng.randint(1, 7) if look != 2 else rng.randint(3, 9)
        for y in range(16):
            put = None
            if look == 1 and (y < run + 2 and rng.random() < 0.8 or rng.random() < 0.28):
                put = RUST[rng.choice((1, 2, 2, 3))]
            elif look == 2 and (y < run or rng.random() < 0.1):
                put = FROST[3 if y == 0 else 2 if y < run - 1 else 1]
            elif look == 3 and (y > 15 - run or rng.random() < 0.45):
                put = SOOT[rng.choice((1, 2, 2, 3))]
            elif look == 4:
                p = img.getpixel((x, y))
                if sum(p[:3]) < 200 and rng.random() < 0.85 or y < run - 1 and rng.random() < 0.7:
                    put = MOSS[rng.choice((1, 2, 2, 3))]
            if put:
                img.putpixel((x, y), put + (255,))
    return img


def weld(seed):
    img = plates(seed, STEEL, STEEL)
    rng = random.Random(seed)
    at = 8
    for x in range(16):
        at = max(5, min(10, at + rng.choice((-1, 0, 0, 1)))) if x < 13 else at + (at < 8) - (at > 8)
        for d in range(-3, 4):
            heat = 4 - abs(d) - (rng.random() < 0.3)
            if heat >= 0:
                img.putpixel((x, at + d), FIRE[min(4, heat)] + (255,))
    return img


def rungs():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in (2, 3, 12, 13):
            img.putpixel((x, y), STEEL[3 if x in (2, 12) else 1] + (255,))
    for y in (2, 6, 10, 14):
        for x in range(2, 14):
            img.putpixel((x, y), (RUST if y in (6, 14) else STEEL)[4 if x % 5 else 3] + (255,))
            img.putpixel((x, y + 1), STEEL[0] + (255,))
    return img


def knot(shut):
    img = plates(77, STEEL, RUST)
    fire = STEEL if shut else FIRE
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if r < 7:
                img.putpixel((x, y), STEEL[1 if r > 6 else 3] + (255,))
            if r < 5.4:
                img.putpixel((x, y), (RUST[1] if shut and r < 4 else fire[max(0, min(4, int(5.4 - r)))]) + (255,))
    # bands clamped across it
    for i in range(2, 14):
        for at in ((i, i), (i, 15 - i)):
            if not shut and 4 < i < 11:
                continue
            img.putpixel(at, STEEL[4 if shut else 0] + (255,))
            if at[1] < 15:
                img.putpixel((at[0], at[1] + 1), STEEL[0] + (255,))
    return img


def cable():
    rng = random.Random(9)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            # strands wound round each other, a hot one among them
            strand = (x + y) // 3 % 5
            edge = (x + y) % 3
            img.putpixel((x, y), (FIRE[1 + (edge == 1)] if strand == 2 and rng.random() < 0.8 else STEEL[max(0, 1 + (edge == 1) - (edge == 2) - (rng.random() < 0.15))]) + (255,))
    return img


def clamp():
    img = knot(False)
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                img.putpixel((x, y), RUST[3 if x == 0 or y == 0 else 1] + (255,))
            elif (x in (1, 14)) and y % 4 == 2 or (y in (1, 14)) and x % 4 == 2:
                img.putpixel((x, y), STEEL[4] + (255,))
    return img


# part, u, v, x, y, z, w, h, d, colours; from the part's own pivot, y down
CUBES = [
    ("body", 0, 0, -5.5, -2, -3.5, 11, 8, 7, PAINT),
    ("body", 36, 0, -4, 7, -2, 8, 4, 4, STEEL),
    ("body", 0, 15, -2, 5.5, -1.5, 4, 2, 3, RUST),
    ("body", 60, 0, -3, -4, 3.5, 6, 9, 4, RUST),
    ("body", 80, 0, -5, -0.5, -4.2, 5, 4, 1, RUST),
    ("body", 80, 6, 3.4, -5, 2.2, 1, 5, 1, STEEL),
    ("head", 0, 20, -1, -2, -1, 2, 2, 2, STEEL),
    ("head", 14, 15, -3, -8, -3.5, 6, 6, 7, STEEL),
    ("head", 40, 13, -4, -9, -5, 8, 1, 8, RUST),
    ("head", 72, 13, -2, -7, -4.5, 4, 4, 1, FIRE),
    ("right_arm", 0, 28, -3, -1.5, -2, 4, 4, 4, RUST),
    ("right_arm", 16, 28, -2, 2.5, -1, 2, 6, 2, STEEL),
    ("right_arm", 24, 28, -2.5, 8, -2, 3, 8, 4, PAINT),
    ("right_arm", 38, 28, -2.5, 16, -2.5, 1, 3, 5, STEEL),
    ("right_arm", 38, 28, -0.5, 16, -2.5, 1, 3, 5, STEEL),
    ("left_arm", 52, 28, -1, -1.5, -2, 4, 4, 4, STEEL),
    ("left_arm", 16, 28, 0, 2.5, -1, 2, 6, 2, STEEL),
    ("left_arm", 68, 28, -0.5, 8, -2, 3, 8, 4, RUST),
    ("left_arm", 38, 28, -0.5, 16, -2.5, 1, 3, 5, STEEL),
    ("left_arm", 38, 28, 1.5, 16, -2.5, 1, 3, 5, STEEL),
    ("right_leg", 84, 28, -1.5, 0, -1.5, 3, 7, 3, STEEL),
    ("right_leg", 0, 42, -2, 6, -2, 4, 6, 4, RUST),
    ("right_leg", 16, 42, -2, 12, -4, 4, 2, 6, STEEL),
    ("left_leg", 84, 28, -1.5, 0, -1.5, 3, 7, 3, STEEL),
    ("left_leg", 36, 42, -2, 6, -2, 4, 6, 4, PAINT),
    ("left_leg", 16, 42, -2, 12, -4, 4, 2, 6, STEEL),
]


def face(img, x0, y0, w, h, colours, tone, seed):
    rng = random.Random(seed)
    for y in range(h):
        for x in range(w):
            if colours is FIRE:
                shade = 2 + min(x, y, w - 1 - x, h - 1 - y)
            else:
                shade = tone + (y == 0) - (y == h - 1 and h > 2) - (rng.random() < 0.13) + (w > 5 and h > 4 and x in (1, w - 2) and y in (1, h - 2))
            img.putpixel((x0 + x, y0 + y), colours[max(0, min(4, shade))] + (255,))


def soldier():
    img = Image.new("RGBA", SHEET, (0, 0, 0, 0))
    glow = {"amber": Image.new("RGBA", SHEET, (0, 0, 0, 0)), "red": Image.new("RGBA", SHEET, (0, 0, 0, 0))}
    for i, (_, u, v, _, _, _, w, h, d, colours) in enumerate(CUBES):
        for x, y, fw, fh, tone in ((u + d, v, w, d, 4), (u + d + w, v, w, d, 1), (u, v + d, d, h, 2), (u + d, v + d, w, h, 3), (u + d + w, v + d, d, h, 2),
                                   (u + 2 * d + w, v + d, w, h, 2)):
            assert x + fw <= SHEET[0] and y + fh <= SHEET[1], (i, u, v)
            face(img, x, y, fw, fh, colours, tone, u * 131 + v + x)
            if colours is FIRE:
                face(glow["amber"], x, y, fw, fh, FIRE, 2, 0)
                for gy in range(fh):
                    for gx in range(fw):
                        glow["red"].putpixel((x + gx, y + gy), RED[FIRE.index(glow["amber"].getpixel((x + gx, y + gy))[:3])] + (255,))
    out = os.path.join(ASSETS, "textures", "entity")
    img.save(os.path.join(out, "lamp_soldier.png"))
    glow["amber"].save(os.path.join(out, "lamp_soldier_lamp.png"))
    glow["red"].save(os.path.join(out, "lamp_soldier_lamp_red.png"))
    with open(MODEL) as f:
        text = f.read()
    rows = "".join("\t\t{\"%s\", %d, %d, %sF, %sF, %sF, %dF, %dF, %dF},\n" % (c[0], c[1], c[2], *("%g" % n for n in c[3:6]), *c[6:9]) for c in CUBES)
    a, b = text.index("// cubes:start\n") + len("// cubes:start\n"), text.index("\t\t// cubes:end")
    with open(MODEL, "w") as f:
        f.write(text[:a] + rows + text[b:])


def write(path, data):
    path = os.path.join(RES, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def cube(name):
    write(f"assets/jaymospowers/models/block/{name}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"jaymospowers:block/{name}"}})


def item(name, model):
    write(f"assets/jaymospowers/items/{name}.json", {"model": {"type": "minecraft:model", "model": model}})


def loot(name):
    write(f"data/jaymospowers/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"},
          "entries": [{"type": "minecraft:item", "name": f"jaymospowers:{name}"}]}], "random_sequence": f"jaymospowers:blocks/{name}"})


def blocks():
    out = os.path.join(ASSETS, "textures", "block")
    variants = {}
    for look, word in enumerate(LOOKS):
        models = []
        for i in range(3):
            name = "wreck_plating" + ("" if look == 0 else "_" + word) + (str(i) if i else "")
            grown(plates(20 + look * 10 + i, STEEL if i != 1 else PAINT), look, look * 7 + i).save(os.path.join(out, name + ".png"))
            cube(name)
            models += [{"model": "jaymospowers:block/" + name}, {"model": "jaymospowers:block/" + name, "y": 90}]
        variants[f"look={look}"] = models
    write("assets/jaymospowers/blockstates/wreck_plating.json", {"variants": variants})
    item("wreck_plating", "jaymospowers:block/wreck_plating")
    weld(5).save(os.path.join(out, "hot_weld.png"))
    cube("hot_weld")
    write("assets/jaymospowers/blockstates/hot_weld.json", {"variants": {"": {"model": "jaymospowers:block/hot_weld"}}})
    item("hot_weld", "jaymospowers:block/hot_weld")
    rungs().save(os.path.join(out, "hull_rungs.png"))
    write("assets/jaymospowers/models/block/hull_rungs.json", {"parent": "minecraft:block/ladder", "textures": {"particle": "jaymospowers:block/hull_rungs", "texture": "jaymospowers:block/hull_rungs"}})
    write("assets/jaymospowers/models/item/hull_rungs.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymospowers:block/hull_rungs"}})
    write("assets/jaymospowers/blockstates/hull_rungs.json", {"variants": {f"facing={way}": {"model": "jaymospowers:block/hull_rungs", **({"y": y} if y else {})}
          for way, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    item("hull_rungs", "jaymospowers:item/hull_rungs")
    for name, shut in (("root_knot", False), ("root_knot_shut", True)):
        knot(shut).save(os.path.join(out, name + ".png"))
        cube(name)
    write("assets/jaymospowers/blockstates/root_knot.json", {"variants": {"shut=false": {"model": "jaymospowers:block/root_knot"}, "shut=true": {"model": "jaymospowers:block/root_knot_shut"}}})
    item("root_knot", "jaymospowers:block/root_knot")
    for name, img in (("heart_cable", cable()), ("heart_clamp", clamp())):
        img.save(os.path.join(out, name + ".png"))
        cube(name)
        write(f"assets/jaymospowers/blockstates/{name}.json", {"variants": {"": {"model": f"jaymospowers:block/{name}"}}})
        item(name, f"jaymospowers:block/{name}")
    for name in ("wreck_plating", "hot_weld", "hull_rungs", "heart_cable"):
        loot(name)


if __name__ == "__main__":
    blocks()
    soldier()

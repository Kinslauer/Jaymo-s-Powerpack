"""Writes the star ship's block assets (the Tinkerer's star engine and its bells, `sailing/StarShips`): our own textures drawn
here pixel by pixel, their models, blockstates, item models and loot tables.
Run from kingdoms/: python3 -I tools/gen_star_ship.py"""
import json
import os
import random

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")

BRASS = [(74, 50, 22), (112, 78, 32), (150, 108, 46), (186, 140, 62), (218, 176, 92), (244, 214, 140)]
IRON = [(34, 36, 44), (52, 55, 66), (72, 76, 90), (96, 101, 116), (124, 130, 146), (158, 164, 178)]
COPPER = [(82, 40, 28), (120, 60, 42), (156, 82, 56), (190, 106, 74), (216, 134, 98), (238, 168, 130)]
STAR = [(120, 62, 20), (196, 104, 30), (240, 156, 52), (255, 204, 104), (255, 236, 176), (255, 252, 236)]


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def save(img, name):
    folder = os.path.join(ASSETS, "textures", "block")
    os.makedirs(folder, exist_ok=True)
    img.save(os.path.join(folder, name + ".png"))


def plate(ramp, seed, mid=3, rivets=True, seams=()):
    """A sheet of metal: lit along its top and left, dark along its foot and right, a little worn, riveted at its corners."""
    rng = random.Random(seed)
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            k = mid
            r = rng.random()
            if r < 0.10:
                k -= 1
            elif r > 0.93:
                k += 1
            if y == 0 or x == 0:
                k = mid + 1
            if y == 15 or x == 15:
                k = mid - 2
            if y in seams:
                k = mid - 2
            if y - 1 in seams:
                k = mid + 1
            img.putpixel((x, y), ramp[max(0, min(5, k))] + (255,))
    if rivets:
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
            img.putpixel((x, y), ramp[min(5, mid + 2)] + (255,))
            img.putpixel((x + 1 if x < 8 else x - 1, y), ramp[mid] + (255,))
            img.putpixel((x, y + 1), ramp[max(0, mid - 2)] + (255,))
    return img


def star_core():
    """The star itself behind its glass: a white heart in gold, with four long points and four short."""
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            dx, dy = abs(x - 7.5), abs(y - 7.5)
            far = (dx * dx + dy * dy) ** 0.5
            ray = 6.4 / (1.0 + 2.2 * min(dx, dy)) + 2.4 - far * 0.42
            diag = 3.2 / (1.0 + 1.6 * abs(dx - dy)) - far * 0.3
            k = int(max(0, min(5, max(ray, diag, 1.6 - far * 0.12))))
            img.putpixel((x, y), STAR[k] + (255,))
    return img


def bell_inside():
    img = Image.new("RGBA", (16, 16))
    rng = random.Random(5)
    for y in range(16):
        for x in range(16):
            far = max(abs(x - 7.5), abs(y - 7.5))
            k = 5 - far * 0.62 + rng.random() * 0.6
            img.putpixel((x, y), STAR[int(max(0, min(5, k)))] + (255,))
    return img


def engine_band():
    """Iron with a brass band and a gauge let into it."""
    img = plate(IRON, 11, 2, seams=(4, 11))
    for x in range(16):
        for y, k in ((5, 4), (6, 3), (9, 3), (10, 1)):
            img.putpixel((x, y), BRASS[k] + (255,))
        img.putpixel((x, 7), BRASS[3 if x % 4 else 1] + (255,))
        img.putpixel((x, 8), BRASS[2 if x % 4 else 1] + (255,))
    return img


def box(fr, to, tex, glow=0, faces="nsewud", **own):
    names = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}
    e = {"from": fr, "to": to, "faces": {}}
    if glow:
        e["light_emission"] = glow
    x0, y0, z0 = fr
    x1, y1, z1 = to
    uv = {"n": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "s": [x0, 16 - y1, x1, 16 - y0], "e": [16 - z1, 16 - y1, 16 - z0, 16 - y0], "w": [z0, 16 - y1, z1, 16 - y0],
          "u": [x0, z0, x1, z1], "d": [x0, 16 - z1, x1, 16 - z0]}
    for f in faces:
        t = own.get(f, tex)
        e["faces"][names[f]] = {"texture": "#" + t, "uv": [round(max(0, min(16, v)), 3) for v in uv[f]]}
    return e


def model(name, textures, elements, display=None):
    m = {"parent": "minecraft:block/block", "textures": {k: (v if ":" in v else "jaymoskingdoms:block/" + v) for k, v in textures.items()}, "elements": elements}
    if display:
        m["display"] = display
    write_json(os.path.join(ASSETS, "models", "block", name + ".json"), m)
    write_json(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:block/" + name}})


def loot(name):
    write_json(os.path.join(DATA, "loot_table", "blocks", name + ".json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "jaymoskingdoms:" + name}], "condition": {"type": "minecraft:survives_explosion"}}]})


def turned(name, all_ways):
    ways = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}
    if all_ways:
        ways["up"] = {"x": 270}
        ways["down"] = {"x": 90}
    write_json(os.path.join(ASSETS, "blockstates", name + ".json"),
               {"variants": {f"facing={w}": {"model": "jaymoskingdoms:block/" + name, **turn} for w, turn in ways.items()}})


def engine():
    e = [box([0, 0, 0], [16, 3, 16], "brass", u="iron"), box([0, 13, 0], [16, 16, 16], "brass", d="iron"),
         box([3.5, 3, 3.5], [12.5, 13, 12.5], "core", 15, "nsew")]
    for x in (0.5, 12.5):
        for z in (0.5, 12.5):
            e.append(box([x, 3, z], [x + 3, 13, z + 3], "band", faces="nsew"))
    # hoops across the glass, a feed pipe up each side, and the starter's wheel in front
    e.append(box([3, 7, 2.8], [13, 9, 3.4], "brass", faces="nsud"))
    e.append(box([3, 7, 12.6], [13, 9, 13.2], "brass", faces="nsud"))
    e.append(box([2.8, 7, 3.4], [3.4, 9, 12.6], "brass", faces="ewud"))
    e.append(box([12.6, 7, 3.4], [13.2, 9, 12.6], "brass", faces="ewud"))
    e.append(box([-0.6, 2, 6.5], [0.6, 14, 9.5], "copper", faces="nswud"))
    e.append(box([15.4, 2, 6.5], [16.6, 14, 9.5], "copper", faces="nseud"))
    e.append(box([5, 5, 0.2], [11, 11, 1.4], "iron", n="wheel"))
    model("star_engine", {"particle": "star_brass", "brass": "star_brass", "iron": "star_iron", "copper": "star_copper", "band": "star_band", "core": "star_core", "wheel": "star_wheel"}, e)
    turned("star_engine", False)
    loot("star_engine")


def bell():
    e = [box([4, 4, 10], [12, 12, 16], "iron", s="brass"), box([3, 3, 12], [13, 13, 13.5], "brass"),
         box([4, 4, 9.6], [12, 12, 10], "glow", 15, "n")]
    # the bell, in two flares, open toward its mouth
    for r0, z0, z1 in ((3, 6, 10.4), (1, 1, 6.2)):
        r1, t = 16 - r0, 1.5
        e.append(box([r0, r1 - t, z0], [r1, r1, z1], "copper", d="heat"))
        e.append(box([r0, r0, z0], [r1, r0 + t, z1], "copper", u="heat"))
        e.append(box([r0, r0 + t, z0], [r0 + t, r1 - t, z1], "copper", e="heat"))
        e.append(box([r1 - t, r0 + t, z0], [r1, r1 - t, z1], "copper", w="heat"))
    e.append(box([0.4, 14.6, 0], [15.6, 15.6, 1.4], "brass"))
    e.append(box([0.4, 0.4, 0], [15.6, 1.4, 1.4], "brass"))
    e.append(box([0.4, 1.4, 0], [1.4, 14.6, 1.4], "brass"))
    e.append(box([14.6, 1.4, 0], [15.6, 14.6, 1.4], "brass"))
    model("star_bell", {"particle": "star_copper", "brass": "star_brass", "iron": "star_iron", "copper": "star_copper", "glow": "star_glow", "heat": "star_heat"}, e)
    turned("star_bell", True)
    loot("star_bell")


def gun():
    """Twin barrels on a turning post, a glowing coil round each, and a shield plate with a slit to look through."""
    e = [box([3, 0, 3], [13, 2, 13], "iron", u="brass"), box([5, 2, 5], [11, 5, 11], "band"),
         box([4, 5, 5], [12, 11, 13], "iron", n="wheel"), box([5, 11, 6.5], [11, 12.5, 12], "brass"),
         box([1.5, 4, 3.6], [14.5, 7.4, 4.6], "brass"), box([1.5, 9.8, 3.6], [14.5, 13.5, 4.6], "brass"),
         box([1.5, 7.4, 3.6], [3.4, 9.8, 4.6], "brass"), box([12.6, 7.4, 3.6], [14.5, 9.8, 4.6], "brass")]
    for x in (4.2, 9.2):
        e.append(box([x, 7.3, -7], [x + 2.6, 9.9, 5], "iron"))
        e.append(box([x - 0.4, 6.9, -5], [x + 3, 10.3, -3.6], "copper"))
        e.append(box([x - 0.3, 7, -1.6], [x + 2.9, 10.2, 1.4], "glow", 13))
        e.append(box([x + 0.5, 7.8, -7.2], [x + 2.1, 9.4, -7], "glow", 15, "n"))
        # the grips behind
        e.append(box([x + 0.8, 6, 13], [x + 1.8, 9.5, 14], "copper"))
    model("star_gun", {"particle": "star_iron", "brass": "star_brass", "iron": "star_iron", "copper": "star_copper", "band": "star_band", "glow": "star_glow", "wheel": "star_wheel"}, e)
    turned("star_gun", False)
    loot("star_gun")


def hatch_face(spent):
    """A round door in riveted iron: brass rim, a wheel to turn, and a lamp over it, lit while there is a pod behind."""
    img = plate(IRON, 41, 2)
    for y in range(16):
        for x in range(16):
            far = ((x - 7.5) ** 2 + (y - 8.5) ** 2) ** 0.5
            if 5.6 < far <= 6.8:
                img.putpixel((x, y), BRASS[4 if x + y < 14 else 2] + (255,))
            elif far <= 5.6:
                k = 0 if spent else 3 if far < 5 and x + y < 15 else 2
                img.putpixel((x, y), (IRON if spent else COPPER)[k] + (255,))
                if not spent and (2.4 < far < 3.5 or far < 3.5 and (abs(x - 7.5) < 0.6 or abs(y - 8.5) < 0.6)):
                    img.putpixel((x, y), BRASS[4] + (255,))
    for x in (7, 8):
        img.putpixel((x, 1), ((90, 34, 30) if spent else (122, 224, 160)) + (255,))
    return img


def hatch():
    for name in ("escape_hatch", "escape_hatch_spent"):
        write_json(os.path.join(ASSETS, "models", "block", name + ".json"), {
            "parent": "minecraft:block/orientable",
            "textures": {"front": "jaymoskingdoms:block/" + name, "side": "jaymoskingdoms:block/star_iron", "top": "jaymoskingdoms:block/star_iron"}})
    write_json(os.path.join(ASSETS, "items", "escape_hatch.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:block/escape_hatch"}})
    ways = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270}}
    write_json(os.path.join(ASSETS, "blockstates", "escape_hatch.json"), {"variants": {
        f"facing={w},spent={s}": {"model": "jaymoskingdoms:block/escape_hatch" + ("_spent" if s == "true" else ""), **turn}
        for w, turn in ways.items() for s in ("false", "true")}})
    loot("escape_hatch")


def recipe(name, pattern, key):
    write_json(os.path.join(DATA, "recipe", name + ".json"),
               {"type": "minecraft:crafting_shaped", "category": "misc", "key": key, "pattern": pattern, "result": {"id": "jaymoskingdoms:" + name}})


def recipes():
    # (the star engine itself is only ever found, or bought)
    recipe("star_bell", ["CCC", "IGI", "CCC"], {"C": "minecraft:copper_ingot", "I": "minecraft:iron_ingot", "G": "minecraft:glowstone"})
    recipe("star_gun", ["IGI", "CRC", " I "], {"I": "minecraft:iron_ingot", "G": "minecraft:glowstone", "C": "minecraft:copper_block", "R": "minecraft:redstone_block"})
    recipe("escape_hatch", ["IPI", "CBC", "III"], {"I": "minecraft:iron_ingot", "P": "minecraft:glass_pane", "C": "minecraft:copper_ingot", "B": "minecraft:iron_block"})


def plans():
    """A sheet of the Tinkerer's blue paper, curled at its foot, with a ship on it in white line."""
    paper = [(24, 48, 92), (32, 64, 116), (44, 84, 144), (62, 108, 172)]
    line, faint = (222, 236, 250), (120, 160, 206)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(1, 15):
        for x in range(1, 15):
            k = 2 if (x + y) % 5 else 1
            k = 3 if x == 1 or y == 1 else 0 if x == 14 or y == 14 else k
            img.putpixel((x, y), paper[k] + (255,))
    ship = ["............", "....#.......", "....##......", "..######....", "..#.#.#..##.", ".###########", ".#.......##.", "..#######...", "###.........", "............"]
    for y, row in enumerate(ship):
        for x, c in enumerate(row):
            if c == "#":
                img.putpixel((x + 2, y + 2), line + (255,))
    for x in (3, 5, 7, 9, 11):
        img.putpixel((x, 12), faint + (255,))
    # brass at its corners
    for x, y in ((1, 1), (14, 1), (1, 14), (14, 14)):
        img.putpixel((x, y), BRASS[3] + (255,))
    folder = os.path.join(ASSETS, "textures", "item")
    img.save(os.path.join(folder, "wayfarer_plans.png"))
    write_json(os.path.join(ASSETS, "models", "item", "wayfarer_plans.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/wayfarer_plans"}})
    write_json(os.path.join(ASSETS, "items", "wayfarer_plans.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/wayfarer_plans"}})


def key():
    """A raider captain's key: a tusk for a bow, a dark iron shank and two teeth."""
    bone = [(120, 104, 76), (176, 158, 120), (216, 202, 164), (240, 230, 202)]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rows = ["..bbb...........", ".bccdb..........", "bcb.bdb.........", "bc...cb.........", "bdb.bcb.........", ".bdccb..........", "..bbiib.........", ".....iki........", "......iki.......",
            ".......iki......", "........ikir....", ".........iki....", "........iiiki...", ".........i.iki..", "..........iiii..", "...........i...."]
    tone = {"b": bone[0], "c": bone[2], "d": bone[3], "i": IRON[1], "k": IRON[4], "r": (196, 60, 44)}
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), tone[c] + (255,))
    img.save(os.path.join(ASSETS, "textures", "item", "captains_key.png"))
    write_json(os.path.join(ASSETS, "models", "item", "captains_key.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/captains_key"}})
    write_json(os.path.join(ASSETS, "items", "captains_key.json"), {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/captains_key"}})


def wheel():
    img = plate(IRON, 21, 2, rivets=False)
    for y in range(16):
        for x in range(16):
            far = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if 2.2 < far < 3.4:
                img.putpixel((x, y), BRASS[4 if x + y < 15 else 2] + (255,))
            elif far <= 1.2:
                img.putpixel((x, y), BRASS[5] + (255,))
            elif far <= 2.2 and (abs(x - 7.5) < 0.6 or abs(y - 7.5) < 0.6):
                img.putpixel((x, y), BRASS[3] + (255,))
    return img


def heat():
    """Copper blued and browned by the fire."""
    img = plate(COPPER, 31, 2, rivets=False)
    rng = random.Random(9)
    for y in range(16):
        for x in range(16):
            r, g, b, _ = img.getpixel((x, y))
            t = (x % 16) / 15.0
            tint = (96, 84, 120) if (x + y // 3) % 7 < 3 else (170, 96, 50)
            m = rng.choice((0.35, 0.45, 0.55))
            img.putpixel((x, y), tuple(int(a * (1 - m) + c * m) for a, c in zip((r, g, b), tint)) + (255,))
    return img


def main():
    save(plate(BRASS, 1), "star_brass")
    save(plate(IRON, 2, 2), "star_iron")
    save(plate(COPPER, 3, seams=(7,)), "star_copper")
    save(engine_band(), "star_band")
    save(star_core(), "star_core")
    save(bell_inside(), "star_glow")
    save(heat(), "star_heat")
    save(wheel(), "star_wheel")
    save(hatch_face(False), "escape_hatch")
    save(hatch_face(True), "escape_hatch_spent")
    engine()
    bell()
    gun()
    hatch()
    recipes()
    plans()
    key()


if __name__ == "__main__":
    main()

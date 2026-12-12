"""The old dead of the present day: skins for its zombies and husks, which are villagers who died a very long time ago.

Andy: "Zombies and husks should have villager like skins on the overworld too, as they are meant to be dead villagers
from time past. Like the mca zombies already in the game, except these are explained as being much older and much more
deteriorated." So they read apart from MCA's zombies (the recently dead, in their own clothes, gone green): these are
bone and parchment, no green in them, in villager robes faded at the seams, torn, earth-stained, the hands and shins down to
bone. The villager shows in the robe and belt of its land (plains, taiga, snow, swamp, jungle, savanna; the husks the
desert's and the savanna's), now and then a trade's apron, hat or collar, the heavy brow and the long nose, rotted to
a hole.

The zombies (risen/, by risen()) are drawn by where they rose and how far gone they are (Kingdoms' RisenLooks stores
the place and the land on each zombie where it first stood; client/OldDeadSkins picks a skin from them and its id):
- the place (PLACES): plain (earth and moss), dried (desert, badlands, savanna: leathered skin split along the
  creases, cloth bleached to sand, dust), bloated (swamp, river, beach: swollen grey-violet skin, dark sodden cloth,
  silt and weed), pale (caves, the deep dark, anywhere deep and sunless: chalk-white skin, cloth gone grey, stone dust
  and cobweb), frostbitten (snowy and frozen lands: blue-grey skin, black fingers and nose, rime on every upward face);
- the land's clothes (PLACE_LANDS: only the lands each place can rise in are drawn; the Java falls back to the first);
- the stage of rot (STAGES): 0 still has its face and its nose, 1 is down to bone at the hands and shins, 2 is a
  skull in rags with the ribs showing;
- VARIANTS of each, with their own trade, hat and wear.

- risen/<place>/<land>_<stage>_<variant>.png: the zombies'. husk_<n>.png (HUSKS of them, by make()): the husks'.
- eyes.png, eyes_baby.png, eyes_future.png: what glows in the dark (client/DeadEyes): the sockets of these skins, of
  the game's baby zombie layout, and of Jaymo's Powers' future dead (tools/gen_future_zombies.py: the eyes one row
  lower). Only the eyes are drawn; the rest is clear.

All in kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/old_dead/. Each skin is a 64x64 zombie
texture (the game's humanoid layout: head, hat, body, right arm, right leg; the left limbs mirror the right). Seeded,
so reruns give the same skins. Our own art: nothing is taken from the game's textures or any pack.

Run from the project root: python3 kingdoms/tools/gen_old_dead.py   (needs Pillow)
"""
import os
import random
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "kingdoms", "src", "main", "resources", "assets", "jaymoskingdoms", "textures", "entity", "old_dead")
HUSKS = 16
# Sun-bleached skin, ivory and the deep shade inside a socket.
SKIN = [(192,161,119), (178,148,115), (204,175,127), (183,157,127), (191,158,110), (200,174,145)]
HUSK_SKIN = [(198,145,86), (192,134,79), (212,162,98), (188,141,96)]
BONE = (228, 211, 166)
HOLE = (32, 22, 28)
LEATHER = (88, 48, 33)
BRASS = (213, 155, 74)
WRAP = (225, 198, 144)

# the robes of each land (main, dark, trim), after the game's villager types
TYPES = {
    "plains": ((110, 82, 66), (74, 52, 44), (140, 112, 72)),
    "taiga": ((85, 57, 47), (52, 36, 32), (120, 100, 80)),
    "snow": ((90, 120, 124), (64, 88, 90), (210, 206, 186)),
    "swamp": ((90, 55, 101), (40, 36, 54), (150, 86, 60)),
    "jungle": ((66, 70, 30), (44, 40, 30), (190, 170, 60)),
    "savanna": ((120, 46, 40), (80, 40, 36), (170, 120, 60)),
    "desert": ((155, 84, 40), (98, 47, 34), (180, 80, 50)),
}
ZOMBIE_TYPES = ["plains", "taiga", "plains", "snow", "swamp", "plains", "jungle", "savanna"]
HUSK_TYPES = ["desert", "desert", "desert", "savanna"]
# trades: what shows of each (an apron's colour, a robe over the land's, a hat on the hat layer, a collar)
TRADES = {
    "none": {},
    "farmer": {"hat": (196, 156, 64)},
    "fisherman": {"hat": (130, 84, 60), "apron": (120, 80, 56)},
    "shepherd": {"hat": (110, 64, 60), "collar": (226, 224, 204)},
    "fletcher": {"hat": (86, 62, 40), "feather": (170, 40, 40)},
    "librarian": {"robe": (200, 196, 176), "collar": (150, 40, 40)},
    "cartographer": {"collar": (140, 64, 40), "apron": (110, 60, 40)},
    "cleric": {"robe": (132, 60, 84), "collar": (200, 170, 70)},
    "armorer": {"apron": (40, 38, 38)},
    "weaponsmith": {"apron": (40, 36, 36), "eyepatch": True},
    "toolsmith": {"apron": (52, 40, 36)},
    "butcher": {"apron": (226, 224, 206), "collar": (150, 40, 40)},
    "leatherworker": {"apron": (110, 66, 40)},
    "mason": {"apron": (64, 60, 60)},
    "nitwit": {"robe": (84, 108, 76)},
}
TRADE_ORDER = list(TRADES)


def faces(u, v, w, h, d):
    """The six faces of a box at (u, v): name -> (x, y, width, height)."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h)}


def shade(c, k):
    return tuple(max(0, min(255, int(round(x * k)))) for x in c)


def mix(a, b, t):
    return tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3))


PLACES = ["plain", "dried", "bloated", "pale", "frostbitten"]
# the lands each place is drawn in; keep in step with RisenLooks.Place in the Java (the first is the fallback)
PLACE_LANDS = {
    "plain": ["plains", "taiga", "snow", "swamp", "jungle", "savanna", "desert"],
    "dried": ["desert", "savanna"],
    "bloated": ["plains", "swamp"],
    "pale": ["plains", "taiga", "snow", "swamp", "jungle", "savanna", "desert"],
    "frostbitten": ["snow", "taiga", "plains"],
}
STAGES, VARIANTS = 3, 3

# Two weathering colours per place, one for the head and one caught in cloth.
WEAR = {
    "plain": ((112, 79, 47), (93, 114, 56)),
    "dried": ((105, 54, 33), (210, 163, 92)),
    "bloated": ((106, 72, 110), (86, 112, 58)),
    "pale": ((144, 143, 161), (212, 216, 228)),
    "frostbitten": ((205, 232, 249), (174, 211, 236)),
}
PLACE_SKIN = {
    "plain": SKIN,
    "dried": HUSK_SKIN,
    "bloated": [(166,148,170), (160,144,166), (186,155,170), (155,149,175)],
    "pale": [(220,213,206), (212,210,210), (226,217,198), (202,199,207)],
    "frostbitten": [(149,181,209), (142,172,204), (161,193,214), (133,169,197)],
}
HEMS = [(6, 9), (4, 8), (2, 6)]
# a land's own headwear, when the trade gives none: its colour and how often
LAND_HATS = {"snow": ((226, 222, 210), 0.5), "taiga": ((96, 70, 50), 0.35), "desert": ((210, 186, 140), 0.6),
             "savanna": ((170, 60, 44), 0.3), "jungle": ((70, 96, 40), 0.3), "swamp": ((70, 60, 80), 0.3),
             "plains": ((196, 156, 64), 0.25)}
# the boxes: head, body, arm, leg (u, v, w, h, d)
BOXES = [(0, 0, 8, 8, 8), (16, 16, 8, 12, 4), (40, 16, 4, 12, 4), (0, 16, 4, 12, 4)]


# The face is eight pixels wide. Keep the hollow sockets under DeadEyes.
# S = lit skin, s = shade, b = bone, B = brow, . = socket, : = deep crease.
FACES = [
    ("SSSSSSss", "sSSSSSSs", "sBBBBBBs", "s..Ss..s", "Ss:Ss:Ss", "SSsSsSss", "sS::::ss", "ss:b::ss"),
    ("SSSSSSss", "SSSSsssS", "sBBBBBBs", "s..Ss..s", "Sb:Ss:bs", "sbsbb:bS", "ss:..:ss", "s:b:b::s"),
    ("bbbbbbbs", "sbbbbbbb", "sBB::BBs", "b..bb..b", "b:.bb.:b", "bb:..:bb", "s:b..b:s", ":bb:b:b:"),
]


def risen(place, land, stage, v):
    seed = ((PLACES.index(place) * 131 + list(TYPES).index(land) * 17 + stage * 5 + v) * 7919) ^ 0x515E
    r = random.Random(seed)
    trade = TRADES[r.choice(TRADE_ORDER)]
    return paint(r, seed, place, land, stage, v, trade, False)


def make(index, husk):
    seed = (0x0D1D if husk else 0x01D) + index * 6151
    lands = HUSK_TYPES if husk else ZOMBIE_TYPES
    trade = TRADES[TRADE_ORDER[(index * 7 + (3 if husk else 0)) % len(TRADE_ORDER)]]
    return paint(random.Random(seed), seed, "dried" if husk else "plain", lands[index % len(lands)],
                 1, index % VARIANTS, trade, husk)


def paint(r, seed, place, land, stage, variant, trade, husk):
    img = Image.new("RGBA", (64, 64))
    skin = r.choice(PLACE_SKIN[place])
    robe, dark, trim = TYPES[land]
    robe = mix(trade.get("robe", robe), (142, 120, 94), 0.1)
    if place == "bloated":
        robe = shade(robe, 0.79)
    stain, debris = WEAR[place]
    ribs = stage == 2 or (stage == 1 and r.random() < 0.45)
    hem = [r.randint(*HEMS[stage]) for _ in range(8)]
    hat_colour, chance = LAND_HATS[land]
    hat = trade.get("hat") or (hat_colour if husk or r.random() < chance else None)
    gear = random.Random(seed ^ 0xB317)
    harness = gear.random() < (0.25, 0.39, 0.55)[variant]
    snapped = stage == 2 or (stage == 1 and gear.random() < 0.4)
    sleeve = r.randint(4, 6) if stage == 2 else 9

    def put(x, y, material, step):
        img.putpixel((x, y), shade(material, (0.51, 0.71, 0.86, 1, 1.15)[step]) + (255,))

    def head(f, x, y, level):
        if f in ("top", "bottom"):
            return BONE if stage == 2 else skin, level
        if f == "front":
            mark = FACES[stage][y][x]
            if place == "frostbitten" and (x in (3, 4) and y in (5, 6)):
                return (42, 41, 63), 2
            if variant == 2 and (x, y) in ((0, 1), (1, 1), (1, 2)):
                return BONE, 2 if y == 2 else 3
            if variant == 1 and (x, y) in ((6, 5), (6, 6), (7, 6)):
                return stain, 2
            if variant % 2 and y == 7:
                mark = FACES[stage][y][7-x]
            return {"S": (skin, level), "s": (skin, 1 if y >= 6 else 2),
                    "b": (BONE, level), "B": (LEATHER, 1), ".": (HOLE, 3), ":": (skin, 0)}[mark]
        if stage and (x - 3)**2 + (y - 3)**2 <= (3, 6, 13)[stage]:
            return BONE, level
        if f != "bottom" and y < 2 and 1 <= x <= 3 - y:
            return skin, 1
        if f in ("left", "right"):
            ear = x if f == "right" else 7-x
            if ear in (2, 3) and y in (3, 4):
                return skin, 3 if ear == 2 and y == 3 else 0
            if y == 6 and ear >= 5:
                return BONE if stage else skin, 3
        if y >= 5 and x in (2, 3, 4):
            return skin, 1
        return skin, level

    def torso(f, x, y, level):
        if f == "bottom":
            return dark, 0
        if harness:
            # The strap crosses the shoulder and meets the same hip on the back.
            col = 7-x if f == "back" else x
            if f in ("front", "back", "top") and y < 8:
                edge = col - (0 if f == "top" else y * 6 // 7)
                if 0 <= edge <= 2 and not (snapped and f == "front" and 4 <= y <= 5):
                    if f == "front" and y == 2 and edge < 2:
                        return BRASS, 4-edge
                    return ((156, 95, 52), 3) if edge == 0 else (LEATHER, 2 if edge == 1 else 0)
            if f == "front" and 0 <= x <= 2 and 8 <= y <= 10:
                return LEATHER, (4, 2, 0)[y-8] if x < 2 else 0
            if y == 9:
                return LEATHER, 0
        if y == 7 and not harness:
            return dark, 2
        if y == 8:
            if f == "front" and x in (3, 4) and not (harness and snapped):
                return BRASS, 4 if x == 3 else 2
            return LEATHER, 1
        if f == "front":
            if y == 0 and x in (3, 4):
                return skin, 1
            if ribs and 2 <= y <= 6 and x in (1, 2, 5, 6):
                return (BONE, 3 if x in (2, 5) else 2) if y % 2 == 0 else (HOLE, 3)
            if y >= 2 and 1 <= x <= 6 and "apron" in trade:
                return trade["apron"], 1 if x == 6 else level
            if x in (3, 4) and y < 8:
                return dark, 1 if x == 4 else 3
        if f == "back" and stage == 2 and 3 <= y <= 7 and x in (3, 4):
            return BONE, 1 if y % 2 else 3
        if f in ("front", "back") and y < 2 and "collar" in trade:
            return trade["collar"], level
        if y in (0, 11) and land in ("snow", "taiga"):
            return trim, level
        return robe, level

    def arm(f, x, y, level):
        if y >= 10 or f == "bottom":
            if place == "frostbitten" and stage < 2:
                return (42, 41, 63), level
            return skin if not stage else BONE, 0 if y == 11 and x == 2 else level
        if harness and y in (2, 3):
            return LEATHER, 4 if y == 2 else 1
        if husk and y >= 6:
            return WRAP, 1 if y == 7 + x//2 else level
        if y < sleeve:
            if y == sleeve-1 or (land in ("taiga", "snow") and y == 0):
                return trim, 2 if y else 3
            return robe, level
        if stage == 2:
            return (BONE, level) if x in (0, 3) else (HOLE, 3)
        return trim, level

    def leg(f, x, y, level):
        if f == "bottom":
            return (BONE if stage else dark), 0
        end = hem[faces_order.index(f)*2 + x//2] if f != "top" else 12
        if y < end:
            if y == end-2 and stage != 2:
                return trim, 2
            return (dark if y == end-1 else robe), level
        if y >= 10:
            return (BONE if stage else LEATHER), 1 if x == 3 or y == 11 else 2
        if husk:
            return WRAP, 1 if y == 8-x//2 else level
        if stage and x in (1, 2):
            return BONE, 3 if x == 1 else 2
        return (HOLE if stage == 2 else skin), level

    faces_order = ("right", "front", "left", "back")
    for box, painter in zip(BOXES, (head, torso, arm, leg)):
        for f, (u, v, w, h) in faces(*box).items():
            for y in range(h):
                for x in range(w):
                    level = 3 if f == "front" else 2
                    if y == 0 or (x == 0 and y < h//2):
                        level += 1
                    elif x == w-1 or y == h-1 or (x == 1 and h == 12 and 5 <= y <= 7):
                        level -= 1
                    if f in ("top", "bottom"):
                        level = 4 if f == "top" else 0
                    material, step = painter(f, x, -1 if f == "top" else 12 if f == "bottom" else y, level)
                    if f == "top" and place == "frostbitten" and y < 2 and x < w-1:
                        material, step = stain, 4
                    put(u+x, v+y, material, step)

    if hat:
        for f, (u, v, w, h) in faces(32, 0, 8, 8, 8).items():
            if f == "bottom":
                continue
            for y in range(h if f == "top" else 2):
                for x in range(w):
                    if stage and (x, y) in ((5, 0), (6, 0), (6, 1)) and f in ("left", "back"):
                        continue
                    cloth = trade.get("feather", hat) if f == "left" and x == 2 else hat
                    put(u+x, v+y, cloth, 4 if f == "top" else 3-y-(f != "front"))

    # A fissure, bruise or dust on the temple, clear of the eye overlay.
    for dx, dy in ((0, 0), (0, 1), (1, 2), (1, 3)) if place == "dried" else ((0, 0), (0, 1), (1, 1)):
        put(5+dx, 10+dy, stain, 2+dx)
    for u, v, w, h in ((32, 20, 8, 12), (40, 20, 4, sleeve), (4, 20, 4, min(hem)), (20, 20, 8, 8)):
        for k in range(1 + stage):
            x = u + r.randrange(w-1)
            y = v + r.randrange(h-1)
            if u == 20 and (harness or ribs):
                continue
            colour = debris if not k else stain if k == 1 else HOLE
            shape = r.choice((((0, 0), (1, 0), (1, 1)), ((0, 0), (0, 1)), ((0, 1), (1, 1))))
            if place == "pale":
                shape = ((0, 0), (1, 1))
            for dx, dy in shape:
                put(x+dx, y+dy, colour, 3-dy)
    return img


# ---------------------------------------------------------------- eyes that glow

EYE = (214, 240, 244)
EYE_EDGE = (140, 196, 214)
# (x, y) -> (colour, alpha): our skins' sockets (the head's front at 8, 8: rows 3 and 4), the game's baby zombie
# layout's two-wide eyes (row 4 of its head's front), and Jaymo's Powers' future dead (their eyes a row lower than ours)
EYES = {
    "eyes": {(10, 11): (EYE, 255), (13, 11): (EYE, 255), (9, 11): (EYE_EDGE, 140), (14, 11): (EYE_EDGE, 140),
             (10, 12): (EYE_EDGE, 150), (13, 12): (EYE_EDGE, 150)},
    "eyes_baby": {(10, 12): (EYE, 255), (13, 12): (EYE, 255), (9, 12): (EYE_EDGE, 170), (14, 12): (EYE_EDGE, 170)},
    "eyes_future": {(10, 12): (EYE, 255), (13, 12): (EYE, 255), (10, 11): (EYE_EDGE, 120), (13, 11): (EYE_EDGE, 120)},
}


def eyes(points):
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    for (x, y), (c, a) in points.items():
        img.putpixel((x, y), c + (a,))
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    count = 0
    for place in PLACES:
        os.makedirs(os.path.join(OUT, "risen", place), exist_ok=True)
        for land in PLACE_LANDS[place]:
            for stage in range(STAGES):
                for v in range(VARIANTS):
                    risen(place, land, stage, v).save(os.path.join(OUT, "risen", place, "%s_%d_%d.png" % (land, stage, v)))
                    count += 1
    for i in range(HUSKS):
        make(i, True).save(os.path.join(OUT, "husk_%d.png" % i))
    for name, points in EYES.items():
        path = os.path.join(OUT, name + ".png")
        mask = eyes(points)
        # Preserve the original encoding if the existing glow mask is identical.
        if os.path.exists(path):
            with Image.open(path) as existing:
                if existing.size == mask.size and existing.convert("RGBA").tobytes() == mask.tobytes():
                    continue
        mask.save(path)
    print("wrote %d risen and %d husk skins and the eyes to %s" % (count, HUSKS, os.path.relpath(OUT, ROOT)))


if __name__ == "__main__":
    main()

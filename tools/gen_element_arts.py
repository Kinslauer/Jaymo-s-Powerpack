"""Draws and writes the art and data for the Sorcerer's element arts and the element staves of Jaymo's Kingdoms
(kingdoms/src/main/java/com/jaymoskingdoms/ElementArts.java, WaterArts, EarthArts, AirArts, ElementStaves):

* the eighteen arts' scrolls (16x16 item art tinted from the scroll of sanctuary), their item models and definitions;
* the skill-bar icons and Spell Engine spell files of the eighteen arts and the twelve staff-only spells
  (data/jaymoskingdoms/spell/sorc_<spell>.json, delivered by jaymoskingdoms:sorcerer_spell);
* the 72 staves and wands (nine elements, staff and wand, wooden/iron/steel/netherite): placeholder 16x16 item art, item
  models and definitions, the wooden ones' crafting-grid recipes and the netherite ones' smithing upgrades from steel
  (iron and steel are forged on Jaymo's Tinkering's Smithing Anvil, in code);
* the stone ring's block state and block model (the packed mud's own face, a placeholder);
* the spell ids added to the weapon_forms spell tag, so the skill bar shows them over a staff's own container.

All placeholders until the models pass draws them. Run it from the root:

    python -I tools/gen_element_arts.py
"""
import colorsys
import json
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
NS = "jaymoskingdoms"


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


OUT = rgb("1e1a16")
# each element's three shades (light, mid, dark) and the hue its scroll is tinted
PALETTES = {
    "water": ([rgb("bfe0ff"), rgb("3f76e4"), rgb("23418f")], 0.60),
    "earth": ([rgb("d9b46a"), rgb("9a7a50"), rgb("5e4228")], 0.09),
    "air": ([rgb("ffffff"), rgb("dde8f0"), rgb("9fb4c6")], 0.52),
    "fire": ([rgb("ffe27a"), rgb("ff8a2a"), rgb("b8321a")], 0.06),
    "ice": ([rgb("e8faff"), rgb("8fd6f2"), rgb("4a8fb8")], 0.54),
    "lightning": ([rgb("fff7b0"), rgb("f2d84a"), rgb("8a6fd0")], 0.14),
    "restoration": ([rgb("fff4c8"), rgb("f2c94a"), rgb("a8862a")], 0.12),
    "death": ([rgb("c8d4b0"), rgb("6a7a5a"), rgb("2a3022")], 0.25),
    "blood": ([rgb("f07070"), rgb("b01820"), rgb("5a0a10")], 0.99),
}

# the eighteen arts: id -> (element, wait in ticks, the icon's shape); in ElementArts.ARTS' order
ARTS = {
    "spring_burst": ("water", 20 * 12, "burst"),
    "water_orbs": ("water", 20 * 5, "orbs"),
    "water_whip": ("water", 20 * 6, "whip"),
    "bubble_spray": ("water", 20 * 14, "spray"),
    "bubble_ward": ("water", 20 * 25, "ward"),
    "pressure_jet": ("water", 20 * 16, "jet"),
    "rain_cloud": ("water", 20 * 35, "cloud"),
    "tidal_wave": ("water", 20 * 30, "wave"),
    "stone_skin": ("earth", 20 * 40, "ward"),
    "shatter_stone": ("earth", 20 * 8, "orbs"),
    "stone_spike": ("earth", 20 * 10, "spike"),
    "stone_ring": ("earth", 20 * 35, "ring"),
    "earthquake": ("earth", 20 * 40, "quake"),
    "earth_golem": ("earth", 20 * 75, "golem"),
    "updraft": ("air", 20 * 6, "lift"),
    "air_blades": ("air", 20 * 7, "blades"),
    "twister": ("air", 20 * 20, "swirl"),
    "cyclone": ("air", 20 * 40, "funnel"),
}

# the staff-only spells (ElementStaves.STAFF_SPELLS): id -> (element, wait in ticks, shape)
STAFF_SPELLS = {}
for _el, _word in (("fire", "ember"), ("ice", "frost"), ("lightning", "storm"), ("death", "grave"), ("blood", "blood")):
    STAFF_SPELLS[_word + "_burst"] = (_el, 20 * 14, "burst")
    STAFF_SPELLS[_word + "_bolt"] = (_el, 30, "jet")
STAFF_SPELLS["dawn_circle"] = ("restoration", 20 * 45, "ring")
STAFF_SPELLS["dawnlight"] = ("restoration", 20 * 6, "burst")
# rpg-classes-8: those staves now hold two of their element's own arts (tools/gen_seven_arts.py), so none of these are made
STAFF_SPELLS = {}

ELEMENTS = ["water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood"]
TIERS = ["wooden", "iron", "steel", "netherite"]
# a shaft's three shades for each make
SHAFTS = {
    "wooden": [rgb("b08a56"), rgb("8a6a3c"), rgb("5e4426")],
    "iron": [rgb("e6e6e6"), rgb("b4b4b4"), rgb("6e6e6e")],
    "steel": [rgb("c8d2dc"), rgb("8c98a6"), rgb("4e5864")],
    "netherite": [rgb("6a5e60"), rgb("4a4042"), rgb("2a2426")],
}
# the element's token in a wooden staff's or wand's recipe
TOKENS = {
    "water": "minecraft:prismarine_shard",
    "fire": "minecraft:blaze_powder",
    "earth": "minecraft:clay_ball",
    "air": "minecraft:feather",
    "lightning": "minecraft:copper_ingot",
    "ice": "minecraft:packed_ice",
    "restoration": "minecraft:glistering_melon_slice",
    "death": "minecraft:bone",
    "blood": "jaymoskingdoms:bat_wing",
}
SPELL_ENGINE = [{"condition": "fabric:all_mods_loaded", "values": ["spell_engine"]}]


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        f.write(text)


def dump(path, obj):
    write(path, json.dumps(obj, indent=2) + "\n")


def outline(img):
    px = img.load()
    solid = {(x, y) for x in range(16) for y in range(16) if px[x, y][3]}
    for (x, y) in solid:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < 16 and 0 <= ny < 16 and (nx, ny) not in solid:
                px[nx, ny] = OUT


def put(px, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        px[x, y] = c


def disc(px, cx, cy, r, c, edge=None):
    for x in range(16):
        for y in range(16):
            d = (x - cx) ** 2 + (y - cy) ** 2
            if d <= r * r:
                px[x, y] = edge if edge and d > (r - 1) * (r - 1) else c


# ---- the icons' shapes: each draws in an element's palette ---------------------------------------------------------------

def s_burst(px, p):
    disc(px, 7.5, 7.5, 3, p[0], p[1])
    for i in range(4):
        for d in range(5, 8):
            put(px, 7 + (d if i == 0 else -d if i == 1 else 0), 7 + (d if i == 2 else -d if i == 3 else 0), p[1 + d % 2])
    for d in range(4, 6):
        for sx, sy in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
            put(px, 7 + sx * d, 7 + sy * d, p[2])


def s_orbs(px, p):
    for cx, cy in ((4, 4), (11, 5), (7, 11)):
        disc(px, cx, cy, 2.4, p[0], p[1])
        put(px, cx - 1, cy - 1, rgb("ffffff"))


def s_whip(px, p):
    pts = [(2, 13), (3, 11), (4, 9), (6, 8), (8, 8), (10, 7), (11, 5), (12, 3), (13, 2)]
    for i, (x, y) in enumerate(pts):
        put(px, x, y, p[i % 2])
        put(px, x + 1, y, p[2])


def s_spray(px, p):
    for i, (x, y) in enumerate(((3, 12), (5, 10), (7, 8), (9, 6), (11, 4), (13, 3), (12, 7), (10, 10), (13, 9), (8, 3))):
        disc(px, x, y, 1.2 if i % 3 else 1.6, p[0], p[1])


def s_ward(px, p):
    for x in range(16):
        for y in range(16):
            d = (x - 7.5) ** 2 + (y - 7.5) ** 2
            if 30 <= d <= 49:
                px[x, y] = p[1] if (x + y) % 3 else p[0]
    disc(px, 7.5, 7.5, 2, p[2])


def s_jet(px, p):
    for i in range(2, 14):
        put(px, i, 15 - i, p[0])
        put(px, i + 1, 15 - i, p[1])
        put(px, i, 14 - i, p[2] if i % 2 else p[1])
    disc(px, 12.5, 2.5, 1.5, p[0])


def s_cloud(px, p):
    disc(px, 5, 6, 3, p[0], p[1])
    disc(px, 10, 5, 3.4, p[0], p[1])
    for x in range(3, 13):
        put(px, x, 8, p[1])
    for x, y in ((4, 11), (7, 12), (10, 11), (5, 14), (9, 14), (12, 13)):
        put(px, x, y, p[2])


def s_wave(px, p):
    for x in range(1, 15):
        h = 12 - int(6 * (x / 14.0) ** 1.6)
        for y in range(h, 15):
            put(px, x, y, p[0] if y == h else (p[1] if y < 12 else p[2]))
    for x in range(10, 15):
        put(px, x, 4, p[0])


def s_spike(px, p):
    for row, (x0, x1) in enumerate(((7, 8), (7, 8), (6, 9), (6, 9), (5, 10), (5, 10), (4, 11), (4, 11), (3, 12), (3, 12), (2, 13))):
        for x in range(x0, x1 + 1):
            put(px, x, 3 + row, p[0] if x == x0 else p[1] if row < 7 else p[2])


def s_ring(px, p):
    for i in range(8):
        import math
        a = i / 8.0 * 2 * math.pi
        x, y = int(round(7.5 + 5 * math.cos(a))), int(round(7.5 + 5 * math.sin(a)))
        for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1)):
            put(px, x + dx - 1, y + dy - 1, p[1] if dy else p[0])


def s_quake(px, p):
    for x in range(16):
        for y in range(11, 16):
            put(px, x, y, p[1] if (x + y) % 2 else p[2])
    for x, y in ((7, 10), (8, 9), (7, 8), (8, 7), (9, 6), (5, 9), (11, 9), (4, 8), (12, 7)):
        put(px, x, y, p[0])
    for x, y in ((6, 12), (7, 13), (9, 12), (10, 14)):
        put(px, x, y, OUT)


def s_golem(px, p):
    for x in range(5, 11):
        for y in range(2, 6):
            put(px, x, y, p[1])
    put(px, 6, 3, rgb("ffd070"))
    put(px, 9, 3, rgb("ffd070"))
    for x in range(3, 13):
        for y in range(6, 11):
            put(px, x, y, p[0] if y == 6 else p[1])
    for x in (4, 5, 10, 11):
        for y in range(11, 15):
            put(px, x, y, p[2])


def s_lift(px, p):
    for x0 in (4, 8, 12):
        for y in range(4, 14):
            put(px, x0 + (1 if y % 4 < 2 else 0) - 1, y, p[(y // 2) % 3])
        put(px, x0 - 2, 5, p[0])
        put(px, x0, 5, p[0])
        put(px, x0 - 1, 3, p[0])


def s_blades(px, p):
    for k, y0 in enumerate((3, 7, 11)):
        for i in range(10):
            put(px, 2 + i + k, y0 + (0 if i < 7 else i - 6), p[0] if i % 2 else p[1])
        put(px, 2 + k, y0 + 1, p[2])


def s_swirl(px, p):
    import math
    for i in range(46):
        a = i * 0.45
        r = 1 + i * 0.13
        put(px, int(round(7.5 + r * math.cos(a))), int(round(7.5 + r * math.sin(a))), p[i % 3])


def s_funnel(px, p):
    for y in range(2, 15):
        half = max(1, int((15 - y) * 0.5))
        x0 = 7 + (1 if y % 3 == 0 else 0)
        for x in (x0 - half, x0 + half):
            put(px, x, y, p[0] if y % 2 else p[1])
        if y % 3 == 1:
            for x in range(x0 - half + 1, x0 + half):
                put(px, x, y, p[2])


SHAPES = {"burst": s_burst, "orbs": s_orbs, "whip": s_whip, "spray": s_spray, "ward": s_ward, "jet": s_jet, "cloud": s_cloud,
          "wave": s_wave, "spike": s_spike, "ring": s_ring, "quake": s_quake, "golem": s_golem, "lift": s_lift, "blades": s_blades,
          "swirl": s_swirl, "funnel": s_funnel}


def icon(shape, element):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    SHAPES[shape](img.load(), PALETTES[element][0])
    outline(img)
    return img


def tint(img, hue, sat=1.0, val=1.0):
    """Recolours an image's opaque pixels to a hue, keeping their light and shade."""
    out = img.copy()
    px = out.load()
    for x in range(out.width):
        for y in range(out.height):
            r, g, b, a = px[x, y]
            if not a:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            nr, ng, nb = colorsys.hsv_to_rgb(hue, min(1.0, max(s, 0.35) * sat), min(1.0, v * val))
            px[x, y] = (int(nr * 255), int(ng * 255), int(nb * 255), a)
    return out


# ---- what goes out ---------------------------------------------------------------------------------------------------

def item_model(name, parent="minecraft:item/generated"):
    dump(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": parent, "textures": {"layer0": NS + ":item/" + name}})
    dump(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": NS + ":item/" + name}})


def scrolls():
    base = Image.open(os.path.join(ASSETS, "textures", "item", "scroll_of_sanctuary.png")).convert("RGBA")
    for art, (element, _, _) in ARTS.items():
        hue = PALETTES[element][1]
        tint(base, hue, 0.35 if element == "air" else 0.9, 1.0).save(os.path.join(ASSETS, "textures", "item", "scroll_of_%s.png" % art))
        item_model("scroll_of_" + art)


def spells():
    for spell, (element, wait, shape) in list(ARTS.items()) + list(STAFF_SPELLS.items()):
        icon(shape, element).save(os.path.join(ASSETS, "textures", "spell", "sorc_%s.png" % spell))
        dump(os.path.join(DATA, "spell", "sorc_%s.json" % spell), {
            "school": "spell_power:physical_melee",
            "range": 0.0,
            "tier": 1,
            "group": "sorcerer",
            "type": "ACTIVE",
            "active": {"cast": {"duration": 0.0}},
            "target": {"type": "NONE"},
            "deliver": {"type": "CUSTOM", "custom": {"handler": NS + ":sorcerer_spell"}},
            "cost": {"exhaust": 0.0, "cooldown": {"duration": round(wait / 20.0, 2)}},
        })


def staff_art(tier, element, staff):
    """A shaft of the make's colour, corner to corner, with the element's stone at its head (a wand: shorter, a smaller stone)."""
    shaft, stone = SHAFTS[tier], PALETTES[element][0]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    start = 1 if staff else 5
    for i in range(start, 12):
        x, y = i, 15 - i
        put(px, x, y, shaft[1])
        put(px, x - 1, y, shaft[2])
        if i % 3 == 0:
            put(px, x, y - 1, shaft[0])
    if staff:
        # a fork holding the stone
        for x, y in ((10, 2), (13, 5), (11, 1), (14, 4)):
            put(px, x, y, shaft[0])
        disc(px, 12.5, 3.5, 2.0, stone[1], stone[2])
        put(px, 12, 3, stone[0])
    else:
        disc(px, 12.5, 3.5, 1.6, stone[1], stone[2])
        put(px, 12, 3, stone[0])
        put(px, 6, 9, shaft[0])
    outline(img)
    return img


def staves():
    for element in ELEMENTS:
        for staff in (True, False):
            kind = "staff" if staff else "wand"
            for tier in TIERS:
                name = "%s_%s_%s" % (tier, element, kind)
                staff_art(tier, element, staff).save(os.path.join(ASSETS, "textures", "item", name + ".png"))
                item_model(name, "minecraft:item/handheld")
            wooden = "wooden_%s_%s" % (element, kind)
            if staff:
                recipe = {"fabric:load_conditions": SPELL_ENGINE, "type": "minecraft:crafting_shaped", "category": "equipment",
                          "pattern": ["AEA", " S ", " S "],
                          "key": {"A": "minecraft:amethyst_shard", "E": TOKENS[element], "S": "minecraft:stick"},
                          "result": {"id": NS + ":" + wooden, "count": 1}}
            else:
                recipe = {"fabric:load_conditions": SPELL_ENGINE, "type": "minecraft:crafting_shaped", "category": "equipment",
                          "pattern": [" AE", " SA", "S  "],
                          "key": {"A": "minecraft:amethyst_shard", "E": TOKENS[element], "S": "minecraft:stick"},
                          "result": {"id": NS + ":" + wooden, "count": 1}}
            dump(os.path.join(DATA, "recipe", wooden + ".json"), recipe)
            netherite = "netherite_%s_%s" % (element, kind)
            dump(os.path.join(DATA, "recipe", netherite + "_smithing.json"), {
                "fabric:load_conditions": SPELL_ENGINE,
                "type": "minecraft:smithing_transform",
                "template": "minecraft:netherite_upgrade_smithing_template",
                "base": NS + ":steel_%s_%s" % (element, kind),
                "addition": "#minecraft:netherite_tool_materials",
                "result": {"id": NS + ":" + netherite},
            })


def ring_block():
    dump(os.path.join(ASSETS, "blockstates", "stone_ring.json"), {"variants": {"": {"model": NS + ":block/stone_ring"}}})
    dump(os.path.join(ASSETS, "models", "block", "stone_ring.json"),
         {"parent": "minecraft:block/cube_all", "textures": {"all": "minecraft:block/packed_mud"}})


def weapon_forms():
    path = os.path.join(DATA, "tags", "spell", "weapon_forms.json")
    with open(path) as f:
        tag = json.load(f)
    for spell in list(ARTS) + list(STAFF_SPELLS):
        sid = NS + ":sorc_" + spell
        if sid not in tag["values"]:
            tag["values"].append(sid)
    dump(path, tag)


def main():
    scrolls()
    spells()
    staves()
    ring_block()
    weapon_forms()


if __name__ == "__main__":
    main()

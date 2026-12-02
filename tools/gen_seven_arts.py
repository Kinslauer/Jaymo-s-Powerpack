"""Draws and writes the art and data for the Sorcerer's arts of the seven other elements and the element robes of Jaymo's
Kingdoms (RPG classes patch 8: kingdoms/src/main/java/com/jaymoskingdoms/SevenArts.java, FireArts ... WildArts,
SorcererRobes):

* the twenty-eight arts' scrolls (16x16, tinted from the scroll of sanctuary as tools/gen_element_arts.py tints the first
  eighteen), their item models and definitions;
* their skill-bar icons and Spell Engine spell files (data/jaymoskingdoms/spell/sorc_<spell>.json, delivered by
  jaymoskingdoms:sorcerer_spell), and their ids in the weapon_forms spell tag (so the skill bar shows them over an element staff's
  own container);
* the twelve burst and bolt spells the fire, ice, lightning, death, blood and restoration staves held until now taken out (their
  spell files, icons and weapon_forms ids): those staves hold two of these arts instead (SevenArts.STAVES);
* the element robes: nine sets of four (hood, robe, trousers, shoes), their 16x16 item art (the wanderer's robe's grids from
  tools/gen_force_art.py in each element's colours), worn layers (64x32), equipment assets, item models and definitions,
  crafting-grid recipes (wool and the element's token, as the wooden staves take), and their tags (light armour, the armour
  slots, the Sorcerer's class).

All placeholders until the models pass draws them. Run it from the root:

    python -I tools/gen_seven_arts.py
"""
import json
import os
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_element_arts as base  # noqa: E402
import gen_force_art as garb  # noqa: E402

ASSETS, DATA, NS = base.ASSETS, base.DATA, base.NS
rgb = base.rgb

PALETTES = dict(base.PALETTES)
PALETTES["wild"] = ([rgb("f4d4ff"), rgb("c77dff"), rgb("6a2a9a")], 0.80)

# the twenty-eight: id -> (element, wait in ticks, the icon's shape); in SevenArts.ARTS' order
WAVE, BEAM, FIELD, SUMMON = 20 * 12, 20 * 14, 20 * 30, 20 * 75
ARTS = {}
for _el, _four in (
        ("fire", (("fire_wave", "wave"), ("flame_breath", "spray"), ("ember_field", "field"), ("fire_spirit", "spirit"))),
        ("ice", (("frost_wave", "wave"), ("rime_breath", "spray"), ("ice_field", "field"), ("frost_wraith", "spirit"))),
        ("lightning", (("thunder_roll", "wave"), ("arc_beam", "jet"), ("chain_storm", "cloud"), ("storm_hawk", "spirit"))),
        ("restoration", (("dawn_wave", "wave"), ("dawn_ray", "jet"), ("mending_rain", "cloud"), ("dawn_wisp", "spirit"))),
        ("death", (("dread_wave", "wave"), ("soul_siphon", "jet"), ("grave_field", "field"), ("grave_shade", "spirit"))),
        ("blood", (("blood_tide", "wave"), ("blood_draw", "jet"), ("blood_mire", "field"), ("blood_fiend", "spirit"))),
        ("wild", (("wild_wave", "wave"), ("wild_surge", "spray"), ("wild_bloom", "field"), ("wild_sprite", "spirit")))):
    for (_id, _shape), _wait in zip(_four, (WAVE, BEAM, FIELD, SUMMON)):
        ARTS[_id] = (_el, _wait, _shape)

# the staff-only burst and bolt spells these replace
GONE = [w + k for w in ("ember", "frost", "storm", "grave", "blood") for k in ("_burst", "_bolt")] + ["dawn_circle", "dawnlight"]

# ---- two more icon shapes --------------------------------------------------------------------------------------------------


def s_field(px, p):
    """A flat circle on the ground with motes rising from it."""
    for x in range(16):
        for y in range(16):
            d = ((x - 7.5) / 7.0) ** 2 + ((y - 11.0) / 3.0) ** 2
            if d <= 1.0:
                px[x, y] = p[1] if d > 0.55 else p[2]
    for x, y in ((4, 6), (7, 3), (10, 5), (12, 8), (3, 9), (8, 7)):
        base.put(px, x, y, p[0])


def s_spirit(px, p):
    """A small winged figure: a head, a body that tapers away, two wings."""
    base.disc(px, 7.5, 4.5, 2.2, p[0], p[1])
    for y in range(7, 13):
        half = max(0, 3 - (y - 7) // 2)
        for x in range(8 - half, 8 + half):
            base.put(px, x, y, p[1])
    for i in range(4):
        base.put(px, 4 - i, 7 - i // 2, p[2])
        base.put(px, 4 - i, 8 - i // 2, p[1])
        base.put(px, 11 + i, 7 - i // 2, p[2])
        base.put(px, 11 + i, 8 - i // 2, p[1])
    base.put(px, 7, 4, p[2])
    base.put(px, 8, 4, p[2])


SHAPES = dict(base.SHAPES)
SHAPES["field"] = s_field
SHAPES["spirit"] = s_spirit


def icon(shape, element):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    SHAPES[shape](img.load(), PALETTES[element][0])
    base.outline(img)
    return img


# ---- the arts ----------------------------------------------------------------------------------------------------------------

def scrolls():
    sanctuary = Image.open(os.path.join(ASSETS, "textures", "item", "scroll_of_sanctuary.png")).convert("RGBA")
    for art, (element, _, _) in ARTS.items():
        base.tint(sanctuary, PALETTES[element][1], 0.9, 0.75 if element == "death" else 1.0).save(
            os.path.join(ASSETS, "textures", "item", "scroll_of_%s.png" % art))
        base.item_model("scroll_of_" + art)


def spells():
    for spell, (element, wait, shape) in ARTS.items():
        icon(shape, element).save(os.path.join(ASSETS, "textures", "spell", "sorc_%s.png" % spell))
        base.dump(os.path.join(DATA, "spell", "sorc_%s.json" % spell), {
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
    for spell in GONE:
        for path in (os.path.join(ASSETS, "textures", "spell", "sorc_%s.png" % spell), os.path.join(DATA, "spell", "sorc_%s.json" % spell)):
            if os.path.exists(path):
                os.remove(path)


def weapon_forms():
    path = os.path.join(DATA, "tags", "spell", "weapon_forms.json")
    with open(path) as f:
        tag = json.load(f)
    gone = {NS + ":sorc_" + s for s in GONE}
    tag["values"] = [v for v in tag["values"] if v not in gone]
    for spell in ARTS:
        sid = NS + ":sorc_" + spell
        if sid not in tag["values"]:
            tag["values"].append(sid)
    base.dump(path, tag)


# ---- the robes ---------------------------------------------------------------------------------------------------------------

PIECES = ["hood", "robe", "trousers", "shoes"]
# each element's cloth: a rim, a fill, a light, a trim and its light (the grids' a b c f g)
CLOTH = {
    "water": ("1f3a7a", "3f76e4", "8fbcff", "c8d8e8", "ffffff"),
    "earth": ("4a3220", "7a5a34", "a8875a", "3a5a28", "5e8a3a"),
    "air": ("8a9aa8", "d4dee6", "ffffff", "6a8aa8", "a8c8e0"),
    "fire": ("6a1a0e", "b8321a", "ff8a2a", "e0a020", "ffe27a"),
    "ice": ("3a6a8a", "8fd6f2", "e8faff", "e8f4ff", "ffffff"),
    "lightning": ("2e2a5a", "4a44a0", "8a80e0", "d8b020", "fff7b0"),
    "restoration": ("8a6a20", "f0e6c8", "fffaf0", "c8a030", "f2c94a"),
    "death": ("1a1a1e", "2e2a36", "4a4458", "5a3a7a", "8a5ab0"),
    "blood": ("3a060a", "6a0a12", "a01820", "1a1a1a", "3a2a2a"),
}
TOKENS = base.TOKENS


def palette(element):
    a, b, c, f, g = CLOTH[element]
    return "a#%s b#%s c#%s f#%s g#%s" % (a, b, c, f, g)


def layers(element):
    """The worn layers: a full cowl, a long robe with a trim band and long sleeves; the trousers and a sash at the waist."""
    a, b, c, f, g = CLOTH[element]
    colours = {"rim": "#" + a, "fill": "#" + b, "band": "#" + f, "stripes": False}
    worn = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in garb.HEAD_FACES:
        garb.face(worn, r, colours, band_rows=(1,) if r[1] == 8 else ())
    # the cowl's opening: the face shows through
    for x in range(9, 15):
        for y in range(11, 16):
            worn.putpixel((x, y), (0, 0, 0, 0))
    for r in garb.BODY_FACES + garb.ARM_FACES:
        garb.face(worn, r, colours, band_rows=(7, 8) if r[3] == 12 and r in garb.BODY_FACES else (10,) if r[3] == 12 else ())
    for r in garb.LEG_FACES:
        garb.face(worn, r, colours, rows=range(9, 12) if r[3] == 12 else None, band_rows=(9,))
    legs = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for r in garb.LEG_FACES:
        garb.face(legs, r, colours)
    for r in garb.BODY_FACES:
        garb.face(legs, r, colours, rows=range(8, 12) if r[3] == 12 else range(0), band_rows=(8,))
    for sub, img in (("humanoid", worn), ("humanoid_leggings", legs)):
        path = os.path.join(ASSETS, "textures", "entity", "equipment", sub, element + "_weave.png")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        img.save(path)


def add_tag(path, ids):
    with open(path) as f:
        tag = json.load(f)
    for i in ids:
        if i not in tag["values"]:
            tag["values"].append(i)
    base.dump(path, tag)


def robes():
    grids = [garb.COWL, garb.ROBE, garb.LEGS, garb.FEET]
    # the shapes in the grid: hood and shoes keep apart by where the token sits
    patterns = {
        "hood": ["WTW", "W W"],
        "robe": ["W W", "WTW", "WWW"],
        "trousers": ["WTW", "W W", "W W"],
        "shoes": ["W W", "WTW"],
    }
    slots = {"hood": "head_armor", "robe": "chest_armor", "trousers": "leg_armor", "shoes": "foot_armor"}
    all_ids = []
    for element in base.ELEMENTS:
        for piece, rows in zip(PIECES, grids):
            name = "%s_weave_%s" % (element, piece)
            garb.grid(palette(element), rows, os.path.join(ASSETS, "textures", "item", name + ".png"))
            base.item_model(name)
            base.dump(os.path.join(DATA, "recipe", name + ".json"), {
                "type": "minecraft:crafting_shaped",
                "category": "equipment",
                "key": {"W": "#minecraft:wool", "T": TOKENS[element]},
                "pattern": patterns[piece],
                "result": {"id": NS + ":" + name},
            })
            all_ids.append(NS + ":" + name)
            add_tag(os.path.join(RES_DATA_MC, "tags", "item", slots[piece] + ".json"), [NS + ":" + name])
        layers(element)
        base.dump(os.path.join(ASSETS, "equipment", element + "_weave.json"), {"layers": {
            "humanoid": [{"texture": NS + ":" + element + "_weave"}],
            "humanoid_leggings": [{"texture": NS + ":" + element + "_weave"}]}})
    add_tag(os.path.join(DATA, "tags", "item", "light_armor.json"), all_ids)
    add_tag(os.path.join(DATA, "tags", "item", "class", "sorcerer.json"), all_ids)


RES_DATA_MC = os.path.join(base.RES, "data", "minecraft")


def class_tags():
    """The scrolls in the Mage's class tag; the Cleric's and the Druid's in theirs (SevenArts.register's ClassCasters.allow)."""
    tags = os.path.join(DATA, "tags", "item", "class")
    add_tag(os.path.join(tags, "mage.json"), [NS + ":scroll_of_" + a for a in ARTS])
    add_tag(os.path.join(tags, "cleric.json"), [NS + ":scroll_of_mending_rain", NS + ":scroll_of_dawn_ray"])
    add_tag(os.path.join(tags, "druid.json"), [NS + ":scroll_of_wild_bloom"])


def main():
    scrolls()
    spells()
    weapon_forms()
    robes()
    class_tags()
    print("drew the seven elements' arts and the element robes")


if __name__ == "__main__":
    main()

"""Writes the data for the Sorcerer's element arts and the element staves of Jaymo's Kingdoms
(kingdoms/src/main/java/com/jaymoskingdoms/ElementArts.java, WaterArts, EarthArts, AirArts, ElementStaves):

* the eighteen arts' scrolls: their item models and definitions;
* the arts' Spell Engine spell files (data/jaymoskingdoms/spell/sorc_<spell>.json, delivered by jaymoskingdoms:sorcerer_spell);
* the 72 staves and wands (nine elements, staff and wand, wooden/iron/steel/netherite): the wooden ones' crafting-grid recipes and
  the netherite ones' smithing upgrades from steel (iron and steel are forged on Jaymo's Tinkering's Smithing Anvil, in code);
* the stone ring's block state and block model;
* the spell ids added to the weapon_forms spell tag, so the skill bar shows them over a staff's own container.

The art is drawn apart from it: tools/rpg_art/spells.py (icons and scrolls), staves.py and golem.py (the ring's block). Run it from
the root:

    python -I tools/gen_element_arts.py
"""
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data", "jaymoskingdoms")
NS = "jaymoskingdoms"


# the eighteen arts: id -> (element, wait in ticks); in ElementArts.ARTS' order
ARTS = {
    "spring_burst": ("water", 20 * 12),
    "water_orbs": ("water", 20 * 5),
    "water_whip": ("water", 20 * 6),
    "bubble_spray": ("water", 20 * 14),
    "bubble_ward": ("water", 20 * 25),
    "pressure_jet": ("water", 20 * 16),
    "rain_cloud": ("water", 20 * 35),
    "tidal_wave": ("water", 20 * 30),
    "stone_skin": ("earth", 20 * 40),
    "shatter_stone": ("earth", 20 * 8),
    "stone_spike": ("earth", 20 * 10),
    "stone_ring": ("earth", 20 * 35),
    "earthquake": ("earth", 20 * 40),
    "earth_golem": ("earth", 20 * 75),
    "updraft": ("air", 20 * 6),
    "air_blades": ("air", 20 * 7),
    "twister": ("air", 20 * 20),
    "cyclone": ("air", 20 * 40),
}

# the staff-only spells: none (rpg-classes-8: every element staff and wand holds one of its element's arts, tools/gen_seven_arts.py)
STAFF_SPELLS = {}

ELEMENTS = ["water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood"]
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


# ---- what goes out ---------------------------------------------------------------------------------------------------

def item_model(name, parent="minecraft:item/generated"):
    dump(os.path.join(ASSETS, "models", "item", name + ".json"), {"parent": parent, "textures": {"layer0": NS + ":item/" + name}})
    dump(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": NS + ":item/" + name}})


def scrolls():
    for art in ARTS:
        item_model("scroll_of_" + art)


def spells():
    for spell, (_, wait) in list(ARTS.items()) + list(STAFF_SPELLS.items()):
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


def staves():
    for element in ELEMENTS:
        for staff in (True, False):
            kind = "staff" if staff else "wand"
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
         {"parent": "minecraft:block/cube_all", "textures": {"all": NS + ":block/stone_ring"}})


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

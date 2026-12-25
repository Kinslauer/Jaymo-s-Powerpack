"""Writes the data for the Sorcerer's arts of the seven other elements and the element robes of Jaymo's Kingdoms (RPG classes
patch 8: kingdoms/src/main/java/com/jaymoskingdoms/SevenArts.java, FireArts ... WildArts, SorcererRobes):

* the twenty-eight arts' scrolls: their item models and definitions;
* the arts' Spell Engine spell files (data/jaymoskingdoms/spell/sorc_<spell>.json, delivered by jaymoskingdoms:sorcerer_spell),
  and their ids in the weapon_forms spell tag (so the skill bar shows them over an element staff's own container);
* the twelve burst and bolt spells the fire, ice, lightning, death, blood and restoration staves held until now taken out (their
  spell files, icons and weapon_forms ids): those staves hold two of these arts instead (SevenArts.STAVES);
* the element robes' data: nine sets of four (hood, robe, trousers, shoes), their equipment assets, item models and definitions,
  crafting-grid recipes (wool and the element's token, as the wooden staves take), and their tags (light armour, the armour
  slots, the Sorcerer's class). Their pictures, worn layers and raised pieces are tools/rpg_art/robes.py's.

The arts' icons and scrolls are drawn by tools/rpg_art/spells.py. Run it from the root:

    python -I tools/gen_seven_arts.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_element_arts as base  # noqa: E402

ASSETS, DATA, NS = base.ASSETS, base.DATA, base.NS

# the twenty-eight: id -> (element, wait in ticks); in SevenArts.ARTS' order
WAVE, BEAM, FIELD, SUMMON = 20 * 12, 20 * 14, 20 * 30, 20 * 75
ARTS = {}
for _el, _four in (
        ("fire", ("fire_wave", "flame_breath", "ember_field", "fire_spirit")),
        ("ice", ("frost_wave", "rime_breath", "ice_field", "frost_wraith")),
        ("lightning", ("thunder_roll", "arc_beam", "chain_storm", "storm_hawk")),
        ("restoration", ("dawn_wave", "dawn_ray", "mending_rain", "dawn_wisp")),
        ("death", ("dread_wave", "soul_siphon", "grave_field", "grave_shade")),
        ("blood", ("blood_tide", "blood_draw", "blood_mire", "blood_fiend")),
        ("wild", ("wild_wave", "wild_surge", "wild_bloom", "wild_sprite"))):
    for _id, _wait in zip(_four, (WAVE, BEAM, FIELD, SUMMON)):
        ARTS[_id] = (_el, _wait)

# the staff-only burst and bolt spells these replace
GONE = [w + k for w in ("ember", "frost", "storm", "grave", "blood") for k in ("_burst", "_bolt")] + ["dawn_circle", "dawnlight"]

# ---- the arts ----------------------------------------------------------------------------------------------------------------

def scrolls():
    for art in ARTS:
        base.item_model("scroll_of_" + art)


def spells():
    for spell, (_, wait) in ARTS.items():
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
TOKENS = base.TOKENS


def add_tag(path, ids):
    with open(path) as f:
        tag = json.load(f)
    for i in ids:
        if i not in tag["values"]:
            tag["values"].append(i)
    base.dump(path, tag)


def robes():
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
        for piece in PIECES:
            name = "%s_weave_%s" % (element, piece)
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
    print("wrote the seven elements' arts and the element robes")


if __name__ == "__main__":
    main()

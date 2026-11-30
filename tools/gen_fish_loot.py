"""Loot tables for our own fish species (src/main/java/com/jaymospowers/fishing/Species.java, the ones flagged OURS).

Andy (2026-11-29): "I also should get a bream item when i pick up fish in the same way i get a salmon or cod". A dead fish's
body (Jaymo's Kitchen's corpse) gives up whatever its loot table drops, and picking one up takes that loot (a cod gives its
raw cod); with no loot table it is taken whole as a "Bream Corpse". So each of ours drops one of its raw fish, cooked if it
died burning, as vanilla's cod does (FishSpecies registers jaymospowers:<id> and cooked_<id>); the jellyfish drops its
jelly. A species with no fillet (a big shark, cut up on the shore) gets none.

Run from the repository root: python -I tools/gen_fish_loot.py
"""
import json
import os
import re

SPECIES = "src/main/java/com/jaymospowers/fishing/Species.java"
OUT = "src/main/resources/data/jaymospowers/loot_table/entities"

ROW = re.compile(r'^\s*([A-Z_]+)\("([a-z_]+)",.*?Fillet\.([A-Z]+)', re.M)


def raw(item, cooked):
    """One of the raw fish, smelted if it died burning or to a fire-aspect blade (vanilla's cod.json, this version's form)."""
    entry = {"type": "minecraft:item"}
    if cooked:
        entry["modifier"] = {"type": "minecraft:furnace_smelt", "condition": {"type": "minecraft:any_of", "terms": [
            {"type": "minecraft:entity_properties", "entity": "this", "predicate": {"minecraft:flags": {"is_on_fire": True}}},
            {"type": "minecraft:entity_properties", "entity": "direct_attacker", "predicate": {"minecraft:equipment": {
                "mainhand": {"predicates": {"minecraft:enchantments": [{"enchantments": "#minecraft:smelts_loot"}]}}}}}]}}
    entry["name"] = item
    return {"type": "minecraft:entity", "pools": [{"entries": [entry], "rolls": 1}], "random_sequence": None}


def main():
    src = open(SPECIES, encoding="utf-8").read()
    made = 0
    for name, sid, fillet in ROW.findall(src):
        line = next(l for l in src.splitlines() if l.strip().startswith(name + '("' + sid + '"'))
        if "Species.OURS" not in line:
            continue
        if fillet == "NONE" and name != "JELLYFISH":
            continue
        table = raw("jaymospowers:" + sid, fillet != "NONE")
        table["random_sequence"] = "jaymospowers:entities/" + sid
        os.makedirs(OUT, exist_ok=True)
        with open(os.path.join(OUT, sid + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(table, f, indent=2)
            f.write("\n")
        made += 1
    print(made, "fish loot tables")


main()

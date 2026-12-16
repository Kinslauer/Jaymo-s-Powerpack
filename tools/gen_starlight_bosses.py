#!/usr/bin/env python3
"""Writes the assets and data of Eternal Starlight's bosses and their places (MIT, LeoMinecraftModding).

    python3 -I tools/gen_starlight_bosses.py <eternal-starlight checkout>

Beside tools/gen_starlight.py (the blocks and the dimension), this one does the bosses: their skins, spawn eggs and
spawners, sounds, hauls (loot tables), the advancement of passing the Gatekeeper's trial, the boss tags, and the places
they wait in (the portal ruins of the Overworld: their structure files copied with Eternal Starlight's blocks renamed to
ours). Weapons and armour they drop belong to Powers: those hauls roll the item tags boss_drops/<boss>, left empty here.
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import church_of_sin_port as nbt  # noqa: E402  (its NBT reader and writer)
import gen_starlight as gs  # noqa: E402

NS = gs.NS
OLD = gs.OLD
ASSETS = gs.ASSETS
DATA = os.path.join(gs.DATA, NS)
ENTITY_SHADES = 64

# boss -> (spawner, tier note) ; the bosses ported so far
BOSSES = ["the_gatekeeper"]
SPAWNERS = ["the_gatekeeper_spawner"]
SOUNDS = {"the_gatekeeper_parry": ("mob/the_gatekeeper/parry", "subtitles.entity.%s.the_gatekeeper.parry" % OLD)}
# the portal ruins: kind -> (biome tag values, salt)
RUINS = {
    "common": (["minecraft:plains", "minecraft:sunflower_plains", "#minecraft:is_savanna", "#c:is_plains", "#c:is_savanna"], 958853901, True),
    "forest": (["#minecraft:is_forest", "#c:is_forest"], 789224182, True),
    "desert": (["minecraft:desert", "#minecraft:is_badlands", "#c:is_desert", "#c:is_badlands"], 525823926, True),
    "jungle": (["#minecraft:is_jungle", "#c:is_jungle"], 391037419, False),
    "cold": (["minecraft:taiga", "minecraft:old_growth_pine_taiga", "minecraft:old_growth_spruce_taiga", "minecraft:windswept_hills",
              "minecraft:windswept_gravelly_hills", "minecraft:windswept_forest", "minecraft:snowy_plains", "minecraft:ice_spikes",
              "minecraft:grove", "minecraft:snowy_slopes", "minecraft:jagged_peaks", "minecraft:frozen_peaks", "minecraft:snowy_taiga"],
             107391749, False),
}
# Powers' share of each haul: the tag rolled, and the chance it gives one of its items
POWERS_DROPS = {"the_gatekeeper": ("boss_drops/gatekeeper", 0.75)}
# the Gatekeeper's weapons, one tag per kind (Powers fills them)
WEAPON_TAGS = ["starlight/gatekeeper_sword", "starlight/gatekeeper_greatsword", "starlight/gatekeeper_hammer", "starlight/gatekeeper_bow"]
# extra lang: our own lines (the talk screen) and upstream's renamed
LANG_KEYS = {
    "entity.%s.the_gatekeeper": "entity.%s.the_gatekeeper",
    "entity.%s.gatekeeper_fireball": "entity.%s.gatekeeper_fireball",
    "item.%s.the_gatekeeper_spawn_egg": "item.%s.the_gatekeeper_spawn_egg",
    "block.%s.the_gatekeeper_spawner": "block.%s.the_gatekeeper_spawner",
}
TALK = ["intro", "challenge", "rematch", "challenge_confirm", "do_not", "trade", "deny_trade", "confirm", "leave", "leave_confirm",
        "nothing", "farewell"]


def copy_png(src, dst, shades):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)
    gs.few(dst, shades)


def textures():
    tex = gs.up("main", "resources", "assets", OLD, "textures")
    for boss in BOSSES:
        for suffix in ("", "_overlay"):
            name = boss + suffix + ".png"
            copy_png(os.path.join(tex, "entity", name), os.path.join(ASSETS, "textures", "entity", "starlight", name), ENTITY_SHADES)
        egg = boss + "_spawn_egg"
        copy_png(os.path.join(tex, "item", egg + ".png"), os.path.join(ASSETS, "textures", "item", "starlight", egg + ".png"), gs.ITEM_SHADES)
        gs.write(os.path.join(ASSETS, "models", "item", "starlight", egg + ".json"),
                 {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/starlight/%s" % (NS, egg)}})
        gs.write(os.path.join(ASSETS, "items", egg + ".json"),
                 {"model": {"type": "minecraft:model", "model": "%s:item/starlight/%s" % (NS, egg)}})


def spawners():
    for name in SPAWNERS:
        gs.write(os.path.join(ASSETS, "models", "block", "starlight", name + ".json"),
                 {"parent": "minecraft:block/cube_all", "textures": {"all": "minecraft:block/spawner"}})
        gs.write(os.path.join(ASSETS, "blockstates", name + ".json"), {"variants": {"": {"model": "%s:block/starlight/%s" % (NS, name)}}})


def sounds():
    src = gs.up("main", "resources", "assets", OLD, "sounds")
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        text = f.read()
    table = json.loads(text)
    for name, (rel, _) in SOUNDS.items():
        dst = os.path.join(ASSETS, "sounds", "starlight", name + ".ogg")
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(os.path.join(src, rel + ".ogg"), dst)
        table[name] = {"subtitle": "subtitles.%s.%s" % (NS, name), "sounds": ["%s:starlight/%s" % (NS, name)]}
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(table, f, indent="\t")
        f.write("\n")


def loot():
    up = gs.read(gs.up("generated", "resources", "data", OLD, "loot_table", "bosses", "the_gatekeeper.json"))
    pools = [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:orb_of_prophecy" % NS}]}]
    tag, chance = POWERS_DROPS["the_gatekeeper"]
    pools.append({"rolls": 1, "entries": [{"type": "minecraft:tag", "items": "#%s:%s" % (NS, tag), "expand": True}],
                  "conditions": [{"condition": "minecraft:random_chance", "chance": chance}]})
    for p in up["pools"]:
        entries = [e for e in p["entries"] if e.get("name", "").startswith("minecraft:")]
        if entries and isinstance(p.get("rolls"), dict):
            pools.append({"rolls": p["rolls"], "entries": entries})
    gs.write(os.path.join(DATA, "loot_table", "starlight", "bosses", "the_gatekeeper.json"),
             {"type": "minecraft:chest", "pools": pools})


def tags():
    for tag, _ in POWERS_DROPS.values():
        gs.write(os.path.join(DATA, "tags", "item", tag + ".json"), {"values": []})
    for tag in WEAPON_TAGS:
        gs.write(os.path.join(DATA, "tags", "item", tag + ".json"), {"values": []})


def advancement():
    gs.write(os.path.join(DATA, "advancement", "starlight", "challenge_gatekeeper.json"), {
        "parent": "minecraft:adventure/root",
        "display": {"icon": {"id": "%s:orb_of_prophecy" % NS},
                    "title": {"translate": "advancements.%s.starlight.challenge_gatekeeper.title" % NS},
                    "description": {"translate": "advancements.%s.starlight.challenge_gatekeeper.description" % NS},
                    "frame": "challenge", "show_toast": True, "announce_to_chat": False, "hidden": False},
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "requirements": [["done"]]})


def rename_palette(root, src):
    """Eternal Starlight's blocks in a structure file -> ours (all must be ported)."""
    for entry in root["palette"][1][1]:
        name = entry[1]["Name"]
        if name[1].startswith(OLD + ":"):
            ours = NS + ":" + name[1][len(OLD) + 1:]
            short = ours.split(":")[1]
            if short not in gs.BLOCKS and short not in SPAWNERS:
                raise SystemExit("%s uses %s, not ported" % (src, name[1]))
            name[1] = ours
    # block entities: the spawners share one type of ours
    for block in root["blocks"][1][1]:
        data = block[1].get("nbt")
        if data and data[1].get("id", [0, ""])[1].startswith(OLD + ":"):
            data[1]["id"][1] = NS + ":starlight_boss_spawner"


def ruins():
    nbt_dir = gs.up("main", "resources", "data", OLD, "structure", "portal_ruins")
    gs.write(os.path.join(DATA, "worldgen", "processor_list", "portal_ruins_vines.json"), {"processors": [{
        "processor_type": "minecraft:rule", "rules": [{
            "input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:vine", "probability": 0.6},
            "location_predicate": {"predicate_type": "minecraft:always_true"}, "output_state": {"Name": "minecraft:air"}}]}]})
    for kind, (biomes, salt, vines) in RUINS.items():
        name = "portal_ruins_" + kind
        _, root = nbt.load(os.path.join(nbt_dir, kind + ".nbt"))
        rename_palette(root, kind)
        dst = os.path.join(DATA, "structure", "starlight", "portal_ruins", kind + ".nbt")
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        nbt.save([10, root], dst)
        gs.write(os.path.join(DATA, "worldgen", "template_pool", name + ".json"), {
            "name": "%s:%s" % (NS, name), "fallback": "minecraft:empty",
            "elements": [{"element": {"element_type": "minecraft:single_pool_element",
                                      "processors": ("%s:portal_ruins_vines" % NS) if vines else "minecraft:empty",
                                      "projection": "rigid", "location": "%s:starlight/portal_ruins/%s" % (NS, kind)}, "weight": 1}]})
        gs.write(os.path.join(DATA, "worldgen", "structure", name + ".json"), {
            "type": "minecraft:jigsaw", "biomes": "#%s:has_structure/%s" % (NS, name), "step": "surface_structures",
            "terrain_adaptation": "beard_thin", "spawn_overrides": {}, "start_pool": "%s:%s" % (NS, name), "size": 1,
            "start_height": {"absolute": 0}, "project_start_to_heightmap": "WORLD_SURFACE_WG", "max_distance_from_center": 50,
            "use_expansion_hack": False, "liquid_settings": "ignore_waterlogging"})
        gs.write(os.path.join(DATA, "worldgen", "structure_set", name + ".json"), {
            "structures": [{"structure": "%s:%s" % (NS, name), "weight": 1}],
            "placement": {"type": "minecraft:random_spread", "spacing": 36, "separation": 30, "salt": salt}})
        gs.write(os.path.join(DATA, "tags", "worldgen", "biome", "has_structure", name + ".json"), {"values": [{"id": b, "required": False} if b.startswith("#c:") else b for b in biomes]})


def lang():
    theirs = gs.read(gs.up("main", "resources", "assets", OLD, "lang", "en_us.json"))
    out = {}
    for ours, up in LANG_KEYS.items():
        out[ours % NS] = theirs[up % OLD]
    for key in TALK:
        out["gui.%s.gatekeeper.%s" % (NS, key)] = theirs["message.%s.gatekeeper_%s" % (OLD, key)]
    for name, (_, sub) in SOUNDS.items():
        out["subtitles.%s.%s" % (NS, name)] = theirs[sub]
    out["advancements.%s.starlight.challenge_gatekeeper.title" % NS] = theirs["advancements.%s.challenge_gatekeeper.title" % OLD]
    out["advancements.%s.starlight.challenge_gatekeeper.description" % NS] = theirs["advancements.%s.challenge_gatekeeper.description" % OLD]
    gs.write(os.path.join(ASSETS, "lang", "parts", "starlight_bosses.json"), dict(sorted(out.items())))


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    gs.THEIRS = argv[0]
    textures()
    spawners()
    sounds()
    loot()
    tags()
    advancement()
    ruins()
    lang()
    print("wrote %d bosses and %d kinds of portal ruins" % (len(BOSSES), len(RUINS)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

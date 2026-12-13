"""Soulslike Weaponry's Decaying Kingdom for Kingdoms (com.jaymoskingdoms.soulslike): the files that aren't code.

Marium's Soulslike Weaponry by MariumBacchus is CC0 (see kingdoms/src/main/resources/licenses/soulslike-weaponry/NOTICE).
From a checkout of its source (github.com/mariumbacchus/Soulslike-Weaponry, the 1.21.1 Fabric branch) this copies the
Decaying King's, the Withered Demon's and the shadow orb's models, animations, skins and sounds, the kingdom's three
blocks' textures, and the kingdom's structure (its blocks and its sleeping king renamed into jaymoskingdoms:, the king's
saved data cut to what a placed mob needs). Then it writes the blockstates, models, item definitions, spawn eggs
(vanilla_egg.py), sound entries, structure json, tags and loot tables. Rerunning gives the same files.

    python3 -I kingdoms/tools/gen_soulslike.py <Soulslike-Weaponry checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..", "..")
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(REPO, "tools"))
import vanilla_egg  # noqa: E402
from library_import import read_nbt, write_nbt, Tag  # noqa: E402

RES = os.path.join(HERE, "..", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms"
OLD = "soulsweapons"

BLOCKS = ("infused_blackstone", "cracked_infused_blackstone", "crimson_obsidian")
# (theirs, ours)
MOBS = (("accursed_lord", "decaying_king"), ("withered_demon", "withered_demon"))
SOUNDS = (("decaying_king_idle", "decaying_king_idle"), ("decaying_king_hurt", "decaying_king_hurt"),
          ("decaying_king_death", "decaying_king_death"), ("dawnbreaker_sound", "dawnbreaker"), ("demon_idle", "withered_demon_idle"),
          ("demon_walk", "withered_demon_walk"), ("demon_damage", "withered_demon_hurt"), ("demon_death", "withered_demon_death"))
# spawn eggs: (body, spots)
EGGS = {"decaying_king": ((58, 40, 40), (232, 96, 32)), "withered_demon": ((44, 30, 30), (176, 40, 36))}
# the king's saved data kept in the structure (the rest is the old mod's and the game's defaults)
KEEP = ("id", "Pos", "Rotation", "Motion", "PersistenceRequired")


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


def art(theirs):
    a = os.path.join(theirs, "src", "main", "resources", "assets", OLD)
    for old, new in MOBS:
        copy(os.path.join(a, "geo", "entity", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        copy(os.path.join(a, "animations", "entity", old + ".animation.json"),
             os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"))
        copy(os.path.join(a, "textures", "entity", old + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
    copy(os.path.join(a, "geo", "cannonball.geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", "shadow_orb.geo.json"))
    copy(os.path.join(a, "textures", "entity", "shadow_orb.png"), os.path.join(ASSETS, "textures", "entity", "shadow_orb.png"))
    write(os.path.join(ASSETS, "geckolib", "animations", "entity", "shadow_orb.animation.json"), {"format_version": "1.8.0", "animations": {}})
    for old, new in SOUNDS:
        copy(os.path.join(a, "sounds", old + ".ogg"), os.path.join(ASSETS, "sounds", "soulslike", new + ".ogg"))
    for b in BLOCKS:
        for ext in (".png", ".png.mcmeta"):
            copy(os.path.join(a, "textures", "block", b + ext), os.path.join(ASSETS, "textures", "block", b + ext))


def blocks():
    for b in BLOCKS:
        write(os.path.join(ASSETS, "blockstates", b + ".json"), {"variants": {"": {"model": "%s:block/%s" % (NS, b)}}})
        write(os.path.join(ASSETS, "models", "block", b + ".json"), {"parent": "minecraft:block/cube_all", "textures": {"all": "%s:block/%s" % (NS, b)}})
        write(os.path.join(ASSETS, "items", b + ".json"), {"model": {"type": "minecraft:model", "model": "%s:block/%s" % (NS, b)}})
        write(os.path.join(DATA, NS, "loot_table", "blocks", b + ".json"), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "%s:%s" % (NS, b)}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}],
            "random_sequence": "%s:blocks/%s" % (NS, b)})
    for name, values in (("mineable/pickaxe", list(BLOCKS)), ("needs_diamond_tool", ["crimson_obsidian"])):
        tag(os.path.join(DATA, "minecraft", "tags", "block", name + ".json"), ["%s:%s" % (NS, v) for v in values])


def tag(path, add):
    """Puts `add` into a tag file (each kept if it's there already), leaving the file's own layout as it is."""
    if not os.path.exists(path):
        write(path, {"values": list(add)})
        return
    with open(path, encoding="utf-8") as f:
        text = f.read()
    have = json.loads(text)["values"]
    for v in add:
        if v in have:
            continue
        end = text.rindex("]")
        last = text.rindex('"', 0, end) + 1
        line = text.rfind("\n", 0, last) + 1
        indent = text[line:len(text[:line]) + len(text[line:]) - len(text[line:].lstrip())]
        text = text[:last] + ",\n" + indent + json.dumps(v) + text[last:]
        have.append(v)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def eggs():
    for name, (base, spots) in EGGS.items():
        vanilla_egg.save(os.path.join(ASSETS, "textures", "item", name + "_spawn_egg.png"), base, spots)
        write(os.path.join(ASSETS, "items", name + "_spawn_egg.json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s_spawn_egg" % (NS, name)}})
        write(os.path.join(ASSETS, "models", "item", name + "_spawn_egg.json"),
              {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/%s_spawn_egg" % (NS, name)}})


def sounds():
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for _, new in SOUNDS:
        data[new] = {"subtitle": "subtitles.%s.%s" % (NS, new), "sounds": ["%s:soulslike/%s" % (NS, new)]}
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent="\t", ensure_ascii=False) + "\n")


def rename(tag):
    """Every soulsweapons: name in the structure, ours (the old boss's id is the Decaying King's)."""
    if tag.kind == 8 and tag.value.startswith(OLD + ":"):
        tag.value = NS + ":" + tag.value[len(OLD) + 1:].replace("accursed_lord_boss", "decaying_king")
    elif tag.kind == 10:
        for v in tag.value.values():
            rename(v)
    elif tag.kind == 9:
        for v in tag.value[1]:
            rename(v)


def structure(theirs):
    src = os.path.join(theirs, "src", "main", "resources", "data", OLD, "structure", "decaying_kingdom_altarnate.nbt")
    with open(src, "rb") as f:
        root = read_nbt(f.read())
    for e in root.value["entities"].value[1]:
        nbt = e.value["nbt"].value
        for k in list(nbt):
            if k not in KEEP:
                del nbt[k]
        nbt["PersistenceRequired"] = Tag(1, 1)
    rename(root)
    out = os.path.join(DATA, NS, "structure", "decaying_kingdom", "hall.nbt")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "wb") as f:
        f.write(write_nbt(root))
    wg = os.path.join(DATA, NS, "worldgen")
    write(os.path.join(wg, "structure", "decaying_kingdom.json"), {
        "type": "minecraft:jigsaw", "biomes": "#%s:has_structure/decaying_kingdom" % NS, "step": "surface_structures",
        "terrain_adaptation": "beard_thin", "spawn_overrides": {}, "start_pool": "%s:decaying_kingdom" % NS, "size": 1,
        "start_height": {"absolute": 33}, "max_distance_from_center": 80, "use_expansion_hack": False})
    write(os.path.join(wg, "template_pool", "decaying_kingdom.json"), {
        "name": "%s:decaying_kingdom" % NS, "fallback": "minecraft:empty",
        "elements": [{"element": {"element_type": "minecraft:single_pool_element", "processors": "minecraft:empty", "projection": "rigid",
                                  "location": "%s:decaying_kingdom/hall" % NS}, "weight": 1}]})
    write(os.path.join(wg, "structure_set", "decaying_kingdoms.json"), {
        "structures": [{"structure": "%s:decaying_kingdom" % NS, "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 60, "separation": 30, "salt": 92177219}})
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "has_structure", "decaying_kingdom.json"), {"values": ["#minecraft:is_nether"]})


def tags():
    tag(os.path.join(DATA, "c", "tags", "entity_type", "bosses.json"), ["%s:decaying_king" % NS])
    tag(os.path.join(DATA, NS, "tags", "entity_type", "boss_intro.json"), ["%s:decaying_king" % NS])
    tag(os.path.join(DATA, "minecraft", "tags", "entity_type", "inverted_healing_and_harm.json"), ["%s:decaying_king" % NS, "%s:withered_demon" % NS])


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    art(argv[0])
    blocks()
    eggs()
    sounds()
    structure(argv[0])
    tags()
    print("wrote the Decaying Kingdom's files")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

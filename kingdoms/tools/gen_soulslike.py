"""Soulslike Weaponry's places and bosses for Kingdoms (com.jaymoskingdoms.soulslike): the files that aren't code.

Marium's Soulslike Weaponry by MariumBacchus is CC0 (see kingdoms/src/main/resources/licenses/soulslike-weaponry/NOTICE).
From a checkout of its source (github.com/mariumbacchus/Soulslike-Weaponry, the 1.21.1 Fabric branch) this copies the
Decaying King's, the Withered Demon's, the Old Champion's, the Frenzied Shade's, the Returning Knight's, the shadow orb's and
the moonlight blades' models, the Remnant's and the Dark Sorcerer's skins, animations, skins and sounds, the kingdom's three blocks' textures, and the Decaying Kingdom's and the
Champion's Graves' structures (their blocks and bosses renamed into jaymoskingdoms:, each boss's saved data cut to what a
placed mob needs). Then it writes the blockstates, models, item definitions, spawn eggs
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
MOBS = (("accursed_lord", "decaying_king"), ("withered_demon", "withered_demon"), ("draugr_boss", "old_champion"),
        ("night_shade", "frenzied_shade"), ("returning_knight", "returning_knight"))
# men's bodies in the old mod's biped skins (their armour drawn in): (their skin, ours)
SKINS = (("remnant_merged", "remnant"), ("dark_sorcerer_merged", "dark_sorcerer"))
# the moonlight blades' models (both wear the big blade's skin, and have no animations)
MOONLIGHT = (("moonlight_projectile_big", "moonlight"), ("vertical_moonlight_projectile", "moonlight_wave"))
# their structures: (their file, ours, their boss ids -> ours)
RENAMES = {"accursed_lord_boss": "decaying_king", "draugr_boss": "old_champion"}
SOUNDS = (("decaying_king_idle", "decaying_king_idle"), ("decaying_king_hurt", "decaying_king_hurt"),
          ("decaying_king_death", "decaying_king_death"), ("dawnbreaker_sound", "dawnbreaker"), ("demon_idle", "withered_demon_idle"),
          ("demon_walk", "withered_demon_walk"), ("demon_damage", "withered_demon_hurt"), ("demon_death", "withered_demon_death"),
          ("sword_hit_shield", "sword_hit_shield"), ("posture_break", "posture_break"), ("spawn_undead", "nightfall_spawn"),
          ("moonlight_big", "moonlight_big"), ("night_shade_idle", "frenzied_shade_idle"), ("night_shade_damage", "frenzied_shade_hurt"),
          ("night_shade_death", "frenzied_shade_death"), ("death_screams", "returning_knight_idle"), ("knight_hit", "returning_knight_hurt"),
          ("knight_death", "returning_knight_death"), ("knight_swipe", "returning_knight_swipe"), ("shield", "returning_knight_unbreakable"),
          ("nightfall_bonk", "nightfall_bonk"))
# spawn eggs: (body, spots)
EGGS = {"decaying_king": ((58, 40, 40), (232, 96, 32)), "withered_demon": ((44, 30, 30), (176, 40, 36)),
        "old_champion": ((156, 156, 156), (117, 103, 63)), "frenzied_shade": ((6, 21, 46), (252, 239, 63)),
        "returning_knight": ((34, 89, 88), (100, 5, 102)), "remnant": ((98, 99, 99), (0, 255, 234)), "dark_sorcerer": ((0, 0, 0), (39, 64, 55))}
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
    for old, new in SKINS:
        copy(os.path.join(a, "textures", "entity", old + ".png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
    copy(os.path.join(a, "geo", "cannonball.geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", "shadow_orb.geo.json"))
    copy(os.path.join(a, "textures", "entity", "shadow_orb.png"), os.path.join(ASSETS, "textures", "entity", "shadow_orb.png"))
    write(os.path.join(ASSETS, "geckolib", "animations", "entity", "shadow_orb.animation.json"), {"format_version": "1.8.0", "animations": {}})
    for old, new in MOONLIGHT:
        copy(os.path.join(a, "geo", old + ".geo.json"), os.path.join(ASSETS, "geckolib", "models", "entity", new + ".geo.json"))
        copy(os.path.join(a, "textures", "entity", "moonlight_projectile_big.png"), os.path.join(ASSETS, "textures", "entity", new + ".png"))
        write(os.path.join(ASSETS, "geckolib", "animations", "entity", new + ".animation.json"), {"format_version": "1.8.0", "animations": {}})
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
    """Every soulsweapons: name in a structure, ours (the old bosses' ids are our bosses')."""
    if tag.kind == 8 and tag.value.startswith(OLD + ":"):
        name = tag.value[len(OLD) + 1:]
        tag.value = NS + ":" + RENAMES.get(name, name)
    elif tag.kind == 10:
        for v in tag.value.values():
            rename(v)
    elif tag.kind == 9:
        for v in tag.value[1]:
            rename(v)


def template(theirs, old, ours):
    """Copies their structure `old` to ours, `ours`, each placed mob's saved data cut to KEEP."""
    src = os.path.join(theirs, "src", "main", "resources", "data", OLD, "structure", old + ".nbt")
    with open(src, "rb") as f:
        root = read_nbt(f.read())
    for e in root.value["entities"].value[1]:
        nbt = e.value["nbt"].value
        for k in list(nbt):
            if k not in KEEP:
                del nbt[k]
        nbt["PersistenceRequired"] = Tag(1, 1)
    rename(root)
    out = os.path.join(DATA, NS, "structure", ours + ".nbt")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "wb") as f:
        f.write(write_nbt(root))


def place(name, biomes, adapt, height, salt, project=None):
    """The worldgen of a one-piece structure `name`: its piece is structure/`name`/PIECES[`name`].nbt."""
    wg = os.path.join(DATA, NS, "worldgen")
    s = {"type": "minecraft:jigsaw", "biomes": "#%s:has_structure/%s" % (NS, name), "step": "surface_structures",
         "terrain_adaptation": adapt, "spawn_overrides": {}, "start_pool": "%s:%s" % (NS, name), "size": 1,
         "start_height": {"absolute": height}}
    if project:
        s["project_start_to_heightmap"] = project
    s.update({"max_distance_from_center": 80, "use_expansion_hack": False})
    write(os.path.join(wg, "structure", name + ".json"), s)
    write(os.path.join(wg, "template_pool", name + ".json"), {
        "name": "%s:%s" % (NS, name), "fallback": "minecraft:empty",
        "elements": [{"element": {"element_type": "minecraft:single_pool_element", "processors": "minecraft:empty", "projection": "rigid",
                                  "location": "%s:%s/%s" % (NS, name, PIECES[name])}, "weight": 1}]})
    write(os.path.join(wg, "structure_set", SETS[name] + ".json"), {
        "structures": [{"structure": "%s:%s" % (NS, name), "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 60, "separation": 30, "salt": salt}})
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "has_structure", name + ".json"), {"values": [biomes]})


PIECES = {"decaying_kingdom": "hall", "champions_graves": "main"}
SETS = {"decaying_kingdom": "decaying_kingdoms", "champions_graves": "champions_graves"}


def structure(theirs):
    template(theirs, "decaying_kingdom_altarnate", "decaying_kingdom/hall")
    place("decaying_kingdom", "#minecraft:is_nether", "beard_thin", 33, 92177219)
    template(theirs, "champions_graves_main", "champions_graves/main")
    place("champions_graves", "#minecraft:is_taiga", "bury", 0, 61482203, "WORLD_SURFACE_WG")


def tags():
    bosses = ["%s:%s" % (NS, b) for b in ("decaying_king", "old_champion", "frenzied_shade", "returning_knight")]
    tag(os.path.join(DATA, "c", "tags", "entity_type", "bosses.json"), bosses)
    tag(os.path.join(DATA, NS, "tags", "entity_type", "boss_intro.json"), bosses)
    tag(os.path.join(DATA, "minecraft", "tags", "entity_type", "inverted_healing_and_harm.json"),
        ["%s:%s" % (NS, m) for m in ("decaying_king", "withered_demon", "old_champion", "frenzied_shade", "returning_knight", "remnant",
                                     "dark_sorcerer")])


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
    print("wrote the Decaying Kingdom's and the Champion's Graves' files")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

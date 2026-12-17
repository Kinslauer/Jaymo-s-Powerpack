"""Bosses of Mass Destruction's bosses, arenas and blocks for Kingdoms (com.jaymoskingdoms.bomd): the files that aren't code.

Bosses of Mass Destruction by miyo6032 (Barribob) is LGPL-3.0 (see
kingdoms/src/main/resources/licenses/bosses-of-mass-destruction/ for its licence and what was ported). From a checkout
of its source (github.com/miyo6032/bosses-of-mass-destruction, the 1.21.1 Fabric branch, version 1.10.2, commit
2fbd0dc79bea498bcad755c4ad9969055dc452c7) this copies the sounds, the bosses' models, animations and skins, the blocks'
and items' art, and the arenas' structures (their names renamed from bosses_of_mass_destruction: into jaymoskingdoms:).
Then it writes the sound entries, the lang part (lang/parts/bomd.json), blockstates, models, item definitions, spawn
eggs (vanilla_egg.py), loot tables, recipes, worldgen and tags. Rerunning gives the same files.

    python3 -I kingdoms/tools/gen_bomd.py <bosses-of-mass-destruction checkout>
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
OLD = "bosses_of_mass_destruction"

# what was theirs in the checkout
SRC = None


def theirs(*path):
    return os.path.join(SRC, "src", "main", "resources", *path)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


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


def their_lang():
    with open(theirs("assets", OLD, "lang", "en_us.json"), encoding="utf-8") as f:
        return json.load(f)


# ---- sounds (all four bosses') ---------------------------------------------------------------------------------------

def sounds(lang):
    with open(theirs("assets", OLD, "sounds.json"), encoding="utf-8") as f:
        their = json.load(f)
    path = os.path.join(ASSETS, "sounds.json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for name, entry in their.items():
        if name.startswith("earthdive_spear"):
            continue  # the spear is Powers' (a weapon)
        files = []
        for s in entry["sounds"]:
            s = s if isinstance(s, str) else s["name"]
            if s.startswith(OLD + ":"):
                file = s[len(OLD) + 1:]
                copy(theirs("assets", OLD, "sounds", file + ".ogg"), os.path.join(ASSETS, "sounds", "bomd", file + ".ogg"))
                files.append("%s:bomd/%s" % (NS, file))
            else:
                files.append("minecraft:" + s)
        key = "subtitles.%s.bomd.%s" % (NS, name)
        data["bomd." + name] = {"subtitle": key, "sounds": files}
        lang[key] = THEIR_LANG[entry["subtitle"]]
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, indent="\t", ensure_ascii=False) + "\n")


def damage(lang):
    write(os.path.join(DATA, NS, "damage_type", "shield_piercing.json"),
          {"exhaustion": 0.1, "message_id": "mob", "scaling": "when_caused_by_living_non_player"})
    tag(os.path.join(DATA, "minecraft", "tags", "damage_type", "bypasses_shield.json"), ["%s:shield_piercing" % NS])


# ---- shared writers --------------------------------------------------------------------------------------------------

# their names that ours don't keep
RENAMED = {"lich": "night_lich", "gauntlet": "nether_gauntlet", "blue_fireball": "lich_missile"}


def ours(ident):
    """One of their ids as ours (bosses_of_mass_destruction:lich -> jaymoskingdoms:night_lich); others as they are."""
    hashed = ident.startswith("#")
    bare = ident[1:] if hashed else ident
    if not bare.startswith(OLD + ":"):
        return ident
    path = bare[len(OLD) + 1:]
    path = RENAMED.get(path, path)
    return ("#" if hashed else "") + NS + ":" + path


def renamed(data):
    """A JSON value with every one of their ids made ours."""
    if isinstance(data, dict):
        return {k: renamed(v) for k, v in data.items()}
    if isinstance(data, list):
        return [renamed(v) for v in data]
    if isinstance(data, str):
        return ours(data)
    return data


def their_json(*path):
    with open(theirs(*path), encoding="utf-8") as f:
        return json.load(f)


def nbt_renamed(tag):
    if tag.kind == 8:
        return Tag(8, ours(tag.value))
    if tag.kind == 10:
        return Tag(10, {k: nbt_renamed(v) for k, v in tag.value.items()})
    if tag.kind == 9:
        return Tag(9, (tag.value[0], [nbt_renamed(v) for v in tag.value[1]]))
    return tag


def structure(name):
    """One of their structure files, its ids made ours."""
    with open(theirs("data", OLD, "structure", name + ".nbt"), "rb") as f:
        root = read_nbt(f.read())
    out = os.path.join(DATA, NS, "structure", name + ".nbt")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "wb") as f:
        f.write(write_nbt(nbt_renamed(root)))


def geo(their, name):
    """A boss's GeckoLib model, animations and skin, under our name."""
    a = os.path.join(ASSETS, "geckolib")
    copy(theirs("assets", OLD, "geo", their + ".geo.json"), os.path.join(a, "models", "entity", name + ".geo.json"))
    copy(theirs("assets", OLD, "animations", their + ".animation.json"), os.path.join(a, "animations", "entity", name + ".animation.json"))
    copy(theirs("assets", OLD, "textures", "entity", their + ".png"), os.path.join(ASSETS, "textures", "entity", name + ".png"))


def texture(kind, their, name=None):
    """One of their block or item textures (with its animation, if it has one)."""
    name = name or their
    src = theirs("assets", OLD, "textures", kind, their + ".png")
    copy(src, os.path.join(ASSETS, "textures", kind, name + ".png"))
    if os.path.exists(src + ".mcmeta"):
        copy(src + ".mcmeta", os.path.join(ASSETS, "textures", kind, name + ".png.mcmeta"))


def flat_item(name, texture_name=None):
    """An item drawn flat from its own texture."""
    write(os.path.join(ASSETS, "models", "item", name + ".json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:item/%s" % (NS, texture_name or name)}})
    write(os.path.join(ASSETS, "items", name + ".json"), {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, name)}})


def block_item(name, model=None):
    write(os.path.join(ASSETS, "items", name + ".json"),
          {"model": {"type": "minecraft:model", "model": "%s:block/%s" % (NS, model or name)}})


def their_models(names):
    """Their block models, their ids made ours."""
    for name in names:
        write(os.path.join(ASSETS, "models", "block", name + ".json"), renamed(their_json("assets", OLD, "models", "block", name + ".json")))


def their_blockstate(their, name=None):
    write(os.path.join(ASSETS, "blockstates", (name or their) + ".json"), renamed(their_json("assets", OLD, "blockstates", their + ".json")))


def spawn_egg(name, base, spot):
    vanilla_egg.save(os.path.join(ASSETS, "textures", "item", name + "_spawn_egg.png"), base, spot)
    flat_item(name + "_spawn_egg")


def defeat(name, title_key, icon, parent, kind):
    """A boss's defeat advancement: a toast, never chat."""
    t = THEIR_LANG["advancements.%s.title" % title_key]
    d = THEIR_LANG["advancements.%s.description" % title_key]
    key = "advancements.%s.bomd.%s_defeat" % (NS, name)
    write(os.path.join(DATA, NS, "advancement", "bomd", name + "_defeat.json"), {
        "parent": parent,
        "display": {
            "icon": {"id": icon},
            "title": {"translate": key + ".title"},
            "description": {"translate": key + ".description"},
            "frame": "challenge",
            "show_toast": True,
            "announce_to_chat": False,
            "hidden": False,
        },
        "criteria": {"killed": {"trigger": "minecraft:player_killed_entity", "conditions": {"entity": {
            "type": "minecraft:entity_properties", "predicate": {"minecraft:entity_type": "%s:%s" % (NS, kind)}, "entity": "this"}}}},
        "requirements": [["killed"]],
    })
    return {key + ".title": t, key + ".description": d}


def jigsaw(name, biome_values, salt, spacing, separation, size, height, pools):
    """A jigsaw arena from their structure, set, pools and biome tag."""
    s = renamed(their_json("data", OLD, "worldgen", "structure", name + ".json"))
    s["biomes"] = "#%s:has_structure/%s" % (NS, name)
    s["size"] = size
    s["start_height"] = height
    write(os.path.join(DATA, NS, "worldgen", "structure", name + ".json"), s)
    ss = renamed(their_json("data", OLD, "worldgen", "structure_set", name + ".json"))
    ss["placement"].update({"salt": salt, "spacing": spacing, "separation": separation})
    write(os.path.join(DATA, NS, "worldgen", "structure_set", name + ".json"), ss)
    for pool in pools:
        write(os.path.join(DATA, NS, "worldgen", "template_pool", name, pool + ".json"),
              renamed(their_json("data", OLD, "worldgen", "template_pool", name, pool + ".json")))
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "has_structure", name + ".json"), {"values": biome_values})


def boss_tags(name):
    tag(os.path.join(DATA, "c", "tags", "entity_type", "bosses.json"), ["%s:%s" % (NS, name)])
    tag(os.path.join(DATA, NS, "tags", "entity_type", "boss_intro.json"), ["%s:%s" % (NS, name)])


def modern_condition(c):
    c = dict(c)
    c["type"] = c.pop("condition")
    if c["type"] == "minecraft:block_state_property":
        c = {"type": "minecraft:match_block", "blocks": c["block"], "state": c.get("properties", {})}
    return c


def modern_loot(data):
    """Their loot table in 26.3's shape: modifier for functions, a single condition (all_of for more), match_block for
    block_state_property, and a type on every number range."""
    if isinstance(data, list):
        return [modern_loot(v) for v in data]
    if not isinstance(data, dict):
        return data
    out = {}
    for k, v in data.items():
        if k == "functions":
            fns = []
            for f in v:
                f = modern_loot(f)
                f["type"] = f.pop("function")
                fns.append(f)
            out["modifier"] = fns
        elif k == "conditions":
            terms = [modern_loot(modern_condition(c)) for c in v]
            out["condition"] = terms[0] if len(terms) == 1 else {"type": "minecraft:all_of", "terms": terms}
        else:
            out[k] = modern_loot(v)
    if "min" in out and "max" in out and "type" not in out:
        out = {"type": "minecraft:uniform", **out}
    return out


def loot(path, data):
    write(os.path.join(DATA, NS, "loot_table", path + ".json"), modern_loot(renamed(data)))


def recipe(their, name=None):
    """One of their recipes, its ids made ours (26.3 takes a bare item id for an ingredient)."""
    def ingredient(i):
        return ours(i["item"]) if isinstance(i, dict) and "item" in i else ours(i)
    r = their_json("data", OLD, "recipe", their + ".json")
    out = {"type": r["type"], "category": "misc"}
    if "pattern" in r:
        out["pattern"] = r["pattern"]
        out["key"] = {k: ingredient(v) for k, v in r["key"].items()}
    else:
        out["ingredients"] = [ingredient(i) for i in r["ingredients"]]
    out["result"] = {"count": 1, "id": ours(r["result"]["id"])}
    write(os.path.join(DATA, NS, "recipe", (name or their) + ".json"), out)


def quantized(path, colours):
    """Brings a texture down to {colours} shades (the art audit's limit), every animation frame together."""
    from PIL import Image
    img = Image.open(path).convert("RGBA")
    img = img.quantize(colours, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).convert("RGBA")
    img.save(path)


def block_tags(pickaxe=(), diamond=(), axe=()):
    tags = os.path.join(DATA, "minecraft", "tags", "block")
    if axe:
        tag(os.path.join(tags, "mineable", "axe.json"), ["%s:%s" % (NS, b) for b in axe])
    if pickaxe:
        tag(os.path.join(tags, "mineable", "pickaxe.json"), ["%s:%s" % (NS, b) for b in pickaxe])
    if diamond:
        tag(os.path.join(tags, "needs_diamond_tool.json"), ["%s:%s" % (NS, b) for b in diamond])


def lang_from(lang, pairs):
    """Their lang lines under our keys: (their key, our key), each with %s for the namespace."""
    for their, our in pairs:
        lang[our % NS] = THEIR_LANG[their % OLD]


# ---- the Night Lich ---------------------------------------------------------------------------------------------------

def night_lich(lang):
    geo("lich", "night_lich")
    geo("comet", "comet")
    spawn_egg("night_lich", (0x1C, 0x2A, 0x4A), (0x8F, 0xC8, 0xFF))
    for name in ("soul_star", "ancient_anima"):
        texture("item", name)
        flat_item(name)
    for name in ("chiseled_stone_altar", "chiseled_stone_altar_lit", "dark_chiseled_stone_bricks"):
        texture("block", name)
    their_models(["chiseled_stone_altar", "chiseled_stone_altar_lit"])
    their_blockstate("chiseled_stone_altar")
    block_item("chiseled_stone_altar")
    for part in ("bottom", "top"):
        structure("lich_tower/" + part)
    cold = list(dict.fromkeys(their_json("data", OLD, "tags", "worldgen", "biome", "collections", "cold.json")["values"]))
    jigsaw("lich_tower", cold, 1230784, 100, 50, 2, {"absolute": -8}, ["start_pool", "top_pool"])
    write(os.path.join(DATA, NS, "tags", "worldgen", "structure", "soul_star_target.json"), {"values": ["%s:lich_tower" % NS]})
    chest = their_json("data", OLD, "loot_table", "chests", "lich_tower.json")
    chest["type"] = "minecraft:chest"
    loot("chests/lich_tower", chest)
    drops = their_json("data", OLD, "loot_table", "entities", "lich.json")
    drops["type"] = "minecraft:entity"
    for pool in drops["pools"]:
        for entry in pool["entries"]:
            for fn in entry.get("functions", []):
                if fn["function"] == "minecraft:enchant_with_levels":
                    fn.pop("treasure", None)  # (26.3 has no treasure flag: what can roll is the enchanting table's own)
    loot("entities/night_lich", drops)
    boss_tags("night_lich")
    lang.update(defeat("night_lich", "adventure.night_lich_defeat", NS + ":soul_star", "minecraft:adventure/kill_a_mob", "night_lich"))
    for their, ours_name in (("entity.%s.lich", "entity.%s.night_lich"), ("entity.%s.comet", "entity.%s.comet"),
                             ("entity.%s.soul_star", "entity.%s.soul_star"), ("item.%s.soul_star", "item.%s.soul_star"),
                             ("item.%s.soul_star.tooltip", "item.%s.soul_star.tooltip"), ("item.%s.ancient_anima", "item.%s.ancient_anima"),
                             ("block.%s.chiseled_stone_altar", "block.%s.chiseled_stone_altar")):
        lang[ours_name % NS] = THEIR_LANG[their % OLD]
    lang["entity.%s.lich_missile" % NS] = "Frost Missile"
    lang["item.%s.night_lich_spawn_egg" % NS] = "Night Lich Spawn Egg"


# ---- the Obsidilith ---------------------------------------------------------------------------------------------------

def obsidilith(lang):
    geo("obsidilith", "obsidilith")
    spawn_egg("obsidilith", (0x1A, 0x10, 0x24), (0xB0, 0x70, 0xFF))
    texture("item", "obsidian_heart")
    flat_item("obsidian_heart")
    texture("item", "mob_ward")
    flat_item("mob_ward")
    for name in ("obsidilith_rune", "obsidilith_end_frame", "obsidilith_end_frame_side", "mob_ward"):
        texture("block", name)
    quantized(os.path.join(ASSETS, "textures", "block", "obsidilith_rune.png"), 64)
    their_models(["obsidilith_rune", "obsidilith_end_frame", "obsidilith_end_frame_filled", "mob_ward_bottom", "mob_ward_middle", "mob_ward_top"])
    for name in ("obsidilith_rune", "obsidilith_end_frame", "mob_ward"):
        their_blockstate(name)
    block_item("obsidilith_rune")
    block_item("obsidilith_end_frame")
    structure("obsidilith_arena/base")
    end = [b for b in their_json("data", OLD, "tags", "worldgen", "biome", "collections", "in_end.json")["values"] if isinstance(b, str)]
    jigsaw("obsidilith_arena", end, 499672, 64, 32, 1, {"absolute": 90}, ["start_pool"])
    chest = their_json("data", OLD, "loot_table", "chests", "obsidilith.json")
    chest["type"] = "minecraft:chest"
    loot("chests/obsidilith", chest)
    loot("blocks/mob_ward", their_json("data", OLD, "loot_table", "blocks", "mob_ward.json"))
    recipe("mob_ward")
    block_tags(pickaxe=["obsidilith_rune", "mob_ward"], diamond=["obsidilith_rune", "mob_ward"])
    boss_tags("obsidilith")
    lang.update(defeat("obsidilith", "end.obsidilith_defeat", NS + ":obsidian_heart", "minecraft:end/kill_dragon", "obsidilith"))
    lang_from(lang, [("entity.%s.obsidilith", "entity.%s.obsidilith"), ("block.%s.obsidilith_end_frame", "block.%s.obsidilith_end_frame"),
                     ("block.%s.obsidilith_rune", "block.%s.obsidilith_rune"), ("item.%s.obsidian_heart", "item.%s.obsidian_heart"),
                     ("block.%s.mob_ward", "block.%s.mob_ward"), ("item.%s.mob_ward.tooltip", "block.%s.mob_ward.tooltip")])
    lang["item.%s.obsidilith_spawn_egg" % NS] = "Obsidilith Spawn Egg"


# ---- the Nether Gauntlet ----------------------------------------------------------------------------------------------

def table_of_elevation_model():
    """Their table's block model with the crystal and its cage that floated over it (a GeckoLib block entity of theirs,
    turning; here fixed in place, tilted on its corner), from their levitation_block geo."""
    model = renamed(their_json("assets", OLD, "models", "block", "levitation_block.json"))
    model.pop("groups", None)
    geo_bones = their_json("assets", OLD, "geo", "levitation_block.geo.json")["minecraft:geometry"][0]["bones"]
    for bone in geo_bones:
        for cube in bone.get("cubes", []):
            ox, oy, oz = cube["origin"]
            sx, sy, sz = cube["size"]
            faces = {}
            for face, f in cube["uv"].items():
                u, v = f["uv"]
                w, h = f["uv_size"]
                faces[face] = {"uv": [u / 4, v / 4, (u + w) / 4, (v + h) / 4], "texture": "#1"}
            model["elements"].append({
                "name": bone["name"],
                "from": [ox + 8, oy, oz + 8],
                "to": [ox + 8 + sx, oy + sy, oz + 8 + sz],
                "rotation": {"angle": 45 if bone["name"] == "crystalCage" else -45 + 22.5, "axis": "y", "origin": [8, 18, 8]},
                "faces": faces,
            })
    write(os.path.join(ASSETS, "models", "block", "levitation_block.json"), model)


def nether_gauntlet(lang):
    geo("gauntlet", "nether_gauntlet")
    spawn_egg("nether_gauntlet", (0x24, 0x1E, 0x22), (0xFF, 0x3A, 0x1A))
    texture("item", "blazing_eye")
    flat_item("blazing_eye")
    texture("item", "monolith")
    flat_item("monolith_block", "monolith")
    for name in ("gauntlet_blackstone", "monolith", "levitation_block"):
        texture("block", name)
    their_models(["gauntlet_blackstone", "monolith_bottom", "monolith_top"])
    table_of_elevation_model()
    for name in ("gauntlet_blackstone", "monolith_block", "levitation_block"):
        their_blockstate(name)
    write(os.path.join(ASSETS, "blockstates", "sealed_blackstone.json"), {"variants": {"": {"model": "minecraft:block/polished_blackstone_bricks"}}})
    block_item("gauntlet_blackstone")
    block_item("levitation_block")
    write(os.path.join(ASSETS, "items", "sealed_blackstone.json"), {"model": {"type": "minecraft:model", "model": "minecraft:block/polished_blackstone_bricks"}})
    structure("gauntlet_arena/base")
    nether = their_json("data", OLD, "tags", "worldgen", "biome", "collections", "in_nether.json")["values"]
    jigsaw("gauntlet_arena", nether, 1418372, 32, 16, 1, {"absolute": 15}, ["start_pool"])
    chest = their_json("data", OLD, "loot_table", "chests", "gauntlet.json")
    chest["type"] = "minecraft:chest"
    loot("chests/nether_gauntlet", chest)
    loot("blocks/monolith_block", their_json("data", OLD, "loot_table", "blocks", "monolith_block.json"))
    loot("blocks/levitation_block", their_json("data", OLD, "loot_table", "blocks", "levitation_block.json"))
    recipe("blast_amplifier", "monolith_block")
    recipe("levitation_block")
    block_tags(pickaxe=["gauntlet_blackstone", "monolith_block", "levitation_block"], diamond=["gauntlet_blackstone", "monolith_block", "levitation_block"])
    boss_tags("nether_gauntlet")
    lang.update(defeat("nether_gauntlet", "nether.gauntlet_defeat", NS + ":gauntlet_blackstone", "minecraft:nether/root", "nether_gauntlet"))
    lang_from(lang, [("entity.%s.gauntlet", "entity.%s.nether_gauntlet"), ("block.%s.gauntlet_blackstone", "block.%s.gauntlet_blackstone"),
                     ("block.%s.sealed_blackstone", "block.%s.sealed_blackstone"), ("item.%s.blazing_eye", "item.%s.blazing_eye"),
                     ("block.%s.monolith_block", "block.%s.monolith_block"), ("block.%s.levitation_block", "block.%s.levitation_block"),
                     ("item.%s.levitation_block.tooltip", "block.%s.levitation_block.tooltip")])
    lang["block.%s.monolith_block.tooltip" % NS] = "%s %s" % (THEIR_LANG["item.%s.monolith_block.tooltip_0" % OLD], THEIR_LANG["item.%s.monolith_block.tooltip_1" % OLD])
    lang["item.%s.nether_gauntlet_spawn_egg" % NS] = "Nether Gauntlet Spawn Egg"


# ---- the Void Blossom -------------------------------------------------------------------------------------------------

def void_blossom(lang):
    geo("void_blossom", "void_blossom")
    # its spore is drawn as their comet in the spore's skin (as they drew it)
    a = os.path.join(ASSETS, "geckolib")
    copy(theirs("assets", OLD, "geo", "comet.geo.json"), os.path.join(a, "models", "entity", "spore_ball.geo.json"))
    copy(theirs("assets", OLD, "animations", "comet.animation.json"), os.path.join(a, "animations", "entity", "spore_ball.animation.json"))
    copy(theirs("assets", OLD, "textures", "entity", "spore.png"), os.path.join(ASSETS, "textures", "entity", "spore_ball.png"))
    spawn_egg("void_blossom", (0x2A, 0x12, 0x2E), (0x6A, 0xD0, 0x5A))
    texture("item", "void_thorn")
    flat_item("void_thorn")
    texture("block", "vine_wall")
    their_models(["vine_wall_post", "vine_wall_post_ends", "vine_wall_side", "vine_wall_side_alt", "vine_wall_cap", "vine_wall_cap_alt", "void_blossom"])
    for name in ("vine_wall", "void_blossom", "void_blossom_block"):
        their_blockstate(name)
    write(os.path.join(ASSETS, "models", "item", "vine_wall.json"),
          {"parent": "minecraft:item/generated", "textures": {"layer0": "%s:block/vine_wall" % NS}})
    write(os.path.join(ASSETS, "items", "vine_wall.json"), {"model": {"type": "minecraft:model", "model": "%s:item/vine_wall" % NS}})
    block_item("void_blossom")
    # the cavern: their structure and set under our name, and the lands it lies under
    name = "void_blossom_cavern"
    s = renamed(their_json("data", OLD, "worldgen", "structure", "void_blossom.json"))
    s["type"] = "%s:%s" % (NS, name)
    s["biomes"] = "#%s:has_structure/%s" % (NS, name)
    s["terrain_adaptation"] = "none"
    write(os.path.join(DATA, NS, "worldgen", "structure", name + ".json"), s)
    ss = renamed(their_json("data", OLD, "worldgen", "structure_set", "void_blossom.json"))
    ss["structures"] = [{"structure": "%s:%s" % (NS, name), "weight": 1}]
    write(os.path.join(DATA, NS, "worldgen", "structure_set", name + ".json"), ss)
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "has_structure", name + ".json"),
          their_json("data", OLD, "tags", "worldgen", "biome", "has_structure", "void_blossom.json"))
    write(os.path.join(DATA, NS, "tags", "worldgen", "structure", "void_lily_target.json"), {"values": ["%s:%s" % (NS, name)]})
    # its drops: the thorns, and the crystal fruit (Powers' food) left to Powers through an empty tag
    drops = their_json("data", OLD, "loot_table", "entities", "void_blossom.json")
    drops["type"] = "minecraft:entity"
    drops["pools"][1]["entries"] = [{"type": "minecraft:tag", "items": "#%s:boss_drops/void_blossom" % NS, "expand": False}]
    drops["pools"][1].pop("functions", None)
    loot("entities/void_blossom", drops)
    write(os.path.join(DATA, NS, "tags", "item", "boss_drops", "void_blossom.json"), {"values": []})
    block_tags(axe=["vine_wall"])
    boss_tags("void_blossom")
    lang.update(defeat("void_blossom", "adventure.void_blossom_defeat", NS + ":void_thorn", "minecraft:adventure/kill_a_mob", "void_blossom"))
    lang_from(lang, [("entity.%s.void_blossom", "entity.%s.void_blossom"), ("entity.%s.spore_ball", "entity.%s.spore_ball"),
                     ("entity.%s.petal_blade", "entity.%s.petal_blade"), ("block.%s.void_blossom", "block.%s.void_blossom"),
                     ("block.%s.vine_wall", "block.%s.vine_wall"), ("block.%s.void_blossom_block", "block.%s.void_blossom_block"),
                     ("item.%s.void_thorn", "item.%s.void_thorn")])
    lang["item.%s.void_blossom_spawn_egg" % NS] = "Void Blossom Spawn Egg"


THEIR_LANG = {}


def main():
    global SRC, THEIR_LANG
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    SRC = sys.argv[1]
    THEIR_LANG = their_lang()
    lang = {}
    sounds(lang)
    damage(lang)
    night_lich(lang)
    obsidilith(lang)
    nether_gauntlet(lang)
    void_blossom(lang)
    write(os.path.join(ASSETS, "lang", "parts", "bomd.json"), dict(sorted(lang.items())))


if __name__ == "__main__":
    main()

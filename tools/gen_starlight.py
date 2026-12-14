"""Eternal Starlight's dimension for Kingdoms (com.jaymoskingdoms.starlight): the files that aren't code.

Eternal Starlight is by LeoMinecraftModding and is MIT licensed (Copyright (c) 2024 LeoMinecraftModding; the licence text
is kept at kingdoms/src/main/resources/licenses/eternal-starlight/LICENSE). From a checkout of its source
(github.com/LeoMinecraftModding/eternal-starlight, the Architectury 1.21.1 branch) this copies the blocks' and items'
textures, block models and blockstates (renamed into jaymoskingdoms:, the models and textures under a starlight/ folder,
NeoForge's render_type dropped: 26.3 picks the layer from the texture), cuts each texture down to the pack's colour limits,
and writes the item definitions, loot tables, tags, recipes and lang part. It also writes the dimension itself: its type
(night that never ends), the noise settings and density functions (upstream's terrain: each biome's own height, plus
upstream's height noise and cavern noise), the surface rule, the biomes and their trees, all in 26.3's data formats.

Ported so far (each PR adds to the tables below and reruns this):
  the dimension skeleton: grimstone, voidstone, the chiseled voidstone portal frame, nightfall dirt and grass, lunar wood
  and leaves and sapling, the Starlight Portal, the Orb of Prophecy that lights it, the Starlight Forest.

Rerunning gives the same files.

    python3 -I tools/gen_starlight.py <eternal-starlight checkout>
"""
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.join(HERE, "..")
RES = os.path.join(REPO, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", "jaymoskingdoms")
DATA = os.path.join(RES, "data")
NS = "jaymoskingdoms"
OLD = "eternal_starlight"
SUB = "starlight"  # our models and textures live under block/starlight/ and item/starlight/

# Colour limits of the pack's art check (tools/art_audit.py): block textures, item icons.
BLOCK_SHADES, ITEM_SHADES = 64, 32

# ---- the blocks --------------------------------------------------------------------------------------------------
# id -> (loot, mineable tool, vanilla tags it joins)
# loot: "self"; ("silk", other) drops `other` unless silk touch; ("leaves", sapling); "none".
BLOCKS = {
    "grimstone": (("silk", "cobbled_grimstone"), "pickaxe", ["block/base_stone_overworld", "block/stone_ore_replaceables"]),
    "cobbled_grimstone": ("self", "pickaxe", ["item/stone_crafting_materials", "item/stone_tool_materials"]),
    "voidstone": (("silk", "cobbled_voidstone"), "pickaxe", ["block/base_stone_overworld"]),
    "cobbled_voidstone": ("self", "pickaxe", ["item/stone_crafting_materials", "item/stone_tool_materials"]),
    "chiseled_voidstone": ("self", "pickaxe", []),
    "nightfall_dirt": ("self", "shovel", ["block/dirt", "item/dirt"]),
    "nightfall_grass_block": (("silk", "nightfall_dirt"), "shovel", ["block/grass_blocks", "item/grass_blocks", "block/animals_spawnable_on"]),
    "lunar_log": ("self", "axe", ["block/logs", "block/logs_that_burn", "item/logs", "item/logs_that_burn"]),
    "lunar_wood": ("self", "axe", ["block/logs", "block/logs_that_burn", "item/logs", "item/logs_that_burn"]),
    "stripped_lunar_log": ("self", "axe", ["block/logs", "block/logs_that_burn", "item/logs", "item/logs_that_burn"]),
    "stripped_lunar_wood": ("self", "axe", ["block/logs", "block/logs_that_burn", "item/logs", "item/logs_that_burn"]),
    "lunar_planks": ("self", "axe", ["block/planks", "item/planks"]),
    "lunar_leaves": (("leaves", "lunar_sapling"), "hoe", ["block/leaves", "item/leaves"]),
    "lunar_sapling": ("self", None, ["block/saplings", "item/saplings"]),
    "starlight_portal": ("none", None, []),
}
# blocks with no item of their own
NO_ITEM = {"starlight_portal"}
# our own tags: name -> members
OWN_TAGS = {
    "block/starlight/portal_frame_blocks": ["chiseled_voidstone"],
    "block/starlight/lunar_logs": ["lunar_log", "lunar_wood", "stripped_lunar_log", "stripped_lunar_wood"],
    "item/starlight/lunar_logs": ["lunar_log", "lunar_wood", "stripped_lunar_log", "stripped_lunar_wood"],
    "block/starlight/base_stone": ["grimstone", "voidstone"],
}
# the grass block's inventory colour (upstream's default grass colour, 0x4F4893, as an opaque ARGB int)
GRASS_COLOUR = 0x4F4893
TINTED = {"nightfall_grass_block"}

# ---- the items ---------------------------------------------------------------------------------------------------
# plain items (not blocks): id -> their item model is upstream's models/item/<id>.json
ITEMS = ["blue_starlight_crystal_shard", "orb_of_prophecy"]
# items drawn one way in the hand and another in the inventory: id -> inventory model
HAND_AND_ICON = {"orb_of_prophecy": "orb_of_prophecy_inventory"}

# upstream recipes we take (their ids); every ingredient and result must be ours or vanilla
RECIPES = ["orb_of_prophecy", "lunar_planks", "lunar_wood", "stripped_lunar_wood"]


def up(*parts):
    return os.path.join(THEIRS, "common", "src", *parts)


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def read(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def theirs(kind, rel):
    """Upstream's file under assets/eternal_starlight/<kind>/<rel>, generated first, then hand-made."""
    for root in ("generated", "main"):
        p = up(root, "resources", "assets", OLD, kind, rel)
        if os.path.exists(p):
            return p
    return None


def ours(ref):
    """eternal_starlight:block/x -> jaymoskingdoms:block/starlight/x (the same for item/); anything else unchanged."""
    if not isinstance(ref, str) or not ref.startswith(OLD + ":"):
        return ref
    path = ref[len(OLD) + 1:]
    kind, _, rest = path.partition("/")
    return "%s:%s/%s/%s" % (NS, kind, SUB, rest)


def few(path, shades):
    """Cuts a picture down to `shades` colours if it has more (its see-through pixels kept), in place."""
    from PIL import Image
    with Image.open(path) as im:
        rgba = im.convert("RGBA")
    seen = {p[:3] for p in rgba.getdata() if p[3] > 0}
    if len(seen) <= shades:
        return
    alpha = rgba.getchannel("A").point(lambda v: 255 if v >= 128 else 0)
    cut = rgba.convert("RGB").quantize(shades, method=Image.Quantize.MEDIANCUT).convert("RGBA")
    cut.putalpha(alpha)
    cut.save(path)


# ---- models and textures -----------------------------------------------------------------------------------------
DONE_MODELS = set()
DONE_TEXTURES = set()


def texture(ref):
    """Copies an upstream texture (and its .mcmeta) to ours."""
    if ref in DONE_TEXTURES or not ref.startswith(OLD + ":"):
        return
    DONE_TEXTURES.add(ref)
    path = ref[len(OLD) + 1:]
    kind, _, rest = path.partition("/")
    src = os.path.join(up("main", "resources", "assets", OLD, "textures"), path + ".png")
    dst = os.path.join(ASSETS, "textures", kind, SUB, rest + ".png")
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)
    if os.path.exists(src + ".mcmeta"):
        shutil.copyfile(src + ".mcmeta", dst + ".mcmeta")
    few(dst, ITEM_SHADES if kind == "item" else BLOCK_SHADES)


def model(ref):
    """Copies an upstream model and all it uses (parents, textures) to ours."""
    if ref in DONE_MODELS or not ref.startswith(OLD + ":"):
        return
    DONE_MODELS.add(ref)
    path = ref[len(OLD) + 1:]
    kind, _, rest = path.partition("/")
    src = theirs("models", path + ".json")
    if src is None:
        raise SystemExit("no upstream model " + ref)
    m = read(src)
    m.pop("render_type", None)
    if "parent" in m:
        model(m["parent"])
        m["parent"] = ours(m["parent"])
    for k, v in list(m.get("textures", {}).items()):
        if isinstance(v, str) and v.startswith(OLD + ":"):
            texture(v)
            m["textures"][k] = ours(v)
    write(os.path.join(ASSETS, "models", kind, SUB, rest + ".json"), m)


def blockstate(name):
    bs = read(theirs("blockstates", name + ".json"))

    def walk(node):
        if isinstance(node, dict):
            for k, v in node.items():
                if k == "model":
                    model(v)
                    node[k] = ours(v)
                else:
                    walk(v)
        elif isinstance(node, list):
            for v in node:
                walk(v)
    walk(bs)
    write(os.path.join(ASSETS, "blockstates", name + ".json"), bs)


def item_model_ref(name):
    """The model our item definition shows: upstream's item model, or the block's own when that only points at it."""
    src = theirs("models", "item/" + name + ".json")
    if src is not None:
        m = read(src)
        if set(m) == {"parent"} and m["parent"].startswith(OLD + ":block/"):
            model(m["parent"])
            return ours(m["parent"])
        model(OLD + ":item/" + name)
        return ours(OLD + ":item/" + name)
    model(OLD + ":block/" + name)
    return ours(OLD + ":block/" + name)


def item_definition(name):
    ref = item_model_ref(name)
    plain = {"type": "minecraft:model", "model": ref}
    if name in TINTED:
        plain["tints"] = [{"type": "minecraft:constant", "value": GRASS_COLOUR - (1 << 32) + (0xFF << 24)}]
    if name in HAND_AND_ICON:
        icon = HAND_AND_ICON[name]
        model(OLD + ":item/" + icon)
        data = {"model": {"type": "minecraft:select", "property": "minecraft:display_context", "cases": [
            {"when": ["gui", "ground", "fixed", "on_shelf"], "model": {"type": "minecraft:model", "model": ours(OLD + ":item/" + icon)}}],
            "fallback": plain}}
    else:
        data = {"model": plain}
    write(os.path.join(ASSETS, "items", name + ".json"), data)


# ---- loot (26.3's own forms, as vanilla writes them) -------------------------------------------------------------
def loot(name, kind):
    path = os.path.join(DATA, NS, "loot_table", "blocks", name + ".json")
    me = "%s:%s" % (NS, name)
    seq = "%s:blocks/%s" % (NS, name)
    if kind == "none":
        if os.path.exists(path):
            os.remove(path)
        return
    if kind == "self":
        pools = [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": me}], "rolls": 1}]
    elif kind[0] == "silk":
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": "minecraft:tool/can_silk_touch", "name": me},
            {"type": "minecraft:item", "condition": {"type": "minecraft:survives_explosion"}, "name": "%s:%s" % (NS, kind[1])}]}],
            "rolls": 1}]
    elif kind[0] == "leaves":
        shears = {"type": "minecraft:any_of", "terms": ["minecraft:tool/can_shear", "minecraft:tool/can_silk_touch"]}
        pools = [
            {"entries": [{"type": "minecraft:alternatives", "children": [
                {"type": "minecraft:item", "condition": shears, "name": me},
                {"type": "minecraft:item", "condition": {"type": "minecraft:all_of", "terms": [
                    {"type": "minecraft:survives_explosion"},
                    {"type": "minecraft:table_bonus", "chances": [0.05, 0.0625, 0.083333336, 0.1], "enchantment": "minecraft:fortune"}]},
                 "name": "%s:%s" % (NS, kind[1])}]}], "rolls": 1},
            {"condition": {"type": "minecraft:inverted", "term": shears},
             "entries": [{"type": "minecraft:item", "condition": {"type": "minecraft:table_bonus",
                                                                  "chances": [0.02, 0.022222223, 0.025, 0.033333335, 0.1],
                                                                  "enchantment": "minecraft:fortune"},
                          "functions": [{"function": "minecraft:set_count", "add": False,
                                         "count": {"type": "minecraft:uniform", "max": 2.0, "min": 1.0}},
                                        {"function": "minecraft:explosion_decay"}],
                          "name": "minecraft:stick"}], "rolls": 1}]
    else:
        raise SystemExit("unknown loot " + repr(kind))
    write(path, {"type": "minecraft:block", "pools": pools, "random_sequence": seq})


# ---- tags --------------------------------------------------------------------------------------------------------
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
        last = text.rindex('"', 0, end) + 1 if '"' in text[text.index("["):end] else None
        if last is None:
            text = text[:end] + "\n    " + json.dumps(v) + "\n  " + text[end:]
        else:
            line = text.rfind("\n", 0, last) + 1
            indent = text[line:len(text[:line]) + len(text[line:]) - len(text[line:].lstrip())]
            text = text[:last] + ",\n" + indent + json.dumps(v) + text[last:]
        have.append(v)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def tags():
    vanilla = {}
    for name, (_, tool, joins) in BLOCKS.items():
        if tool:
            vanilla.setdefault("block/mineable/" + tool, []).append(name)
        for t in joins:
            vanilla.setdefault(t, []).append(name)
    for t, names in vanilla.items():
        kind, _, rest = t.partition("/")
        tag(os.path.join(DATA, "minecraft", "tags", kind, rest + ".json"), ["%s:%s" % (NS, n) for n in names])
    for t, names in OWN_TAGS.items():
        kind, _, rest = t.partition("/")
        write(os.path.join(DATA, NS, "tags", kind, rest + ".json"), {"values": ["%s:%s" % (NS, n) for n in names]})


# ---- recipes (upstream's, in 26.3's form) ------------------------------------------------------------------------
def ingredient(i):
    """An upstream ingredient ({"item": x} / {"tag": t} / a list of them) as 26.3 writes it."""
    if isinstance(i, list):
        return [ingredient(x) for x in i]
    if "item" in i:
        return rename_id(i["item"])
    return "#" + rename_id(i["tag"], tag=True)


def rename_id(ident, tag=False):
    if ident.startswith(OLD + ":"):
        name = ident[len(OLD) + 1:]
        if tag:
            return "%s:starlight/%s" % (NS, name)
        if name not in BLOCKS and name not in ITEMS:
            raise SystemExit("recipe needs %s, not ported yet" % ident)
        return "%s:%s" % (NS, name)
    return ident


def recipes():
    for r in RECIPES:
        src = up("generated", "resources", "data", OLD, "recipe", r + ".json")
        d = read(src)
        out = {"type": d["type"], "category": d.get("category", "misc")}
        if "group" in d:
            out["group"] = d["group"]
        if "key" in d:
            out["key"] = {k: ingredient(v) for k, v in d["key"].items()}
            out["pattern"] = d["pattern"]
        if "ingredients" in d:
            out["ingredients"] = [ingredient(v) for v in d["ingredients"]]
        if "ingredient" in d:
            out["ingredient"] = ingredient(d["ingredient"])
        for k in ("experience", "cookingtime"):
            if k in d:
                out[k] = d[k]
        res = dict(d["result"])
        res["id"] = rename_id(res["id"])
        out["result"] = res
        write(os.path.join(DATA, NS, "recipe", "starlight", r + ".json"), out)


# ---- lang --------------------------------------------------------------------------------------------------------
def lang():
    theirs_lang = read(up("main", "resources", "assets", OLD, "lang", "en_us.json"))
    out = {}
    for name in BLOCKS:
        out["block.%s.%s" % (NS, name)] = theirs_lang["block.%s.%s" % (OLD, name)]
    for name in ITEMS:
        out["item.%s.%s" % (NS, name)] = theirs_lang["item.%s.%s" % (OLD, name)]
    for b in BIOMES:
        out["biome.%s.%s" % (NS, b)] = theirs_lang["biome.%s.%s" % (OLD, b)]
    out["dimension.%s.starlight" % NS] = theirs_lang["dimension.%s.starlight" % OLD]
    write(os.path.join(ASSETS, "lang", "parts", "starlight.json"), dict(sorted(out.items())))


# ---- the dimension -----------------------------------------------------------------------------------------------
# upstream's biome data: each biome's ground height and how far the height noise moves it
BIOMES = {"starlight_forest": {"height": 70, "variance": 20}}
FIRST_BIOME = "starlight_forest"


def k(name):
    return "%s:%s" % (NS, name)


def gradient_y(lo, hi, lo_v, hi_v):
    return {"type": "minecraft:gradient", "axis": "y", "from_coordinate": lo, "from_value": lo_v, "to_coordinate": hi, "to_value": hi_v}


def add(a, b):
    return {"type": "minecraft:add", "left": a, "right": b}


def mul(a, b):
    return {"type": "minecraft:mul", "left": a, "right": b}


def clamp(x, lo, hi):
    return {"type": "minecraft:clamp", "input": x, "min": lo, "max": hi}


def dimension():
    wg = os.path.join(DATA, NS, "worldgen")
    # upstream's height noise (five octaves, the lowest 2^-8), read three times at three scales
    write(os.path.join(wg, "noise", "starlight", "biome_height.json"),
          {"base_octave": -8, "octave_count": 5, "amplitude_modifiers": [1.0, 0.5, 0.25, 0.125, 0.0625]})

    def n(scale):
        return {"type": "minecraft:noise", "noise": k("starlight/biome_height"), "xz_scale": scale, "y_scale": 0.0}
    write(os.path.join(wg, "density_function", "starlight", "height_noise.json"),
          {"type": "minecraft:cache", "input": add(mul(0.4, n(2.6)), add(mul(0.35, n(1.2)), mul(0.25, n(0.35))))})
    # the ground's height: the biome's height plus its variance times the noise (one biome so far: upstream's
    # per-biome blend and rivers come with the other biomes)
    b = BIOMES[FIRST_BIOME]
    write(os.path.join(wg, "density_function", "starlight", "biome_height.json"),
          {"type": "minecraft:cache", "input": add(float(b["height"]), mul(float(b["variance"]), k("starlight/height_noise")))})
    write(os.path.join(wg, "density_function", "starlight", "cavern_noise.json"),
          {"type": "minecraft:old_blended_noise", "smear_scale_multiplier": 8.0, "xz_factor": 80.0, "xz_scale": 0.25, "y_factor": 160.0,
           "y_scale": 0.125})
    # how far below the ground a point is (upstream: biome_height - y)
    below = add(k("starlight/biome_height"), mul(-1.0, gradient_y(-64, 320, -64.0, 320.0)))
    solid = clamp(mul(0.125, below), -1.0, 1.0)
    caverns = {"type": "minecraft:range_choice", "input": below, "min_inclusive": -1000000.0, "max_exclusive": 6.0, "when_in_range": 0.0,
               "when_out_of_range": mul(mul(mul(0.05555555555555555, clamp(add(-6.0, below), 0.0, 18.0)), gradient_y(-64, -48, 0.0, 1.0)),
                                        mul(3.0, k("starlight/cavern_noise")))}
    write(os.path.join(wg, "density_function", "starlight", "final_density.json"),
          {"type": "minecraft:interpolated", "cell_size_xz": 4, "cell_size_y": 8,
           "input": {"type": "minecraft:min", "left": solid, "right": add(solid, caverns)}})
    write(os.path.join(wg, "density_function", "starlight", "chunk_surface_level.json"),
          {"type": "minecraft:interpolated", "cell_size_xz": 16, "cell_size_y": 1, "input": k("starlight/biome_height")})

    stone = k("grimstone")
    write(os.path.join(wg, "material_rule", "starlight.json"), {"type": "minecraft:sequence", "sequence": [
        "minecraft:bedrock_floor",
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:above_preliminary_surface"}, "then_run": {
            "type": "minecraft:sequence", "sequence": [
                {"type": "minecraft:condition", "if_true": "minecraft:on_floor", "then_run": {"type": "minecraft:sequence", "sequence": [
                    {"type": "minecraft:condition", "if_true": "minecraft:not_underwater",
                     "then_run": {"type": "minecraft:block", "result_state": k("nightfall_grass_block")}},
                    {"type": "minecraft:block", "result_state": k("nightfall_dirt")}]}},
                {"type": "minecraft:condition", "if_true": "minecraft:under_floor",
                 "then_run": {"type": "minecraft:block", "result_state": k("nightfall_dirt")}}]}},
        # voidstone below y 0, blended over 8 blocks as upstream
        {"type": "minecraft:condition", "if_true": {"type": "minecraft:vertical_gradient", "random_name": "minecraft:stone",
                                                    "true_at_and_below": {"absolute": 0}, "false_at_and_above": {"absolute": 8}},
         "then_run": {"type": "minecraft:block", "result_state": k("voidstone")}}]})

    aquifers = {
        "barrier": {"type": "minecraft:noise", "noise": "minecraft:aquifer_barrier", "xz_scale": 1.0, "y_scale": 0.5},
        "exclusion": -1.0,
        "fluid_level_floodedness": {"type": "minecraft:noise", "noise": "minecraft:aquifer_fluid_level_floodedness", "xz_scale": 1.0, "y_scale": 0.67},
        "fluid_level_spread": {"type": "minecraft:noise", "noise": "minecraft:aquifer_fluid_level_spread", "xz_scale": 1.0, "y_scale": 0.7142857142857143},
        "lava": {"type": "minecraft:noise", "noise": "minecraft:aquifer_lava", "xz_scale": 1.0, "y_scale": 1.0},
        "surface_level": k("starlight/biome_height")}
    write(os.path.join(wg, "noise_settings", "starlight.json"), {
        "aquifers": aquifers,
        "default_block": stone,
        "default_fluid": "minecraft:water",
        "disable_mob_generation": False,
        "legacy_random_source": False,
        "material_rule": k("starlight"),
        "noise": {"height": 384, "min_y": -64},
        "noise_router": {"chunk_surface_level": k("starlight/chunk_surface_level"), "continents": "minecraft:overworld/continents",
                         "depth": "minecraft:overworld/depth", "erosion": "minecraft:overworld/erosion",
                         "final_density": k("starlight/final_density"), "ridges": "minecraft:overworld/ridges",
                         "temperature": "minecraft:overworld/temperature", "vegetation": "minecraft:overworld/vegetation"},
        "sea_level": 48,
        "debug_functions": [{"function": k("starlight/final_density"), "label": "N"}, {"function": k("starlight/biome_height"), "label": "H"}],
        # (only the overworld looks for a spawn point; this just has to be a fair one)
        "spawn_target": [{"minecraft:overworld/continents": [-1.0, 1.0], "minecraft:overworld/erosion": [-1.0, 1.0],
                          "minecraft:overworld/ridges": [-1.0, 1.0], "minecraft:overworld/temperature": [-1.0, 1.0],
                          "minecraft:overworld/vegetation": [-1.0, 1.0]}]})

    write(os.path.join(DATA, NS, "dimension", "starlight.json"), {"type": k("starlight"), "generator": {
        "type": "minecraft:noise", "settings": k("starlight"), "biome_source": {"type": "minecraft:fixed", "biome": k(FIRST_BIOME)}}})
    write(os.path.join(DATA, NS, "dimension_type", "starlight.json"), {
        "ambient_light": 0.0,
        "attributes": {
            "minecraft:audio/ambient_sounds": {"mood": {"block_search_extent": 8, "offset": 2.0, "sound": "minecraft:ambient.cave", "tick_delay": 6000}},
            "minecraft:audio/background_music": {"creative": {"max_delay": 24000, "min_delay": 12000, "sound": "minecraft:music.creative"},
                                                 "default": {"max_delay": 24000, "min_delay": 12000, "sound": "minecraft:music.game"}},
            "minecraft:gameplay/bed_rule": {"can_set_spawn": "always", "can_sleep": "when_dark",
                                            "error_message": {"translate": "block.minecraft.bed.no_sleep"}},
            "minecraft:gameplay/nether_portal_spawns_piglin": False,
            "minecraft:gameplay/respawn_anchor_works": True,
            "minecraft:gameplay/straw_bed_rule": {"can_set_spawn": "never", "can_sleep": "when_dark", "destroy_on_leave": True,
                                                  "error_message": {"translate": "block.minecraft.bed.no_sleep"}},
            "minecraft:visual/ambient_light_color": "#0a0a0a",
            "minecraft:visual/cloud_color": "#cc565889",
            "minecraft:visual/cloud_height": 192.33,
            "minecraft:visual/fog_color": "#4f4893",
            "minecraft:visual/sky_color": "#565889"},
        "coordinate_scale": 1.0,
        "default_clock": "minecraft:overworld",
        "has_ceiling": False,
        "has_ender_dragon_fight": False,
        "has_skylight": True,
        "height": 384,
        "infiniburn": "#minecraft:infiniburn_overworld",
        "logical_height": 384,
        "min_y": -64,
        "monster_spawn_block_light_limit": 7,
        "monster_spawn_light_level": {"type": "minecraft:uniform", "max_inclusive": 7, "min_inclusive": 0},
        "timelines": "#%s:in_starlight" % NS})
    # upstream fixes the time at 12900, just after dusk: a starry night that never ends
    night = lambda value, mod=None: dict({"keyframes": [{"ticks": 0, "value": value}]}, **({"modifier": mod} if mod else {}))
    write(os.path.join(DATA, NS, "timeline", "starlight_night.json"), {"clock": "minecraft:overworld", "period_ticks": 24000, "tracks": {
        "minecraft:gameplay/bees_stay_in_hive": night(True, "or"),
        "minecraft:gameplay/cat_waking_up_gift_chance": night(0.0, "maximum"),
        "minecraft:gameplay/eyeblossom_open": night(True),
        "minecraft:gameplay/monsters_burn": night(False, "or"),
        "minecraft:gameplay/sky_light_level": night(0.3, "multiply"),
        "minecraft:visual/cloud_color": night("#ff191926", "multiply"),
        "minecraft:visual/fog_color": night("#3a3a5a", "multiply"),
        "minecraft:visual/moon_angle": night(0.0),
        "minecraft:visual/sky_color": night("#20203a", "multiply"),
        "minecraft:visual/sky_light_color": night("#7a7aff", "multiply"),
        "minecraft:visual/sky_light_factor": night(0.3, "multiply"),
        "minecraft:visual/star_angle": night(180.0),
        "minecraft:visual/star_brightness": night(1.0, "maximum"),
        "minecraft:visual/sun_angle": night(180.0),
        "minecraft:visual/sunrise_sunset_color": night("#00b33333")}})
    write(os.path.join(DATA, NS, "tags", "timeline", "in_starlight.json"),
          {"values": ["#minecraft:universal", k("starlight_night"), "minecraft:moon"]})

    trees()
    biomes()


def trees():
    """The lunar trees. Upstream grows them with its own branching trunk and round crowns; until those are ported they
    are vanilla fancy trees of lunar wood (a big one and a small one, as upstream)."""
    wg = os.path.join(DATA, NS, "worldgen")
    leaves = {"id": k("lunar_leaves"), "properties": {"distance": "7", "persistent": "false", "waterlogged": "false"}}
    log = {"id": k("lunar_log"), "properties": {"axis": "y"}}
    # as vanilla's soil_beneath_tree, with nightfall dirt for dirt
    soil = {"type": "minecraft:rule_based", "rules": [{"if_true": {"type": "minecraft:not", "predicate": {
        "type": "minecraft:matching_block_tag", "tag": "minecraft:cannot_replace_below_tree_trunk"}}, "then": {"id": k("nightfall_dirt")}}]}
    write(os.path.join(wg, "feature", "starlight", "lunar.json"), {
        "type": "minecraft:tree", "below_trunk_provider": soil, "decorators": [],
        "foliage_placer": {"type": "minecraft:blob_foliage_placer", "height": 3, "offset": 0, "radius": 2},
        "foliage_provider": leaves, "ignore_vines": True, "minimum_size": {"type": "minecraft:two_layers_feature_size"},
        "trunk_placer": {"type": "minecraft:straight_trunk_placer", "base_height": 6, "height_rand_a": 3, "height_rand_b": 0},
        "trunk_provider": log})
    write(os.path.join(wg, "feature", "starlight", "lunar_huge.json"), {
        "type": "minecraft:tree", "below_trunk_provider": soil, "decorators": [],
        "foliage_placer": {"type": "minecraft:fancy_foliage_placer", "height": 4, "offset": 4, "radius": 2},
        "foliage_provider": leaves, "ignore_vines": True,
        "minimum_size": {"type": "minecraft:two_layers_feature_size", "limit": 0, "min_clipped_height": 4, "upper_size": 0},
        "trunk_placer": {"type": "minecraft:fancy_trunk_placer", "base_height": 10, "height_rand_a": 6, "height_rand_b": 0},
        "trunk_provider": log})
    sapling = {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:would_survive", "state": k("lunar_sapling")}}
    write(os.path.join(wg, "feature", "starlight", "starlight_forest_trees.json"), {
        "type": "minecraft:random_selector",
        "default": {"feature": k("starlight/lunar"), "placement": [sapling]},
        "features": [{"chance": 0.85, "feature": {"feature": k("starlight/lunar_huge"), "placement": [sapling]}}]})
    write(os.path.join(wg, "placed_feature", "starlight", "starlight_forest_trees.json"), {
        "feature": k("starlight/starlight_forest_trees"),
        "placement": [{"type": "minecraft:count", "count": {"type": "minecraft:weighted_list", "distribution": [
            {"data": 8, "weight": 9}, {"data": 9, "weight": 1}]}},
            {"type": "minecraft:in_square"}, {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0},
            {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR"}, {"type": "minecraft:biome"}]})


def biomes():
    wg = os.path.join(DATA, NS, "worldgen")
    # bats for now: the Starlight's own creatures come with their own parts
    spawns = {"ambient": [{"type": "minecraft:bat", "count": {"type": "minecraft:uniform", "max_inclusive": 2, "min_inclusive": 1}, "weight": 2}]}
    write(os.path.join(wg, "biome", "starlight_forest.json"), {
        "attributes": {
            "minecraft:gameplay/creature_world_gen_spawn_probability": 0.2,
            "minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category": spawns}, "modifier": "overlay"},
            "minecraft:visual/fog_color": "#4f4893",
            "minecraft:visual/sky_color": "#565889",
            "minecraft:visual/water_fog_color": "#121223"},
        "carvers": [],
        "downfall": 0.5,
        "effects": {"water_color": "#5e6998", "grass_color": "#4f4893", "foliage_color": "#4f4893"},
        "features": [[], [], [], [], [], [], [], [], [], [k("starlight/starlight_forest_trees")], ["minecraft:freeze_top_layer"]],
        "has_precipitation": True,
        "temperature": 0.5})
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "starlight", "in_starlight.json"), {"values": [k(b) for b in BIOMES]})


def licence():
    dst = os.path.join(RES, "licenses", "eternal-starlight", "LICENSE")
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(os.path.join(THEIRS, "LICENSE"), dst)


def main(argv):
    global THEIRS
    if len(argv) != 1:
        print(__doc__)
        return 2
    THEIRS = argv[0]
    for name in BLOCKS:
        blockstate(name)
        if name not in NO_ITEM:
            item_definition(name)
        loot(name, BLOCKS[name][0])
    for name in ITEMS:
        item_definition(name)
    tags()
    recipes()
    dimension()
    lang()
    licence()
    print("wrote %d blocks, %d items and the Starlight dimension" % (len(BLOCKS), len(ITEMS)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

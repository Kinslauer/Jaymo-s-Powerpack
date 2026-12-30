#!/usr/bin/env python3
"""Writes the data and models that tie Powers' own tinkering onto Jaymo's Tinkering (tinkering/): our tool materials and
molten metals (the table is tools/tinkering_metals.py), the modifiers our forging puts on tools, the pike and the box
crossbow, the crossguard, and the Part Builder recipes for weapon heads (read out of WeaponParts.java).

    python3 -I tools/tinkering_data.py

Every file it writes is written whole, so run it again after changing a number: lang/parts/tinkering_port.json too, so change
words here and not there. Pictures come from tools/tinkering_art.py.
"""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from tinkering_metals import FLUIDS, MATERIALS, ramp, stats_of  # noqa: E402

ROOT = os.path.dirname(HERE)
RES = os.path.join(ROOT, "src/main/resources")
JAVA = os.path.join(ROOT, "src/main/java/com/jaymospowers/tinkering")
OURS, TC = "jaymospowers", "tconstruct"
INGOT, NUGGET = 90, 10
written = 0


def write(path, data):
    global written
    path = os.path.join(RES, path + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as out:
        json.dump(data, out, indent=2, ensure_ascii=False)
        out.write("\n")
    written += 1


def ours(path, data):
    write("data/" + OURS + "/" + path, data)


def tag(path, values):
    write("data/" + path, {"values": values})


def metals():
    return [m for m, d in MATERIALS.items() if d["cast"]]


def fluid_tag(name):
    return "c:molten_" + name


# --- materials ---

def materials():
    for order, (name, m) in enumerate(MATERIALS.items()):
        ident = OURS + ":" + name
        base = "tinkering/materials/%s/" + name
        ours(base % "definition", {"craftable": not m["cast"], "hidden": False, "sortOrder": 60 + order, "tier": m["tier"]})
        durability, speed, attack, tier = m["head"]
        stats = {
            "head": {"durability": durability, "melee_attack": attack, "mining_speed": speed, "mining_tier": "minecraft:" + tier},
            "handle": dict(zip(("durability", "mining_speed", "melee_damage", "melee_speed"), m["handle"])),
            "binding": {},
        }
        if "limb" in m:
            stats["limb"] = dict(zip(("durability", "draw_speed", "velocity", "accuracy"), m["limb"]))
            stats["grip"] = dict(zip(("durability", "accuracy", "melee_damage"), m["grip"]))
        if m.get("arrow"):
            stats["arrow_head"] = {}
        if "plating" in m:
            *pieces, toughness, knockback, shield = m["plating"]
            extra = {k: v for k, v in (("toughness", toughness), ("knockback_resistance", knockback)) if v}
            for piece, (wear, armour) in zip(("helmet", "chestplate", "leggings", "boots"), pieces):
                stats["plating_" + piece] = {"armor": armour, "durability": wear, **extra}
            stats["plating_shield"] = {"durability": shield, **extra}
            stats["maille"] = {}
        ours(base % "stats", {"stats": {TC + ":" + k: v for k, v in stats.items()}})
        traits = m["traits"]
        levels = lambda names: [{"level": 1, "name": n} for n in names]
        ours(base % "traits", {"perStat": {TC + ":" + k: levels(v) for k, v in traits.items()}} if isinstance(traits, dict)
             else {"default": levels(traits)})
        colours = ramp(name)
        write("assets/%s/tinkering/materials/%s" % (OURS, name), {
            "color": "FF%02X%02X%02X" % colours[5][1],
            "fallbacks": ["metal"] if m["cast"] else ["bone", "rock"],
            "generator": {
                "supported_stats": [TC + ":" + s for s in stats_of(name)],
                "transformer": {"type": "tconstruct:recolor_sprite", "color_mapping": {
                    "type": "tconstruct:grey_to_color", "palette": {"%03d" % g: "FF%02X%02X%02X" % c for g, c in colours}}},
            },
        })
        recipe = "recipe/tinkering/materials/" + name
        item = OURS + ":" + name + ("_ingot" if m["cast"] else "")
        ours(recipe + "/ingot" if m["cast"] else recipe + "/item",
             {"type": "tconstruct:material", "ingredient": item, "material": ident, "needed": 1, "value": 1})
        if m["cast"]:
            fluid = fluid_tag(name)
            ours(recipe + "/casting", {"type": "tconstruct:material_fluid", "fluid": {"amount": INGOT, "fluid": "#" + fluid},
                                       "output": ident, "temperature": m["temperature"]})
            ours(recipe + "/melting", {"type": "tconstruct:material_melting", "input": ident,
                                       "result": {"amount": INGOT, "tag": fluid}, "temperature": m["temperature"]})
    ours("recipe/tinkering/materials/silver_steel/nugget", {
        "type": "tconstruct:material", "ingredient": OURS + ":silver_steel_nugget", "material": OURS + ":silver_steel", "needed": 9, "value": 1})
    # a name in a material's own colour, as Tinkers' names are
    write("assets/%s/mantle/colors" % OURS, {
        "material.jaymospowers": {m: "#%02X%02X%02X" % ramp(m)[5][1] for m in MATERIALS},
        "modifier.jaymospowers": {
            "starlit": "#C9C2FF", "nulling": "#5C6470", "ember_marrow": "#DA9F72", "rime_marrow": "#B7DAEB", "venom_marrow": "#B7C97A",
            "storm_marrow": "#BFC1E0", "hooked": "#DAD0B6", "honed": "#A8A8A8",
            "grade_poor": "#AAAAAA", "grade_well": "#FFFFFF", "grade_expert": "#55FF55", "grade_perfect": "#55FFFF",
            "grade_master": "#FFAA00", "grade_legendary": "#FF55FF"}})


# --- modifiers ---

def boost(stat, operation, **amount):
    return {"type": "tconstruct:stat_boost", "operation": operation, "stat": TC + ":" + stat, **amount}


def modifiers():
    path = "tinkering/modifiers/"
    ours(path + "starlit", {"level_display": "tconstruct:default", "modules": [boost("attack_speed", "multiply_base", each_level=0.1)]})
    # what these do to a foe is in our own events (Trait.java)
    for name in ("nulling", "ember_marrow", "rime_marrow", "venom_marrow", "storm_marrow", "hooked",
                 "duskward", "tidal", "twinned", "gathering", "knitting", "wound", "self_mending"):
        ours(path + name, {"level_display": "tconstruct:no_levels"})
    # the grades, as smithing/Grade.java has them: durability times, attack plus, attack speed plus, mining times, armour plus
    source = open(os.path.join(JAVA, "smithing/Grade.java"), encoding="utf-8").read()
    grades = re.findall(r'\("(\w+)", ChatFormatting\.\w+, ([-\d.]+)F, ([-\d.]+)F, ([-\d.]+)F, ([-\d.]+)F, ([-\d.]+)F\)', source)
    assert len(grades) == 6, grades
    marks = []
    for name, durability, attack, attack_speed, mining, armour in grades:
        modules = [boost(stat, "multiply_all", flat=round(float(times) - 1, 4))
                   for stat, times in (("durability", durability), ("mining_speed", mining)) if float(times) != 1]
        modules += [boost(stat, "add", flat=float(plus))
                    for stat, plus in (("attack_damage", attack), ("attack_speed", attack_speed), ("armor", armour)) if float(plus)]
        ours(path + "grade_" + name, {"level_display": "tconstruct:no_levels", "show_in_tooltips": "advanced",
                                      **({"modules": modules} if modules else {})})
        marks.append(OURS + ":grade_" + name)
    finishing = open(os.path.join(JAVA, "smithing/Finishing.java"), encoding="utf-8").read()
    loss = float(re.search(r"HONE_LOSS = ([\d.]+)F", finishing).group(1))
    ours(path + "honed", {"level_display": "tconstruct:default", "show_in_tooltips": "advanced",
                          "modules": [boost("durability", "multiply_all", each_level=-loss)]})
    marks.append(OURS + ":honed")
    for binder in ("string", "vine", "leather"):
        ours(path + "lashed_" + binder, {"level_display": "tconstruct:no_levels", "show_in_tooltips": "never"})
        marks.append(OURS + ":lashed_" + binder)
    # what the anvil did to a tool can't be taken off it, or out of it as a crystal
    tag(TC + "/tinkering/tags/modifiers/remove_blacklist", marks)


# --- molten metals ---

def fluids():
    heat = dict(FLUIDS, **{m: MATERIALS[m]["temperature"] for m in metals()})
    for name in heat:
        fluid = OURS + ":molten_" + name
        write("assets/%s/blockstates/molten_%s_fluid" % (OURS, name), {"variants": {"": {"model": "tconstruct:block/fluid"}}})
        write("assets/%s/items/molten_%s_bucket" % (OURS, name), {"model": {
            "type": "mantle:fluid_container", "model": "mantle:item/bucket_drip", "fluid": fluid, "flip_gas": False}})
        picture = OURS + ":fluid/molten/" + name + "/"
        write("assets/%s/mantle/fluid_texture/molten_%s" % (OURS, name), {
            "camera": picture + "camera", "camera_opacity": 0.1, "color": "FFFFFFFF", "flowing": picture + "flowing",
            "fog": {"calculate_color": True, "end": 2.0, "shape": "sphere", "start": 0.25}, "still": picture + "still"})
        tag("c/tags/fluid/molten_" + name, [fluid, OURS + ":flowing_molten_" + name])
        # thrown from a fluid cannon or a swasher it burns, as any molten metal does
        ours("tinkering/fluid_effects/molten_" + name, {
            "fluid": "#" + fluid_tag(name), "amount": NUGGET,
            "entity_effects": [{
                "type": "tconstruct:conditional",
                "direct_target": {"type": "mantle:inverted", "inverted_type": "mantle:fire_immune"},
                "effect": {"type": "tconstruct:damage", "damage": 2.0, "damage_type": {
                    "melee": "tconstruct:fluid_fire_melee", "ranged": "tconstruct:fluid_fire_ranged"}}}]})
        if name == "ash":
            continue
        shapes = [("ingot", INGOT, OURS + ":" + name + "_ingot")]
        if name == "silver_steel":
            shapes.append(("nugget", NUGGET, OURS + ":silver_steel_nugget"))
        for shape, amount, item in shapes:
            for cast, use in (("gold", "multi_use"), ("sand", "single_use")):
                ours("recipe/tinkering/casting/%s/%s_%s_cast" % (name, shape, cast), {
                    "type": "tconstruct:casting_table", "cast": "#tconstruct:casts/%s/%s" % (use, shape),
                    **({"cast_consumed": True} if cast == "sand" else {}),
                    "cooling_time": cooling(heat[name], amount), "fluid": {"amount": amount, "tag": fluid_tag(name)}, "result": item})
    # What falls from the sky or off a dragon isn't found on an old tool.
    tag(TC + "/tinkering/tags/materials/exclude_from_loot", [OURS + ":" + n for n in MATERIALS
        if n in ("star_metal", "glimmer", "null_iron", "void_shard", "mendsteel") or n.endswith("dragon_bone")])
    tag(TC + "/tags/fluid/tooltips/metal", [OURS + ":molten_" + n for n in heat if n != "ash"])
    for made, amount, parts in (
            ("deep_steel", 360, {"steel": 270, "lead": 90}), ("bright_steel", 360, {"steel": 270, "silver": 90}),
            ("ash_bronze", 360, {"bronze": 270, "ash": 250}), ("silver_steel", 180, {"steel": 90, "silver": 90})):
        ours("recipe/tinkering/alloys/molten_" + made, {
            "type": "tconstruct:alloy", "inputs": [{"amount": a, "tag": fluid_tag(p)} for p, a in parts.items()],
            "result": {"amount": amount, "tag": fluid_tag(made)}, "temperature": heat[made]})


def cooling(temperature, amount):
    """Tinkers' cooling time for a pour (ICastingRecipe.calcCoolingTime), in ticks."""
    return round((temperature + 300) ** 0.585 * (amount / INGOT) ** 0.5)


# --- the pike, the box crossbow and the crossguard ---

def slot(item, x, y):
    space, path = item.split(":")
    return {"filter": item, "icon": item, "translation_key": "item.%s.%s" % (space, path), "x": x, "y": y}


def random_materials(count):
    return {"type": "tconstruct:default_materials", "materials": [{"type": "tconstruct:random", "tier": 1}] * count}


UI = {"tconstruct:display": {}, "tconstruct:materials": ["tconstruct:ui_render#" + p for p in ("head", "handle", "extra", "large", "extra_large")]}


def tools():
    parts = lambda *names: {"type": "tconstruct:part_stats", "parts": [TC + ":" + n for n in names], "primary_part": 0}
    slots = {"type": "tconstruct:modifier_slots", "slots": {"abilities": 1, "upgrades": 3}}
    ours("tinkering/tool_definitions/tinker_pike", {"modules": [
        parts("small_blade", "tough_handle", "tough_handle"), random_materials(3),
        {"type": "tconstruct:base_stats", "stats": {"tconstruct:attack_damage": 3.0, "tconstruct:attack_speed": 0.8}},
        {"type": "tconstruct:multiply_stats", "multipliers": {"tconstruct:attack_damage": 1.15, "tconstruct:durability": 1.25}},
        slots]})
    ours("tinkering/tool_definitions/tinker_box_crossbow", {"modules": [
        parts("bow_limb", "bow_grip", "bowstring", "large_plate"), random_materials(4),
        {"type": "tconstruct:base_stats", "stats": {"tconstruct:attack_damage": 0.0, "tconstruct:attack_speed": 1.0}},
        {"type": "tconstruct:multiply_stats", "multipliers": {"tconstruct:durability": 2.0, "tconstruct:draw_speed": 0.4}},
        slots, {"type": "tconstruct:fixed_material_name", "index": 0}]})
    layouts = {
        "tinker_pike": (30, [slot(TC + ":small_blade", 48, 25), slot(TC + ":tough_handle", 28, 45), slot(TC + ":tough_handle", 8, 65)]),
        "tinker_box_crossbow": (31, [slot(TC + ":bow_limb", 10, 20), slot(TC + ":bow_grip", 46, 56), slot(TC + ":bowstring", 28, 38),
                                     slot(TC + ":large_plate", 46, 20)]),
    }
    for tool, (order, inputs) in layouts.items():
        ident = OURS + ":" + tool
        ours("recipe/tinkering/building/" + tool, {"type": "tconstruct:tool_building", "result": ident, "result_count": 1})
        ours("tinkering/station_layouts/" + tool, {
            "icon": {"components": UI, "item": ident}, "input_slots": inputs, "sortIndex": order,
            "translation_key": "item.%s.%s" % (OURS, tool)})
    # weapon heads and kit go together by what is laid in, whichever slots it's laid in (recipe/PackAssembly.java)
    for name, order, icon, others in (
            ("weapon_head", 40, OURS + ":claymore_blade", [(11, 41), (31, 30), (31, 50)]),
            ("kit", 41, OURS + ":helm_seal", [(11, 37), (33, 19), (55, 37), (51, 62), (15, 62)])):
        icons = [TC + ":tool_handle", TC + ":tool_binding", OURS + ":crossguard", TC + ":tough_handle", TC + ":ingot"]
        ours("tinkering/station_layouts/" + name, {
            "icon": {"pattern": icon}, "sortIndex": order, "translation_key": "gui.jaymospowers.tinker_station." + name,
            "tool_slot": {"icon": icon, "x": 53 if len(others) == 3 else 33, "y": 41},
            "input_slots": [{"icon": i, "x": x, "y": y} for i, (x, y) in zip(icons, others)]})
    ours("recipe/tinkering/pack_assembly", {"type": "jaymospowers:pack_assembly"})
    ours("recipe/tinkering/pack_melting", {"type": "jaymospowers:pack_melting"})
    ours("recipe/tinkering/weapon_casts", {"type": "jaymospowers:pack_casting", "making_cast": True})
    ours("recipe/tinkering/weapon_heads", {"type": "jaymospowers:pack_casting", "making_cast": False})

    pike, box = OURS + ":tinker_pike", OURS + ":tinker_box_crossbow"
    kinds = TC + "/tags/item/modifiable/"
    for path, values in {
            "durability": [pike, box], "multipart": [pike, box], "bonus_slots": [pike, box], "melee/weapon": [box], "melee/primary": [pike],
            "broad": [pike], "interactable/right": [pike], "interactable/left": [box], "ranged/small": [box], "ranged/crossbows": [box]}.items():
        tag(kinds + path, values)
    models()


def models():
    write("assets/%s/models/item/tinker_pike" % OURS, {
        "parent": "jaymospowers:item/tinkering/pike_tool",
        "textures": {"head": "jaymospowers:item/tool/pike/head", "handle": "jaymospowers:item/tool/pike/handle"}})
    write("assets/%s/items/tinker_pike" % OURS, {"model": {
        "type": "tconstruct:tool", "model": "jaymospowers:item/tinker_pike",
        "parts": [{"name": "handle", "index": 1}, {"name": "head", "index": 0}]}})
    crossbow = json.load(open(os.path.join(ROOT, "tinkering/src/main/resources/assets/tconstruct/items/crossbow.json"), encoding="utf-8"))
    box = lambda name: {"type": "minecraft:model", "model": "jaymospowers:item/box_crossbow/" + name}
    write("assets/%s/items/tinker_box_crossbow" % OURS, {"model": {"type": "minecraft:composite", "models": [
        crossbow["model"],
        {"type": "minecraft:condition", "property": "minecraft:has_component", "component": "jaymospowers:box_crossbow_box",
         "on_true": box("box_loaded"), "on_false": box("box")}]}})
    # a crude tool's lashing, over the parts that have no binding of their own to show
    for tool in ("mattock", "sword", "javelin"):
        base = "jaymospowers:item/tool/lashing/" + tool
        write("assets/tconstruct/tinkering/modifiers/sprites/" + tool, {"modifiers": {
            "jaymospowers:lashed_" + b: base + "_" + b if tool != "javelin" else
            {"texture": base + "_" + b, "texture_large": base + "_large_" + b} for b in ("string", "vine", "leather")}})


def crossguard():
    part = OURS + ":crossguard"
    write("assets/%s/items/crossguard" % OURS, {"model": {"type": "tconstruct:material", "model": "jaymospowers:item/crossguard"}})
    write("assets/%s/models/item/crossguard" % OURS, {"parent": "mantle:item/default",
                                                       "textures": {"texture": "jaymospowers:item/tool/parts/crossguard"}})
    material = {"fabric:type": "tconstruct:material", "item": part}
    recipe = "recipe/tinkering/crossguard/"
    ours(recipe + "part", {"type": "tconstruct:part_builder", "cost": 1, "pattern": part, "result": {"item": part}, "pattern_item": {
        "fabric:type": "fabric:any", "ingredients": ["#tconstruct:patterns/default", OURS + ":crossguard_cast"]}})
    ours(recipe + "composite", {"type": "tconstruct:table_composite_casting", "item_cost": 1, "result": part})
    ours(recipe + "gold_cast", {
        "type": "tconstruct:casting_table", "cast": material, "cast_consumed": True, "cooling_time": 57,
        "fluid": {"amount": INGOT, "tag": "c:molten_gold"}, "result": OURS + ":crossguard_cast", "switch_slots": True})
    ours(recipe + "poured_gold_cast", {"type": "tconstruct:table_material_casting", "cast": "#tconstruct:casts/multi_use/crossguard",
                                       "item_cost": 1, "result": part})
    ours(recipe + "poured_sand_cast", {"type": "tconstruct:table_material_casting", "cast": "#tconstruct:casts/single_use/crossguard",
                                       "cast_consumed": True, "item_cost": 1, "result": part})
    for sand, block in (("sand", "#c:sands/colorless"), ("red_sand", "#c:sands/red")):
        cast = "%s:crossguard_%s_cast" % (OURS, sand)
        casts = "#tconstruct:casts/" + sand
        ours(recipe + sand + "_cast", {"type": "tconstruct:item_part_builder", "pattern": part, "pattern_item": casts, "result": cast,
                                       "title_key": "tconstruct:sand_cast"})
        ours(recipe + sand + "_casts_from_block", {"type": "tconstruct:item_part_builder", "pattern": part, "pattern_item": block,
                                                   "result": {"count": 4, "item": cast}, "title_key": "tconstruct:sand_cast"})
        ours(recipe + sand + "_cast_molded", {"type": "tconstruct:molding_table", "material": casts, "pattern": material, "result": cast})
        tag(TC + "/tags/item/casts/" + sand, [cast])
    for name in ("", "_sand", "_red_sand"):
        write("assets/%s/items/crossguard%s_cast" % (OURS, name), {"model": {
            "type": "minecraft:model", "model": "jaymospowers:item/crossguard%s_cast" % name}})
        write("assets/%s/models/item/crossguard%s_cast" % (OURS, name), {"parent": "minecraft:item/generated", "textures": {
            "layer0": "jaymospowers:item/tinkering/cast/crossguard" + name}})
    tag(TC + "/tags/item/casts/gold", [OURS + ":crossguard_cast"])
    tag(TC + "/tags/item/casts/multi_use/crossguard", [OURS + ":crossguard_cast"])
    tag(TC + "/tags/item/casts/single_use/crossguard", [OURS + ":crossguard_sand_cast", OURS + ":crossguard_red_sand_cast"])
    tag(TC + "/tags/item/casts/multi_use", ["#tconstruct:casts/multi_use/crossguard"])
    tag(TC + "/tags/item/casts/single_use", ["#tconstruct:casts/single_use/crossguard"])
    tag(TC + "/tags/item/parts", [part])


# --- weapon heads at the Part Builder ---

def heads():
    """One stone head a kind WeaponParts.shaped() would shape: what it costs is its metal in ingots."""
    source = open(os.path.join(JAVA, "WeaponParts.java"), encoding="utf-8").read()
    named = dict(re.findall(r'(\w+) = "(\w+)"', source))
    listed = lambda name: re.search(r"%s = Set\.of\((.*?)\)" % name, source, re.S).group(1)
    found = {named["SORAS_DAGGER_BLADE"]}
    for group in ("KINGS", "PATRONS", "BANES", "OLD_AGE"):
        found |= {named.get(w.strip(), w.strip().strip('"')) for w in listed(group).split(",")}
    kinds = [(part, "jaymospowers", int(n), "PREFIX") for part, n in re.findall(r'\tarmory\("(\w+)", "\w+", (\d+)', source)]
    kinds += [(part, "weaponmod", int(n), "SUFFIX") for part, n in re.findall(r'\tbalkon\("(\w+)", "\w+", (\d+)', source)]
    for part, space, scheme, much in re.findall(r'new Kind\(("?\w+"?), "(\w+):\w+", Scheme\.(\w+),\s*([^,]+),', source):
        amount = 1
        for word in much.split("*"):
            amount *= {"INGOT": INGOT, "Molten.NUGGET": NUGGET}.get(word.strip()) or int(word)
        kinds.append((named.get(part, part.strip('"')), space, max(1, amount // INGOT), scheme))
    shaped = [k for k in kinds if k[0] not in found and not k[3].startswith("FOLDED")]
    for part, space, cost, _ in shaped:
        condition = {} if space in ("minecraft", OURS) else {
            "fabric:load_conditions": [{"condition": "fabric:all_mods_loaded", "values": [space]}]}
        ours("recipe/tinkering/heads/" + part, {
            **condition, "type": "tconstruct:item_part_builder", "material": "tconstruct:rock", "pattern": OURS + ":" + part, "cost": cost,
            "result": {"item": OURS + ":" + part, "count": 1, "components": {
                "jaymospowers:weapon_part_metal": "stone", "minecraft:custom_model_data": {"strings": ["stone"]}}}})
    return [k[0] for k in shaped]


# --- words ---

FLAVOR = {
    "silver_steel": "A hunter's metal. The dead don't like it.",
    "star_metal": "It fell a long way to get here.",
    "bog_iron": "Dug out of the mud, and it shows.",
    "glimmer": "It hums when you hold it still.",
    "null_iron": "Nothing clings to it.",
    "pale_alloy": "Light, white, and not from here.",
    "rust_iron": "Red all the way through.",
    "ice_iron": "It never quite warms up.",
    "cinder_bronze": "Still a little warm.",
    "void_shard": "The edge is hard to look at.",
    "amber_bronze": "The colour of late afternoon.",
    "duskiron": "Half of it is always in the light.",
    "tidesteel": "It looks wet. It isn't.",
    "twinsilver": "Two pieces of it always try to touch.",
    "stormglass": "There's a line of light caught in it.",
    "marrowsteel": "The grain isn't always where you left it.",
    "gearbrass": "Warm to the touch, and it ticks.",
    "ember_dragon_bone": "Warm to the touch, long after.",
    "rime_dragon_bone": "Your breath shows near it.",
    "venom_dragon_bone": "Wash your hands.",
    "storm_dragon_bone": "It makes your hair stand up.",
    "deep_tooth": "Something down there is missing it.",
    "mendsteel": "Put it down broken and look again tomorrow.",
}
# modifier: (name, flavor, description)
MODIFIERS = {
    "starlit": ("Starlit", "Light as falling", "Swings a tenth faster. A landing after a swing in the air does not hurt."),
    "nulling": ("Nulling", "Nothing left", "Each hit strips the strongest helpful effect from what it strikes."),
    "ember_marrow": ("Ember Marrow", "It remembers fire", "Sets what it strikes alight."),
    "rime_marrow": ("Rime Marrow", "It remembers winter", "Slows and chills what it strikes."),
    "venom_marrow": ("Venom Marrow", "It remembers the bite", "Poisons what it strikes."),
    "storm_marrow": ("Storm Marrow", "It remembers the sky", "Now and then a hit shocks what it strikes."),
    "hooked": ("Hooked", "It misses the water", "Hits harder on anything in water."),
    "duskward": ("Duskward", "It knows the hour", "Hits harder in daylight. In the dark it swings and digs quicker."),
    "tidal": ("Tidal", "It never notices the water", "Digs and hits at full speed under water, and a hit there hurts more."),
    "twinned": ("Twinned", "It wants to come back", "Sneak and right-click to throw it. It strikes what it meets and comes back to your hand."),
    "gathering": ("Gathering", "Count to ten", "Every tenth hit lets go of the charge it has saved, at whatever stands near too."),
    "knitting": ("Knitting", "It heals", "Mends itself a little with each hit you land."),
    "wound": ("Wound", "It ticks", "Sneak and right-click to wind it up. For half a minute it digs and swings far faster, and then it has to rest."),
    "self_mending": ("Self-Mending", "Leave it be", "Mends itself slowly, worn or carried, as long as you're not in a fight."),
    "honed": ("Honed", "Thinner every time", "Each time a worn edge is honed back, the tool lasts a little less."),
    "lashed_string": ("Lashed with String", "Knots, mostly", "Its parts are tied on with string."),
    "lashed_vine": ("Lashed with Vine", "Green, then brown", "Its parts are tied on with vine."),
    "lashed_leather": ("Lashed with Leather", "It creaks", "Its parts are tied on with leather."),
}


# What the encyclopedia says of throwing each fluid (its Fluid Effects pages)
THROWN = {
    "amber_bronze": "Pretty while it pours, and it burns as well as any.",
    "ash": "Ash heated until it runs. It scalds like anything else.",
    "ash_bronze": "Cheap enough to throw away, so throw it.",
    "bog_iron": "Muddy, lumpy and hot. The last part is what counts.",
    "bright_steel": "Too good to throw, but nobody will argue once you have.",
    "cinder_bronze": "It was never quite cold, so it's hardly a change.",
    "deep_steel": "Heavier than it looks. It doesn't splash so much as land.",
    "duskiron": "It pours dark on one side and gold on the other.",
    "gearbrass": "You can still hear it ticking, only faster.",
    "mendsteel": "It tries to put them back together afterwards. It isn't good at it.",
    "marrowsteel": "It pulls itself together as it lands, and it's hot while it does.",
    "stormglass": "It throws sparks before you do.",
    "tidesteel": "It runs like water. It isn't water.",
    "twinsilver": "Throw some and the rest leans after it.",
    "glimmer": "It hums louder when it's molten, and it burns all the same.",
    "ice_iron": "You'd think it would be cooler than the others. It isn't.",
    "null_iron": "Nothing sticks to it, and it won't stick to them either. The burn does.",
    "pale_alloy": "It pours like milk. Don't drink it.",
    "rust_iron": "Red all the way through, and redder now.",
    "silver_steel": "Better on the end of a blade, but it's hot either way.",
    "star_metal": "It came down burning once already.",
    "void_shard": "Hard to look at. Easy enough to feel.",
}


def lang(shaped):
    named = {}
    folder = os.path.join(RES, "assets/%s/lang/parts" % OURS)
    for file in sorted(os.listdir(folder)):
        if file != "tinkering_port.json":
            named.update(json.load(open(os.path.join(folder, file), encoding="utf-8")))
    out = {}
    for material, flavor in FLAVOR.items():
        assert "material.jaymospowers." + material in named, material
        out["material.jaymospowers.%s.flavor" % material] = flavor
    for name, (title, flavor, words) in MODIFIERS.items():
        key = "modifier.jaymospowers." + name
        out.update({key: title, key + ".flavor": flavor, key + ".description": words})
    for grade in ("poor", "well", "expert", "perfect", "master", "legendary"):
        key = "modifier.jaymospowers.grade_" + grade
        title = named["grade.jaymospowers." + grade]
        out.update({key: title, key + ".flavor": "How well it was forged", key + ".description":
                    "How well it was forged at the anvil changes how it cuts, mines, guards and lasts."})
    for name in list(FLUIDS) + metals():
        title = "Molten Ash" if name == "ash" else "Molten " + named.get("material.jaymospowers." + name, name.replace("_", " ").title())
        out.update({"block.jaymospowers.molten_%s_fluid" % name: title, "fluid.jaymospowers.molten_" + name: title,
                    "fluid.jaymospowers.flowing_molten_" + name: "Flowing " + title, "item.jaymospowers.molten_%s_bucket" % name: title + " Bucket",
                    "fluid.jaymospowers.molten_%s.fluid_effect" % name: THROWN[name]})
    for part in shaped + ["crossguard"]:
        out["pattern.jaymospowers." + part] = named["item.jaymospowers." + part]
    out.update({
        "item.jaymospowers.crossguard_sand_cast": "Crossguard Sand Cast",
        "item.jaymospowers.crossguard_red_sand_cast": "Crossguard Red Sand Cast",
        "item.jaymospowers.tinker_pike.description":
            "The Pike keeps its foes a long way off. Set it against a charge and the charge does the work.",
        "item.jaymospowers.tinker_box_crossbow.description":
            "The Box Crossbow feeds itself from a box of bolts. It shoots fast and hits lightly.",
        "gui.jaymospowers.tinker_station.weapon_head": "Weapon",
        "gui.jaymospowers.tinker_station.weapon_head.description":
            "Lay in a weapon head and what it is hafted with: a handle, and a crossguard for a sword.",
        "gui.jaymospowers.tinker_station.kit": "Kit",
        "gui.jaymospowers.tinker_station.kit.description": "For gear that takes more than three pieces, laid in any order.",
        "gui.jaymospowers.tool_station.unmendable": "This one can't be mended",
        "jei.jaymospowers.assembly.weapon": "Weapon",
        "jei.jaymospowers.assembly.weapon.description": "A weapon head and its haft go together in any order.",
        "jei.jaymospowers.assembly.kit": "Kit",
        "jei.jaymospowers.assembly.kit.description": "Its pieces go together in any order.",
        "jei.jaymospowers.assembly.forged": "Forged gear",
        "jei.jaymospowers.assembly.forged.description": "Pieces forged at the anvil go together in any order.",
    })
    write("assets/%s/lang/parts/tinkering_port" % OURS, out)


if __name__ == "__main__":
    materials()
    modifiers()
    fluids()
    tools()
    crossguard()
    shaped = heads()
    lang(shaped)
    print(written, "files,", len(shaped), "weapon heads shaped at the Part Builder")

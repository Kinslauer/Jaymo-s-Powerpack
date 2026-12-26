#!/usr/bin/env python3
"""
Generate all Java 26.3 assets and data for ck-4 (theblackchimera's Chimera's Knights land, blocks, features,
great bear, bear meat and war horse coats on Mohknee) directly from Chims_Knights_updated.mcaddon without
ever extracting or committing raw Bedrock files.

Run from repo root:
    python kingdoms/tools/gen_ck4_assets.py
"""
import json
import os
import shutil
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import mcstructure_to_nbt as conv  # noqa: E402

MCADDON = r"C:\Users\toopo\Downloads\Chims_Knights_updated.mcaddon"
NS = "jaymoskingdoms"
RES = os.path.join(ROOT, "kingdoms", "src", "main", "resources")
ASSETS = os.path.join(RES, "assets", NS)
DATA = os.path.join(RES, "data", NS)
MC_DATA = os.path.join(RES, "data", "minecraft")


def own(name: str) -> str:
    return f"{NS}:{name}"


def write_json(path: str, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def merge_tag(path: str, values: list):
    existing = {"replace": False, "values": []}
    if os.path.exists(path):
        with open(path, "r", encoding="utf-8") as f:
            existing = json.load(f)
    vals = list(existing.get("values", []))
    for v in values:
        if v not in vals:
            vals.append(v)
    existing["values"] = vals
    write_json(path, existing)


def extract_png(z: zipfile.ZipFile, src: str, dst: str):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, "wb") as f:
        f.write(z.read(src))


def item_def(name: str, model: str):
    write_json(os.path.join(ASSETS, "items", f"{name}.json"), {
        "model": {"type": "minecraft:model", "model": model}
    })


def flat_item(name: str, tex: str = None):
    t = tex or f"{NS}:item/{name}"
    write_json(os.path.join(ASSETS, "models", "item", f"{name}.json"), {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": t},
    })
    item_def(name, f"{NS}:item/{name}")


def simple_loot(block_name: str, drop: str = None):
    write_json(os.path.join(DATA, "loot_table", "blocks", f"{block_name}.json"), {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "bonus_rolls": 0.0,
            "condition": {"type": "minecraft:survives_explosion"},
            "entries": [{"type": "minecraft:item", "name": drop or own(block_name)}],
        }],
        "random_sequence": own(f"blocks/{block_name}"),
    })


def extract_textures(z: zipfile.ZipFile):
    blk = lambda n: os.path.join(ASSETS, "textures", "block", n)
    itm = lambda n: os.path.join(ASSETS, "textures", "item", n)

    block_map = {
        "RP copy/textures/blocks/fir_log_side.png": "fir_log.png",
        "RP copy/textures/blocks/fir_log_top.png": "fir_log_top.png",
        "RP copy/textures/blocks/stripped_fir_log_side.png": "stripped_fir_log.png",
        "RP copy/textures/blocks/stripped_fir_log_top.png": "stripped_fir_log_top.png",
        "RP copy/textures/blocks/fir_planks.png": "fir_planks.png",
        "RP copy/textures/blocks/fir_door_top.png": "fir_door_top.png",
        "RP copy/textures/blocks/fir_door_bottom.png": "fir_door_bottom.png",
        "RP copy/textures/blocks/dark_bamboo_stem.png": "dark_bamboo_stem.png",
        "RP copy/textures/blocks/dark_bamboo_leaf.png": "dark_bamboo_leaf.png",
        "RP copy/textures/blocks/dark_bamboo_small_leaf.png": "dark_bamboo_small_leaf.png",
        "RP copy/textures/blocks/pampas_grass.png": "pampas_grass.png",
        "RP copy/textures/blocks/pampas_grass_tall_lower.png": "pampas_grass_tall_lower.png",
        "RP copy/textures/blocks/pampas_grass_tall_upper.png": "pampas_grass_tall_upper.png",
    }
    for src, dst_name in block_map.items():
        extract_png(z, src, blk(dst_name))

    item_map = {
        "RP copy/textures/items/fir_door.png": "fir_door.png",
        "RP copy/textures/items/dark_bamboo.png": "dark_bamboo.png",
        "RP copy/textures/items/bear_meat_raw.png": "raw_bear_meat.png",
        "RP copy/textures/items/bear_meat_cooked.png": "cooked_bear_meat.png",
    }
    for src, dst_name in item_map.items():
        extract_png(z, src, itm(dst_name))


def gen_fir_set():
    btex = lambda n: f"{NS}:block/{n}"
    bmdl = lambda n: f"{NS}:block/{n}"

    # Logs & wood (pillar)
    for name, side, end in (
        ("fir_log", "fir_log", "fir_log_top"),
        ("stripped_fir_log", "stripped_fir_log", "stripped_fir_log_top"),
        ("fir_wood", "fir_log", "fir_log"),
        ("stripped_fir_wood", "stripped_fir_log", "stripped_fir_log"),
    ):
        write_json(os.path.join(ASSETS, "models", "block", f"{name}.json"), {
            "parent": "minecraft:block/cube_column",
            "textures": {"end": btex(end), "side": btex(side)},
        })
        write_json(os.path.join(ASSETS, "models", "block", f"{name}_horizontal.json"), {
            "parent": "minecraft:block/cube_column_horizontal",
            "textures": {"end": btex(end), "side": btex(side)},
        })
        write_json(os.path.join(ASSETS, "blockstates", f"{name}.json"), {
            "variants": {
                "axis=x": {"model": bmdl(f"{name}_horizontal"), "x": 90, "y": 90},
                "axis=y": {"model": bmdl(name)},
                "axis=z": {"model": bmdl(f"{name}_horizontal"), "x": 90},
            }
        })
        item_def(name, bmdl(name))
        simple_loot(name)

    # Planks
    write_json(os.path.join(ASSETS, "models", "block", "fir_planks.json"), {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": btex("fir_planks")},
    })
    write_json(os.path.join(ASSETS, "blockstates", "fir_planks.json"), {
        "variants": {"": {"model": bmdl("fir_planks")}}
    })
    item_def("fir_planks", bmdl("fir_planks"))
    simple_loot("fir_planks")

    # Slab
    for suffix, parent in (("", "minecraft:block/slab"), ("_top", "minecraft:block/slab_top")):
        write_json(os.path.join(ASSETS, "models", "block", f"fir_slab{suffix}.json"), {
            "parent": parent,
            "textures": {"bottom": btex("fir_planks"), "side": btex("fir_planks"), "top": btex("fir_planks")},
        })
    write_json(os.path.join(ASSETS, "blockstates", "fir_slab.json"), {
        "variants": {
            "type=bottom": {"model": bmdl("fir_slab")},
            "type=double": {"model": bmdl("fir_planks")},
            "type=top": {"model": bmdl("fir_slab_top")},
        }
    })
    item_def("fir_slab", bmdl("fir_slab"))
    write_json(os.path.join(DATA, "loot_table", "blocks", "fir_slab.json"), {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "entries": [{
                "type": "minecraft:item",
                "name": own("fir_slab"),
                "modifier": [
                    {"type": "minecraft:set_count", "count": 2, "add": False,
                     "condition": {"type": "minecraft:match_block", "blocks": own("fir_slab"), "state": {"type": "double"}}},
                    {"type": "minecraft:explosion_decay"},
                ],
            }],
        }],
        "random_sequence": own("blocks/fir_slab"),
    })

    # Stairs
    for suffix, parent in (("", "minecraft:block/stairs"), ("_inner", "minecraft:block/inner_stairs"), ("_outer", "minecraft:block/outer_stairs")):
        write_json(os.path.join(ASSETS, "models", "block", f"fir_stairs{suffix}.json"), {
            "parent": parent,
            "textures": {"bottom": btex("fir_planks"), "side": btex("fir_planks"), "top": btex("fir_planks")},
        })
    stair_variants = {}
    rot_y = {"east": 0, "south": 90, "west": 180, "north": 270}
    for facing, y in rot_y.items():
        for half in ("bottom", "top"):
            x = 0 if half == "bottom" else 180
            for shape, suf, dy in (
                ("straight", "", 0),
                ("inner_left", "_inner", 270 if half == "bottom" else 0),
                ("inner_right", "_inner", 0 if half == "bottom" else 90),
                ("outer_left", "_outer", 270 if half == "bottom" else 0),
                ("outer_right", "_outer", 0 if half == "bottom" else 90),
            ):
                entry = {"model": bmdl(f"fir_stairs{suf}")}
                ry = (y + dy) % 360
                if x:
                    entry["x"] = x
                if ry:
                    entry["y"] = ry
                if x or ry:
                    entry["uvlock"] = True
                stair_variants[f"facing={facing},half={half},shape={shape}"] = entry
    write_json(os.path.join(ASSETS, "blockstates", "fir_stairs.json"), {"variants": stair_variants})
    item_def("fir_stairs", bmdl("fir_stairs"))
    simple_loot("fir_stairs")

    # Fence
    for suffix, parent in (("_post", "minecraft:block/fence_post"), ("_side", "minecraft:block/fence_side"), ("_inventory", "minecraft:block/fence_inventory")):
        write_json(os.path.join(ASSETS, "models", "block", f"fir_fence{suffix}.json"), {
            "parent": parent,
            "textures": {"texture": btex("fir_planks")},
        })
    write_json(os.path.join(ASSETS, "blockstates", "fir_fence.json"), {
        "multipart": [
            {"apply": {"model": bmdl("fir_fence_post")}},
            {"when": {"north": "true"}, "apply": {"model": bmdl("fir_fence_side"), "uvlock": True}},
            {"when": {"east": "true"}, "apply": {"model": bmdl("fir_fence_side"), "y": 90, "uvlock": True}},
            {"when": {"south": "true"}, "apply": {"model": bmdl("fir_fence_side"), "y": 180, "uvlock": True}},
            {"when": {"west": "true"}, "apply": {"model": bmdl("fir_fence_side"), "y": 270, "uvlock": True}},
        ]
    })
    item_def("fir_fence", bmdl("fir_fence_inventory"))
    simple_loot("fir_fence")

    # Fence Gate
    for suffix, parent in (
        ("", "minecraft:block/template_fence_gate"),
        ("_open", "minecraft:block/template_fence_gate_open"),
        ("_wall", "minecraft:block/template_fence_gate_wall"),
        ("_wall_open", "minecraft:block/template_fence_gate_wall_open"),
    ):
        write_json(os.path.join(ASSETS, "models", "block", f"fir_fence_gate{suffix}.json"), {
            "parent": parent,
            "textures": {"texture": btex("fir_planks")},
        })
    gate_variants = {}
    for facing, y in (("south", 0), ("west", 90), ("north", 180), ("east", 270)):
        for in_wall in ("false", "true"):
            for opened in ("false", "true"):
                suf = ("_wall" if in_wall == "true" else "") + ("_open" if opened == "true" else "")
                e = {"model": bmdl(f"fir_fence_gate{suf}"), "uvlock": True}
                if y:
                    e["y"] = y
                gate_variants[f"facing={facing},in_wall={in_wall},open={opened}"] = e
    write_json(os.path.join(ASSETS, "blockstates", "fir_fence_gate.json"), {"variants": gate_variants})
    item_def("fir_fence_gate", bmdl("fir_fence_gate"))
    simple_loot("fir_fence_gate")

    # Door
    for part, parent in (
        ("bottom_left", "minecraft:block/door_bottom_left"),
        ("bottom_left_open", "minecraft:block/door_bottom_left_open"),
        ("bottom_right", "minecraft:block/door_bottom_right"),
        ("bottom_right_open", "minecraft:block/door_bottom_right_open"),
        ("top_left", "minecraft:block/door_top_left"),
        ("top_left_open", "minecraft:block/door_top_left_open"),
        ("top_right", "minecraft:block/door_top_right"),
        ("top_right_open", "minecraft:block/door_top_right_open"),
    ):
        write_json(os.path.join(ASSETS, "models", "block", f"fir_door_{part}.json"), {
            "parent": parent,
            "textures": {"bottom": btex("fir_door_bottom"), "top": btex("fir_door_top")},
        })
    door_variants = {}
    for facing, y in (("east", 0), ("south", 90), ("west", 180), ("north", 270)):
        for half, hname in (("lower", "bottom"), ("upper", "top")):
            for hinge in ("left", "right"):
                for opened in ("false", "true"):
                    dy = 0 if opened == "false" else (90 if hinge == "left" else 270)
                    ry = (y + dy) % 360
                    suf = f"{hname}_{hinge}" + ("_open" if opened == "true" else "")
                    e = {"model": bmdl(f"fir_door_{suf}")}
                    if ry:
                        e["y"] = ry
                    door_variants[f"facing={facing},half={half},hinge={hinge},open={opened}"] = e
    write_json(os.path.join(ASSETS, "blockstates", "fir_door.json"), {"variants": door_variants})
    flat_item("fir_door")
    write_json(os.path.join(DATA, "loot_table", "blocks", "fir_door.json"), {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "condition": {"type": "minecraft:survives_explosion"},
            "entries": [{
                "type": "minecraft:item",
                "name": own("fir_door"),
                "condition": {"type": "minecraft:match_block", "blocks": own("fir_door"), "state": {"half": "lower"}},
            }],
        }],
        "random_sequence": own("blocks/fir_door"),
    })

    # Recipes
    rdir = os.path.join(DATA, "recipe")
    write_json(os.path.join(rdir, "fir_planks.json"), {
        "type": "minecraft:crafting_shapeless", "category": "building", "group": "planks",
        "ingredients": [f"#{own('fir_logs')}"],
        "result": {"id": own("fir_planks"), "count": 4},
    })
    write_json(os.path.join(rdir, "fir_wood.json"), {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "bark",
        "pattern": ["##", "##"], "key": {"#": own("fir_log")},
        "result": {"id": own("fir_wood"), "count": 3},
    })
    write_json(os.path.join(rdir, "stripped_fir_wood.json"), {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "bark",
        "pattern": ["##", "##"], "key": {"#": own("stripped_fir_log")},
        "result": {"id": own("stripped_fir_wood"), "count": 3},
    })
    write_json(os.path.join(rdir, "fir_slab.json"), {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "wooden_slab",
        "pattern": ["###"], "key": {"#": own("fir_planks")},
        "result": {"id": own("fir_slab"), "count": 6},
    })
    write_json(os.path.join(rdir, "fir_stairs.json"), {
        "type": "minecraft:crafting_shaped", "category": "building", "group": "wooden_stairs",
        "pattern": ["#  ", "## ", "###"], "key": {"#": own("fir_planks")},
        "result": {"id": own("fir_stairs"), "count": 4},
    })
    write_json(os.path.join(rdir, "fir_fence.json"), {
        "type": "minecraft:crafting_shaped", "category": "misc", "group": "wooden_fence",
        "pattern": ["W#W", "W#W"], "key": {"W": own("fir_planks"), "#": "minecraft:stick"},
        "result": {"id": own("fir_fence"), "count": 3},
    })
    write_json(os.path.join(rdir, "fir_fence_gate.json"), {
        "type": "minecraft:crafting_shaped", "category": "redstone", "group": "wooden_fence_gate",
        "pattern": ["#W#", "#W#"], "key": {"W": own("fir_planks"), "#": "minecraft:stick"},
        "result": {"id": own("fir_fence_gate"), "count": 1},
    })
    write_json(os.path.join(rdir, "fir_door.json"), {
        "type": "minecraft:crafting_shaped", "category": "redstone", "group": "wooden_door",
        "pattern": ["##", "##", "##"], "key": {"#": own("fir_planks")},
        "result": {"id": own("fir_door"), "count": 3},
    })

    # Tags
    fir_logs = [own("fir_log"), own("fir_wood"), own("stripped_fir_log"), own("stripped_fir_wood")]
    for kind in ("block", "item"):
        write_json(os.path.join(DATA, "tags", kind, "fir_logs.json"), {"replace": False, "values": fir_logs})
        merge_tag(os.path.join(MC_DATA, "tags", kind, "logs_that_burn.json"), [f"#{own('fir_logs')}"])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "planks.json"), [own("fir_planks")])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "wooden_slabs.json"), [own("fir_slab")])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "wooden_stairs.json"), [own("fir_stairs")])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "wooden_fences.json"), [own("fir_fence")])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "fence_gates.json"), [own("fir_fence_gate")])
        merge_tag(os.path.join(MC_DATA, "tags", kind, "wooden_doors.json"), [own("fir_door")])
    merge_tag(os.path.join(MC_DATA, "tags", "block", "mineable", "axe.json"),
              fir_logs + [own("fir_planks"), own("fir_slab"), own("fir_stairs"), own("fir_fence"), own("fir_fence_gate"), own("fir_door"), own("dark_bamboo")])


def gen_plants():
    btex = lambda n: f"{NS}:block/{n}"
    bmdl = lambda n: f"{NS}:block/{n}"

    # Dark bamboo: stem + optional small/large crossed leaves
    stem_el = {
        "from": [6.5, 0, 6.5], "to": [9.5, 16, 9.5],
        "faces": {
            "north": {"uv": [0, 0, 3, 16], "texture": "#stem"},
            "east": {"uv": [3, 0, 6, 16], "texture": "#stem"},
            "south": {"uv": [6, 0, 9, 16], "texture": "#stem"},
            "west": {"uv": [9, 0, 12, 16], "texture": "#stem"},
            "up": {"uv": [12, 0, 15, 3], "texture": "#stem", "cullface": "up"},
            "down": {"uv": [12, 3, 15, 6], "texture": "#stem", "cullface": "down"},
        },
    }
    leaf_els = [
        {"from": [0, 0, 8], "to": [16, 16, 8], "shade": False, "rotation": {"origin": [8, 8, 8], "axis": "y", "angle": 45, "rescale": True},
         "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#leaf"}, "south": {"uv": [0, 0, 16, 16], "texture": "#leaf"}}},
        {"from": [8, 0, 0], "to": [8, 16, 16], "shade": False, "rotation": {"origin": [8, 8, 8], "axis": "y", "angle": 45, "rescale": True},
         "faces": {"east": {"uv": [0, 0, 16, 16], "texture": "#leaf"}, "west": {"uv": [0, 0, 16, 16], "texture": "#leaf"}}},
    ]
    write_json(os.path.join(ASSETS, "models", "block", "dark_bamboo.json"), {
        "parent": "minecraft:block/block",
        "textures": {"stem": btex("dark_bamboo_stem"), "particle": btex("dark_bamboo_stem")},
        "elements": [stem_el],
    })
    for ltype, ltex in (("small", "dark_bamboo_small_leaf"), ("large", "dark_bamboo_leaf")):
        write_json(os.path.join(ASSETS, "models", "block", f"dark_bamboo_{ltype}.json"), {
            "parent": "minecraft:block/block",
            "textures": {"stem": btex("dark_bamboo_stem"), "leaf": btex(ltex), "particle": btex("dark_bamboo_stem")},
            "elements": [stem_el] + leaf_els,
        })
    write_json(os.path.join(ASSETS, "blockstates", "dark_bamboo.json"), {
        "variants": {
            "leaves=none": {"model": bmdl("dark_bamboo")},
            "leaves=small": {"model": bmdl("dark_bamboo_small")},
            "leaves=large": {"model": bmdl("dark_bamboo_large")},
        }
    })
    flat_item("dark_bamboo")
    simple_loot("dark_bamboo")

    # Pampas grass (1-block)
    write_json(os.path.join(ASSETS, "models", "block", "pampas_grass.json"), {
        "parent": "minecraft:block/cross",
        "textures": {"cross": btex("pampas_grass")},
    })
    write_json(os.path.join(ASSETS, "blockstates", "pampas_grass.json"), {
        "variants": {"": {"model": bmdl("pampas_grass")}}
    })
    flat_item("pampas_grass", btex("pampas_grass"))
    simple_loot("pampas_grass")

    # Tall pampas grass (DoublePlantBlock)
    for half in ("lower", "upper"):
        write_json(os.path.join(ASSETS, "models", "block", f"tall_pampas_grass_{half}.json"), {
            "parent": "minecraft:block/cross",
            "textures": {"cross": btex(f"pampas_grass_tall_{half}")},
        })
    write_json(os.path.join(ASSETS, "blockstates", "tall_pampas_grass.json"), {
        "variants": {
            "half=lower": {"model": bmdl("tall_pampas_grass_lower")},
            "half=upper": {"model": bmdl("tall_pampas_grass_upper")},
        }
    })
    flat_item("tall_pampas_grass", btex("pampas_grass_tall_upper"))
    write_json(os.path.join(DATA, "loot_table", "blocks", "tall_pampas_grass.json"), {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "condition": {"type": "minecraft:survives_explosion"},
            "entries": [{
                "type": "minecraft:item",
                "name": own("tall_pampas_grass"),
                "condition": {"type": "minecraft:match_block", "blocks": own("tall_pampas_grass"), "state": {"half": "lower"}},
            }],
        }],
        "random_sequence": own("blocks/tall_pampas_grass"),
    })
    merge_tag(os.path.join(MC_DATA, "tags", "block", "sword_efficient.json"),
              [own("pampas_grass"), own("tall_pampas_grass"), own("dark_bamboo")])


def gen_bear_and_meat(z: zipfile.ZipFile):
    # Bear meat items & cooking recipes
    flat_item("raw_bear_meat")
    flat_item("cooked_bear_meat")
    rdir = os.path.join(DATA, "recipe")
    for kind, suffix, time in (("smelting", "smelting", 200), ("smoking", "smoking", 100), ("campfire_cooking", "campfire", 600)):
        write_json(os.path.join(rdir, f"cooked_bear_meat_{suffix}.json"), {
            "type": f"minecraft:{kind}",
            "category": "food",
            "cookingtime": time,
            "experience": 0.35,
            "ingredient": own("raw_bear_meat"),
            "result": {"id": own("cooked_bear_meat")},
        })

    # Great Bear GeckoLib 5 model, animations, texture, spawn egg, loot table
    extract_png(z, "RP copy/textures/entity/bear/black_bear.png",
                os.path.join(ASSETS, "textures", "entity", "great_bear.png"))

    geo = json.loads(z.read("RP copy/models/entity/black_bear.geo.json").decode("utf-8"))
    write_json(os.path.join(ASSETS, "geckolib", "models", "entity", "great_bear.geo.json"), geo)

    raw_anim = json.loads(z.read("RP copy/animations/black_bear.animation.json").decode("utf-8"))
    clean_anims = {}
    for k, v in raw_anim.get("animations", {}).items():
        short = k.split(".")[-1]
        # Convert "post" -> "vector" for cleanest GeckoLib 5 compatibility
        anim_copy = json.loads(json.dumps(v))
        if short in ("attack", "roar"):
            anim_copy["loop"] = False
        for bone in anim_copy.get("bones", {}).values():
            for channel in ("rotation", "position", "scale"):
                ch = bone.get(channel)
                if isinstance(ch, dict):
                    for ts, kf in list(ch.items()):
                        if isinstance(kf, dict) and "post" in kf and "vector" not in kf:
                            kf["vector"] = kf.pop("post")
        clean_anims[short] = anim_copy
    write_json(os.path.join(ASSETS, "geckolib", "animations", "entity", "great_bear.animation.json"), {
        "format_version": "1.8.0",
        "animations": clean_anims,
    })

    # Spawn egg item definition (standard vanilla spawn egg template)
    write_json(os.path.join(ASSETS, "models", "item", "great_bear_spawn_egg.json"), {
        "parent": "minecraft:item/template_spawn_egg"
    })
    write_json(os.path.join(ASSETS, "items", "great_bear_spawn_egg.json"), {
        "model": {
            "type": "minecraft:model",
            "model": f"{NS}:item/great_bear_spawn_egg",
            "tints": [
                {"type": "minecraft:constant", "value": 0x26201C},
                {"type": "minecraft:constant", "value": 0x6E5542},
            ],
        }
    })

    # Great Bear entity loot table (drops raw bear meat, cooked if on fire)
    write_json(os.path.join(DATA, "loot_table", "entities", "great_bear.json"), {
        "type": "minecraft:entity",
        "pools": [{
            "rolls": 1,
            "entries": [{
                "type": "minecraft:item",
                "name": own("raw_bear_meat"),
                "modifier": [
                    {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 2, "max": 4}},
                    {"type": "minecraft:furnace_smelt", "condition":
                        {"type": "minecraft:entity_properties", "entity": "this", "predicate": {"minecraft:flags": {"is_on_fire": True}}}},
                    {"type": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting",
                     "count": {"type": "minecraft:uniform", "min": 0, "max": 1}},
                ],
            }],
        }],
        "random_sequence": own("entities/great_bear"),
    })


def gen_war_horse_coats():
    """Copy destrier-layout horse coats for Breed.CLAN_CHARGER so BreedHorseModel draws every coat cleanly."""
    src_dir = os.path.join(ASSETS, "textures", "entity", "breed_horse", "destrier")
    dst_dir = os.path.join(ASSETS, "textures", "entity", "breed_horse", "clan_charger")
    os.makedirs(dst_dir, exist_ok=True)
    coat_map = {
        "obsidian.png": "black.png",
        "dark_bay.png": "dark_bay.png",
        "chestnut.png": "liver_chestnut.png",
        "iron_grey.png": "iron_grey.png",
        "blaze_black.png": "blaze_black.png",
        "blood_roan.png": "blood_roan.png",
    }
    for dst_name, src_name in coat_map.items():
        shutil.copyfile(os.path.join(src_dir, src_name), os.path.join(dst_dir, dst_name))


def convert_ck4_structures(z: zipfile.ZipFile):
    """Convert ck-4 natural .mcstructure templates (trees, bushes, rocks, fallen logs) into Java .nbt."""
    entries = [
        ("BP/structures/fir_tree_01.mcstructure", "ck4/fir_tree_01.nbt", True),
        ("BP/structures/fir_tree_02.mcstructure", "ck4/fir_tree_02.nbt", True),
        ("BP/structures/fir_tree_03.mcstructure", "ck4/fir_tree_03.nbt", True),
        ("BP/structures/fir_tree_04.mcstructure", "ck4/fir_tree_04.nbt", True),
        ("BP/structures/fir_tree_05.mcstructure", "ck4/fir_tree_05.nbt", True),
        ("BP/structures/fir_tree_06.mcstructure", "ck4/fir_tree_06.nbt", True),
        ("BP/structures/fir_tree_07.mcstructure", "ck4/fir_tree_07.nbt", True),
        ("BP/structures/fir_tree_08.mcstructure", "ck4/fir_tree_08.nbt", True),
        ("BP/structures/larch_tree_01.mcstructure", "ck4/larch_tree_01.nbt", True),
        ("BP/structures/larch_tree_02.mcstructure", "ck4/larch_tree_02.nbt", True),
        ("BP/structures/larch_tree_03.mcstructure", "ck4/larch_tree_03.nbt", True),
        ("BP/structures/larch_tree_04.mcstructure", "ck4/larch_tree_04.nbt", True),
        ("BP/structures/larch_tree_05.mcstructure", "ck4/larch_tree_05.nbt", True),
        ("BP/structures/larch_tree_06.mcstructure", "ck4/larch_tree_06.nbt", True),
        ("BP/structures/pine_tree_01.mcstructure", "ck4/pine_tree_01.nbt", True),
        ("BP/structures/bush1.mcstructure", "ck4/bush1.nbt", True),
        ("BP/structures/bush2.mcstructure", "ck4/bush2.nbt", True),
        ("BP/structures/bush3.mcstructure", "ck4/bush3.nbt", True),
        ("BP/structures/forest_bush1.mcstructure", "ck4/forest_bush1.nbt", True),
        ("BP/structures/forest_bush2.mcstructure", "ck4/forest_bush2.nbt", True),
        ("BP/structures/forest_bush3.mcstructure", "ck4/forest_bush3.nbt", True),
        ("BP/structures/rock1.mcstructure", "ck4/rock1.nbt", False),
        ("BP/structures/rock2.mcstructure", "ck4/rock2.nbt", False),
        ("BP/structures/rock3.mcstructure", "ck4/rock3.nbt", False),
        ("BP/structures/fallen_log_small.mcstructure", "ck4/fallen_log_small.nbt", False),
        ("BP/structures/fallen_log_medium.mcstructure", "ck4/fallen_log_medium.nbt", False),
        ("BP/structures/fallen_log_large.mcstructure", "ck4/fallen_log_large.nbt", False),
    ]
    for src, rel_out, natural_leaves in entries:
        out_path = os.path.join(DATA, "structure", rel_out)
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        nbt_bytes = conv.convert_bytes(z.read(src), keep_air=False, persistent_leaves=not natural_leaves)
        with open(out_path, "wb") as f:
            f.write(nbt_bytes)
    return len(entries)


def gen_worldgen():
    fdir = os.path.join(DATA, "worldgen", "feature")
    pdir = os.path.join(DATA, "worldgen", "placed_feature")
    bdir = os.path.join(DATA, "worldgen", "biome")

    # Template features (using BlossomTemplateFeature)
    template_features = {
        "ck4_fir_tree": ([own(f"ck4/fir_tree_0{i}") for i in range(1, 9)], 0, True),
        "ck4_larch_tree": ([own(f"ck4/larch_tree_0{i}") for i in range(1, 7)] + [own("ck4/pine_tree_01")], 0, True),
        "ck4_meadow_bush": ([own(f"ck4/bush{i}") for i in range(1, 4)], 0, False),
        "ck4_forest_bush": ([own(f"ck4/forest_bush{i}") for i in range(1, 4)], 0, False),
        "ck4_mossy_rock": ([own(f"ck4/rock{i}") for i in range(1, 4)], -1, False),
        "ck4_fallen_log": ([own("ck4/fallen_log_small"), own("ck4/fallen_log_medium"), own("ck4/fallen_log_large")], 0, False),
    }
    for name, (templates, y_off, clear_above) in template_features.items():
        write_json(os.path.join(fdir, f"{name}.json"), {
            "type": own("blossom_template"),
            "templates": templates,
            "y_offset": y_off,
            "require_soil": True,
        })

    # Plant & bamboo features
    write_json(os.path.join(fdir, "ck4_pampas_grass.json"), {"type": "minecraft:simple_block", "to_place": {"id": own("pampas_grass")}})
    write_json(os.path.join(fdir, "ck4_tall_pampas_grass.json"), {
        "type": "minecraft:simple_block", "to_place": {"id": own("tall_pampas_grass"), "properties": {"half": "lower"}},
    })
    write_json(os.path.join(fdir, "ck4_dark_bamboo_stalk.json"), {
        "type": "minecraft:block_column",
        "allowed_placement": {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"},
        "direction": "up",
        "prioritize_tip": True,
        "layers": [
            {"height": {"type": "minecraft:uniform", "min_inclusive": 5, "max_inclusive": 11},
             "provider": {"id": own("dark_bamboo"), "properties": {"leaves": "none"}}},
            {"height": 1, "provider": {"id": own("dark_bamboo"), "properties": {"leaves": "small"}}},
            {"height": 2, "provider": {"id": own("dark_bamboo"), "properties": {"leaves": "large"}}},
        ],
    })

    # Placed features
    sq = {"type": "minecraft:in_square"}
    bm = {"type": "minecraft:biome"}
    surf = {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"}
    motion = {"type": "minecraft:heightmap", "heightmap": "MOTION_BLOCKING_NO_LEAVES"}
    dry = {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0}

    def patch(tries, xz):
        """Vanilla's grass patch: so many tries scattered round each spot, wherever there's air."""
        def spread(n):
            return {"type": "minecraft:trapezoid", "max": n, "min": -n, "plateau": 0}
        return [{"type": "minecraft:count", "count": tries}, {"type": "minecraft:offset", "x": spread(xz), "y": spread(3), "z": spread(xz)},
                {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"}}]

    placed = {
        "ck4_fir_trees": (own("ck4_fir_tree"), [{"type": "minecraft:count", "count": 5}, sq, dry, motion, bm]),
        "ck4_fir_trees_sparse": (own("ck4_fir_tree"), [{"type": "minecraft:rarity_filter", "chance": 4}, sq, dry, motion, bm]),
        "ck4_larch_trees": (own("ck4_larch_tree"), [{"type": "minecraft:count", "count": 5}, sq, dry, motion, bm]),
        "ck4_meadow_bushes": (own("ck4_meadow_bush"), [{"type": "minecraft:rarity_filter", "chance": 3}, sq, dry, motion, bm]),
        "ck4_forest_bushes": (own("ck4_forest_bush"), [{"type": "minecraft:count", "count": 2}, sq, dry, motion, bm]),
        # (the maples and ginkgos BlossomWilds adds to vanilla's biomes from code, under names of their own: the game puts what code
        # adds after a biome's own list, so one feature in both ways goes in two orders and no land generates)
        "ck4_maples": (own("maple"), [{"type": "jaymoskingdoms:on_mohknee"}, {"type": "minecraft:rarity_filter", "chance": 3}, {"type": "minecraft:count", "count": 2}, {"type": "minecraft:in_square"}, {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0}, {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR"}, {"type": "minecraft:biome"}, {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:would_survive", "state": "jaymoskingdoms:maple_sapling"}}]),
        "ck4_ginkgos": (own("ginkgo"), [{"type": "jaymoskingdoms:on_mohknee"}, {"type": "minecraft:rarity_filter", "chance": 5}, {"type": "minecraft:count", "count": 2}, {"type": "minecraft:in_square"}, {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0}, {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR"}, {"type": "minecraft:biome"}, {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:would_survive", "state": "jaymoskingdoms:ginkgo_sapling"}}]),
        "ck4_mossy_rocks": (own("ck4_mossy_rock"), [{"type": "minecraft:rarity_filter", "chance": 4}, sq, dry, motion, bm]),
        "ck4_fallen_logs": (own("ck4_fallen_log"), [{"type": "minecraft:rarity_filter", "chance": 5}, sq, dry, motion, bm]),
        "ck4_pampas_dense": (own("ck4_pampas_grass"), [{"type": "minecraft:count", "count": 8}, sq, surf, bm] + patch(48, 7)),
        "ck4_tall_pampas_dense": (own("ck4_tall_pampas_grass"), [{"type": "minecraft:count", "count": 5}, sq, surf, bm] + patch(36, 6)),
        "ck4_dark_bamboo_thicket": (own("ck4_dark_bamboo_stalk"), [
            {"type": "minecraft:count", "count": 28}, sq, dry, motion,
            {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:matching_block_tag", "tag": "minecraft:dirt", "offset": [0, -1, 0]}},
            bm,
        ]),
        "ck4_spider_lilies_dense": (own("red_spider_lily"), [
            {"type": "minecraft:count", "count": 18}, sq, surf,
            {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:all_of", "predicates": [
                {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"},
                {"type": "minecraft:matching_block_tag", "tag": "minecraft:dirt", "offset": [0, -1, 0]},
            ]}},
            bm,
        ]),
    }
    for name, (feat, rules) in placed.items():
        write_json(os.path.join(pdir, f"{name}.json"), {"feature": feat, "placement": rules})

    # Base Overworld ore / cave / spring lists (matches steam_valley.json)
    ores = [
        "minecraft:ore_dirt", "minecraft:ore_gravel", "minecraft:ore_granite_upper", "minecraft:ore_granite_lower",
        "minecraft:ore_diorite_upper", "minecraft:ore_diorite_lower", "minecraft:ore_andesite_upper", "minecraft:ore_andesite_lower",
        "minecraft:ore_tuff", "minecraft:ore_coal_upper", "minecraft:ore_coal_lower", "minecraft:ore_iron_upper",
        "minecraft:ore_iron_middle", "minecraft:ore_iron_small", "minecraft:ore_gold", "minecraft:ore_gold_lower",
        "minecraft:ore_redstone", "minecraft:ore_redstone_lower", "minecraft:ore_diamond", "minecraft:ore_diamond_medium",
        "minecraft:ore_diamond_large", "minecraft:ore_diamond_buried", "minecraft:ore_lapis", "minecraft:ore_lapis_buried",
        "minecraft:ore_copper", "minecraft:disk_sand", "minecraft:disk_clay", "minecraft:disk_gravel",
    ]

    def make_biome(temp, downfall, sky, water, water_fog, grass, foliage, veg_features, creatures):
        return {
            "attributes": {
                "minecraft:gameplay/natural_mob_spawns": {
                    "argument": {
                        "spawn_costs": {},
                        "spawns_by_category": {
                            "ambient": [{"type": "minecraft:bat", "count": 8, "weight": 10}],
                            "creature": creatures,
                            "monster": [
                                {"type": "minecraft:spider", "count": 4, "weight": 100},
                                {"type": "minecraft:zombie", "count": 4, "weight": 95},
                                {"type": "minecraft:zombie_villager", "count": 1, "weight": 5},
                                {"type": "minecraft:skeleton", "count": 4, "weight": 100},
                                {"type": "minecraft:creeper", "count": 4, "weight": 100},
                                {"type": "minecraft:slime", "count": 4, "weight": 100},
                                {"type": "minecraft:enderman", "count": {"type": "minecraft:uniform", "min_inclusive": 1, "max_inclusive": 4}, "weight": 10},
                                {"type": "minecraft:witch", "count": 1, "weight": 5},
                            ],
                            "underground_water_creature": [
                                {"type": "minecraft:glow_squid", "count": {"type": "minecraft:uniform", "min_inclusive": 4, "max_inclusive": 6}, "weight": 10}
                            ],
                        },
                    },
                    "modifier": "overlay",
                },
                "minecraft:visual/sky_color": sky,
                "minecraft:visual/water_fog_color": water_fog,
            },
            "carvers": ["minecraft:cave", "minecraft:cave_extra_underground", "minecraft:canyon"],
            "downfall": downfall,
            "effects": {"grass_color": grass, "foliage_color": foliage, "water_color": water},
            "features": [
                [],
                ["minecraft:lake_lava_underground", "minecraft:lake_lava_surface"],
                ["minecraft:amethyst_geode"],
                ["minecraft:monster_room", "minecraft:monster_room_deep"],
                [],
                [],
                ores,
                [],
                ["minecraft:spring_water", "minecraft:spring_lava"],
                ["minecraft:glow_lichen"] + veg_features,
                ["minecraft:freeze_top_layer"],
            ],
            "has_precipitation": True,
            "temperature": temp,
        }

    std_animals = [
        {"type": "minecraft:sheep", "count": 4, "weight": 10},
        {"type": "minecraft:pig", "count": 4, "weight": 8},
        {"type": "minecraft:chicken", "count": 4, "weight": 8},
        {"type": "minecraft:cow", "count": 4, "weight": 8},
    ]
    horse_animals = std_animals + [{"type": "minecraft:horse", "count": 4, "weight": 8}]

    biomes = {
        "banner_meadows": make_biome(
            0.7, 0.55, "#7ea8ff", "#3f76e4", "#050533", "#7db556", "#66a344",
            [own("ck4_fir_trees_sparse"), own("ck4_meadow_bushes"),
             own("ck4_maples"), own("ck4_ginkgos"), own("ck4_mossy_rocks"),
             "minecraft:flower_plains", "minecraft:patch_grass_plain", "minecraft:patch_pumpkin"],
            horse_animals,
        ),
        "plume_plains": make_biome(
            0.8, 0.35, "#8ab4f8", "#3f76e4", "#050533", "#b8aa5e", "#9b964c",
            [own("ck4_pampas_dense"), own("ck4_tall_pampas_dense"), own("ck4_meadow_bushes"),
             "minecraft:patch_grass_plain", "minecraft:patch_pumpkin"],
            horse_animals,
        ),
        "high_fir_woods": make_biome(
            0.45, 0.9, "#78a0e8", "#366c9e", "#081c2e", "#5b8f4e", "#46753d",
            [own("ck4_fir_trees"), own("ck4_forest_bushes"), own("ck4_fallen_logs"), own("ck4_mossy_rocks"),
             "minecraft:patch_large_fern", "minecraft:patch_grass_taiga_2", "minecraft:brown_mushroom_taiga",
             "minecraft:red_mushroom_taiga", "minecraft:patch_berry_common"],
            std_animals + [{"type": "minecraft:fox", "count": 2, "weight": 6}],
        ),
        "rimeleaf_woods": make_biome(
            0.12, 0.85, "#8ea8d4", "#395e8a", "#0b1a2e", "#6f9674", "#5c7d61",
            [own("ck4_larch_trees"), own("ck4_fallen_logs"), own("ck4_mossy_rocks"),
             "minecraft:patch_large_fern", "minecraft:patch_grass_taiga_2", "minecraft:brown_mushroom_taiga",
             "minecraft:red_mushroom_taiga", "minecraft:patch_berry_common"],
            std_animals + [{"type": "minecraft:fox", "count": 2, "weight": 6}],
        ),
        "spider_lily_vale": make_biome(
            0.6, 0.9, "#7ea3d9", "#3b6e8c", "#0a1f2b", "#5c8c4a", "#4e7a3f",
            [own("ck4_dark_bamboo_thicket"), own("ck4_spider_lilies_dense"), own("ck4_forest_bushes"),
             own("ck4_maples"), own("ck4_mossy_rocks"),
             "minecraft:patch_large_fern", "minecraft:patch_grass_forest", "minecraft:brown_mushroom_normal", "minecraft:red_mushroom_normal"],
            std_animals,
        ),
    }
    for bname, bobj in biomes.items():
        write_json(os.path.join(bdir, f"{bname}.json"), bobj)

    # Biome tags
    all_five = [own(b) for b in biomes]
    merge_tag(os.path.join(MC_DATA, "tags", "worldgen", "biome", "is_overworld.json"), all_five)
    merge_tag(os.path.join(MC_DATA, "tags", "worldgen", "biome", "is_forest.json"),
              [own("high_fir_woods"), own("rimeleaf_woods"), own("spider_lily_vale")])
    merge_tag(os.path.join(MC_DATA, "tags", "worldgen", "biome", "is_taiga.json"),
              [own("high_fir_woods"), own("rimeleaf_woods")])
    write_json(os.path.join(DATA, "tags", "worldgen", "biome", "mohknee_ck4.json"), {
        "replace": False, "values": all_five
    })


def gen_lang():
    lang = {
        "block.jaymoskingdoms.fir_log": "Fir Log",
        "block.jaymoskingdoms.fir_wood": "Fir Wood",
        "block.jaymoskingdoms.stripped_fir_log": "Stripped Fir Log",
        "block.jaymoskingdoms.stripped_fir_wood": "Stripped Fir Wood",
        "block.jaymoskingdoms.fir_planks": "Fir Planks",
        "block.jaymoskingdoms.fir_slab": "Fir Slab",
        "block.jaymoskingdoms.fir_stairs": "Fir Stairs",
        "block.jaymoskingdoms.fir_fence": "Fir Fence",
        "block.jaymoskingdoms.fir_fence_gate": "Fir Fence Gate",
        "block.jaymoskingdoms.fir_door": "Fir Door",
        "block.jaymoskingdoms.dark_bamboo": "Dark Bamboo",
        "block.jaymoskingdoms.pampas_grass": "Pampas Grass",
        "block.jaymoskingdoms.tall_pampas_grass": "Tall Pampas Grass",
        "item.jaymoskingdoms.raw_bear_meat": "Raw Bear Meat",
        "item.jaymoskingdoms.cooked_bear_meat": "Cooked Bear Meat",
        "item.jaymoskingdoms.great_bear_spawn_egg": "Great Bear Spawn Egg",
        "entity.jaymoskingdoms.great_bear": "Great Bear",
        "biome.jaymoskingdoms.banner_meadows": "Banner Meadows",
        "biome.jaymoskingdoms.plume_plains": "Plume Plains",
        "biome.jaymoskingdoms.high_fir_woods": "High Fir Woods",
        "biome.jaymoskingdoms.rimeleaf_woods": "Rimeleaf Woods",
        "biome.jaymoskingdoms.spider_lily_vale": "Spider-Lily Vale",
        "breed.jaymoskingdoms.clan_charger": "Blossom Charger",
        "gift.jaymoskingdoms.clan_charger": "Sure Footing",
        "gift.jaymoskingdoms.clan_charger.1": "Keeps its pace through brush and tall grass, and holds steady against blows.",
        "gift.jaymoskingdoms.clan_charger.2": "Faster on Mohknee's hills and harder to unseat at a charge.",
    }
    write_json(os.path.join(ASSETS, "lang", "parts", "ck4_mohknee.json"), lang)


def main():
    with zipfile.ZipFile(MCADDON) as z:
        extract_textures(z)
        gen_fir_set()
        gen_plants()
        gen_bear_and_meat(z)
        gen_war_horse_coats()
        n_struct = convert_ck4_structures(z)
        gen_worldgen()
        gen_lang()
    print(f"ck-4 assets generated: 13 blocks, 2 meats, 1 great bear, 6 charger coats, {n_struct} natural .nbt templates, 5 Mohknee biomes.")


if __name__ == "__main__":
    main()

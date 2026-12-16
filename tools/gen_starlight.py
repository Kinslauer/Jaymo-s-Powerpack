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
  and leaves and sapling, the Starlight Portal, the Orb of Prophecy that lights it, the Starlight Forest;
  the climate map and its biomes; the lunar, northland and scarlet woods; the ground plants;
  the stone families, ice and ores, and the permafrost biomes (their ores and spikes from upstream's own features).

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
    # the coloured lunar leaves of the dense forest
    "cyan_lunar_leaves": (("leaves", "lunar_sapling"), "hoe", ["block/leaves", "item/leaves"]),
    "purple_lunar_leaves": (("leaves", "lunar_sapling"), "hoe", ["block/leaves", "item/leaves"]),
    # the shores' and the desert's sand, and the seas' gravel
    "twilight_sand": ("self", "shovel", ["block/sand", "item/sand"]),
    "twilight_sandstone": ("self", "pickaxe", []),
    "twilight_sandstone_slab": ("slab", "pickaxe", ["block/slabs", "item/slabs"]),
    "twilight_sandstone_stairs": ("self", "pickaxe", ["block/stairs", "item/stairs"]),
    "twilight_sandstone_wall": ("self", "pickaxe", ["block/walls", "item/walls"]),
    "cut_twilight_sandstone": ("self", "pickaxe", []),
    "cut_twilight_sandstone_slab": ("slab", "pickaxe", ["block/slabs", "item/slabs"]),
    "cut_twilight_sandstone_stairs": ("self", "pickaxe", ["block/stairs", "item/stairs"]),
    "cut_twilight_sandstone_wall": ("self", "pickaxe", ["block/walls", "item/walls"]),
    "chiseled_twilight_sandstone": ("self", "pickaxe", []),
    "dusted_gravel": (("gravel", "dusted_gravel"), "shovel", []),
    "mossy_dusted_gravel": (("gravel", "dusted_gravel"), "shovel", []),
    "glowing_mossy_dusted_gravel": (("gravel", "dusted_gravel"), "shovel", []),
    "dusted_bricks": ("self", "pickaxe", []),
    "dusted_brick_slab": ("slab", "pickaxe", ["block/slabs", "item/slabs"]),
    "dusted_brick_stairs": ("self", "pickaxe", ["block/stairs", "item/stairs"]),
    "dusted_brick_wall": ("self", "pickaxe", ["block/walls", "item/walls"]),
}
# The Starlight's woods: wood -> its sapling. Each has the full set below (lunar's logs, planks, leaves and sapling are above).
WOODS = {"lunar": "lunar_sapling", "northland": "northland_sapling", "scarlet": "scarlet_sapling", "torreya": "torreya_sapling",
         "banyin": "banyin_sapling"}
LOGS = ["block/logs", "block/logs_that_burn", "item/logs", "item/logs_that_burn"]
for _w in WOODS:
    BLOCKS.setdefault(_w + "_log", ("self", "axe", list(LOGS)))
    BLOCKS.setdefault(_w + "_wood", ("self", "axe", list(LOGS)))
    BLOCKS.setdefault("stripped_%s_log" % _w, ("self", "axe", list(LOGS)))
    BLOCKS.setdefault("stripped_%s_wood" % _w, ("self", "axe", list(LOGS)))
    BLOCKS.setdefault(_w + "_planks", ("self", "axe", ["block/planks", "item/planks"]))
    BLOCKS.setdefault(_w + "_leaves", (("leaves", WOODS[_w]), "hoe", ["block/leaves", "item/leaves"]))
    BLOCKS.setdefault(WOODS[_w], ("self", None, ["block/saplings", "item/saplings"]))
    BLOCKS[_w + "_stairs"] = ("self", "axe", ["block/wooden_stairs", "item/wooden_stairs"])
    BLOCKS[_w + "_slab"] = ("slab", "axe", ["block/wooden_slabs", "item/wooden_slabs"])
    BLOCKS[_w + "_fence"] = ("self", "axe", ["block/wooden_fences", "item/wooden_fences"])
    BLOCKS[_w + "_fence_gate"] = ("self", "axe", ["block/fence_gates", "item/fence_gates"])
    BLOCKS[_w + "_door"] = ("door", "axe", ["block/wooden_doors", "item/wooden_doors"])
    BLOCKS[_w + "_trapdoor"] = ("self", "axe", ["block/wooden_trapdoors", "item/wooden_trapdoors"])
    BLOCKS[_w + "_button"] = ("self", "axe", ["block/wooden_buttons", "item/wooden_buttons"])
    BLOCKS[_w + "_pressure_plate"] = ("self", "axe", ["block/wooden_pressure_plates", "item/wooden_pressure_plates"])

# blocks with no item of their own
NO_ITEM = {"starlight_portal"}
# the ground plants of the forests, plains, taiga and scarlet forest. Grasses drop only to shears, as upstream; flowers
# drop themselves; tall plants drop once, from either half, to shears.
_GRASS = ["block/replaceable", "block/replaceable_by_trees", "block/sword_efficient"]
_FLOWER = ["block/small_flowers", "item/small_flowers"]
for _p in ("night_sprouts", "small_night_sprouts", "glowing_night_sprouts", "small_glowing_night_sprouts", "lunar_grass",
           "glowing_lunar_grass", "crescent_grass", "glowing_crescent_grass", "parasol_grass", "glowing_parasol_grass", "lunar_bush",
           "glowing_lunar_bush", "vividstalk", "moonlight_bush", "orange_scarlet_bud", "purple_scarlet_bud", "red_scarlet_bud",
           "scarlet_grass", "mauve_fern"):
    BLOCKS[_p] = ("shears", None, list(_GRASS))
for _p in ("tall_crescent_grass", "tall_glowing_crescent_grass", "tall_gladespike", "glintgrass", "pink_rose_bush"):
    BLOCKS[_p] = ("tall_shears", None, list(_GRASS))
for _p in ("gladespike", "whisperbloom"):
    BLOCKS[_p] = ("self", None, ["block/sword_efficient"])
for _p in ("pink_rose", "starlight_torchflower", "starlight_flower", "conebloom", "withered_starlight_flower", "aureate_flower"):
    BLOCKS[_p] = ("self", None, list(_FLOWER))
# the plants that go in a flower pot, as upstream
POTTED = ["crescent_grass", "glowing_crescent_grass", "parasol_grass", "glowing_parasol_grass", "gladespike", "vividstalk", "pink_rose",
          "starlight_torchflower", "whisperbloom", "starlight_flower", "conebloom", "withered_starlight_flower", "aureate_flower",
          "lunar_sapling", "northland_sapling", "scarlet_sapling"]
for _p in POTTED:
    BLOCKS["potted_" + _p] = (("pot", _p), None, ["block/flower_pots"])
    NO_ITEM.add("potted_" + _p)
# ---- the stone families, the ice and the ores (part 5) ------------------------------------------------------------
# Their vanilla tags (tool, tool tier, slabs, stairs, walls, beacon base) are upstream's own, read from its tag files.
STONES = []
for _base, _prefix in (("grimstone", "grimstone"), ("cobbled_grimstone", "cobbled_grimstone"), ("voidstone", "voidstone"),
                       ("cobbled_voidstone", "cobbled_voidstone")):
    STONES += [_prefix + "_slab", _prefix + "_stairs", _prefix + "_wall"]
for _base, _prefix in (("grimstone_bricks", "grimstone_brick"), ("polished_grimstone", "polished_grimstone"),
                       ("grimstone_tiles", "grimstone_tile"), ("polished_grimstone_tiles", "polished_grimstone_tile"),
                       ("voidstone_bricks", "voidstone_brick"), ("polished_voidstone", "polished_voidstone"),
                       ("voidstone_tiles", "voidstone_tile"), ("nebulaite_bricks", "nebulaite_brick"),
                       ("eternal_ice_bricks", "eternal_ice_brick"), ("haze_ice_bricks", "haze_ice_brick")):
    STONES += [_base, _prefix + "_slab", _prefix + "_stairs", _prefix + "_wall"]
STONES += ["cracked_grimstone_bricks", "cracked_grimstone_tiles", "chiseled_grimstone", "glowing_grimstone", "cracked_voidstone_bricks",
           "cracked_voidstone_tiles", "glowing_voidstone", "nebulaite", "chiseled_nebulaite_bricks", "eternal_ice", "eternal_ice_lantern",
           "haze_ice", "haze_ice_lantern", "reinforced_ice", "reinforced_ice_pane", "starcore_block", "blazing_starcore_block",
           "starcore_light", "raw_deepsilver_block", "deepsilver_block", "deepsilver_grate", "deepsilver_bars", "malarite_block",
           "saltpeter_block", "glacite_block"]
for _b in STONES:
    BLOCKS[_b] = ("slab" if _b.endswith("_slab") else "self", "upstream", [])
BLOCKS["thin_eternal_ice"] = ("silk_only", "upstream", [])
BLOCKS["ashen_snow"] = ("layers", "upstream", [])
# ore -> (what it drops, how many without fortune or None for one, fortune formula)
ORES = {"glacite": ("glacite_shard", None)}
for _stone in ("grimstone", "voidstone", "eternal_ice", "haze_ice"):
    ORES[_stone + "_starcore_ore"] = ("starcore", (1, 2))
    ORES[_stone + "_deepsilver_ore"] = ("raw_deepsilver", None)
    ORES[_stone + "_saltpeter_ore"] = ("saltpeter_powder", (1, 2))
    ORES[_stone + "_redstone_ore"] = ("minecraft:redstone", (2, 6))
for _stone in ("grimstone", "voidstone"):
    ORES[_stone + "_malarite_ore"] = ("malarite", (3, 4))
for _b, (_drop, _count) in ORES.items():
    BLOCKS[_b] = (("ore", _drop, _count), "upstream", [])
# ---- the Crystallized Desert, its crystal caves and the Glimmer Scrubland (part 6) --------------------------------
BLOCKS.update({
    "crystallized_sand": ("self", "upstream", []),
    "dimslag": (("gravel", "dimslag", "deepsilver_nugget", [0.15, 0.25, 0.5, 1.0]), "upstream", []),
    "red_starlight_crystal_block": ("self", "upstream", []),
    "blue_starlight_crystal_block": ("self", "upstream", []),
    "red_starlight_crystal_lantern": ("self", "upstream", []),
    "blue_starlight_crystal_lantern": ("self", "upstream", []),
    "red_crystal_moss_block": ("self", "upstream", []),
    "blue_crystal_moss_block": ("self", "upstream", []),
    "red_crystal_moss_carpet": ("self", "upstream", []),
    "blue_crystal_moss_carpet": ("self", "upstream", []),
    "red_crystalfleur_vine": ("faces", None, ["block/replaceable"]),
    "blue_crystalfleur_vine": ("faces", None, ["block/replaceable"]),
    "lunaris_cactus": ("cactus", None, []),
    "lunaris_cactus_gel_block": ("self", "upstream", []),
    "carved_lunaris_cactus_fruit": ("self", "upstream", []),
    "lunaris_cactus_fruit_lantern": ("self", "upstream", []),
})
for _b in ("dead_lunar_log", "red_crystallized_lunar_log", "blue_crystallized_lunar_log"):
    BLOCKS[_b] = ("self", "axe", list(LOGS))
for _c in ("red", "blue"):
    for _b in (_c + "_starlight_crystal_cluster", "blooming_%s_starlight_crystal_cluster" % _c):
        BLOCKS[_b] = (("cluster", _c + "_starlight_crystal_shard"), "upstream", [])
for _p in ("red_crystalfleur", "blue_crystalfleur", "desert_amethysia", "withered_desert_amethysia", "sunset_thornbloom"):
    BLOCKS[_p] = ("self", None, list(_FLOWER) if "amethysia" in _p or "crystalfleur" in _p else ["block/sword_efficient"])
for _p in ("red_crystal_roots", "blue_crystal_roots"):
    BLOCKS[_p] = ("self", None, list(_GRASS))
for _p in ("dead_lunar_bush", "amethysia_grass", "crystallized_lunar_grass"):
    BLOCKS[_p] = ("shears", None, list(_GRASS))
for _p in ("twilvewyrm_herb", "stellafly_bush", "glimmerfly_bush"):
    BLOCKS[_p] = ("tall_self", None, list(_GRASS))
for _p in ("dead_lunar_bush", "desert_amethysia", "withered_desert_amethysia", "sunset_thornbloom", "red_crystalfleur", "blue_crystalfleur"):
    POTTED.append(_p)
    BLOCKS["potted_" + _p] = (("pot", _p), None, ["block/flower_pots"])
    NO_ITEM.add("potted_" + _p)
# ---- the Torreya Forest (part 7) ----------------------------------------------------------------------------------
for _b in ("torreya_tiles", "torreya_tile_slab", "torreya_tile_stairs", "torreya_tile_wall"):
    BLOCKS[_b] = ("slab" if _b.endswith("_slab") else "self", "upstream", [])
for _p in ("amaramber_grass", "amaramber_grass_bush"):
    BLOCKS[_p] = ("self", None, list(_GRASS))
BLOCKS["gloomcandle_root"] = ("shears", None, list(_GRASS))
for _p in ("torreya_sapling", "amaramber_grass"):
    POTTED.append(_p)
    BLOCKS["potted_" + _p] = (("pot", _p), None, ["block/flower_pots"])
    NO_ITEM.add("potted_" + _p)
# ---- the Dark Swamp (part 8) --------------------------------------------------------------------------------------
_DIRT = ["block/dirt", "item/dirt"]
BLOCKS.update({
    "banyin_roots": ("self", "upstream", []),
    "muddy_banyin_roots": ("self", "upstream", list(_DIRT)),
    "nightfall_mud": ("self", "upstream", _DIRT + ["block/overrides_mushroom_light_requirement"]),
    "glowing_nightfall_mud": ("self", "upstream", list(_DIRT)),
    "packed_nightfall_mud": ("self", "upstream", []),
    "fantasy_grass_block": (("silk", "nightfall_mud"), "shovel", ["block/grass_blocks", "item/grass_blocks", "block/animals_spawnable_on",
                                                                 "block/overrides_mushroom_light_requirement"] + _DIRT),
    "fantasy_grass_carpet": ("self", "upstream", []),
    "glowing_mushroom": ("self", None, []),
    "glowing_mushroom_block": (("mushroom_block", "glowing_mushroom"), "axe", []),
    "glowing_mushroom_stem": ("silk_only", "axe", []),
    "moonlight_lily_pad": ("self", None, []),
    "starlit_lily_pad": ("self", None, []),
    "moonlight_duckweed": ("self", None, []),
    "pungency_fruit_vines": (("crop", "pungency_fruit", "pungency_fruit_seeds"), None, ["block/crops"]),
})
NO_ITEM.add("pungency_fruit_vines")
for _b in ("nightfall_mud_bricks", "nightfall_mud_brick_slab", "nightfall_mud_brick_stairs", "nightfall_mud_brick_wall"):
    BLOCKS[_b] = ("slab" if _b.endswith("_slab") else "self", "upstream", [])
for _stone in ("nightfall_mud", "packed_nightfall_mud"):
    ORES[_stone + "_deepsilver_ore"] = ("raw_deepsilver", None)
    ORES[_stone + "_malarite_ore"] = ("malarite", (1, 2))
    for _ore in ("_deepsilver_ore", "_malarite_ore"):
        BLOCKS[_stone + _ore] = (("ore",) + ORES[_stone + _ore], "upstream", [])
for _p in ("fantabud", "green_fantabud", "fantafern", "green_fantafern", "fantagrass", "green_fantagrass"):
    BLOCKS[_p] = ("shears", None, list(_GRASS))
BLOCKS["nightfan_bush"] = ("tall_shears", None, list(_GRASS))
for _p in ("swamp_rose", "nightfan"):
    BLOCKS[_p] = ("self", None, list(_FLOWER))
for _p in ("banyin_sapling", "nightfan", "swamp_rose", "fantafern", "green_fantafern", "glowing_mushroom"):
    POTTED.append(_p)
    BLOCKS["potted_" + _p] = (("pot", _p), None, ["block/flower_pots"])
    NO_ITEM.add("potted_" + _p)
# ---- the Lucent Mycelium Isle (part 9) ----------------------------------------------------------------------------
BLOCKS.update({
    "shining_mushroom": ("self", None, []),
    "shining_mushroom_block": (("mushroom_block", "shining_mushroom"), "axe", []),
    "shining_mushroom_stem": ("silk_only", "axe", []),
    "potted_shining_mushroom": (("pot", "shining_mushroom"), None, ["block/flower_pots"]),
})
POTTED.append("shining_mushroom")
NO_ITEM.add("potted_shining_mushroom")
# ---- the caves' and the trees' hanging plants, and the reeds by the water (part 10) --------------------------------
_CLIMB = ["block/climbable"]
BLOCKS.update({
    "cave_moss": ("shears", None, list(_CLIMB)),
    "cave_moss_plant": (("shears_as", "cave_moss"), None, list(_CLIMB)),
    "cave_moss_vein": (("shears_as", "cave_moss"), None, _CLIMB + ["block/replaceable"]),
    "cave_moss_block": ("self", "hoe", []),
    "cave_moss_carpet": ("self", None, []),
    "berries_vines": (("berries", "lunar_berries"), None, list(_CLIMB)),
    "berries_vines_plant": (("berries", "lunar_berries"), None, list(_CLIMB)),
    "hanging_fantagrass": ("shears", None, list(_CLIMB)),
    "hanging_fantagrass_plant": (("shears_as", "hanging_fantagrass"), None, list(_CLIMB)),
    "torreya_vines": ("self", None, list(_CLIMB)),
    "torreya_vines_plant": (("self_as", "torreya_vines"), None, list(_CLIMB)),
    "lunar_reed": ("tall_shears", None, list(_GRASS)),
})
NO_ITEM |= {"cave_moss_plant", "cave_moss_vein", "berries_vines", "berries_vines_plant", "hanging_fantagrass_plant", "torreya_vines_plant"}
# ---- the bouldershrooms, and the hot springs' stone (part 11) -----------------------------------------------------
BLOCKS.update({
    "bouldershroom": ("self", None, []),
    "bouldershroom_block": (("mushroom_block", "bouldershroom"), "axe", []),
    "bouldershroom_stem": ("silk_only", "axe", []),
    "bouldershroom_roots": ("none", None, []),
    "bouldershroom_roots_plant": ("none", None, []),
    "potted_bouldershroom": (("pot", "bouldershroom"), None, ["block/flower_pots"]),
})
POTTED.append("bouldershroom")
NO_ITEM |= {"bouldershroom_roots_plant", "potted_bouldershroom"}
for _base, _prefix in (("springstone", "springstone"), ("springstone_bricks", "springstone_brick"),
                       ("polished_springstone", "polished_springstone"), ("thermal_springstone", "thermal_springstone"),
                       ("thermal_springstone_bricks", "thermal_springstone_brick")):
    for _b in (_base, _prefix + "_slab", _prefix + "_stairs", _prefix + "_wall"):
        BLOCKS[_b] = ("slab" if _b.endswith("_slab") else "self", "upstream", [])
BLOCKS["chiseled_springstone"] = ("self", "upstream", [])
# ---- stellagmite, and the fallen logs (part 12) ------------------------------------------------------------------
for _kind in ("stellagmite", "molten_stellagmite", "polished_stellagmite"):
    for _b in (_kind, _kind + "_slab", _kind + "_stairs", _kind + "_wall"):
        BLOCKS[_b] = ("slab" if _b.endswith("_slab") else "self", "upstream", [])
# the base stone of the Starlight (what ores, ashen snow and some plants take), as upstream's (radianite comes later)
BASE_STONE = ["minecraft:stone", "minecraft:deepslate", "grimstone", "voidstone", "eternal_ice", "haze_ice"]
# upstream's vanilla tags that a block of this part may join (and their item tags, for slabs, stairs and walls)
UPSTREAM_TAGS = ["mineable/pickaxe", "mineable/axe", "mineable/shovel", "mineable/hoe", "needs_stone_tool", "needs_iron_tool", "slabs",
                 "stairs", "walls", "beacon_base_blocks", "impermeable"]
ITEM_TOO = {"slabs", "stairs", "walls"}

# our own tags: name -> members
OWN_TAGS = {
    "block/starlight/portal_frame_blocks": ["chiseled_voidstone"],
    "block/starlight/lunar_logs": ["lunar_log", "lunar_wood", "stripped_lunar_log", "stripped_lunar_wood"],
    "item/starlight/lunar_logs": ["lunar_log", "lunar_wood", "stripped_lunar_log", "stripped_lunar_wood"],
    "block/starlight/base_stone": BASE_STONE,
    # what lights stellagmite, as upstream (its saltpeter matchbox isn't ported)
    "item/starlight/stellagmite_igniters": ["minecraft:flint_and_steel", "minecraft:fire_charge", "minecraft:blaze_rod", "minecraft:blaze_powder",
                                            "thermal_springstone_ingot"],
}
for _w in ("northland", "scarlet", "torreya", "banyin"):
    for _kind in ("block", "item"):
        OWN_TAGS["%s/starlight/%s_logs" % (_kind, _w)] = [_w + "_log", _w + "_wood", "stripped_%s_log" % _w, "stripped_%s_wood" % _w]
# the grass block's inventory colour (upstream's default grass colour, 0x4F4893, as an opaque ARGB int)
GRASS_COLOUR = 0x4F4893
TINTED = {"nightfall_grass_block", "banyin_leaves", "moonlight_lily_pad", "starlit_lily_pad", "moonlight_duckweed"}

# ---- the items ---------------------------------------------------------------------------------------------------
# plain items (not blocks): id -> their item model is upstream's models/item/<id>.json
ITEMS = ["blue_starlight_crystal_shard", "orb_of_prophecy", "dusted_shard", "lunar_berries",
         # the ores' yields (materials: the tools and armour made of them are Powers')
         "starcore", "raw_deepsilver", "deepsilver_ingot", "deepsilver_nugget", "malarite", "saltpeter_powder", "glacite_shard",
         # the desert's
         "red_starlight_crystal_shard", "lunaris_cactus_fruit", "lunaris_cactus_gel",
         # the swamp's
         "pungency_fruit", "pungency_fruit_seeds", "pungency_stew",
         # the caves' and the hot springs'
         "bouldershroom_stew", "thermal_springstone_ingot"]
# items drawn one way in the hand and another in the inventory: id -> inventory model
HAND_AND_ICON = {"orb_of_prophecy": "orb_of_prophecy_inventory"}

# upstream recipes we take (their ids); every ingredient and result must be ours or vanilla
RECIPES = ["orb_of_prophecy", "lunar_planks", "lunar_wood", "stripped_lunar_wood"]
# and every upstream recipe whose id starts with one of these (the sandstone and dusted brick sets, stonecutting included)
RECIPE_PREFIXES = ("twilight_sandstone", "cut_twilight_sandstone", "chiseled_twilight_sandstone", "dusted_brick")
# and each wood's set (not its signs, boats, bird aviaries or lunar mosaic and mats, which aren't ported yet)
RECIPE_PREFIXES += tuple(w + "_" for w in WOODS) + tuple("stripped_%s_" % w for w in WOODS)
RECIPE_SKIP = ("sign", "boat", "aviary", "mosaic", "lunar_mat", "campfire")
# and every upstream recipe that makes or is made from these, if all it needs is ported (so their gear, Powers', is left out)
RECIPE_LENIENT = ("grimstone", "voidstone", "nebulaite", "eternal_ice", "haze_ice", "reinforced_ice", "starcore", "deepsilver",
                  "raw_deepsilver", "malarite", "saltpeter", "glacite", "redstone_", "lunaris_cactus", "crystal_moss",
                  "starlight_crystal_lantern", "torreya_tile", "nightfall_mud", "springstone", "bouldershroom", "stellagmite")


def up(*parts):
    return os.path.join(THEIRS, "common", "src", *parts)


def write(path, data, compact=False):
    """Writes JSON, two-space indented (or, for the big generated climate files, one line per entry)."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        if compact:
            f.write(json.dumps(data, separators=(",", ":")).replace("},{", "},\n{"))
            f.write("\n")
            return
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
                          "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "max": 2, "min": 1}},
                                       {"type": "minecraft:explosion_decay"}],
                          "name": "minecraft:stick"}], "rolls": 1}]
    elif kind == "door":
        pools = [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "condition": {
            "type": "minecraft:match_block", "blocks": me, "state": {"half": "lower"}}, "name": me}], "rolls": 1}]
    elif kind == "slab":
        pools = [{"entries": [{"type": "minecraft:item", "modifier": [
            {"type": "minecraft:set_count", "condition": {"type": "minecraft:match_block", "blocks": me, "state": {"type": "double"}}, "count": 2},
            {"type": "minecraft:explosion_decay"}], "name": me}], "rolls": 1}]
    elif kind == "shears":
        pools = [{"condition": "minecraft:tool/can_shear", "entries": [{"type": "minecraft:item", "name": me}], "rolls": 1}]
    elif kind[0] == "shears_as":
        # a hanging plant's stem (or the moss's veins) drops the plant, to shears
        pools = [{"condition": "minecraft:tool/can_shear", "entries": [{"type": "minecraft:item", "name": k(kind[1])}], "rolls": 1}]
    elif kind[0] == "self_as":
        pools = [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": k(kind[1])}],
                  "rolls": 1}]
    elif kind[0] == "berries":
        # as vanilla's cave vines: their berries, if they bear any
        pools = [{"condition": {"type": "minecraft:match_block", "blocks": me, "state": {"berries": "true"}},
                  "entries": [{"type": "minecraft:item", "name": k(kind[1])}], "rolls": 1}]
    elif kind in ("tall_shears", "tall_self"):
        # as vanilla's large fern (or, without shears, a tall flower): one drop, from whichever half is broken while the
        # other stands
        def half(this, other, dy):
            entry = {"type": "minecraft:item", "name": me}
            if kind == "tall_shears":
                entry["condition"] = "minecraft:tool/can_shear"
            return {"condition": {"type": "minecraft:all_of", "terms": [
                {"type": "minecraft:match_block", "blocks": me, "state": {"half": this}},
                {"type": "minecraft:location_check", "offsetY": dy, "predicate": {"block": {"blocks": me, "state": {"half": other}}}}]},
                "entries": [entry], "rolls": 1}
        pools = [half("lower", "upper", 1), half("upper", "lower", -1)]
    elif kind[0] == "pot":
        pools = [{"condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item", "name": item}], "rolls": 1}
                 for item in ("minecraft:flower_pot", "%s:%s" % (NS, kind[1]))]
    elif kind[0] == "gravel":
        # as vanilla gravel: itself with silk touch, else now and then a dusted shard (always with Fortune III); dimslag
        # gives a deepsilver nugget instead, at its own odds
        shard = kind[2] if len(kind) > 2 else "dusted_shard"
        chances = kind[3] if len(kind) > 3 else [0.1, 0.14285715, 0.25, 1.0]
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": "minecraft:tool/can_silk_touch", "name": me},
            {"type": "minecraft:alternatives", "children": [
                {"type": "minecraft:item", "condition": {"type": "minecraft:table_bonus", "chances": chances,
                                                         "enchantment": "minecraft:fortune"}, "name": k(shard)},
                {"type": "minecraft:item", "name": "%s:%s" % (NS, kind[1])}], "condition": {"type": "minecraft:survives_explosion"}}]}],
            "rolls": 1}]
    elif kind == "silk_only":
        pools = [{"condition": "minecraft:tool/can_silk_touch", "entries": [{"type": "minecraft:item", "name": me}], "rolls": 1}]
    elif kind == "layers":
        # a layer for each layer (upstream drops its ashen snowballs instead, a thrown weapon that is Powers')
        pools = [{"entries": [{"type": "minecraft:item", "modifier": [
            {"type": "minecraft:set_count", "condition": {"type": "minecraft:match_block", "blocks": me, "state": {"layers": str(n)}},
             "count": n} for n in range(2, 9)] + [{"type": "minecraft:explosion_decay"}], "name": me}], "rolls": 1}]
    elif kind[0] == "ore":
        # as vanilla ores: itself with silk touch, else its yield (upstream's count), more with fortune
        drop = kind[1] if ":" in kind[1] else k(kind[1])
        mods = ([{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": kind[2][0], "max": kind[2][1]}}] if kind[2] else [])
        mods += [{"type": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"},
                 {"type": "minecraft:explosion_decay"}]
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": "minecraft:tool/can_silk_touch", "name": me},
            {"type": "minecraft:item", "modifier": mods, "name": drop}]}], "rolls": 1}]
    elif kind[0] == "cluster":
        # as vanilla's amethyst cluster: itself with silk touch, four shards to a pickaxe (more with fortune), else two
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": "minecraft:tool/can_silk_touch", "name": me},
            {"type": "minecraft:item", "condition": {"type": "minecraft:match_tool", "predicate": {"items": "#minecraft:pickaxes"}},
             "modifier": [{"type": "minecraft:set_count", "count": 4},
                          {"type": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"}],
             "name": k(kind[1])},
            {"type": "minecraft:item", "modifier": [{"type": "minecraft:set_count", "count": 2}, {"type": "minecraft:explosion_decay"}],
             "name": k(kind[1])}]}], "rolls": 1}]
    elif kind == "faces":
        # as vanilla's glow lichen: one for each face it covers, to shears
        pools = [{"entries": [{"type": "minecraft:item", "condition": "minecraft:tool/can_shear", "modifier": [
            {"type": "minecraft:set_count", "add": True, "condition": {"type": "minecraft:match_block", "blocks": me, "state": {face: "true"}},
             "count": 1} for face in ("down", "up", "north", "south", "west", "east")] + [
            {"type": "minecraft:set_count", "add": True, "count": -1}, {"type": "minecraft:explosion_decay"}], "name": me}], "rolls": 1}]
    elif kind == "cactus":
        # the stalk drops itself; a fruit drops the fruit, as upstream
        pools = [{"condition": {"type": "minecraft:all_of", "terms": [{"type": "minecraft:match_block", "blocks": me, "state": {"fruit": fruit}},
                                                                       {"type": "minecraft:survives_explosion"}]},
                  "entries": [{"type": "minecraft:item", "name": me if fruit == "false" else k("lunaris_cactus_fruit")}], "rolls": 1}
                 for fruit in ("false", "true")]
    elif kind[0] == "mushroom_block":
        # as vanilla's huge mushroom blocks: itself with silk touch, else now and then one or two small mushrooms (vanilla's
        # -6 to 2, never below none: two in nine)
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": "minecraft:tool/can_silk_touch", "name": me},
            {"type": "minecraft:item", "condition": {"type": "minecraft:random_chance", "chance": 0.22222222},
             "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 1, "max": 2}},
                          {"type": "minecraft:explosion_decay"}], "name": k(kind[1])}]}], "rolls": 1}]
    elif kind[0] == "crop":
        # as vanilla's beetroots: the fruit when ripe, else seeds; and more seeds when ripe
        ripe = {"type": "minecraft:match_block", "blocks": me, "state": {"age": "7"}}
        pools = [{"entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "condition": ripe, "name": k(kind[1])}, {"type": "minecraft:item", "name": k(kind[2])}]}], "rolls": 1},
            {"condition": ripe, "entries": [{"type": "minecraft:item", "modifier": {
                "type": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:binomial_with_bonus_count",
                "parameters": {"extra": 3, "probability": 0.5714286}}, "name": k(kind[2])}], "rolls": 1}]
        write(path, {"type": "minecraft:block", "modifier": {"type": "minecraft:explosion_decay"}, "pools": pools, "random_sequence": seq})
        return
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


def upstream_tags(name):
    """The vanilla tags (of UPSTREAM_TAGS) upstream puts a block in, as block/<tag> and, for some, item/<tag>."""
    out = []
    for t in UPSTREAM_TAGS:
        p = up("generated", "resources", "data", "minecraft", "tags", "block", t + ".json")
        if os.path.exists(p) and "%s:%s" % (OLD, name) in read(p)["values"]:
            out.append("block/" + t)
            if t in ITEM_TOO:
                out.append("item/" + t)
    return out


def tags():
    vanilla = {}
    for name, (_, tool, joins) in BLOCKS.items():
        if tool == "upstream":
            tool, joins = None, joins + upstream_tags(name)
        if tool:
            vanilla.setdefault("block/mineable/" + tool, []).append(name)
        for t in joins:
            vanilla.setdefault(t, []).append(name)
    for t, names in vanilla.items():
        kind, _, rest = t.partition("/")
        tag(os.path.join(DATA, "minecraft", "tags", kind, rest + ".json"), ["%s:%s" % (NS, n) for n in names])
    for t, names in OWN_TAGS.items():
        kind, _, rest = t.partition("/")
        write(os.path.join(DATA, NS, "tags", kind, rest + ".json"), {"values": [n if ":" in n else "%s:%s" % (NS, n) for n in names]})


# ---- recipes (upstream's, in 26.3's form) ------------------------------------------------------------------------
def ingredient(i):
    """An upstream ingredient ({"item": x} / {"tag": t} / a list of them) as 26.3 writes it."""
    if isinstance(i, list):
        return [ingredient(x) for x in i]
    if "item" in i:
        return rename_id(i["item"])
    return "#" + rename_id(i["tag"], tag=True)


class NotPorted(Exception):
    pass


def rename_id(ident, tag=False):
    if ident.startswith(OLD + ":"):
        name = ident[len(OLD) + 1:]
        if tag:
            return "%s:starlight/%s" % (NS, name)
        if name not in BLOCKS and name not in ITEMS:
            raise NotPorted(ident)
        return "%s:%s" % (NS, name)
    return ident


def recipes():
    folder = up("generated", "resources", "data", OLD, "recipe")
    every = RECIPES + sorted(f[:-5] for f in os.listdir(folder) if f.startswith(RECIPE_PREFIXES) and f.endswith(".json")
                             and not any(x in f for x in RECIPE_SKIP))
    every = list(dict.fromkeys(every))
    lenient = sorted(f[:-5] for f in os.listdir(folder) if f.endswith(".json") and any(x in f for x in RECIPE_LENIENT)
                     and f[:-5] not in every)
    # and every one of upstream's shapeless recipes (dyes from its flowers, and the like) whose parts are all ported
    lenient += sorted("shapeless/" + f[:-5] for f in os.listdir(os.path.join(folder, "shapeless")) if f.endswith(".json"))
    for r in every + lenient:
        try:
            recipe(r)
        except NotPorted as e:
            if r not in lenient:
                raise SystemExit("recipe %s needs %s, not ported yet" % (r, e))
            path = os.path.join(DATA, NS, "recipe", "starlight", r + ".json")
            if os.path.exists(path):
                os.remove(path)


def recipe(r):
    src = up("generated", "resources", "data", OLD, "recipe", r + ".json")
    d = read(src)
    if d["type"].startswith(OLD + ":"):
        # (upstream's own recipe kinds, like lighting a torch with its matchbox, aren't ported)
        raise NotPorted(d["type"])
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
    for b in PORTED:
        out["biome.%s.%s" % (NS, b)] = theirs_lang["biome.%s.%s" % (OLD, b)]
    out["dimension.%s.starlight" % NS] = theirs_lang["dimension.%s.starlight" % OLD]
    write(os.path.join(ASSETS, "lang", "parts", "starlight.json"), dict(sorted(out.items())))


# ---- the dimension -----------------------------------------------------------------------------------------------
# The biomes ported so far, with what grows in each: name -> placed features (vegetal decoration step).
PORTED = {
    "starlight_forest": ["starlight/starlight_forest_trees", "starlight/forest_vegetation"],
    "starlight_dense_forest": ["starlight/dense_forest_trees", "starlight/forest_vegetation"],
    "umbral_plains": ["starlight/sparse_forest_trees", "starlight/plains_vegetation"],
    "starlit_sea": [],
    "grim_shore": [],
    "warm_shore": [],
    "scarlet_forest": ["minecraft:patch_pumpkin", "starlight/scarlet_forest_vegetation", "starlight/scarlet_forest_trees"],
    "starlight_taiga": ["starlight/taiga_forest_trees", "starlight/permafrost_forest_vegetation"],
    "starlight_permafrost_forest": ["starlight/permafrost_forest_trees", "starlight/permafrost_forest_vegetation"],
    "permafrost_peaks": ["starlight/permafrost_forest_trees", "starlight/permafrost_forest_vegetation"],
    "icy_sea": ["starlight/ice_spike"],
    "glimmer_scrubland": ["minecraft:patch_tall_grass", "minecraft:patch_grass_savanna", "starlight/scrubland_forest",
                          "starlight/plains_vegetation"],
    "torreya_forest": ["minecraft:patch_tall_grass", "minecraft:patch_grass_savanna", "starlight/torreya_forest_vegetation",
                       "starlight/torreya_forest"],
    "lucent_mycelium_isle": ["minecraft:patch_tall_grass", "minecraft:patch_grass_savanna", "starlight/mushroom_forest",
                             "starlight/mushroom_vegetation"],
    "dark_swamp": ["minecraft:patch_tall_grass", "minecraft:patch_grass_savanna", "starlight/swamp_forest", "starlight/swamp_vegetation",
                   "starlight/water_surface_plant", "starlight/underground_swamp_vegetation"],
    "crystallized_desert": ["starlight/desert_vegetation", "starlight/dead_lunar_tree", "starlight/lunaris_cactus",
                            "starlight/crystal_caves_vegetation", "starlight/red_crystal_moss_patch",
                            "starlight/red_crystal_moss_patch_ceiling", "starlight/blue_crystal_moss_patch",
                            "starlight/blue_crystal_moss_patch_ceiling"],
}
# the seas (the rest is land): their floors are gravel, with sand in it
SEAS = ("starlit_sea", "icy_sea", "spiral_kelp_forest", "lush_shallow_sea")
PERMAFROST = ("starlight_permafrost_forest", "permafrost_peaks")
# upstream's features in every biome (its base land and sea features, those ported so far): step -> placed features, as
# upstream (its fallen logs, stellagmites and voidstone spikes come with the blocks they're made of)
ORE_FEATURES = ["stone_ore", "deepslate_ore", "nightfall_dirt_ore", "dimslag_ore", "glowing_grimstone_ore", "glowing_voidstone_ore",
                "upper_deepsilver_ore", "lower_deepsilver_ore", "upper_redstone_ore", "lower_redstone_ore", "upper_saltpeter_ore",
                "lower_saltpeter_ore", "upper_starcore_ore", "lower_starcore_ore"]
# and each biome's own: biome -> step -> placed features (upstream's names)
OWN_FEATURES = {
    "starlight_forest": {2: ["stone_spike"]},
    "grim_shore": {2: ["stone_spike"]},
    "starlight_permafrost_forest": {7: ["glacite", "ashen_snow"]},
    "permafrost_peaks": {7: ["glacite", "ashen_snow"]},
    "glimmer_scrubland": {2: ["lush_monolith"]},
    "lucent_mycelium_isle": {2: ["monolith"]},
    "crystallized_desert": {2: ["starlight_crystal_surface"], 7: ["starlight_crystal"]},
    # the swamp's pools, and its malarite and glowing mud (upstream's hot springs come with springstone, its fallen logs with
    # the other fallen logs)
    "dark_swamp": {1: ["swamp_water"], 6: ["upper_malarite_ore", "lower_malarite_ore", "glowing_nightfall_mud_ore"]},
}
STEPS = {"raw_generation": 0, "lakes": 1, "local_modifications": 2, "underground_ores": 6, "underground_decoration": 7,
         "vegetal_decoration": 9, "top_layer_modification": 10}
# Until a biome is ported, its place on the climate map is held by the ported biome most like it (its ground height is
# already its own: the heights below come from every upstream biome).
STAND_IN = {
    "spiral_kelp_forest": "starlit_sea", "lush_shallow_sea": "starlit_sea", "the_abyss": "starlit_sea",
    "solaris_isles": "starlit_sea", "starlit_sky": "starlit_sea",
}
CLIMATE_KEYS = ("temperature", "humidity", "continentalness", "erosion", "weirdness", "depth")
# The climate map's bands (upstream's, as vanilla's overworld): the height splines step at their edges.
C_BANDS = [-1.2, -1.05, -0.455, -0.19, -0.11, 0.03, 0.3, 1.0]
E_BANDS = [-1.0, -0.7799, -0.375, -0.2225, 0.05, 0.45, 0.55, 1.0]
T_BANDS = [-1.0, -0.45, -0.15, 0.2, 0.55, 1.0]
H_BANDS = [-1.0, -0.35, -0.1, 0.1, 0.3, 1.0]
# A spline whose values all lie within this many blocks is one number (their mean).
SPLINE_TOLERANCE = 2.0
W_SAMPLES = [-0.95, -0.8, -0.6, -0.45, -0.3, -0.15, 0.0, 0.15, 0.3, 0.45, 0.6, 0.8, 0.95]
CLIMATE = []  # upstream's climate map: (biome, ranges, offset), read in main
BIOME_DATA = {}  # upstream's biome data: biome -> (height, variance), read in main


def read_climate():
    root = up("generated", "resources", "data", OLD, OLD)
    for f in sorted(os.listdir(os.path.join(root, "biome_data"))):
        d = read(os.path.join(root, "biome_data", f))
        BIOME_DATA[f[:-5]] = (d["height"], d["variance"])
    for e in read(os.path.join(root, "biome_climate", "starlight.json")):
        p = e["parameters"]
        ranges = [tuple(p[c]) if isinstance(p[c], list) else (p[c], p[c]) for c in CLIMATE_KEYS]
        CLIMATE.append((e["biome_data"].split(":")[1], ranges, p["offset"]))


LOOKED_UP = {}


def nearest(point):
    """The upstream biome the climate map gives at a point (as vanilla's multi-noise lookup: the nearest box)."""
    if point in LOOKED_UP:
        return LOOKED_UP[point]
    if not RAW_JOINED:
        RAW_JOINED.extend(join([(b, list(r), o) for b, r, o in CLIMATE]))
    best = None
    for name, ranges, offset in RAW_JOINED:
        d = offset * offset
        for v, (lo, hi) in zip(point, ranges):
            d += (lo - v) ** 2 if v < lo else ((v - hi) ** 2 if v > hi else 0.0)
        if best is None or d < best[0]:
            best = (d, name)
    LOOKED_UP[point] = best[1]
    return best[1]


RAW_JOINED = []


def merged_climate():
    """The climate map with each upstream biome put to its stand-in, and boxes that touch along one axis joined (the same
    lookup, in far fewer entries)."""
    entries = join([(PORTED_OR_STAND_IN(b), list(r), o) for b, r, o in CLIMATE])
    entries.sort(key=lambda e: (e[0], e[1]))
    return [{"biome": k(b), "parameters": dict({c: (list(r) if r[0] != r[1] else r[0]) for c, r in zip(CLIMATE_KEYS, rs)}, offset=o)}
            for b, rs, o in entries]


def join(entries):
    """Joins boxes of the same biome that touch along one axis (the same nearest-box lookup, in far fewer entries)."""
    changed = True
    while changed:
        changed = False
        for ax in range(len(CLIMATE_KEYS)):
            groups = {}
            for b, rs, o in entries:
                groups.setdefault((b, o) + tuple(r for i, r in enumerate(rs) if i != ax), []).append(rs[ax])
            out = []
            for key, spans in groups.items():
                spans = sorted(set(spans))
                joined = []
                for lo, hi in spans:
                    if joined and lo <= joined[-1][1] and joined[-1][0] != joined[-1][1] and lo != hi:
                        joined[-1] = (joined[-1][0], max(hi, joined[-1][1]))
                    else:
                        joined.append((lo, hi))
                changed |= len(joined) < len(spans)
                rest = list(key[2:])
                out += [(key[0], rest[:ax] + [j] + rest[ax:], key[1]) for j in joined]
            entries = out
    return entries


def PORTED_OR_STAND_IN(b):
    b = STAND_IN.get(b, b)
    if b not in PORTED:
        raise SystemExit("no stand-in for upstream biome " + b)
    return b


def band_points(bands):
    """Where a spline over these bands steps: just inside each band's ends (the band's middle is the value used)."""
    pts = []
    for lo, hi in zip(bands, bands[1:]):
        eps = min(0.02, (hi - lo) / 4)
        pts.append(((lo + hi) / 2, [lo if lo == bands[0] else lo + eps, hi if hi == bands[-1] else hi - eps]))
    return pts


def climate_spline(which):
    """Upstream's ground height (which=0) or its variance (which=1) as vanilla splines over continents, erosion, temperature
    and humidity: in each band, the average over weirdness of the biome the climate map puts there."""
    coords = ["minecraft:overworld/continents", "minecraft:overworld/erosion", "minecraft:overworld/temperature",
              "minecraft:overworld/vegetation"]
    bands = [C_BANDS, E_BANDS, T_BANDS, H_BANDS]

    def build(level, fixed):
        if level == len(bands):
            c, e, t, h = fixed
            vals = [BIOME_DATA[nearest((t, h, c, e, w, 0.0))][which] for w in W_SAMPLES]
            return sum(vals) / len(vals)
        points = []
        for mid, locs in band_points(bands[level]):
            v = build(level + 1, fixed + [mid])
            # continents step sharply at the coast (sea, shore, land); the rest blend across their bands
            points += [(loc, v) for loc in (locs if level == 0 else [mid])]
        if all(json.dumps(v) == json.dumps(points[0][1]) for _, v in points):
            return points[0][1]
        flat = [v for _, v in points if not isinstance(v, dict)]
        if len(flat) == len(points) and max(flat) - min(flat) <= SPLINE_TOLERANCE:
            return round(sum(flat) / len(flat), 1)
        return {"coordinate": coords[level], "points": [{"derivative": 0.0, "location": round(loc, 4),
                                                         "value": v if isinstance(v, dict) else round(v, 1)} for loc, v in points]}

    top = build(0, [])
    return float(top) if not isinstance(top, dict) else {"type": "minecraft:spline", "spline": top}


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
    # the ground's height: the biome's height plus its variance times the noise, as upstream; here both follow the climate
    # map through splines (upstream looks the biome up and blends its neighbours' heights over 12 blocks)
    write(os.path.join(wg, "density_function", "starlight", "base_height.json"), {"type": "minecraft:cache", "input": climate_spline(0)}, True)
    write(os.path.join(wg, "density_function", "starlight", "height_variance.json"), {"type": "minecraft:cache", "input": climate_spline(1)}, True)
    write(os.path.join(wg, "density_function", "starlight", "biome_height.json"),
          {"type": "minecraft:cache", "input": add(k("starlight/base_height"), mul(k("starlight/height_variance"), k("starlight/height_noise")))})
    # how far below the ground a point is, as the climate map's depth (upstream: (height - y) / 128)
    write(os.path.join(wg, "density_function", "starlight", "depth.json"),
          mul(0.0078125, add(k("starlight/biome_height"), mul(-1.0, gradient_y(-64, 320, -64.0, 320.0)))))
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

    def block(name):
        return {"type": "minecraft:block", "result_state": k(name)}

    def biome_is(*names):
        return {"type": "minecraft:biome", "biome_is": [k(n) for n in names if n in PORTED]}

    def when(cond, then):
        return {"type": "minecraft:condition", "if_true": cond, "then_run": then}

    def seq(*rules):
        return {"type": "minecraft:sequence", "sequence": list(rules)}
    seas, sandy = SEAS, ("warm_shore", "crystallized_desert")
    # upstream's surface rule, for the biomes ported so far: grass on dirt, sand on the warm shore, gravel under the seas,
    # bare grimstone on the grim shore, voidstone at the bottom
    write(os.path.join(wg, "material_rule", "starlight.json"), seq(
        "minecraft:bedrock_floor",
        when({"type": "minecraft:not", "invert": biome_is("grim_shore")}, when({"type": "minecraft:above_preliminary_surface"}, seq(
            when("minecraft:on_floor", seq(
                when(biome_is(*seas), block("dusted_gravel")),
                when("minecraft:not_underwater", seq(
                    when(biome_is(*sandy), block("twilight_sand")),
                    when(biome_is("dark_swamp"), block("fantasy_grass_block")),
                    block("nightfall_grass_block"))),
                when(biome_is(*sandy), block("twilight_sand")),
                when(biome_is("dark_swamp"), block("nightfall_mud")),
                block("nightfall_dirt"))),
            when("minecraft:under_floor", seq(
                when(biome_is(*sandy), block("twilight_sand")),
                when(biome_is(*seas), block("dusted_gravel")),
                when(biome_is("dark_swamp"), block("nightfall_mud")),
                block("nightfall_dirt"))),
            # the desert's sand lies on twilight sandstone
            when("minecraft:very_deep_under_floor", when(biome_is("crystallized_desert"), block("twilight_sandstone")))))),
        # the permafrost is eternal ice down to y 0 and haze ice below, as upstream
        when(biome_is(*PERMAFROST), seq(
            when({"type": "minecraft:vertical_gradient", "random_name": "minecraft:stone", "true_at_and_below": {"absolute": 0},
                  "false_at_and_above": {"absolute": 8}}, block("haze_ice")),
            block("eternal_ice"))),
        # the swamp's ground is mud down to about y 36, and packed mud to about y 26, as upstream
        when(biome_is("dark_swamp"), seq(
            when({"type": "minecraft:not", "invert": {"type": "minecraft:vertical_gradient", "random_name": "minecraft:stone",
                                                      "true_at_and_below": {"absolute": 32}, "false_at_and_above": {"absolute": 40}}},
                 block("nightfall_mud")),
            when({"type": "minecraft:not", "invert": {"type": "minecraft:vertical_gradient", "random_name": "minecraft:stone",
                                                      "true_at_and_below": {"absolute": 22}, "false_at_and_above": {"absolute": 30}}},
                 block("packed_nightfall_mud")))),
        # voidstone below y 0, blended over 8 blocks as upstream
        when({"type": "minecraft:vertical_gradient", "random_name": "minecraft:stone", "true_at_and_below": {"absolute": 0},
              "false_at_and_above": {"absolute": 8}}, block("voidstone"))))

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
                         "depth": k("starlight/depth"), "erosion": "minecraft:overworld/erosion",
                         "final_density": k("starlight/final_density"), "ridges": "minecraft:overworld/ridges",
                         "temperature": "minecraft:overworld/temperature", "vegetation": "minecraft:overworld/vegetation"},
        "sea_level": 48,
        "debug_functions": [{"function": k("starlight/final_density"), "label": "N"}, {"function": k("starlight/biome_height"), "label": "H"}],
        # (only the overworld looks for a spawn point; this just has to be a fair one)
        "spawn_target": [{"minecraft:overworld/continents": [-1.0, 1.0], "minecraft:overworld/erosion": [-1.0, 1.0],
                          "minecraft:overworld/ridges": [-1.0, 1.0], "minecraft:overworld/temperature": [-1.0, 1.0],
                          "minecraft:overworld/vegetation": [-1.0, 1.0]}]})

    write(os.path.join(DATA, NS, "dimension", "starlight.json"), {"type": k("starlight"), "generator": {
        "type": "minecraft:noise", "settings": k("starlight"), "biome_source": {"type": "minecraft:multi_noise", "biomes": merged_climate()}}}, True)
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
    for colour in ("cyan", "purple"):
        write(os.path.join(wg, "feature", "starlight", "lunar_%s.json" % colour), {
            "type": "minecraft:tree", "below_trunk_provider": soil, "decorators": [],
            "foliage_placer": {"type": "minecraft:blob_foliage_placer", "height": 3, "offset": 0, "radius": 2},
            "foliage_provider": dict(leaves, id=k(colour + "_lunar_leaves")), "ignore_vines": True,
            "minimum_size": {"type": "minecraft:two_layers_feature_size"},
            "trunk_placer": {"type": "minecraft:straight_trunk_placer", "base_height": 6, "height_rand_a": 3, "height_rand_b": 0},
            "trunk_provider": log})
        write(os.path.join(wg, "feature", "starlight", "lunar_%s_huge.json" % colour), {
            "type": "minecraft:tree", "below_trunk_provider": soil, "decorators": [],
            "foliage_placer": {"type": "minecraft:fancy_foliage_placer", "height": 4, "offset": 4, "radius": 2},
            "foliage_provider": dict(leaves, id=k(colour + "_lunar_leaves")), "ignore_vines": True,
            "minimum_size": {"type": "minecraft:two_layers_feature_size", "limit": 0, "min_clipped_height": 4, "upper_size": 0},
            "trunk_placer": {"type": "minecraft:fancy_trunk_placer", "base_height": 10, "height_rand_a": 6, "height_rand_b": 0},
            "trunk_provider": log})
    sapling = {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:would_survive", "state": k("lunar_sapling")}}

    def pick(default, *chances):
        return {"type": "minecraft:random_selector", "default": {"feature": k(default), "placement": [sapling]},
                "features": [{"chance": c, "feature": {"feature": k(f), "placement": [sapling]}} for f, c in chances]}
    write(os.path.join(wg, "feature", "starlight", "starlight_forest_trees.json"), pick("starlight/lunar", ("starlight/lunar_huge", 0.85)))
    # the dense forest's trees wear coloured leaves, with now and then a huge glowing or (rarely) shining mushroom among them,
    # as upstream
    write(os.path.join(wg, "feature", "starlight", "dense_forest_lunar.json"),
          pick("starlight/lunar", ("starlight/lunar_cyan", 0.4), ("starlight/lunar_purple", 0.5)))
    write(os.path.join(wg, "feature", "starlight", "dense_forest_trees.json"), {
        "type": "minecraft:random_selector", "default": {"feature": k("starlight/dense_forest_lunar"), "placement": []},
        "features": [{"chance": 0.1, "feature": {"feature": k("starlight/huge_glowing_mushroom"), "placement": []}},
                     {"chance": 0.01, "feature": {"feature": k("starlight/huge_shining_mushroom"), "placement": []}}]})

    def tree(name, trunk, foliage, leaves_id, log_id, decorators=()):
        write(os.path.join(wg, "feature", "starlight", name + ".json"), {
            "type": "minecraft:tree", "below_trunk_provider": soil, "decorators": list(decorators), "foliage_placer": foliage,
            "foliage_provider": dict(leaves, id=k(leaves_id)), "ignore_vines": True, "minimum_size": {"type": "minecraft:two_layers_feature_size"},
            "trunk_placer": trunk, "trunk_provider": dict(log, id=k(log_id))})
    # upstream's northland trees are vanilla shapes: a giant pine, a tall one and a thin one
    pine = lambda lo, hi, offset: {"type": "minecraft:mega_pine_foliage_placer", "crown_height": {"type": "minecraft:uniform",
                                   "max_inclusive": hi, "min_inclusive": lo}, "offset": offset, "radius": 0}
    straight = lambda base, a, b: {"type": "minecraft:straight_trunk_placer", "base_height": base, "height_rand_a": a, "height_rand_b": b}
    tree("northland", {"type": "minecraft:giant_trunk_placer", "base_height": 10, "height_rand_a": 2, "height_rand_b": 10}, pine(13, 17, 0),
         "northland_leaves", "northland_log")
    tree("northland_tall", straight(18, 2, 5), pine(9, 12, 1), "northland_leaves", "northland_log")
    tree("northland_thin", straight(6, 2, 5), pine(5, 8, 1), "northland_leaves", "northland_log")
    # upstream's scarlet tree has its own crown; here a round one on its tall trunk
    tree("scarlet", straight(10, 2, 10), {"type": "minecraft:blob_foliage_placer", "height": 4, "offset": 0, "radius": 3},
         "scarlet_leaves", "scarlet_log")
    write(os.path.join(wg, "feature", "starlight", "taiga_forest_trees.json"),
          pick("starlight/northland", ("starlight/northland_thin", 0.25), ("starlight/northland_tall", 0.25)))
    write(os.path.join(wg, "feature", "starlight", "scarlet_forest_trees.json"), pick("starlight/scarlet"))
    # upstream's torreya grows a 32-block trunk with layers of branches and its own crown, hung with glowing vines; until
    # its shape is ported it is a tall straight trunk under a long pine crown of torreya leaves, with the vines
    # (the vines and the fantagrass start as a tip under the leaves and grow down from there; upstream hangs them full length)
    hang = lambda plant, chance: {"type": "minecraft:attached_to_leaves", "block_provider": {"id": k(plant)}, "directions": ["down"],
                                  "exclusion_radius_xz": 0, "exclusion_radius_y": 0, "probability": chance, "required_empty_blocks": 2}
    tree("torreya", straight(26, 2, 8), pine(14, 18, 1), "torreya_leaves", "torreya_log", [hang("torreya_vines", 0.125)])
    write(os.path.join(wg, "feature", "starlight", "torreya_forest.json"), pick("starlight/torreya"))
    # upstream's banyins branch out from their trunk (a giant trunk for the huge one) under round crowns, with roots at their
    # foot and fantagrass hanging from their leaves; until their shapes are ported they are vanilla shapes of banyin wood, hung
    # with the fantagrass
    blob = lambda r, h: {"type": "minecraft:blob_foliage_placer", "height": h, "offset": 0, "radius": r}
    tree("banyin", straight(6, 2, 4), blob(3, 3), "banyin_leaves", "banyin_log", [hang("hanging_fantagrass", 0.3)])
    tree("banyin_huge", {"type": "minecraft:giant_trunk_placer", "base_height": 7, "height_rand_a": 2, "height_rand_b": 4}, blob(4, 4),
         "banyin_leaves", "banyin_log", [hang("hanging_fantagrass", 0.3)])
    # upstream's huge glowing mushroom has its own wide cap; here vanilla's red mushroom shape in glowing mushroom blocks
    faces = lambda up, down: {"down": down, "east": "true", "north": "true", "south": "true", "up": up, "west": "true"}
    write(os.path.join(wg, "feature", "starlight", "huge_glowing_mushroom.json"), {
        "type": "minecraft:huge_red_mushroom", "can_place_on": {"type": "minecraft:matching_block_tag", "tag": "minecraft:dirt"},
        "cap_provider": {"id": k("glowing_mushroom_block"), "properties": faces("true", "false")},
        "stem_provider": {"id": k("glowing_mushroom_stem"), "properties": faces("false", "false")}, "foliage_radius": 3})
    # upstream's huge shining mushroom has its own cap; here vanilla's flat brown mushroom shape in shining mushroom blocks
    write(os.path.join(wg, "feature", "starlight", "huge_shining_mushroom.json"), {
        "type": "minecraft:huge_brown_mushroom", "can_place_on": {"type": "minecraft:matching_block_tag", "tag": "minecraft:dirt"},
        "cap_provider": {"id": k("shining_mushroom_block"), "properties": faces("true", "false")},
        "stem_provider": {"id": k("shining_mushroom_stem"), "properties": faces("false", "false")}, "foliage_radius": 3})
    # the mushroom isle's: huge glowing and shining mushrooms, as upstream
    write(os.path.join(wg, "feature", "starlight", "mushroom_forest.json"), {
        "type": "minecraft:random_selector", "default": {"feature": k("starlight/huge_glowing_mushroom"), "placement": []},
        "features": [{"chance": 0.6, "feature": {"feature": k("starlight/huge_glowing_mushroom"), "placement": []}},
                     {"chance": 0.4, "feature": {"feature": k("starlight/huge_shining_mushroom"), "placement": []}}]})
    # the swamp's: banyins, big and small, and now and then a huge glowing mushroom, as upstream
    write(os.path.join(wg, "feature", "starlight", "swamp_forest.json"), {
        "type": "minecraft:random_selector", "default": {"feature": k("starlight/banyin"), "placement": [sapling]},
        "features": [{"chance": 0.6, "feature": {"feature": k("starlight/banyin"), "placement": [sapling]}},
                     {"chance": 0.3, "feature": {"feature": k("starlight/banyin_huge"), "placement": [sapling]}},
                     {"chance": 0.1, "feature": {"feature": k("starlight/huge_glowing_mushroom"), "placement": []}}]})
    # the scrubland's lunar trees in all three colours, small and big, as upstream: groves of small ones where a broad noise
    # is high, stretches of big ones elsewhere
    write(os.path.join(wg, "feature", "starlight", "lunar_colored_small.json"),
          pick("starlight/lunar", ("starlight/lunar_cyan", 0.25), ("starlight/lunar_purple", 0.25)))
    write(os.path.join(wg, "feature", "starlight", "lunar_colored_huge.json"),
          pick("starlight/lunar_huge", ("starlight/lunar_cyan_huge", 0.25), ("starlight/lunar_purple_huge", 0.25)))
    write(os.path.join(wg, "feature", "starlight", "scrubland_forest.json"), {
        "type": k("starlight/noise_choice"), "noise_scale": 0.01, "noise_level": -0.4,
        "feature_true": k("starlight/lunar_colored_small"), "feature_false": k("starlight/lunar_colored_huge")})

    def count(*weights):
        return {"type": "minecraft:count", "count": {"type": "minecraft:weighted_list", "distribution": [
            {"data": d, "weight": w} for d, w in weights]}}
    on_ground = [{"type": "minecraft:in_square"}, {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0},
                 {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR"}, {"type": "minecraft:biome"}]
    placed = {
        "starlight_forest_trees": ("starlight/starlight_forest_trees", [count((8, 9), (9, 1))] + on_ground),
        "dense_forest_trees": ("starlight/dense_forest_trees", [count((9, 9), (11, 1))] + on_ground),
        "scarlet_forest_trees": ("starlight/scarlet_forest_trees", [count((6, 9), (8, 1))] + on_ground),
        "taiga_forest_trees": ("starlight/taiga_forest_trees", [count((6, 4), (8, 1))] + on_ground),
        "sparse_forest_trees": ("starlight/starlight_forest_trees", [{"type": "minecraft:rarity_filter", "chance": 6}, count((1, 9), (3, 1))]
                                + on_ground),
    }
    placed["permafrost_forest_trees"] = ("starlight/permafrost_forest_trees", [count((4, 4), (6, 1))] + on_ground)
    placed["torreya_forest"] = ("starlight/torreya_forest", [count((8, 9), (9, 1))] + on_ground)
    placed["scrubland_forest"] = ("starlight/scrubland_forest", [count((1, 9), (6, 1))] + on_ground)
    placed["swamp_forest"] = ("starlight/swamp_forest", [count((4, 9), (5, 1))] + on_ground)
    placed["mushroom_forest"] = ("starlight/mushroom_forest", [count((1, 19), (4, 1))] + on_ground)
    write(os.path.join(wg, "feature", "starlight", "permafrost_forest_trees.json"),
          pick("starlight/northland", ("starlight/northland", 0.25)))
    for name, (feature, placement) in placed.items():
        write(os.path.join(wg, "placed_feature", "starlight", name + ".json"), {"feature": k(feature), "placement": placement})
    vegetation(wg)
    upstream_features(wg)


# upstream's ground-plant patches: plant -> weight, as upstream's (one patch of 48 tries a chunk)
_LUSH = [("night_sprouts", 2), ("small_night_sprouts", 2), ("glowing_night_sprouts", 2), ("small_glowing_night_sprouts", 2),
         ("lunar_grass", 2), ("glowing_lunar_grass", 2), ("crescent_grass", 2), ("glowing_crescent_grass", 2), ("parasol_grass", 2),
         ("glowing_parasol_grass", 2), ("lunar_bush", 2), ("glowing_lunar_bush", 2), ("tall_crescent_grass", 1),
         ("tall_glowing_crescent_grass", 1)]
PATCHES = {
    "forest_vegetation": _LUSH + [("gladespike", 2), ("vividstalk", 1), ("tall_gladespike", 1), ("moonlight_bush", 1),
                                  ("moonlight_bush[berries=true]", 1), ("glintgrass", 1), ("pink_rose", 2), ("pink_rose_bush", 1),
                                  ("starlight_torchflower", 2), ("whisperbloom", 2), ("starlight_flower", 2)],
    "plains_vegetation": _LUSH + [("gladespike", 2), ("vividstalk", 1), ("tall_gladespike", 1), ("moonlight_bush", 1),
                                  ("moonlight_bush[berries=true]", 1), ("glintgrass", 5), ("pink_rose", 2), ("pink_rose_bush", 1),
                                  ("starlight_torchflower", 2), ("whisperbloom", 2), ("starlight_flower", 2)],
    "permafrost_forest_vegetation": _LUSH + [("conebloom", 2), ("vividstalk", 1), ("whisperbloom", 2), ("starlight_flower", 2)],
    "scarlet_forest_vegetation": [("orange_scarlet_bud", 1), ("purple_scarlet_bud", 1), ("red_scarlet_bud", 1), ("scarlet_grass", 1),
                                  ("mauve_fern", 1), ("whisperbloom", 1), ("withered_starlight_flower", 1), ("aureate_flower", 1)],
}
PATCH_TRIES = 48


def plant_state(entry):
    """`name` or `name[key=value]` -> a block state as 26.3 writes it (a bare id, or id and properties); tall plants stand on
    their lower half."""
    name, _, props = entry.partition("[")
    properties = dict(kv.split("=") for kv in props.rstrip("]").split(",")) if props else {}
    if BLOCKS[name][0] == "tall_shears":
        properties["half"] = "lower"
    return {"id": k(name), "properties": properties} if properties else k(name)


def vegetation(wg):
    for name, plants in PATCHES.items():
        write(os.path.join(wg, "feature", "starlight", name + ".json"), {"type": "minecraft:simple_block", "to_place": {
            "type": "minecraft:weighted", "entries": [{"data": plant_state(p), "weight": w} for p, w in plants]}})
        spread = {"type": "minecraft:trapezoid", "max": 7, "min": -7, "plateau": 0}
        write(os.path.join(wg, "placed_feature", "starlight", name + ".json"), {"feature": k("starlight/" + name), "placement": [
            {"type": "minecraft:in_square"}, {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"}, {"type": "minecraft:biome"},
            {"type": "minecraft:count", "count": PATCH_TRIES},
            {"type": "minecraft:offset", "x": spread, "y": {"type": "minecraft:trapezoid", "max": 3, "min": -3, "plateau": 0}, "z": spread},
            {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"}}]})


# upstream's features taken as they are (vanilla ores, or our ports of its own shapes): name -> its configured feature's name
UPSTREAM_FEATURES = {f: f.replace("upper_", "").replace("lower_", "") for f in ORE_FEATURES + ["sand_ore"]}
UPSTREAM_FEATURES.update({"stone_spike": "stone_spike", "ice_spike": "ice_spike", "glacite": "glacite", "ashen_snow": "ashen_snow"})
# (part 6: the desert's, the crystal caves' and the scrubland's)
UPSTREAM_FEATURES.update({f: f for f in ("desert_vegetation", "dead_lunar_tree", "lunaris_cactus", "crystal_caves_vegetation",
                                         "red_crystal_moss_patch", "blue_crystal_moss_patch", "starlight_crystal", "lush_monolith")})
UPSTREAM_FEATURES["torreya_forest_vegetation"] = "torreya_forest_vegetation"
# (part 8: the swamp's)
UPSTREAM_FEATURES.update({"upper_malarite_ore": "malarite_ore", "lower_malarite_ore": "malarite_ore",
                          "glowing_nightfall_mud_ore": "glowing_nightfall_mud_ore"})
UPSTREAM_FEATURES.update({f: f for f in ("swamp_vegetation", "water_surface_plant", "underground_swamp_vegetation", "swamp_water")})
# (part 9: the mushroom isle's)
UPSTREAM_FEATURES.update({f: f for f in ("mushroom_vegetation", "monolith")})
UPSTREAM_FEATURES.update({"red_crystal_moss_patch_ceiling": "red_crystal_moss_patch", "blue_crystal_moss_patch_ceiling": "blue_crystal_moss_patch",
                          "starlight_crystal_surface": "starlight_crystal"})
# (part 10: what hangs in the caves, and the reeds by the water; each biome takes those upstream gives it)
CAVE_FEATURES = ("waterside_vegetation", "cave_moss", "cave_moss_vein", "cave_moss_patch", "cave_vine", "hanging_fantagrass")
# (part 11: the hot springs and the huge bouldershrooms, likewise)
CAVE_FEATURES += ("hot_spring", "bouldershroom")
# (part 12: the stellagmites, and the fallen logs of the forests and the swamp)
CAVE_FEATURES += ("stellagmite", "fallen_lunar_log", "fallen_northland_log", "fallen_scarlet_log", "fallen_banyin_log")
UPSTREAM_FEATURES.update({f: f for f in CAVE_FEATURES})
# upstream's own feature types and what they are here (those with no settings)
OWN_TYPES = {"eternal_starlight:glacite": "starlight/glacite", "eternal_starlight:ashen_snow": "starlight/ashen_snow",
             "eternal_starlight:dead_lunar_tree": "starlight/dead_lunar_tree", "eternal_starlight:starlight_crystal": "starlight/starlight_crystal",
             "eternal_starlight:swamp_water": "starlight/swamp_water", "eternal_starlight:bouldershroom": "starlight/bouldershroom",
             "eternal_starlight:stellagmite": "starlight/stellagmite"}
# upstream's tags and what they are here
TAG_NAMES = {"eternal_starlight:base_stone_starlight": k("starlight/base_stone")}


def ported_block(ident):
    """An upstream block id as ours; None if it isn't ported (yet)."""
    if not ident.startswith(OLD + ":"):
        return ident
    name = ident[len(OLD) + 1:]
    return k(name) if name in BLOCKS else None


def block_state(st):
    """An upstream block state ({"Name", "Properties"}) as 26.3 writes it; None if its block isn't ported."""
    name = ported_block(st["Name"])
    if name is None:
        return None
    return {"id": name, "properties": st["Properties"]} if st.get("Properties") else name


def spike(cfg):
    """Upstream's spike configuration as our starlight/spike's (ranges as [min, max]; a weighted stone as block and rare_block)."""
    rng = lambda v: [v["min_inclusive"], v["max_inclusive"]] if isinstance(v, dict) else [v, v]
    out = {"type": k("starlight/spike")}
    prov = cfg["spike"]
    if prov["type"] == "minecraft:simple_state_provider":
        out["block"] = ported_block(prov["state"]["Name"])
    else:
        entries = sorted(prov["entries"], key=lambda e: -e["weight"])
        out["block"] = ported_block(entries[0]["data"]["Name"])
        out["rare_block"] = ported_block(entries[1]["data"]["Name"])
        out["rare_odds"] = sum(e["weight"] for e in entries) // entries[1]["weight"]
    for key in ("height", "radius", "minor_count", "minor_height", "minor_radius"):
        out[key] = rng(cfg[key])
    return out


def upstream_features(wg):
    """Upstream's configured and placed features for UPSTREAM_FEATURES, in 26.3's forms: ores keep the targets that are
    ported; its own feature types become ours; its own placement filters (structure and height checks) are dropped."""
    root = up("generated", "resources", "data", OLD, "worldgen")
    for placed_name, conf_name in UPSTREAM_FEATURES.items():
        c = read(os.path.join(root, "configured_feature", conf_name + ".json"))
        if c["type"] == "minecraft:ore":
            cfg = c["config"]
            targets = []
            for t in cfg["targets"]:
                st = block_state(t["state"])
                target = dict(t["target"])
                if "block" in target:
                    target["block"] = ported_block(target["block"])
                if "tag" in target:
                    target["tag"] = TAG_NAMES.get(target["tag"], target["tag"])
                if st is not None and target.get("block", "") is not None:
                    targets.append({"state": st, "target": target})
            conf = {"type": "minecraft:ore", "discard_chance_on_air_exposure": cfg["discard_chance_on_air_exposure"], "size": cfg["size"],
                    "targets": targets}
        elif c["type"] == "eternal_starlight:spike":
            conf = spike(c["config"])
        else:
            conf, extra = feature(c)
        write(os.path.join(wg, "feature", "starlight", conf_name + ".json"), conf)
        p = read(os.path.join(root, "placed_feature", placed_name + ".json"))
        placement = placements(p["placement"])
        if c["type"] == "minecraft:random_patch":
            placement += extra
        write(os.path.join(wg, "placed_feature", "starlight", placed_name + ".json"),
              {"feature": k("starlight/" + conf_name), "placement": placement})


def state_provider(prov):
    """An upstream block state provider as 26.3 writes it (a bare state, or weighted states with the unported left out)."""
    if prov["type"] == "minecraft:simple_state_provider":
        return block_state(prov["state"])
    if prov["type"] == "minecraft:weighted_state_provider":
        entries = [{"data": block_state(e["data"]), "weight": e["weight"]} for e in prov["entries"]]
        return {"type": "minecraft:weighted", "entries": [e for e in entries if e["data"] is not None]}
    if prov["type"] == "minecraft:randomized_int_state_provider":
        # (a property picked evenly from a range: here each value of it as a weighted state)
        src = prov["source"]
        states = ([(src["state"], 1)] if src["type"] == "minecraft:simple_state_provider" else
                  [(e["data"], e["weight"]) for e in src["entries"]])
        vals = prov["values"]
        lo, hi = (vals["min_inclusive"], vals["max_inclusive"]) if isinstance(vals, dict) else (vals, vals)
        entries = []
        for st, weight in states:
            for v in range(lo, hi + 1):
                entries.append({"data": block_state(dict(st, Properties=dict(st.get("Properties", {}), **{prov["property"]: str(v)}))),
                                "weight": weight})
        return {"type": "minecraft:weighted", "entries": [e for e in entries if e["data"] is not None]}
    raise SystemExit("unknown state provider " + prov["type"])


def predicate(pr):
    """An upstream block predicate as 26.3 writes it."""
    out = dict(pr)
    if pr["type"] == "minecraft:matching_blocks":
        out["blocks"] = ported_block(pr["blocks"]) if isinstance(pr["blocks"], str) else [ported_block(b) for b in pr["blocks"]]
    elif pr["type"] == "minecraft:would_survive":
        out["state"] = block_state(pr["state"])
    elif pr["type"] in ("minecraft:all_of", "minecraft:any_of"):
        out["predicates"] = [predicate(x) for x in pr["predicates"]]
    return out


def placements(mods):
    """Upstream's placement modifiers as 26.3 writes them; its own (structure and height checks) are dropped."""
    out = []
    for m in mods:
        if m["type"].startswith(OLD + ":"):
            continue
        if m["type"] == "minecraft:random_offset":
            m = {"type": "minecraft:offset", "x": m["xz_spread"], "y": m["y_spread"], "z": m["xz_spread"]}
        elif m["type"] == "minecraft:block_predicate_filter":
            m = dict(m, predicate=predicate(m["predicate"]))
        elif m["type"] == "minecraft:environment_scan":
            m = dict(m, allowed_search_condition=predicate(m["allowed_search_condition"]), target_condition=predicate(m["target_condition"]))
        out.append(m)
    return out


def feature(c):
    """An upstream configured feature as 26.3 writes it, and (for a patch) the placement that scatters it, as upstream's
    tries and spread."""
    cfg = c.get("config", {})
    if c["type"] == "minecraft:random_patch":
        inner, _ = feature(cfg["feature"]["feature"])
        spread = lambda n: {"type": "minecraft:trapezoid", "max": n, "min": -n, "plateau": 0}
        extra = [{"type": "minecraft:count", "count": cfg["tries"]},
                 {"type": "minecraft:offset", "x": spread(cfg["xz_spread"]), "y": spread(cfg["y_spread"]), "z": spread(cfg["xz_spread"])}]
        return inner, extra + placements(cfg["feature"]["placement"])
    if c["type"] == "minecraft:simple_block":
        return {"type": c["type"], "to_place": state_provider(cfg["to_place"])}, []
    if c["type"] == "minecraft:block_column":
        return {"type": c["type"], "allowed_placement": predicate(cfg["allowed_placement"]), "direction": cfg["direction"],
                "prioritize_tip": cfg["prioritize_tip"],
                "layers": [{"height": l["height"], "provider": state_provider(l["provider"])} for l in cfg["layers"]]}, []
    if c["type"] == "eternal_starlight:fallen_log":
        # upstream's fallen log is a backport of vanilla's fallen tree; its "log top" decorator is vanilla's attached to logs
        def decorator(d):
            if d["type"] == "eternal_starlight:log_top":
                return {"type": "minecraft:attached_to_logs", "block_provider": state_provider(d["decoration"]),
                        "directions": d["directions"], "probability": d["probability"]}
            return d
        return {"type": "minecraft:fallen_tree", "trunk_provider": state_provider(cfg["trunk_provider"]), "log_length": cfg["log_length"],
                "stump_decorators": [decorator(d) for d in cfg["stump_decorators"]],
                "log_decorators": [decorator(d) for d in cfg["log_decorators"]]}, []
    if c["type"] == "eternal_starlight:lake":
        # upstream's lake is vanilla's, with its rim's stone picked block by block; vanilla's picks it once a lake
        return {"type": "minecraft:lake", "barrier": state_provider(cfg["barrier"]), "fluid": state_provider(cfg["fluid"]),
                "can_place_feature": {"type": "minecraft:true"},
                "can_replace_with_air_or_fluid": {"type": "minecraft:not", "predicate": {
                    "type": "minecraft:matching_block_tag", "tag": "minecraft:features_cannot_replace"}},
                "can_replace_with_barrier": {"type": "minecraft:not", "predicate": {
                    "type": "minecraft:matching_block_tag", "tag": "minecraft:features_cannot_replace"}}}, []
    if c["type"] == "minecraft:multiface_growth":
        return dict(cfg, type=c["type"], block=ported_block(cfg["block"]), can_be_placed_on=[
            b for b in (ported_block(x) for x in cfg["can_be_placed_on"]) if b is not None]), []
    rng = lambda v: [v["min_inclusive"], v["max_inclusive"]] if isinstance(v, dict) else [v, v]
    if c["type"] == "eternal_starlight:block_patch":
        return {"type": k("starlight/block_patch"), "block": ported_block(cfg["place_state"]["state"]["Name"]),
                "replaceable": cfg["replaceable"].lstrip("#"), "size": rng(cfg["size"])}, []
    if c["type"] == "eternal_starlight:pillar":
        # (upstream's lush monolith also hangs cave vines and moss on its sides, which it doesn't here yet)
        out = {"type": k("starlight/pillar")}
        prov = cfg["pillar"]
        entries = sorted(prov["entries"], key=lambda e: -e["weight"])
        out["block"] = ported_block(entries[0]["data"]["Name"])
        out["rare_block"] = ported_block(entries[1]["data"]["Name"])
        out["rare_odds"] = sum(e["weight"] for e in entries) // entries[1]["weight"]
        for ours_key, theirs_key in (("height", "height"), ("radius", "radius"), ("lean", "rotation")):
            out[ours_key] = rng(cfg[theirs_key])
        return out, []
    return {"type": k(OWN_TYPES[c["type"]])}, []


def biomes():
    """The ported biomes, from upstream's: the same colours, weather and bats; upstream's own creatures come with their own
    parts, and its decorations with the blocks they are made of."""
    wg = os.path.join(DATA, NS, "worldgen")
    for name, vegetation in PORTED.items():
        theirs_biome = read(up("generated", "resources", "data", OLD, "worldgen", "biome", name + ".json"))
        fx = theirs_biome["effects"]

        def hexc(v):
            return "#%06x" % v
        spawns = {}
        for cat, entries in theirs_biome["spawners"].items():
            kept = [{"type": e["type"], "count": {"type": "minecraft:uniform", "max_inclusive": e["maxCount"], "min_inclusive": e["minCount"]}
                     if e["maxCount"] != e["minCount"] else e["minCount"], "weight": e["weight"]} for e in entries if e["type"].startswith("minecraft:")]
            if kept:
                spawns[cat] = kept
        features = [[] for _ in range(11)]
        features[6] = [k("starlight/" + f) for f in ORE_FEATURES + (["sand_ore"] if name in SEAS else [])]
        for step, own in OWN_FEATURES.get(name, {}).items():
            features[step] += [k("starlight/" + f) for f in own]
        features[9] = [f if ":" in f else k(f) for f in vegetation]
        # upstream's own features in this biome that are ported, at their steps and before the rest
        for step, theirs_step in enumerate(theirs_biome["features"]):
            here = [k("starlight/" + f.split(":")[1]) for f in theirs_step if f.split(":")[1] in CAVE_FEATURES]
            features[step] = here + features[step]
        features[10] = ["minecraft:freeze_top_layer"]
        write(os.path.join(wg, "biome", name + ".json"), {
            "attributes": {
                "minecraft:gameplay/creature_world_gen_spawn_probability": theirs_biome["creature_spawn_probability"],
                "minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category": spawns}, "modifier": "overlay"},
                "minecraft:visual/fog_color": hexc(fx["fog_color"]),
                "minecraft:visual/sky_color": hexc(fx["sky_color"]),
                "minecraft:visual/water_fog_color": hexc(fx["water_fog_color"])},
            "carvers": [],
            "downfall": theirs_biome["downfall"],
            "effects": dict({"water_color": hexc(fx["water_color"])},
                            **{c: hexc(fx[c]) for c in ("grass_color", "foliage_color") if c in fx}),
            "features": features,
            "has_precipitation": theirs_biome["has_precipitation"],
            "temperature": theirs_biome["temperature"]})
    write(os.path.join(DATA, NS, "tags", "worldgen", "biome", "starlight", "in_starlight.json"), {"values": [k(b) for b in PORTED]})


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
    read_climate()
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

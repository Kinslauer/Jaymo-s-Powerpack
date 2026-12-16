"""Build the Jaymo pack port of Integrated Villages (CraisinLord, All Rights Reserved; ported with permission).

Integrated Villages is data on top of Integrated API, which has a Fabric 26.3 build the pack ships. Its own code only
merges pool additions (done here, once), imports other mods' loot (not wanted) and has a config and two mixins (turning
vanilla villages off, /locate help), so the port is data only. Its buildings are made of Create, Supplementaries,
Quark, Farmer's Delight and other mods' blocks, none of which the pack has: every one is turned into a vanilla block
here (see `block()` and its tables), and modded items, entities and block entities are turned into vanilla ones or
removed. The data comes from the 1.21.1 NeoForge build of the same release (1.4.0), which is already in the modern
format; its structures are upgraded to 26.3 by the game's own data fixers when they load.

Rebuild: `pip install nbtlib numpy`, then `python ports/integrated-villages/build_port.py`. Copy build/*.jar into dist/
after checking. The upstream jar is kept as upstream.jar.
"""
import collections
import copy
import gzip
import io
import json
import re
import sys
import zipfile
from pathlib import Path

import nbtlib
from nbtlib import Compound, List, String

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent))
import legacy_26_3  # noqa: E402

VERSION = '1.4.0+jaymo.26.3'
VANILLA_BLOCKS = set((ROOT / 'vanilla_blocks_26.3.txt').read_text().split())
VANILLA_ITEMS = set((ROOT / 'vanilla_items_26.3.txt').read_text().split())
out = {}
report = collections.Counter()      # modded block -> how many placed blocks fell back to air without a rule
mapped = collections.Counter()      # (modded block, vanilla block) -> count


def put(name, value):
    out[name] = (json.dumps(value, indent=2) + '\n').encode()


def mc(path):
    return 'minecraft:' + path


def is_vanilla_block(name):
    return name.startswith('minecraft:') and name[10:] in VANILLA_BLOCKS


# ---------------------------------------------------------------------------------------------------------------------
# Block families: a full block and its stairs, slab and wall, so a modded block of some shape keeps that shape.
# ---------------------------------------------------------------------------------------------------------------------

WOODS = ['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'pale_oak', 'bamboo', 'crimson',
         'warped']
COLORS = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple',
          'blue', 'brown', 'green', 'red', 'black']
COPPER_STATES = ['', 'exposed_', 'weathered_', 'oxidized_']


def fam(full, stairs=None, slab=None, wall=None):
    return {'full': full, 'stairs': stairs, 'slab': slab, 'wall': wall}


# Create's stone palettes, each as (rough, polished, bricks) vanilla families picked by colour.
CREATE_STONES = {
    'granite': (fam('granite', 'granite_stairs', 'granite_slab', 'granite_wall'),
                fam('polished_granite', 'polished_granite_stairs', 'polished_granite_slab', 'granite_wall'),
                fam('polished_granite', 'polished_granite_stairs', 'polished_granite_slab', 'granite_wall')),
    'diorite': (fam('diorite', 'diorite_stairs', 'diorite_slab', 'diorite_wall'),
                fam('polished_diorite', 'polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall'),
                fam('polished_diorite', 'polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall')),
    'andesite': (fam('andesite', 'andesite_stairs', 'andesite_slab', 'andesite_wall'),
                 fam('polished_andesite', 'polished_andesite_stairs', 'polished_andesite_slab', 'andesite_wall'),
                 fam('polished_andesite', 'polished_andesite_stairs', 'polished_andesite_slab', 'andesite_wall')),
    'calcite': (fam('calcite', 'diorite_stairs', 'diorite_slab', 'diorite_wall'),
                fam('polished_diorite', 'polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall'),
                fam('polished_diorite', 'polished_diorite_stairs', 'polished_diorite_slab', 'diorite_wall')),
    'dripstone': (fam('packed_mud', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall'),
                  fam('mud_bricks', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall'),
                  fam('mud_bricks', 'mud_brick_stairs', 'mud_brick_slab', 'mud_brick_wall')),
    'deepslate': (fam('cobbled_deepslate', 'cobbled_deepslate_stairs', 'cobbled_deepslate_slab', 'cobbled_deepslate_wall'),
                  fam('polished_deepslate', 'polished_deepslate_stairs', 'polished_deepslate_slab', 'polished_deepslate_wall'),
                  fam('deepslate_bricks', 'deepslate_brick_stairs', 'deepslate_brick_slab', 'deepslate_brick_wall')),
    'tuff': (fam('tuff', 'tuff_stairs', 'tuff_slab', 'tuff_wall'),
             fam('polished_tuff', 'polished_tuff_stairs', 'polished_tuff_slab', 'polished_tuff_wall'),
             fam('tuff_bricks', 'tuff_brick_stairs', 'tuff_brick_slab', 'tuff_brick_wall')),
    'limestone': (fam('sandstone', 'sandstone_stairs', 'sandstone_slab', 'sandstone_wall'),
                  fam('smooth_sandstone', 'smooth_sandstone_stairs', 'smooth_sandstone_slab', 'sandstone_wall'),
                  fam('cut_sandstone', 'smooth_sandstone_stairs', 'cut_sandstone_slab', 'sandstone_wall')),
    'scoria': (fam('blackstone', 'blackstone_stairs', 'blackstone_slab', 'blackstone_wall'),
               fam('polished_blackstone', 'polished_blackstone_stairs', 'polished_blackstone_slab', 'polished_blackstone_wall'),
               fam('polished_blackstone_bricks', 'polished_blackstone_brick_stairs', 'polished_blackstone_brick_slab',
                   'polished_blackstone_brick_wall')),
    'asurine': (fam('prismarine', 'prismarine_stairs', 'prismarine_slab', 'prismarine_wall'),
                fam('dark_prismarine', 'dark_prismarine_stairs', 'dark_prismarine_slab', 'prismarine_wall'),
                fam('prismarine_bricks', 'prismarine_brick_stairs', 'prismarine_brick_slab', 'prismarine_wall')),
    'crimsite': (fam('red_nether_bricks', 'red_nether_brick_stairs', 'red_nether_brick_slab', 'red_nether_brick_wall'),) * 3,
    'ochrum': (fam('red_sandstone', 'red_sandstone_stairs', 'red_sandstone_slab', 'red_sandstone_wall'),
               fam('smooth_red_sandstone', 'smooth_red_sandstone_stairs', 'smooth_red_sandstone_slab', 'red_sandstone_wall'),
               fam('cut_red_sandstone', 'smooth_red_sandstone_stairs', 'cut_red_sandstone_slab', 'red_sandstone_wall')),
    'veridium': (fam('mossy_cobblestone', 'mossy_cobblestone_stairs', 'mossy_cobblestone_slab', 'mossy_cobblestone_wall'),
                 fam('mossy_stone_bricks', 'mossy_stone_brick_stairs', 'mossy_stone_brick_slab', 'mossy_stone_brick_wall'),
                 fam('mossy_stone_bricks', 'mossy_stone_brick_stairs', 'mossy_stone_brick_slab', 'mossy_stone_brick_wall')),
}
CREATE_STONE_RE = re.compile(r'(cut_|polished_cut_|small_|layered_)?(' + '|'.join(CREATE_STONES) +
                             r')(_bricks?|_pillar)?(_stairs|_slab|_wall)?')


def family_of(full):
    """The vanilla family of the vanilla full block `full` (a path): its stairs, slab and wall where they exist."""
    bases = [full]
    for suffix, base in (('_planks', ''), ('_bricks', '_brick'), ('_tiles', '_tile'), ('s', '')):
        if full.endswith(suffix):
            bases.append(full[:-len(suffix)] + base)
    for wood in WOODS:
        if re.fullmatch(r'(stripped_)?' + wood + r'_(log|wood|stem|hyphae)|' + wood + r'_planks|(stripped_)?' + wood +
                        r'_block', full):
            bases.append(wood)
    if full.endswith('copper') or full.endswith('copper_block'):
        bases.append(full.replace('copper_block', 'cut_copper').replace('copper', 'cut_copper')
                     if 'cut_copper' not in full else full)
    special = {'mud': 'mud_brick', 'packed_mud': 'mud_brick', 'muddy_mangrove_roots': 'mud_brick', 'stone': 'stone',
               'smooth_stone': 'smooth_stone', 'deepslate': 'cobbled_deepslate', 'quartz_block': 'quartz',
               'smooth_quartz': 'smooth_quartz', 'purpur_block': 'purpur', 'bone_block': 'smooth_quartz',
               'calcite': 'diorite', 'dripstone_block': 'mud_brick'}
    if full in special:
        bases.append(special[full])
    result = fam(full)
    for shape in ('stairs', 'slab', 'wall'):
        for base in bases:
            if base + '_' + shape in VANILLA_BLOCKS:
                result[shape] = base + '_' + shape
                break
    return result


def wood_of(path):
    for wood in sorted(WOODS, key=len, reverse=True):
        if wood in path:
            return wood
    return None


def trapdoor_of(material):
    """A trapdoor that looks like `material` (a path), or None."""
    wood = wood_of(material)
    if wood:
        return wood + '_trapdoor'
    if 'copper' in material:
        waxed = 'waxed_' if 'waxed' in material else ''
        state = next((s for s in COPPER_STATES[1:] if s in material), '')
        return waxed + state + 'copper_trapdoor'
    if 'iron' in material:
        return 'iron_trapdoor'
    return None


def color_of(path):
    for c in sorted(COLORS, key=len, reverse=True):
        if path.startswith(c + '_'):
            return c
    return None


# ---------------------------------------------------------------------------------------------------------------------
# Block rules. A rule returns (vanilla block path, properties) or None for air.
# ---------------------------------------------------------------------------------------------------------------------

AIR = None
# Plain renames (modded id -> vanilla path, or AIR). Properties are passed on: the game ignores ones a block doesn't
# have and uses defaults for missing ones.
EXACT = {
    # Create: machines and parts with no vanilla look-alike are left out; casings and blocks stand in for the rest.
    'create:andesite_casing': 'polished_andesite', 'create:brass_casing': 'waxed_cut_copper',
    'create:copper_casing': 'waxed_cut_copper', 'create:railway_casing': 'polished_blackstone',
    'create:industrial_iron_block': 'polished_deepslate', 'create:weathered_iron_block': 'polished_deepslate',
    'create:zinc_block': 'smooth_stone', 'create:brass_block': 'waxed_cut_copper',
    'create:andesite_alloy_block': 'polished_andesite', 'create:experience_block': AIR,
    'create:gearbox': 'polished_andesite', 'create:clutch': 'polished_andesite', 'create:gearshift': 'polished_andesite',
    'create:sequenced_gearshift': 'polished_andesite', 'create:encased_chain_drive': 'polished_andesite',
    'create:adjustable_chain_gearshift': 'polished_andesite', 'create:encased_fan': 'polished_andesite',
    'create:mechanical_bearing': 'polished_andesite', 'create:windmill_bearing': 'polished_andesite',
    'create:clockwork_bearing': 'waxed_cut_copper', 'create:rope_pulley': 'polished_andesite',
    'create:elevator_pulley': 'waxed_cut_copper', 'create:flywheel': AIR,
    'create:andesite_encased_shaft': 'polished_andesite', 'create:brass_encased_shaft': 'waxed_cut_copper',
    'create:andesite_encased_cogwheel': 'polished_andesite', 'create:brass_encased_cogwheel': 'waxed_cut_copper',
    'create:andesite_encased_large_cogwheel': 'polished_andesite',
    'create:brass_encased_large_cogwheel': 'waxed_cut_copper', 'create:metal_girder_encased_shaft': 'polished_basalt',
    'create:encased_fluid_pipe': 'waxed_cut_copper', 'create:fluid_tank': 'waxed_copper_grate',
    'create:item_vault': 'barrel', 'create:basin': 'cauldron', 'create:millstone': 'grindstone',
    'create:depot': 'smooth_stone_slab', 'create:turntable': 'smooth_stone_slab',
    'create:schematic_table': 'cartography_table', 'create:metal_girder': 'polished_basalt',
    'create:linear_chassis': 'stripped_spruce_log', 'create:secondary_linear_chassis': 'stripped_spruce_log',
    'create:radial_chassis': 'stripped_spruce_log', 'create:shaft': 'iron_chain', 'create:rope': 'iron_chain',
    'create:piston_extension_pole': 'iron_chain', 'create:gantry_shaft': 'iron_chain',
    'create:sail_frame': 'oak_fence', 'create:andesite_ladder': 'ladder', 'create:brass_ladder': 'ladder',
    'create:copper_ladder': 'ladder', 'create:andesite_bars': 'iron_bars', 'create:brass_bars': 'iron_bars',
    'create:andesite_scaffolding': 'scaffolding', 'create:brass_scaffolding': 'scaffolding',
    'create:copper_scaffolding': 'scaffolding', 'create:brass_door': 'waxed_copper_door',
    'create:copper_door': 'waxed_copper_door', 'create:andesite_door': 'spruce_door', 'create:train_door': 'spruce_door',
    'create:framed_glass_door': 'spruce_door', 'create:train_trapdoor': 'spruce_trapdoor',
    'create:framed_glass_trapdoor': 'waxed_copper_trapdoor', 'create:ornate_iron_window': 'glass',
    'create:ornate_iron_window_pane': 'iron_bars', 'create:framed_glass': 'glass',
    'create:vertical_framed_glass': 'glass', 'create:horizontal_framed_glass': 'glass', 'create:tiled_glass': 'glass',
    'create:framed_glass_pane': 'glass_pane', 'create:vertical_framed_glass_pane': 'glass_pane',
    'create:horizontal_framed_glass_pane': 'glass_pane', 'create:tiled_glass_pane': 'glass_pane',
    'create:andesite_table_cloth': 'gray_carpet', 'create:brass_table_cloth': 'yellow_carpet',
    'create:copper_table_cloth': 'orange_carpet', 'create:nixie_tube': AIR, 'create:honey': AIR,
    'create:chocolate': AIR, 'create:lit_blaze_burner': AIR, 'create:blaze_burner': AIR,
    # Supplementaries
    'supplementaries:ash_bricks': 'polished_blackstone_bricks', 'supplementaries:daub': 'calcite',
    'supplementaries:daub_frame': 'calcite', 'supplementaries:daub_brace': 'calcite',
    'supplementaries:daub_cross_brace': 'calcite', 'supplementaries:notice_board': 'spruce_planks',
    'supplementaries:item_shelf': 'spruce_shelf', 'supplementaries:urn': 'decorated_pot',
    'supplementaries:planter': 'packed_mud', 'supplementaries:pulley_block': 'stripped_spruce_log',
    'supplementaries:sconce': 'torch', 'supplementaries:sconce_wall': 'wall_torch',
    'supplementaries:sconce_soul': 'soul_torch', 'supplementaries:sconce_wall_soul': 'soul_wall_torch',
    'supplementaries:sconce_green': 'torch', 'supplementaries:sconce_wall_green': 'wall_torch',
    'supplementaries:checker_block': 'polished_diorite', 'supplementaries:stone_tile': 'stone_bricks',
    'supplementaries:gravel_bricks': 'tuff_bricks', 'supplementaries:suspicious_gravel_bricks': 'tuff_bricks',
    'supplementaries:raked_gravel': 'gravel', 'supplementaries:flint_block': 'smooth_basalt',
    'supplementaries:soap_block': 'white_concrete', 'supplementaries:blackstone_lamp': 'glowstone',
    'supplementaries:stone_lamp': 'glowstone', 'supplementaries:deepslate_lamp': 'glowstone',
    'supplementaries:end_stone_lamp': 'glowstone', 'supplementaries:redstone_illuminator': 'glowstone',
    'supplementaries:flax_block': 'hay_block', 'supplementaries:feather_block': 'white_wool',
    'supplementaries:wild_flax': 'fern', 'supplementaries:cog_block': 'waxed_cut_copper',
    'supplementaries:speaker_block': 'note_block', 'supplementaries:turn_table': 'smooth_stone',
    'supplementaries:fire_pit': 'campfire', 'supplementaries:iron_gate': 'iron_bars',
    'supplementaries:netherite_trapdoor': 'dark_oak_trapdoor', 'supplementaries:gold_trapdoor': 'dark_oak_trapdoor',
    'supplementaries:netherite_door': 'dark_oak_door', 'supplementaries:gold_door': 'dark_oak_door',
    'supplementaries:doormat': 'brown_carpet', 'supplementaries:pedestal': 'decorated_pot',
    'supplementaries:clock_block': 'spruce_planks', 'supplementaries:awning': 'white_carpet',
    'supplementaries:sack': 'brown_wool_slab', 'supplementaries:lunch_basket': 'barrel',
    'supplementaries:ash': 'light_gray_carpet', 'supplementaries:rope': 'iron_chain',
    'supplementaries:wicker_fence': 'bamboo_fence',
    # Quark
    'quark:paper_wall': 'white_stained_glass_pane', 'quark:paper_wall_big': 'white_stained_glass_pane',
    'quark:paper_wall_sakura': 'pink_stained_glass_pane', 'quark:paper_lantern': 'shroomlight',
    'quark:paper_lantern_sakura': 'shroomlight', 'quark:thatch': 'hay_block', 'quark:thatch_stairs': 'yellow_wool_stairs',
    'quark:thatch_slab': 'yellow_wool_slab', 'quark:shingles': 'granite', 'quark:white_shingles': 'polished_diorite',
    'quark:gray_shingles': 'polished_andesite', 'quark:midori_block': 'lime_terracotta',
    'quark:dirt_bricks': 'mud_bricks', 'quark:sturdy_stone': 'stone_bricks', 'quark:iron_plate': 'polished_andesite',
    'quark:grate': 'iron_bars', 'quark:framed_glass': 'glass', 'quark:framed_glass_pane': 'glass_pane',
    'quark:dirty_glass_pane': 'glass_pane', 'quark:dirty_glass': 'glass', 'quark:iron_rod': 'iron_chain',
    'quark:blue_corundum_cluster': 'amethyst_cluster', 'quark:blackstone_furnace': 'furnace',
    'quark:deepslate_furnace': 'furnace', 'quark:brown_stool': 'spruce_slab', 'quark:feeding_trough': 'spruce_slab',
    'quark:cactus_block': 'moss_block', 'quark:sugar_cane_block': 'bamboo_block', 'quark:stick_block': 'stripped_oak_wood',
    'quark:charcoal_block': 'coal_block', 'quark:bonded_leather': 'brown_wool', 'quark:glow_lichen_growth': AIR,
    'quark:cobblestone_bricks': 'stone_bricks', 'quark:mossy_cobblestone_bricks': 'mossy_stone_bricks',
    'quark:granite_bricks': 'polished_granite', 'quark:andesite_bricks': 'polished_andesite',
    'quark:diorite_bricks': 'polished_diorite', 'quark:raw_copper_bricks': 'waxed_cut_copper',
    'quark:sandstone_bricks': 'cut_sandstone', 'quark:blackstone_bricks': 'polished_blackstone_bricks',
    'quark:polished_dripstone': 'mud_bricks', 'quark:calcite_bricks': 'polished_diorite',
    'quark:tuff_pillar': 'polished_tuff', 'quark:polished_calcite': 'polished_diorite', 'quark:limestone': 'sandstone', 'quark:mud_pillar': 'mud_bricks', 'quark:bamboo_mat_carpet': 'bamboo_mosaic_slab',
    'quark:bamboo_mat': 'bamboo_mosaic', 'quark:oak_leaf_carpet': 'leaf_litter', 'quark:cherry_leaf_carpet': 'pink_petals',
    'quark:azalea_leaf_carpet': 'moss_carpet', 'quark:flowering_azalea_leaf_carpet': 'moss_carpet',
    'quark:azalea_log': 'oak_log', 'quark:hollow_dark_oak_log': 'dark_oak_log',
    'quark:nether_brick_fence_gate': 'dark_oak_fence_gate', 'quark:potato_crate': 'barrel', 'quark:carrot_crate': 'barrel',
    'quark:beetroot_crate': 'barrel', 'quark:apple_crate': 'barrel', 'quark:golden_carrot_crate': 'barrel',
    'quark:berry_sack': 'red_wool', 'quark:glowberry_sack': 'orange_wool', 'quark:gunpowder_sack': 'gray_wool',
    'quark:nether_wart_sack': 'red_wool', 'quark:variant_chest': 'chest',
    # Farmer's Delight
    'farmersdelight:canvas_rug': 'white_carpet', 'farmersdelight:stove': 'furnace',
    'farmersdelight:cutting_board': 'spruce_pressure_plate', 'farmersdelight:rope': 'iron_chain',
    'farmersdelight:rice_bag': 'hay_block', 'farmersdelight:straw_bale': 'hay_block',
    'farmersdelight:wild_carrots': 'carrots', 'farmersdelight:wild_potatoes': 'potatoes',
    'farmersdelight:wild_beetroots': 'beetroots', 'farmersdelight:wild_cabbages': 'fern',
    'farmersdelight:wild_tomatoes': 'sweet_berry_bush', 'farmersdelight:wild_onions': 'fern',
    'farmersdelight:wild_rice': 'fern', 'farmersdelight:tomatoes': 'wheat', 'farmersdelight:cabbages': 'wheat',
    'farmersdelight:onions': 'wheat', 'farmersdelight:red_mushroom_colony': 'red_mushroom',
    'farmersdelight:brown_mushroom_colony': 'brown_mushroom', 'farmersdelight:white_canvas_wall_sign': 'oak_wall_sign',
    'farmersdelight:basket': 'barrel',
    # others
    'another_furniture:spruce_shelf': 'spruce_shelf', 'another_furniture:oak_shelf': 'oak_shelf',
    'another_furniture:spruce_drawer': 'barrel', 'another_furniture:brown_sofa': 'brown_wool_stairs',
    'another_furniture:oak_bench': 'oak_slab', 'another_furniture:spruce_bench': 'spruce_slab',
    'another_furniture:spruce_chair': 'spruce_stairs', 'another_furniture:oak_table': 'oak_slab',
    'sootychimneys:dirty_copper_chimney': 'waxed_cut_copper', 'sootychimneys:copper_chimney': 'waxed_cut_copper',
    'sootychimneys:stone_brick_chimney': 'stone_bricks', 'sootychimneys:dirty_stone_brick_chimney': 'stone_bricks',
    'amendments:wall_lantern': 'wall_torch', 'alexsmobs:bison_carpet': 'brown_carpet',
    'alexsmobs:bison_fur_block': 'brown_wool', 'biomesoplenty:willow_vine': 'vine', 'biomesoplenty:cattail': 'sugar_cane',
    'biomesoplenty:waterlily': 'lily_pad', 'regions_unexplored:cattail': 'sugar_cane',
    'regions_unexplored:cherry_shrub': 'flowering_azalea', 'regions_unexplored:palm_shrub': 'azalea',
    'redeco:polished_dark_oak_stairs': 'dark_oak_stairs', 'twilightforest:cinder_furnace': 'furnace',
    'twilightforest:zombie_skull_candle': 'candle', 'bakery:brick_counter': 'bricks', 'bakery:stove_block': 'furnace',
    'bakery:granite_stove': 'furnace', 'chipped:botanist_workbench': 'crafting_table',
    'chipped:carpenters_table': 'crafting_table', 'chipped:alchemy_bench': 'crafting_table',
    'chipped:loom_table': 'loom', 'chipped:glassblower': 'crafting_table', 'chipped:tinkering_table': 'crafting_table',
    'chipped:mason_table': 'crafting_table', 'chipped:fish_barrel': 'barrel', 'sawmill:sawmill': 'crafting_table',
    'betterarcheology:archeology_table': 'crafting_table', 'irons_spellbooks:inscription_table': 'crafting_table',
    'furnish:green_carpet_on_trapdoor': 'green_carpet', 'graveyard:vase_block': 'decorated_pot',
    'graveyard:brown_urn': 'decorated_pot', 'waystones:waystone': 'chiseled_stone_bricks',
    'waystones:sandy_waystone': 'chiseled_sandstone', 'waystones:mossy_waystone': 'chiseled_stone_bricks',
    'structure_gel:blue_gel': AIR, 'iceandfire:copper_pile': AIR,
}
# Modded namespaces whose remaining blocks (furniture, food, gadgets) have no vanilla look-alike: left out.
DROP_NAMESPACES = {'fastpaintings', 'bakery', 'rats', 'alexscaves', 'iceandfire', 'furnish', 'doapi', 'monobank',
                   'paraglider', 'graveyard', 'twilightforest', 'structure_gel'}
DROP = {  # left out on purpose: small gadgets, machines and table clutter
    'create:cogwheel', 'create:large_cogwheel', 'create:water_wheel', 'create:large_water_wheel',
    'create:water_wheel_structure', 'create:hand_crank', 'create:copper_valve_handle', 'create:placard',
    'create:chute', 'create:smart_chute', 'create:belt', 'create:mechanical_drill', 'create:mechanical_saw',
    'create:mechanical_plough', 'create:mechanical_harvester', 'create:mechanical_roller', 'create:mechanical_press',
    'create:mechanical_mixer', 'create:mechanical_arm', 'create:mechanical_pump', 'create:spout', 'create:item_drain',
    'create:deployer', 'create:crushing_wheel', 'create:nozzle', 'create:weighted_ejector',
    'create:portable_storage_interface', 'create:steam_whistle', 'create:steam_whistle_extension', 'create:speedometer',
    'create:stressometer', 'create:display_board', 'create:redstone_link', 'create:analog_lever', 'create:pulse_repeater',
    'create:pulse_extender', 'create:powered_toggle_latch', 'create:cuckoo_clock', 'create:clipboard',
    'create:mechanical_piston_head', 'create:sticky_mechanical_piston', 'create:mechanical_piston',
    'create:pulley_magnet', 'create:gantry_carriage', 'create:copper_backtank', 'create:brass_funnel',
    'create:andesite_funnel', 'create:andesite_belt_funnel', 'create:brass_belt_funnel', 'create:andesite_tunnel',
    'create:brass_tunnel', 'create:fluid_valve', 'create:mysterious_cuckoo_clock', 'create:peculiar_bell',
    'supplementaries:book_pile', 'supplementaries:book_pile_horizontal', 'supplementaries:goblet',
    'supplementaries:jar', 'supplementaries:cage', 'supplementaries:statue', 'supplementaries:faucet',
    'supplementaries:hourglass', 'supplementaries:bellows', 'supplementaries:wind_vane', 'supplementaries:globe',
    'supplementaries:globe_sepia', 'supplementaries:stick', 'supplementaries:crank', 'supplementaries:bamboo_spikes',
    'supplementaries:spring_launcher', 'supplementaries:spring_launcher_head', 'supplementaries:gunpowder',
    'supplementaries:enderman_head', 'supplementaries:rope_buntings', 'supplementaries:safe',
    'supplementaries:crystal_display', 'supplementaries:sign_post_wall', 'supplementaries:pancake',
    'supplementaries:relayer', 'supplementaries:sugar_cube', 'supplementaries:sconce_lever',
    'cloudstorage:balloon_stand',
}


def create_stone(path, props):
    m = CREATE_STONE_RE.fullmatch(path)
    if not m:
        return None
    prefix, stone, part, shape = m.groups()
    rough, polished, bricks = CREATE_STONES[stone]
    family = rough if not prefix and not part else bricks if part in ('_brick', '_bricks') else polished
    if part == '_pillar':
        family = polished
    target = family[shape[1:]] if shape else family['full']
    return (target or family['full'], props)


def pattern(name, path, props):
    """Rules by name pattern. Returns (path, props), AIR, or False when no rule matched."""
    ns = name.split(':')[0]
    color = color_of(path)
    if ns == 'create':
        if path.endswith('_seat') and color:
            return (color + '_wool_slab', {'type': 'bottom'})
        if path.endswith('_sail') and color:
            return (color + '_wool', {})
        if path.endswith('_toolbox') and color:
            return ('barrel', {'facing': 'up'})
        if path.endswith('_table_cloth') and color:
            return (color + '_carpet', {})
        if path.endswith('_valve_handle'):
            return AIR
        m = re.fullmatch(r'(\w+?)_window(_pane)?', path)
        if m and wood_of(m.group(1)):
            return ('glass_pane' if m.group(2) else 'glass', props)
        m = re.fullmatch(r'(waxed_)?(exposed_|weathered_|oxidized_)?copper_(shingles?|tiles?)(_stairs|_slab)?', path)
        if m:
            return ((m.group(1) or '') + (m.group(2) or '') + 'cut_copper' + (m.group(4) or ''), props)
        if path in ('copper_bars', 'copper_door'):
            return False
        if path in ('fluid_pipe', 'glass_fluid_pipe', 'smart_fluid_pipe'):
            axis = 'x' if props.get('east') == 'true' or props.get('west') == 'true' else \
                'z' if props.get('north') == 'true' or props.get('south') == 'true' else 'y'
            return ('waxed_copper_chain', {'axis': axis})
    if ns == 'supplementaries':
        m = re.fullmatch(r'candle_holder(?:_(\w+))?', path)
        if m:
            c = m.group(1)
            return ((c + '_candle') if c in COLORS else 'candle', {k: v for k, v in props.items() if k in ('candles', 'lit')})
        m = re.fullmatch(r'awning_(\w+)', path)
        if m and m.group(1) in COLORS:
            return (m.group(1) + '_carpet', {})
        if path == 'flower_box':
            if props.get('face') == 'wall':
                return ('spruce_trapdoor', {'facing': props.get('facing', 'north'), 'open': 'true', 'half': 'bottom'})
            return ('spruce_slab', {'type': 'bottom'})
        if path == 'fodder':
            return ('moss_block' if props.get('layers') == '8' else 'moss_carpet', {})
        if path == 'flax':
            return AIR if props.get('half') == 'upper' else ('wheat', {'age': '7'})
        if path.startswith('ash_bricks_'):
            return (family_of('polished_blackstone_bricks')[path.rsplit('_', 1)[1]], props)
        if path.startswith('stone_tile_'):
            return (family_of('stone_bricks')[path.rsplit('_', 1)[1]], props)
    if ns == 'quark':
        m = re.fullmatch(r'(\w+)_hedge', path)
        if m:
            leaves = m.group(1) + '_leaves'
            return (leaves if leaves in VANILLA_BLOCKS else 'oak_leaves', {'persistent': 'true'})
        m = re.fullmatch(r'(stripped_)?(\w+)_post', path)
        if m and wood_of(m.group(2)):
            wood = wood_of(m.group(2))
            if props.get('axis', 'y') == 'y':
                return (wood + '_fence', {})
            log = ('stripped_' if m.group(1) else '') + wood + ('_stem' if wood in ('crimson', 'warped') else
                                                                '_block' if wood == 'bamboo' else '_log')
            return (log, {'axis': props.get('axis', 'y')})
        m = re.fullmatch(r'vertical_(\w+)_planks', path)
        if m:
            return (m.group(1) + '_planks', {})
        m = re.fullmatch(r'(\w+)_(bookshelf|chest|ladder|trapped_chest)', path)
        if m and wood_of(m.group(1)):
            return ({'bookshelf': 'bookshelf', 'chest': 'chest', 'ladder': 'ladder', 'trapped_chest': 'trapped_chest'}[
                m.group(2)], props)
        m = re.fullmatch(r'(\w+)_crate', path)
        if m:
            return ('barrel', {'facing': 'up'})
        if path.endswith('_stool'):
            return ('spruce_slab', {'type': 'bottom'})
        if path == 'shingles' or path.startswith('shingles_'):
            return ('granite' if path == 'shingles' else family_of('granite')[path.rsplit('_', 1)[1]] or 'granite', props)
        m = re.fullmatch(r'potted_(\w+)', path)
        if m:
            return ('potted_' + m.group(1) if 'potted_' + m.group(1) in VANILLA_BLOCKS else 'flower_pot', {})
        m = re.fullmatch(r'(\w+)_framed_glass_pane', path)
        if m and m.group(1) in COLORS:
            return (m.group(1) + '_stained_glass_pane', props)
        m = re.fullmatch(r'(\w+)_shingles(_stairs|_slab|_vertical_slab)?', path)
        if m:
            base = {'white': 'polished_diorite', 'gray': 'polished_andesite', 'light_gray': 'polished_andesite',
                    'black': 'polished_blackstone', 'brown': 'mud_bricks', 'orange': 'smooth_red_sandstone',
                    'red': 'red_nether_bricks', 'cyan': 'dark_prismarine'}.get(m.group(1), 'granite')
            shape = (m.group(2) or '')[1:]
            return (family_of(base)[shape] if shape in ('stairs', 'slab') else base, props)
    if ns == 'farmersdelight':
        if path.endswith('_cabinet'):
            return ('barrel', {'facing': props.get('facing', 'north'), 'open': 'false'})
        if path.endswith('_crate'):
            return ('barrel', {'facing': 'up'})
        if path.endswith('_block') or path in ('apple_pie', 'skillet', 'cooking_pot'):
            return AIR
    if ns == 'another_furniture':
        m = re.fullmatch(r'(\w+)_curtain', path)
        if m and m.group(1) in COLORS:
            return (m.group(1) + '_stained_glass_pane', {})
    if ns == 'caverns_and_chasms':
        m = re.fullmatch(r'(\w+_)?lightning_rod', path)
        if m:
            return ('waxed_' + path if 'waxed_' + path in VANILLA_BLOCKS else path, props)
    if ns == 'supplementaries' and re.fullmatch(r'(trapped_)?present(_\w+)?|flag_\w+', path):
        return AIR
    m = re.fullmatch(r'potted_(\w+)', path)
    if m:
        plant = m.group(1).replace('flowering_oak_sapling', 'oak_sapling')
        return ('potted_' + plant if 'potted_' + plant in VANILLA_BLOCKS else 'flower_pot', {})
    if ns in ('chipped', 'bakery') and path.endswith('_barrel'):
        return ('barrel', props)
    return False


def shaped(ns, path, props):
    """A modded stairs/slab/wall/vertical slab of some base: the vanilla family of that base, if the base resolves
    (to a vanilla block of the same name, or through the rules for the mod's own full block)."""
    m = re.fullmatch(r'(\w+?)(_bricks?)?_(vertical_slab|stairs|slab|wall)', path)
    if not m:
        return None
    base = m.group(1) + (m.group(2) or '')
    shape = m.group(3)
    for candidate in (base, base + 's', base + '_planks', m.group(1) + '_bricks', m.group(1)):
        full = candidate if candidate in VANILLA_BLOCKS else None
        if full is None:
            r = block(f'{ns}:{candidate}', {})
            if r not in (None, 'UNMAPPED') and is_vanilla_block(r[0]):
                full = r[0][10:]
        if full:
            if shape == 'vertical_slab':
                return (full, {})
            target = family_of(full)[shape]
            return (target or full, props)
    return None


def block(name, props, nbt=None):
    """The vanilla stand-in for block `name`: (vanilla id, properties) or None for air. `nbt` is its block entity."""
    if name.startswith('minecraft:'):
        return name, props
    ns, path = name.split(':', 1)
    # Blocks that hold another block (Create copycats, Supplementaries frames and knots) become that block.
    if nbt is not None and 'Mimic' in nbt:
        inner = nbt['Mimic']
        return block(str(inner['Name']), {k: str(v) for k, v in inner.get('Properties', {}).items()})
    if name in ('create:copycat_step', 'create:copycat_panel') or name.startswith('create:copycat'):
        return copycat(name, props, nbt)
    if name in EXACT:
        target = EXACT[name]
        return (mc(target), props) if target else None
    if name in DROP or ns in DROP_NAMESPACES:
        return None
    if ns == 'create':
        r = create_stone(path, props)
        if r:
            return mc(r[0]), r[1]
    r = pattern(name, path, props)
    if r is None:
        return None
    if r:
        return mc(r[0]), r[1]
    if path in VANILLA_BLOCKS:
        return mc(path), props
    r = shaped(ns, path, props)
    if r:
        return mc(r[0]), r[1]
    return 'UNMAPPED'


def copycat(name, props, nbt):
    """A Create copycat step or panel: a slab, trapdoor or carpet of its material, or the material itself."""
    material = nbt.get('Material') if nbt is not None else None
    if material is None or str(material['Name']) in ('create:copycat_base', 'minecraft:air'):
        mat_name, mat_props = 'minecraft:spruce_planks', {}
    else:
        resolved = block(str(material['Name']), {k: str(v) for k, v in material.get('Properties', {}).items()})
        if resolved is None or resolved == 'UNMAPPED':
            mat_name, mat_props = 'minecraft:spruce_planks', {}
        else:
            mat_name, mat_props = resolved
    mat = mat_name[10:]
    family = family_of(mat)
    color = color_of(mat)
    if name == 'create:copycat_step':
        if family['slab']:
            return mc(family['slab']), {'type': props.get('half', 'bottom')}
        return mat_name, mat_props
    if name == 'create:copycat_panel':
        facing = props.get('facing', 'down')
        trapdoor = trapdoor_of(mat)
        if trapdoor and trapdoor in VANILLA_BLOCKS:
            if facing in ('up', 'down'):
                return mc(trapdoor), {'half': 'bottom' if facing == 'up' else 'top', 'open': 'false'}
            return mc(trapdoor), {'facing': facing, 'open': 'true', 'half': 'bottom'}
        if mat.endswith('_wool') and facing == 'up':
            return mc(color + '_carpet'), {}
        if mat in ('glass', 'tinted_glass') or mat.endswith('stained_glass'):
            return mc(mat + '_pane' if mat != 'tinted_glass' else 'glass_pane'), {}
        if facing in ('up', 'down') and family['slab']:
            return mc(family['slab']), {'type': 'bottom' if facing == 'up' else 'top'}
        return mat_name, mat_props
    return mat_name, mat_props


# ---------------------------------------------------------------------------------------------------------------------
# Items, block entities and entities
# ---------------------------------------------------------------------------------------------------------------------

ITEM_SUBSTITUTES = {
    'create:experience_nugget': 'experience_bottle', 'create:wheat_flour': 'wheat', 'create:dough': 'bread',
    'create:honeyed_apple': 'apple', 'create:builders_tea': 'honey_bottle', 'create:zinc_ingot': 'iron_ingot',
    'create:raw_zinc': 'raw_iron', 'create:crushed_raw_iron': 'raw_iron', 'create:crushed_raw_gold': 'raw_gold',
    'create:crushed_raw_copper': 'raw_copper', 'create:crushed_raw_zinc': 'raw_iron', 'create:copper_nugget': 'copper_nugget',
    'create:rose_quartz': 'quartz', 'create:andesite_alloy': 'iron_nugget', 'create:tree_fertilizer': 'bone_meal',
    'create:cinder_flour': 'gunpowder', 'supplementaries:rope': 'lead', 'supplementaries:candy': 'cookie',
    'supplementaries:pancake': 'bread', 'supplementaries:soap': 'slime_ball', 'supplementaries:rope_arrow': 'arrow',
    'supplementaries:flag_white': 'white_banner', 'supplementaries:slice_map': 'map', 'supplementaries:quiver': 'bundle',
    'supplementaries:candle_holder': 'candle', 'supplementaries:stone_tile': 'stone_bricks',
    'supplementaries:bomb': 'tnt', 'supplementaries:flute': 'goat_horn',
}


def item(name):
    """The vanilla id for item `name`, or None to leave it out."""
    if name.startswith('minecraft:'):
        return name  # the 1.21.1 data's own vanilla items: the game's data fixers bring old ids up to date
    if name in ITEM_SUBSTITUTES:
        return mc(ITEM_SUBSTITUTES[name])
    path = name.split(':', 1)[1]
    m = re.fullmatch(r'candle_holder_(\w+)', path)
    if m and m.group(1) + '_candle' in VANILLA_ITEMS:
        return mc(m.group(1) + '_candle')
    if path in VANILLA_ITEMS:
        return mc(path)
    return None


for _stand_in in ITEM_SUBSTITUTES.values():
    assert _stand_in in VANILLA_ITEMS, _stand_in
for _stand_in in EXACT.values():
    assert _stand_in is None or _stand_in in VANILLA_BLOCKS, _stand_in


def clean_stack(stack):
    """An item stack (1.21 NBT form) with a vanilla item and no modded components, or None."""
    if 'id' not in stack:
        return None
    new = item(str(stack['id']))
    if new is None:
        return None
    stack['id'] = String(new)
    comps = stack.get('components')
    if comps is not None:
        for key in [k for k in comps.keys() if not k.startswith('minecraft:') and ':' in k]:
            del comps[key]
    return stack


def clean_items(tag, key='Items'):
    if key in tag:
        kept = [s for s in (clean_stack(s) for s in tag[key]) if s is not None]
        tag[key] = List[Compound](kept) if kept else List[Compound]([])


CONTAINERS = {'chest': 'minecraft:chest', 'trapped_chest': 'minecraft:trapped_chest', 'barrel': 'minecraft:barrel',
              'decorated_pot': 'minecraft:decorated_pot', 'spruce_shelf': 'minecraft:shelf', 'oak_shelf': 'minecraft:shelf'}


def state_string(state):
    """A block state string ("ns:block[k=v,...]") with its block made vanilla."""
    m = re.fullmatch(r'([a-z0-9_.-]+:[a-z0-9_/.-]+)(?:\[(.*)\])?', state)
    if not m:
        return state
    props = dict(kv.split('=', 1) for kv in m.group(2).split(',')) if m.group(2) else {}
    r = block(m.group(1), props)
    if r in (None, 'UNMAPPED'):
        return 'minecraft:air'
    name, props = r
    return name + ('[' + ','.join(f'{k}={v}' for k, v in props.items()) + ']' if props else '')


# Jigsaw pools the original names but never had: the swamp shop's villager (the swamp village's own pool is meant).
POOL_FIXES = {'integrated_villages:mobs/villager_random': 'integrated_villages:swamp_village/mobs/villager_random'}
# Pool files saved under a misspelt name, so the pool the templates ask for was missing: published under both.
POOL_ALIASES = {'tavern_village/market/market_stall_ballooon_bottom': 'tavern_village/market/market_stall_balloon_bottom'}


def block_entity(old_name, new_name, nbt):
    """The block entity for the vanilla block `new_name` that replaced `old_name`, or None."""
    if nbt is None:
        return None
    for key in ('ForgeCaps', 'neoforge:attachments', 'fabric:attachments'):
        if key in nbt:
            del nbt[key]
    if old_name.startswith('minecraft:'):
        if 'final_state' in nbt:  # a jigsaw: the block it turns into
            nbt['final_state'] = String(state_string(str(nbt['final_state'])))
        if str(nbt.get('pool', '')) in POOL_FIXES:
            nbt['pool'] = String(POOL_FIXES[str(nbt['pool'])])
        clean_items(nbt)
        for key in ('item', 'Book', 'RecordItem'):
            if key in nbt and clean_stack(nbt[key]) is None:
                del nbt[key]
        strip_modded(nbt)  # e.g. items another mod hung on a vanilla sign
        return nbt
    path = new_name[10:]
    if path not in CONTAINERS:
        return None
    new = Compound({'id': String(CONTAINERS[path])})
    if path == 'decorated_pot':
        stacks = [s for s in (clean_stack(s) for s in nbt.get('Items', [])) if s is not None]
        if stacks:
            stack = stacks[0]
            if 'Slot' in stack:
                del stack['Slot']
            new['item'] = stack
    else:
        if 'Items' in nbt:
            new['Items'] = nbt['Items']
            clean_items(new)
    for key in ('LootTable', 'LootTableSeed'):
        if key in nbt:
            new[key] = nbt[key]
    return new


def clean_entity(entity):
    """A template entity, or None to leave it out: modded entities go, modded items in vanilla ones are emptied."""
    tag = entity['nbt']
    if not str(tag.get('id', '')).startswith('minecraft:'):
        return None
    for key in ('Item',):
        if key in tag and clean_stack(tag[key]) is None:
            del tag[key]
    for key in ('ArmorItems', 'HandItems'):
        if key in tag:
            tag[key] = List[Compound]([s if 'id' in s and clean_stack(s) is not None else Compound() for s in tag[key]])
    if 'equipment' in tag:
        for slot in list(tag['equipment'].keys()):
            if clean_stack(tag['equipment'][slot]) is None:
                del tag['equipment'][slot]
    for key in ('ForgeCaps', 'neoforge:attachments', 'ForgeData', 'NeoForgeData'):
        if key in tag:
            del tag[key]
    strip_modded(tag)
    return entity


def modded_id(tag):
    """Whether compound `tag` is an item stack, attribute, modifier or effect with another mod's id."""
    for key in ('id', 'Id'):
        value = tag.get(key)
        if isinstance(value, String) and ':' in str(value) and not str(value).startswith('minecraft:'):
            return True
    return False


def strip_modded(tag):
    """Removes, anywhere inside entity data, list entries and fields that carry another mod's id (attributes and
    modifiers from Forge mods, effects, items in inventories), keeping the entity itself."""
    for key, value in list(tag.items()):
        if isinstance(value, Compound):
            if modded_id(value):
                del tag[key]
            else:
                strip_modded(value)
        elif isinstance(value, List) and len(value) and isinstance(value[0], Compound):
            kept = [v for v in value if not modded_id(v)]
            for v in kept:
                strip_modded(v)
            tag[key] = List[Compound](kept)


def convert_template(tag, where):
    palettes = tag['palettes'] if 'palettes' in tag else [tag['palette']]
    new_palettes = [[] for _ in palettes]
    index = [{} for _ in palettes]
    blocks = []
    for b in tag['blocks']:
        state = int(b['state'])
        nbt = b.get('nbt')
        for pi, palette in enumerate(palettes):
            entry = palette[state]
            name = str(entry['Name'])
            props = {k: str(v) for k, v in entry.get('Properties', {}).items()}
            r = block(name, props, nbt)
            if r == 'UNMAPPED':
                report[name] += 1
                r = None
            new_name, new_props = r if r else ('minecraft:air', {})
            if not name.startswith('minecraft:'):
                mapped[(name, new_name)] += 1
            # vanilla blocks from the 1.21.1 data keep their names (the game's data fixers rename old ones); every
            # block put in for a modded one must be a 26.3 block
            if not name.startswith('minecraft:') and not is_vanilla_block(new_name) and new_name != 'minecraft:air':
                raise SystemExit(f'{where}: {name} became {new_name}, not a 26.3 block')
            key = (new_name, tuple(sorted(new_props.items())))
            if key not in index[pi]:
                index[pi][key] = len(new_palettes[pi])
                e = Compound({'Name': String(new_name)})
                if new_props:
                    e['Properties'] = Compound({k: String(v) for k, v in new_props.items()})
                new_palettes[pi].append(e)
            if pi == 0:
                new_state = index[0][key]
                new_nbt = block_entity(name, new_name, nbt)
        nb = Compound({'pos': b['pos'], 'state': nbtlib.Int(new_state)})
        if new_nbt is not None:
            nb['nbt'] = new_nbt
        blocks.append(nb)
    if len(palettes) > 1:
        raise SystemExit(f'{where}: several palettes')  # none in this release; mapping them would need one index
    tag['palette'] = List[Compound](new_palettes[0])
    tag['blocks'] = List[Compound](blocks)
    tag['entities'] = List[Compound]([e for e in (clean_entity(e) for e in tag.get('entities', [])) if e is not None])


# ---------------------------------------------------------------------------------------------------------------------
# JSON data
# ---------------------------------------------------------------------------------------------------------------------

def mapped_block_id(name):
    r = block(name, {})
    if r in (None, 'UNMAPPED'):
        return None
    return r[0]


def clean_processors(value, where):
    kept = []
    for p in value['processors']:
        t = p['processor_type']
        if t == 'integrated_api:integrated_block_replace_processor':
            # Its input is read as a registered block: a modded input would stop the whole list loading. Inputs that
            # were modded blocks no longer exist in the converted templates, so those processors go.
            if not is_vanilla_block(p['input_block']):
                continue
        elif t == 'integrated_api:pillar_processor':
            pred = p.get('input_predicate', {})
            if 'block' in pred and not is_vanilla_block(pred['block']):
                pred['block'] = mapped_block_id(pred['block'])
        elif t == 'minecraft:rule':
            for rule in p['rules']:
                for key in ('input_predicate', 'location_predicate'):
                    pred = rule.get(key, {})
                    if 'block' in pred and not is_vanilla_block(pred['block']):
                        pred['block'] = mapped_block_id(pred['block'])
                if not is_vanilla_block(rule['output_state']['Name']):
                    raise SystemExit(f'{where}: rule output {rule["output_state"]["Name"]}')
        kept.append(p)
    value['processors'] = kept
    return value


def clean_loot(value):
    """Loot entries for modded items become vanilla ones or go."""
    def walk(x):
        if isinstance(x, dict):
            for key in ('entries', 'children'):
                if key in x:
                    kept = []
                    for e in x[key]:
                        if e.get('type') in ('minecraft:item', 'item'):
                            new = item(e['name'])
                            if new is None:
                                continue
                            e['name'] = new
                        kept.append(e)
                    x[key] = kept
            for v in x.values():
                walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)
    walk(value)
    # a pool whose every entry was another mod's item has nothing left to roll
    value['pools'] = [p for p in value.get('pools', []) if p.get('entries')]
    return value


def condition_26_3(cond):
    """A 1.21 loot condition in 26.3's shape: "type" for "condition", and the entity predicate's sub-predicates keyed
    by their full id (vanilla's nether/find_fortress has "minecraft:location"). The 1.21 shape fails to parse and the
    server refuses to start."""
    cond = dict(cond)
    if 'condition' in cond:
        cond['type'] = cond.pop('condition')
    pred = cond.get('predicate')
    if cond.get('type') == 'minecraft:entity_properties' and isinstance(pred, dict):
        cond['predicate'] = {(k if ':' in k else 'minecraft:' + k): v for k, v in pred.items()}
    return cond


def clean_advancement(value):
    icon = value.get('display', {}).get('icon')
    if icon and item(icon['id']) is None:
        icon['id'] = 'minecraft:emerald'
    elif icon:
        icon['id'] = item(icon['id'])
    for criterion in value.get('criteria', {}).values():
        conditions = criterion.get('conditions', {})
        player = conditions.get('player')
        if isinstance(player, list):
            # vanilla writes one condition as the object itself, several as all_of
            terms = [condition_26_3(c) for c in player]
            conditions['player'] = terms[0] if len(terms) == 1 else {'type': 'minecraft:all_of', 'terms': terms}
    return value


def main():
    with zipfile.ZipFile(ROOT / 'upstream.jar') as upstream:
        names = [n for n in upstream.namelist() if not n.endswith('/')]
        additions = {}
        for n in names:
            if n.startswith('data/integrated_villages/integrated_villages_pool_additions/') and n.endswith('.json'):
                pool = n.split('integrated_villages_pool_additions/', 1)[1]
                additions[pool] = json.loads(upstream.read(n))
        for n in names:
            data = upstream.read(n)
            if n.startswith('data/integrated_villages/structure/') and n.endswith('.nbt'):
                tag = nbtlib.File.parse(io.BytesIO(gzip.decompress(data)))
                convert_template(tag, n)
                buf = io.BytesIO()
                tag.write(buf)
                out[n] = gzip.compress(buf.getvalue(), mtime=0)
            elif not n.endswith('.json') or not n.startswith('data/'):
                if n.endswith('.png'):
                    out[n] = data
            elif n.startswith('data/create/') or '/integrated_villages_pool_additions/' in n:
                continue
            else:
                value = json.loads(data)
                if '/worldgen/processor_list/' in n:
                    value = clean_processors(value, n)
                elif '/loot_table/' in n:
                    value = clean_loot(value)
                elif '/advancement/' in n:
                    value = clean_advancement(value)
                elif '/integrated_workstations/' in n:
                    value['workstations'] = [w for w in value['workstations'] if w.get('required_mod') == 'minecraft']
                elif n == 'data/integrated_villages/worldgen/structure/quark/minka_village.json':
                    # Needed Quark only for its blocks, which are vanilla now.
                    value['type'] = 'integrated_api:generic_structure'
                    value.pop('required_mods', None)
                elif '/worldgen/template_pool/' in n:
                    pool = n.split('/worldgen/template_pool/', 1)[1]
                    if pool in additions:
                        value['elements'].extend(additions.pop(pool)['elements'])
                    alias = POOL_ALIASES.get(pool[:-len('.json')])
                    if alias:
                        put(f'data/integrated_villages/worldgen/template_pool/{alias}.json', value)
                put(n, value)
        if additions:
            raise SystemExit(f'pool additions with no pool: {sorted(additions)}')
        # The airship village no longer stands over the Overworld: its ships fly over the Cloud Sea instead, as Jaymo's
        # Kingdoms' fleets (Andy, 2026-12-07: "the steampunk and illager skyships should all spawn in the cloud sea").
        put('data/integrated_villages/tags/worldgen/biome/has_structure/airship_village_biomes.json', {'replace': True, 'values': []})
        meta = {
            'schemaVersion': 1, 'id': 'integrated_villages', 'version': VERSION, 'name': 'Integrated Villages',
            'description': "Adds integration and drastically improves Minecraft Villages! (Jaymo's pack port for 26.3: "
                           'data only, every building in vanilla blocks.)',
            'authors': ['CraisinLord'], 'contributors': ["Jaymo's pack (26.3 port)"],
            'contact': {'homepage': 'https://www.curseforge.com/minecraft/mc-mods/integrated-villages'},
            'license': 'All Rights Reserved', 'icon': 'assets/integrated_villages/integrated_villages_logo.png',
            'environment': '*', 'depends': {'fabricloader': '>=0.16', 'minecraft': '~26.3', 'integrated_api': '>=1.10.1'},
        }
        put('fabric.mod.json', meta)
        put('pack.mcmeta', {'pack': {'description': "Integrated Villages - Jaymo pack port", 'min_format': [121, 0],
                                     'max_format': [121, 0]}})
    check()
    # 26.3's shape for block states, spawn overrides and loot: Structure Lib 4.1 no longer rewrites them on the fly
    upgraded = legacy_26_3.upgrade_files(out)
    print(f'Upgraded {len(upgraded)} files to 26.3 data shape')
    target = ROOT / f'build/integrated_villages-{VERSION}.jar'
    target.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as jar:
        for name, data in sorted(out.items()):
            jar.writestr(name, data)
    print(f'Built {target}: {len(out)} entries')
    # every modded block and what it became, most used first, for reviewing the look
    lines = ['modded block\tvanilla block\tplaced']
    lines += [f'{old}\t{new}\t{n}' for (old, new), n in mapped.most_common()]
    (ROOT / 'block-mapping.tsv').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    if report:
        print('UNMAPPED (became air):')
        for k, v in report.most_common():
            print(f'  {v:6} {k}')
        if '--allow-unmapped' not in sys.argv:
            raise SystemExit('unmapped blocks left')


def check():
    """Every pool, template, processor list and loot table the data names exists; no modded id is left."""
    missing = []

    def ref(kind, ident, ext):
        ns, path = ident.split(':', 1)
        if ns == 'integrated_villages' and f'data/{ns}/{kind}/{path}{ext}' not in out:
            missing.append(f'{kind} {ident}')

    def walk(x):
        if isinstance(x, dict):
            for key, v in x.items():
                if key in ('start_pool', 'fallback') and isinstance(v, str):
                    ref('worldgen/template_pool', v, '.json')
                elif key == 'location' and isinstance(v, str):
                    ref('structure', v, '.nbt')
                elif key == 'processors' and isinstance(v, str):
                    ref('worldgen/processor_list', v, '.json')
                elif key == 'loot_table' and isinstance(v, str):
                    ref('loot_table', v, '.json')
                walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)

    modded = collections.Counter()
    ok_ns = ('minecraft', 'integrated_villages', 'integrated_api', 'c')
    for name, data in out.items():
        if not name.endswith('.json'):
            continue
        value = json.loads(data)
        walk(value)
        if '/tags/' in name:
            continue  # optional biome entries for other mods' biomes are fine
        for s in re.findall(r'"#?([a-z0-9_.-]+):[a-z0-9_/.-]+"', data.decode()):
            if s not in ok_ns:
                modded[(name.split('/')[2] if name.count('/') > 2 else name, s)] += 1
    for name, data in out.items():
        if name.endswith('.nbt'):
            tag = nbtlib.File.parse(io.BytesIO(gzip.decompress(data)))
            for b in tag['blocks']:
                nb = b.get('nbt', {})
                for key, kind, ext in (('pool', 'worldgen/template_pool', '.json'), ('LootTable', 'loot_table', '.json')):
                    if key in nb and str(nb[key]).startswith('integrated_villages:'):
                        ref(kind, str(nb[key]), ext)
    if missing:
        raise SystemExit('missing: ' + ', '.join(sorted(set(missing))[:40]))
    # what other mods are still named outside tags (processor outputs gated on their mod being there)
    print('other namespaces left in JSON (outside tags):', dict(modded))


if __name__ == '__main__':
    main()

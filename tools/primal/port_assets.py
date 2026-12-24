"""Copies the parts of Primal (AngelDGr, MIT) that Kingdoms uses into its resources and writes the JSON that goes with them.

usage: python3 -I tools/primal/port_assets.py <primal repo> <kingdoms/src/main/resources>
Safe to run again: the lang part, the sounds and every file below are written afresh; other sounds are left alone.
"""
import json
import os
import re
import shutil
import sys

SRC, OUT = sys.argv[1] + '/src/main/resources/assets/primal', sys.argv[2]
A, D = OUT + '/assets/jaymoskingdoms', OUT + '/data/jaymoskingdoms'
NS = 'jaymoskingdoms:'


def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def copy(src, dst):
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    shutil.copyfile(src, dst)


LANG, SOUNDS = {}, {}


def sound(name, words, files):
    SOUNDS['primal.' + name] = {'subtitle': f'subtitles.jaymoskingdoms.primal.{name}', 'sounds': files}
    LANG[f'subtitles.jaymoskingdoms.primal.{name}'] = words


def ours(kind, *files):
    out = []
    for f in files:
        copy(f'{SRC}/sounds/entity/{kind}/{f}.ogg', f'{A}/sounds/primal/{kind}/{f}.ogg')
        out.append(f'{NS}primal/{kind}/{f}')
    return out


def biomes(name, *ids):
    put(f'{D}/tags/worldgen/biome/has_{name}.json', {'values': ['minecraft:' + i for i in ids]})


def egg(name, base, tint, label):
    put(f'{A}/items/{name}_spawn_egg.json', {'model': {'type': 'minecraft:model', 'model': f'minecraft:item/{base}_spawn_egg',
        'tints': [{'type': 'minecraft:constant', 'value': tint - (1 << 32)}]}})
    LANG[f'item.jaymoskingdoms.{name}_spawn_egg'] = label + ' Spawn Egg'
    LANG[f'entity.jaymoskingdoms.{name}'] = label


def flat(name, texture):
    copy(texture, f'{A}/textures/item/primal/{name}.png')
    put(f'{A}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}item/{name}'}})
    put(f'{A}/models/item/{name}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}item/primal/{name}'}})


def drops(name, entry):
    put(f'{D}/loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'condition': {'type': 'minecraft:survives_explosion'},
        'entries': [entry], 'rolls': 1}], 'random_sequence': f'{NS}blocks/{name}'})


# ---- the deer --------------------------------------------------------------------------------------------------------
DEER = [('fallow_deer', 'fallow', 'Fallow Deer', 'llama', 0xFFFFD9A0), ('whitetail_deer', 'whitetail', 'White-tailed Deer', 'camel', 0xFFE8B48C),
    ('forest_reindeer', 'reindeer', 'Forest Reindeer', 'goat', 0xFFC9D4DE), ('musk_deer', 'musk', 'Musk Deer', 'donkey', 0xFFA88468)]
for name, coat, label, shell, tint in DEER:
    copy(f'{SRC}/textures/entity/deer/{coat}.png', f'{A}/textures/entity/primal/deer/{coat}.png')
    copy(f'{SRC}/textures/entity/deer/baby/{coat}.png', f'{A}/textures/entity/primal/deer/{coat}_young.png')
    egg(name, shell, tint, label)
    put(f'{D}/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item',
        'name': 'minecraft:leather', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 0, 'max': 2}},
        {'type': 'minecraft:enchanted_count_increase', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}, 'enchantment': 'minecraft:looting'}]}]}],
        'random_sequence': f'{NS}entities/{name}'})
biomes('fallow_deer', 'birch_forest', 'old_growth_birch_forest', 'flower_forest', 'meadow', 'cherry_grove')
biomes('whitetail_deer', 'wooded_badlands')
biomes('forest_reindeer', 'snowy_plains', 'ice_spikes', 'snowy_taiga', 'grove')
biomes('musk_deer', 'old_growth_spruce_taiga', 'old_growth_pine_taiga', 'windswept_forest', 'windswept_gravelly_hills', 'windswept_hills')
sound('deer.idle', 'Deer calls', ours('deer', 'deer_idle1', 'deer_idle2', 'deer_idle3'))
sound('deer.hurt', 'Deer hurts', ours('deer', 'deer_hurt1', 'deer_hurt2', 'deer_hurt3', 'deer_hurt4'))
sound('deer.death', 'Deer dies', ours('deer', 'deer_death1'))
sound('deer.eat', 'Deer grazes', [f'mob/panda/eat{i}' for i in range(1, 7)])
sound('deer.ram', 'Antlers clash', [f'mob/goat/impact{i}' for i in (1, 2)])
sound('deer.antler_break', 'Antler breaks', [f'mob/goat/horn_break{i}' for i in range(1, 5)])

# ---- antlers ---------------------------------------------------------------------------------------------------------
LOOKS = [('', {'attached': 'false', 'double': 'false', 'right': 'false'}), ('_right', {'attached': 'false', 'double': 'false', 'right': 'true'}),
    ('_wall', {'attached': 'true', 'double': 'false', 'right': 'false'}), ('_wall_right', {'attached': 'true', 'double': 'false', 'right': 'true'}),
    ('_double', {'double': 'true'})]
for look, _ in LOOKS:
    copy(f'{SRC}/models/block/template_antler{look}.json', f'{A}/models/block/primal/template_antler{look}.json')
ITEM = {'fallow': 'fallow_deer_antler', 'whitetail': 'whitetail_deer_antler', 'reindeer': 'reindeer_antler'}
for coat, label in (('fallow', 'Fallow Antler'), ('whitetail', 'White-tail Antler'), ('reindeer', 'Reindeer Antler')):
    name = coat + '_antler'
    for end in ('', '_particle'):
        copy(f'{SRC}/textures/block/antler_block/{coat}{end}.png', f'{A}/textures/block/primal/{name}{end}.png')
    copy(f'{SRC}/textures/helmet_decoration/models/{name}.png', f'{A}/textures/entity/primal/helmet/{name}.png')
    flat(name, f'{SRC}/textures/item/{ITEM[coat]}.png')
    LANG[f'block.jaymoskingdoms.{name}'] = label
    parts = []
    for look, when in LOOKS:
        put(f'{A}/models/block/primal/{name}{look}.json', {'parent': f'{NS}block/primal/template_antler{look}', 'ambientocclusion': False,
            'textures': {'particle': f'{NS}block/primal/{name}_particle', 'texture': f'{NS}block/primal/{name}'}})
        for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
            apply = {'model': f'{NS}block/primal/{name}{look}'}
            if y:
                apply['y'] = y
            parts.append({'apply': apply, 'when': {**when, 'facing': facing}})
    put(f'{A}/blockstates/{name}.json', {'multipart': parts})
    drops(name, {'type': 'minecraft:item', 'name': NS + name, 'modifier': [{'type': 'minecraft:set_count', 'count': 2, 'condition': {
        'type': 'minecraft:match_block', 'blocks': NS + name, 'state': {'double': 'true'}}}]})
put(f'{D}/tags/item/deer_antlers.json', {'values': [NS + c + '_antler' for c in ITEM] + [{'id': 'naturalist:antler', 'required': False}]})
put(f'{D}/recipe/bone_meal_from_antler.json', {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'group': 'bonemeal',
    'ingredients': [f'#{NS}deer_antlers'], 'result': {'count': 9, 'id': 'minecraft:bone_meal'}})
put(f'{D}/recipe/helmet_antlers.json', {'type': NS + 'helmet_antlers'})
LANG['tooltip.jaymoskingdoms.helmet_antlers'] = 'Antlers fixed to it'
LANG['tooltip.jaymoskingdoms.helmet_antlers.one'] = 'An antler fixed to it'
LANG['tooltip.jaymoskingdoms.antler_helmet'] = 'Craft beside a helmet to wear it'

# ---- the dreamcatcher ------------------------------------------------------------------------------------------------
copy(f'{SRC}/textures/block/dreamcatcher.png', f'{A}/textures/entity/primal/dreamcatcher.png')
flat('dreamcatcher', f'{SRC}/textures/item/dreamcatcher.png')
put(f'{A}/models/block/primal/dreamcatcher.json', {'textures': {'particle': 'minecraft:block/bone_block_side'}})
put(f'{A}/blockstates/dreamcatcher.json', {'variants': {'': {'model': f'{NS}block/primal/dreamcatcher'}}})
drops('dreamcatcher', {'type': 'minecraft:item', 'name': NS + 'dreamcatcher', 'condition': {'type': 'minecraft:match_block',
    'blocks': NS + 'dreamcatcher', 'state': {'half': 'top'}}})
put(f'{D}/recipe/dreamcatcher.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': [' A ', 'ACA', 'FFF'],
    'key': {'A': f'#{NS}deer_antlers', 'C': 'minecraft:cobweb', 'F': 'minecraft:feather'}, 'result': {'count': 1, 'id': NS + 'dreamcatcher'}})
LANG['block.jaymoskingdoms.dreamcatcher'] = 'Dreamcatcher'
sound('dreamcatcher.strike', 'Dreamcatcher strikes', [f'block/conduit/attack{i}' for i in range(1, 4)])

# ---- the eagles, their nests and eggs --------------------------------------------------------------------------------
EAGLES = [('harpy_eagle', 'harpy', 'Harpy Eagle', 'polar_bear', 0xFFB9BEC6, 0xFFFFFFFF), ('philippine_eagle', 'philippine', 'Philippine Eagle', 'panda', 0xFFE0C090, 0xFFF2DCC0)]
# (the ones other mods bring: only their eggs are ours)
GUESTS = [('golden_eagle', 'golden', 'Golden Eagle', 0xFFE3B878, 'cubeanimals:eagle'), ('bald_eagle', 'bald', 'Bald Eagle', 0xFFF6F1DE, 'alexsmobs:bald_eagle')]
for age in ('', 'baby/'):
    copy(f'{SRC}/textures/entity/eagle/{age}collar_l.png', f'{A}/textures/entity/primal/eagle/{"chick_" if age else ""}band.png')
copy(f'{SRC}/textures/entity/eagle/baby/eagle.png', f'{A}/textures/entity/primal/eagle/chick.png')
STAGES = ('', '_chipped', '_cracked')


def model(src, name, up=0):
    """A block model of Primal's as one of ours, its textures ours, raised by `up` pixels."""
    text = re.sub(r'primal:block/', NS + 'block/primal/', open(f'{SRC}/models/block/{src}.json').read())
    out = json.loads(text)
    for key in ('format_version', 'credit'):
        out.pop(key, None)
    for e in out['elements']:
        e.pop('color', None)
        if not e.get('rotation', {}).get('angle'):
            e.pop('rotation', None)
        e['from'][1] += up
        e['to'][1] += up
    put(f'{A}/models/block/primal/{name}.json', out)


model('nest', 'eagle_nest')
nest = [{'apply': {'model': f'{NS}block/primal/eagle_nest_base'}}]
model('nest_base', 'eagle_nest_base')
for side in ('north', 'east', 'south', 'west'):
    model(f'nest_{side}_side', f'eagle_nest_{side}')
    nest.append({'apply': {'model': f'{NS}block/primal/eagle_nest_{side}'}, 'when': {side: 'true'}})
for end in ('nest', 'nest_particle', 'eagle_egg_particle'):
    copy(f'{SRC}/textures/block/{end}.png', f'{A}/textures/block/primal/{end}.png')
ground = {}
for eggs, word, shape in ((1, 'one', 'template_one_eagle_egg'), (2, 'two', 'template_two_eagle_eggs')):
    model(shape, shape)
    model(shape, shape + '_nest', 4)
    for hatch, stage in enumerate(STAGES):
        look = f'eagle_egg_{word}{stage}'
        copy(f'{SRC}/textures/block/{look}.png', f'{A}/textures/block/primal/{look}.png')
        for where in ('', '_nest'):
            put(f'{A}/models/block/primal/{look}{where}.json', {'parent': f'{NS}block/primal/{shape}{where}', 'textures': {'egg': f'{NS}block/primal/{look}'}})
        nest.append({'apply': {'model': f'{NS}block/primal/{look}_nest'}, 'when': {'eggs': str(eggs), 'hatch': str(hatch)}})
        ground[f'eggs={eggs},hatch={hatch}'] = {'model': f'{NS}block/primal/{look}'}
put(f'{A}/blockstates/eagle_nest.json', {'multipart': nest})
put(f'{A}/items/eagle_nest.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}block/primal/eagle_nest'}})
LANG['block.jaymoskingdoms.eagle_nest'] = 'Eagle Nest'
copy(f'{SRC}/textures/item/eagle_egg.png', f'{A}/textures/item/primal/eagle_egg.png')
put(f'{A}/models/item/eagle_egg.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}item/primal/eagle_egg'}})

SILK = {'type': 'minecraft:match_tool', 'predicate': {'predicates': {'minecraft:enchantments': [{'enchantments': 'minecraft:silk_touch', 'levels': {'min': 1}}]}}}
WHOLE = {'type': 'minecraft:any_of', 'terms': [SILK, {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}}]}
pools = [{'rolls': 1, 'condition': WHOLE, 'entries': [{'type': 'minecraft:item', 'name': NS + 'eagle_nest'}]},
    {'rolls': 1, 'condition': {'type': 'minecraft:inverted', 'term': WHOLE}, 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:stick', 'modifier': [
        {'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 3, 'max': 6}}, {'type': 'minecraft:explosion_decay'}]}]}]


def laid(name, coat, label, egg_tint):
    """Its egg, laid down or in a nest."""
    it = name + '_egg'
    put(f'{A}/items/{it}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}item/eagle_egg',
        'tints': [{'type': 'minecraft:constant', 'value': egg_tint - (1 << 32)}]}})
    put(f'{A}/blockstates/{it}.json', {'variants': ground})
    LANG[f'block.jaymoskingdoms.{it}'] = label + ' Egg'
    # (one at a time: EagleEggBlock#playerDestroy)
    drops(it, {'type': 'minecraft:item', 'name': NS + it})
    for eggs in (1, 2):
        pools.append({'rolls': 1, 'condition': {'type': 'minecraft:match_block', 'blocks': NS + 'eagle_nest', 'state': {'bird': coat, 'eggs': str(eggs)}},
            'entries': [{'type': 'minecraft:item', 'name': NS + it, 'modifier': [{'type': 'minecraft:set_count', 'count': eggs}]}]})


for name, coat, label, shell, tint, egg_tint in EAGLES:
    copy(f'{SRC}/textures/entity/eagle/{coat}.png', f'{A}/textures/entity/primal/eagle/{coat}.png')
    egg(name, shell, tint, label)
    laid(name, coat, label, egg_tint)
    put(f'{D}/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item',
        'name': 'minecraft:feather', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}},
        {'type': 'minecraft:enchanted_count_increase', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}, 'enchantment': 'minecraft:looting'}]}]}],
        'random_sequence': f'{NS}entities/{name}'})
for name, coat, label, egg_tint, theirs in GUESTS:
    laid(name, coat, label, egg_tint)
put(f'{D}/loot_table/blocks/eagle_nest.json', {'type': 'minecraft:block', 'pools': pools, 'random_sequence': f'{NS}blocks/eagle_nest'})
biomes('harpy_eagle', 'jungle', 'sparse_jungle')
biomes('philippine_eagle', 'bamboo_jungle')
biomes('golden_eagle', 'stony_peaks', 'windswept_hills', 'windswept_gravelly_hills', 'savanna', 'savanna_plateau', 'windswept_savanna')
LAKES = ('taiga', 'snowy_taiga', 'old_growth_pine_taiga', 'old_growth_spruce_taiga', 'windswept_forest')
biomes('bald_eagle', 'frozen_peaks', 'jagged_peaks', 'snowy_slopes', 'grove', *LAKES)
put(f'{D}/tags/worldgen/biome/bald_eagle_lakes.json', {'values': ['minecraft:' + i for i in LAKES]})
put(f'{D}/recipe/eagle_nest.json', {'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': ['#f#', '###'],
    'key': {'#': 'minecraft:stick', 'f': 'minecraft:feather'}, 'result': {'count': 1, 'id': NS + 'eagle_nest'}})
put(f'{D}/worldgen/feature/eagle_nest.json', {'type': NS + 'eagle_nest'})
put(f'{D}/worldgen/placed_feature/eagle_nest.json', {'feature': NS + 'eagle_nest', 'placement': []})
put(f'{D}/tags/entity_type/eagles.json', {'values': [NS + e[0] for e in EAGLES] + [{'id': e[4], 'required': False} for e in GUESTS]})
put(f'{D}/tags/entity_type/eagle_prey.json', {'values': ['minecraft:chicken', 'minecraft:rabbit', 'minecraft:parrot', f'#{NS}nature/small_prey',
    {'id': 'naturalist:duck', 'required': False}]})
sound('eagle.idle', 'Eagle calls', ours('eagle', *[f'eagle_idle{i}' for i in range(1, 6)]))
sound('eagle.hurt', 'Eagle hurts', ours('eagle', *[f'eagle_hurt{i}' for i in range(1, 5)]))
sound('eagle.death', 'Eagle dies', ours('eagle', 'eagle_death1'))
sound('eagle.eat', 'Eagle eats', [f'mob/parrot/eat{i}' for i in range(1, 4)])
sound('eagle.flap', 'Eagle flaps', ours('eagle', *[f'eagle_flap{i}' for i in range(1, 4)]))
sound('eagle.screech', 'Eagle screeches', ours('eagle', 'eagle_shriek1', 'eagle_shriek2'))

# ---- the shared files ------------------------------------------------------------------------------------------------
put(f'{A}/lang/parts/primal.json', LANG)
text = open(f'{A}/sounds.json').read().rstrip()
text = re.sub(r',\n\t"primal\.[\w.]+": \{.*?\n\t\}', '', text, flags=re.S)
more = json.dumps(SOUNDS, indent='\t')
open(f'{A}/sounds.json', 'w').write(text[:-1].rstrip() + ',' + more[1:] + '\n')
json.load(open(f'{A}/sounds.json'))

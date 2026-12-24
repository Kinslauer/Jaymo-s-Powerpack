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
    for e in out.get('elements', []):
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

# ---- the cassowary, its nest and egg, and the fruit it knows -----------------------------------------------------------
for coat in ('midnight', 'sunset'):
    copy(f'{SRC}/textures/entity/cassowary/{coat}.png', f'{A}/textures/entity/primal/cassowary/{coat}.png')
copy(f'{SRC}/textures/entity/cassowary/baby/cassowary.png', f'{A}/textures/entity/primal/cassowary/chick.png')
egg('cassowary', 'wither_skeleton', 0xFF6FA8C8, 'Cassowary')
put(f'{D}/loot_table/entities/cassowary.json', {'type': 'minecraft:entity', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item',
    'name': 'minecraft:feather', 'modifier': [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 2, 'max': 6}},
    {'type': 'minecraft:enchanted_count_increase', 'count': {'type': 'minecraft:uniform', 'min': 0.0, 'max': 1.0}, 'enchantment': 'minecraft:looting'}]}]}],
    'random_sequence': f'{NS}entities/cassowary'})
biomes('cassowary', 'jungle', 'sparse_jungle', 'bamboo_jungle')
sound('cassowary.idle', 'Cassowary booms', ours('cassowary', *[f'cassowary_idle{i}' for i in range(1, 4)]))
sound('cassowary.lunge', 'Cassowary lunges', ours('cassowary', 'cassowary_lunge1', 'cassowary_lunge2'))
sound('cassowary.hurt', 'Cassowary hurts', ours('cassowary', *[f'cassowary_hurt{i}' for i in range(1, 5)]))
sound('cassowary.death', 'Cassowary dies', ours('cassowary', 'cassowary_death1'))
sound('cassowary.eat', 'Cassowary eats', [f'mob/parrot/eat{i}' for i in range(1, 4)])

model('template_cassowary_egg', 'template_cassowary_egg')
model('template_cassowary_egg', 'template_cassowary_egg_nest', 4)
copy(f'{SRC}/textures/block/cassowary_egg_particle.png', f'{A}/textures/block/primal/cassowary_egg_particle.png')
nest = [n for n in nest if 'eggs' not in n.get('when', {})]
ground = {}
for hatch, stage in enumerate(STAGES):
    look = 'cassowary_egg' + stage
    copy(f'{SRC}/textures/block/{look}.png', f'{A}/textures/block/primal/{look}.png')
    for where in ('', '_nest'):
        put(f'{A}/models/block/primal/{look}{where}.json', {'parent': f'{NS}block/primal/template_cassowary_egg{where}',
            'textures': {'egg': f'{NS}block/primal/{look}'}})
    nest.append({'apply': {'model': f'{NS}block/primal/{look}_nest'}, 'when': {'egg': 'true', 'hatch': str(hatch)}})
    ground[f'hatch={hatch}'] = {'model': f'{NS}block/primal/{look}'}
put(f'{A}/blockstates/cassowary_nest.json', {'multipart': nest})
put(f'{A}/items/cassowary_nest.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}block/primal/eagle_nest'}})
put(f'{A}/blockstates/cassowary_egg.json', {'variants': ground})
flat('cassowary_egg', f'{SRC}/textures/item/cassowary_egg.png')
drops('cassowary_egg', {'type': 'minecraft:item', 'name': NS + 'cassowary_egg'})
put(f'{D}/loot_table/blocks/cassowary_nest.json', {'type': 'minecraft:block', 'pools': [{**p, 'entries': [{**e, 'name': e['name'].replace('eagle', 'cassowary')}
    for e in p['entries']]} for p in pools[:2]] + [{'rolls': 1, 'condition': {'type': 'minecraft:match_block', 'blocks': NS + 'cassowary_nest', 'state': {'egg': 'true'}},
    'entries': [{'type': 'minecraft:item', 'name': NS + 'cassowary_egg'}]}], 'random_sequence': f'{NS}blocks/cassowary_nest'})
LANG['block.jaymoskingdoms.cassowary_nest'] = 'Cassowary Nest'
LANG['block.jaymoskingdoms.cassowary_egg'] = 'Cassowary Egg'
put(f'{D}/worldgen/feature/cassowary_nest.json', {'type': NS + 'cassowary_nest'})
put(f'{D}/worldgen/placed_feature/cassowary_nest.json', {'feature': NS + 'cassowary_nest', 'placement': []})
one = lambda name, weight=1: {'type': 'minecraft:item', 'name': name, **({'weight': weight} if weight != 1 else {})}
put(f'{D}/loot_table/archaeology/cassowary_nest.json', {'type': 'minecraft:archaeology', 'pools': [{'rolls': 1, 'entries': [one(NS + 'petrified_fruit'),
    one('minecraft:gold_nugget'), one('minecraft:melon_seeds'), one('minecraft:wheat_seeds'), one('minecraft:stick')]}],
    'random_sequence': f'{NS}archaeology/cassowary_nest'})
put(f'{D}/loot_table/gameplay/cassowary_seeds.json', {'type': 'minecraft:gift', 'pools': [{'rolls': 1, 'entries': [one(f'{NS}{f}_seeds')
    for f in ('litchi', 'kiwano', 'starfruit')]}], 'random_sequence': f'{NS}gameplay/cassowary_seeds'})

model('petrified_fruit', 'petrified_fruit')
copy(f'{SRC}/textures/block/petrified_fruit.png', f'{A}/textures/block/primal/petrified_fruit.png')
flat('petrified_fruit', f'{SRC}/textures/item/petrified_fruit.png')
TURNS = (('north', 0), ('east', 90), ('south', 180), ('west', 270))


def turned(name, y):
    return {'model': f'{NS}block/primal/{name}', **({'y': y} if y else {})}


put(f'{A}/blockstates/petrified_fruit.json', {'variants': {f'facing={f}': turned('petrified_fruit', y) for f, y in TURNS}})
drops('petrified_fruit', {'type': 'minecraft:item', 'name': NS + 'petrified_fruit'})
LANG['block.jaymoskingdoms.petrified_fruit'] = 'Petrified Fruit'


def fortune(fruit, low, high, when, most=None):
    count = [{'type': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': low, 'max': high}},
        {'type': 'minecraft:apply_bonus', 'enchantment': 'minecraft:fortune', 'formula': 'minecraft:uniform_bonus_count', 'parameters': {'bonusMultiplier': 1}}]
    if most:
        count.append({'type': 'minecraft:limit_count', 'limit': {'max': most}})
    count.append({'type': 'minecraft:explosion_decay'})
    return {'rolls': 1, 'condition': when, 'entries': [{'type': 'minecraft:item', 'name': NS + fruit, 'modifier': count}]}


for fruit, label, textures in (('litchi', 'Litchi', ('litchi_juvenile', 'litchi_tree_1', 'litchi_tree_2', 'litchi_tree_3')),
        ('kiwano', 'Kiwano', ('kiwano_juvenile', 'kiwano_juvenile_particle', 'kiwano_full', 'kiwano_full_particle')),
        ('starfruit', 'Starfruit', ('starfruit_juvenile', 'starfruit_tree_1', 'starfruit_tree_2', 'starfruit_tree_3'))):
    for t in textures + (fruit + '_sapling',):
        copy(f'{SRC}/textures/block/{t}.png', f'{A}/textures/block/primal/{t}.png')
    flat(fruit, f'{SRC}/textures/item/{fruit}.png')
    flat(fruit + '_seeds', f'{SRC}/textures/item/{fruit}_seeds.png')
    LANG[f'item.jaymoskingdoms.{fruit}'] = label
    LANG[f'item.jaymoskingdoms.{fruit}_seeds'] = label + ' Seeds'
    LANG[f'block.jaymoskingdoms.{fruit}_sapling'] = label + ' Sapling'
    put(f'{A}/models/block/primal/{fruit}_sapling.json', {'parent': 'minecraft:block/cross', 'textures': {'cross': f'{NS}block/primal/{fruit}_sapling'}})
    put(f'{A}/blockstates/{fruit}_sapling.json', {'variants': {'': {'model': f'{NS}block/primal/{fruit}_sapling'}}})
    drops(fruit + '_sapling', {'type': 'minecraft:item', 'name': f'{NS}{fruit}_seeds'})
    if fruit == 'kiwano':
        model('kiwano_juvenile', 'kiwano_juvenile')
        model('kiwano_full', 'kiwano_full')
        put(f'{A}/blockstates/kiwano_bush.json', {'variants': {f'age={i}': {'model': f'{NS}block/primal/kiwano_{m}'} for i, m in enumerate(('juvenile', 'full'))}})
        LANG['block.jaymoskingdoms.kiwano_bush'] = 'Kiwano Bush'
        put(f'{D}/loot_table/blocks/kiwano_bush.json', {'type': 'minecraft:block', 'pools': [fortune('kiwano', 3, 7,
            {'type': 'minecraft:match_block', 'blocks': NS + 'kiwano_bush', 'state': {'age': '1'}}, 10),
            {'rolls': 1, 'condition': {'type': 'minecraft:match_block', 'blocks': NS + 'kiwano_bush', 'state': {'age': '0'}},
            'entries': [one(NS + 'kiwano_seeds')]}], 'random_sequence': f'{NS}blocks/kiwano_bush'})
        continue
    tree = fruit + '_tree'
    for m in (tree + '_juvenile', tree + '_trunk', f'template_{tree}_top') + tuple(f'{tree}_top_{i}' for i in (1, 2, 3)):
        model(m, m)
    states = {}
    for age in range(4):
        for facing, y in TURNS:
            states[f'age={age},facing={facing},half=lower'] = turned(tree + ('_trunk' if age else '_juvenile'), y)
            states[f'age={age},facing={facing},half=upper'] = turned(f'{tree}_top_{max(1, age)}', y)
    put(f'{A}/blockstates/{tree}.json', {'variants': states})
    LANG[f'block.jaymoskingdoms.{tree}'] = label + ' Tree'
    up = lambda age: {'type': 'minecraft:match_block', 'blocks': NS + tree, 'state': {'age': str(age), 'half': 'upper'}}
    put(f'{D}/loot_table/blocks/{tree}.json', {'type': 'minecraft:block', 'pools': [fortune(fruit, 2, 3, up(3)), fortune(fruit, 1, 2, up(2)),
        {'rolls': 1, 'condition': {'type': 'minecraft:match_block', 'blocks': NS + tree, 'state': {'half': 'lower'}}, 'entries': [one(f'{NS}{fruit}_seeds')]}],
        'random_sequence': f'{NS}blocks/{tree}'})
put(f'{D}/tags/item/exotic_fruits.json', {'values': [NS + f for f in ('litchi', 'kiwano', 'starfruit')]})
put(f'{OUT}/data/c/tags/item/foods/fruit.json', {'values': [f'#{NS}exotic_fruits']})
put(f'{D}/tags/block/fruit_tree_ground.json', {'values': ['#minecraft:dirt', '#minecraft:grass_blocks', 'minecraft:decorated_pot', 'minecraft:farmland']})
copy(f'{SRC}/textures/mob_effect/thorned.png', f'{A}/textures/mob_effect/thorned.png')
LANG['effect.jaymoskingdoms.thorned'] = 'Thorned'

# ---- the log snake and the hollow logs it lives in ---------------------------------------------------------------------
COLOURS = ('null', 'cerulean', 'browned', 'dusty', 'tenebrous', 'aposematic', 'brackish', 'lumber', 'verdant', 'marine', 'skeleton')
for coat in COLOURS + ('marks', 'shed'):
    ours_name = {'null': 'plain'}.get(coat, coat)
    copy(f'{SRC}/textures/entity/snake/{coat}.png', f'{A}/textures/entity/primal/snake/{ours_name}.png')
    copy(f'{SRC}/textures/entity/snake/baby/{coat}.png', f'{A}/textures/entity/primal/snake/{ours_name}_young.png')
egg('log_snake', 'slime', 0xFF9CCB5A, 'Log Snake')
put(f'{D}/loot_table/entities/log_snake.json', {'type': 'minecraft:entity', 'random_sequence': f'{NS}entities/log_snake'})
put(f'{D}/tags/entity_type/log_snake_prey.json', {'values': ['minecraft:chicken', 'minecraft:rabbit']})
sound('snake.idle', 'Log snake hisses', ours('snake', *[f'snake_idle{i}' for i in range(1, 5)]))
sound('snake.hurt', 'Log snake hurts', ours('snake', *[f'snake_hurt{i}' for i in range(1, 4)]))
sound('snake.death', 'Log snake dies', ours('snake', 'snake_death1'))
sound('snake.eat', 'Log snake swallows', ['item/bottle/drink_honey1', 'item/bottle/drink_honey2'])
snore = ours('snake', *[f'snake_snoring{i}' for i in range(1, 5)])
sound('snake.snore', 'Log snake snores', [{'name': n, 'attenuation_distance': 12, 'volume': 0.6} for n in snore])
into, out = ours('snake', 'snake_pop_in1', 'snake_pop_out1')
sound('snake.log_in', 'Log snake goes in', [{'name': into, 'attenuation_distance': 14, 'pitch': p} for p in (0.7, 0.8)])
sound('snake.log_out', 'Log snake comes out', [{'name': out, 'attenuation_distance': 14, 'pitch': p} for p in (0.9, 1.0, 1.1)])
sound('snake.shed', 'Skin tears', [{'name': f'block/sweet_berry_bush/break{i}', 'pitch': 1.4} for i in range(1, 5)])

WOODS = ('oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove')
for wood in WOODS:
    name, bark, end, hole = f'hollow_{wood}_log', f'minecraft:block/{wood}_log', f'minecraft:block/{wood}_log_top', f'{NS}block/primal/hollow_log/{wood}'
    copy(f'{SRC}/textures/block/hollow_log/{wood}.png', f'{A}/textures/block/primal/hollow_log/{wood}.png')
    for side, way in (('', 'north'), ('_side', 'west')):
        put(f'{A}/models/block/primal/{name}{side}.json', {'parent': 'minecraft:block/cube', 'textures': {'particle': bark, 'down': end, 'up': end,
            **{d: hole if d == way else bark for d in ('north', 'east', 'south', 'west')}}})
    # (which end of the block model faces where: as Primal's own block states have it)
    theirs = json.load(open(f'{sys.argv[1]}/src/generated/resources/assets/primal/blockstates/{name}.json'))['variants']
    put(f'{A}/blockstates/{name}.json', {'variants': {k: {**v, 'model': v['model'].replace('primal:block/', NS + 'block/primal/')} for k, v in theirs.items()}})
    put(f'{A}/items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}block/primal/{name}'}})
    drops(name, {'type': 'minecraft:item', 'name': NS + name})
    put(f'{D}/recipe/{wood}_planks_from_hollow_log.json', {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'group': 'planks',
        'ingredients': [NS + name], 'result': {'count': 2, 'id': f'minecraft:{wood}_planks'}})
    LANG['block.jaymoskingdoms.' + name] = 'Hollow ' + wood.replace('_', ' ').title() + ' Log'
put(f'{D}/tags/block/hollow_logs.json', {'values': [f'{NS}hollow_{w}_log' for w in WOODS]})
put(f'{D}/worldgen/feature/hollow_log.json', {'type': NS + 'hollow_log'})
put(f'{D}/worldgen/placed_feature/hollow_log.json', {'feature': NS + 'hollow_log', 'placement': []})
JUNGLES = ('jungle', 'bamboo_jungle')
LANDS = {'cerulean': JUNGLES, 'aposematic': ('sparse_jungle',), 'brackish': ('mangrove_swamp', 'swamp'),
    'lumber': ('taiga', 'snowy_taiga', 'old_growth_pine_taiga', 'old_growth_spruce_taiga'),
    'verdant': ('plains', 'sunflower_plains', 'forest', 'flower_forest', 'birch_forest', 'old_growth_birch_forest', 'dark_forest', 'windswept_forest'),
    'tenebrous': ('savanna', 'savanna_plateau', 'windswept_savanna'), 'dusty': ('badlands', 'eroded_badlands', 'wooded_badlands'),
    'browned': ('desert',), 'marine': ('beach', 'warm_ocean', 'lukewarm_ocean', 'deep_lukewarm_ocean', 'ocean', 'deep_ocean'),
    'skeleton': ('nether_wastes', 'soul_sand_valley', 'crimson_forest', 'warped_forest', 'basalt_deltas')}
for coat, lands in LANDS.items():
    put(f'{D}/tags/worldgen/biome/log_snake/{coat}.json', {'values': ['minecraft:' + i for i in lands]})
# (where it comes in hollow logs, and where, for want of them, it comes as any animal does)
put(f'{D}/tags/worldgen/biome/has_hollow_logs.json', {'values': [f'#{NS}log_snake/{c}' for c in ('cerulean', 'aposematic', 'brackish', 'lumber', 'verdant',
    'tenebrous')]})
put(f'{D}/tags/worldgen/biome/has_log_snake.json', {'values': ['minecraft:desert', f'#{NS}log_snake/dusty', 'minecraft:beach', 'minecraft:soul_sand_valley']})

# ---- the shared files ------------------------------------------------------------------------------------------------
put(f'{A}/lang/parts/primal.json', LANG)
text = open(f'{A}/sounds.json').read().rstrip()
text = re.sub(r',\n\t"primal\.[\w.]+": \{.*?\n\t\}', '', text, flags=re.S)
more = json.dumps(SOUNDS, indent='\t')
open(f'{A}/sounds.json', 'w').write(text[:-1].rstrip() + ',' + more[1:] + '\n')
json.load(open(f'{A}/sounds.json'))

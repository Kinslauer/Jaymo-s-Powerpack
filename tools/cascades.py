"""Build the private Cascades world type. Never put the generated jar in a public export."""
import graphlib
import hashlib
import io
import json
from pathlib import Path
import os
import re
import sys
import time
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
KINGDOMS = ROOT / 'kingdoms/src/main'
URL = 'https://cdn.modrinth.com/data/Jmx5kJiS/versions/lY1huex4/cascades-v1.0.7-26.3.zip'
SHA512 = ('bdcd555546ef67cf8ad84165dd5e873b1b79ce95a88ffee1d08f43bbf5188514'
          '38be4e0c27a0df875f346eb0b3789667bfb5f86fbd60c64c19db921f6dfd6c91')
MC = 'data/minecraft/worldgen/'
JK = 'data/jaymoskingdoms/worldgen/'
DF = 'density_function/overworld/'
KEY = 'jaymoskingdoms:cascades'


def source():
    # outside build/, so a clean or an offline build still has it
    cache = Path(os.environ.get('GRADLE_USER_HOME') or Path.home() / '.gradle') / 'caches/jaymos-cascades' / URL.split('/')[-1]
    if cache.exists() and hashlib.sha512(cache.read_bytes()).hexdigest() == SHA512:
        return cache.read_bytes()
    for left in (2, 1, 0):
        try:
            with urllib.request.urlopen(URL, timeout=45) as response:
                data = response.read()
            break
        except OSError as error:
            if not left:
                raise SystemExit(f'Could not download Cascades from {URL}: {error}')
            time.sleep(3)
    if hashlib.sha512(data).hexdigest() != SHA512:
        raise ValueError('Cascades download failed SHA-512 verification')
    cache.parent.mkdir(parents=True, exist_ok=True)
    cache.write_bytes(data)
    return data


def adapt_biomes(points):
    # Direct multi-noise lists bypass OverworldBiomeBuilder. Mirror TundraWorld and IceCaves.
    for point in points:
        p = point['parameters']
        if point['biome'] == 'minecraft:snowy_plains' and p['temperature'] == [-1, -0.5] and p['humidity'][1] <= -0.35:
            yield dict(biome='jaymospowers:tundra', parameters=dict(p, temperature=[-1, -0.6]))
            yield dict(biome='jaymospowers:lichen_woodland', parameters=dict(p, temperature=[-0.6, -0.5]))
        else:
            yield point
    yield dict(biome='jaymospowers:ice_caves', parameters=dict(temperature=[-1, -0.3], humidity=[-0.35, 1],
               continentalness=[-1, 1], erosion=[-1, 1], depth=[0.2, 0.9], weirdness=[-1, 1], offset=0.1))

    # Lands.pick needs these holders. Park outside reachable climate in the codec's [-2, 2] range.
    java = (KINGDOMS / 'java/com/jaymoskingdoms/lands/Lands.java').read_text(encoding='utf8')
    keys = dict(re.findall(r'(\w+) = key\("(\w+)"\)', java))
    names = re.search(r'ALL = keys\(([^)]+)\)', java).group(1).split(',')
    for i, name in enumerate(names):
        yield dict(biome='jaymoskingdoms:' + keys[name.strip()], parameters=dict(temperature=2, humidity=2,
                   continentalness=2, erosion=2, depth=2, weirdness=round(2-i/1000, 3), offset=1))


def adapt(node, refs, rise, rivers=False):
    if isinstance(node, list):
        return [adapt(item, refs, rise, rivers) for item in node]
    if not isinstance(node, dict):
        return refs.get(node, node)
    # Move beach and hillside surface rules with the land. Keep bedrock and deepslate fixed.
    if node.get('type') == 'minecraft:y_above' and 48 <= node['anchor'].get('absolute', 0) < 128:
        node['anchor']['absolute'] += rise
    if rivers:
        if node.get('axis') == 'y' and 'from_coordinate' in node:
            node['from_coordinate'] += rise
            node['to_coordinate'] += rise
        if node.get('input') == 'minecraft:y':
            node['min_inclusive'] += rise
            node['max_exclusive'] += rise
        if node.get('left') == 'minecraft:y' and node.get('right') == -64:
            node['right'] -= rise
    return {k: adapt(v, refs, rise, rivers) for k, v in node.items()}


def add_our_ground(rules):
    """Cascades lists its surface rules inline, so it never runs our two copies of the game's: Powers'
    material_rule/overworld (tundra, ice caves) and Kingdoms' overworld/surface (the lands)."""
    def only_in(biome):
        return {'type': 'minecraft:condition', 'if_true': {'type': 'minecraft:biome', 'biome_is': biome}, 'then_run': biome}

    at = [i for i, rule in enumerate(rules) if isinstance(rule, dict)
          and rule.get('if_true') == {'type': 'minecraft:above_preliminary_surface'}]
    if len(at) != 1:
        raise ValueError('Unexpected Cascades surface rules')
    rules[at[0]]['then_run']['sequence'].insert(0, 'jaymoskingdoms:lands_surface')
    rules.insert(at[0] + 1, only_in('jaymospowers:ice_caves'))
    rules.insert(at[0], only_in('jaymospowers:tundra'))


def generate(pack, game):
    result = {'fabric.mod.json': dict(schemaVersion=1, id='jaymos_cascades', version='1.0.7',
              name='Cascades for Kingdoms', contact={'homepage': 'https://modrinth.com/datapack/hybrid-beta'},
              depends={'minecraft': '26.3', 'jaymoskingdoms': '*', 'jaymoskingdoms_cascades': '*', 'jaymospowers': '*'})}
    def read(path, jar=pack):
        return json.loads(jar.read(path))

    def kingdom(name):
        return json.loads((KINGDOMS / 'resources' / (MC + DF + name + '.json')).read_bytes())

    sea = (KINGDOMS / 'java/com/jaymoskingdoms/seas/HighSea.java').read_text(encoding='utf8')
    rise = int(re.search(r'RISE = (\d+);', sea).group(1))
    names = ['offset', 'depth', 'factor', 'jaggedness', 'sloped_cheese']
    refs = {'minecraft:overworld/' + name: KEY + '/' + name for name in names}
    # Keep Kingdoms' ocean basins, local climates, village foundations and vanilla biome definitions.
    # Only the new preset resolves the altered terrain, including Cascades' separate interior factor.
    for name in names:
        path = DF + name + '.json'
        value = read(MC + path, game if name == 'depth' else pack)
        if name == 'offset':
            land = value['input']['input']['input']['right']['left']
            if abs(land['left'] + 0.50375) > 1e-6:
                raise ValueError('Unexpected Cascades land offset')
            land['left'] = kingdom('offset')['input']['second']['left']
        result[JK + 'density_function/cascades/' + name + '.json'] = adapt(value, refs, rise)

    for path in pack.namelist():
        if path.startswith(('data/hybrid_beta/', 'assets/hybrid_beta/', 'data/minecraft/tags/')):
            value = read(path)
            result[path] = adapt(value, refs, rise, '/river_carver/' in path or path.endswith('/rivers_extra_density.json'))
    for path in [JK + 'density_function/cascades/factor.json', 'data/hybrid_beta/worldgen/' + DF + 'factor.json']:
        blend = kingdom('factor')['input']['second']
        blend['first'] = result[path]
        result[path] = {'type': 'minecraft:cache', 'input': blend}

    settings = adapt(read(MC + 'noise_settings/overworld.json'), refs, rise)
    for key in ('temperature', 'vegetation'):
        settings['noise_router'][key] = 'minecraft:overworld/' + key
    add_our_ground(settings['material_rule']['sequence'])
    result[JK + 'noise_settings/cascades.json'] = settings
    preset = read(MC + 'world_preset/normal.json', game)
    overworld = read('data/minecraft/dimension/overworld.json')
    generator = overworld['generator']
    generator['settings'] = KEY
    source = generator['biome_source']
    source['biomes'] = list(adapt_biomes(source['biomes']))
    preset['dimensions']['minecraft:overworld'] = overworld
    result[JK + 'world_preset/cascades.json'] = preset
    result['data/minecraft/tags/worldgen/world_preset/normal.json'] = dict(replace=False, values=[KEY])
    add_biome_tags(result)
    result['assets/jaymos_cascades/lang/en_us.json'] = {'generator.' + KEY.replace(':', '.'): 'Cascades + Kingdoms'}
    return result


def add_biome_tags(result):
    """Ensure Cascades' four custom biomes participate in vanilla, Fabric conventional (#c:*), and pack structure/spawn tags."""
    all_four = ['hybrid_beta:autumnal_forest', 'hybrid_beta:rainforest', 'hybrid_beta:seasonal_forest', 'hybrid_beta:temperate_rainforest']
    forests = ['hybrid_beta:autumnal_forest', 'hybrid_beta:seasonal_forest', 'hybrid_beta:temperate_rainforest']
    deciduous = ['hybrid_beta:autumnal_forest', 'hybrid_beta:seasonal_forest']
    taiga = ['hybrid_beta:temperate_rainforest']
    jungle = ['hybrid_beta:rainforest']

    def merge_tag(path, values):
        existing = result.get(path)
        if existing is None:
            result[path] = {'replace': False, 'values': list(values)}
            return
        cur = list(existing.get('values', []))
        for v in values:
            if v not in cur:
                cur.append(v)
        existing['values'] = cur

    # Vanilla overworld, taiga, and structure tags
    for tag, vals in {
        'data/minecraft/tags/worldgen/biome/is_overworld.json': all_four,
        'data/minecraft/tags/worldgen/biome/is_taiga.json': taiga,
        'data/minecraft/tags/worldgen/biome/has_structure/mineshaft.json': all_four,
        'data/minecraft/tags/worldgen/biome/has_structure/stronghold.json': all_four,
        'data/minecraft/tags/worldgen/biome/has_structure/ruined_portal_standard.json': forests,
        'data/minecraft/tags/worldgen/biome/has_structure/ruined_portal_jungle.json': jungle,
        'data/minecraft/tags/worldgen/biome/has_structure/pillager_outpost.json': all_four,
        'data/minecraft/tags/worldgen/biome/has_structure/trail_ruins.json': ['hybrid_beta:temperate_rainforest', 'hybrid_beta:rainforest'],
        'data/minecraft/tags/worldgen/biome/has_structure/jungle_temple.json': jungle,
        'data/minecraft/tags/worldgen/biome/has_structure/village_taiga.json': taiga,
        'data/minecraft/tags/worldgen/biome/has_structure/village_plains.json': deciduous,
        'data/minecraft/tags/worldgen/biome/has_structure/woodland_mansion.json': ['hybrid_beta:temperate_rainforest', 'hybrid_beta:autumnal_forest'],
    }.items():
        merge_tag(tag, vals)

    # Fabric conventional tags read by third-party structure mods (CTOV, Towns & Towers, Hearthstead, Repurposed, etc.)
    for tag, vals in {
        'data/c/tags/worldgen/biome/is_overworld.json': all_four,
        'data/c/tags/worldgen/biome/is_forest.json': forests,
        'data/c/tags/worldgen/biome/forest.json': forests,
        'data/c/tags/worldgen/biome/is_jungle.json': jungle,
        'data/c/tags/worldgen/biome/jungle.json': jungle,
        'data/c/tags/worldgen/biome/is_taiga.json': taiga,
        'data/c/tags/worldgen/biome/taiga.json': taiga,
        'data/c/tags/worldgen/biome/is_temperate.json': forests,
        'data/c/tags/worldgen/biome/is_lush.json': ['hybrid_beta:rainforest', 'hybrid_beta:temperate_rainforest'],
        'data/c/tags/worldgen/biome/is_wet.json': ['hybrid_beta:rainforest', 'hybrid_beta:temperate_rainforest'],
        'data/c/tags/worldgen/biome/is_tree/deciduous.json': deciduous,
        'data/c/tags/worldgen/biome/is_tree/coniferous.json': taiga,
        'data/c/tags/worldgen/biome/is_tree/jungle.json': jungle,
    }.items():
        merge_tag(tag, vals)

    # Mirror explicit forest/taiga/jungle biome entries in Kingdoms/Powers/Graveyard biome tags
    for base in (KINGDOMS / 'resources/data', ROOT / 'src/main/resources/data'):
        if not base.exists():
            continue
        for path in sorted(base.rglob('tags/worldgen/biome/**/*.json')):
            vals = [v['id'] if isinstance(v, dict) else v for v in json.loads(path.read_text(encoding='utf8')).get('values', [])]
            add = []
            if ('minecraft:forest' in vals or 'minecraft:birch_forest' in vals) and '#minecraft:is_forest' not in vals:
                add.extend(deciduous)
            if ('minecraft:taiga' in vals or 'minecraft:old_growth_spruce_taiga' in vals or 'minecraft:old_growth_pine_taiga' in vals) and '#minecraft:is_taiga' not in vals and '#minecraft:is_forest' not in vals:
                add.extend(taiga)
            if ('minecraft:jungle' in vals or 'minecraft:sparse_jungle' in vals) and '#minecraft:is_jungle' not in vals:
                add.extend(jungle)
            if add:
                merge_tag('data/' + path.relative_to(base).as_posix(), sorted(set(add)))


def verify(data, game):
    densities = graphlib.TopologicalSorter()
    for path, value in data.items():
        if path.startswith('data/minecraft/') and ('/tags/' not in path or value.get('replace')):
            raise ValueError('Global override: ' + path)
        if '/density_function/' in path or '/noise_settings/' in path:
            for namespace, name in re.findall(r'"(hybrid_beta|jaymoskingdoms):([\w/]+)"', json.dumps(value)):
                if name in ('gravel_beach', 'sand_beach', 'continents/open'):
                    continue
                if (KINGDOMS / f'resources/data/{namespace}/worldgen/material_rule/{name}.json').exists():
                    continue
                target = f'data/{namespace}/worldgen/density_function/{name}.json'
                if target not in data:
                    raise ValueError(f'{path} refers to missing {target}')
                densities.add(path, target)
    densities.prepare()
    points = data[JK + 'world_preset/cascades.json']['dimensions']['minecraft:overworld']['generator']['biome_source']['biomes']
    biomes = {p['biome'] for p in points}
    required = {'jaymospowers:tundra', 'jaymospowers:lichen_woodland', 'jaymospowers:ice_caves',
                'hybrid_beta:rainforest', 'hybrid_beta:seasonal_forest', 'hybrid_beta:temperate_rainforest'}
    if required - biomes:
        raise ValueError('Missing biomes: ' + str(required - biomes))
    # Check the same per-step feature ordering constraint as the game's feature sorter.
    graph = graphlib.TopologicalSorter()
    for biome in sorted(biomes):
        namespace, name = biome.split(':')
        path = f'data/{namespace}/worldgen/biome/{name}.json'
        if path in data:
            definition = data[path]
        elif path in game.namelist():
            definition = json.loads(game.read(path))
        else:
            base = KINGDOMS if namespace == 'jaymoskingdoms' else ROOT / 'src/main'
            definition = json.loads((base / 'resources' / path).read_bytes())
        for step, features in enumerate(definition['features']):
            for before, after in zip(features, features[1:]):
                graph.add((step, after), (step, before))
    graph.prepare()
    print(f'Cascades: {len(points)} climate points, {len(biomes)} biomes, no feature cycles or global overrides')


if __name__ == '__main__':
    output = Path(sys.argv[1])
    with zipfile.ZipFile(io.BytesIO(source())) as pack, zipfile.ZipFile(sys.argv[2]) as game:
        data = generate(pack, game)
        verify(data, game)
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = output.with_suffix('.tmp')
    with zipfile.ZipFile(temporary, 'w') as jar:
        for path, value in sorted(data.items()):
            jar.writestr(zipfile.ZipInfo(path), json.dumps(value, separators=(',', ':')), zipfile.ZIP_DEFLATED)
    temporary.replace(output)

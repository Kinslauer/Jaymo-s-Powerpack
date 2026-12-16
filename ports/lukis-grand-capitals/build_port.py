"""Build the pack-specific data port. Requires nbtlib; original art remains lukidonu's."""
import gzip
import io
import json
from pathlib import Path
import zipfile
import sys
import nbtlib

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent))
import legacy_26_3  # noqa: E402

out = {}

def put(name, value):
    out[name] = (json.dumps(value, indent=2) + '\n').encode()

with zipfile.ZipFile(ROOT / 'upstream.jar') as upstream:
    loot = {n[len('data/minecraft/loot_table/'):-5] for n in upstream.namelist()
            if n.startswith('data/minecraft/loot_table/') and n.endswith('.json')}
    def rewrite(tag):
        if isinstance(tag, nbtlib.Compound):
            for key, value in list(tag.items()):
                if key == 'LootTable' and str(value).removeprefix('minecraft:') in loot:
                    tag[key] = nbtlib.String('revampedvillages:original/' + str(value).removeprefix('minecraft:'))
                else:
                    rewrite(value)
        elif isinstance(tag, nbtlib.List):
            for value in tag:
                rewrite(value)

    for name in upstream.namelist():
        if name.endswith('/'):
            continue
        if name.startswith('data/revampedvillages/structure/') and name.endswith('.nbt'):
            tag = nbtlib.File.parse(io.BytesIO(gzip.decompress(upstream.read(name))))
            rewrite(tag)
            buf = io.BytesIO()
            tag.write(buf)
            out[name] = gzip.compress(buf.getvalue(), mtime=0)
        elif name.startswith('data/revampedvillages/') and name.endswith('.json') and '/loot_tables/' not in name:
            put(name, json.loads(upstream.read(name)))
        elif name.startswith('data/minecraft/loot_table/') and name.endswith('.json'):
            put(name.replace('data/minecraft/loot_table/', 'data/revampedvillages/loot_table/original/'), json.loads(upstream.read(name)))
        elif name.startswith('data/minecraft/worldgen/structure/') and name.endswith('.json'):
            value = json.loads(upstream.read(name))
            value['project_start_to_heightmap'] = 'WORLD_SURFACE_WG'
            put(name.replace('data/minecraft/', 'data/revampedvillages/'), value)
        elif name.endswith('.png'):
            out[name] = upstream.read(name)
    meta = json.loads(upstream.read('fabric.mod.json'))
    meta['version'] = '1.1.3+jaymo.26.3'
    meta['depends']['minecraft'] = '26.3'
    put('fabric.mod.json', meta)

put('pack.mcmeta', {'pack': {'description': "Luki's Grand Capitals — Jaymo pack port", 'min_format': [121, 0], 'max_format': [121, 0]}})
villages = ['village_' + biome for biome in ['plains', 'desert', 'taiga', 'savanna', 'snowy']]
for group, ids, salt, spacing, separation in [
    ('villages', villages, 213742069, 50, 35),
    ('outposts', ['pillager_outpost'], 213742070, 50, 35),
    ('huts', ['swamp_hut'], 213742071, 50, 35),
]:
    put('data/revampedvillages/worldgen/structure_set/' + group + '.json', {
        'structures': [{'structure': 'revampedvillages:' + name, 'weight': 1} for name in ids],
        'placement': {'type': 'minecraft:random_spread', 'salt': salt, 'spacing': spacing, 'separation': separation}})
put('data/minecraft/tags/worldgen/structure/village.json', {'replace': False, 'values': ['revampedvillages:' + n for n in villages]})

# The upstream outpost has one connector to an absent pool; terminate it cleanly.
put('data/revampedvillages/worldgen/template_pool/outpost/points.json', {'fallback': 'minecraft:empty', 'elements': []})

# Validate every custom pool/template link before packaging.
def check(value):
    if isinstance(value, dict):
        for key, item in value.items():
            if key in ('start_pool', 'fallback', 'location') and isinstance(item, str) and item.startswith('revampedvillages:'):
                kind = 'structure/' if key == 'location' else 'worldgen/template_pool/'
                suffix = '.nbt' if key == 'location' else '.json'
                assert 'data/revampedvillages/' + kind + item.split(':', 1)[1] + suffix in out, item
            check(item)
    elif isinstance(value, list):
        for item in value:
            check(item)
for name, data in out.items():
    if name.endswith('.json'):
        check(json.loads(data))
assert any(n.endswith('.nbt') for n in out)
for name, data in out.items():
    if name.endswith('.nbt'):
        tag = nbtlib.File.parse(io.BytesIO(gzip.decompress(data)))
        for block in tag.get('blocks', []):
            for key, folder in [('pool', 'worldgen/template_pool/'), ('LootTable', 'loot_table/')]:
                ref = str(block.get('nbt', {}).get(key, ''))
                if ref.startswith('revampedvillages:'):
                    assert 'data/revampedvillages/' + folder + ref.split(':', 1)[1] + '.json' in out, ref

# 26.3's shape for block states, spawn overrides and loot: Structure Lib 4.1 no longer rewrites them on the fly
upgraded = legacy_26_3.upgrade_files(out)
print(f'Upgraded {len(upgraded)} files to 26.3 data shape')

target = ROOT / 'build/lukis-grand-capitals-1.1.3-jaymo-26.3.jar'
target.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED) as jar:
    for name, data in sorted(out.items()):
        jar.writestr(name, data)
print(f'Built {target}: {len(out)} entries; custom pool links validated')

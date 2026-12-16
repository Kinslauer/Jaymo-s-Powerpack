"""Bring 1.21-era data files up to the shape Minecraft 26.3 reads.

The same rewrite Moog's Structure Lib makes on the fly (compat/LegacyDataUpgrader): before 4.1 it made it for every
pack, so the ports leaned on it without anyone noticing; 4.1.1 makes it only for packs whose mod depends on Structure
Lib, and the server stopped starting (2026-12-16: Integrated Villages' processor lists, Luki's outpost and swamp hut).
The ports now ship 26.3-shaped data themselves, so they load with any Structure Lib or none.

- Block states (processor lists, template pools, structures): {"Name", "Properties"} become {"id", "properties"};
  minecraft:chain is minecraft:iron_chain.
- Structure spawn overrides: "minCount"/"maxCount" become one "count" (a number, or a uniform range).
- Loot tables, predicates and item modifiers: "function" becomes "type", a "conditions" list becomes one "condition"
  (all_of when there are several), a condition's "condition" becomes "type", and {"min", "max"} number ranges get
  "type": "minecraft:uniform".
"""
import json
import re

BLOCK_STATE_FOLDERS = ('worldgen/processor_list', 'worldgen/template_pool', 'worldgen/structure')
LOOT_FOLDERS = ('loot_table', 'predicate', 'item_modifier')
NUMBER_FIELDS = {'rolls', 'bonus_rolls', 'count', 'levels', 'damage', 'amplifier', 'duration', 'amount', 'chance'}
BLOCK_RENAMES = {'minecraft:chain': 'minecraft:iron_chain'}
_PATH = re.compile(r'^data/[^/]+/(.+)/[^/]+\.json$')


def _folder(name):
    m = _PATH.match(name)
    if not m:
        return None
    sub = m.group(1)
    for folder in BLOCK_STATE_FOLDERS + LOOT_FOLDERS:
        if sub == folder or sub.startswith(folder + '/'):
            return folder
    return None


def block_states(x):
    n = 0
    if isinstance(x, dict):
        if isinstance(x.get('Name'), str) and 'id' not in x:
            x['id'] = x.pop('Name')
            if 'Properties' in x and 'properties' not in x:
                x['properties'] = x.pop('Properties')
            n += 1
        if isinstance(x.get('id'), str) and x['id'] in BLOCK_RENAMES:
            x['id'] = BLOCK_RENAMES[x['id']]
            n += 1
        for v in list(x.values()):
            n += block_states(v)
    elif isinstance(x, list):
        for v in x:
            n += block_states(v)
    return n


def _int_provider(lo, hi):
    return lo if lo == hi else {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi}


def spawn_overrides(structure):
    n = 0
    overrides = structure.get('spawn_overrides')
    if not isinstance(overrides, dict):
        return 0
    for override in overrides.values():
        if not isinstance(override, dict) or not isinstance(override.get('spawns'), list):
            continue
        for spawn in override['spawns']:
            if not isinstance(spawn, dict) or 'count' in spawn or not ('minCount' in spawn or 'maxCount' in spawn):
                continue
            lo = int(spawn.pop('minCount', 1))
            hi = int(spawn.pop('maxCount', lo))
            spawn['count'] = _int_provider(lo, hi)
            n += 1
    return n


def condition(x):
    if not isinstance(x, dict):
        return 0
    n = 0
    if isinstance(x.get('condition'), str) and 'type' not in x:
        x['type'] = x.pop('condition')
        n += 1
    for term in x.get('terms', []) if isinstance(x.get('terms'), list) else []:
        n += condition(term)
    if 'term' in x:
        n += condition(x['term'])
    return n


def loot_tree(x, parent=None):
    n = 0
    if isinstance(x, dict):
        if isinstance(x.get('function'), str) and 'type' not in x:
            x['type'] = x.pop('function')
            n += 1
        if isinstance(x.get('conditions'), list) and 'condition' not in x:
            conds = x.pop('conditions')
            for c in conds:
                n += condition(c)
            if len(conds) == 1:
                x['condition'] = conds[0]
            elif conds:
                x['condition'] = {'type': 'minecraft:all_of', 'terms': conds}
            n += 1
        if parent in NUMBER_FIELDS and 'min' in x and 'max' in x and 'type' not in x:
            x['type'] = 'minecraft:uniform'
            n += 1
        for k, v in list(x.items()):
            n += loot_tree(v, k)
    elif isinstance(x, list):
        for v in x:
            n += loot_tree(v, parent)
    return n


def upgrade(name, value):
    """Rewrites value (parsed JSON of the file at name) in place; returns how many changes it made."""
    folder = _folder(name)
    if folder is None or not isinstance(value, dict):
        return 0
    if folder in BLOCK_STATE_FOLDERS:
        n = block_states(value)
        if folder == 'worldgen/structure':
            n += spawn_overrides(value)
        return n
    n = condition(value) if folder == 'predicate' else 0
    return n + loot_tree(value)


def upgrade_files(out, indent=2):
    """Upgrades every JSON entry of a {path: bytes} jar map in place; returns {path: changes} for the changed ones."""
    changed = {}
    for name in sorted(out):
        if not name.endswith('.json'):
            continue
        value = json.loads(out[name])
        n = upgrade(name, value)
        if n:
            out[name] = (json.dumps(value, indent=indent) + '\n').encode()
            changed[name] = n
    # a second pass must find nothing left to change
    for name in changed:
        assert upgrade(name, json.loads(out[name])) == 0, name
    return changed

#!/usr/bin/env python3
"""Data mistakes that stop the server loading at all (26.3 refuses the whole datapack load for one bad value):
- a crafting/cooking recipe with a category the recipe book doesn't have ("tools" did, 2026-11-11);
- a recipe, loot table or advancement naming one of our items that doesn't exist (jaymospowers:zanite_sword did);
- a loot table or predicate using a condition or function name 26.3 doesn't have (block_state_property, now match_block,
  did). The lists below are 26.3's own (LootItemConditionTypes, LootPredicates, LootItemFunctions, LootPoolEntries);
- any data or asset JSON that doesn't parse at all;
- a loot tag entry with "name" (26.3 reads "items": "#<tag>"), a shaped recipe whose pattern rows differ in width, or an
  ore feature target whose "state" is {"Name": ...} (26.3 wants the block id as a string): the Fae Woods data had all
  three (2026-11-25);
- a written start whose build lacks a mark its tale points at (it would never be raised: WrittenStarts.missingMarks);
- an equipment look (assets/<mod>/equipment) with no layers: 26.3 logs "Map must have contents" for it on every launch.
  An armour drawn by its own model needs no equipment file (the game then draws no layer), so leave the file out.
- two biomes of one land that list the same features in opposite orders ("Feature order cycle found": no chunk with either
  biome's features generates, so the land stops there; banner_meadows and spider_lily_vale did, 2026-12-26). Checked with
  vanilla's own orders (tools/vanilla_feature_order.json); the Moon and Solmere are lands of their own.
An item exists if it has assets/<mod>/items/<id>.json or blockstates/<id>.json, or its id appears as a string in the
mod's Java (items registered without a model file). Run by the PR checks workflow; exits 1 on any finding."""
import glob, json, os, re, sys

MODS = {'jaymospowers': 'src', 'jaymoskingdoms': 'kingdoms/src', 'jaymoskitchen': 'kitchen/src'}
CRAFT = {'building', 'redstone', 'equipment', 'misc'}
COOK = {'food', 'blocks', 'misc'}
LOOT_NAMES = set("""all_of any_of block/fast_cooking damage_source_properties enchantment_active_check entity_properties entity_scores environment_attribute_check float_value_check int_value_check inverted killed_by_player location_check match_block match_tool random_chance random_chance_with_enchanted_bonus survives_explosion table_bonus time_check tool/can_shear tool/can_silk_touch weather_check
apply_bonus copy_components copy_custom_data copy_name copy_state discard enchant_randomly enchant_with_levels enchanted_count_increase exploration_map explosion_decay fill_player_head filtered furnace_smelt limit_count modify_contents sequence set_attributes set_banner_pattern set_book_cover set_components set_contents set_count set_custom_data set_custom_model_data set_damage set_enchantments set_firework_explosion set_fireworks set_instrument set_item set_loot_table set_lore set_name set_ominous_bottle_amplifier set_potion set_random_dyes set_random_potion set_stew_effect set_writable_book_pages set_written_book_pages toggle_tooltips
alternatives dynamic empty group item loot_table sequence slots tag
block chest entity fishing gift archaeology equipment shearing vault barter advancement_reward advancement_entity
advancement_location command selector empty generic block_use entity_interact uniform constant binomial score storage
enchantment_level sum list lookup linear levels_squared clamped fraction exponent""".split())
REF = re.compile(r'"(?:item|id|name|result|ingredient|base|addition|template)"\s*:\s*"(jaymos(?:powers|kingdoms|kitchen)):([a-z0-9_/]+)"')


def stem(path):
	return os.path.splitext(os.path.basename(path))[0]


known = {}
for ns, root in MODS.items():
	ids = {stem(p) for p in glob.glob(f'{root}/**/assets/{ns}/items/*.json', recursive=True)}
	ids |= {stem(p) for p in glob.glob(f'{root}/**/assets/{ns}/blockstates/*.json', recursive=True)}
	# Tinkers' modifiers and materials of ours, which its trait and recipe files name too
	ids |= {stem(p) for p in glob.glob(f'{root}/main/resources/data/{ns}/tinkering/m*/**/*.json', recursive=True)}
	for p in glob.glob(f'{root}/**/*.java', recursive=True):
		ids |= set(re.findall(r'"([a-z0-9_]+)"', open(p, encoding='utf-8', errors='ignore').read()))
	known[ns] = ids

problems = []


def loot_names(node, f):
	if isinstance(node, dict):
		for k, v in node.items():
			if k in ('condition', 'function', 'type') and isinstance(v, str) and v.startswith('minecraft:') and v[10:] not in LOOT_NAMES:
				problems.append(f'{f}: "{k}": "{v}" isn\'t a 26.3 loot name')
			loot_names(v, f)
	elif isinstance(node, list):
		for x in node:
			loot_names(x, f)

def tag_entries_26_3(node, f):
	"""26.3's loot tag entry reads "items" (a holder set, "#<tag>"); "name" stops the server loading."""
	if isinstance(node, dict):
		if node.get('type') in ('minecraft:tag', 'tag') and 'items' not in node:
			problems.append(f'{f}: a tag entry needs "items": "#<tag>" in 26.3, not "name"')
		for v in node.values():
			tag_entries_26_3(v, f)
	elif isinstance(node, list):
		for x in node:
			tag_entries_26_3(x, f)

def loot_tags(node, out=None):
	"""The names of a loot table's tag entries (item tags, not items)."""
	out = set() if out is None else out
	if isinstance(node, dict):
		if node.get('type') in ('minecraft:tag', 'tag'):
			for key in ('items', 'name'):
				if isinstance(node.get(key), str):
					out.add(node[key].lstrip('#'))
		for v in node.values():
			loot_tags(v, out)
	elif isinstance(node, list):
		for x in node:
			loot_tags(x, out)
	return out

for ns, root in MODS.items():
	for f in glob.glob(f'{root}/main/resources/data/**/*.json', recursive=True):
		if '/tags/' in f or '/worldgen/' in f or '/lostcities/' in f:
			# (tags, worldgen's pool and structure names, and Lost Cities' asset names aren't item ids)
			continue
		text = open(f, encoding='utf-8').read()
		if any(f'/{sub}/' in f for sub in ('loot_table', 'predicate', 'item_modifier')):
			try:
				loot_names(json.loads(text), f)
				tag_entries_26_3(json.loads(text), f)
			except ValueError as e:
				problems.append(f'{f}: not valid JSON ({e})')
		if '/recipe/' in f:
			try:
				d = json.loads(text)
			except ValueError as e:
				problems.append(f'{f}: not valid JSON ({e})')
				continue
			kind, cat = d.get('type', ''), d.get('category')
			allowed = COOK if any(k in kind for k in ('smelting', 'blasting', 'smoking', 'campfire')) else CRAFT if kind.startswith('minecraft:crafting') else None
			if cat is not None and allowed is not None and cat not in allowed:
				problems.append(f'{f}: category "{cat}" isn\'t one of {sorted(allowed)}')
			rows = d.get('pattern') if kind == 'minecraft:crafting_shaped' else None
			if isinstance(rows, list) and len({len(r) for r in rows}) > 1:
				problems.append(f'{f}: pattern rows must all be the same width (pad with spaces: "#  ", "## ", "###")')
		tag_names = set()
		if '/loot_table/' in f:
			try:
				tag_names = loot_tags(json.loads(text))
			except ValueError:
				pass
		for m in REF.finditer(text):
			if f'{m.group(1)}:{m.group(2)}' in tag_names:
				# a loot entry of type tag names an item tag, not an item
				continue
			if m.group(2) not in known[m.group(1)]:
				problems.append(f'{f}: {m.group(1)}:{m.group(2)} isn\'t an item or block of ours')

for ns, root in MODS.items():
	for f in glob.glob(f'{root}/*/resources/**/*.json', recursive=True):
		if '/data/' not in f and '/assets/' not in f:
			continue
		try:
			d = json.load(open(f, encoding='utf-8-sig'))
		except ValueError as e:
			problems.append(f'{f}: not valid JSON ({e})')
			continue
		if '/worldgen/feature/' in f and isinstance(d, dict) and d.get('type') in ('minecraft:ore', 'minecraft:scattered_ore'):
			for t in d.get('targets') or []:
				if isinstance(t, dict) and isinstance(t.get('state'), dict) and 'Name' in t['state']:
					problems.append(f'{f}: an ore target\'s "state" is the block id as a string in 26.3, not {{"Name": ...}}')
		if '/equipment/' in f and '/assets/' in f and isinstance(d, dict) and not d.get('layers'):
			problems.append(f'{f}: equipment look with no layers (delete the file if the armour has its own model)')

def nbt_root(path):
	"""A structure template's root compound (gzipped NBT), as plain Python values."""
	import gzip, io, struct
	raw = open(path, 'rb').read()
	try:
		raw = gzip.decompress(raw)
	except OSError:
		pass
	f = io.BytesIO(raw)

	def num(fmt, size):
		return struct.unpack(fmt, f.read(size))[0]

	def payload(t):
		if t in (1, 2, 3, 4, 5, 6):
			fmt, size = {1: ('>b', 1), 2: ('>h', 2), 3: ('>i', 4), 4: ('>q', 8), 5: ('>f', 4), 6: ('>d', 8)}[t]
			return num(fmt, size)
		if t == 7:
			return f.read(num('>i', 4))
		if t == 8:
			return f.read(num('>H', 2)).decode('utf-8', 'replace')
		if t == 9:
			et = f.read(1)[0]
			return [payload(et) for _ in range(num('>i', 4))]
		if t == 10:
			d = {}
			while True:
				t2 = f.read(1)[0]
				if t2 == 0:
					return d
				k = f.read(num('>H', 2)).decode('utf-8', 'replace')
				d[k] = payload(t2)
		if t == 11:
			return [num('>i', 4) for _ in range(num('>i', 4))]
		if t == 12:
			return [num('>q', 8) for _ in range(num('>i', 4))]
		raise ValueError(f'unknown tag {t}')

	t = f.read(1)[0]
	f.read(num('>H', 2))
	return payload(t)


# A structure template saved at DataVersion 5006 or later must name its block states {id, properties}: the game's fixer
# only upgrades older templates, so {Name, Properties} at 5006+ is read as all air (2026-12-19: every written start and
# every smalls/ design stood as nothing but the air it dug, and a newcomer woke in the lake the way-hut was dug out of).
for ns, root in MODS.items():
	for f in glob.glob(f'{root}/*/resources/data/**/structure/**/*.nbt', recursive=True):
		try:
			d = nbt_root(f)
		except Exception as e:
			problems.append(f'{f}: not a readable structure template ({e})')
			continue
		if not isinstance(d, dict) or d.get('DataVersion', 0) < 5006:
			continue
		pals = d.get('palettes') or ([d['palette']] if 'palette' in d else [])
		if any(isinstance(s, dict) and 'Name' in s and 'id' not in s for pal in pals for s in pal):
			problems.append(f'{f}: DataVersion {d["DataVersion"]} with {{"Name", "Properties"}} block states reads as all air in 26.3 '
				'(write {"id", "properties"}, or save it at the DataVersion it was made in)')

# A written start's build must hold every mark its tale points at (WrittenStarts.missingMarks refuses to raise it otherwise):
# a "place:<mark>" for each tale place "at": "written" (its "mark", else its key), a "gate:<key>" for each step's "opens".
for f in sorted(glob.glob('kingdoms/src/main/resources/data/jaymoskingdoms/written_starts/*.json')):
	try:
		start = json.load(open(f, encoding='utf-8-sig'))
	except ValueError:
		continue
	ns, _, path = str(start.get('structure', '')).partition(':')
	nbt = f'kingdoms/src/main/resources/data/{ns}/structure/{path}.nbt'
	if not os.path.exists(nbt):
		problems.append(f'{f}: its structure {start.get("structure")} has no file {nbt}')
		continue
	d = nbt_root(nbt)
	have = set()
	for b in d.get('blocks') or []:
		tag = b.get('nbt') if isinstance(b, dict) else None
		if isinstance(tag, dict) and str(tag.get('mode', '')).upper() == 'DATA':
			mark = str(tag.get('metadata', '')).strip()
			have.add('spawn' if mark == 'spawn' or mark.startswith('spawn:') else mark)
	need = set()
	tale_file = f'kingdoms/src/main/resources/data/jaymoskingdoms/tales/{start.get("tale", "")}.json'
	if start.get('tale') and os.path.exists(tale_file):
		tale = json.load(open(tale_file, encoding='utf-8-sig'))
		for key, place in (tale.get('places') or {}).items():
			if isinstance(place, dict) and place.get('at') == 'written':
				need.add('place:' + place.get('mark', key))
		for step in (tale.get('steps') or {}).values():
			if isinstance(step, dict):
				opens = step.get('opens') or []
				need |= {'gate:' + g for g in ([opens] if isinstance(opens, str) else opens)}
	elif start.get('tale'):
		problems.append(f'{f}: its tale {start["tale"]} has no file {tale_file}')
	missing = sorted(need - have) or ([] if have else ['any mark at all'])
	if missing:
		problems.append(f'{f}: its build {nbt} lacks the marks {missing}, so it would never be raised')


def order_cycles(name, lists):
	"""lists: (biome, step, features). Any loop in "this comes before that", per step, is one the game refuses."""
	after = {}
	for biome, step, features in lists:
		for a, b in zip(features, features[1:]):
			after.setdefault((step, a), {}).setdefault((step, b), biome)
	state = {}
	for root in list(after):
		stack = [(root, iter(after.get(root, ())))] if root not in state else []
		if stack:
			state[root] = 1
		while stack:
			node, nexts = stack[-1]
			for b in nexts:
				if state.get(b) == 1:
					loop = [n for n, _ in stack]
					loop = loop[loop.index(b):] + [b]
					problems.append(f'{name}: features in opposite orders, so its land would not generate: ' + ', '.join(
						f'{x[1]} before {y[1]} in {after[x][y]}' for x, y in zip(loop, loop[1:])))
				elif b not in state:
					state[b] = 1
					stack.append((b, iter(after.get(b, ()))))
					break
			else:
				state[node] = 2
				stack.pop()


def full(feature):
	return feature if ':' in feature else 'minecraft:' + feature


lands = {'Overworld': [('vanilla', int(step), [full(x) for x in features])
	for step, lists in json.load(open('tools/vanilla_feature_order.json')).items() for features in lists], 'the Moon': [], 'Solmere': []}
for root in ('src', 'kingdoms/src', 'kitchen/src'):
	for f in sorted(glob.glob(f'{root}/main/resources/data/*/worldgen/biome/**/*.json', recursive=True)):
		land = 'the Moon' if stem(f).startswith('moon_') else 'Solmere' if stem(f).startswith('solmere_') else 'Overworld'
		for step, features in enumerate(json.load(open(f, encoding='utf-8-sig')).get('features', [])):
			if isinstance(features, list):
				lands[land].append((stem(f), step, [full(x) for x in features if isinstance(x, str)]))
for land, lists in lands.items():
	order_cycles(land, lists)

# what code adds to biomes goes after each biome's own list, in order of name: a feature that a biome of ours lists too would
# stand in two orders (spider_lily_vale's mohknee_maples and cherry_grove's, 2026-12-26)
by_code = set()
for root in ('src', 'kingdoms/src', 'kitchen/src'):
	for f in glob.glob(f'{root}/main/java/**/*.java', recursive=True):
		text = open(f, encoding='utf-8', errors='ignore').read()
		if 'BiomeModifications.addFeature(' in text:
			for call in re.findall(r'BiomeModifications\.addFeature\((.*?)\);', text, re.S) + re.findall(r'String\[\] SCATTERED = \{(.*?)\}', text, re.S):
				by_code |= set(re.findall(r'"([a-z0-9_/]+)"', call))
for biome, step, features in lands['Overworld']:
	for x in features:
		if biome != 'vanilla' and x.startswith('jaymos') and x.split(':')[1] in by_code:
			problems.append(f'{biome} lists {x}, which code adds to other biomes too: give the biome a copy of it under another name')

for p in problems:
	print(p)
print(f'Data references: {len(problems)} problem(s).')
sys.exit(1 if problems else 0)

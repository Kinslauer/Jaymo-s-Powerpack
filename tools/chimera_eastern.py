"""Run from the repo root, with the private Epic Knights Bedrock archive (theblackchimera's EK-Beta) as the only argument:

    python -I tools/chimera_eastern.py <EK-Beta.mcaddon>

Run tools/gen_armour_kinds.py afterwards to refresh the warmth tags, and tools/eastern_check.py to check the lot.

Reads the archive in memory and writes only what Kingdoms uses: the eastern armour and the medieval designs the Java Epic
Knights lacks (baked limbs, textures, icons, the eastern_armour.json catalogue BlossomArmour loads), the eastern arms and
the arming sword, bardiche and scythe (EasternArms), the two bows, the makings, their names, recipes and tags. His weapon
models are his icons a pixel thick, so the icon is the held model too, drawn at his size in the hand.
"""
from collections import Counter, defaultdict
from io import BytesIO
import json
import math
from pathlib import Path
import re
import sys
from zipfile import ZipFile

sys.path[:0] = [str(Path(__file__).resolve().parent)]
try:
    from PIL import Image
except ImportError:  # python -I leaves the user's own packages out
    import site
    sys.path.append(site.getusersitepackages())
    from PIL import Image
import chimera_bake

ROOT = Path('kingdoms/src/main/resources')
ASSETS = ROOT / 'assets/jaymoskingdoms'
DATA = ROOT / 'data'
NS = 'jaymoskingdoms:'
RP, BP = 'The_Epic_Knights_Mod_1.21.0_RP/', 'The_Epic_Knights_Mod_1.21.0_BP/'
PACK = ZipFile(sys.argv[1])
NAMES = set(PACK.namelist())
LIMB = {n.lower(): n for n in chimera_bake.LIMBS}
PIVOT = dict(head=[0, 24, 0], body=[0, 24, 0], rightArm=[-5, 22, 0], leftArm=[5, 22, 0], rightLeg=[-1.9, 12, 0], leftLeg=[1.9, 12, 0])

COLOURS4 = ('black', 'blue', 'red', 'white')
CREST_COLOURS = ('blue', 'brown', 'cyan', 'green', 'light_blue', 'light_gray', 'lime', 'magenta', 'orange', 'pink', 'purple', 'red', 'white', 'yellow')
CLOAK_COLOURS = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')
JINBAORI = ('black', 'blue', 'green', 'orange', 'purple', 'red', 'yellow')
TIERS = {'wooden': 'wooden', 'stone': 'stone', 'iron': 'iron', 'golden': 'gold', 'steel': 'steel', 'diamond': 'diamond', 'netherite': 'netherite'}

lang, catalogue, tags = {}, {}, defaultdict(list)


def tolerant(text):
    """Bedrock's JSON: comments, trailing commas and numbers like .5 are all let through."""
    text = re.sub(r'("(?:[^"\\]|\\.)*")|//[^\n]*|/\*.*?\*/', lambda m: m[1] or '', text, flags=re.S)
    text = re.sub(r'("(?:[^"\\]|\\.)*")|,(\s*[}\]])', lambda m: m[1] or m[2], text)
    text = re.sub(r'("(?:[^"\\]|\\.)*")|(?<![\d.])\.(\d)', lambda m: m[1] or '0.' + m[2], text)
    return json.loads(text, strict=False)


def read(path):
    return tolerant(PACK.read(path).decode('utf-8-sig'))


def image(path):
    for end in ('.png', '.tga', ''):
        if RP + path + end in NAMES:
            return Image.open(BytesIO(PACK.read(RP + path + end))).convert('RGBA')
    raise KeyError(path)


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(obj, Image.Image):
        obj.save(path)
    else:
        path.write_text(json.dumps(obj, indent=None if 'bbmodels' in path.parts else 2) + '\n', encoding='utf8', newline='\n')


def files(folder):
    return sorted(n for n in NAMES if n.startswith(folder) and n.endswith('.json'))


ICONS = read(RP + 'textures/item_texture.json')['texture_data']
LOOKS, GEOMETRY, ITEMS = {}, {}, {}
for n in files(RP + 'attachables/'):
    d = read(n)['minecraft:attachable']['description']
    LOOKS.setdefault(d['identifier'].split(':')[1], d)
for n in files(RP + 'models/entity/'):
    j = read(n)
    for g in j.get('minecraft:geometry', []):
        GEOMETRY[g['description']['identifier']] = g
    for key, g in j.items():  # the older format: the geometry's name is the key
        if key.startswith('geometry.'):
            GEOMETRY.setdefault(key.split(':')[0], dict(description=dict(identifier=key, texture_width=g.get('texturewidth', 64),
                texture_height=g.get('textureheight', 32)), bones=g['bones']))
for n in files(BP + 'items/'):
    try:
        entry = read(n)['minecraft:item']
    except ValueError:
        continue  # his blank templates
    ITEMS[entry['description']['identifier'].split(':')[1]] = entry


def icon(source, dyed=False):
    i = ITEMS[source]['components']['minecraft:icon']
    if isinstance(i, dict):
        i = i['textures']['dyed' if dyed else 'default'] if 'textures' in i else i['texture']
    t = ICONS[i]['textures']
    art = image(t if isinstance(t, str) else t[0])
    side = max(art.size)
    if art.size != (side, side):  # squared up on its butt end, so its pixels stay square
        square = Image.new('RGBA', (side, side))
        square.paste(art, (0, side - art.height))
        art = square
    return art


def limbs(geo):
    """His geometry with every limb at the root, under one spelling and at the vanilla pivot: some of his suits nest them."""
    bones = {b['name']: dict(b) for b in geo['bones']}
    names = {n: LIMB[n.lower()] for n in bones if n.lower() in LIMB}

    def limb(n):
        while n and n not in names:
            n = bones[n].get('parent') if n in bones else None
        return n
    out = []
    for n, b in bones.items():
        cubes = [dict(c, **{k: b[k] for k in ('mirror', 'inflate') if k in b and k not in c}) for c in b.get('cubes', [])]
        if n in names:
            assert not any(b.get('rotation', (0, 0, 0))), n
            out.append(dict(name=names[n], pivot=PIVOT[names[n]], cubes=cubes))
        elif limb(n):
            parent = b['parent']
            out.append(dict(name=n, parent=names.get(parent, parent), pivot=b.get('pivot', [0, 0, 0]),
                rotation=b.get('rotation', b.get('bind_pose_rotation', (0, 0, 0))), cubes=cubes))
        else:
            assert not cubes, n + ' hangs on no limb'
    # leave out limbs with nothing on them
    full = set()
    by = {b['name']: b for b in out}
    for b in out:
        if b['cubes']:
            while b:
                full.add(b['name'])
                b = by.get(b.get('parent'))
    return dict(description=geo['description'], bones=[b for b in out if b['name'] in full])


MESHES = {}


def bake(geometry, skin, helm):
    model = 'ek_' + geometry.split('.')[1].removeprefix('knights_').replace('blacktwoeadedeagle', 'black_eagle').replace(
        'blackdragon', 'black_dragon').replace('maximillian', 'maximilian')
    mesh, atlas = chimera_bake.mesh(model, limbs(GEOMETRY[geometry]), skin)
    for b in mesh['bones']:
        if b['parent'] < 0:
            chimera_bake.on_limb(b)
            if helm and b['quads']:
                # Bedrock hides the hair under his helms. Here the few that sit level with the scalp are lifted clear of it
                crown = min(q[i] for q in b['quads'] for i in (1, 6, 11, 16))
                b['pivot'][1] = round(min(0, -8.6 - crown), 4)
    assert any(b['quads'] for b in mesh['bones']), model
    # one shape for every colour that wears it
    assert MESHES.setdefault(model, mesh) == mesh, model
    save(ASSETS / f'bbmodels/blossom/{model}.json', mesh)
    return model, atlas


def flat(name, label, skin, dyed=None, parent='minecraft:item/generated', display=None):
    save(ASSETS / f'textures/item/epic_knights/{name}.png', skin)
    model = dict(parent=parent, textures=dict(layer0=NS + 'item/epic_knights/' + name))
    if display:
        model['display'] = display
    save(ASSETS / f'models/item/epic_knights/{name}.json', model)
    plain = dict(type='minecraft:model', model=NS + 'item/epic_knights/' + name)
    if dyed:
        save(ASSETS / f'textures/item/epic_knights/{name}_dyed.png', dyed)
        save(ASSETS / f'models/item/epic_knights/{name}_dyed.json', dict(parent=parent, textures=dict(
            layer0=NS + 'item/epic_knights/' + name, layer1=NS + f'item/epic_knights/{name}_dyed')))
        plain = dict(type='minecraft:condition', property='minecraft:has_component', component='minecraft:dyed_color', on_false=plain,
            on_true=dict(type='minecraft:model', model=NS + f'item/epic_knights/{name}_dyed',
                tints=[dict(type='minecraft:constant', value=-1), dict(type='minecraft:dye', default=-1)]))
    save(ASSETS / f'items/{name}.json', dict(model=plain))
    lang['item.jaymoskingdoms.' + name] = label


def only_dyed(skin, plain):
    """The part of a dyeable skin that takes the dye, drawn over the plain one: what he marks with a near-clear alpha (3), or, on
    the headband, which marks nothing, all of it."""
    marked = [p for p in skin.get_flattened_data() if 0 < p[3] < 255] if hasattr(skin, 'get_flattened_data') else [p for p in skin.getdata() if 0 < p[3] < 255]
    out = Image.new('RGBA', skin.size)
    for x in range(skin.width):
        for y in range(skin.height):
            r, g, b, a = skin.getpixel((x, y))
            if (0 < a < 255) if marked else a:
                out.putpixel((x, y), (r, g, b, 255))
    return out


def recipe(name, obj):
    save(DATA / f'jaymoskingdoms/recipe/epic_knights/{name}.json', obj)


def shaped(name, result, pattern, count=1, category='equipment', suffix='', **key):
    out = dict(id=NS + result)
    if count > 1:
        out['count'] = count
    recipe(name + suffix, dict(type='minecraft:crafting_shaped', category=category, key=key, pattern=pattern, result=out))


def smithing(name, base, addition, result, template=None):
    r = dict(type='minecraft:smithing_transform', addition=addition, base=base, result=dict(id=NS + result))
    if template:
        r['template'] = template
    recipe(name, r)


# ===== what is worn ====================================================================================================
SLOTS = dict(helm='head', hat='head', suit='chest', robes='chest', legs='leg', mask='foot', coat='foot')


def worn(source, name, label, kind, stuff, make, heavy=False):
    """{stuff}: the material BlossomArmour gives it. {make}: plate, mail or cloth, what a blow and the weather find."""
    look = LOOKS[source]
    skin = image(look['textures']['default'])
    model, atlas = bake(look['geometry']['default'], skin, kind == 'helm')
    save(ASSETS / f'textures/entity/bb/blossom/{name}.png', atlas)
    piece = dict(model=model, kind=kind, stuff=stuff, make=make)
    dyed = None
    if 'dyed' in look['textures']:
        piece['dyed'] = True
        save(ASSETS / f'textures/entity/bb/blossom/{name}_dyed.png', only_dyed(image(look['textures']['dyed']), skin))
        dyed = only_dyed(icon(source, True), icon(source))
        tags['minecraft/tags/item/cauldron_can_remove_dye'].append(NS + name)
        recipe(name + '_dyed', dict(type='minecraft:crafting_dye', dye='#minecraft:dyes', group='dyed_armor', result=dict(id=NS + name), target=NS + name))
    flat(name, label, icon(source), dyed)
    catalogue[name] = piece
    tags['jaymoskingdoms/tags/item/' + ('heavy' if heavy else 'light') + '_armor'].append(NS + name)
    tags[f'jaymospowers/tags/item/{make}_armor'].append(NS + name)
    tags[f'minecraft/tags/item/{SLOTS[kind]}_armor'].append(NS + name)


def cap(s):
    return s.replace('_', ' ').title()


for c in COLOURS4:
    C = cap(c)
    worn('samurai_armour_' + c, 'samurai_armour_' + c, C + ' Samurai Armour', 'suit', 'samurai', 'mail')
    worn('samurai_leggings_' + c, 'samurai_leggings_' + c, C + ' Samurai Leggings', 'legs', 'samurai', 'mail')
    worn('light_ashigaru_armour_' + c, 'light_ashigaru_armour_' + c, C + ' Light Ashigaru Armour', 'suit', 'ashigaru_light', 'mail')
    worn('ashigaru_armour_' + c, 'ashigaru_armour_' + c, C + ' Ashigaru Armour', 'suit', 'ashigaru', 'mail')
    worn('heavy_ashigaru_armour_' + c, 'heavy_ashigaru_armour_' + c, C + ' Heavy Ashigaru Armour', 'suit', 'ashigaru_heavy', 'mail')
    worn('ashigaru_leggings_' + c, 'ashigaru_leggings_' + c, C + ' Ashigaru Leggings', 'legs', 'ashigaru', 'mail')
    for horned in ('', '_horned'):
        for face, says in (('', ''), ('_halfmask', ' with Half Mask'), ('_menpo', ' with Menpo'), ('_menpo_moustache', ' with Moustached Menpo'),
                ('_menpo_moustachebeard', ' with Bearded Menpo')):
            source = f'kabuto_{c}{horned}{face}'
            worn(source, source.replace('moustachebeard', 'beard'), C + (' Horned' if horned else '') + ' Kabuto' + says, 'helm', 'samurai', 'mail')
worn('menpo', 'menpo', 'Menpo', 'mask', 'samurai', 'mail')
worn('menpo_moustache', 'menpo_moustache', 'Moustached Menpo', 'mask', 'samurai', 'mail')
worn('menpo_moustachebeard', 'menpo_beard', 'Bearded Menpo', 'mask', 'samurai', 'mail')
worn('half_mask', 'half_mask', 'Half Mask', 'mask', 'samurai', 'mail')
worn('tengu_mask', 'tengu_mask', 'Tengu Mask', 'hat', 'cloth', 'cloth')
worn('ninja_armour', 'ninja_armour', 'Ninja Armour', 'robes', 'cloth', 'cloth')
worn('ninja_leggings', 'ninja_leggings', 'Ninja Leggings', 'legs', 'cloth', 'cloth')
worn('headband', 'headband', 'Headband', 'hat', 'cloth', 'cloth')
for hat in ('roningasa', 'sandogasa', 'toroigasa'):
    worn(hat, hat, cap(hat), 'hat', 'cloth', 'cloth')
    tags['jaymoskitchen/tags/item/cool_clothing'].append(NS + hat)
worn('mongolian_lamellar_armour', 'mongolian_lamellar_armour', 'Mongolian Lamellar Armour', 'suit', 'steppe', 'mail')
worn('mongolian_lamellar_leggings', 'mongolian_lamellar_leggings', 'Mongolian Lamellar Leggings', 'legs', 'steppe', 'mail')
worn('mongolian_lamellar_helm', 'mongolian_lamellar_helm', 'Mongolian Lamellar Helm', 'helm', 'steppe', 'mail')
worn('mongol_deel', 'mongol_deel', 'Mongol Deel', 'robes', 'cloth', 'cloth')
worn('saracen_armour', 'saracen_armour', 'Saracen Armour', 'suit', 'iron', 'mail')
worn('saracen_helm', 'saracen_helm', 'Saracen Helm', 'helm', 'iron', 'mail')
worn('mamluk_helm', 'mamluk_helm', 'Mamluk Helm', 'helm', 'iron', 'mail')
worn('chinese_mountain_pattern_armour', 'mountain_pattern_armour', 'Chinese Mountain Pattern Armour', 'suit', 'mountain', 'plate', True)
worn('chinese_mountain_pattern_helm', 'mountain_pattern_helm', 'Chinese Mountain Pattern Helm', 'helm', 'mountain', 'plate', True)
worn('travellers_robe', 'travellers_robe', "Traveller's Robe", 'robes', 'cloth', 'cloth')
worn('travellers_leggings', 'travellers_leggings', "Traveller's Leggings", 'legs', 'cloth', 'cloth')
for c in JINBAORI:
    worn('jinbaori_' + c, 'jinbaori_' + c, cap(c) + ' Jinbaori', 'coat', 'cloth', 'cloth')
eastern = len(catalogue)

# the medieval designs the Java Epic Knights lacks
for source, label in (('barrel_greathelm', 'Barrel Greathelm'), ('bascinet_helm', 'Bascinet'), ('closed_helm', 'Closed Helm'),
        ('grand_bascinet_helm', 'Grand Bascinet'), ('great_helm', 'Great Helm'), ('jousting_helm', 'Jousting Helm'),
        ('maximillian_helm', 'Maximilian Helm'), ('sallet_helm', 'Sallet')):
    worn('royal_' + source, 'royal_' + source.replace('maximillian', 'maximilian'), 'Royal ' + label, 'helm', 'plate', 'plate', True)
worn('barrel_greathelm', 'barrel_greathelm', 'Barrel Greathelm', 'helm', 'plate', 'plate', True)
worn('closed_helm', 'closed_helm', 'Closed Helm', 'helm', 'plate', 'plate', True)
worn('enclosed_helm', 'enclosed_helm', 'Enclosed Helm', 'helm', 'iron', 'plate')
worn('milanese_barbute', 'milanese_barbute', 'Milanese Barbute', 'helm', 'plate', 'plate')
worn('greenwich_armour', 'greenwich_armour', 'Greenwich Armour', 'suit', 'plate', 'plate', True)
worn('xiiicentury_knightarmour', 'xiii_century_knight_armour', 'XIII-Century Knight Armour', 'suit', 'iron', 'mail')
worn('xiiicentury_knightleggings', 'xiii_century_knight_leggings', 'XIII-Century Knight Leggings', 'legs', 'iron', 'mail')
worn('hooded_cowl', 'hooded_cowl', 'Hooded Cowl', 'hat', 'cloth', 'cloth')
worn('tunic', 'tunic', 'Tunic', 'robes', 'cloth', 'cloth')
for c in CLOAK_COLOURS:
    worn(c + '_cloak', 'cloak_' + c, cap(c) + ' Cloak', 'coat', 'cloth', 'cloth')
CRESTS = (('blackdragon', 'black_dragon', 'Black Dragon'), ('blacktwoheadedeagle', 'black_eagle', 'Black Two-Headed Eagle'))
for his, ours, says in CRESTS:
    for c in CREST_COLOURS:
        worn(f'{c}_surcoat_{his}crest', f'surcoat_{ours}_{c}', f'{cap(c)} Surcoat with {says}', 'coat', 'cloth', 'cloth')
worn('crusader_surcoat', 'surcoat_cross_crusader', 'Crusader Surcoat', 'coat', 'cloth', 'cloth')
worn('hospitaller_crusader_surcoat', 'surcoat_cross_hospitaller', 'Hospitaller Surcoat', 'coat', 'cloth', 'cloth')
medieval = len(catalogue) - eastern

# ===== the makings =====================================================================================================
PATTERNS = {'black_dragon': 'armour_pattern_blackdragon', 'black_eagle': 'armour_pattern_blacktwoheadedeagle', 'black_cross': 'armour_pattern_blackcross'}
for p, says in (('black_dragon', 'Black Dragon'), ('black_eagle', 'Black Two-Headed Eagle'), ('black_cross', 'Black Cross')):
    flat(p + '_armour_pattern', says + ' Armour Pattern', icon(PATTERNS[p]))
shaped('black_cross_armour_pattern', 'black_cross_armour_pattern', ['PDP', 'DDD', 'PDP'], category='misc', P='minecraft:paper', D='minecraft:black_dye')
shaped('black_dragon_armour_pattern', 'black_dragon_armour_pattern', ['PDP', 'DHD', 'PDP'], category='misc', P='minecraft:paper', D='minecraft:black_dye', H='minecraft:bone')
shaped('black_eagle_armour_pattern', 'black_eagle_armour_pattern', ['PDP', 'DFD', 'PDP'], category='misc', P='minecraft:paper', D='minecraft:black_dye', F='minecraft:feather')
for _, ours, _ in CRESTS:
    for c in CREST_COLOURS:
        shaped(f'surcoat_{ours}_{c}', f'surcoat_{ours}_{c}', ['WPW', 'WWW', 'WWW'], W=f'minecraft:{c}_wool', P=NS + ours + '_armour_pattern')
for name, wool, dye in (('crusader', 'white', 'red'), ('hospitaller', 'black', 'white')):
    shaped('surcoat_cross_' + name, 'surcoat_cross_' + name, ['WPW', 'WDW', 'WWW'], W=f'minecraft:{wool}_wool', P=NS + 'black_cross_armour_pattern', D=f'minecraft:{dye}_dye')

flat('bundle_of_straw', 'Bundle of Straw', icon('bundle_of_straw'))
shaped('bundle_of_straw', 'bundle_of_straw', ['WW ', ' SW', ' SW'], count=4, category='misc', W='minecraft:wheat', S='minecraft:string')
STRAW = NS + 'bundle_of_straw'
shaped('sandogasa', 'sandogasa', ['BBB', 'B B', 'SSS'], B=STRAW, S='minecraft:string')
shaped('roningasa', 'roningasa', ['BBB', 'BSB', 'B B'], B=STRAW, S='minecraft:string')
shaped('toroigasa', 'toroigasa', [' B ', 'BSB', 'B B'], B=STRAW, S='minecraft:string')

flat('lacquered_iron_plate', 'Lacquered Iron Plate', icon('lacquered_iron_plate'))
shaped('lacquered_iron_plate', 'lacquered_iron_plate', ['IR', 'RI'], count=2, category='misc', I='minecraft:iron_ingot', R='minecraft:resin_clump')
flat('mountain_pattern_rows', 'Mountain Pattern Rows', icon('mountain_pattern_rows'))
shaped('mountain_pattern_rows', 'mountain_pattern_rows', ['NLN', 'LNL', 'NLN'], count=2, category='misc', N='#c:nuggets/steel', L='minecraft:leather')
save(DATA / 'jaymoskingdoms/tags/item/ashigaru_repairs.json', dict(replace=False, values=['minecraft:iron_ingot', NS + 'lacquered_iron_plate']))
save(DATA / 'jaymoskingdoms/tags/item/mountain_pattern_repairs.json', dict(replace=False, values=['#c:ingots/steel', NS + 'mountain_pattern_rows']))

# ===== the arms ========================================================================================================
PLANKS, STONE, STICK, LEATHER, STRING = '#minecraft:planks', '#minecraft:stone_tool_materials', 'minecraft:stick', 'minecraft:leather', 'minecraft:string'
# his name, the name, the hand's place on the haft (pixels from the butt), and the wood and stone ones' grid
ARMS = {
    'katana': ('katana', 'Katana', 3, ['  M', ' B ', 'S  ']), 'tachi': ('tachi', 'Tachi', 3, [' M', 'K ']),
    'odachi': ('odachi', 'Odachi', 5, ['  M', ' BM', 'S  ']), 'wakizashi': ('wakizashi', 'Wakizashi', 3, [' B', 'S ']),
    'ninjato': ('ninjato', 'Ninjato', 3, ['  B', ' M ', 'S  ']), 'naginata': ('naginata', 'Naginata', 12, ['  M', ' SM', 'S  ']),
    'yari': ('yari', 'Yari', 12, [' MM', ' SM', 'S  ']), 'jian': ('jian', 'Jian', 3, [' M', ' M', 'TS']),
    'dao': ('dao', 'Dao', 3, ['  M', ' M ', 'SM ']), 'dadao': ('dadao', 'Dadao', 5, ['  D', ' S ', 'L  ']),
    'sai': ('sai', 'Sai', 3, ['MMM', ' M ', ' S ']), 'scimitar': ('scimitar', 'Scimitar', 3, ['  M', ' MM', 'SM ']),
    'arming_sword': ('arming_sword', 'Arming Sword', 3, ['M ', 'M ', 'SL']), 'bardicheaxe': ('bardiche', 'Bardiche', 14, ['MM', 'MS', 'MS']),
    'scythe': ('scythe', 'Scythe', 14, [' MM', 'MS ', 'S  ']),
}


def in_hand(skin, grip):
    """Where his arm sits in the hand. A vanilla sword is 16 pixels with the fist about 3 up its haft; his run to 48. Each
    pixel keeps the size the Java Epic Knights draws its own at, and the haft's {grip} lands in the vanilla fist."""
    n = skin.width
    box = skin.getchannel('A').getbbox()
    butt = max(box[0], n - box[3])  # the clear border under the pommel
    c = (butt + grip + 0.5) / n * 16 - 8
    out = {}
    for view, at, turn, vanilla, k in (('thirdperson', (0, 4, 0.5), 55, 0.85, 0.9375), ('firstperson', (1.13, 3.2, 1.13), 25, 0.68, 0.75)):
        s = round(k * n / 16, 4)
        assert s <= 4
        way = [math.sqrt(2) * f(math.radians(turn + 45)) for f in (math.sin, math.cos)]
        slide = vanilla * -5 - s * c
        move = [at[0], round(at[1] + way[0] * slide, 3), round(at[2] + way[1] * slide, 3)]
        for hand, sign in (('right', 1), ('left', -1)):
            out[f'{view}_{hand}hand'] = dict(rotation=[0, -90 * sign, turn * sign], translation=move, scale=[s, s, k])
    out['ground'] = dict(rotation=[0, 0, 0], translation=[0, 3, 0], scale=[round(0.4 * n / 16, 4)] * 2 + [0.5])
    return out


def arm(source, name, label, grip):
    skin = icon(source)
    flat(name, label, skin, parent='minecraft:item/handheld', display=in_hand(skin, grip))


TIER_NAMES = dict(wooden='Wooden', stone='Stone', iron='Iron', golden='Golden', steel='Steel', diamond='Diamond', netherite='Netherite')
KIN = {  # the tags each goes in, beside our own arms of its kind
    'katana': ('blade',), 'tachi': ('blade', 'two'), 'odachi': ('blade', 'two'), 'wakizashi': ('blade', 'light'), 'ninjato': ('blade', 'light'),
    'naginata': ('blade', 'two', 'staff', 'pole', 'hook'), 'yari': ('blade', 'two', 'spear'), 'jian': ('blade',), 'dao': ('blade',),
    'dadao': ('blade', 'two'), 'sai': ('blade', 'light'), 'scimitar': ('blade',), 'arming_sword': ('blade',), 'bardiche': ('axe', 'two', 'war'),
    'scythe': ('blade', 'two', 'scythe', 'hook'),
}
TAG = {
    'blade': ['minecraft/tags/item/swords'], 'axe': ['minecraft/tags/item/axes'], 'two': ['jaymoskingdoms/tags/item/two_handed'],
    'light': ['jaymoskingdoms/tags/item/light_blades'], 'staff': ['jaymoskingdoms/tags/item/form_staves'], 'pole': ['jaymoskingdoms/tags/item/polearms'],
    'hook': ['jaymoskingdoms/tags/item/hooked'], 'spear': ['jaymoskingdoms/tags/item/form_spears'],
    'scythe': ['jaymoskingdoms/tags/item/form_scythes', 'jaymospowers/tags/item/enchantable/scythe'], 'war': ['jaymospowers/tags/item/war_tools'],
}
NETHERITE = dict(addition='#minecraft:netherite_tool_materials', template='minecraft:netherite_upgrade_smithing_template')
MATERIAL = dict(wooden=PLANKS, stone=STONE, iron='minecraft:iron_ingot', golden='minecraft:gold_ingot', steel='jaymospowers:folded_steel_ingot')
for tier, his in TIERS.items():
    T = TIER_NAMES[tier]
    if his + '_katana_blade' in ITEMS:  # he made no netherite blade: a finished katana is what takes the netherite
        flat(tier + '_katana_blade', T + ' Katana Blade', icon(his + '_katana_blade'))
    for source, (name, label, grip, grid) in ARMS.items():
        full = f'{tier}_{name}'
        arm(f'{his}_{source}', full, f'{T} {label}', grip)
        for kin in KIN[name]:
            for t in TAG[kin]:
                tags[t].append(NS + full)
        if tier in ('wooden', 'stone'):
            tags['jaymospowers/tags/item/unmendable'].append(NS + full)
            every = dict(M=MATERIAL[tier], B=f'{NS}{tier}_katana_blade', K=f'{NS}{tier}_katana', D=f'{NS}{tier}_dao', S=STICK, L=LEATHER, T=STRING)
            shaped(full, full, grid, **{k: v for k, v in every.items() if k in ''.join(grid)})
        elif tier == 'netherite':
            smithing(full + '_smithing', f'{NS}steel_{name}', result=full, **NETHERITE)
    # a blade is hilted with a stick and one more bar, as his are
    if tier in ('iron', 'golden', 'steel'):
        smithing(f'{tier}_katana_from_blade', f'{NS}{tier}_katana_blade', MATERIAL[tier], f'{tier}_katana', STICK)
    elif tier in ('wooden', 'stone'):
        shaped(f'{tier}_katana_blade', f'{tier}_katana_blade', ['  M', ' M ', 'M  '], M=MATERIAL[tier])
arm('iron_noble_arming_sword', 'noble_arming_sword', 'Noble Arming Sword', 3)
tags['minecraft/tags/item/swords'].append(NS + 'noble_arming_sword')
smithing('noble_arming_sword', NS + 'iron_arming_sword', 'minecraft:gold_ingot', 'noble_arming_sword')
for source, name, label in (('bo_staff', 'bo_staff', 'Bo Staff'), ('iron_bo_staff', 'iron_bo_staff', 'Iron Bo Staff')):
    arm(source, name, label, 18)
    for t in ('jaymoskingdoms/tags/item/form_staves', 'jaymoskingdoms/tags/item/two_handed', 'jaymospowers/tags/item/crushing'):
        tags[t].append(NS + name)
tags['jaymospowers/tags/item/unmendable'].append(NS + 'bo_staff')
shaped('bo_staff', 'bo_staff', ['  S', ' L ', 'S  '], S=STICK, L=LEATHER)


def bow(source, name, label):
    views = LOOKS[source]['textures']
    pulls = [('', views['standby'])] + [(f'_pulling_{i}', views[f'pull{i}']) for i in range(3)]
    model = NS + 'item/epic_knights/' + name
    for end, path in pulls:
        skin = image(path)
        s, f = round(0.9 * skin.width / 16, 4), round(0.68 * skin.width / 16, 4)
        third, first = dict(translation=[-1, -2, 2.5], scale=[s, s, 0.9]), dict(translation=[1.13, 3.2, 1.13], scale=[f, f, 0.68])
        save(ASSETS / f'textures/item/epic_knights/{name}{end}.png', skin)
        save(ASSETS / f'models/item/epic_knights/{name}{end}.json', dict(parent='minecraft:item/generated', textures=dict(layer0=model + end), display=dict(
            thirdperson_righthand=dict(rotation=[-80, 260, -40], **third), thirdperson_lefthand=dict(rotation=[-80, -280, 40], **third),
            firstperson_righthand=dict(rotation=[0, -90, 25], **first), firstperson_lefthand=dict(rotation=[0, 90, -25], **first))))
    m = lambda end: dict(type='minecraft:model', model=model + end)
    save(ASSETS / f'items/{name}.json', dict(model=dict(type='minecraft:condition', property='minecraft:using_item', on_false=m(''),
        on_true=dict(type='minecraft:range_dispatch', property='minecraft:use_duration', scale=0.05, fallback=m('_pulling_0'),
            entries=[dict(threshold=0.65, model=m('_pulling_1')), dict(threshold=0.9, model=m('_pulling_2'))]))))
    lang['item.jaymoskingdoms.' + name] = label
    tags['minecraft/tags/item/enchantable/bow'].append(NS + name)
    tags['jaymoskingdoms/tags/item/class/ranger'].append(NS + name)


bow('yumi_bow', 'yumi', 'Yumi')
bow('saracen_bow', 'saracen_bow', 'Saracen Bow')
shaped('yumi', 'yumi', [' BT', 'L T', ' BT'], B='minecraft:bamboo', L=LEATHER, T=STRING)
shaped('saracen_bow', 'saracen_bow', ['BST', 'L T', 'BST'], B='minecraft:bone', S=STICK, L=LEATHER, T=STRING)

# ===== the lists =======================================================================================================
for path, values in tags.items():
    target = DATA / (path + '.json')
    if not target.exists():
        save(target, dict(replace=False, values=values))
        continue
    text = target.read_text(encoding='utf8')
    have = {v if isinstance(v, str) else v['id'] for v in json.loads(text)['values']}
    fresh = [v for v in values if v not in have]
    if fresh:
        # into the list as it stands, in its own indent, so nobody else's lines move
        end = text.rindex(']')
        tab = '\t' if '\n\t' in text else '  '
        body = text[:end].rstrip()
        comma = '' if body.endswith('[') else ','
        text = body + comma + '\n' + tab * 2 + (',\n' + tab * 2).join(map(json.dumps, fresh)) + '\n' + tab + text[end:]
        target.write_text(text, encoding='utf8', newline='\n')

lang['item.jaymoskingdoms.blossom_wear.coat'] = 'Wear in the boots slot over your armour.'
lang['tailor.jaymoskingdoms.wear_set.eastern'] = "Eastern and travellers' clothes"
lang['tailor.jaymoskingdoms.wear_set.jinbaori'] = 'Jinbaori'
lang['tailor.jaymoskingdoms.wear_set.cloak'] = 'Cloaks'
lang['tailor.jaymoskingdoms.wear_set.surcoat_black_dragon'] = 'Black dragon surcoats'
lang['tailor.jaymoskingdoms.wear_set.surcoat_black_eagle'] = 'Two-headed eagle surcoats'
lang['tailor.jaymoskingdoms.wear_set.surcoat_cross'] = 'Cross surcoats'
save(ASSETS / 'lang/parts/eastern_armour.json', lang)
save(ROOT / 'eastern_armour.json', catalogue)
names = [v for k, v in lang.items() if k.startswith('item.') and 'blossom_wear' not in k]
assert len(set(names)) == len(names), [n for n, c in Counter(names).items() if c > 1]
print(eastern, 'eastern pieces,', medieval, 'medieval,', len(names) - len(catalogue), 'arms and makings,', len(MESHES), 'shapes', Counter(p['kind'] for p in catalogue.values()))

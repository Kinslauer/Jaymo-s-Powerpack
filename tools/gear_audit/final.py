import json,re,sys,collections
S=sys.argv[1]
keep=json.load(open(S+'/keep.json')); ex=json.load(open(S+'/extra.json'))
MODNAME={"alexs-caves-continued":"Alex's Caves","alexs-mobs":"Alex's Mobs","archers":"Archers (RPG Series)","rogues-and-warriors":"Rogues & Warriors (RPG Series)","wizards":"Wizards (RPG Series)","balkons-weaponmod-legacy":"Balkon's WeaponMod","critter-armory":"Critter Armory","direbats":"Direbats","earth-and-water":"Earth and Water","enderscape":"Enderscape","eternal-nether":"Eternal Nether","fantasy_armor":"Fantasy Armor","friends-and-foes":"Friends & Foes","knight-armor-and-weapons":"Knight Armor and Weapons","ks-shields":"KS Shields","mutant-monsters":"Mutant Monsters","re-animal":"Re:Animal","stellarity":"Stellarity","tacz-refabricated-unofficial-port":"TaCZ","the-graveyard-fabric":"The Graveyard","inferno":"Inferno"}
EXCL=re.compile(r'^jaymos(powers|kingdoms):((alewife|armorer|butcher|farmer|fisherman|fishers|fletcher|librarian|riders|shepherd|villager|sky|jester)_(hat|cap)|.*crown$|circlet|tiara|gem_circlet|boots_of_long_strides|cloak_of_the_depths|couriers_boots|digging_claws|feral_claws|fire_gauntlet|hare_boots|iron_knuckles|owl_mask|rooted_boots|soothsayer_hood|waterstrider_boots|night_cloak|torn_(cloak|hood|surcoat)|linen_robe|rabbit_hide_robe|leaf_cloak|glide_harness|tide_blade|toxic_dart|venomous_dart|tinker_fishing_rod|tinker_mattock|tinker_vein_hammer|tinker_pickadze|headed_arrow)$')
EXCL2={'alexsmobs:fedora','alexsmobs:novelty_hat','alexsmobs:sombrero','alexsmobs:pigshoes','alexsmobs:ancient_dart','enderscape:celestial_cap','stellarity:reinforced_horse_armor','tacz:modern_kinetic_gun','graveyard:lower_bone_staff','graveyard:middle_bone_staff','graveyard:upper_bone_staff','jaymoskingdoms:engineers_hammer_x'}
M={}
def m(ids,txt):
    for i in ids.split(): M[i]=txt
P='jaymospowers:'; K='jaymoskingdoms:'
m(' '.join(P+'diamond_'+w for w in 'broadsword claymore cleaver dagger flanged_mace glaive hatchet lance longsword machete ninjato rapier round_shield saber skewer war_axe war_scythe'.split()),'NONE: no recipe; any found is swapped for the iron one (kept so old worlds load)')
m(' '.join(P+'wooden_'+w for w in 'broadsword claymore cleaver dagger flanged_mace glaive hatchet lance longsword machete ninjato rapier saber skewer war_axe war_scythe'.split()),'NONE: no recipe ("no craftable wooden weapons"); nothing hands them out')
m(P+'golden_ninjato '+P+'stone_ninjato','NONE: the ninjato is folded steel only; these tiers are never made')
m(P+'wooden_cudgel','NONE: no recipe or loot found')
m(' '.join(P+'tinker_'+w for w in 'broad_axe cleaver crossbow dagger hand_axe javelin kama knife longbow minotaur_axe scythe shuriken sledge_hammer sword throwing_axe war_pick arrow'.split()),'Tool Station: Tinkers parts in any material (stone up to steel); modifiers add to it')
m(' '.join(P+'tinker_'+w for w in 'helmet chestplate leggings boots'.split()),'Tool Station: plating and maille parts in any material')
m(' '.join(P+'bog_iron_'+w for w in 'helmet chestplate leggings boots'.split()),'Hammered from bog iron at the Smithing Anvil (5/8/7/4 ingots)')
m(' '.join(P+'neptune_'+w for w in 'helmet chestplate leggings boots'.split()),'Loot: the Aether sentry ruins boss chest')
m(' '.join(P+'ichorcloth_'+w for w in 'hood robe leggings boots'.split()),'Alchemy infusion over a leather piece (ichor, wool, alchemical salt)')
m(P+'echo_bow','Pocket Arsenal only: pulled out now and then')
m(P+'echo_cleaver '+P+'soul_saber '+P+'grand_shield '+P+'rimeclaw','Relic: turns up in its own place (Rift Hoard relic); the Rimeclaw from the snow giant')
m(P+'titanforged_greatsword','Z-Fighter weapon (Z-Fighter power only)')
m(P+'soras_dagger_gold '+P+'soras_dagger_diamond '+P+'soras_dagger_tempest','Sora\'s Dagger stages: smithing over the stage before (gold block; then a breeze rod and diamonds; then Tempest)')
m(P+'twinblade','Found: one in the Stormborn Tomb (smiths tell you of it)')
m(P+'flintlock','Pocket Arsenal / Chrono only (summoned flintlock)')
m(P+'steel_forge_hammer','Tool Station: steel forge hammer head + tough handle + binding')
m(P+'throwing_card','unknown: no recipe or loot found')
m(P+'rig_helm','Built at the Rig Forge from wreck salvage')
m(P+'iron_arrow '+P+'steel_arrow '+P+'lingering_arrow','Fletching Station: nugget (or lingering potion) with stick and feather')
m(P+'skyroot_shortsword','unknown: no recipe or loot found')
m(P+'fang_blades','Forged part for the Fang Gauntlets')
m(P+'knight_long_sword '+P+'knight_spiked_mace '+P+'knight_throwing_axe '+P+'knight_war_sickle','unknown: our own copies of the Knight weapons; no recipe or loot found')
m(K+'bellows_cannon '+K+'climbing_claws '+K+'parry_gauntlet '+K+'potion_sling','Found in a mimic\'s hoard (sentry crates that come alive)')
m(K+'bone_staff '+K+'totem_staff','Carried by necromancers and shamans; never dropped')
m(K+'wand_of_embers '+K+'wand_of_frost '+K+'wand_of_mending '+K+'staff_of_gales '+K+'staff_of_warding','Found in old chests and court wizards\' vaults; never made')
m(K+'ghostly_crossbow','Dropped now and then by wraiths')
m(K+'fire_cannon','Carried by the Flame Avatars\' tinkerers in the Nether')
m(K+'musketoon','Carried by caravan guards')
m(K+'engineers_hammer','Goblin engineers\' hammer (stolen Frostborn work)')
m(K+'heavenly_helmet '+K+'heavenly_chestplate '+K+'heavenly_leggings '+K+'heavenly_boots','Z-Fighter: the Other World and dragon wishes')
m(K+'reverent_helmet '+K+'reverent_chestplate '+K+'reverent_leggings '+K+'reverent_boots','Dropped by the Visage of War (the guardian tree boss)')
m(K+'soul_scythe','Reaper\'s soul scythe (Reaper power only)')
m(K+'zenith_axe','Crowned Sun arts (Dawnborn, Clerics, Paladins)')
m(K+'steel_blade','Steel realms\' smiths (the richest and warmonger kingdoms)')
for p in 'helmet chestplate leggings boots'.split():
    M[K+'hedge_'+p]='Sold by tailors'; M[K+'hedge_elite_'+p]='Sold by a kingdom\'s tailors (wine-red); worn by court wizards'
    for c in ('sanguine','sanguine_blue','sanguine_purple'): M[K+c+'_'+p]='Sold by tailors, in the colour they stock'
    M[K+'scoundrel_'+p]='Sold by a speakeasy\'s fence; worn by smugglers'
    M[K+'primalist_'+p]='Dropped now and then by human raiders of dry-country camps'
    M[K+'despot_'+p]='An orc warchief\'s; his breastplate is his killer\'s trophy (only greenskins can wear it)'
    M[K+'primal_'+p]='Worn by the Nether war forts\' warlords (Primal Visage)'
    M[K+'kintsugi_'+p]='unknown: no recipe or loot found'
M[K+'foxshade_chestplate']='Dropped by a bandit leader; sold by the hunting lodge\'s fletcher'
M[K+'settler_hat_helmet']='Sold by village armourers (the hat alone)'
for i in 'bronze_armor etched_cuirass faith_cuirass fur_lined_cuirass gilt_banded_cuirass gilt_banded_spaulders great_helm grotesque_visor hide_armor oath_sleeves quilted_cotton_armor spiked_spaulders veiled_helm burgonet lobster_tail'.split():
    M[K+i]='Guard issue only (GuardKit); no player route found'
m('rogues:diamond_dagger rogues:diamond_double_axe rogues:diamond_glaive rogues:diamond_sickle','Arms merchant trade, but swapped for the iron one (no diamond gear)')
for n in 'aeternium_dagger aeternium_double_axe aeternium_glaive aeternium_sickle aether_dagger aether_double_axe aether_glaive aether_sickle ruby_dagger ruby_double_axe ruby_glaive ruby_sickle'.split(): M['rogues:'+n]='NONE: its recipe needs a mod that isn\'t in the pack'
for n in 'aeternium_spear aether_heavy_crossbow aether_longbow aether_rapid_crossbow aether_spear crystal_longbow crystal_shortbow ruby_heavy_crossbow ruby_rapid_crossbow ruby_spear'.split(): M['archers:'+n]='NONE: its recipe needs a mod that isn\'t in the pack'
M['archers:diamond_spear']='NONE: recipe taken out; diamond gear off'
for n in 'aether_wizard_staff staff_crystal_arcane staff_ruby_fire staff_smaragdant_frost'.split(): M['wizards:'+n]='NONE: its recipe needs a mod that isn\'t in the pack'
for w in 'battleaxe boomerang flail halberd knife spear warhammer musketbayonet'.split():
    M[f'weaponmod:{w}.diamond']='NONE: recipe taken out; any found is swapped for iron'
    M[f'weaponmod:{w}.wood']='NONE: recipe taken out ("no craftable wooden weapons")'
for t in 'copper gold stone wood diamond'.split(): M[f'weaponmod:katana.{t}']='NONE: the katana is folded steel only (iron tier)'
M['weaponmod:musketbayonet']='Grid: a musket and a knife'
for p in 'helmet chestplate leggings boots'.split(): M['knightarmorweapons:knight_'+p]='NONE: retired from the pack (Andy); hidden, any left become iron'
for i in 'crucible_knight malenia old_knight ornstein silver_knight'.split():
    for p in 'helmet chestplate leggings boots'.split(): M[f'fantasy_armor:{i}_{p}']='NONE: recipe switched off (named after another game\'s character)'
M['fantasy_armor:grave_sentinel_helmet']='NONE: recipe switched off (Andy: remove the helmet)'
for n in 'copper golden diamond netherite'.split():
    M['kspack:'+n+'_shield']={'copper':'Grid: planks and copper ingot','golden':'Grid: planks and gold ingot','diamond':'Grid: planks and a diamond','netherite':'Smithing table over the diamond shield'}[n]
M['alexscaves:gingerbread_helmet']=M['alexscaves:gingerbread_chestplate']=M['alexscaves:gingerbread_leggings']=M['alexscaves:gingerbread_boots']='unknown: no recipe or loot found in its data'
M['eternalnether:cutlass']='unknown: no recipe or loot found in its data'
for n in 'chorus_dagger clockwork_crossbow copper_elektra_shield prismatic_shield starstruck_shield'.split(): M['stellarity:'+n]='Stellarity End loot (its own item tables)'
KIND_ARM=re.compile(r'(helmet|chestplate|leggings|boots|helm|cuirass|hauberk|haubergeon|greaves|gauntlets|sabatons|coif|armou?r|mail|brigandine|robe|hood|cap$|vambraces|pauldrons|spaulders|cuisses|chausses|mitons|tassets|_head$|_chest$|_legs$|_feet$|tunic|pants|mask|bascinet|sallet|barbute|armet|kettle|morion|burgonet|spangenhelm|visor|gorget|bevor|faulds|schynbald|lamellar|kastenbrust|breastplate|skirt|standard_of|jazerant|scale_|sleeves|barding|shoes|kimono|elytra|headgear|jack$|coat$|garb|harness|turban|veiled|skullcap)')
SHIELD=re.compile(r'shield')
def short(lt,n):
    return ', '.join(sorted(set(re.sub(r'^[a-z_]+:','',x).replace('chests/','').replace('entities/','mob: ') for x in lt))[:n])
out=[]
for i,v in keep.items():
    if EXCL.match(i) or i in EXCL2: continue
    mod=MODNAME.get(v['mod'],v['mod'])
    routes=list(v['routes'])
    lt=ex['loot'].get(i,[]); tr=ex['trade'].get(i,[]); inf=ex['infuse'].get(i,[])
    if i in M: routes=[M[i]]+routes
    if not routes:
        if inf: routes.append('Alchemy infusion')
        if lt: routes.append('Loot: '+short(lt,4))
        if tr: routes.append('Trade')
    elif lt and not any(r.startswith('Loot') for r in routes) and not i.startswith('stellarity'):
        routes.append('Also loot: '+short(lt,3))
    if not routes: routes=['unknown: no recipe, loot or trade found']
    n=i.split(':')[1]
    kind='Shield' if SHIELD.search(n) else ('Armour' if KIND_ARM.search(n) or any('armor' in t for t in v['tags']) else 'Weapon')
    if re.search(r'(cat|chicken|cow|pig|sheep|wolf)_armor$',n): kind='Animal armour'
    flags=[]
    txt=' '.join(routes).lower()
    if routes[0].startswith('NONE'): flags.append('none')
    elif txt.startswith('unknown') : flags.append('unknown')
    grid=[r for r in routes if r.startswith('grid')]
    if grid and re.search(r'(iron_ingot|gold_ingot|copper_ingot|ingots/|netherite_scrap|iron_chain|steel|silver)',' '.join(grid)) and kind in('Armour','Weapon','Shield'): flags.append('grid-metal')
    if re.search(r'\bdiamond\b',' '.join(r for r in routes if not r.startswith('NONE'))) and 'swapped' not in txt: flags.append('diamond')
    sm=[r for r in routes if r.startswith('smithing table')]
    if sm and any(re.search(r'(^|, )diamond_|\.diamond',r) for r in sm): flags.append('dead-smith')
    out.append({'id':i,'name':v['name'],'mod':mod,'kind':kind,'how':routes,'flags':flags})
out.sort(key=lambda x:(x['mod'],x['kind'],x['name']))
json.dump(out,open(S+'/gear.json','w'),separators=(',',':'))
c=collections.Counter(x['mod'] for x in out); print(len(out)); print(c.most_common())
print(collections.Counter(f for x in out for f in x['flags']))

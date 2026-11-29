import json,glob,re,os,collections,sys
S=sys.argv[1]
cand=json.load(open(S+'/cand.json'))
OURS=['src/main/resources','kingdoms/src/main/resources','kitchen/src/main/resources']
PACK_NS={'jaymospowers','jaymoskingdoms','jaymoskitchen','minecraft','c','fabric'}
# namespaces present in pack: from all jars + ours
present=set(PACK_NS)
for d in glob.glob(S+'/x/*/assets/*')+glob.glob(S+'/x/*/data/*'): present.add(os.path.basename(d))
present|={'weaponmod','rogues','archers','wizards','spell_engine','spell_power','bagofholding','tacz','naturalist','alexsmobs','alexscaves','mca','pantryforblockheads','cookingforblockheads','travelertoolbelt','horseman','illuminated','mutantmonsters','fantasy_armor','knightarmorweapons','armoredfoes','enderscape','stellarity','graveyard','friendsandfoes','eternal_nether','earthandwater','direbats','reanimal','oldcannons','ks_shields','critter_armory','incendium','inferno'}
ABSENT_HINT={'betterend','aether','deep_aether','aether_ii','bettercombat_x','betternether','mythicmetals','galosphere','eldritch_end'}
def disabled(d):
    s=json.dumps(d.get('fabric:load_conditions',[]))+json.dumps(d.get('neoforge:conditions',[]))
    if 'fabric:false' in s: return 'switched off by us'
    for m in re.findall(r'"values":\s*\[([^\]]*)\]',s):
        for mod in re.findall(r'"([a-z0-9_]+)"',m):
            if 'all_mods_loaded' in s and mod in ABSENT_HINT: return 'needs '+mod+' (not in pack)'
    return None
recipes={}  # id -> (data, file, ours)
for r in sorted(glob.glob(S+'/x/*')):
    for f in glob.glob(r+'/data/*/recipe/**/*.json',recursive=True):
        rid=f.split('/data/')[1].split('/')[0]+':'+f.split('/recipe/')[1][:-5]
        try: recipes[rid]=(json.load(open(f)),f,False)
        except: pass
for r in OURS:
    for f in glob.glob(r+'/data/*/recipe/**/*.json',recursive=True):
        rid=f.split('/data/')[1].split('/')[0]+':'+f.split('/recipe/')[1][:-5]
        try: recipes[rid]=(json.load(open(f)),f,True)
        except: pass
# Uncraftable
U=set()
U|={"weaponmod:knife.diamond","weaponmod:knife.diamond.a","weaponmod:spear.diamond","weaponmod:spear.diamond.a","weaponmod:halberd.diamond","weaponmod:battleaxe.diamond","weaponmod:warhammer.diamond","weaponmod:katana.diamond","weaponmod:flail.diamond","weaponmod:boomerang.diamond","weaponmod:musketbayonet.diamond"}
for w in "knife spear halberd battleaxe warhammer katana flail boomerang".split():
    for m in "stone iron gold copper".split(): U|={f"weaponmod:{w}.{m}",f"weaponmod:{w}.{m}.a"}
for w in "knife spear halberd battleaxe warhammer katana flail boomerang musketbayonet".split(): U|={f"weaponmod:{w}.wood",f"weaponmod:{w}.wood.a"}
for w in "dagger sickle double_axe glaive".split():
    for m in "iron golden diamond".split(): U.add(f"rogues:{m}_{w}")
U.add("rogues:stone_double_axe")
for m in "iron golden diamond".split(): U.add(f"archers:{m}_spear")
PREF=("tacz:gun/","tacz:ammo/","tacz:attachments/","tacz:misc/")
tb=open('src/main/java/com/jaymospowers/tinkering/ToolBuilds.java').read()
MADE=set(re.findall(r'build\("([a-z_]+:[a-z_0-9]+)"',tb))|set(re.findall(r'new Build\("([a-z_]+:[a-z_0-9]+)"',tb))
def result(d):
    r=d.get('result')
    if isinstance(r,dict):
        x=r.get("id") or r.get("item")
        return x if isinstance(x,str) else None
    if isinstance(r,str): return r
def ings(d):
    out=[]
    def walk(o,k=None):
        if isinstance(o,str):
            if re.match(r'^#?[a-z0-9_]+:[a-z0-9_/.\-]+$',o) and k not in('type','condition','registry'): out.append(o)
        elif isinstance(o,dict):
            for kk,v in o.items():
                if kk not in('result','type','fabric:load_conditions','neoforge:conditions','conditions'): walk(v,kk)
        elif isinstance(o,list):
            for v in o: walk(v,k)
    walk(d); return out
by_result=collections.defaultdict(list)
for rid,(d,f,ours) in recipes.items():
    res=result(d)
    if not res: continue
    t=d.get('type','?').split(':')[-1]
    off=disabled(d)
    if not off and (rid in U or rid.startswith(PREF)): off='taken out (forged or loot-only)'
    if not off and res in MADE and t.startswith('crafting'): off='grid recipe dropped (made at the Tool Station)'
    by_result[res].append({'id':rid,'type':t,'ings':sorted(set(i.split(':')[-1] for i in ings(d))),'off':off})
# WeaponParts
wp=open('src/main/java/com/jaymospowers/tinkering/WeaponParts.java').read()
wp_items={}
MET={'PREFIX':[('stone','stone'),('iron','iron'),('golden','gold'),('copper','copper')],'SUFFIX':[('stone','stone'),('iron','iron'),('gold','gold'),('copper','copper')]}
FOUND={'gutting_hook_blade','warchief_cleaver_blade','ogre_kings_maul_head','hearthguard_head','anvil_fathers_hammer_head','tidecaller_head','huntsmans_spear_tip','gravelight_blade','sunbrand_blade','ashfang_blade','plain_word_blade','gravesworn_blade','grudge_head','hornscythe_blade'}
OLD={"sickle_sword_blade","legion_sword_blade","tall_shield_face","leaf_spear_head","old_round_shield_face","broad_sabre_blade","bearded_axe_head"}
consts=dict(re.findall(r'([A-Z_]+) = "([a-z_]+)"',wp))
def add(part,ns,base,scheme,ingots):
    if scheme in MET:
        for pre,m in MET[scheme]:
            i=f"{ns}:{pre}_{base}" if scheme=='PREFIX' else f"{ns}:{base}.{pre}"
            wp_items[i]=('stone head at the Part Builder' if m=='stone' else f'{m} head cast or hammered')+f', put together at the Tool Station ({ingots})'
    else:
        i={'FOLDED':f"{ns}:{base}.iron",'FOLDED_PREFIX':f"{ns}:iron_{base}"}.get(scheme,f"{ns}:{base}")
        p=consts.get(part,part)
        how={'SINGLE':'iron head','SINGLE_COPPER':'copper head','SINGLE_STEEL':'steel head','FOLDED':'folded steel blade hammered','FOLDED_PREFIX':'folded steel blade hammered'}[scheme]
        if p in FOUND: how='head taken from its owner (king, patron champion or Bane)'
        if p in OLD: how='head forged only from a pattern drawn off a ruin find'
        if p=='soras_dagger_blade': how='blade found (a village child has it), then cast'
        wp_items[i]=how+f', put together at the Tool Station ({ingots})'
for m in re.finditer(r'armory\("([a-z_]+)", "([a-z_]+)", (\d+)',wp): add(m.group(1),'jaymospowers',m.group(2),'PREFIX',m.group(3)+' ingots')
for m in re.finditer(r'balkon\("([a-z_]+)", "([a-z_]+)", (\d+)',wp): add(m.group(1),'weaponmod',m.group(2),'SUFFIX',m.group(3)+' ingots')
for m in re.finditer(r'new Kind\(([A-Za-z_"]+), "([a-z_]+):([a-z_]+)", Scheme\.([A-Z_]+), ([^,]+),',wp):
    part=m.group(1).strip('"'); add(part,m.group(2),m.group(3),m.group(4),m.group(5).replace('* INGOT','ingots').replace('INGOT','1 ingot').replace('Molten.NUGGET','nuggets').strip())
# forging
hf=open('src/main/java/com/jaymospowers/tinkering/smithing/HeraldryForging.java').read()
plate=re.search(r'PLATE = \{(.*?)\};',hf,re.S).group(1); mail=re.search(r'MAIL = \{(.*?)\};',hf,re.S).group(1)
forge={}
for n in re.findall(r'"([a-z_]+)"',plate): forge['jaymoskingdoms:'+n]='hammered from steel at the Smithing Anvil (bright, blackened, or gilded for nobles)'
for n in re.findall(r'"([a-z_]+)"',mail): forge['jaymoskingdoms:'+n]='hammered from iron at the Smithing Anvil'
for n,_ in re.findall(r'MORE_PLATE\.put\("([a-z_]+)", (\d+)',hf): forge['jaymoskingdoms:'+n]='hammered from steel at the Smithing Anvil'
for n,_ in re.findall(r'MORE_MAIL\.put\("([a-z_]+)", (\d+)',hf): forge['jaymoskingdoms:'+n]='hammered from iron at the Smithing Anvil'
for look,metal in [('templar','iron'),('templar_steel','steel'),('ranger','iron'),('ranger_steel','steel'),('settler','iron'),('hedge_ashen','steel'),('juggernaut','iron')]:
    for p in 'helmet chestplate leggings boots'.split():
        forge[f'jaymoskingdoms:{look}_{p}']=f'hammered from {metal} with its set schematic'+(' (schematic only from taking an old piece apart)' if look=='juggernaut' else ' (sold by its people\'s armourers)')
for n in "knight_long_sword knight_spiked_mace knight_war_sickle knight_throwing_axe".split(): forge['knightarmorweapons:'+n]='hammered from iron at the Smithing Anvil'
out={}
for i,v in cand.items():
    rs=by_result.get(i,[])
    live=[r for r in rs if not r['off']]
    dead=[r for r in rs if r['off']]
    routes=[]
    if i in wp_items: routes.append('Forged: '+wp_items[i])
    if i in forge: routes.append('Forged: '+forge[i])
    if i in MADE: routes.append('Tool Station build')
    for r in live:
        if r['type'] in ('crafting_transmute','crafting_special_armordye','crafting_dye'): continue
        routes.append(f"{r['type'].replace('crafting_','grid ').replace('smithing_transform','smithing table')}: "+', '.join(x for x in r['ings'] if x not in('item','tags_populated','all_mods_loaded','mod_loaded')))
    v2=dict(v); v2['routes']=routes; v2['dead']=[f"{r['type']}: {r['off']}" for r in dead]
    out[i]=v2
json.dump(out,open(S+'/routes.json','w'),indent=0)
no=[i for i,v in out.items() if not v['routes']]
print(len(out),'no route:',len(no))

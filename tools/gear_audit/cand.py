import json,glob,re,os,collections,sys
S=sys.argv[1]
OURS={'jaymospowers':'src/main/resources','jaymoskingdoms':'kingdoms/src/main/resources','jaymoskitchen':'kitchen/src/main/resources'}
srcs=list(OURS.values())+sorted(glob.glob(S+'/x/*'))
names={}; items=collections.defaultdict(set); modof={}
def mod_of(path):
    for k,v in OURS.items():
        if path.startswith(v): return {'jaymospowers':"Jaymo's Powers",'jaymoskingdoms':"Jaymo's Kingdoms",'jaymoskitchen':"Jaymo's Kitchen"}[k]
    return path.split('/x/')[1].split('/')[0]
for r in srcs:
    for f in glob.glob(r+'/assets/*/lang/en_us.json')+glob.glob(r+'/assets/*/lang/parts/*.json'):
        ns=f.split('/assets/')[1].split('/')[0]
        try: d=json.load(open(f))
        except: continue
        for k,v in d.items():
            m=re.match(r'^item\.([a-z0-9_]+)\.([a-z0-9_.\-/]+)$',k)
            if m and m.group(1)==ns and not re.search(r'\.(desc|tooltip|lore|info)',k):
                names[ns+':'+m.group(2)]=v; items[ns].add(m.group(2)); modof[ns]=mod_of(r)
    for f in glob.glob(r+'/assets/*/items/*.json'):
        ns=f.split('/assets/')[1].split('/')[0]; n=os.path.basename(f)[:-5]
        items[ns].add(n); modof[ns]=mod_of(r)
# tags
GEAR_TAG=re.compile(r'(minecraft/tags/item/(swords|axes|maces|spears|head_armor|chest_armor|leg_armor|foot_armor|trimmable_armor|arrows|enchantable/(weapon|sharp_weapon|melee_weapon|armor|head_armor|chest_armor|leg_armor|foot_armor|bow|crossbow|trident|mace|sword|lunge|fire_aspect)))|c/tags/item/(tools/(melee_weapon|ranged_weapon|bow|crossbow|shield|spear|trident|mace)|armors|armor|.*weapons?)|tags/item/.*(sword|weapon|armou?r|shield|bow)')
tagged=collections.defaultdict(set)
for r in srcs:
    for f in glob.glob(r+'/data/*/tags/item/**/*.json',recursive=True):
        rel=f.split('/data/')[1]
        if not GEAR_TAG.search('data/'+rel.replace(rel.split('/')[0],rel.split('/')[0],1)) and not GEAR_TAG.search(rel): continue
        try: d=json.load(open(f))
        except: continue
        for v in d.get('values',[]):
            v=v if isinstance(v,str) else v.get('id')
            if v and not v.startswith('#'): tagged[v].add(rel.split('/tags/item/')[0]+':'+rel.split('/tags/item/')[1][:-5])
KW=r'(helmet|chestplate|leggings|boots|helm$|helm_|_helm|cuirass|hauberk|haubergeon|greaves|gauntlets?|sabatons?|coif|armou?r|_plate_|plate_(helmet|boots|leggings|chestplate)|_mail|mail_|brigandine|robe|hood|_cap$|^cap$|vambraces?|pauldrons?|spaulders|cuisses|chausses|mitons|tassets|shield|buckler|sword|blade|_axe$|^axe|battleaxe|war_axe|mace|hammer|spear|lance|pike$|halberd|glaive|dagger|knife|katana|ninjato|scythe|sickle|rapier|sabre|saber|scimitar|claymore|cleaver|flail|morningstar|club|cudgel|bow$|bow_|longbow|shortbow|crossbow|sling|javelin|trident|staff|wand|whip|maul|falchion|tanto|kukri|machete|quarterstaff|naginata|tomahawk|boomerang|chakram|shuriken|kunai|gun|pistol|rifle|musket|blunderbuss|flintlock|arquebus|handgonne|cannon|mortar|harpoon|knuckles|claws?$|stiletto|dirk|gladius|longsword|broadsword|greatsword|warpick|war_pick|bec_de|halberd|twinblade|hatchet|skewer|cestus|bracers|barding|horse_armor|harness|mask$|crown|tiara|circlet|visage|caltrops|throwing|dart$|bolas|zweihander|estoc|sai$|nunchaku|bident|partisan|voulge|bardiche|guisarme|ranseur|scepter|sceptre|rod$|gloves|boots_|_boots|tunic|jerkin|gambeson|coat$|cloak|mantle|surcoat|tabard|_hat$|^hat_|bascinet|sallet|barbute|armet|kettle|morion|burgonet|spangenhelm|turban|veil)'
SKIP=r'(spawn_egg|_head$|_head_|head_blank|_blank$|_part$|ironpart|weapon_part|_cast$|_mold|_prod$|template|blueprint|schematic|plank|axolotl|pickaxe|shovel|_hoe$|_handle|binding|crossguard|_hilt|_ore$|ingot|nugget|_block$|_slab|_stairs|_wall$|_door|trapdoor|sapling|_log$|_wood$|leaves|_bowl$|bowl$|stew|cookie|cake|_pie|soup|potted|banner|_sign$|_button|pressure|fence|_pane|glass|lantern|candle|bed$|carpet|wool$|terracotta|concrete|_tiles?$|bricks?$|pillar|_seeds?$|mushroom|fungus|_cap_|toadstool|glowcap|inkcap|bouncecap|deathcap|frostcap|_stem|petals|flower|pottery|sherd|music_disc|disc_|smithing|_dye$|_shard$|scale$|scales$|_hide$|_feather|_egg$|bucket|_tear|_fang$|_tooth|_bone$|_claw_|fragment|rune$|scroll|book|tome|journal|manual|codex|handbook|spell_|_staff_?$x|stone_sword_x|statue|trophy|banner|skull|mount|frame|_rack|stand$|display|case$|chest$|_box$|_crate|barrel$|spike_rune|table$|bench$|anvil$|furnace|forge$|hearth|grindstone|_kiln|chimney)'
cand={}
for ns,s in items.items():
    for n in s:
        i=ns+':'+n
        if ns=='minecraft': continue
        g=i in tagged
        k=re.search(KW,n) and not re.search(SKIP,n)
        if g or k: cand[i]={'mod':modof.get(ns,ns),'name':names.get(i,n),'tags':sorted(tagged.get(i,[])),'kw':bool(k)}
json.dump(cand,open(S+'/cand.json','w'),indent=0)
c=collections.Counter(v['mod'] for v in cand.values()); print(len(cand)); print(c.most_common())

import glob,json,zipfile,re
feats={};placed={};users={}
for jar in sorted(glob.glob('mods/*.jar'))+sorted(glob.glob('datapacks/*.zip'))+sorted(glob.glob('world/datapacks/*.zip')):
  def walk(z,name):
    for n in z.namelist():
      if n.endswith('.jar') and 'META-INF' in n:
        import io
        try: walk(zipfile.ZipFile(io.BytesIO(z.read(n))),name+'!'+n)
        except Exception: pass
      m=re.search(r'data/([^/]+)/worldgen/(.+)\.json$',n)
      if not m: continue
      t=z.read(n).decode('utf8','replace')
      try: j=json.loads(t)
      except Exception: continue
      s=json.dumps(j)
      kind,_,p=m[2].partition('/'); id=m[1]+':'+p
      if 'disk"' in s and re.search(r'"(minecraft:)?disk"',s): feats[id]=(name,n,s)
      if kind=='placed_feature': placed[id]=(name,s)
      if kind=='biome':
        for q in re.findall(r'"([a-z0-9_]+:[a-z0-9_/.-]+)"',s): users.setdefault(q,set()).add(id)
  try: walk(zipfile.ZipFile(jar),jar)
  except Exception as e: print('bad',jar,e)
print('disc files',len(feats))
for id,(jar,n,s) in feats.items():
  hot=any(w in s for w in ('"minecraft:bedrock"','lime_wool','"bedrock"','minecraft:sulfur"','dripstone_block"','rooted_dirt','smooth_sandstone'))
  if not hot: continue
  print('=',jar,n,s[:900])
  for p,(pj,ps) in placed.items():
    if '"'+id+'"' in ps: print('   placed',p,'biomes',len(users.get(p,())),ps[:500])
  if n.find('placed_feature')>0: print('   biomes',len(users.get(id,())),sorted(users.get(id,()))[:4])

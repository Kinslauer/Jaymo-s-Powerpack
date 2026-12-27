mkdir -p /tmp/ww; cd /tmp/ww; unzip -qo /tmp/server/mods/wwoo-fabric*.jar; find . -maxdepth 4 | grep -v worldgen | head -40; cat fabric.mod.json | head -60
grep -rl bedrock_seal --include=*.json . | head -80 | wc -l
python3 -I - <<'P'
import glob,json
seen={}
for f in glob.glob('resources/*/data/*/worldgen/biome/**/*.json',recursive=True)+glob.glob('data/*/worldgen/biome/**/*.json',recursive=True):
  j=json.load(open(f))
  for i,s in enumerate(j.get('features',[])):
    if isinstance(s,str): s=[s]
    if 'wythers:bedrock_seal' in s: k=(i,s.index('wythers:bedrock_seal'),len(s)); seen.setdefault(k,[]).append((f.split('/')[-1],s[max(0,s.index('wythers:bedrock_seal')-1):s.index('wythers:bedrock_seal')+2]))
for k,v in seen.items(): print('STEP',k,len(v),v[:2])
j=json.load(open(glob.glob('resources/*/data/minecraft/worldgen/biome/plains.json')[0])); print(json.dumps(j['features'])[:3000])
P
grep -rl '"above_bottom"' --include=*.json resources/*/data | head -40
find . -name "*.class" | head; for c in $(find . -name "*.class"); do javap -p -c $c | grep -i "register\|pack\|ldc" | head -40; done

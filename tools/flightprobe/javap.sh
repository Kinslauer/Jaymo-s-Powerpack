cd /tmp
V=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys;print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='26.3'][0])")
C=$(curl -s $V | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])"); curl -s -o client.jar $C
j() { echo "=== $1 $2"; javap -p -c -cp client.jar $1 | awk -v m=" $2(" '/^  [a-z].*\(/{p=index($0,m)>0} p' | sed -E 's/^ +[0-9]+: //; s/ +#[0-9]+(, +[0-9]+)? +\/\/ / /' | grep -E "Method|Field|if|goto|return|ldc|Lambda|\(" | cut -c1-190; }
unzip -Z1 client.jar | grep -iE "levelgen/feature/(Sequence|Overlay|Disk|FillLayer)|placement/(Offset|RandomOffset)"
L=net.minecraft.world.level.levelgen
for c in SequenceFeature FeatureSequence OverlayFeature; do javap -p -c -cp client.jar $L.feature.$c 2>/dev/null | grep -E "Method|Field|if|goto|return|\(" | sed -E 's/#[0-9]+.*\/\/ //' | cut -c1-200 | head -80; done
for c in feature.DiskFeature placement.RandomOffsetPlacement placement.OffsetPlacement; do javap -p -c -cp client.jar $L.$c | grep -E "Method|Field|if|goto|return|const|push|\(" | sed -E 's/#[0-9]+.*\/\/ //' | cut -c1-200 | head -150; done

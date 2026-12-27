cd /tmp
V=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys;print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='26.3'][0])")
C=$(curl -s $V | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])"); curl -s -o client.jar $C
j() { echo "=== $1 $2"; javap -p -c -cp client.jar $1 | awk -v m=" $2(" '/^  [a-z].*\(/{p=index($0,m)>0} p' | sed -E 's/^ +[0-9]+: //; s/ +#[0-9]+(, +[0-9]+)? +\/\/ / /' | grep -E "Method|Field|if|goto|return|ldc|Lambda|\(" | cut -c1-190; }

j net.minecraft.world.level.levelgen.PatrolSpawner tick
j net.minecraft.world.level.levelgen.PhantomSpawner tick
j net.minecraft.world.entity.npc.CatSpawner tick
j net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner spawn
j net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner findSpawnPositionNear
unzip -l client.jar | grep -iE "Spawner.class|VillageSiege" | cut -c30-
for c in $(unzip -l client.jar | grep -oE "net/minecraft/[a-z/]*(CatSpawner|WanderingTraderSpawner|VillageSiege|PatrolSpawner)\.class"); do echo "== $c"; javap -p -c -cp client.jar ${c%.class} | grep -E "^  [a-z].*\(|hasChunk|isLoaded|getBlockState|getHeight"; done
j net.minecraft.world.level.LevelReader hasChunksAt
j net.minecraft.server.level.ServerChunkCache hasChunk

cd /tmp
V=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys;print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='26.3'][0])")
C=$(curl -s $V | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])"); curl -s -o client.jar $C
j() { echo "=== $1 $2"; javap -p -c -cp client.jar $1 | awk -v m=" $2(" '/^  [a-z].*\(/{p=index($0,m)>0} p' | sed -E 's/^ +[0-9]+: //; s/ +#[0-9]+(, +[0-9]+)? +\/\/ / /' | grep -E "Method|Field|if|goto|return|ldc|Lambda|\(" | cut -c1-190; }


j net.minecraft.world.level.levelgen.feature.TreeFeature place
j net.minecraft.world.level.levelgen.feature.TreeFeature updateLeaves
j net.minecraft.world.level.chunk.LevelChunk postProcessGeneration
j net.minecraft.world.level.chunk.ProtoChunk markPosForPostProcessing
j net.minecraft.server.level.WorldGenRegion setBlock
j net.minecraft.world.level.block.LeavesBlock updateShape
j net.minecraft.world.level.block.LeavesBlock tick
j net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator doFill
cd /tmp; mkdir -p all; cd all; unzip -qo ../client.jar "net/minecraft/*"; grep -rl markPosForPostProcessing . | head -20; grep -rl hasPostProcess . | head

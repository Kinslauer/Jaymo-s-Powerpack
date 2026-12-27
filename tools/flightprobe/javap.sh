cd /tmp
V=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys;print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='26.3'][0])")
C=$(curl -s $V | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])"); curl -s -o client.jar $C
curl -sL -o dh.jar https://api.modrinth.com/maven/maven/modrinth/distanthorizons/TGgEbP9A/distanthorizons-TGgEbP9A.jar; ls -la dh.jar
unzip -l dh.jar | grep -iE "jar$|TerrainDataRepo|SharedApi|/ChunkWrapper|WrapperFactory|ChunkUpdate|DhLightingEngine" | awk '{print $1,$4}'
mkdir -p dhx && (cd dhx && unzip -qo ../dh.jar 'META-INF/jars/*' 2>/dev/null); CP=dh.jar:client.jar:$(find dhx -name '*.jar' | tr '\n' ':')
s() { echo "=== $1 $2"; javap -p -c -cp $CP $1 | awk -v m=" $2(" '/^  [a-z].*\(/{p=index($0,m)>0} p' | grep -E "Method|Field|if|goto|return|\(|String|lookup" | sed -E 's/ +#[0-9]+(, +[0-9]+)? +\/\/ / /' | cut -c1-230; }
P() { echo "=== $1"; javap -p -cp $CP $1; }
A=com.seibel.distanthorizons
for c in $A.api.interfaces.data.IDhApiTerrainDataRepo $A.api.interfaces.world.IDhApiWorldProxy $A.api.interfaces.world.IDhApiLevelWrapper $A.api.interfaces.factories.IDhApiWrapperFactory $A.core.api.internal.SharedApi $A.common.wrappers.chunk.ChunkWrapper $A.core.level.DhClientLevel; do P $c; done
R=$(unzip -l dh.jar | awk '{print $4}' | grep "DhApiTerrainDataRepo.class" | grep -v IDh | sed 's/.class//;s#/#.#g'); echo "R $R"
s $R overwriteChunkDataAsync
s $A.common.wrappers.WrapperFactory createChunkWrapper
for m in applyChunkUpdate queueChunkUpdate processQueuedChunkUpdate updateChunkAsync; do s $A.core.api.internal.SharedApi $m; done
s $A.common.wrappers.chunk.ChunkWrapper ChunkWrapper
s $A.common.wrappers.chunk.ChunkWrapper $A.common.wrappers.chunk.ChunkWrapper
echo; M=net.minecraft
for c in $M.world.level.chunk.storage.SerializableChunkData $M.world.level.chunk.LevelChunkSection $M.world.level.chunk.PalettedContainerFactory $M.world.level.chunk.LevelChunk $M.world.level.chunk.storage.SimpleRegionStorage $M.server.level.ChunkMap; do P $c | grep -v "lambda\|private static final"; done
s $M.world.level.chunk.LevelChunkSection write; s $M.server.level.ChunkMap readChunk; s $M.world.level.chunk.LevelChunk replaceWithPacketData

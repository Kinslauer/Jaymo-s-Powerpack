R=newland2
CP=$(cat /tmp/cp); jp() { javap -p -c -cp "$CP" $1 | awk -v m="$2" '/^  [a-z].*\(/{on=index($0,m)>0} on' | grep -E "invoke|^  [a-z]|if|return|getfield" | cut -c1-200 | head -${3:-60}; }
(cd /tmp/server; echo "== doTick"; jp net.minecraft.server.level.ServerPlayer "doTick()" 40; jp net.minecraft.server.level.ServerPlayer "void tick()" 30; echo "== fluid"; jp net.minecraft.world.entity.EntityFluidInteraction "Loaded" 30; echo "== touching"; jp net.minecraft.world.entity.Entity "touchingUnloadedChunk" 30; echo "== getChunk"; jp net.minecraft.server.level.ServerChunkCache "ChunkAccess getChunk(" 60; echo "== hasChunk"; jp net.minecraft.server.level.ServerChunkCache "boolean hasChunk(" 30)
T=1500 X="-Dfp.min=0.45" fly now "now48,2.4,600,1500,0,1;now20,1.0,600,2000,0,1,go" 12 8 "-Dfp.settle=12000"
crash; logs now 12 0
for l in now48 now20; do rep "now-$l-server.txt" 1.5; rep "now-$l-server.txt" 1 waits; rep "now-$l-server.txt" 1 flat 30; done
rep "now-now48-workers.txt" 1.2 flat 110; rep "now-now48-workers.txt" 2.5

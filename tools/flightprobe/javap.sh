cd /tmp
V=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import json,sys;print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='26.3'][0])")
C=$(curl -s $V | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])"); curl -s -o client.jar $C
j() { echo "=== $1 $2"; javap -p -c -cp client.jar $1 | awk -v m=" $2(" '/^  [a-z].*\(/{p=index($0,m)>0} p' | sed -E 's/^ +[0-9]+: //; s/ +#[0-9]+(, +[0-9]+)? +\/\/ / /' | grep -E "Method|Field|if|goto|return|ldc|Lambda|\(" | cut -c1-190; }
j net.minecraft.client.multiplayer.ClientLevel hasChunk
j net.minecraft.client.multiplayer.ClientChunkCache getChunk
j net.minecraft.client.multiplayer.ClientChunkCache hasChunk
j net.minecraft.server.network.ServerGamePacketListenerImpl handleMoveVehicle
j net.minecraft.server.network.ServerGamePacketListenerImpl handleMovePlayer
j net.minecraft.server.network.ServerGamePacketListenerImpl tick
j net.minecraft.server.network.ServerGamePacketListenerImpl tickPlayer
j net.minecraft.server.level.ServerPlayer doTick
j net.minecraft.client.player.LocalPlayer tick
j net.minecraft.client.renderer.LevelRenderer isSectionCompiledAndVisible
javap -p -cp client.jar net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket net.minecraft.client.multiplayer.ClientChunkCache | cut -c1-190

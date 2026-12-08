package vn.taczdof.port.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.persistentballistics.PersistentBallisticsMod;

/** After a chunk's data goes to a player, the bullet cracks in it are sent again (Forge's ChunkWatchEvent.Watch). */
@Mixin(PlayerChunkSender.class)
abstract class ChunkSentMixin {
	@Inject(method = "sendChunk", at = @At("TAIL"))
	private static void taczoverhaul$sent(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk, CallbackInfo ci) {
		PersistentBallisticsMod.chunkSent(connection.player, level, chunk.getPos());
	}
}

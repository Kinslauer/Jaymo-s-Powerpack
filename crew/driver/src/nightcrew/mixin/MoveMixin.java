package nightcrew.mixin;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Says so, once a second, when the server leaves a player standing where he no longer is on his own screen. */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 500)
abstract class MoveMixin {
	@Shadow public ServerPlayer player;
	@Shadow private Vec3 awaitingPositionFromClient;
	@Shadow private int awaitingTeleport;
	@Shadow public abstract boolean hasClientLoaded();
	@Unique private int nightcrew$off, nightcrew$moves, nightcrew$lastSaid;

	@Inject(method = "handleMovePlayer", at = @At("HEAD"))
	private void nightcrew$came(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		if (!player.level().getServer().isSameThread()) return;
		nightcrew$moves++;
		double x = packet.getX(player.getX()), y = packet.getY(player.getY()), z = packet.getZ(player.getZ());
		nightcrew$off = player.position().distanceToSqr(x, y, z) > 9 ? nightcrew$off + 1 : 0;
		if (nightcrew$off > 20 && player.tickCount - nightcrew$lastSaid > 20) {
			nightcrew$lastSaid = player.tickCount;
			System.out.println("[nightcrew] " + player.getScoreboardName() + " is at " + player.position() + " here and at " + x + " " + y + " " + z + " on his screen; loaded " + hasClientLoaded()
				+ ", awaiting " + awaitingPositionFromClient + " no " + awaitingTeleport + ", riding " + player.getVehicle() + ", moves " + nightcrew$moves
				+ "; land: " + player.level().getChunkSource().getChunkDebugData(player.chunkPosition()) + ", " + player.level().getChunkSource().chunkMap.size() + " chunks, "
				+ player.level().getChunkSource().chunkMap.getDistanceManager().getDebugStatus() + ", mspt " + player.level().getServer().getAverageTickTimeNanos() / 1000000);
		}
	}
}

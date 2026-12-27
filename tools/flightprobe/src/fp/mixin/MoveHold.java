package fp.mixin;
import fp.Fix;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerGamePacketListenerImpl.class)
abstract class MoveHold {
	@Shadow public ServerPlayer player;
	@Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
	private void fp$hold(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		if (!Fix.ON || !this.player.level().getServer().isSameThread()) return;
		var p = this.player; double x = packet.getX(p.getX()), z = packet.getZ(p.getZ());
		if (!Fix.made(p.level(), p.getBoundingBox().move(x - p.getX(), 0, z - p.getZ()))) { Fix.held++; ci.cancel(); }
	}
}

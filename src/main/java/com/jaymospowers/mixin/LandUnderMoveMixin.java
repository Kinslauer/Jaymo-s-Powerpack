package com.jaymospowers.mixin;

import com.jaymospowers.core.LandUnder;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A move, on foot, flying or riding, onto land that isn't made yet isn't taken: the player stays at its edge (see LandUnder). */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class LandUnderMoveMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handlePlayerPositionChange", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$landUnder(double x, double y, double z, float yRot, float xRot, boolean onGround, boolean horizontalCollision, CallbackInfo ci) {
		ServerPlayer self = this.player;
		if (!self.isPassenger() && !LandUnder.mayMove(self, self.getBoundingBox(), self.getX(), self.getZ(), x, z)) {
			self.absSnapRotationTo(yRot, xRot);
			ci.cancel();
		}
	}

	@Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getRootVehicle()Lnet/minecraft/world/entity/Entity;"), cancellable = true)
	private void jaymospowers$landUnderVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		Entity vehicle = this.player.getRootVehicle();
		Vec3 to = packet.movingTo().position();
		if (vehicle != this.player && !LandUnder.mayMove(this.player, vehicle.getBoundingBox(), vehicle.getX(), vehicle.getZ(), to.x(), to.z())) {
			ci.cancel();
		}
	}
}

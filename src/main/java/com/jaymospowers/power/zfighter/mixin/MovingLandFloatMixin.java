package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nobody's thrown out for flying when it's land that moves ({@link LandPiece}) they're standing on. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class MovingLandFloatMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "getMaximumFlyingTicks", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$landIsUnder(Entity entity, CallbackInfoReturnable<Integer> cir) {
		if (entity == this.player && (LandPiece.under(this.player) || LandHand.holds(this.player, 0.0, 0.0, 1.0))) {
			cir.setReturnValue(Integer.MAX_VALUE);
		}
	}
}

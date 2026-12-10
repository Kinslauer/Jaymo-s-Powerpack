package com.jaymospowers.mixin;

import com.jaymospowers.core.LedgePull;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A stretching arm that took hold of a ledge pulls you up onto it its own way ({@link LedgePull}): no gravity, no fall. */
@Mixin(Player.class)
abstract class PlayerLedgePullMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$ledgePull(Vec3 input, CallbackInfo ci) {
		Player player = (Player) (Object) this;
		Vec3 motion = LedgePull.travel(player);
		if (motion == null) {
			return;
		}
		player.setDeltaMovement(motion);
		player.move(MoverType.SELF, motion);
		player.resetFallDistance();
		ci.cancel();
	}
}

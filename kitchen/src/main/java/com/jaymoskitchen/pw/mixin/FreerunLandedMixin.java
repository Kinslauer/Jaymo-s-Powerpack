package com.jaymoskitchen.pw.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's landing, for the freerun's core motion (the hero landing, the landing's weight: see CoreMotion). */
@Mixin(Entity.class)
abstract class FreerunLandedMixin {
	@Inject(method = "checkFallDamage", at = @At("HEAD"))
	private void jaymoskitchen$landed(double ya, boolean onGround, BlockState onState, BlockPos pos, CallbackInfo ci) {
		Entity self = (Entity)(Object)this;
		if (onGround && self.fallDistance > 0.0 && self instanceof ServerPlayer player) {
			com.jaymoskitchen.pw.freerun.CoreMotion.landed(player, self.fallDistance);
		}
	}
}

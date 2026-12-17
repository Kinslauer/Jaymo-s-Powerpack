package com.jaymospowers.mixin;

import com.jaymospowers.soulslike.SoulsFall;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Soulslike leap's landing blasts the ground and spares the leaper the fall (soulslike.SoulsFall). */
@Mixin(Entity.class)
abstract class SoulsFallMixin {
	@Inject(method = "checkFallDamage", at = @At("HEAD"))
	private void jaymospowers$soulsLanding(double ya, boolean onGround, BlockState onState, BlockPos pos, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (onGround && self instanceof ServerPlayer player && SoulsFall.landed(player, (float) self.fallDistance)) {
			self.resetFallDistance();
		}
	}
}

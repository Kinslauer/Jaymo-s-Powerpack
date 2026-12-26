package com.jaymospowers.mixin;

import com.jaymospowers.fight.AirFight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A plunge landing blasts the ground and spares fall damage when it lands a hit ({@link AirFight#landed}). */
@Mixin(Entity.class)
abstract class AirFightFallMixin {
	@Inject(method = "checkFallDamage", at = @At("HEAD"))
	private void jaymospowers$plungeLanding(double ya, boolean onGround, BlockState onState, BlockPos pos, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (onGround && self instanceof ServerPlayer player && AirFight.landed(player)) {
			self.resetFallDistance();
		}
	}
}

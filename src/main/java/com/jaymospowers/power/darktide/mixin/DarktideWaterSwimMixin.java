package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideWater;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A sprint under the Maelstrom's water is a swim: the game looks for a water block before it lets one start. */
@Mixin(Entity.class)
abstract class DarktideWaterSwimMixin {
	@ModifyExpressionValue(method = "updateSwimming", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean jaymospowers$domeSwim(boolean water) {
		return water || DarktideWater.under((Entity) (Object) this);
	}
}

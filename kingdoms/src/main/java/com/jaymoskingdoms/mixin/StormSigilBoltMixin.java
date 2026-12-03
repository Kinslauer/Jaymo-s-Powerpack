package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.titans.Titans;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Real lightning (not a bolt for show) striking a lightning rod tells {@link Titans#rodStruck}: a rod standing on amethyst
 * makes a storm sigil.
 */
@Mixin(LightningBolt.class)
abstract class StormSigilBoltMixin {
	@Shadow
	private boolean visualOnly;

	@Shadow
	private BlockPos getStrikePosition() {
		throw new AssertionError();
	}

	@Inject(method = "powerLightningRod", at = @At("HEAD"))
	private void jaymoskingdoms$stormSigil(CallbackInfo ci) {
		LightningBolt bolt = (LightningBolt)(Object)this;
		if (!this.visualOnly && bolt.level() instanceof ServerLevel level) {
			Titans.rodStruck(level, this.getStrikePosition());
		}
	}
}

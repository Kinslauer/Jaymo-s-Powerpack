package com.jaymospowers.mixin;

import com.jaymospowers.water.SeaTides;
import com.jaymospowers.water.VillageFountains;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Water the tide holds ({@link SeaTides#held}) isn't refilled toward sea level or dried up by Flowing Fluids' random ticks
 * (Andy's picks, 2026-12-10: "water the tide is holding is left alone by Flowing Fluids too"). Vanilla water has no random
 * tick of its own: Flowing Fluids adds one to {@code WaterFluid} (and Kitchen's rain refill does without it), so this is
 * applied after theirs (priority 1100) and does nothing where neither is installed.
 */
@Mixin(value = WaterFluid.class, priority = 1100)
abstract class SeaTidesRandomTickMixin {
	@Dynamic("randomTick is added to WaterFluid by Flowing Fluids' MixinWaterFluid, or by Kitchen's RainRefillMixin")
	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$tideHolds(ServerLevel level, BlockPos pos, FluidState state, RandomSource random, CallbackInfo ci) {
		if (SeaTides.held(level, pos) || VillageFountains.held(level, pos)) {
			ci.cancel();
		}
	}
}

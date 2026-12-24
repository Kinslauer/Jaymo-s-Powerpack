package com.jaymoskingdoms.mixin.naturalist;

import com.jaymoskingdoms.wild.BearWays;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Naturalist's bear goes for hives by a goal of its own: a lit campfire by one keeps it off too. Skipped without Naturalist. */
@Pseudo
@Mixin(targets = "com.crispytwig.naturalist.world.entity.animal.bear.Bear$BearHarvestFoodGoal", remap = false)
abstract class BearHarvestMixin {
	@Inject(method = "isValidTarget(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z", at = @At("RETURN"), cancellable = true, remap = false)
	private void jaymoskingdoms$notByAFire(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && level.getBlockState(pos).is(BlockTags.BEEHIVES) && BearWays.guarded(level, pos)) {
			cir.setReturnValue(false);
		}
	}
}

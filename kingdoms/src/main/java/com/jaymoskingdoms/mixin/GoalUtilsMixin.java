package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Loaded;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.util.GoalUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every mob's pick of somewhere to walk ({@code LandRandomPos}, {@code DefaultRandomPos} and the air and water ones built
 * on them) first asks whether the spot is outside the world's limits, then reads the blocks there. A spot in land still
 * being made held the whole server up until it was (a Night Bleeder running for shade, 40 s of stops in one crew run).
 * Such a spot counts as outside the limits, so the mob picks another; the same look with the land there is as it was.
 */
@Mixin(GoalUtils.class)
abstract class GoalUtilsMixin {
	@ModifyReturnValue(method = "isOutsideLimits", at = @At("RETURN"))
	private static boolean jaymoskingdoms$notMade(boolean outside, BlockPos pos, PathfinderMob mob) {
		return outside || !Loaded.made(mob.level(), pos.getX(), pos.getZ());
	}
}

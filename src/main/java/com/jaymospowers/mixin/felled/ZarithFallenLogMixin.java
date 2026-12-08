package com.jaymospowers.mixin.felled;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Logs on a fallen tree (a Felled tree lying as Zarith's block group, all rights reserved, shipped unchanged) break a
 * quarter faster than standing ones (Sable Trees' idea, MIT; none of its code): the bark's split and the wood's off the
 * stump. Both sides read this, so the crack and the break agree. Skipped when Zarith isn't there.
 */
@Pseudo
@Mixin(targets = "com.raiiiden.zarith.group.BlockGroupEntity", remap = false)
abstract class ZarithFallenLogMixin {
	/** How much faster a fallen tree's log breaks. */
	private static final float FASTER = 1.25F;

	@ModifyReturnValue(method = "destroyProgress", at = @At("RETURN"), require = 0)
	private static float jaymospowers$fallenLogFaster(float original, net.minecraft.world.entity.player.Player player, BlockState state,
		net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
		return state.is(BlockTags.LOGS) ? original * FASTER : original;
	}
}

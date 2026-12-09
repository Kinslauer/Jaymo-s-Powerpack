package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.power.nanite.form.SlipRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Bars, fences, leaves and the holes in doors let a nanite body stream through them (see SlipRules). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateSlipMixin {
	@Shadow
	protected abstract BlockState asState();

	@ModifyReturnValue(
		method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
		at = @At("RETURN")
	)
	private VoxelShape nanotech$slipThrough(final VoxelShape original, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		// (quick checks first: this runs for every block anything bumps into. The world's check of where your game says
		// you moved asks with a "placement" context too, so those count the same: otherwise it would pull you back out.)
		if (!(context instanceof EntityCollisionContext entityContext) || !(entityContext.getEntity() instanceof Player player)) {
			return original;
		}
		if (original.isEmpty()) {
			// your own seeded water holds you up (only your own game knows it's yours; see SeedRules)
			return this.asState().is(net.minecraft.world.level.block.Blocks.WATER) ? com.jaymospowers.power.nanite.seed.SeedWalk.shape(level, pos, context, player, original)
				: original;
		}
		final BlockState state = this.asState();
		if (!state.is(SlipRules.THROUGH)) {
			return original;
		}
		return SlipRules.shape(state, pos, context, player, original);
	}
}

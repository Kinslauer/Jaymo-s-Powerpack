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

/** Bars, fences, leaves, the holes in doors, and any gap a block leaves let a nanite body stream through them (see SlipRules). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateSlipMixin implements com.jaymospowers.power.nanite.form.SlipGaps {
	@Shadow
	protected abstract BlockState asState();

	/** Its gaps (see SlipRules.shapeGaps), worked out the first time anyone asks; -1 until then. */
	@org.spongepowered.asm.mixin.Unique
	private int nanotech$gaps = -1;

	@Override
	public int nanotech$gaps() {
		int gaps = this.nanotech$gaps;
		if (gaps < 0) {
			gaps = SlipRules.shapeGaps(this.asState());
			this.nanotech$gaps = gaps;
		}
		return gaps;
	}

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
		if (!SlipRules.slips(state)) {
			return original;
		}
		return SlipRules.shape(state, pos, context, player, original);
	}
}

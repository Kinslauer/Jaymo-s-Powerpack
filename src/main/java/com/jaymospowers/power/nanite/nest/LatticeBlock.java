package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Lattice: a frame of cubes round a pane of glass. A scout swarm riding it goes through it (see LatticeRideRules); anything else bumps into it. */
public final class LatticeBlock extends TransparentBlock {
	public LatticeBlock(final Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getCollisionShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
		if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Player player && NanoAttachments.latticeRiding(player)) {
			return Shapes.empty();
		}
		return super.getCollisionShape(state, level, pos, context);
	}
}

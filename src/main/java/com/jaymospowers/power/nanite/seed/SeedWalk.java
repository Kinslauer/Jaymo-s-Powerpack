package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Walking on your own seeded water: its surface holds you up like a floor (walk, run, jump on it). Crouch to sink
 * in, and a big fall still plunges in (water is soft to land in). Your own game decides (it's the one moving you);
 * the world doesn't stand in the way.
 */
public final class SeedWalk {
	private SeedWalk() {
	}

	public static VoxelShape shape(final BlockGetter level, final BlockPos pos, final CollisionContext context, final Player player, final VoxelShape original) {
		if (!player.level().isClientSide() || !player.isLocalPlayer() || context.isDescending() || player.fallDistance > 3.0) {
			return original;
		}
		final NanoForm form = NanoAttachments.get(player).form();
		if (form != NanoForm.HUMAN && form != NanoForm.SQUEEZE && form != NanoForm.BALL) {
			return original;
		}
		// only the top of it (water above it is no floor), and only from above
		if (!level.getFluidState(pos.above()).isEmpty()) {
			return original;
		}
		final float height = level.getFluidState(pos).getHeight(level, pos);
		final VoxelShape surface = Shapes.box(0.0, 0.0, 0.0, 1.0, Math.max(0.1, height), 1.0);
		if (!context.isAbove(surface, pos, false) || !SeedRules.canControl(player) || !SeedRules.mineWater.test(player, pos)) {
			return original;
		}
		return surface;
	}
}

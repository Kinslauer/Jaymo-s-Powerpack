package com.jaymoskingdoms.sailing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Sailing on lava (Andy's pick: "crimson or warped hulls only"): the wood of the Nether doesn't burn, so a hull whose
 * outer timbers are all crimson or warped, up to her waterline, floats on lava as any hull does on water. Any other is
 * refused there.
 */
public final class LavaSea {
	private LavaSea() {
	}

	/** A sea a ship could be laid on: water or lava. */
	public static boolean sea(FluidState fluid) {
		return fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA);
	}

	/** Whether the sea at {@code pos} is lava. */
	public static boolean lava(BlockGetter level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.LAVA);
	}

	/** Whether {@code hull} keeps lava out: nothing on her outside below her waterline but crimson and warped timbers (her ladders and our own fittings aside). */
	public static boolean proof(Hull hull) {
		float line = hull.minY + hull.draft;
		for (int i : hull.skin) {
			Ship.Piece p = hull.pieces.get(i);
			if (p.y() < line && !proof(p.blockState())) {
				return false;
			}
		}
		return true;
	}

	private static boolean proof(BlockState state) {
		var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return id.getPath().contains("crimson") || id.getPath().contains("warped") || id.getNamespace().equals("jaymoskingdoms")
			|| state.is(BlockTags.CLIMBABLE);
	}
}

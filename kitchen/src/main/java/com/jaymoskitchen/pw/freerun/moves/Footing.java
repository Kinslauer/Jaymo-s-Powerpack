package com.jaymoskitchen.pw.freerun.moves;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Where a body chased or walked to really stands. Vanilla takes a body's block (the one its middle is in), and a way is
 * planned to the ground under that if it's open air. A player at the edge of a roof or a ledge has their middle over the
 * drop, held up by the block behind it, so everyone after them planned a way to the ground under the edge and stood there
 * swinging up at them, and never climbed (Andy, 2026-12-11: "they cant figure out how to jump up here", guards under him
 * on a market stall). Where nothing under a body's block holds it up, its standing block is beside it, over the block
 * that does ({@link Entity#mainSupportingBlockPos}).
 */
public final class Footing {
	private Footing() {
	}

	/** The block {@code entity} stands in: its own block, or, standing out over an edge, the one over what holds it up. */
	public static BlockPos cell(Entity entity) {
		BlockPos at = entity.blockPosition();
		Optional<BlockPos> support = entity.mainSupportingBlockPos;
		if (!entity.onGround() || support.isEmpty()) {
			return at;
		}
		BlockPos on = support.get();
		if (on.getX() == at.getX() && on.getZ() == at.getZ()) {
			return at;
		}
		Level level = entity.level();
		BlockPos below = at.below();
		if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
			return at;
		}
		return new BlockPos(on.getX(), at.getY(), on.getZ());
	}
}

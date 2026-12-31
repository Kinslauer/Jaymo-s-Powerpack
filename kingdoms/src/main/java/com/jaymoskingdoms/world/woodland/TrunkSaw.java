package com.jaymoskingdoms.world.woodland;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Saws on fallen trunks (Sable Trees' saw, MIT; our own code). Kitchen's bloody chopper and sawpit (Andy picked both)
 * cut a lying trunk one log at a time where it lies: whatever log of a fallen tree is in the block in front of their
 * blade, ours lying ({@link FallingTree#sawOff}: the rest comes apart where it's sawn through), settled into blocks (it
 * wakes first, so what's left falls as it must) or Felled's. Kitchen calls this by reflection.
 */
public final class TrunkSaw {
	private TrunkSaw() {
	}

	/**
	 * The log of a fallen trunk in {@code pos}; null if there's none. With {@code take}, it's sawn off the trunk (gone,
	 * giving nothing: the saw gives the planks).
	 */
	public static @Nullable BlockState log(ServerLevel level, BlockPos pos, boolean take) {
		Vec3 at = Vec3.atCenterOf(pos);
		if (SettledTrees.settled(level, pos)) {
			if (!take) {
				return level.getBlockState(pos);
			}
			SettledTrees.wake(level, pos);
		}
		FallingTree.LogHit hit = FallingTree.logAt(level, at);
		if (hit != null) {
			BlockState log = hit.piece().blockState();
			if (take) {
				hit.tree().sawOff(level, hit.piece());
			}
			return log;
		}
		FelledCompat.Cell cell = FelledCompat.logAt(level, at);
		if (cell != null) {
			BlockState log = FelledCompat.state(cell.tree(), cell.id());
			if (take && !FelledCompat.setCell(level, cell.tree(), cell.id(), Blocks.AIR.defaultBlockState())) {
				return null;
			}
			return log;
		}
		return null;
	}
}

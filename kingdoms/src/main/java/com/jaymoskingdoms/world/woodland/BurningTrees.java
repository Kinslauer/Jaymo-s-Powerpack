package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Placed;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Andy (2026-11-30): "When trees burn they should now fall over instead of breaking. i think the constant cracking and
 * collapse noises come from that. they can burn on the ground and instead of disappearing they should turn to coal".
 * <p>
 * Fire used to take a tree log by log: every log it ate cut loose another piece ({@link LooseWood}), each giving way and
 * crashing with its own sounds. Now the first log of a standing tree to burn through brings the whole tree down at once,
 * alight ({@link FallingTree}), with one crash; on the ground it burns on and its logs char ({@link CharredLog}). A log
 * of a fallen tree that had settled chars where it lies. Wood a player placed, stripped wood and wood joined to a building
 * burn away as before, and so does a tree too big to come down whole.
 */
public final class BurningTrees {
	/** The most trees burning as they fall or lie, in all: past this a log burnt through waits, still alight. */
	static final int MOST = 24;
	/** A bare stump of no more logs than this chars where it stands. */
	static final int STUMP = 2;
	/** How far round a log the land has to be loaded to look at its tree (blocks). */
	private static final int LOOK = Trees.FELL_SPREAD * 2;

	private static final Set<FallingTree> ALIGHT = Collections.newSetFromMap(new WeakHashMap<>());

	private BurningTrees() {
	}

	/** {@code tree} is alight (or, {@code false}, no longer). */
	static void alight(FallingTree tree, boolean burning) {
		if (burning) {
			ALIGHT.add(tree);
		} else {
			ALIGHT.remove(tree);
		}
	}

	/** (FireBlockBurnMixin) Fire has burnt through the block at {@code pos}. True if it's a tree's, and was seen to here. */
	public static boolean burnt(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BlockTags.LOGS)) {
			return false;
		}
		if (SettledTrees.settled(level, pos)) {
			level.setBlockAndUpdate(pos, CharredLog.of(state));
			return true;
		}
		if (built(level, pos, state) || Trees.fallen(level, pos, state)
			|| !Loaded.made(level, pos.offset(-LOOK, 0, -LOOK)) || !Loaded.made(level, pos.offset(LOOK, 0, LOOK))
			|| !Loaded.made(level, pos.offset(-LOOK, 0, LOOK)) || !Loaded.made(level, pos.offset(LOOK, 0, -LOOK))) {
			return false;
		}
		BlockPos struck = pos;
		if (state.hasProperty(BlockStateProperties.AXIS) && state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
			struck = Trees.trunkOf(level, pos);
			if (struck == null) {
				return false;
			}
		}
		BlockPos foot = Trees.foot(level, struck);
		List<BlockPos> logs = Trees.trunk(level, foot);
		// (a branch that isn't this trunk's burns away on its own)
		if (logs.isEmpty() || !logs.contains(pos) || logs.size() >= Trees.FELL_MOST
			|| logs.stream().anyMatch(p -> built(level, p, level.getBlockState(p))) || joined(level, logs, foot.getY())) {
			return false;
		}
		// (the fire may have had every leaf already: bare, it's a tree if it stands in soil)
		BlockState soil = level.getBlockState(foot.below());
		if (!soil.is(BlockTags.DIRT) && !soil.is(Blocks.GRASS_BLOCK) && logs.stream().noneMatch(p -> Trees.natural(level, p))) {
			return false;
		}
		List<BlockPos> leaves = Trees.leavesOf(level, logs);
		if (logs.size() <= STUMP && leaves.isEmpty()) {
			level.setBlockAndUpdate(pos, CharredLog.of(state));
			return true;
		}
		ALIGHT.removeIf(FallingTree::isRemoved);
		if (ALIGHT.size() >= MOST) {
			return true;
		}
		logs.sort(Comparator.comparingInt(BlockPos::getY));
		leaves.addAll(FallingTree.hives(level, logs, null));
		float heading = FallingTree.heavier(level, foot, logs, leaves, null);
		FallingTree tree = FallingTree.topple(level, foot, logs, leaves, heading, null, ItemStack.EMPTY, null);
		if (tree == null) {
			return false;
		}
		tree.ignite();
		return true;
	}

	/** A log someone placed, or a stripped one: part of a build. */
	private static boolean built(ServerLevel level, BlockPos pos, BlockState state) {
		return Placed.any(level, pos) || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("stripped_");
	}

	/** Whether any of {@code logs} touches a building: something with a body that isn't a tree's or the land's. */
	private static boolean joined(ServerLevel level, List<BlockPos> logs, int footY) {
		for (BlockPos log : logs) {
			for (Direction d : Direction.values()) {
				BlockPos q = log.relative(d);
				if (q.getY() < footY) {
					continue;
				}
				BlockState s = level.getBlockState(q);
				Block block = s.getBlock();
				if (s.isAir() || s.is(BlockTags.LOGS) || block instanceof LeavesBlock || s.is(BlockTags.BEEHIVES) || s.is(Blocks.COCOA)
					|| s.is(TreeStump.BLOCK) || s.is(BlockTags.DIRT) || s.is(BlockTags.MINEABLE_WITH_SHOVEL)
					|| s.is(BlockTags.BASE_STONE_OVERWORLD) || s.getCollisionShape(level, q).isEmpty()) {
					continue;
				}
				return true;
			}
		}
		return false;
	}
}

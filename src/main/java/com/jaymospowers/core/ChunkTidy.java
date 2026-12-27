package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The first time a chunk comes to life, the game works through the blocks marked while it was made and lets each fit
 * itself to its neighbours (a fence joins up, water starts to flow), on the server thread. New land here came with some
 * 26,000 marks a chunk, nearly all plain deepslate, dirt and stone under the ground, which nothing beside them can ever
 * change: 9 to 15 ms of the server's time for every chunk, several chunks a tick when someone flies. Those marks are
 * dropped before the game reads the six neighbours of each.
 */
public final class ChunkTidy {
	/** Whether a kind of block has an answer of its own when a neighbour changes, or only the game's "no change". */
	private static final ClassValue<Boolean> FITS_ITSELF = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			for (Class<?> c = type; c != null && c != BlockBehaviour.class; c = c.getSuperclass()) {
				try {
					c.getDeclaredMethod("updateShape", BlockState.class, LevelReader.class, ScheduledTickAccess.class, BlockPos.class,
						Direction.class, BlockPos.class, BlockState.class, RandomSource.class);
					return true;
				} catch (NoSuchMethodException e) {
					// (not here: its parent's)
				} catch (LinkageError e) {
					JaymosPowers.LOGGER.debug("Couldn't look into {}", c, e);
					return true;
				}
			}
			return false;
		}
	};

	private ChunkTidy() {
	}

	/** Nothing beside {@code state} changes it, and it doesn't flow or hold anything: a mark on it does nothing. */
	public static boolean settled(BlockState state) {
		Block block = state.getBlock();
		return state.getFluidState().isEmpty() && !state.hasBlockEntity() && !FITS_ITSELF.get(block.getClass());
	}

	/** Drops {@code chunk}'s marks on {@link #settled} blocks. */
	public static void drop(LevelChunk chunk) {
		ShortList[] marks = chunk.getPostProcessing();
		for (int i = 0; i < marks.length; i++) {
			if (marks[i] != null && !marks[i].isEmpty()) {
				drop(marks[i], chunk.getSection(i));
			}
		}
	}

	/** Leaves in {@code marks} (places in {@code section}, packed as the game packs them) only those that may change. */
	static void drop(ShortList marks, LevelChunkSection section) {
		int kept = 0;
		for (int i = 0; i < marks.size(); i++) {
			short at = marks.getShort(i);
			if (!settled(section.getBlockState(at & 15, at >>> 4 & 15, at >>> 8 & 15))) {
				marks.set(kept++, at);
			}
		}
		marks.size(kept);
	}
}

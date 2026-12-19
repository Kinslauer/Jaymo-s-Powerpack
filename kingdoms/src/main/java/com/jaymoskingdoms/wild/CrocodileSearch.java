package com.jaymoskingdoms.wild;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * How Cube Animals' crocodile looks for the bank and the water (mixin/cubeanimals, its three search goals). Each look
 * reads every block of a 33-block square, six high, and in open water or out on dry land it finds nothing, so it looked
 * again at once, every time its goals were weighed: on 2026-12-18's new world crocodiles were the Deck's biggest cost,
 * 85 s of a 15-minute tick profile (12%), 9 s of it loading chunks to look into. Andy's pick the same day: a crocodile
 * that found nothing waits {@link #AGAIN_TICKS} (and up to {@link #JITTER_TICKS} more, so a group doesn't look on one
 * tick) before it looks again, and it looks only into land that is already loaded. What it finds, and how it gets
 * there, is Cube Animals' own.
 */
public final class CrocodileSearch {
	/** How long (ticks) a crocodile that found nothing waits before it looks again. */
	public static final int AGAIN_TICKS = 60;
	/** Up to this many ticks more, at random. */
	public static final int JITTER_TICKS = 40;

	private CrocodileSearch() {
	}

	/** The game tick a crocodile that found nothing now may look again. */
	public static long next(Level level, RandomSource random) {
		return level.getGameTime() + AGAIN_TICKS + random.nextInt(JITTER_TICKS + 1);
	}

	/** Whether the chunk at these chunk coordinates is loaded and whole (never loads it). Client levels: as asked. */
	public static boolean loaded(Level level, int chunkX, int chunkZ) {
		return level.isClientSide() || level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
	}

	/** Whether the block's chunk is loaded and whole (never loads it). */
	public static boolean loaded(Level level, BlockPos pos) {
		return loaded(level, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
	}
}

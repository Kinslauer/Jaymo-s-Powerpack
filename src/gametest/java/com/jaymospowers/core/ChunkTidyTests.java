package com.jaymospowers.core;

import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;

/** A new chunk's first tidy-up keeps the marks that matter and drops the rest ({@link ChunkTidy}). */
public final class ChunkTidyTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static short packed(final BlockPos at) {
		return (short) (at.getX() & 15 | (at.getY() & 15) << 4 | (at.getZ() & 15) << 8);
	}

	@GameTest
	public void onlyBlocksThatCanChangeAreKept(final GameTestHelper helper) {
		for (final Block plain : new Block[] {Blocks.DEEPSLATE, Blocks.STONE, Blocks.DIRT, Blocks.OBSIDIAN, Blocks.TUFF, Blocks.AIR}) {
			check(helper, ChunkTidy.settled(plain.defaultBlockState()), "%s never changes for a neighbour", plain);
		}
		for (final Block fits : new Block[] {Blocks.OAK_FENCE, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.WATER, Blocks.LAVA, Blocks.TORCH, Blocks.OAK_LEAVES, Blocks.CHEST, Blocks.SHORT_GRASS}) {
			check(helper, !ChunkTidy.settled(fits.defaultBlockState()), "%s has to be looked at", fits);
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos stone = new BlockPos(1, 1, 1), fence = new BlockPos(1, 2, 1);
		helper.setBlock(stone, Blocks.STONE);
		helper.setBlock(fence, Blocks.OAK_FENCE);
		final BlockPos a = helper.absolutePos(stone), b = helper.absolutePos(fence);
		if (SectionPos.of(a).equals(SectionPos.of(b))) {
			final LevelChunk chunk = level.getChunkAt(a);
			final ShortArrayList marks = new ShortArrayList(new short[] {packed(a), packed(b), packed(a), packed(a), packed(b)});
			ChunkTidy.drop(marks, chunk.getSection(chunk.getSectionIndex(a.getY())));
			check(helper, marks.equals(new ShortArrayList(new short[] {packed(b), packed(b)})), "the fence's marks stay, the stone's go: %s", marks);
		}
		helper.succeed();
	}
}

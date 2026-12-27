package com.jaymospowers.ground;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;

/** The bedrock sheet laid by two discs a chunk has no holes ({@link BedrockSheet}). */
public final class BedrockSheetTests {
	@GameTest
	public void twoDiscsAChunkLeaveNoHole(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Feature sheet = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).getOrThrow(BedrockSheet.SHEET).value().feature().value();
		final ChunkPos chunk = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO));
		final int y = level.getMaxY() - 8;
		final BlockPos corner = new BlockPos(chunk.getMinBlockX(), y, chunk.getMinBlockZ());
		for (int x = 0; x <= 16; x += 16) {
			for (int z = 0; z <= 16; z += 16) {
				sheet.place(level, level.getChunkSource().getGenerator(), level.getRandom(), corner.offset(x, 0, z));
			}
		}
		int holes = 0, laid = 0;
		for (final BlockPos pos : BlockPos.betweenClosed(corner.offset(-8, -1, -8), corner.offset(32, 1, 32))) {
			final boolean bedrock = level.getBlockState(pos).is(Blocks.BEDROCK);
			final int x = pos.getX() - corner.getX(), z = pos.getZ() - corner.getZ();
			if (bedrock) {
				laid++;
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			} else if (pos.getY() == y && x >= 0 && x < 16 && z >= 0 && z < 16) {
				holes++;
			}
		}
		if (holes > 0) {
			throw helper.assertionException("%s of the chunk's 256 blocks have no bedrock (%s laid)", holes, laid);
		}
		helper.succeed();
	}
}

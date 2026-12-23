package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;

/** The biome some way off from where a chunk is being made (a spawn rule that looks about it, a building's far corner). */
public final class FarBiomes {
	private FarBiomes() {
	}

	/**
	 * The biome at {@code pos}. While the world is being made it always comes from the world's biome source, as the chunk's
	 * own biomes were made: asking the region for the chunk there throws whenever that chunk isn't held at the biome step,
	 * even close by (on 2026-12-18 six of a new world's chunks failed so, and two of them again when only far corners went to
	 * the biome source). Custom Chunks' bands answer it for their own band.
	 */
	public static Holder<Biome> at(LevelReader level, BlockPos pos) {
		if (!(level instanceof WorldGenRegion region)) {
			return level.getBiome(pos);
		}
		return region.getUncachedNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()));
	}
}

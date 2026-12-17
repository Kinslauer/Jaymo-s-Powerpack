package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Stacked;
import java.lang.reflect.Field;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jspecify.annotations.Nullable;

/**
 * Alex's Mobs' Devil's Hole pupfish (shipped unchanged) lives in one chunk per world, as the real fish lives in one pool:
 * when a world starts, Alex's Mobs tries a random chunk within {@code pupfishChunkSpawnDistance} blocks of spawn every
 * half second, and takes the first whose highest water is under the sea and at most {@link #DEPTH} blocks below it (in
 * practice the first sea or river chunk it tries). After five minutes without one it gives up for good and logs "no
 * pupfish will spawn in this world" (Andy's Deck log, 2026-12-17; first seen 2026-11-18).
 * <p>
 * In a One Dimension world it could never find one: it only looks if the level's generator is a
 * {@link NoiseBasedChunkGenerator}, and a stacked level's is CustomChunks' own (each band has the noise generator
 * underneath). So every try did nothing and every world gave up after five minutes. Here the same search runs on the
 * Overworld band's own generator, in its own heights and against its own sea (so the higher sea counts), and the
 * pupfish's "in a cave below the sea" spawn check reads the Overworld's sea, not the stacked level's (the top band's).
 * A world that gave up because of this ({@code noPupfishChunk} saved) searches once more at its next start. An ordinary
 * world is left to Alex's Mobs as it was. Wired by {@code mixin/alexsmobs/PupfishChunkMixin} and {@code PupfishCaveMixin}.
 */
public final class PupfishHole {
	/** How far under the sea the highest water of the chosen chunk may lie: Alex's Mobs' own 32 to 62 under a sea of 63. */
	static final int DEPTH = 32;
	/** Alex's Mobs' default {@code pupfishChunkSpawnDistance}, used if its config can't be read. */
	private static final int DEFAULT_DISTANCE = 2000;

	private static boolean distanceRead;
	private static @Nullable Field distanceField;

	private PupfishHole() {
	}

	/** Whether this level is a stacked Overworld, where Alex's Mobs' own search finds nothing. */
	public static boolean stacked(@Nullable ServerLevel level) {
		return level != null && Stacked.overworldBand(level) != null;
	}

	/**
	 * One try of Alex's Mobs' search, on the Overworld band: the chunk if this try's random spot is a pupfish home, else
	 * null. {@code attempt} is Alex's Mobs' own try counter, so the same world picks the same chunk every time.
	 */
	public static @Nullable ChunkPos attempt(ServerLevel level, int attempt) {
		Stacked.Ground ground = Stacked.overworldBand(level);
		if (ground == null || !(ground.generator() instanceof NoiseBasedChunkGenerator noise)) {
			return null;
		}
		int distance = Math.max(1, distance());
		Random random = new Random(level.getSeed() + attempt);
		int x = random.nextInt(distance * 2) - distance;
		int z = random.nextInt(distance * 2) - distance;
		ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
		int sea = noise.getSeaLevel();
		int water = highestWater(noise, ground, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
		if (water > sea - DEPTH && water < sea) {
			JaymosKingdoms.LOGGER.info("Found the pupfish chunk at {} after {} tries (Overworld band of a One Dimension world)", chunk, attempt + 1);
			return chunk;
		}
		return null;
	}

	/** The highest water block of the generator's own column here (its shape and aquifers, before features), or the floor. */
	private static int highestWater(NoiseBasedChunkGenerator noise, Stacked.Ground ground, int x, int z) {
		net.minecraft.world.level.NoiseColumn column = noise.getBaseColumn(x, z, ground.heights(), ground.randomState());
		int floor = ground.heights().getMinY();
		for (int y = floor + ground.heights().getHeight() - 1; y >= floor; y--) {
			if (column.getBlock(y).is(Blocks.WATER)) {
				return y;
			}
		}
		return floor;
	}

	/**
	 * Alex's Mobs' "is this water in a cave": the column of water at {@code pos} ends under a roof, below the sea. In a
	 * stacked world the sea is the Overworld band's, else null (Alex's Mobs' own check stands).
	 */
	public static @Nullable Boolean inCave(ServerLevelAccessor world, BlockPos pos) {
		ServerLevel level = world.getLevel();
		Stacked.Ground ground = Stacked.overworldBand(level);
		if (ground == null || Stacked.realm(level, pos.getY()) != Level.OVERWORLD) {
			return null;
		}
		int sea = ground.generator().getSeaLevel() + ground.shift();
		BlockPos.MutableBlockPos at = pos.mutable();
		// read through the accessor it was asked with: in world generation that is the region being made, not the level
		while (world.getFluidState(at).is(FluidTags.WATER)) {
			at.move(0, 1, 0);
		}
		return !world.canSeeSky(at) && at.getY() < sea;
	}

	/** Alex's Mobs' {@code AMConfig.pupfishChunkSpawnDistance}, read once by reflection (no build-time tie to the mod). */
	private static int distance() {
		if (!distanceRead) {
			distanceRead = true;
			try {
				distanceField = Class.forName("com.github.alexthe666.alexsmobs.config.AMConfig").getField("pupfishChunkSpawnDistance");
			} catch (ReflectiveOperationException | LinkageError e) {
				distanceField = null;
			}
		}
		if (distanceField != null) {
			try {
				return distanceField.getInt(null);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// fall through to the default
			}
		}
		return DEFAULT_DISTANCE;
	}
}

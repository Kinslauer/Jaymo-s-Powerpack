package com.jaymospowers.power.web.reef;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.web.WebHive;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

/** {@link ReefShape} in blocks: the Black Reef's chunks, where to come down on it, and which part of it anybody is in. */
public final class ReefLand {
	private static final ResourceKey<LootTable> SKULL_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosPowers.id("chests/reef_skull"));
	/** You come down this far from the middle, somewhere (blocks): far enough out to have to cross some of it. */
	private static final double LANDS_FROM = 380.0, LANDS_TO = 540.0;
	/** The star's middle. */
	public static final Vec3 STAR = new Vec3(0.5, ReefShape.STAR_Y + 0.5, 0.5);
	/** The heat of it fills the belly and a little way up the Throats (blocks from its middle). */
	private static final double HOT = 112.0;
	/** Under this is inside the Reef, wherever you are. */
	private static final int UNDER = 24;

	private static volatile ReefLand last;

	private final ReefShape shape;
	private final long seed;

	private ReefLand(long seed) {
		this.seed = seed;
		this.shape = new ReefShape(seed);
	}

	/** Its land for the world seed {@code seed}. */
	public static ReefLand of(long seed) {
		ReefLand land = last;
		if (land == null || land.seed != seed) {
			last = land = new ReefLand(seed);
		}
		return land;
	}

	/** Its land for whatever seed was last asked for. */
	static ReefLand any() {
		ReefLand land = last;
		return land == null ? of(0L) : land;
	}

	public int ground(int x, int z) {
		return this.shape.ground(x, z);
	}

	// ---------------------------------------------------------------- where on it

	/** Whether that's under its ground: in a Throat, or the belly. */
	public static boolean inside(ServerLevel level, Vec3 at) {
		return at.y < of(level.getSeed()).ground((int) Math.floor(at.x), (int) Math.floor(at.z)) - UNDER;
	}

	/** Whether that's in the belly, by the star. */
	public static boolean belly(Vec3 at) {
		return at.y < ReefShape.BELLY_Y + ReefShape.BELLY_HIGH && at.y > ReefShape.BOTTOM && Math.hypot(at.x, at.z) < ReefShape.BELLY_WIDE + 6.0;
	}

	/** Whether {@code entity} is where the star's heat is. */
	public static boolean hot(Entity entity) {
		return ReefWorld.is(entity.level()) && entity.position().distanceToSqr(STAR) < HOT * HOT;
	}

	/** The block to stand in at the King's seat's foot: the belly's floor there. */
	public static BlockPos seat() {
		return new BlockPos(0, ReefShape.BELLY_FLOOR + 1, ReefShape.SEAT_Z);
	}

	/** Somewhere to come down, a good way out from the middle. */
	public static BlockPos landing(ServerLevel level) {
		RandomSource random = level.getRandom();
		ReefLand land = of(level.getSeed());
		double turn = random.nextDouble() * Math.PI * 2.0, far = LANDS_FROM + random.nextDouble() * (LANDS_TO - LANDS_FROM);
		int x = (int) (Math.cos(turn) * far), z = (int) (Math.sin(turn) * far);
		int[] spot = land.shape.landing(x, z);
		return spot == null ? new BlockPos(x, land.ground(x, z) + 1, z) : new BlockPos(spot[0], spot[1], spot[2]);
	}

	// ---------------------------------------------------------------- the headless giant on it

	private static BlockPos at(int[] at) {
		return new BlockPos(at[0], at[1], at[2]);
	}

	/** Everything at a place, from the bottom up, in {@link ReefShape}'s numbers (tests). */
	public static byte[] column(ReefShape shape, int x, int z) {
		byte[] out = new byte[ReefShape.HEIGHT];
		shape.column(x, z, shape.beasts(x & ~15, z & ~15), out);
		return out;
	}

	/** Where the Unburied's hips are. */
	public static BlockPos unburied(ServerLevel level) {
		return at(of(level.getSeed()).shape.unburied());
	}

	/** Where the foot of its {@code i}th sleeper's cocoon goes. */
	public static BlockPos sleeper(ServerLevel level, int i) {
		return at(of(level.getSeed()).shape.sleeper(i));
	}

	/** The block its neck ends at. */
	public static BlockPos neck(ServerLevel level) {
		return at(of(level.getSeed()).shape.neck());
	}

	// ---------------------------------------------------------------- making a chunk

	/** What each of {@link ReefShape}'s numbers is, in its order. */
	private static BlockState[] states() {
		BlockState bone = Blocks.BONE_BLOCK.defaultBlockState();
		return new BlockState[] {Blocks.AIR.defaultBlockState(), ReefBlocks.HIDE.defaultBlockState(), WebHive.STONE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(), bone,
			ReefBlocks.VEIN.defaultBlockState(), ReefBlocks.VEIN.defaultBlockState().setValue(ReefBlocks.Vein.LIT, true), ReefBlocks.LIVING_BLACK.defaultBlockState(),
			ReefBlocks.STAR.defaultBlockState(), Blocks.BEDROCK.defaultBlockState(), bone.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), ReefWorld.BONE.defaultBlockState(), Blocks.CALCITE.defaultBlockState(),
			Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState()};
	}

	/** Makes the whole of {@code chunk}, and says what biome it has. */
	void fill(ChunkAccess chunk, BiomeResolver biomes) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), low = chunk.getMinY(), high = chunk.getMaxY();
		BlockState[] states = states();
		LevelChunkSection[] sections = chunk.getSections();
		List<ReefShape.Beast> beasts = this.shape.beasts(x0, z0);
		byte[] column = new byte[ReefShape.HEIGHT];
		for (LevelChunkSection section : sections) {
			section.acquire();
		}
		try {
			for (int i = 0; i < 256; i++) {
				int x = i & 15, z = i >> 4;
				this.shape.column(x0 + x, z0 + z, beasts, column);
				for (int j = 0; j < column.length; j++) {
					int y = ReefShape.BOTTOM + j;
					if (column[j] != ReefShape.AIR && y >= low && y <= high) {
						sections[y - low >> 4].setBlockState(x, y & 15, z, states[column[j]], false);
					}
				}
			}
			for (int s = 0; s < sections.length; s++) {
				sections[s].fillBiomesFromNoise(biomes, x0 >> 2, chunk.getMinSectionY() + s << 2, z0 >> 2);
			}
		} finally {
			for (LevelChunkSection section : sections) {
				section.recalcBlockCounts();
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
	}

	/** What lies in the skulls. */
	void hoards(WorldGenLevel level, ChunkAccess chunk) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		for (ReefShape.Beast beast : this.shape.beasts(x0, z0)) {
			int[] at = beast.hoard();
			if (at[0] >> 4 == x0 >> 4 && at[2] >> 4 == z0 >> 4) {
				BlockPos pos = new BlockPos(at[0], at[1], at[2]);
				level.setBlock(pos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
				RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(this.seed ^ pos.asLong()), pos, SKULL_LOOT);
			}
		}
	}
}

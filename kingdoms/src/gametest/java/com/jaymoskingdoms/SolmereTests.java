package com.jaymoskingdoms;

import com.jaymoskingdoms.wild.Wild;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * Game tests for the Solmeri's world (Powers' {@code jaymospowers:solmere}) as its generator makes it: the carved ring of sea
 * round the homeland, the wild islands past it, the tower on its own, and the beasts hardier there than at home.
 */
public final class SolmereTests {
	private static final ResourceKey<Level> SOLMERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));
	/** The middle of the ring; the tower's island's; the chunk the tower starts in. */
	private static final int RING_X = -112, RING_Z = 88, TOWER_X = 200, TOWER_Z = -1304, CHUNK_X = 12, CHUNK_Z = -82;
	/** The ring's sea is read this far from the middle, the wild islands from here to there, at this many bearings. */
	private static final int RING_AT = 1420, WILD_FROM = 2400, WILD_TO = 5600, WILD_STEP = 400, BEARINGS = 24;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerLevel world(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel().getServer().getLevel(SOLMERE);
		check(helper, level != null, "there is no jaymospowers:solmere");
		return level;
	}

	/** The ground's top block, or the sea's bed. */
	private static int bed(final ServerLevel level, final double x, final double z) {
		return level.getChunkSource().getGenerator().getFirstOccupiedHeight((int)Math.round(x), (int)Math.round(z), Heightmap.Types.OCEAN_FLOOR_WG, level,
			level.getChunkSource().randomState());
	}

	@GameTest(maxTicks = 400)
	public void aRingOfSeaThenWildIslands(final GameTestHelper helper) {
		final ServerLevel level = world(helper);
		final ChunkGenerator generator = level.getChunkSource().getGenerator();
		final int sea = generator.getSeaLevel() - 1;
		int land = 0, read = 0, highest = Integer.MIN_VALUE;
		for (int b = 0; b < BEARINGS; b++) {
			final double turn = Math.PI * 2.0 * b / BEARINGS, dx = Math.cos(turn), dz = Math.sin(turn);
			final double rx = RING_X + dx * RING_AT, rz = RING_Z + dz * RING_AT;
			if (Math.hypot(rx - TOWER_X, rz - TOWER_Z) > 200) {
				final int ring = bed(level, rx, rz);
				check(helper, ring < sea, "the ring of sea is dry at %s, %s: ground at %s", (int)rx, (int)rz, ring);
			}
			for (int r = WILD_FROM; r <= WILD_TO; r += WILD_STEP) {
				final int h = bed(level, RING_X + dx * r, RING_Z + dz * r);
				read++;
				land += h > sea ? 1 : 0;
				highest = Math.max(highest, h);
			}
		}
		JaymosKingdoms.LOGGER.info("Solmere: {} of {} wild columns are land, the highest at {}", land, read, highest);
		check(helper, land > read / 4 && land < read * 3 / 4, "%s of %s columns of the wild country are land", land, read);
		helper.succeed();
	}

	@GameTest(maxTicks = 1200)
	public void theTowerStandsOnItsIsland(final GameTestHelper helper) {
		final ServerLevel level = world(helper);
		final int sea = level.getChunkSource().getGenerator().getSeaLevel() - 1;
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (int x = -88; x <= 88; x += 8) {
			for (int z = -88; z <= 88; z += 8) {
				if (x * x + z * z <= 88 * 88) {
					final int h = bed(level, TOWER_X + x, TOWER_Z + z);
					low = Math.min(low, h);
					high = Math.max(high, h);
				}
			}
		}
		JaymosKingdoms.LOGGER.info("Solmere: the tower's island runs from {} to {}, the sea at {}", low, high, sea);
		// (the test world makes no structures of its own)
		final var registries = level.registryAccess();
		final Identifier id = JaymosKingdoms.id("light_tower");
		final var structure = registries.lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, id));
		final var generator = level.getChunkSource().getGenerator();
		final var random = level.getChunkSource().randomState();
		final var start = structure.value().generate(structure, SOLMERE, registries, generator, generator.getBiomeSource(),
			random.createClimateSampler(SamplerContext.EMPTY_UNCACHED), random, level.getServer().getStructureTemplateManager(), 0L, new ChunkPos(CHUNK_X, CHUNK_Z), 0, level,
			structure.value().biomes()::contains);
		check(helper, start.isValid() && start.getPieces().size() == 16, "the tower doesn't stand; the island runs from %s to %s", low, high);
		final var set = registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, id)).value();
		check(helper, set.placement().isStructureChunk(null, CHUNK_X, CHUNK_Z) && !set.placement().isStructureChunk(null, CHUNK_X + 1, CHUNK_Z),
			"the tower's set puts it somewhere else");
		check(helper, low > sea, "the tower's island is under water in places: %s", low);
		check(helper, high < sea + 11, "the island rises into the tower's lowest platforms: %s", high);
		helper.succeed();
	}

	@GameTest
	public void beastsAreHardierThere(final GameTestHelper helper) {
		final ServerLevel level = world(helper), home = helper.getLevel();
		final var there = Wild.GRIZZLY.create(level, EntitySpawnReason.NATURAL);
		final var here = Wild.GRIZZLY.create(home, EntitySpawnReason.NATURAL);
		there.finalizeSpawn(level, home.getCurrentDifficultyAt(helper.absolutePos(BlockPos.ZERO)), EntitySpawnReason.NATURAL, null);
		here.finalizeSpawn(home, home.getCurrentDifficultyAt(helper.absolutePos(BlockPos.ZERO)), EntitySpawnReason.NATURAL, null);
		check(helper, there.getMaxHealth() >= here.getMaxHealth() * 1.9F && there.getHealth() == there.getMaxHealth(),
			"a grizzly there has %s health, at home %s", there.getMaxHealth(), here.getMaxHealth());
		check(helper, there.getAttributeValue(Attributes.ATTACK_DAMAGE) > here.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.4,
			"it hits for %s there, %s at home", there.getAttributeValue(Attributes.ATTACK_DAMAGE), here.getAttributeValue(Attributes.ATTACK_DAMAGE));
		there.discard();
		here.discard();
		helper.succeed();
	}
}

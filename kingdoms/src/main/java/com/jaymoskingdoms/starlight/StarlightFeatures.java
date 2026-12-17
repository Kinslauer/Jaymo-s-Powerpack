package com.jaymoskingdoms.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Starlight's own worldgen shapes, rewritten from upstream's features as 26.3 features (their placement and where they
 * go are in {@code tools/gen_starlight.py}):
 * <ul>
 * <li>{@code starlight/spike} ({@link Spike}): a tall cone of stone or ice with smaller leaning cones about its foot, as
 * upstream's spike (the stone spikes of the forests and grim shore, the ice spikes of the icy sea).</li>
 * <li>{@code starlight/glacite} ({@link Glacite}): a crystal shaft of glacite (thinning to packed ice at its far end) from a
 * cave's air to the rock across it, as upstream.</li>
 * <li>{@code starlight/ashen_snow} ({@link AshenSnow}): drifts of ashen snow, one to four layers deep, on the cave floors
 * under the permafrost.</li>
 * <li>{@code starlight/dead_lunar_tree} ({@link DeadLunarTree}) and {@code starlight/starlight_crystal}
 * ({@link StarlightCrystal}): the Crystallized Desert's bare trees and crystal spires.</li>
 * <li>{@code starlight/block_patch} ({@link BlockPatch}): the crystal caves' patches of crystal moss.</li>
 * <li>{@code starlight/noise_choice} ({@link NoiseChoice}): one feature or another by a broad noise (the scrubland's
 * groves).</li>
 * <li>{@code starlight/pillar} ({@link Pillar}): the monoliths of the scrubland and the mushroom isles.</li>
 * <li>{@code starlight/swamp_water} ({@link SwampWater}): the Dark Swamp's pools, sunk one block into its ground.</li>
 * <li>{@code starlight/bouldershroom} ({@link Bouldershroom}): a huge bouldershroom grown out from a cave's rock.</li>
 * <li>{@code starlight/stellagmite} ({@link Stellagmite}): a leaning spire of stellagmite, molten at its heart.</li>
 * </ul>
 */
public final class StarlightFeatures {
	private StarlightFeatures() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/spike"), Spike.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/glacite"), Glacite.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/ashen_snow"), AshenSnow.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/dead_lunar_tree"), DeadLunarTree.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/starlight_crystal"), StarlightCrystal.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/block_patch"), BlockPatch.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/noise_choice"), NoiseChoice.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/pillar"), Pillar.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/swamp_water"), SwampWater.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/bouldershroom"), Bouldershroom.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/stellagmite"), Stellagmite.CODEC);
	}

	/**
	 * Upstream's swamp water: across the chunk, wherever a broad noise is high, the top block of the Dark Swamp's ground turns to
	 * water if it is earth (or water already) on all four sides and below, with air above; so the swamp is dotted with shallow
	 * pools and channels.
	 */
	public record SwampWater() implements Feature {
		public static final MapCodec<SwampWater> CODEC = MapCodec.unit(SwampWater::new);
		static final ResourceKey<Biome> DARK_SWAMP = ResourceKey.create(Registries.BIOME,
			JaymosKingdoms.id("dark_swamp"));
		/** The noise's scale (blocks to one unit) and the level over which there is water, as upstream. */
		static final double SCALE = 20.0D, LEVEL = -0.1D;
		private static volatile long seed;
		private static volatile SimplexNoise noise;

		@Override
		public MapCodec<SwampWater> codec() {
			return CODEC;
		}

		private static SimplexNoise noise(long worldSeed) {
			SimplexNoise n = noise;
			if (n == null || seed != worldSeed) {
				n = new SimplexNoise(new LegacyRandomSource(worldSeed));
				noise = n;
				seed = worldSeed;
			}
			return n;
		}

		private static boolean earthOrWater(BlockState state) {
			return state.is(BlockTags.DIRT) || state.is(Blocks.WATER);
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			SimplexNoise n = noise(level.getSeed());
			int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int x = x0; x < x0 + 16; x++) {
				for (int z = z0; z < z0 + 16; z++) {
					if (n.get(x / SCALE, z / SCALE) <= LEVEL) {
						continue;
					}
					pos.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
					if (level.getBlockState(pos.above()).isAir() && level.getBlockState(pos).is(BlockTags.DIRT)
						&& earthOrWater(level.getBlockState(pos.below())) && earthOrWater(level.getBlockState(pos.east()))
						&& earthOrWater(level.getBlockState(pos.west())) && earthOrWater(level.getBlockState(pos.north()))
						&& earthOrWater(level.getBlockState(pos.south())) && level.getBiome(pos).is(DARK_SWAMP)) {
						level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			return true;
		}
	}

	/**
	 * Upstream's bouldershroom feature: where the spot is open and a face of rock (not a huge mushroom) borders it, a huge
	 * bouldershroom grows out from one such face, picked at random.
	 */
	public record Bouldershroom() implements Feature {
		public static final MapCodec<Bouldershroom> CODEC = MapCodec.unit(Bouldershroom::new);

		@Override
		public MapCodec<Bouldershroom> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			List<Direction> faces = new ArrayList<>();
			for (Direction d : Direction.values()) {
				BlockPos on = origin.relative(d.getOpposite());
				BlockState onState = level.getBlockState(on);
				if (onState.isFaceSturdy(level, on, d) && !(onState.getBlock() instanceof HugeMushroomBlock)) {
					faces.add(d);
				}
			}
			return !faces.isEmpty() && BouldershroomBlock.grow(level, random, origin, faces.get(random.nextInt(faces.size())));
		}
	}

	/**
	 * Upstream's stellagmite: a cone 1.5 to 2.5 blocks wide at its foot and 10 to 13 tall, leaning up to 20 degrees at any
	 * heading, of stellagmite over air, plants and the Starlight's stone; molten stellagmite at its core (and now and then
	 * elsewhere).
	 */
	public record Stellagmite() implements Feature {
		public static final MapCodec<Stellagmite> CODEC = MapCodec.unit(Stellagmite::new);
		/** The cone's size, lean, how deep its molten core runs (of 1, foot's edge to tip) and how often molten shows elsewhere. */
		static final float RADIUS = 1.5F, HEIGHT = 10.0F, HEIGHT_SPREAD = 3.0F, CORE = 0.8F, SPECKS = 0.15F;
		static final int LEAN = 20, HEADINGS = 360;

		@Override
		public MapCodec<Stellagmite> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			float radius = RADIUS + random.nextFloat(), height = HEIGHT + random.nextFloat() * HEIGHT_SPREAD;
			Quaternionf turn = new Quaternionf().rotateX((random.nextInt(2 * LEAN) - LEAN) * Mth.DEG_TO_RAD)
				.rotateY(random.nextInt(HEADINGS) * Mth.DEG_TO_RAD);
			Block cool = BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("stellagmite"));
			Block molten = BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("molten_stellagmite"));
			int reach = Mth.ceil(Math.max(radius, height));
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -reach; x <= reach; x++) {
				for (int y = -reach; y <= reach; y++) {
					for (int z = -reach; z <= reach; z++) {
						Vector3f p = new Vector3f(x, y, z).rotate(turn);
						if (p.y < 0 || p.y > height) {
							continue;
						}
						float across = Mth.sqrt(p.x * p.x + p.z * p.z);
						if (across > radius * (1.0F - p.y / height)) {
							continue;
						}
						// upstream's value: 0 at the foot's centre, 1 at the cone's skin
						float value = (radius / height * p.y + across) / radius;
						if (value >= 1.0F) {
							continue;
						}
						at.setWithOffset(origin, x, y, z);
						if (!level.isOutsideBuildHeight(at)) {
							setIfFree(level, at, (value <= CORE || random.nextFloat() <= SPECKS ? molten : cool).defaultBlockState(), true);
						}
					}
				}
			}
			return true;
		}
	}

	/** Sets a block where there is air or something that gives way (grass, snow), or the Starlight's own stone. */
	static void setIfFree(WorldGenLevel level, BlockPos pos, BlockState state, boolean overStone) {
		BlockState there = level.getBlockState(pos);
		if (there.isAir() || there.canBeReplaced() || overStone && there.is(Starlight.BASE_STONE)) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
		}
	}

	/** A whole number from {@code [min, max]} (both kept). */
	static int between(RandomSource random, List<Integer> range) {
		return range.get(0) + random.nextInt(range.get(1) - range.get(0) + 1);
	}

	/**
	 * Upstream's spike: one upright cone ({@code radius} wide at its foot, {@code height} tall) and {@code minor_count} smaller
	 * cones leaning out from the same foot, 20 to 70 degrees off upright at any heading. It is made of {@code block}, with
	 * {@code rare_block} now and then (one in {@code rare_odds}), over air, plants and the Starlight's stone.
	 */
	public record Spike(Block block, Block rareBlock, int rareOdds, List<Integer> height, List<Integer> radius, List<Integer> minorCount,
		List<Integer> minorHeight, List<Integer> minorRadius) implements Feature {
		public static final MapCodec<Spike> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Spike::block),
			BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("rare_block", Blocks.AIR).forGetter(Spike::rareBlock),
			Codec.INT.optionalFieldOf("rare_odds", 0).forGetter(Spike::rareOdds),
			Codec.INT.listOf().fieldOf("height").forGetter(Spike::height),
			Codec.INT.listOf().fieldOf("radius").forGetter(Spike::radius),
			Codec.INT.listOf().fieldOf("minor_count").forGetter(Spike::minorCount),
			Codec.INT.listOf().fieldOf("minor_height").forGetter(Spike::minorHeight),
			Codec.INT.listOf().fieldOf("minor_radius").forGetter(Spike::minorRadius)).apply(i, Spike::new));
		/** How far a lesser cone leans from upright, in degrees, as upstream. */
		static final int LEAN_MIN = 20, LEAN_MAX = 70;

		@Override
		public MapCodec<Spike> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			List<Cone> cones = new ArrayList<>();
			int minors = between(random, this.minorCount);
			for (int i = 0; i < minors; i++) {
				float lean = LEAN_MIN + random.nextInt(LEAN_MAX - LEAN_MIN);
				float heading = random.nextFloat() * 360.0F;
				cones.add(new Cone(between(random, this.minorRadius), between(random, this.minorHeight),
					new Quaternionf().rotateX(lean * Mth.DEG_TO_RAD).rotateY(heading * Mth.DEG_TO_RAD)));
			}
			cones.add(new Cone(between(random, this.radius), between(random, this.height), null));
			int reach = Cone.reach(cones);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -reach; x <= reach; x++) {
				for (int y = -reach; y <= reach; y++) {
					for (int z = -reach; z <= reach; z++) {
						if (!Cone.inAny(cones, x, y, z)) {
							continue;
						}
						at.setWithOffset(origin, x, y, z);
						if (level.isOutsideBuildHeight(at)) {
							continue;
						}
						Block made = this.rareOdds > 0 && this.rareBlock != Blocks.AIR && random.nextInt(this.rareOdds) == 0 ? this.rareBlock : this.block;
						setIfFree(level, at, made.defaultBlockState(), true);
					}
				}
			}
			return true;
		}
	}

	/** A cone standing on its foot at the origin ({@code radius} wide there, {@code height} tall), turned by {@code turn} (or upright). */
	record Cone(float radius, float height, Quaternionf turn) {
		boolean holds(float x, float y, float z) {
			Vector3f p = new Vector3f(x, y, z);
			if (this.turn != null) {
				p.rotate(this.turn);
			}
			if (p.y < 0 || p.y > this.height) {
				return false;
			}
			float across = Mth.sqrt(p.x * p.x + p.z * p.z);
			return across <= this.radius * (1.0F - p.y / this.height);
		}

		/** How far from the origin any of {@code cones} reaches, in whole blocks. */
		static int reach(List<Cone> cones) {
			float reach = 0;
			for (Cone cone : cones) {
				reach = Math.max(reach, Math.max(cone.radius, cone.height));
			}
			return Mth.ceil(reach);
		}

		static boolean inAny(List<Cone> cones, int x, int y, int z) {
			for (Cone cone : cones) {
				if (cone.holds(x, y, z)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Upstream's glacite: from a cave's air, a line 8 to 10 blocks out on each axis; where it meets rock at least 12 blocks
	 * away, a thick shaft of glacite is laid along it, turning to packed ice more often the further it gets.
	 */
	public record Glacite() implements Feature {
		public static final MapCodec<Glacite> CODEC = MapCodec.unit(Glacite::new);
		static final int REACH_MIN = 8, REACH_MAX = 10, LENGTH_MIN = 12;
		/** How thick the shaft is (squared distance from its line), and how often it spills a block out at a side. */
		static final double THICKNESS = 1.5;
		static final int SPILL_ODDS = 5;
		static final float ICE_SHARE = 0.6F;
		/** The step the line is walked in, in blocks. */
		static final double STEP = 0.25;

		@Override
		public MapCodec<Glacite> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
			BlockPos aim = pos.offset(reach(random), reach(random), reach(random));
			BlockPos to = firstSolid(level, pos, aim);
			if (to == null || pos.distSqr(to) < LENGTH_MIN * LENGTH_MIN) {
				return false;
			}
			Vec3 a = Vec3.atLowerCornerOf(pos), b = Vec3.atLowerCornerOf(to);
			double length = pos.distSqr(to);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = Math.min(pos.getX(), to.getX()); x <= Math.max(pos.getX(), to.getX()); x++) {
				for (int y = Math.min(pos.getY(), to.getY()); y <= Math.max(pos.getY(), to.getY()); y++) {
					for (int z = Math.min(pos.getZ(), to.getZ()); z <= Math.max(pos.getZ(), to.getZ()); z++) {
						if (lineDistSqr(a, b, new Vec3(x, y, z)) >= THICKNESS) {
							continue;
						}
						at.set(x, y, z);
						float iceChance = Mth.sqrt((float) (at.distSqr(pos) / length)) * ICE_SHARE;
						lay(level, at, random, iceChance);
						for (Direction side : Direction.values()) {
							if (random.nextInt(SPILL_ODDS) == 0) {
								lay(level, at.relative(side), random, iceChance);
							}
						}
					}
				}
			}
			return true;
		}

		private static int reach(RandomSource random) {
			int n = REACH_MIN + random.nextInt(REACH_MAX - REACH_MIN);
			return random.nextBoolean() ? -n : n;
		}

		private static void lay(WorldGenLevel level, BlockPos at, RandomSource random, float iceChance) {
			if (level.getBlockState(at).isAir()) {
				level.setBlock(at, (random.nextFloat() < iceChance ? Blocks.PACKED_ICE : Starlight.GLACITE).defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		/** The first block with a collision shape on the line from {@code from} to {@code to}, or null. */
		private static BlockPos firstSolid(WorldGenLevel level, BlockPos from, BlockPos to) {
			Vec3 a = Vec3.atCenterOf(from), b = Vec3.atCenterOf(to);
			double length = a.distanceTo(b);
			for (double d = STEP; d <= length; d += STEP) {
				BlockPos at = BlockPos.containing(a.lerp(b, d / length));
				if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
					return at;
				}
			}
			return null;
		}

		/** The squared distance from {@code p} to the line through {@code a} and {@code b}. */
		private static double lineDistSqr(Vec3 a, Vec3 b, Vec3 p) {
			Vec3 ab = b.subtract(a);
			return ab.cross(p.subtract(a)).lengthSqr() / ab.lengthSqr();
		}
	}

	/** Upstream's ashen snow: on bare Starlight stone around the spot, half the free spots get one to four layers of it. */
	public record AshenSnow() implements Feature {
		public static final MapCodec<AshenSnow> CODEC = MapCodec.unit(AshenSnow::new);
		static final int RADIUS = 4, DEPTH = 2, MAX_LAYERS = 4;

		@Override
		public MapCodec<AshenSnow> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -RADIUS; x <= RADIUS; x++) {
				for (int y = -DEPTH; y <= DEPTH; y++) {
					for (int z = -RADIUS; z <= RADIUS; z++) {
						if (x * x + z * z > RADIUS * RADIUS) {
							continue;
						}
						at.setWithOffset(pos, x, y, z);
						if (level.getBlockState(at).is(Starlight.BASE_STONE) && level.getBlockState(at.above()).isAir() && random.nextBoolean()) {
							level.setBlock(at.above(), Starlight.ASHEN_SNOW.defaultBlockState()
								.setValue(SnowLayerBlock.LAYERS, 1 + random.nextInt(MAX_LAYERS)), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			return true;
		}
	}

	/**
	 * Upstream's dead lunar tree, the Crystallized Desert's bare tree: a leaning trunk 10 to 14 tall with a ring of three to
	 * five branches climbing out from its top and another from three quarters up, all of dead lunar log with now and then a
	 * red or blue crystallized one. It stands only where every block of it is free (air or water).
	 */
	public record DeadLunarTree() implements Feature {
		public static final MapCodec<DeadLunarTree> CODEC = MapCodec.unit(DeadLunarTree::new);
		static final int LEAN = 2, TRUNK_MIN = 10, TRUNK_MAX = 14, BRANCHES_MIN = 3, BRANCHES_MAX = 5, BRANCH_MIN = 5, BRANCH_MAX = 7;
		/** How steeply a branch climbs, in degrees; the odds of a crystallized log (one each of red and blue in this many). */
		static final float BRANCH_PITCH = 40.0F;
		static final int CRYSTAL_ODDS = 12;
		static final float BRANCH_AT = 0.75F;

		@Override
		public MapCodec<DeadLunarTree> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			List<BlockPos> logs = new ArrayList<>();
			BlockPos top = origin.offset(random.nextInt(LEAN * 2 + 1) - LEAN, TRUNK_MIN + random.nextInt(TRUNK_MAX - TRUNK_MIN + 1),
				random.nextInt(LEAN * 2 + 1) - LEAN);
			line(origin, top, logs);
			branches(top, random, logs);
			branches(BlockPos.containing(Vec3.atLowerCornerOf(origin).lerp(Vec3.atLowerCornerOf(top), BRANCH_AT)), random, logs);
			for (BlockPos at : logs) {
				BlockState there = level.getBlockState(at);
				if (level.isOutsideBuildHeight(at) || !there.isAir() && !there.is(Blocks.WATER)) {
					return false;
				}
			}
			for (BlockPos at : logs) {
				int roll = random.nextInt(CRYSTAL_ODDS);
				Block log = roll == 0 ? Starlight.RED_CRYSTALLIZED_LUNAR_LOG : roll == 1 ? Starlight.BLUE_CRYSTALLIZED_LUNAR_LOG : Starlight.DEAD_LUNAR_LOG;
				level.setBlock(at, log.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			return true;
		}

		private static void branches(BlockPos from, RandomSource random, List<BlockPos> logs) {
			int count = BRANCHES_MIN + random.nextInt(BRANCHES_MAX - BRANCHES_MIN + 1);
			int length = BRANCH_MIN + random.nextInt(BRANCH_MAX - BRANCH_MIN + 1);
			float pitch = BRANCH_PITCH * Mth.DEG_TO_RAD;
			for (int i = 0; i < count; i++) {
				float yaw = 360.0F / count * i * Mth.DEG_TO_RAD;
				BlockPos end = from.offset(Math.round(length * Mth.cos(pitch) * Mth.cos(yaw)), Math.round(length * Mth.sin(pitch)),
					Math.round(length * Mth.cos(pitch) * Mth.sin(yaw)));
				line(from, end, logs);
			}
		}
	}

	/** The blocks on a straight line from {@code a} to {@code b} (both kept), one a step. */
	static void line(BlockPos a, BlockPos b, List<BlockPos> into) {
		int steps = Math.max(Math.abs(b.getX() - a.getX()), Math.max(Math.abs(b.getY() - a.getY()), Math.abs(b.getZ() - a.getZ())));
		for (int i = 0; i <= steps; i++) {
			float t = steps == 0 ? 0.0F : (float) i / steps;
			BlockPos at = new BlockPos(Math.round(Mth.lerp(t, a.getX(), b.getX())), Math.round(Mth.lerp(t, a.getY(), b.getY())),
				Math.round(Mth.lerp(t, a.getZ(), b.getZ())));
			if (!into.contains(at)) {
				into.add(at);
			}
		}
	}

	/**
	 * Upstream's starlight crystal: a spire of red or blue starlight crystal (one tall cone, with three to six leaning ones
	 * about its foot), then all around it crystal clusters (some blooming) grown on its faces, now and then a crystalfleur
	 * vine, clusters and crystalfleurs on the ground, and crystal moss carpet on bare stone.
	 */
	public record StarlightCrystal() implements Feature {
		public static final MapCodec<StarlightCrystal> CODEC = MapCodec.unit(StarlightCrystal::new);
		static final int MINOR_MIN = 3, MINOR_MAX = 6, LEAN_MIN = 40, LEAN_MAX = 60;
		static final float MINOR_RADIUS = 1.5F, MINOR_HEIGHT = 10.0F, MINOR_HEIGHT_SPREAD = 3.0F, RADIUS = 2.0F, HEIGHT = 16.0F, HEIGHT_SPREAD = 5.0F;
		/** The ring decorated around the spire (radius and height), and the odds of each decoration, as upstream. */
		static final int RING = 5, RING_HEIGHT = 4, CLUSTER_ODDS = 4, VINE_ODDS = 10, BLOOMING_ODDS = 3, FLOWER_ODDS = 12;

		@Override
		public MapCodec<StarlightCrystal> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			boolean red = random.nextBoolean();
			Block crystal = red ? Starlight.RED_STARLIGHT_CRYSTAL_BLOCK : Starlight.BLUE_STARLIGHT_CRYSTAL_BLOCK;
			Block carpet = red ? Starlight.RED_CRYSTAL_MOSS_CARPET : Starlight.BLUE_CRYSTAL_MOSS_CARPET;
			Block cluster = red ? Starlight.RED_STARLIGHT_CRYSTAL_CLUSTER : Starlight.BLUE_STARLIGHT_CRYSTAL_CLUSTER;
			Block blooming = red ? Starlight.BLOOMING_RED_STARLIGHT_CRYSTAL_CLUSTER : Starlight.BLOOMING_BLUE_STARLIGHT_CRYSTAL_CLUSTER;
			Block vine = red ? Starlight.RED_CRYSTALFLEUR_VINE : Starlight.BLUE_CRYSTALFLEUR_VINE;
			List<Cone> cones = new ArrayList<>();
			int minors = MINOR_MIN + random.nextInt(MINOR_MAX - MINOR_MIN + 1);
			if (minors == 4 && random.nextBoolean()) {
				minors = 3;
			}
			for (int i = 0; i < minors; i++) {
				float lean = LEAN_MIN + random.nextInt(LEAN_MAX - LEAN_MIN);
				cones.add(new Cone(MINOR_RADIUS + random.nextFloat(), MINOR_HEIGHT + random.nextFloat() * MINOR_HEIGHT_SPREAD,
					new Quaternionf().rotateY(360.0F / minors * i * Mth.DEG_TO_RAD).rotateX(lean * Mth.DEG_TO_RAD)));
			}
			cones.add(new Cone(RADIUS + random.nextFloat(), HEIGHT + random.nextFloat() * HEIGHT_SPREAD, null));
			int reach = Cone.reach(cones);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -reach; x <= reach; x++) {
				for (int y = -reach; y <= reach; y++) {
					for (int z = -reach; z <= reach; z++) {
						at.setWithOffset(origin, x, y, z);
						if (Cone.inAny(cones, x, y, z) && !level.isOutsideBuildHeight(at)) {
							setIfFree(level, at, crystal.defaultBlockState(), false);
						}
					}
				}
			}
			for (int x = -RING; x <= RING; x++) {
				for (int y = -RING_HEIGHT; y <= RING_HEIGHT; y++) {
					for (int z = -RING; z <= RING; z++) {
						at.setWithOffset(origin, x, y, z);
						if (x * x + z * z >= RING * RING || level.isOutsideBuildHeight(at)) {
							continue;
						}
						if (!random.nextBoolean()) {
							if (level.getBlockState(at.below()).is(Starlight.BASE_STONE)) {
								setIfEmpty(level, at, carpet.defaultBlockState());
							}
							continue;
						}
						if (random.nextInt(CLUSTER_ODDS) != 0) {
							continue;
						}
						List<Direction> onCrystal = new ArrayList<>();
						for (Direction side : Direction.values()) {
							if (level.getBlockState(at.relative(side)).is(crystal)) {
								onCrystal.add(side);
							}
						}
						if (!onCrystal.isEmpty()) {
							if (random.nextInt(VINE_ODDS) == 0) {
								BlockState vines = vine.defaultBlockState();
								boolean any = false;
								for (Direction side : Direction.values()) {
									boolean face = onCrystal.contains(side) && random.nextBoolean();
									vines = vines.setValue(MultifaceBlock.getFaceProperty(side), face);
									any |= face;
								}
								if (any) {
									setIfEmpty(level, at, vines);
								}
							} else {
								Direction facing = onCrystal.get(random.nextInt(onCrystal.size())).getOpposite();
								setIfEmpty(level, at, (random.nextInt(BLOOMING_ODDS) == 0 ? blooming : cluster).defaultBlockState()
									.setValue(AmethystClusterBlock.FACING, facing));
							}
						}
						if (level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
							Block flower = random.nextBoolean() ? Starlight.RED_CRYSTALFLEUR : Starlight.BLUE_CRYSTALFLEUR;
							if (random.nextInt(FLOWER_ODDS) == 0 && flower.defaultBlockState().canSurvive(level, at)) {
								setIfEmpty(level, at, flower.defaultBlockState());
							} else {
								boolean redOne = random.nextBoolean();
								boolean bloom = random.nextInt(BLOOMING_ODDS) == 0;
								Block ground = redOne ? (bloom ? Starlight.BLOOMING_RED_STARLIGHT_CRYSTAL_CLUSTER : Starlight.RED_STARLIGHT_CRYSTAL_CLUSTER)
									: (bloom ? Starlight.BLOOMING_BLUE_STARLIGHT_CRYSTAL_CLUSTER : Starlight.BLUE_STARLIGHT_CRYSTAL_CLUSTER);
								setIfEmpty(level, at, ground.defaultBlockState());
							}
						}
					}
				}
			}
			return true;
		}
	}

	/** Sets a block where there is only air. */
	static void setIfEmpty(WorldGenLevel level, BlockPos pos, BlockState state) {
		if (level.getBlockState(pos).isAir()) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * Upstream's block patch: a rough ball of {@code block}, {@code size} blocks out (squashed to about half as tall), laid over
	 * whatever is in {@code replaceable} (the crystal moss patches of the crystal caves, on floors and ceilings).
	 */
	public record BlockPatch(Block block, TagKey<Block> replaceable, List<Integer> size) implements Feature {
		public static final MapCodec<BlockPatch> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(BlockPatch::block),
			TagKey.codec(Registries.BLOCK).fieldOf("replaceable").forGetter(BlockPatch::replaceable),
			Codec.INT.listOf().fieldOf("size").forGetter(BlockPatch::size)).apply(i, BlockPatch::new));
		static final float SQUASH = 1.8F;

		@Override
		public MapCodec<BlockPatch> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int size = between(random, this.size);
			int tall = (int) (size / SQUASH);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -size; x <= size; x++) {
				for (int y = -tall; y <= tall; y++) {
					for (int z = -size; z <= size; z++) {
						float rx = size + random.nextInt(3) - 1, ry = size + random.nextInt(3) - 1, rz = size + random.nextInt(3) - 1;
						if (x * x / (rx * rx) + y * y / (ry * ry) + z * z / (rz * rz) > 1.0F) {
							continue;
						}
						at.setWithOffset(origin, x, y, z);
						if (!level.isOutsideBuildHeight(at) && level.getBlockState(at).is(this.replaceable)) {
							level.setBlock(at, this.block.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			return true;
		}
	}

	/**
	 * Upstream's noise selector: places {@code feature_true} where a broad, slow noise over the ground is above
	 * {@code noise_level}, else {@code feature_false} (the Glimmer Scrubland's groves of small trees and stretches of big ones).
	 */
	public record NoiseChoice(double noiseScale, double noiseLevel, ResourceKey<Feature> featureTrue, ResourceKey<Feature> featureFalse)
		implements Feature {
		public static final MapCodec<NoiseChoice> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.DOUBLE.fieldOf("noise_scale").forGetter(NoiseChoice::noiseScale),
			Codec.DOUBLE.fieldOf("noise_level").forGetter(NoiseChoice::noiseLevel),
			ResourceKey.codec(Registries.FEATURE).fieldOf("feature_true").forGetter(NoiseChoice::featureTrue),
			ResourceKey.codec(Registries.FEATURE).fieldOf("feature_false").forGetter(NoiseChoice::featureFalse)).apply(i, NoiseChoice::new));
		private static final SimplexNoise NOISE = new SimplexNoise(new LegacyRandomSource(0x57A7L));

		@Override
		public MapCodec<NoiseChoice> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			double value = NOISE.get(origin.getX() * this.noiseScale, origin.getZ() * this.noiseScale);
			ResourceKey<Feature> chosen = value > this.noiseLevel ? this.featureTrue : this.featureFalse;
			return level.registryAccess().lookupOrThrow(Registries.FEATURE).get(chosen)
				.map(holder -> holder.value().place(level, generator, random, origin)).orElse(false);
		}
	}

	/**
	 * Upstream's pillar: a monolith, a round column {@code radius} wide and {@code height} tall leaning {@code lean} degrees at
	 * any heading, of {@code block} with {@code rare_block} now and then (one in {@code rare_odds}), rough with a few blocks
	 * standing out of its sides.
	 */
	public record Pillar(Block block, Block rareBlock, int rareOdds, List<Integer> height, List<Integer> radius, List<Integer> lean)
		implements Feature {
		public static final MapCodec<Pillar> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Pillar::block),
			BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("rare_block", Blocks.AIR).forGetter(Pillar::rareBlock),
			Codec.INT.optionalFieldOf("rare_odds", 0).forGetter(Pillar::rareOdds),
			Codec.INT.listOf().fieldOf("height").forGetter(Pillar::height),
			Codec.INT.listOf().fieldOf("radius").forGetter(Pillar::radius),
			Codec.INT.listOf().fieldOf("lean").forGetter(Pillar::lean)).apply(i, Pillar::new));
		/** How often a block stands out of a side, as upstream. */
		static final float ROUGH = 0.05F;

		@Override
		public MapCodec<Pillar> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int height = between(random, this.height), radius = between(random, this.radius);
			Quaternionf turn = new Quaternionf().rotateY(random.nextFloat() * 360.0F * Mth.DEG_TO_RAD)
				.rotateX(between(random, this.lean) * Mth.DEG_TO_RAD);
			int reach = Math.max(height, radius);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -reach; x <= reach; x++) {
				for (int y = -reach; y <= reach; y++) {
					for (int z = -reach; z <= reach; z++) {
						Vector3f p = new Vector3f(x, y, z).rotate(turn);
						if (p.y < 0 || p.y > height || p.x * p.x + p.z * p.z > radius * radius) {
							continue;
						}
						at.setWithOffset(origin, x, y, z);
						if (level.isOutsideBuildHeight(at)) {
							continue;
						}
						setIfEmpty(level, at, pick(random));
						for (Direction side : Direction.values()) {
							if (random.nextFloat() < ROUGH && !level.isOutsideBuildHeight(at.relative(side))) {
								setIfEmpty(level, at.relative(side), pick(random));
							}
						}
					}
				}
			}
			return true;
		}

		private BlockState pick(RandomSource random) {
			boolean rare = this.rareOdds > 0 && this.rareBlock != Blocks.AIR && random.nextInt(this.rareOdds) == 0;
			return (rare ? this.rareBlock : this.block).defaultBlockState();
		}
	}
}

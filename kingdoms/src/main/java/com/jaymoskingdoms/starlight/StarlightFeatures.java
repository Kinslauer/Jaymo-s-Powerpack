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
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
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
 * </ul>
 */
public final class StarlightFeatures {
	private StarlightFeatures() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/spike"), Spike.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/glacite"), Glacite.CODEC);
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("starlight/ashen_snow"), AshenSnow.CODEC);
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
			int reach = 0;
			for (Cone cone : cones) {
				reach = Math.max(reach, Math.max(cone.radius, cone.height));
			}
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = -reach; x <= reach; x++) {
				for (int y = -reach; y <= reach; y++) {
					for (int z = -reach; z <= reach; z++) {
						if (!inAny(cones, x, y, z)) {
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

		private static boolean inAny(List<Cone> cones, int x, int y, int z) {
			for (Cone cone : cones) {
				if (cone.holds(x, y, z)) {
					return true;
				}
			}
			return false;
		}

		/** A cone standing on its foot at the origin, turned by {@code turn} (or upright). */
		private record Cone(int radius, int height, Quaternionf turn) {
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
}

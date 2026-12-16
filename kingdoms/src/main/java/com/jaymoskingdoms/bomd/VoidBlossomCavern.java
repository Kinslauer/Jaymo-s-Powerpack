package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.phys.Vec3;

/**
 * The Void Blossom's cavern (Bosses of Mass Destruction's {@code VoidBlossomArenaStructureFeature} and
 * {@code VoidBlossomCavernPieceGenerator}; LGPL-3.0, miyo6032): a great round cave hollowed out at the bottom of the world
 * under the overworld's lands, its walls a shell of stone (deepslate below 0), ringed round its floor with leaning spikes of
 * amethyst cased in calcite and smooth basalt, moss on its floor and roof with cave vines hanging, spore blossoms under its
 * roof, and the sleeping Void Blossom ({@link VoidBlossomSummonBlock}) a little off its middle.
 *
 * <p>The cave is a sum of falling-off distances from five points near its middle (its height squashed by half), roughened by
 * a little noise; the old mod's ring of distances and thicknesses are kept. Unlike the old mod (whose points and
 * decorations were drawn from each chunk's own random, so a cave could disagree with itself across chunk edges), every
 * choice here comes from the structure's own seed and each block's place, so every chunk draws the same cave.
 */
public final class VoidBlossomCavern extends Structure {
	public static final MapCodec<VoidBlossomCavern> CODEC = simpleCodec(VoidBlossomCavern::new);
	public static StructureType<VoidBlossomCavern> TYPE;
	public static StructurePieceType PIECE;

	/** How far the cave reaches each way from its start (blocks) and how high from the bottom of the world. */
	static final int HALF = 32, HIGH = 32;
	/** Its piece's box: from three over the bottom to 67 over it (the old mod's). */
	static final int BOX_FROM = 3, BOX_TO = 67;
	/** The cave's middle over its start's reference (17 over it), and how the five points scatter from it. */
	static final int MIDDLE = 17, POINTS = 5;
	/** The thickness of its air and of its stone shell (the old mod's), and how much noise roughens them. */
	static final double D = POINTS / 4.0, AIR = 1.0 / Math.sqrt(25.2 + D), SHELL = 1.0 / Math.sqrt(30.2 + D), NOISE = 0.005;
	/** Nothing is changed this near the bottom of the world (its bedrock). */
	static final int KEEP_BOTTOM = 4;
	/** The leaning spikes: their base's radius, the floor they stand on (over the bottom), how far apart (blocks). */
	static final double SPIKE_BASE = 4.2;
	static final int SPIKE_FLOOR = 5;
	/** How many floor and roof places get moss, and spore blossoms, and how near they may be (cells of 8). */
	static final int FLOOR_ONE_IN = 80, ROOF_ONE_IN = 20, SPORES_ONE_IN = 20, ROOF_FROM = 18, SPORES_FROM = 20, SPORE_TRIES = 4;

	public VoidBlossomCavern(StructureSettings settings) {
		super(settings);
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("void_blossom_cavern"), () -> CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("void_blossom_cavern"), (StructurePieceType.ContextlessType) Piece::new);
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
		int x = context.chunkPos().getMinBlockX(), z = context.chunkPos().getMinBlockZ();
		int bottom = context.heightAccessor().getMinY();
		// it's placed by the lands over it (their biomes), and lies at the bottom of the world under them
		int ground = context.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
		long seed = context.random().nextLong();
		return Optional.of(new GenerationStub(new BlockPos(x, ground, z), builder -> builder.addPiece(new Piece(new BlockPos(x, bottom + BOX_FROM, z), seed))));
	}

	@Override
	public StructureType<?> type() {
		return TYPE;
	}

	/** A number from a seed and a place, the same each time. */
	static long hash(long seed, int x, int y, int z, int salt) {
		long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0xD6E8FEB86659FD93L);
		h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
		h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
		return h ^ (h >>> 33);
	}

	static int below(long seed, int x, int y, int z, int salt, int bound) {
		return (int) Math.floorMod(hash(seed, x, y, z, salt), (long) bound);
	}

	static double unit(long seed, int x, int y, int z, int salt) {
		return (hash(seed, x, y, z, salt) >>> 11) * 0x1.0p-53;
	}

	/** Smooth noise in -1..1 over blocks, its cells sixteen blocks wide (the old mod's noise, first octave -4). */
	static double noise(long seed, double x, double y, double z) {
		x /= 16.0;
		y /= 16.0;
		z /= 16.0;
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double fx = smooth(x - x0), fy = smooth(y - y0), fz = smooth(z - z0);
		double v = 0.0;
		for (int i = 0; i < 8; i++) {
			int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
			double w = (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz);
			v += w * (unit(seed, x0 + dx, y0 + dy, z0 + dz, 7) * 2.0 - 1.0);
		}
		return v;
	}

	private static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	public static final class Piece extends StructurePiece {
		/** The cave's reference: its start's corner, three blocks over the bottom of the world. */
		final BlockPos at;
		final long seed;

		Piece(BlockPos at, long seed) {
			super(PIECE, 0, new BoundingBox(at.getX() - HALF, at.getY(), at.getZ() - HALF, at.getX() + HALF, at.getY() - BOX_FROM + BOX_TO, at.getZ() + HALF));
			this.at = at;
			this.seed = seed;
		}

		Piece(CompoundTag tag) {
			super(PIECE, tag);
			this.at = BlockPos.of(tag.getLongOr("at", 0L));
			this.seed = tag.getLongOr("seed", 0L);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putLong("at", this.at.asLong());
			tag.putLong("seed", this.seed);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource chunkRandom, BoundingBox box,
				ChunkPos chunk, BlockPos reference) {
			int bottom = this.at.getY() - BOX_FROM;
			BlockPos middle = this.at.above(MIDDLE);
			RandomSource random = RandomSource.create(this.seed);
			int[][] points = new int[POINTS][];
			for (int i = 0; i < POINTS; i++) {
				points[i] = new int[] {middle.getX() + 3 + random.nextInt(2), middle.getY() + 3 + random.nextInt(2), middle.getZ() + 3 + random.nextInt(2),
					1 + random.nextInt(2)};
			}
			// first places, kept in the same order in every chunk: the spikes' feet, the floor and roof patches, the spore spots
			List<BlockPos> spikes = new ArrayList<>();
			Map<Long, BlockPos> floor = new LinkedHashMap<>(), roof = new LinkedHashMap<>(), spores = new LinkedHashMap<>();
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int z = this.at.getZ() - HALF; z <= this.at.getZ() + HALF; z++) {
				for (int y = bottom; y <= bottom + HIGH; y++) {
					for (int x = this.at.getX() - HALF; x <= this.at.getX() + HALF; x++) {
						double n = noise(this.seed, x, y, z) * NOISE;
						int squashed = (y - bottom) * 2 + bottom;
						double near = 0.0;
						for (int[] p : points) {
							double dx = x - p[0], dy = squashed - p[1], dz = z - p[2];
							near += 1.0 / Math.sqrt(dx * dx + dy * dy + dz * dz + p[3]) + n;
						}
						if (near < SHELL) {
							continue;
						}
						boolean hollow = near >= AIR;
						pos.set(x, y, z);
						if (y > bottom + KEEP_BOTTOM && box.isInside(pos)) {
							BlockState there = level.getBlockState(pos);
							if (!there.isAir() && !there.is(Blocks.BEDROCK) && !there.is(BlockTags.FEATURES_CANNOT_REPLACE)) {
								level.setBlock(pos, hollow ? Blocks.AIR.defaultBlockState() : y > 0 ? Blocks.STONE.defaultBlockState()
									: Blocks.DEEPSLATE.defaultBlockState(), 2);
							}
						}
						if (y == bottom + SPIKE_FLOOR && !hollow) {
							int spacing = 10 + below(this.seed, x, y, z, 1, 20);
							boolean apart = true;
							for (BlockPos s : spikes) {
								if (s.distSqr(pos) <= (double) spacing * spacing) {
									apart = false;
									break;
								}
							}
							if (apart) {
								spikes.add(pos.immutable());
							}
						}
						if (y == bottom + KEEP_BOTTOM && below(this.seed, x, y, z, 2, FLOOR_ONE_IN) == 0) {
							floor.putIfAbsent(cell(x, z, 3), pos.immutable());
						}
						if (y > bottom + ROOF_FROM && !hollow && below(this.seed, x, y, z, 3, ROOF_ONE_IN) == 0) {
							roof.putIfAbsent(cell(x, z, 3), pos.immutable());
						}
						if (y > bottom + SPORES_FROM && !hollow && below(this.seed, x, y, z, 4, SPORES_ONE_IN) == 0) {
							spores.putIfAbsent(cell(x, z, 3), pos.immutable());
						}
					}
				}
			}
			Set<Long> spiked = new HashSet<>();
			for (BlockPos foot : spikes) {
				if (spiked.add(cell(foot.getX(), foot.getZ(), 2))) {
					this.spike(level, box, foot, middle);
				}
			}
			for (BlockPos p : floor.values()) {
				this.moss(level, box, p, false);
			}
			for (BlockPos p : roof.values()) {
				this.moss(level, box, p, true);
			}
			for (BlockPos p : spores.values()) {
				this.spores(level, box, p, bottom);
			}
			BlockPos sleeper = new BlockPos(this.at.getX() + 3, bottom + SPIKE_FLOOR, this.at.getZ() + 3);
			if (box.isInside(sleeper)) {
				level.setBlock(sleeper, VoidCavern.SLEEPING_BLOSSOM.defaultBlockState(), 2);
				level.scheduleTick(sleeper, VoidCavern.SLEEPING_BLOSSOM, VoidBlossomSummonBlock.EVERY);
			}
		}

		private static long cell(int x, int z, int shift) {
			return ((long) (x >> shift) << 32) ^ ((z >> shift) & 0xFFFFFFFFL);
		}

		private void put(WorldGenLevel level, BoundingBox box, BlockPos pos, BlockState state) {
			if (box.isInside(pos) && level.getBlockState(pos).getDestroySpeed(level, pos) >= 0.0F) {
				level.setBlock(pos, state, 2);
			}
		}

		/**
		 * A spike leaning in toward the cave's middle from {@code foot}: an amethyst heart (a budding block in sixteen)
		 * cased in calcite and then smooth basalt, each block of its base drawn as a line up to its tip (the old mod's
		 * SpikeCaveDecorator).
		 */
		private void spike(WorldGenLevel level, BoundingBox box, BlockPos foot, BlockPos middle) {
			Vec3 in = new Vec3(middle.getX() - foot.getX(), 0.0, middle.getZ() - foot.getZ());
			in = in.lengthSqr() < 1.0E-6 ? BomdMath.X : in.normalize();
			int x = foot.getX(), z = foot.getZ();
			Vec3 lean = in.scale(5 + below(this.seed, x, 0, z, 5, 3)).add(0.0, 7 + below(this.seed, x, 0, z, 6, 5), 0.0);
			BlockPos tip = foot.offset(BlockPos.containing(lean));
			Vec3 heart = in.scale(3.0);
			Set<BlockPos> base = new HashSet<>();
			for (Vec3 p : BomdMath.blockCircle(SPIKE_BASE)) {
				base.add(BlockPos.containing(p));
			}
			for (BlockPos b : base) {
				double d = Vec3.atCenterOf(b).distanceToSqr(heart);
				for (BlockPos p : BomdMath.blocksInLine(b.offset(foot), tip)) {
					BlockState state;
					if (d < 2.0 * 2.0) {
						state = below(this.seed, p.getX(), p.getY(), p.getZ(), 8, 16) == 0 ? Blocks.BUDDING_AMETHYST.defaultBlockState()
							: Blocks.AMETHYST_BLOCK.defaultBlockState();
					} else if (d < 3.7 * 3.7) {
						state = Blocks.CALCITE.defaultBlockState();
					} else {
						state = Blocks.SMOOTH_BASALT.defaultBlockState();
					}
					this.put(level, box, p, state);
				}
			}
		}

		/**
		 * A patch of moss four to seven blocks round {@code at}, on the floor with grass, moss carpet and azaleas on it, or
		 * on the roof with cave vines hanging from it (vanilla's moss patches, as the old mod placed them).
		 */
		private void moss(WorldGenLevel level, BoundingBox box, BlockPos at, boolean roof) {
			int r = 4 + below(this.seed, at.getX(), at.getY(), at.getZ(), 9, 4);
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					int x = at.getX() + dx, z = at.getZ() + dz;
					int d2 = dx * dx + dz * dz;
					if (d2 > r * r || d2 > (r - 1) * (r - 1) && unit(this.seed, x, 0, z, 10) >= 0.3) {
						continue;
					}
					if (x < box.minX() || x > box.maxX() || z < box.minZ() || z > box.maxZ()) {
						continue;
					}
					for (int i = 0; i <= 10; i++) {
						int y = roof ? at.getY() - 5 + i : at.getY() + 5 - i;
						p.set(x, y, z);
						BlockState s = level.getBlockState(p);
						BlockPos open = roof ? p.below() : p.above();
						if (!s.is(BlockTags.MOSS_REPLACEABLE) || !level.getBlockState(open).isAir()) {
							continue;
						}
						this.put(level, box, p, Blocks.MOSS_BLOCK.defaultBlockState());
						if (roof) {
							this.vines(level, box, open);
						} else {
							this.plant(level, box, open);
						}
						break;
					}
				}
			}
		}

		private void plant(WorldGenLevel level, BoundingBox box, BlockPos at) {
			if (unit(this.seed, at.getX(), at.getY(), at.getZ(), 11) >= 0.8 || !box.isInside(at)) {
				return;
			}
			int roll = below(this.seed, at.getX(), at.getY(), at.getZ(), 12, 96);
			Block plant = roll < 4 ? Blocks.FLOWERING_AZALEA : roll < 11 ? Blocks.AZALEA : roll < 36 ? Blocks.MOSS_CARPET : roll < 86 ? Blocks.SHORT_GRASS
				: Blocks.TALL_GRASS;
			if (plant == Blocks.TALL_GRASS) {
				if (box.isInside(at.above()) && level.getBlockState(at.above()).isAir()) {
					DoublePlantBlock.placeAt(level, plant.defaultBlockState(), at, 2);
				}
				return;
			}
			level.setBlock(at, plant.defaultBlockState(), 2);
		}

		private void vines(WorldGenLevel level, BoundingBox box, BlockPos at) {
			if (unit(this.seed, at.getX(), at.getY(), at.getZ(), 13) >= 0.08) {
				return;
			}
			int length = 1 + below(this.seed, at.getX(), at.getY(), at.getZ(), 14, 4);
			BlockPos.MutableBlockPos p = at.mutable();
			for (int i = 0; i < length; i++) {
				if (!box.isInside(p) || !level.getBlockState(p).isAir()) {
					return;
				}
				boolean last = i == length - 1 || !level.getBlockState(p.below()).isAir();
				boolean berries = unit(this.seed, p.getX(), p.getY(), p.getZ(), 15) < 0.11;
				level.setBlock(p, (last ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT).defaultBlockState().setValue(CaveVines.BERRIES, berries), 2);
				if (last) {
					return;
				}
				p.move(0, -1, 0);
			}
		}

		/** A few spore blossoms hung under the roof near {@code at}. */
		private void spores(WorldGenLevel level, BoundingBox box, BlockPos at, int bottom) {
			for (int t = 0; t < SPORE_TRIES; t++) {
				int x = at.getX() + below(this.seed, at.getX(), t, at.getZ(), 16, 16);
				int z = at.getZ() + below(this.seed, at.getX(), t, at.getZ(), 17, 16);
				int y = bottom + SPIKE_FLOOR + below(this.seed, at.getX(), t, at.getZ(), 18, HIGH - SPIKE_FLOOR);
				BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
				if (!box.isInside(p) || !level.getBlockState(p).isAir()) {
					continue;
				}
				for (int i = 0; i < 12; i++) {
					BlockPos up = p.above();
					if (!box.isInside(up)) {
						break;
					}
					BlockState above = level.getBlockState(up);
					if (above.isSolid()) {
						level.setBlock(p, Blocks.SPORE_BLOSSOM.defaultBlockState(), 2);
						break;
					}
					if (!above.isAir()) {
						break;
					}
					p.move(0, 1, 0);
				}
			}
		}
	}
}

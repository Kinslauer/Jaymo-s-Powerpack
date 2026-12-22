package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import org.jspecify.annotations.Nullable;

/**
 * Walled cities (Andy's walled-cities picks, from KenshiCraft's Blister Hill: "it gives the new siege weapons more use
 * case"; the ideas only, every block of it drawn here). Every seat compound ({@link SeatCompounds}) and every Epic town
 * big enough ({@link CityWallPlan#TOWN_MEAN}) is ringed by a curtain wall as the world makes it: a ring following the
 * town's edge round hills and water, its walk {@link CityWallPlan#HIGH} over the land with battlements and lanterns, a
 * gallery inside the wall behind arrow slits, a tower every {@link CityWallPlan#TOWER_SPACING} blocks or so with a spiral
 * stair and doors on to the walk and the gallery, two to four gatehouses by the city's size (a passage with the
 * portcullis's teeth showing, murder holes from the guard room over it, stairwells up both flanks to the roof), and a
 * dry ditch outside, a moat where a lake or river lies by it. Its stone is the land's ({@link Palette}); a poor city's
 * wall is patched with cobble and its towers topped in timber, a rich one's towers carry covered hoardings. World
 * generation can't know which realm a town will be, so its wealth is guessed from its size (a seat's the richer).
 * <p>
 * The wall is one piece ({@link Wall}) added last to the town's own structure start, as the world lays the town out
 * ({@link #wall}, from ChunkGenerator.tryGenerateStructure). It doesn't level the land ({@link Wall#isCloseToChunk}),
 * and it is hidden from everything that reads the town's pieces (its buildings, its rooms, its streets:
 * StructureStartMixin), which ask {@link #wallOf} for it. A town piece the structure's reach cut the ring in over is
 * left out of the town. A town ringed so neither puts up its builders' rectangle wall ({@link Enclosure}) nor grows a
 * village's palisade rings ({@link WalledTowns}).
 */
public final class CityWalls {
	/** How far past the start chunk any part of the ring may reach (the game links a start only to chunks within 8 of it). */
	static final int REACH = 120;
	/** A footing is filled down at most this far to solid ground. */
	static final int FOOTING = 24;
	/** The land's palettes, saved by place in this list. */
	static final List<Palette> PALETTES = List.of(Palette.PLAINS, Palette.TAIGA, Palette.SNOWY, Palette.SAVANNA, Palette.DESERT,
		Palette.BADLANDS, Palette.JUNGLE, Palette.SWAMP, Palette.CHERRY, Palette.VELD, Palette.THORN);
	static final Direction[] FACINGS = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};

	static StructurePieceType WALL;

	private CityWalls() {
	}

	static void register() {
		WALL = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("city_wall"), (StructurePieceType.ContextlessType) Wall::new);
	}

	/** A structure start that may carry a city wall (StructureStartMixin). */
	public interface Walled {
		@Nullable Wall jaymoskingdoms$cityWall();
	}

	/** The city wall {@code start} carries, if any. */
	static @Nullable Wall wallOf(StructureStart start) {
		return (Object)start instanceof Walled walled ? walled.jaymoskingdoms$cityWall() : null;
	}

	/** Whether {@code structure} is one a city wall is raised round: a seat compound, or an Epic town. */
	static boolean walls(Holder<Structure> structure) {
		String id = structure.unwrapKey().map(k -> k.identifier().toString()).orElse("");
		return id.equals(SeatCompounds.ID.toString()) || EpicTowns.TOWNS.contains(id);
	}

	// ================================================================================================================
	// As the world lays a town out

	/**
	 * {@code start} as world generation laid it out at {@code chunk}, with a city wall round it if it is a seat compound
	 * or an Epic town big enough, and the wall will fit; else {@code start} as it was.
	 */
	public static StructureStart wall(StructureStart start, Holder<Structure> holder, ChunkGenerator generator, BiomeSource biomes,
		RandomState randomState, long seed, ChunkPos chunk, LevelHeightAccessor heights) {
		if (!start.isValid() || !walls(holder)) {
			return start;
		}
		try {
			return walled(start, holder, generator, biomes, randomState, seed, chunk, heights);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't wall the {} at {}", holder.unwrapKey().map(k -> k.identifier()).orElse(null), chunk, e);
			return start;
		}
	}

	private static StructureStart walled(StructureStart start, Holder<Structure> holder, ChunkGenerator generator, BiomeSource biomes,
		RandomState randomState, long seed, ChunkPos chunk, LevelHeightAccessor heights) {
		boolean seat = holder.unwrapKey().map(k -> k.identifier().equals(SeatCompounds.ID)).orElse(false);
		List<StructurePiece> pieces = start.getPieces();
		List<int[]> boxes = new ArrayList<>();
		for (StructurePiece piece : pieces) {
			BoundingBox b = piece.getBoundingBox();
			boxes.add(new int[] {b.minX(), b.minZ(), b.maxX(), b.maxZ()});
		}
		int[] reach = {chunk.getMinBlockX() - REACH, chunk.getMinBlockZ() - REACH, chunk.getMaxBlockX() + REACH, chunk.getMaxBlockZ() + REACH};
		CityWallPlan.Ground ground = new CityWallPlan.Ground() {
			@Override
			public int floor(int x, int z) {
				return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, randomState) - 1;
			}

			@Override
			public int surface(int x, int z) {
				return generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, randomState) - 1;
			}
		};
		long mixed = seed ^ chunk.pack() * 0x9E3779B97F4A7C15L;
		CityWallPlan plan = CityWallPlan.lay(boxes, reach, ground, mixed, seat ? 0 : CityWallPlan.TOWN_MEAN, seat);
		if (plan == null) {
			return start;
		}
		List<StructurePiece> kept = new ArrayList<>();
		for (int i = 0; i < pieces.size(); i++) {
			if (i == 0 || plan.holds(boxes.get(i))) {
				kept.add(pieces.get(i));
			}
		}
		int y = ground.surface(plan.cx, plan.cz);
		Holder<Biome> biome = biomes.createUncachedResolver(randomState).getNoiseBiome(QuartPos.fromBlock(plan.cx), QuartPos.fromBlock(y),
			QuartPos.fromBlock(plan.cz));
		int palette = Math.max(0, PALETTES.indexOf(Palette.of(biome)));
		int[] extent = plan.extent(), span = plan.heights();
		BoundingBox box = new BoundingBox(extent[0], Math.max(heights.getMinY(), span[0]), extent[1], extent[2],
			Math.min(heights.getMaxY(), span[1]), extent[3]);
		kept.add(new Wall(plan, palette, box));
		JaymosKingdoms.LOGGER.debug("Walled the {} at {}: {} gates, {} towers, wealth {}, {} of {} pieces kept",
			holder.unwrapKey().map(k -> k.identifier()).orElse(null), chunk, plan.gateCount(), plan.towerCount(), plan.wealth,
			kept.size() - 1, pieces.size());
		return new StructureStart(start.getStructure(), start.getChunkPos(), start.getReferences(), new PiecesContainer(kept));
	}

	// ================================================================================================================
	// In play

	/** Seats found inside a city wall, or not (seat position by settlement). */
	private static final Map<Integer, long[]> RINGED = new ConcurrentHashMap<>();

	/** The city wall round {@code pos}, if its town's chunks are loaded and one rings it. */
	static @Nullable CityWallPlan around(ServerLevel level, BlockPos pos) {
		Wall wall = wallAround(level, pos);
		return wall != null ? wall.plan : null;
	}

	/** The city wall whose ring holds {@code pos}, if its town's chunks are loaded and one rings it. */
	static @Nullable Wall wallAround(ServerLevel level, BlockPos pos) {
		StructureStart start = Loaded.structureAt(level, pos, CityWalls::walls);
		Wall wall = start.isValid() ? wallOf(start) : null;
		return wall != null && wall.plan.inside(pos.getX(), pos.getZ()) ? wall : null;
	}

	/**
	 * Where a road from {@code from} toward {@code toward} leaves the city wall round it: the end of the causeway out of
	 * the gate that lies nearest that way. {@code from} itself if no wall rings it (or its chunks aren't loaded).
	 */
	static BlockPos gateway(ServerLevel level, BlockPos from, BlockPos toward) {
		CityWallPlan plan = around(level, from);
		if (plan == null) {
			return from;
		}
		BlockPos best = from;
		double bestDistance = Double.MAX_VALUE;
		for (int g = 0; g < plan.gateCount(); g++) {
			int k = plan.gates[g * 4 + 1], out = plan.gates[g * 4 + 3] + CityWallPlan.GATE_DEPTH + CityWallPlan.CAUSEWAY;
			BlockPos end = new BlockPos(plan.cx + CityWallPlan.DX[k] * out, from.getY(), plan.cz + CityWallPlan.DZ[k] * out);
			double d = end.distSqr(toward);
			if (d < bestDistance) {
				bestDistance = d;
				best = end;
			}
		}
		return best;
	}

	/**
	 * Whether settlement {@code f}'s seat stands inside a city wall the world made round it (false while its chunks aren't
	 * loaded: asked again then).
	 */
	static boolean ringed(ServerLevel level, Faction f) {
		long seat = f.seat().asLong();
		long[] known = RINGED.get(f.id());
		if (known != null && known[0] == seat) {
			return known[1] != 0;
		}
		if (!Loaded.made(level, f.seat())) {
			return false;
		}
		boolean ringed = around(level, f.seat()) != null;
		RINGED.put(f.id(), new long[] {seat, ringed ? 1 : 0});
		return ringed;
	}

	// ================================================================================================================
	// The piece

	/** The whole ring: wall, towers, gatehouses, ditch. Drawn a chunk at a time from its plan. */
	public static final class Wall extends StructurePiece {
		final CityWallPlan plan;
		final int palette;

		Wall(CityWallPlan plan, int palette, BoundingBox box) {
			super(WALL, 0, box);
			this.plan = plan;
			this.palette = palette;
		}

		Wall(CompoundTag tag) {
			super(WALL, tag);
			int[] radii = tag.getIntArray("r").orElse(new int[CityWallPlan.SPOKES]);
			float[] r = new float[radii.length];
			for (int i = 0; i < r.length; i++) {
				r[i] = radii[i] / 16.0F;
			}
			byte[] wet = tag.getByteArray("moat").orElse(new byte[r.length]);
			boolean[] moat = new boolean[r.length];
			for (int i = 0; i < moat.length && i < wet.length; i++) {
				moat[i] = wet[i] != 0;
			}
			this.plan = new CityWallPlan(tag.getIntOr("cx", 0), tag.getIntOr("cz", 0), r, tag.getIntArray("top").orElse(new int[r.length]), moat,
				tag.getIntOr("water", CityWallPlan.NONE), tag.getIntArray("gates").orElse(new int[0]), tag.getIntArray("towers").orElse(new int[0]),
				tag.getIntOr("wealth", 1), tag.getLongOr("seed", 0L));
			this.plan.setPosterns(tag.getIntArray("posterns").orElse(new int[0]), tag.getIntArray("postern_tops").orElse(new int[0]));
			this.palette = tag.getIntOr("palette", 0);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			int[] radii = new int[this.plan.r.length];
			byte[] wet = new byte[this.plan.r.length];
			for (int i = 0; i < radii.length; i++) {
				radii[i] = Math.round(this.plan.r[i] * 16.0F);
				wet[i] = (byte)(this.plan.moat[i] ? 1 : 0);
			}
			tag.putInt("cx", this.plan.cx);
			tag.putInt("cz", this.plan.cz);
			tag.putIntArray("r", radii);
			tag.putIntArray("top", this.plan.top);
			tag.putByteArray("moat", wet);
			tag.putInt("water", this.plan.water);
			tag.putIntArray("gates", this.plan.gates);
			tag.putIntArray("towers", this.plan.towers);
			tag.putIntArray("posterns", this.plan.posternFields());
			tag.putIntArray("postern_tops", this.plan.bridgeTops);
			tag.putInt("wealth", this.plan.wealth);
			tag.putLong("seed", this.plan.seed);
			tag.putInt("palette", this.palette);
		}

		/** Never near enough to level the land: the wall stands on its own footings (else the whole city's ground was beard-levelled). */
		@Override
		public boolean isCloseToChunk(ChunkPos chunk, int distance) {
			return false;
		}

		@Override
		public void move(int dx, int dy, int dz) {
			super.move(dx, dy, dz);
			this.plan.shift(dx, dy, dz);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			BoundingBox box = this.getBoundingBox();
			Palette p = PALETTES.get(Math.max(0, Math.min(PALETTES.size() - 1, this.palette)));
			CityWallPlan.Cell c = new CityWallPlan.Cell();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			int minY = level.getMinY(), maxY = level.getMaxY();
			for (int x = Math.max(box.minX(), chunkBox.minX()); x <= Math.min(box.maxX(), chunkBox.maxX()); x++) {
				for (int z = Math.max(box.minZ(), chunkBox.minZ()); z <= Math.min(box.maxZ(), chunkBox.maxZ()); z++) {
					if (!this.plan.classify(x, z, c)) {
						continue;
					}
					int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
					int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
					boolean wet = surface > ground && level.getFluidState(at.set(x, surface, z)).is(FluidTags.WATER);
					BlockState top = level.getBlockState(at.set(x, ground, z));
					int low = Math.max(minY, this.plan.low(c, ground)), high = Math.min(maxY, this.plan.high(c, ground));
					for (int y = low; y <= high; y++) {
						int code = this.plan.code(c, y, ground, wet);
						if (CityWallPlan.kind(code) == CityWallPlan.KEEP) {
							continue;
						}
						boolean topmost = y == high || CityWallPlan.kind(this.plan.code(c, y + 1, ground, wet)) != CityWallPlan.FILL;
						level.setBlock(at.set(x, y, z), this.state(p, code, x, y, z, top, topmost), Block.UPDATE_CLIENTS);
					}
					if (CityWallPlan.footed(c)) {
						// footings down to solid ground
						BlockState foot = p.fortified();
						for (int y = low - 1; y >= Math.max(minY, low - FOOTING); y--) {
							BlockState here = level.getBlockState(at.set(x, y, z));
							if (!here.isAir() && here.getFluidState().isEmpty() && !here.canBeReplaced()) {
								break;
							}
							level.setBlock(at, foot, Block.UPDATE_CLIENTS);
						}
					}
				}
			}
		}

		/** The block for {@code code} at {@code x, y, z}: the land's stone, weathered by the city's age and purse. */
		private BlockState state(Palette p, int code, int x, int y, int z, BlockState ground, boolean topmost) {
			Direction facing = FACINGS[CityWallPlan.dir(code)];
			return switch (CityWallPlan.kind(code)) {
				case CityWallPlan.AIR -> Blocks.AIR.defaultBlockState();
				case CityWallPlan.WALL -> this.stone(p, x, y, z);
				case CityWallPlan.FOOT -> p.fortified();
				case CityWallPlan.FLOOR -> p.floor();
				case CityWallPlan.PATH -> p.path();
				case CityWallPlan.BARS -> {
					boolean alongX = facing.getAxis() == Direction.Axis.X;
					yield Blocks.IRON_BARS.defaultBlockState().setValue(CrossCollisionBlock.EAST, alongX).setValue(CrossCollisionBlock.WEST, alongX)
						.setValue(CrossCollisionBlock.NORTH, !alongX).setValue(CrossCollisionBlock.SOUTH, !alongX);
				}
				case CityWallPlan.HATCH -> with(with(with(p.trapdoor(), TrapDoorBlock.HALF, Half.TOP), TrapDoorBlock.OPEN, false),
					TrapDoorBlock.FACING, facing);
				case CityWallPlan.LOG -> p.log();
				case CityWallPlan.PLANKS -> p.planks();
				case CityWallPlan.FENCE -> {
					boolean alongX = CityWallPlan.dir(code) == 0;
					yield with(with(with(with(p.fence(), CrossCollisionBlock.EAST, alongX), CrossCollisionBlock.WEST, alongX),
						CrossCollisionBlock.NORTH, !alongX), CrossCollisionBlock.SOUTH, !alongX);
				}
				case CityWallPlan.WOOD_SLAB -> p.woodSlab();
				case CityWallPlan.LANTERN -> Blocks.LANTERN.defaultBlockState();
				case CityWallPlan.HANGING -> Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
				case CityWallPlan.TORCH -> Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, facing);
				case CityWallPlan.STAIR -> with(with(p.stairs(), StairBlock.FACING, facing), StairBlock.HALF, Half.BOTTOM);
				case CityWallPlan.WATER -> Blocks.WATER.defaultBlockState();
				case CityWallPlan.LADDER -> Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing);
				case CityWallPlan.FILL -> fill(ground, topmost);
				default -> Blocks.AIR.defaultBlockState();
			};
		}

		/** Built-up ground: the land's own top block on top, its dirt (or sand) under it. */
		private static BlockState fill(BlockState ground, boolean topmost) {
			if (ground.is(BlockTags.SAND) || ground.is(Blocks.GRAVEL) || ground.is(BlockTags.BASE_STONE_OVERWORLD)) {
				return ground;
			}
			if (ground.is(BlockTags.DIRT)) {
				return topmost ? ground : Blocks.DIRT.defaultBlockState();
			}
			return Blocks.DIRT.defaultBlockState();
		}

		/** The wall's stone: mostly the land's, some of it mossy or cracked with age, a poor city's patched with cobble. */
		private BlockState stone(Palette p, int x, int y, int z) {
			long h = this.plan.seed ^ x * 341873128712L ^ z * 132897987541L ^ y * 42317861L;
			h ^= h >>> 33;
			h *= 0xff51afd7ed558ccdL;
			h ^= h >>> 33;
			int roll = (int)Math.floorMod(h, 100L);
			if (this.plan.wealth <= 0 && roll < 14) {
				return roll < 4 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
			}
			if (roll >= 90) {
				return p.mossy();
			} else if (roll >= 82) {
				return p.cracked();
			}
			return p.wall();
		}

		private static <T extends Comparable<T>> BlockState with(BlockState state, net.minecraft.world.level.block.state.properties.Property<T> property,
			T value) {
			return state.hasProperty(property) ? state.setValue(property, value) : state;
		}

		@Override
		public String toString() {
			return "jaymoskingdoms:city_wall";
		}
	}
}

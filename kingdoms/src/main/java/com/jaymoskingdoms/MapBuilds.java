package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.StructureStateAccessor;
import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Castles, towns and churches cut whole out of downloaded maps with the land they stand on (Andy's picks, 2026-12-23:
 * {@code tools/castle_downloads}; credits in {@code MAP-BUILDS-CREDITS.md}). One structure type for the lot
 * ({@code jaymoskingdoms:map_build}): the json names the tiles a build was cut into, side by side as cut and all turned
 * together, and the kind of place it wants ({@link Where}): level enough land, a shore with its gate to the mainland, open
 * sea, the Nether's lava sea or its cavern floors, or the open air between the Aether's islands. One that stands in a single
 * known spot ({@link Fixed}, {@link Lone}) asks nothing ({@code sure}).
 * <ul>
 * <li>Each tile clears the world's own ground out of its columns above the build's ground before it is placed, and under
 * every column that stood on the map's ground ({@code footing}, the block the cutter left there) it fills down to the
 * world's, so nothing hangs and nothing is buried. Posts in the water are carried down to the bed.</li>
 * <li>A structure's blocks may only lie so far from the chunk it starts in ({@link #REACH}). A build wider than that is
 * four structures, one to a quarter ({@code quarter}), placed by {@link Quarter}: each works out the same middle, the same
 * turn and the same floor, and places the tiles in its own quarter of the world. One wider still is a square of more
 * structures ({@code grid}: this one's column and row, and how many each way), {@link #GRID_CHUNKS} chunks apart.</li>
 * <li>The tile with the main hall carries its box ({@link Piece#seat}), where court is held ({@link Seats#buildings}).</li>
 * </ul>
 */
public final class MapBuilds {
	/**
	 * A structure's pieces are looked for this far (blocks) from its start chunk's middle: chunks up to eight away have it, so
	 * eight chunks and the start's own half, less one.
	 */
	static final int REACH = 134;
	/** A quarter's start chunk lies this many chunks each way from the build's middle. */
	static final int QUARTER_CHUNKS = 6;
	/** The pieces of a build wider than four quarters start this many chunks apart. */
	static final int GRID_CHUNKS = 10;
	/** The ground, or the sea's bed, is read this far apart (blocks). */
	static final int STEP = 16;
	/** How far down a column is filled to the world's ground, and a post carried to the sea bed. */
	static final int FOOTING_MOST = 64, POST_MOST = 24;
	/** A lava-sea build's sea bed is never looked for: this share of the sites' samples must be lava; a cavern's must have floor. */
	static final double LAVA_SHARE = 0.75, FLOOR_SHARE = 0.55;
	/** On land: this share of the ground within {@code slope} of the middle height, and this share dry. */
	static final double LEVEL_SHARE = 0.85, DRY_SHARE = 0.92;
	/** In the sea: this share of the ground under water, its bed no deeper than this, and land within this many blocks. */
	static final double WET_SHARE = 0.85;
	static final int BED_DEEPEST = 40, LAND_NEAR = 176;
	/** On a shore: this share of the ground under water, no land this high over the sea, and the gate's land no higher than this over it. */
	static final double SHORE_WET = 0.55;
	static final int SHORE_HIGHEST = 14, GATE_HIGHEST = 9, SHORE_SHIFT = 24;
	/** A cavern floor is looked for between these heights, with this much air over it. */
	static final int NETHER_LOW = 34, NETHER_HIGH = 72, NETHER_AIR = 12;
	/** In the sky: the grounds tried (the band's own heights), the share of the build that may cut into an island, and how much air over the highest roof. */
	static final int[] SKY_GROUNDS = {150, 190, 120, 220, 90};
	static final double SKY_CLEAR = 0.88;
	static final int SKY_OVER = 6;
	/** A build set in its one spot stands on the lowest ground this near its middle, read this far apart. */
	static final int SET_ROUND = 32, SET_STEP = 8;

	/** In a candy cave: the build's ground (the caves' own floors start eight blocks over it), and this much rock left over its roofs. */
	static final int CAVE_GROUND = -56, CAVE_ROOF = 8;
	/** It is tried on the cave's middle first, then this many steps of {@link #STEP} blocks off it each way. */
	private static final int CAVE_SHIFT = 2;
	/** Nothing of a build goes into the bedrock: it starts this far over the world's bottom. */
	private static final int BEDROCK = 5;

	/** The kind of place a build wants. */
	enum Where implements StringRepresentable {
		LAND, SHORE, SEA, LAVA_SEA, NETHER_LAND, CAVE, SET, SKY;

		static final Codec<Where> CODEC = StringRepresentable.fromEnum(Where::values);

		boolean nether() {
			return this == LAVA_SEA || this == NETHER_LAND;
		}

		/** Rock hangs over it, there or as it is dug. */
		boolean roofed() {
			return this.nether() || this == CAVE;
		}

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	public static StructureType<Site> TYPE;
	public static StructurePieceType PIECE;

	private MapBuilds() {
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, JaymosKingdoms.id("map_build"), () -> Site.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("map_build_piece"), (StructurePieceType.StructureTemplateType)Piece::new);
		CaveHollow.register();
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("cave_middle"), CaveHollow.Middle.CODEC);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("quarter"), Quarter.CODEC);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("fixed"), Fixed.CODEC);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("lone"), Lone.CODEC);
		Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, JaymosKingdoms.id("kept_to"), KeptTo.CODEC);
	}

	/** The piece of {@code start} that holds the build's main hall, or null (none was marked, or another quarter has it). */
	static @Nullable Piece seat(StructureStart start) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof Piece p && p.seat != null) {
				return p;
			}
		}
		return null;
	}

	/** Whether {@code start} is a build cut from {@code template} (part of its tiles' path). */
	static boolean is(StructureStart start, String template) {
		return start.getPieces().stream().anyMatch(p -> p instanceof Piece m && m.id().contains(template));
	}

	// ---- the structure ----------------------------------------------------------------------------------------------

	/**
	 * One tile: its template, how high the build's ground stands in it, its middle's offset from the build's, and (the main
	 * hall's tile) the hall's box from the build's middle and its ground.
	 */
	record Part(Identifier template, int ground, int dx, int dz, List<Integer> seat) {
		static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("template").forGetter(Part::template),
			Codec.INT.fieldOf("ground").forGetter(Part::ground),
			Codec.INT.fieldOf("dx").forGetter(Part::dx),
			Codec.INT.fieldOf("dz").forGetter(Part::dz),
			Codec.INT.listOf(6, 6).optionalFieldOf("seat", List.of()).forGetter(Part::seat)).apply(i, Part::new));
	}

	/** Where a build stands: its middle, its turn, and its ground's block height. */
	private record Spot(int x, int z, Rotation rotation, int ground) {
	}

	public static final class Site extends Structure {
		public static final MapCodec<Site> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			settingsCodec(i),
			Part.CODEC.listOf().fieldOf("parts").forGetter(s -> s.parts),
			Where.CODEC.fieldOf("where").forGetter(s -> s.where),
			Codec.INT.optionalFieldOf("over_sea", 0).forGetter(s -> s.overSea),
			Codec.INT.optionalFieldOf("slope", 10).forGetter(s -> s.slope),
			Codec.INT.listOf(2, 2).optionalFieldOf("gate", List.of()).forGetter(s -> s.gate),
			Codec.INT.listOf(2, 2).optionalFieldOf("quarter", List.of()).forGetter(s -> s.quarter),
			Codec.INT.optionalFieldOf("headroom", 0).forGetter(s -> s.headroom),
			BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("footing", Blocks.STONE).forGetter(s -> s.footing),
			Codec.INT.listOf(3, 3).optionalFieldOf("grid", List.of()).forGetter(s -> s.grid),
			Codec.BOOL.optionalFieldOf("sure", false).forGetter(s -> s.sure),
			Codec.doubleRange(0.0, 1.0).optionalFieldOf("dry", DRY_SHARE).forGetter(s -> s.dry)
		).apply(i, Site::new));

		final List<Part> parts;
		final Where where;
		/** How high the build's ground stands over the sea's top block (in or by a sea); how far land may rise or fall from its middle height. */
		final int overSea, slope;
		/** On a shore: the point (from the build's middle) that must meet the mainland. */
		final List<Integer> gate;
		/** One of four: which quarter of the world round the middle this one places (0 west or north, 1 east or south). */
		final List<Integer> quarter;
		/** Under a roof of rock: this much is cleared over the build's highest blocks. */
		final int headroom;
		/** The block the map's ground was cut with. Air: the build has parts that hang, and the land under those is left alone. */
		final Block footing;
		/** One of a square of structures: this one's column, its row, and how many there are each way. */
		final List<Integer> grid;
		/** It stands wherever it was placed, whatever the ground: the only one there is. */
		final boolean sure;
		/** On land: the share of its ground that must be dry (a town of the swamps stands with its feet in them). */
		final double dry;

		public Site(StructureSettings settings, List<Part> parts, Where where, int overSea, int slope, List<Integer> gate, List<Integer> quarter, int headroom,
			Block footing, List<Integer> grid, boolean sure, double dry) {
			super(settings);
			this.parts = List.copyOf(parts);
			this.where = where;
			this.overSea = overSea;
			this.slope = slope;
			this.gate = List.copyOf(gate);
			this.quarter = List.copyOf(quarter);
			this.headroom = headroom;
			this.footing = footing;
			this.grid = List.copyOf(grid);
			this.sure = sure;
			this.dry = dry;
		}

		/** The way {@code i} of the grid's {@code n} lies off its middle (chunks). */
		private static int off(int i, int n) {
			return i * GRID_CHUNKS - (n - 1) * GRID_CHUNKS / 2;
		}

		/** Whether a tile whose middle is {@code dx}, {@code dz} from the build's (turned with it) is this structure's to place. */
		private boolean ours(int dx, int dz) {
			if (!this.quarter.isEmpty()) {
				return (dx < 0 ? 0 : 1) == this.quarter.get(0) && (dz < 0 ? 0 : 1) == this.quarter.get(1);
			}
			if (this.grid.isEmpty()) {
				return true;
			}
			int n = this.grid.get(2);
			return cell(dx, n) == this.grid.get(0) && cell(dz, n) == this.grid.get(1);
		}

		private static int cell(int d, int n) {
			return Math.clamp(Math.floorDiv(d + n * GRID_CHUNKS * 8, GRID_CHUNKS * 16), 0, n - 1);
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			ChunkPos anchor = context.chunkPos();
			if (!this.quarter.isEmpty()) {
				anchor = new ChunkPos(anchor.x() + (this.quarter.get(0) == 0 ? QUARTER_CHUNKS : -QUARTER_CHUNKS),
					anchor.z() + (this.quarter.get(1) == 0 ? QUARTER_CHUNKS : -QUARTER_CHUNKS));
			} else if (!this.grid.isEmpty()) {
				anchor = new ChunkPos(anchor.x() - off(this.grid.get(0), this.grid.get(2)), anchor.z() - off(this.grid.get(1), this.grid.get(2)));
			}
			// (from the middle's chunk, not the start's own: every quarter must draw the same)
			WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
			random.setLargeFeatureSeed(context.seed(), anchor.x(), anchor.z());
			int mx = anchor.getMiddleBlockX(), mz = anchor.getMiddleBlockZ();
			Ground ground = new Ground(context);
			BlockPos early = new BlockPos(mx, this.where.nether() ? NETHER_LOW : this.where == Where.CAVE ? CaveHollow.BIOME_AT
				: this.where == Where.SKY ? SKY_GROUNDS[0] : ground.top(mx, mz), mz);
			if (!context.validBiome().test(context.biomeResolver().getNoiseBiome(early.getX() >> 2, early.getY() >> 2, early.getZ() >> 2))) {
				// (the wrong land: nothing else need be read)
				return Optional.empty();
			}
			StructureTemplateManager manager = context.structureTemplateManager();
			Map<Part, Vec3i> sizes = new HashMap<>();
			for (Part part : this.parts) {
				StructureTemplate template = manager.get(part.template()).orElse(null);
				if (template == null) {
					JaymosKingdoms.LOGGER.warn("No template {} for a map build", part.template());
					return Optional.empty();
				}
				sizes.put(part, template.getSize());
			}
			Spot spot = switch (this.where) {
				case LAND -> this.land(ground, sizes, mx, mz, Rotation.getRandom(random));
				case SHORE -> this.shore(ground, sizes, mx, mz, random);
				case SEA -> this.sea(ground, sizes, mx, mz, Rotation.getRandom(random));
				case LAVA_SEA -> this.lavaSea(ground, sizes, mx, mz, Rotation.getRandom(random));
				case NETHER_LAND -> this.cavern(ground, sizes, mx, mz, Rotation.getRandom(random));
				case CAVE -> this.under(ground, manager, sizes, mx, mz, Rotation.getRandom(random));
				case SET -> set(ground, mx, mz);
				case SKY -> this.sky(ground, manager, sizes, mx, mz, this.sure ? Rotation.NONE : Rotation.getRandom(random));
			};
			if (spot == null) {
				return Optional.empty();
			}
			ChunkPos start = context.chunkPos();
			int sx = start.getMiddleBlockX(), sz = start.getMiddleBlockZ();
			BlockPos gate = this.gate.isEmpty() ? null : at(spot, this.gate.get(0), this.gate.get(1)).atY(spot.ground() + 1);
			StructurePiecesBuilder pieces = new StructurePiecesBuilder();
			if (this.where == Where.CAVE) {
				// (first, so the build is laid into it)
				pieces.addPiece(new CaveHollow(spot.x(), spot.ground(), spot.z()));
			}
			for (Part part : this.parts) {
				BlockPos middle = at(spot, part.dx(), part.dz());
				if (!this.ours(middle.getX() - spot.x(), middle.getZ() - spot.z())) {
					continue;
				}
				Vec3i size = sizes.get(part);
				BlockPos corner = new BlockPos(middle.getX() - size.getX() / 2, spot.ground() - part.ground(), middle.getZ() - size.getZ() / 2);
				BoundingBox hall = null;
				if (!part.seat().isEmpty()) {
					List<Integer> s = part.seat();
					hall = BoundingBox.fromCorners(at(spot, s.get(0), s.get(2)).atY(spot.ground() + s.get(1)), at(spot, s.get(3), s.get(5)).atY(spot.ground() + s.get(4)));
				}
				Piece piece = new Piece(manager, part.template(), corner, spot.rotation(), spot.ground(), this.headroom, this.where.roofed(), this.footing, hall, gate);
				BoundingBox box = piece.getBoundingBox();
				if (box.minX() < sx - REACH || box.maxX() > sx + REACH || box.minZ() < sz - REACH || box.maxZ() > sz + REACH) {
					JaymosKingdoms.LOGGER.warn("{} would reach past {} blocks from its start at {}; not placed", part.template(), REACH, start);
					return Optional.empty();
				}
				pieces.addPiece(piece);
			}
			if (pieces.isEmpty()) {
				return Optional.empty();
			}
			return Optional.of(new GenerationStub(early, com.mojang.datafixers.util.Either.right(pieces)));
		}

		/** Deep down, wherever about the cave's middle its roofs all stay under rock; turned each way until one does. */
		private @Nullable Spot under(Ground ground, StructureTemplateManager manager, Map<Part, Vec3i> sizes, int mx, int mz, Rotation first) {
			for (int ring = 0; ring <= CAVE_SHIFT; ring++) {
				for (int ox = -ring; ox <= ring; ox++) {
					for (int oz = -ring; oz <= ring; oz++) {
						if (Math.max(Math.abs(ox), Math.abs(oz)) != ring) {
							continue;
						}
						for (int turn = 0; turn < 4; turn++) {
							Spot spot = new Spot(mx + ox * STEP, mz + oz * STEP, first.getRotated(Rotation.values()[turn]), CAVE_GROUND);
							if (this.roofed(ground, manager, sizes, spot)) {
								return spot;
							}
						}
					}
				}
			}
			return null;
		}

		/** Whether the land over every {@link MapBuilds#STEP} blocks of the build stands clear of the highest block under it. */
		private boolean roofed(Ground ground, StructureTemplateManager manager, Map<Part, Vec3i> sizes, Spot spot) {
			for (Map.Entry<Part, Vec3i> e : sizes.entrySet()) {
				Part part = e.getKey();
				Columns columns = Columns.of(manager.get(part.template()).orElseThrow());
				int w = columns.width(), d = columns.high().length / w;
				for (int x0 = 0; x0 < w; x0 += STEP) {
					for (int z0 = 0; z0 < d; z0 += STEP) {
						int most = -1;
						for (int x = x0; x < Math.min(w, x0 + STEP); x++) {
							for (int z = z0; z < Math.min(d, z0 + STEP); z++) {
								most = Math.max(most, columns.high()[z * w + x]);
							}
						}
						BlockPos at = at(spot, part.dx() + x0 + STEP / 2 - w / 2, part.dz() + z0 + STEP / 2 - d / 2);
						// (its low outworks need no reading: no land is that low)
						int roof = spot.ground() + most - part.ground() + this.headroom + CAVE_ROOF;
						if (roof > spot.ground() + 60 && ground.top(at.getX(), at.getZ()) < roof) {
							return false;
						}
					}
				}
			}
			return true;
		}

		/** The build's footprint turned at {@code spot}, read every {@link MapBuilds#STEP} blocks: only where a tile stands. */
		private List<BlockPos> under(Map<Part, Vec3i> sizes, Spot spot) {
			List<BlockPos> out = new ArrayList<>();
			for (Map.Entry<Part, Vec3i> e : sizes.entrySet()) {
				Vec3i size = e.getValue();
				int hx = size.getX() / 2, hz = size.getZ() / 2;
				for (int x = Math.min(STEP / 2, hx) - hx; x < size.getX() - hx; x += STEP) {
					for (int z = Math.min(STEP / 2, hz) - hz; z < size.getZ() - hz; z += STEP) {
						out.add(at(spot, e.getKey().dx() + x, e.getKey().dz() + z));
					}
				}
			}
			return out;
		}

		/** Level enough and dry enough land; the build's ground at its middle height. */
		private @Nullable Spot land(Ground ground, Map<Part, Vec3i> sizes, int mx, int mz, Rotation rotation) {
			List<BlockPos> under = this.under(sizes, new Spot(mx, mz, rotation, 0));
			int[] heights = new int[under.size()];
			int wet = 0;
			for (int i = 0; i < heights.length; i++) {
				heights[i] = ground.top(under.get(i).getX(), under.get(i).getZ());
				if (heights[i] < ground.sea() && ++wet > heights.length * (1.0 - this.dry) && !this.sure) {
					return null;
				}
			}
			int[] sorted = heights.clone();
			Arrays.sort(sorted);
			int middle = sorted[sorted.length / 2];
			if (this.sure) {
				// (its roofs stay under the world's)
				int tall = sizes.entrySet().stream().mapToInt(e -> e.getValue().getY() - e.getKey().ground()).max().orElse(0);
				return new Spot(mx, mz, rotation, Math.min(Math.max(middle, ground.sea() + 2), ground.highest() - tall - 1));
			}
			long near = Arrays.stream(heights).filter(h -> Math.abs(h - middle) <= this.slope).count();
			return middle > ground.sea() && near >= heights.length * LEVEL_SHARE ? new Spot(mx, mz, rotation, middle) : null;
		}

		/** As it was cut, on the lowest ground under its foot (over the sea at least), so that no side of it hangs. */
		private static Spot set(Ground ground, int mx, int mz) {
			int low = Integer.MAX_VALUE;
			for (int x = -SET_ROUND; x <= SET_ROUND; x += SET_STEP) {
				for (int z = -SET_ROUND; z <= SET_ROUND; z += SET_STEP) {
					if (x * x + z * z <= SET_ROUND * SET_ROUND) {
						low = Math.min(low, ground.top(mx + x, mz + z));
					}
				}
			}
			return new Spot(mx, mz, Rotation.NONE, Math.max(low, ground.sea() + 1));
		}

		/** Mostly in the water, its {@link #gate} on the mainland's low shore: every turn and a few shifts are tried. */
		private @Nullable Spot shore(Ground ground, Map<Part, Vec3i> sizes, int mx, int mz, RandomSource random) {
			int sea = ground.sea();
			for (Rotation rotation : Rotation.getShuffled(random)) {
				for (int dx = -SHORE_SHIFT; dx <= SHORE_SHIFT; dx += SHORE_SHIFT) {
					for (int dz = -SHORE_SHIFT; dz <= SHORE_SHIFT; dz += SHORE_SHIFT) {
						Spot spot = new Spot(mx + dx, mz + dz, rotation, sea + this.overSea);
						BlockPos gate = at(spot, this.gate.get(0), this.gate.get(1));
						// (a little past the gate too: land one can walk on into, no sandbar)
						BlockPos beyond = at(spot, this.gate.get(0) * 5 / 4, this.gate.get(1) * 5 / 4);
						int g = ground.top(gate.getX(), gate.getZ()), b = ground.top(beyond.getX(), beyond.getZ());
						if (g < sea || g > sea + GATE_HIGHEST || b < sea || b > sea + GATE_HIGHEST * 2) {
							continue;
						}
						List<BlockPos> under = this.under(sizes, spot);
						int wet = 0, high = Integer.MIN_VALUE;
						for (BlockPos p : under) {
							int h = ground.top(p.getX(), p.getZ());
							wet += h < sea ? 1 : 0;
							high = Math.max(high, h);
						}
						if (wet >= under.size() * SHORE_WET && high <= sea + SHORE_HIGHEST) {
							return spot;
						}
					}
				}
			}
			return null;
		}

		/** Out in the water, not too deep, with land in sight. */
		private @Nullable Spot sea(Ground ground, Map<Part, Vec3i> sizes, int mx, int mz, Rotation rotation) {
			int sea = ground.sea();
			Spot spot = new Spot(mx, mz, rotation, sea + this.overSea);
			if (this.sure) {
				return spot;
			}
			List<BlockPos> under = this.under(sizes, spot);
			int wet = 0;
			for (BlockPos p : under) {
				int h = ground.top(p.getX(), p.getZ());
				wet += h < sea ? 1 : 0;
				if (h < sea - BED_DEEPEST || h > sea + SHORE_HIGHEST) {
					return null;
				}
			}
			if (wet < under.size() * WET_SHARE) {
				return null;
			}
			for (int k = 0; k < 16; k++) {
				double a = Math.PI / 8.0 * k;
				if (ground.top(mx + (int)Math.round(Math.cos(a) * LAND_NEAR), mz + (int)Math.round(Math.sin(a) * LAND_NEAR)) > sea) {
					return spot;
				}
			}
			return null;
		}

		/**
		 * Hanging in the open air, at the first of a few heights where hardly any of it meets an island (at {@code over_sea}, if
		 * the json gives it, and then wherever that is).
		 */
		private @Nullable Spot sky(Ground ground, StructureTemplateManager manager, Map<Part, Vec3i> sizes, int mx, int mz, Rotation rotation) {
			if (this.sure) {
				return new Spot(mx, mz, rotation, this.overSea);
			}
			int tall = sizes.entrySet().stream().mapToInt(e -> e.getValue().getY() - e.getKey().ground()).max().orElse(0);
			List<BlockPos> under = this.under(sizes, new Spot(mx, mz, rotation, 0));
			List<NoiseColumn> columns = new ArrayList<>();
			for (BlockPos p : under) {
				columns.add(ground.column(p));
			}
			int deep = this.parts.getFirst().ground();
			for (int g : SKY_GROUNDS) {
				if (g + tall + SKY_OVER > ground.highest()) {
					continue;
				}
				int clear = 0;
				for (NoiseColumn column : columns) {
					boolean open = true;
					for (int y = g - deep; open && y < g + deep; y += 4) {
						open = !solid(column.getBlock(y));
					}
					clear += open ? 1 : 0;
				}
				if (clear >= columns.size() * SKY_CLEAR) {
					return new Spot(mx, mz, rotation, g);
				}
			}
			return null;
		}

		/** Out on the Nether's lava sea, under open air. */
		private @Nullable Spot lavaSea(Ground ground, Map<Part, Vec3i> sizes, int mx, int mz, Rotation rotation) {
			int sea = ground.sea();
			Spot spot = new Spot(mx, mz, rotation, sea + this.overSea);
			List<BlockPos> under = this.under(sizes, spot);
			int lava = 0;
			for (int i = 0; i < under.size(); i++) {
				NoiseColumn column = ground.column(under.get(i));
				if (column.getBlock(sea).getFluidState().is(FluidTags.LAVA) && column.getBlock(sea + 1).isAir() && column.getBlock(sea + NETHER_AIR).isAir()) {
					lava++;
				} else if (i + 1 - lava > under.size() * (1.0 - LAVA_SHARE)) {
					return null;
				}
			}
			return spot;
		}

		/** A cavern floor in the Nether, over the lava: the height where most of the ground under the build is floor with air over it. */
		private @Nullable Spot cavern(Ground ground, Map<Part, Vec3i> sizes, int mx, int mz, Rotation rotation) {
			List<BlockPos> under = this.under(sizes, new Spot(mx, mz, rotation, 0));
			int[] floors = new int[under.size()];
			int found = 0;
			for (int i = 0; i < floors.length; i++) {
				NoiseColumn column = ground.column(under.get(i));
				for (int y = NETHER_LOW; y <= NETHER_HIGH; y++) {
					if (solid(column.getBlock(y)) && column.getBlock(y + 1).isAir() && column.getBlock(y + NETHER_AIR).isAir()) {
						floors[found++] = y;
						break;
					}
				}
				if (i + 1 - found > floors.length * (1.0 - FLOOR_SHARE)) {
					return null;
				}
			}
			Arrays.sort(floors, 0, found);
			return new Spot(mx, mz, rotation, floors[found / 2]);
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	/** The world's ground as it will be made, each column read once. */
	private static final class Ground {
		private final Structure.GenerationContext context;
		private final Map<Long, Integer> tops = new HashMap<>();

		Ground(Structure.GenerationContext context) {
			this.context = context;
		}

		/** The sea's top block. */
		int sea() {
			return this.context.chunkGenerator().getSeaLevel() - 1;
		}

		/** The highest block there may be. */
		int highest() {
			return this.context.heightAccessor().getMaxY();
		}

		/** The ground's top block (the sea's bed under water). */
		int top(int x, int z) {
			return this.tops.computeIfAbsent(ChunkPos.pack(x, z), k -> this.context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
				this.context.heightAccessor(), this.context.randomState()));
		}

		NoiseColumn column(BlockPos at) {
			return this.context.chunkGenerator().getBaseColumn(at.getX(), at.getZ(), this.context.heightAccessor(), this.context.randomState());
		}
	}

	/** {@code dx}, {@code dz} from the build's middle, turned with it. */
	private static BlockPos at(Spot spot, int dx, int dz) {
		return new BlockPos(dx, 0, dz).rotate(spot.rotation()).offset(spot.x(), 0, spot.z());
	}

	private static boolean solid(BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty() && !state.canBeReplaced();
	}

	// ---- a tile -----------------------------------------------------------------------------------------------------

	/** Turned about its own middle, so tiles cut side by side stay side by side. */
	private static StructurePlaceSettings settings(Rotation rotation, Vec3i size) {
		return new StructurePlaceSettings().setRotation(rotation).setMirror(Mirror.NONE)
			.setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2))
			.addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK)
			.setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
			.setFinalizeEntities(true);
	}

	/** Each column of a template: its lowest block's height (-1: nothing stands in it) and the highest round it ({@link #ROUND} blocks). */
	private record Columns(int width, int[] low, int[] high) {
		private static final int ROUND = 4;
		private static final Map<StructureTemplate, Columns> READ = new WeakHashMap<>();

		static Columns of(StructureTemplate template) {
			synchronized (READ) {
				return READ.computeIfAbsent(template, Columns::read);
			}
		}

		private static Columns read(StructureTemplate template) {
			Vec3i size = template.getSize();
			int w = size.getX(), d = size.getZ();
			int[] low = new int[w * d], top = new int[w * d], high = new int[w * d];
			Arrays.fill(low, -1);
			Arrays.fill(top, -1);
			CompoundTag saved = template.save(new CompoundTag());
			for (net.minecraft.nbt.Tag t : saved.getListOrEmpty(StructureTemplate.BLOCKS_TAG)) {
				ListTag pos = ((CompoundTag)t).getListOrEmpty(StructureTemplate.BLOCK_TAG_POS);
				int i = pos.getIntOr(2, 0) * w + pos.getIntOr(0, 0), y = pos.getIntOr(1, 0);
				low[i] = low[i] < 0 ? y : Math.min(low[i], y);
				top[i] = Math.max(top[i], y);
			}
			for (int x = 0; x < w; x++) {
				for (int z = 0; z < d; z++) {
					int most = -1;
					for (int nx = Math.max(0, x - ROUND); nx <= Math.min(w - 1, x + ROUND); nx++) {
						for (int nz = Math.max(0, z - ROUND); nz <= Math.min(d - 1, z + ROUND); nz++) {
							most = Math.max(most, top[nz * w + nx]);
						}
					}
					high[z * w + x] = most;
				}
			}
			return new Columns(w, low, high);
		}
	}

	/** One ready-made building at {@code corner} with its ground at {@code ground}, for a structure of somebody else's making ({@code spared.SparedSites}). */
	public static StructurePiece tile(StructureTemplateManager manager, Identifier id, BlockPos corner, Rotation turn, int ground) {
		return new Piece(manager, id, corner, turn, ground, 0, false, Blocks.STONE, null, null);
	}

	/** One tile of a build: its template as cut, on the build's ground. */
	public static final class Piece extends TemplateStructurePiece {
		/** The build's ground (its top block's height). */
		private int ground;
		private final int headroom;
		private final boolean nether;
		private final Block footing;
		/** The main hall's box, if it's in this tile; where the build meets the mainland, if it's a shore's. */
		@Nullable BoundingBox seat;
		@Nullable BlockPos gate;

		Piece(StructureTemplateManager manager, Identifier id, BlockPos origin, Rotation rotation, int ground, int headroom, boolean nether, Block footing,
			@Nullable BoundingBox seat, @Nullable BlockPos gate) {
			super(PIECE, 0, manager, id, id.toString(), settings(rotation, manager.getOrCreate(id).getSize()), origin);
			this.ground = ground;
			this.headroom = headroom;
			this.nether = nether;
			this.footing = footing;
			this.seat = seat;
			this.gate = gate;
			this.stand();
		}

		Piece(StructureTemplateManager manager, CompoundTag tag) {
			super(PIECE, tag, manager, id -> settings(Rotation.values()[Math.floorMod(tag.getIntOr("rotation", 0), Rotation.values().length)],
				manager.getOrCreate(id).getSize()));
			this.ground = tag.getIntOr("ground", this.templatePosition.getY());
			this.headroom = tag.getIntOr("headroom", 0);
			this.nether = tag.getBooleanOr("nether", false);
			this.footing = tag.read("footing", BuiltInRegistries.BLOCK.byNameCodec()).orElse(Blocks.STONE);
			this.seat = tag.read("seat", BoundingBox.CODEC).orElse(null);
			this.gate = tag.read("gate", BlockPos.CODEC).orElse(null);
			this.stand();
		}

		/** Its box starts over the ground, not at the template's bottom: the land is levelled to just under it (the structure's {@code beard_box}). */
		private void stand() {
			BoundingBox all = this.template.getBoundingBox(this.placeSettings, this.templatePosition);
			this.boundingBox = new BoundingBox(all.minX(), Math.min(this.ground + 1, all.maxY()), all.minZ(), all.maxX(), all.maxY(), all.maxZ());
		}

		/** The build's ground (its top block's height; on a sea, the sea's top block and the build's own rise over it). */
		public int ground() {
			return this.ground;
		}

		/** The template it was cut from ({@code ns:path}). */
		String id() {
			return this.templateName;
		}

		@Override
		public void move(int dx, int dy, int dz) {
			super.move(dx, dy, dz);
			this.ground += dy;
			this.seat = this.seat == null ? null : this.seat.moved(dx, dy, dz);
			this.gate = this.gate == null ? null : this.gate.offset(dx, dy, dz);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			super.addAdditionalSaveData(context, tag);
			tag.putInt("rotation", this.placeSettings.getRotation().ordinal());
			tag.putInt("ground", this.ground);
			tag.putInt("headroom", this.headroom);
			tag.putBoolean("nether", this.nether);
			tag.store("footing", BuiltInRegistries.BLOCK.byNameCodec(), this.footing);
			tag.storeNullable("seat", BoundingBox.CODEC, this.seat);
			tag.storeNullable("gate", BlockPos.CODEC, this.gate);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			Columns columns = Columns.of(this.template);
			BlockState air = Blocks.AIR.defaultBlockState();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			List<BlockPos> feet = new ArrayList<>();
			for (int i = 0; i < columns.low().length; i++) {
				if (columns.low()[i] < 0) {
					continue;
				}
				BlockPos foot = StructureTemplate.calculateRelativePosition(this.placeSettings, new BlockPos(i % columns.width(), columns.low()[i], i / columns.width()))
					.offset(this.templatePosition);
				if (foot.getX() < chunkBox.minX() || foot.getX() > chunkBox.maxX() || foot.getZ() < chunkBox.minZ() || foot.getZ() > chunkBox.maxZ()) {
					continue;
				}
				feet.add(foot);
				// the world's own ground over the build's is cleared (under a roof of rock: only as far as its headroom)
				int top = this.nether ? this.templatePosition.getY() + columns.high()[i] + this.headroom
					: level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, foot.getX(), foot.getZ());
				if (this.footing == Blocks.AIR && foot.getY() > top) {
					// (it hangs clear over the land)
					continue;
				}
				for (int y = this.ground + 1; y <= top; y++) {
					if (!level.getBlockState(at.set(foot.getX(), y, foot.getZ())).isAir()) {
						level.setBlock(at, air, Block.UPDATE_CLIENTS);
					}
				}
			}
			int bottom = level.getMinY() + BEDROCK;
			super.postProcess(level, structures, generator, random, this.templatePosition.getY() >= bottom || chunkBox.minY() >= bottom ? chunkBox
				: new BoundingBox(chunkBox.minX(), bottom, chunkBox.minZ(), chunkBox.maxX(), chunkBox.maxY(), chunkBox.maxZ()), chunk, reference);
			this.stand();
			for (BlockPos foot : feet) {
				this.found(level, foot, at);
			}
		}

		/** Under a column that stood on the map's ground, the same block down to the world's; under a post in the water, the post. */
		private void found(WorldGenLevel level, BlockPos foot, BlockPos.MutableBlockPos at) {
			BlockState lowest = level.getBlockState(foot);
			boolean post = lowest.is(BlockTags.LOGS) || lowest.is(BlockTags.FENCES) || lowest.is(BlockTags.WALLS);
			if (!lowest.is(this.footing) && !(post && foot.getY() <= this.ground)) {
				return;
			}
			int most = post ? POST_MOST : FOOTING_MOST;
			for (int d = 1; d <= most; d++) {
				at.set(foot.getX(), foot.getY() - d, foot.getZ());
				BlockState there = level.getBlockState(at);
				if (level.isOutsideBuildHeight(at) || solid(there)) {
					return;
				}
				BlockState fill = lowest.hasProperty(BlockStateProperties.WATERLOGGED)
					? lowest.setValue(BlockStateProperties.WATERLOGGED, there.getFluidState().is(FluidTags.WATER)) : lowest;
				level.setBlock(at, fill, Block.UPDATE_CLIENTS);
			}
		}

		@Override
		protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox chunkBox) {
		}
	}

	// ---- four quarters of one build -----------------------------------------------------------------------------------

	/**
	 * A structure set's placement a set way off another's: the chunk {@code dx}, {@code dz} chunks from wherever {@code of}
	 * puts one (its exclusion zone and all). The four quarters of a wide build each start in their own chunk so.
	 */
	record Quarter(StructurePlacement of, int dx, int dz) implements StructurePlacement {
		static final MapCodec<Quarter> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			StructurePlacement.CODEC.fieldOf("of").forGetter(Quarter::of),
			Codec.INT.fieldOf("dx").forGetter(Quarter::dx),
			Codec.INT.fieldOf("dz").forGetter(Quarter::dz)).apply(i, Quarter::new));

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
			return this.of.isStructureChunk(state, x - this.dx, z - this.dz);
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return CODEC;
		}

		// FrozenLib calls these on every structure set's placement while the datapacks load (see Lone's for why).

		public void frozenLib$addGenerationConditions(List<?> conditions) {
		}

		public List<?> frozenLib$getGenerationConditions() {
			return List.of();
		}

		public void frozenLib$addExclusions(List<?> exclusions) {
		}
	}

	// ---- one land's own builds ------------------------------------------------------------------------------------------

	/**
	 * A structure set's placement that holds only in one land or one world: on Mohknee ({@code land}: "mohknee"), or in a
	 * world with no biomes but {@code world_of} (the planet Rustfall, all badlands, whose own biomes the Overworld shares).
	 */
	record KeptTo(StructurePlacement of, String land, Optional<HolderSet<Biome>> worldOf) implements StructurePlacement {
		static final MapCodec<KeptTo> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			StructurePlacement.CODEC.fieldOf("of").forGetter(KeptTo::of),
			Codec.STRING.optionalFieldOf("land", "").forGetter(KeptTo::land),
			RegistryCodecs.holderSet(Registries.BIOME).optionalFieldOf("world_of").forGetter(KeptTo::worldOf)).apply(i, KeptTo::new));

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
			if (this.land.equals("mohknee") && !Mohknee.on((x << 4) + 8, (z << 4) + 8) || !this.of.isStructureChunk(state, x, z)) {
				return false;
			}
			return this.worldOf.isEmpty() || ((StructureStateAccessor)state).jaymoskingdoms$biomeSource().possibleBiomes().stream().allMatch(this.worldOf.get()::contains);
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return CODEC;
		}

		// FrozenLib calls these on every structure set's placement while the datapacks load (see Lone's for why).

		public void frozenLib$addGenerationConditions(List<?> conditions) {
		}

		public List<?> frozenLib$getGenerationConditions() {
			return List.of();
		}

		public void frozenLib$addExclusions(List<?> exclusions) {
		}
	}

	// ---- one build in one spot ----------------------------------------------------------------------------------------

	/** A structure set's placement in the one chunk {@code x}, {@code z}, the same in every world (its biomes keep it to its own). */
	record Fixed(int x, int z) implements StructurePlacement {
		static final MapCodec<Fixed> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.INT.fieldOf("x").forGetter(Fixed::x),
			Codec.INT.fieldOf("z").forGetter(Fixed::z)).apply(i, Fixed::new));

		@Override
		public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
			return x == this.x && z == this.z;
		}

		@Override
		public MapCodec<? extends StructurePlacement> codec() {
			return CODEC;
		}

		// FrozenLib calls these on every structure set's placement while the datapacks load (see Lone's for why).

		public void frozenLib$addGenerationConditions(List<?> conditions) {
		}

		public List<?> frozenLib$getGenerationConditions() {
			return List.of();
		}

		public void frozenLib$addExclusions(List<?> exclusions) {
		}
	}
}
